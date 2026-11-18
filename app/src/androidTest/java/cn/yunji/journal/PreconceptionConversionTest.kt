package cn.yunji.journal

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yunji.journal.core.database.JournalDatabase
import cn.yunji.journal.core.security.VaultCrypto
import cn.yunji.journal.data.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

/** D01: active conversion keeps preconception records, does not copy medication/reminders, and undo is non-destructive. */
@RunWith(AndroidJUnit4::class)
class PreconceptionConversionTest {
    private val clock=Clock.fixed(java.time.Instant.parse("2026-11-18T12:00:00Z"),ZoneOffset.UTC)
    private lateinit var file: File
    private lateinit var db: JournalDatabase
    private lateinit var repo: JournalRepository
    private val today get()=LocalDate.now(clock.withZone(ZoneOffset.UTC))

    @Before fun setUp() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        file=File(context.cacheDir,"ttc-convert-${UUID.randomUUID()}.db")
        db=JournalDatabase.open(context,file,VaultCrypto.randomKey())
        repo=JournalRepository(db,clock)
    }
    @After fun tearDown() {db.close();listOf("","-wal","-shm").forEach {File(file.path+it).delete()}}

    private suspend fun profile(): String=repo.preconception.createProfile("合成备孕",today.minusDays(30).toString())

    @Test fun convertingCreatesTargetPregnancyAndKeepsPreconceptionRecords()=runBlocking {
        val owner=profile()
        val periodStart=today.minusDays(7)
        repo.preconception.savePeriod(PreconceptionSave(owner),PeriodData(periodStart.toString(),periodStart.plusDays(4).toString()))
        repo.preconception.saveObservation(PreconceptionSave(owner),ObservationData(today.minusDays(1).toString(),pain="MILD",note="合成观察"))
        val before=db.preconceptionDao().activePeriods(owner).size
        val pregnancyId=repo.preconception.convertToPregnancy(owner,1,null,periodStart.toString(),"合成孕期",today.toString())
        val profile=requireNotNull(db.preconceptionDao().profile(owner))
        assertEquals("CONVERTED",profile.status)
        assertEquals(pregnancyId,profile.convertedPregnancyId)
        val pregnancy=requireNotNull(db.journalDao().pregnancy(pregnancyId))
        assertEquals("合成孕期",pregnancy.title)
        assertEquals(periodStart.toString(),pregnancy.lmpDate)
        assertEquals("PREGNANCY",db.journalDao().careProfile(pregnancyId)?.kind)
        // Source records stay in the preconception archive.
        assertEquals(before,db.preconceptionDao().activePeriods(owner).size)
        assertEquals(1,db.preconceptionDao().allObservations().count {it.ownerId==owner && it.deletedAt==null})
        // Nothing is copied: no plans, reminders, visits or attachments for the new pregnancy.
        assertTrue(db.journalDao().allMedicationPlans().isEmpty())
        assertTrue(db.journalDao().allCustomReminders().isEmpty())
        assertTrue(db.journalDao().allVisits().isEmpty())
        // Stage history records the conversion for traceability.
        assertTrue(db.preconceptionDao().stages(owner).first().any {it.status=="CONVERTED" && it.note=="转入孕期"})
    }

    @Test fun lastPeriodMustBeAnActualRecordedStart()=runBlocking {
        val owner=profile()
        assertTrue(runCatching {
            runBlocking {repo.preconception.convertToPregnancy(owner,1,null,today.minusDays(3).toString(),"合成孕期",today.toString())}
        }.isFailure)
        assertEquals("ONGOING",db.preconceptionDao().profile(owner)?.status)
        assertEquals(0,db.journalDao().allPregnancies().size)
    }

    @Test fun linkingExistingPregnancyAndConflictRules()=runBlocking {
        val first=profile()
        val target=repo.savePregnancy(null,"已有孕期",null,null,"","")
        val linked=repo.preconception.convertToPregnancy(first,1,target,null,"",today.toString())
        assertEquals(target,linked)
        assertEquals(target,db.preconceptionDao().profile(first)?.convertedPregnancyId)
        val second=repo.preconception.createProfile("合成备孕B",today.minusDays(20).toString())
        assertTrue(runCatching {
            runBlocking {repo.preconception.convertToPregnancy(second,1,target,null,"",today.toString())}
        }.isFailure)
        assertEquals("ONGOING",db.preconceptionDao().profile(second)?.status)
    }

    @Test fun repeatedConversionRequestDoesNotCreateASecondArchive()=runBlocking {
        val owner=profile()
        val request="convert-request-1"
        val first=repo.preconception.convertToPregnancy(owner,1,null,null,"合成孕期",today.toString(),request)
        val again=repo.preconception.convertToPregnancy(owner,1,null,null,"合成孕期",today.toString(),request)
        assertEquals(first,again)
        assertEquals(1,db.journalDao().allPregnancies().size)
        assertEquals(2L,db.preconceptionDao().profile(owner)?.revision)
    }

    @Test fun undoRestoresStageAndKeepsTargetAndNewRecords()=runBlocking {
        val owner=profile()
        val pregnancyId=repo.preconception.convertToPregnancy(owner,1,null,null,"合成孕期",today.toString())
        // A record created in the target after conversion must survive the undo.
        repo.saveVisit(null,pregnancyId,today.plusDays(3),null,"合成医院","产检","")
        repo.preconception.undoConversion(owner,2,"PAUSED",today.toString())
        val restored=requireNotNull(db.preconceptionDao().profile(owner))
        assertEquals("PAUSED",restored.status)
        assertNull(restored.convertedPregnancyId)
        assertNotNull(db.journalDao().pregnancy(pregnancyId))
        assertEquals(1,db.journalDao().allVisits().size)
        assertTrue(db.preconceptionDao().stages(owner).first().any {it.status=="PAUSED" && it.note=="撤销转孕期"})
    }

    @Test fun undoRequiresAConvertedArchive()=runBlocking {
        val owner=profile()
        assertTrue(runCatching {
            runBlocking {repo.preconception.undoConversion(owner,1,"ONGOING",today.toString())}
        }.isFailure)
        assertEquals("ONGOING",db.preconceptionDao().profile(owner)?.status)
    }
}
