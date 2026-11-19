package cn.yunji.journal

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yunji.journal.core.database.JournalDatabase
import cn.yunji.journal.core.database.PregnancyEntity
import cn.yunji.journal.core.security.VaultCrypto
import cn.yunji.journal.core.security.VaultMaterial
import cn.yunji.journal.data.*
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
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

/**
 * E01: same-day multiplicity, daily observation uniqueness, temperature primary switching and archive
 * isolation (records and report originals can never cross archives). Migration/backup compatibility is
 * covered by [PreconceptionMigrationTest] and [PreconceptionBackupTest]; this class covers the rule paths
 * that need the real encrypted database.
 */
@RunWith(AndroidJUnit4::class)
class PreconceptionRuleCoverageTest {
    private val clock=Clock.fixed(Instant.parse("2026-11-18T12:00:00Z"),ZoneOffset.UTC)
    private val base get()=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var root: File
    private lateinit var db: JournalDatabase
    private lateinit var repo: PreconceptionRepository
    private lateinit var importer: DocumentImporter
    private val sources=mutableListOf<File>()
    private fun today()=LocalDate.now(clock.withZone(ZoneOffset.UTC))
    private suspend fun fails(block: suspend ()->Unit) {assertTrue(runCatching {block()}.isFailure)}

    @Before fun setUp() {
        root=File(base.cacheDir,"ttc-rules-${UUID.randomUUID()}").apply {mkdirs()}
        val context=object: ContextWrapper(base) {
            override fun getNoBackupFilesDir()=root
            override fun getPackageName()="${base.packageName}.fixture"
        }
        db=JournalDatabase.open(base,File(root,"test.db"),VaultCrypto.randomKey())
        repo=PreconceptionRepository(db,clock,ZoneOffset.UTC)
        importer=DocumentImporter(context,db,VaultMaterial(UUID.randomUUID().toString(),VaultCrypto.randomKey()),clock)
    }
    @After fun tearDown() {
        runBlocking{importer.shutdown()}
        db.close();sources.forEach {it.delete()};root.deleteRecursively()
    }
    private fun source(): android.net.Uri {
        val bitmap=Bitmap.createBitmap(12,12,Bitmap.Config.ARGB_8888).apply {eraseColor(android.graphics.Color.GREEN)}
        val file=File(base.cacheDir,"capture/${UUID.randomUUID()}.png").apply {parentFile!!.mkdirs()}
        file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        sources+file
        return FileProvider.getUriForFile(base,"${base.packageName}.capture",file)
    }

    @Test fun sameDayMultipleSpecimensAndTestsAllRemainDistinct()=runBlocking {
        val owner=repo.createProfile("合成备孕",today().minusDays(20).toString())
        val day=today().minusDays(1).toString()
        val lh1=repo.saveLhTest(PreconceptionSave(owner),LhTestData(day,"08:00","Asia/Shanghai",result="WEAK_POSITIVE"))
        val lh2=repo.saveLhTest(PreconceptionSave(owner),LhTestData(day,"20:00","Asia/Shanghai",result="POSITIVE"))
        assertEquals(2,db.preconceptionDao().allLhTests().size)
        assertNotEquals(lh1,lh2)
        val intimate1=repo.saveIntimate(PreconceptionSave(owner),IntimateData(day))
        val intimate2=repo.saveIntimate(PreconceptionSave(owner),IntimateData(day,time="21:00",zoneId="Asia/Shanghai"))
        assertEquals(2,db.preconceptionDao().allIntimates().size)
        // Optional time stays optional on the first row and is preserved exactly on the second.
        assertNull(db.preconceptionDao().intimate(intimate1)?.localTime)
        assertEquals("21:00",db.preconceptionDao().intimate(intimate2)?.localTime)
        val test1=repo.savePregnancyTest(PreconceptionSave(owner),PregnancyTestData(date=day,time="07:00",zoneId="Asia/Shanghai",result="NEGATIVE"))
        val test2=repo.savePregnancyTest(PreconceptionSave(owner),PregnancyTestData(date=day,time="19:00",zoneId="Asia/Shanghai",result="POSITIVE"))
        assertEquals(2,db.preconceptionDao().allPregnancyTests().size)
        assertNotEquals(test1,test2)
        // Observations are deliberately one per day; the second save is rejected instead of duplicating.
        repo.saveObservation(PreconceptionSave(owner),ObservationData(day,flow="LIGHT"))
        fails {repo.saveObservation(PreconceptionSave(owner),ObservationData(day,flow="HEAVY"))}
        assertEquals(1,db.preconceptionDao().allObservations().size)
    }

