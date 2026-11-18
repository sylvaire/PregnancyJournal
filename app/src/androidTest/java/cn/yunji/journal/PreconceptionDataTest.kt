package cn.yunji.journal

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yunji.journal.core.database.*
import cn.yunji.journal.core.security.VaultCrypto
import cn.yunji.journal.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.*
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PreconceptionDataTest {
    private val clock=Clock.fixed(Instant.parse("2026-11-18T12:00:00Z"),ZoneOffset.UTC)
    private fun fixture(block: suspend (JournalDatabase,PreconceptionRepository)->Unit)=runBlocking {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val file=File(context.cacheDir,"ttc-${UUID.randomUUID()}.db");val key=VaultCrypto.randomKey()
        val db=JournalDatabase.open(context,file,key)
        try {block(db,PreconceptionRepository(db,clock,ZoneOffset.UTC))}
        finally {db.close();key.fill(0);listOf("","-wal","-shm").forEach {File(file.path+it).delete()}}
    }
    private suspend fun fails(block: suspend ()->Unit) {assertTrue(runCatching {block()}.isFailure)}

    @Test fun profilesHaveIndependentIdentityAndLegacyPregnanciesRemainPregnancies()=fixture {db,repo->
        val legacy=JournalRepository(db,clock).savePregnancy(null,"合成孕期",null,null,"","")
        val owner=repo.createProfile("合成备孕","2026-11-01",requestId="profile-request")
        assertEquals(owner,repo.createProfile("合成备孕","2026-11-01",requestId="profile-request"))
        assertEquals(setOf(legacy,owner),db.journalDao().allCareProfiles().map {it.id}.toSet())
        assertEquals(listOf(legacy),db.journalDao().allPregnancies().map {it.id})
        assertEquals("PRECONCEPTION",db.journalDao().careProfile(owner)?.kind)
        fails {db.journalDao().putPregnancy(PregnancyEntity(owner,"错误类型",createdAt=1,updatedAt=1))}
        assertNull(db.journalDao().pregnancy(owner))
    }
    @Test fun savingSixRecordKindsPreservesNullsTimesAndExactValues()=fixture {db,repo->
        val owner=repo.createProfile("合成备孕","2026-11-01");val dao=db.preconceptionDao()
        val p=repo.savePeriod(PreconceptionSave(owner),PeriodData("2026-11-01","2026-11-05"))
        val o=repo.saveObservation(PreconceptionSave(owner),ObservationData("2026-11-17",note="仅备注"))
        val l=repo.saveLhTest(PreconceptionSave(owner),LhTestData("2026-11-17","08:00","Asia/Shanghai",result="UNCERTAIN"))
        val t=repo.saveTemperature(PreconceptionSave(owner),TemperatureData("2026-11-17","07:00","Asia/Shanghai",value="36.50",makePrimary=true))
        val i=repo.saveIntimate(PreconceptionSave(owner),IntimateData("2026-11-17"))
        val x=repo.savePregnancyTest(PreconceptionSave(owner),PregnancyTestData(date="2026-11-17",time="08:00",zoneId="Asia/Shanghai",result="UNCERTAIN"))
        assertEquals("2026-11-05",dao.period(p)?.endDate)
        assertNull(dao.observation(o)?.flow);assertNull(dao.observation(o)?.spotting)
        assertEquals("UNCERTAIN",dao.lhTest(l)?.result)
        assertEquals("36.50",dao.temperature(t)?.decimalValue);assertNull(dao.temperature(t)?.factors)
        assertEquals(t,dao.primary(owner,"2026-11-17")?.recordId)
        assertNull(dao.intimate(i)?.localTime);assertNull(dao.intimate(i)?.zoneId);assertNull(dao.intimate(i)?.occurredAt)
        assertEquals("UNCERTAIN",dao.pregnancyTest(x)?.result)
        assertEquals("ONGOING",dao.profile(owner)?.status)
    }
    @Test fun saveRequestsAreIdempotentAndRevisionsRejectStaleOrCrossOwnerWrites()=fixture {db,repo->
        val a=repo.createProfile("合成A","2026-11-01");val b=repo.createProfile("合成B","2026-11-01")
        val context=PreconceptionSave(a,requestId="once");val input=PeriodData("2026-11-01","2026-11-05")
        val id=repo.savePeriod(context,input);val sequence=db.journalDao().currentSequence()
        assertEquals(id,repo.savePeriod(context,input));assertEquals(sequence,db.journalDao().currentSequence())
        fails {repo.savePeriod(context,input.copy(note="变更请求"))}
        repo.savePeriod(PreconceptionSave(a,recordId=id,expectedRevision=1),input.copy(note="新备注"))
        val after=db.journalDao().currentSequence()
        fails {repo.savePeriod(PreconceptionSave(a,recordId=id,expectedRevision=1),input)}
        fails {repo.savePeriod(PreconceptionSave(b,recordId=id,expectedRevision=2),input)}
        assertEquals(after,db.journalDao().currentSequence())
        assertEquals("新备注",db.preconceptionDao().period(id)?.note)
    }
    @Test fun conflictingPeriodsAndDailyObservationsRollbackWithoutHalfRecords()=fixture {db,repo->
        val owner=repo.createProfile("合成备孕","2026-11-01");val dao=db.preconceptionDao()
        repo.savePeriod(PreconceptionSave(owner),PeriodData("2026-11-01","2026-11-05"))
        val before=db.journalDao().currentSequence()
        fails {repo.savePeriod(PreconceptionSave(owner),PeriodData("2026-11-05","2026-11-08"))}
        assertEquals(before,db.journalDao().currentSequence());assertEquals(1,dao.allPeriods().size)
        repo.saveObservation(PreconceptionSave(owner),ObservationData("2026-11-17",spotting=false))
        val after=db.journalDao().currentSequence()
        fails {repo.saveObservation(PreconceptionSave(owner),ObservationData("2026-11-17",pain="NONE"))}
        assertEquals(after,db.journalDao().currentSequence());assertEquals(1,dao.allObservations().size)
        assertNull(dao.allObservations().single().pain)
    }
    @Test fun onlyOneUnfinishedPeriodStaysOpenAndClosingItEnablesAnother()=fixture {db,repo->
        val owner=repo.createProfile("合成备孕","2026-10-01");val dao=db.preconceptionDao()
        val first=repo.savePeriod(PreconceptionSave(owner),PeriodData("2026-10-01"))
        val before=db.journalDao().currentSequence()
        fails {repo.savePeriod(PreconceptionSave(owner),PeriodData("2026-11-01"))}
        assertEquals(before,db.journalDao().currentSequence());assertEquals(1,dao.allPeriods().size)
        assertNull(dao.period(first)?.endDate)
        repo.savePeriod(PreconceptionSave(owner,recordId=first,expectedRevision=1),PeriodData("2026-10-01","2026-10-05"))
        val second=repo.savePeriod(PreconceptionSave(owner),PeriodData("2026-11-01"))
        assertNotNull(dao.period(second))
        assertEquals(2,dao.allPeriods().size)
        assertEquals("2026-10-05",dao.period(first)?.endDate)
    }
    @Test fun deletesAreRequestIdempotentAndRejectStaleRevisions()=fixture {db,repo->
        val owner=repo.createProfile("合成备孕","2026-11-01");val dao=db.preconceptionDao()
        val id=repo.savePeriod(PreconceptionSave(owner),PeriodData("2026-11-01","2026-11-05","保留原文"))
        val request="delete-period-once"
        assertEquals(id,repo.deleteRecord("PERIOD",id,1,request))
        val deleted=requireNotNull(dao.period(id))
        assertNotNull(deleted.deletedAt);assertEquals(2L,deleted.revision)
        assertEquals("2026-11-01",deleted.startDate);assertEquals("保留原文",deleted.note)
        val sequence=db.journalDao().currentSequence()
        // Replaying the same request must not delete twice or bump the revision again.
        assertEquals(id,repo.deleteRecord("PERIOD",id,1,request))
        assertEquals(sequence,db.journalDao().currentSequence());assertEquals(2L,dao.period(id)?.revision)
        fails {repo.deleteRecord("PERIOD",id,1,"delete-period-again")}
        assertEquals(2L,dao.period(id)?.revision)
        val changes=db.journalDao().currentSequence();assertEquals(true,changes>0)
    }
    @Test fun deletingATemperatureClearsOnlyItsOwnPrimarySlot()=fixture {db,repo->
        val owner=repo.createProfile("合成备孕","2026-11-01");val dao=db.preconceptionDao()
        val primary=repo.saveTemperature(PreconceptionSave(owner),TemperatureData("2026-11-17","07:00","UTC",value="36.50",makePrimary=true))
        repo.deleteRecord("TEMPERATURE",primary,1)
        assertNull(dao.primary(owner,"2026-11-17"))
        assertEquals("36.50",dao.temperature(primary)?.decimalValue)
        assertNotNull(dao.temperature(primary)?.deletedAt)
    }
    @Test fun primaryTemperatureIsExplicitAndConstrainedToItsOwnerAndDay()=fixture {db,repo->
        val a=repo.createProfile("合成A","2026-11-01");val b=repo.createProfile("合成B","2026-11-01");val dao=db.preconceptionDao()
        val first=repo.saveTemperature(PreconceptionSave(a),TemperatureData("2026-11-17","07:00","UTC",value="36.50"))
        assertNull(dao.primary(a,"2026-11-17"))
        val next=repo.saveTemperature(PreconceptionSave(a),TemperatureData("2026-11-17","07:30","UTC",value="36.51",makePrimary=true))
        assertEquals(next,dao.primary(a,"2026-11-17")?.recordId)
        fails {dao.putPrimary(TemperaturePrimaryEntity(b,"2026-11-17",first))}
        fails {dao.putPrimary(TemperaturePrimaryEntity(a,"2026-11-16",first))}
        repo.saveTemperature(PreconceptionSave(a,recordId=next,expectedRevision=1),TemperatureData("2026-11-16","07:30","UTC",value="36.51"))
        assertNull(dao.primary(a,"2026-11-17"));assertNull(dao.primary(a,"2026-11-16"))
        assertEquals(2,dao.allTemperatures().size)
    }
    @Test fun bloodValuesAndStripResultsNeverBecomeEachOtherOrChangeProfileStage()=fixture {db,repo->
        val owner=repo.createProfile("合成备孕","2026-11-01");val dao=db.preconceptionDao()
        val input=PregnancyTestData("BLOOD","2026-11-17","09:00","UTC",metric="合成指标",value="<5.00",unit="合成单位",referenceRange="报告原文")
        val id=repo.savePregnancyTest(PreconceptionSave(owner),input)
        val row=dao.pregnancyTest(id)!!;assertEquals("LT",row.comparator);assertEquals("5.00",row.decimalValue);assertNull(row.result)
        fails {repo.savePregnancyTest(PreconceptionSave(owner),input.copy(result="POSITIVE"))}
        fails {repo.saveLhTest(PreconceptionSave(owner),LhTestData("2026-11-17","08:00","UTC"))}
        assertEquals("ONGOING",dao.profile(owner)?.status)
        assertTrue(db.journalDao().allPregnancies().isEmpty())
    }

    @Test fun profileEditsAndLifecyclePreserveRecordsAndRejectStaleRequests()=fixture {db,repo->
        val owner=repo.createProfile("合成备孕","2026-11-01");val dao=db.preconceptionDao()
        val record=repo.savePeriod(PreconceptionSave(owner),PeriodData("2026-11-01","2026-11-05"))
        val original=dao.period(record)
        repo.updateProfile(owner,1,"改名后的合成备孕","2026-11-02","合成备注","edit-profile")
        assertEquals("2026-11-02",dao.profile(owner)?.startDate)
        assertEquals(original,dao.period(record))
        fails {repo.updateProfile(owner,1,"过期修改","2026-11-01","","stale-profile")}
        repo.changeStatus(owner,2,"PAUSED","2026-11-17","pause-profile")
        val sequence=db.journalDao().currentSequence()
        repo.changeStatus(owner,2,"PAUSED","2026-11-17","pause-profile")
        assertEquals(sequence,db.journalDao().currentSequence())
        repo.changeStatus(owner,3,"ENDED","2026-11-18","end-profile")
        assertEquals("ENDED",dao.profile(owner)?.status)
        assertEquals(original,dao.period(record))
        fails {repo.changeStatus(owner,4,"CONVERTED","2026-11-18")}
        fails {repo.savePeriod(PreconceptionSave(owner),PeriodData("2026-11-09","2026-11-11"))}
        repo.changeStatus(owner,4,"ONGOING","2026-11-18","resume-profile")
        assertEquals("ONGOING",dao.profile(owner)?.status)
        assertEquals(listOf("ONGOING","PAUSED","ENDED","ONGOING"),dao.allStages().map {it.status})
        assertEquals(original,dao.period(record))
    }
}
