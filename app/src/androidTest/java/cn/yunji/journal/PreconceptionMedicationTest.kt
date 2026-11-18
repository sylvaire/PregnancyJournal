package cn.yunji.journal

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yunji.journal.core.database.*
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

/** C03: existing medication/plan/intake storage now serves a preconception archive without a fake pregnancy row. */
@RunWith(AndroidJUnit4::class)
class PreconceptionMedicationTest {
    private val clock=Clock.fixed(Instant.parse("2026-11-18T12:00:00Z"),ZoneOffset.UTC)
    private lateinit var file: File
    private lateinit var db: JournalDatabase
    private lateinit var repo: JournalRepository

    @Before fun setUp() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        file=File(context.cacheDir,"ttc-med-${UUID.randomUUID()}.db")
        db=JournalDatabase.open(context,file,VaultCrypto.randomKey())
        repo=JournalRepository(db,clock)
    }
    @After fun tearDown() {db.close();listOf("","-wal","-shm").forEach {File(file.path+it).delete()}}

    private fun todaysDate()=LocalDate.now(clock.withZone(ZoneOffset.UTC)).toString()

    @Test fun drugPlanAndIntakeCanBelongToAPreconceptionArchive()=runBlocking {
        val owner=repo.preconception.createProfile("合成备孕",LocalDate.now(clock.withZone(ZoneOffset.UTC)).minusDays(10).toString())
        // No pregnancy detail row exists for this owner; the shared tables now accept the care root.
        assertNull(db.journalDao().pregnancy(owner))
        val drug=repo.medications.saveDrug(DrugForm(pregnancyId=owner,name="合成叶酸",specification="0.4mg",dosageForm="片剂"))
        val plan=repo.medications.save(MedicationForm(pregnancyId=owner,medicationId=drug,name="合成叶酸",
            specification="0.4mg",dosageForm="片剂",
            dose="0.4",unit="mg",frequency="DAILY_TIMES",times="08:00",startDate=todaysDate(),instructions="按医嘱"))
        assertEquals(listOf(drug),repo.medications.medications(owner).first().map {it.id})
        assertEquals(plan,repo.medications.plans(owner).first().map {it.logicalPlanId}.single())
        // Generating today's plan points must work for a preconception owner.
        repo.intakes.ensureDay(owner,LocalDate.now(clock.withZone(ZoneOffset.UTC)),ZoneOffset.UTC)
        // Actual intake recorded as a manual backfill (no plan point required) keeps its own owner.
        val record=repo.intakes.save(IntakeForm(pregnancyId=owner,planVersionId=plan,
            status="TAKEN",actualDate=todaysDate(),actualTime="12:00",zoneId=ZoneOffset.UTC.id,note="合成实际服用"))
        assertNotNull(db.journalDao().intake(record))
        assertEquals(owner,db.journalDao().intake(record)?.pregnancyId)
        assertEquals("TAKEN",db.journalDao().intake(record)?.status)
    }

    @Test fun recordsStayWithTheirOwnArchive()=runBlocking {
        val first=repo.preconception.createProfile("合成备孕A",LocalDate.now(clock.withZone(ZoneOffset.UTC)).minusDays(10).toString())
        val second=repo.preconception.createProfile("合成备孕B",LocalDate.now(clock.withZone(ZoneOffset.UTC)).minusDays(10).toString())
        repo.medications.saveDrug(DrugForm(pregnancyId=first,name="合成药品A"))
        assertEquals(1,repo.medications.medications(first).first().size)
        assertEquals(0,repo.medications.medications(second).first().size)
        // Cross-archive reuse of a drug is rejected by the existing owner check.
        val drug=repo.medications.medications(first).first().single()
        assertTrue(runCatching {
            repo.medications.save(MedicationForm(pregnancyId=second,medicationId=drug.id,name="合成药品A",
                dose="1",unit="片",frequency="DAILY_TIMES",times="08:00",startDate=todaysDate()))
        }.isFailure)
        assertEquals(0,repo.medications.plans(second).first().size)
    }

    @Test fun deletedArchiveCannotReceiveNewMedicationWrites()=runBlocking {
        val owner=repo.preconception.createProfile("合成备孕",LocalDate.now(clock.withZone(ZoneOffset.UTC)).minusDays(10).toString())
        repo.preconception.changeStatus(owner,1,"ENDED",LocalDate.now(clock.withZone(ZoneOffset.UTC)).toString())
        // Ending keeps the archive writable for corrections (history edit is allowed by the record repository).
        assertNotNull(repo.medications.saveDrug(DrugForm(pregnancyId=owner,name="结束后的补记药品")))
        // A deleted archive must reject writes instead of writing to a detached care root.
        db.journalWrite {
            db.preconceptionDao().putProfile(requireNotNull(db.preconceptionDao().profile(owner)).copy(deletedAt=1))
        }
        assertTrue(runCatching {repo.medications.saveDrug(DrugForm(pregnancyId=owner,name="删除后不应写入"))}.isFailure)
        assertEquals(1,repo.medications.medications(owner).first().size)
    }
}