    @Test fun temperaturePrimaryMovesWithoutLosingEarlierSameDayMeasurements()=runBlocking {
        val owner=repo.createProfile("合成备孕",today().minusDays(20).toString())
        val day=today().minusDays(2).toString()
        val first=repo.saveTemperature(PreconceptionSave(owner),TemperatureData(day,"06:30","Asia/Shanghai",value="36.41",makePrimary=true))
        val second=repo.saveTemperature(PreconceptionSave(owner),TemperatureData(day,"07:10","Asia/Shanghai",value="36.47",makePrimary=true))
        assertEquals(2,db.preconceptionDao().allTemperatures().size)
        assertEquals(second,db.preconceptionDao().primary(owner,day)?.recordId)
        assertEquals("36.41",db.preconceptionDao().temperature(first)?.decimalValue)
        assertEquals("36.47",db.preconceptionDao().temperature(second)?.decimalValue)
        // Editing the first measurement can take the primary marker back; values are not merged.
        repo.saveTemperature(PreconceptionSave(owner,recordId=first,expectedRevision=1),
            TemperatureData(day,"06:30","Asia/Shanghai",value="36.41",makePrimary=true))
        assertEquals(first,db.preconceptionDao().primary(owner,day)?.recordId)
        assertEquals(2,db.preconceptionDao().allTemperatures().size)
    }

    @Test fun recordsAndReportOriginalsCannotCrossArchives()=runBlocking {
        val a=repo.createProfile("合成备孕A",today().minusDays(30).toString())
        val b=repo.createProfile("合成备孕B",today().minusDays(30).toString())
        val periodA=repo.savePeriod(PreconceptionSave(a),PeriodData(today().minusDays(5).toString(),null))
        // Cross-owner edit is rejected by the save contract (revision alone is not authority).
        fails {repo.savePeriod(PreconceptionSave(b,recordId=periodA,expectedRevision=1),PeriodData(today().minusDays(5).toString(),null))}
        assertEquals(a,db.preconceptionDao().period(periodA)?.ownerId)
        // A report imported for archive A cannot be linked to archive B's record.
        importer.enqueueForRecord("PERIOD",periodA,listOf(source()),schedule=false)
        importer.process(db.journalDao().pendingImports().single {it.preconceptionRecordId==periodA}.id)
        val attachment=db.journalDao().allAttachments().single {it.preconceptionRecordId==periodA}
        val lhB=repo.saveLhTest(PreconceptionSave(b),LhTestData(today().minusDays(1).toString(),"09:00",ZoneId.of("Asia/Shanghai").id,result="POSITIVE"))
        fails {repo.linkAttachment("LH",lhB,attachment.id)}
        assertTrue(db.preconceptionDao().attachmentLinks("LH",lhB).isEmpty())
        // The owning archive can still link it, and unlinking never deletes the encrypted original.
        repo.linkAttachment("PERIOD",periodA,attachment.id)
        assertEquals(1,db.preconceptionDao().attachmentLinks("PERIOD",periodA).size)
        repo.unlinkAttachment("PERIOD",periodA,attachment.id)
        assertNotNull(db.journalDao().attachment(attachment.id))
    }

    @Test fun sharedEditorDraftsAcceptPreconceptionOwners()=runBlocking {
        // E02 found this: shared-editor draft flush used to require a pregnancy row, so typing in the
        // medication editor of a preconception archive dropped every draft with 「草稿暂未保存」.
        val journal=JournalRepository(db,clock)
        val owner=repo.createProfile("合成草稿",today().minusDays(20).toString())
        journal.saveDraft("medicationPlan","new:$owner","{\"pregnancyId\":\"$owner\",\"name\":\"合成叶酸\"}")
        assertNotNull(db.journalDao().draft("medicationPlan","new:$owner"))
        journal.saveDraft("visit","new:$owner","{\"pregnancyId\":\"$owner\"}")
        assertNotNull(db.journalDao().draft("visit","new:$owner"))
        // Legacy contract: an id with no parent row at all stays allowed (only tombstones reject).
        journal.saveDraft("visit","new:unknown-parent","{}")
        assertNotNull(db.journalDao().draft("visit","new:unknown-parent"))
    }

    @Test fun sharedRowsRejectForeignArchiveOwnership()=runBlocking {
        val journal=JournalRepository(db,clock)
        val a=repo.createProfile("合成备孕A",today().minusDays(30).toString())
        val b=repo.createProfile("合成备孕B",today().minusDays(30).toString())
        val visit=journal.saveVisit(null,a,today().plusDays(2),null,"合成医院","孕前检查","")
        fails {journal.saveVisit(visit,b,today().plusDays(3),null,"合成医院","孕前检查","")}
        assertEquals(a,db.journalDao().visit(visit)?.pregnancyId)
        val meds=MedicationRepository(db,clock)
        val drug=meds.saveDrug(DrugForm(pregnancyId=a,name="合成叶酸",specification="0.4mg",dosageForm="片剂"))
        fails {meds.saveDrug(DrugForm(pregnancyId=b,id=drug,expectedRevision=1,name="改名",specification="0.4mg",dosageForm="片剂"))}
        assertEquals(a,db.journalDao().medication(drug)?.pregnancyId)
        // A pregnancy archive and a preconception archive stay separate roots even for legacy rows.
        val legacy=journal.savePregnancy(null,"合成孕期",null,null,"","")
        assertNotEquals(db.journalDao().careProfile(a)?.kind,db.journalDao().careProfile(legacy)?.kind)
        assertEquals(2,db.journalDao().allCareProfiles().count {it.kind=="PRECONCEPTION"})
        assertTrue(db.journalDao().allPregnancies().none {it.id==a || it.id==b})
        assertNotNull(PregnancyEntity(legacy,"合成孕期",createdAt=1,updatedAt=1))
    }
}