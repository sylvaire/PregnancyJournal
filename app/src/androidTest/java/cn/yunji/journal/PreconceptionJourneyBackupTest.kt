package cn.yunji.journal

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yunji.journal.core.backup.*
import cn.yunji.journal.core.database.JournalDatabase
import cn.yunji.journal.core.export.ExportScope
import cn.yunji.journal.core.security.*
import cn.yunji.journal.core.storage.EncryptedFileStore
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
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.UUID

/**
 * E02 (backup leg): the same journey shape produced by [PreconceptionJourneyUiTest] — an archive with
 * six records, a visit, a medication plan with an intake, a custom reminder and one report original —
 * survives a full backup / replace-device restore, and the structured export projects it with the
 * sensitive records still opt-in.
 */
@RunWith(AndroidJUnit4::class)
class PreconceptionJourneyBackupTest {
    private val clock=Clock.fixed(Instant.parse("2026-11-18T12:00:00Z"),ZoneOffset.UTC)
    private val base get()=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var root: File
    private lateinit var db: JournalDatabase
    private lateinit var material: VaultMaterial
    private lateinit var importer: DocumentImporter
    private lateinit var repo: JournalRepository
    private lateinit var service: ExportService
    private val sources=mutableListOf<File>()
    private fun today()=LocalDate.now(clock.withZone(ZoneOffset.UTC))

    @Before fun setUp() {
        root=File(base.cacheDir,"ttc-journey-backup-${UUID.randomUUID()}").apply {mkdirs()}
        val wrapped=object: ContextWrapper(base) {
            override fun getNoBackupFilesDir()=root
            override fun getPackageName()="${base.packageName}.fixture"
        }
        material=VaultMaterial(UUID.randomUUID().toString(),VaultCrypto.randomKey())
        db=JournalDatabase.open(base,File(root,"journey.db"),material.key("database").also {it.fill(0)})
        importer=DocumentImporter(wrapped,db,material,clock)
        repo=JournalRepository(db,clock)
        service=ExportService(wrapped,db,importer,material.id,clock)
    }
    @After fun tearDown() {
        runBlocking{importer.shutdown()}
        db.close();sources.forEach {it.delete()};root.deleteRecursively()
        material.master.fill(0)
    }

    private fun source(): android.net.Uri {
        val bitmap=Bitmap.createBitmap(20,20,Bitmap.Config.ARGB_8888).apply {eraseColor(android.graphics.Color.BLUE)}
        val file=File(base.cacheDir,"capture/${UUID.randomUUID()}.png").apply {parentFile!!.mkdirs()}
        file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        sources+file
        return FileProvider.getUriForFile(base,"${base.packageName}.capture",file)
    }

    /** Mirrors the UI journey: six records, visit, medication plan + intake, reminder, report original. */
    private suspend fun seedJourney(): String {
        val owner=repo.preconception.createProfile("合成旅程备份",today().minusDays(30).toString())
        val period=repo.preconception.savePeriod(PreconceptionSave(owner),PeriodData(today().minusDays(5).toString(),today().minusDays(1).toString()))
        repo.preconception.saveObservation(PreconceptionSave(owner),ObservationData(today().minusDays(5).toString(),flow="HEAVY"))
        repo.preconception.saveLhTest(PreconceptionSave(owner),LhTestData(today().minusDays(4).toString(),"08:00","Asia/Shanghai",result="POSITIVE"))
        repo.preconception.saveTemperature(PreconceptionSave(owner),
            TemperatureData(today().minusDays(3).toString(),"07:00","Asia/Shanghai",value="36.50",makePrimary=true))
        repo.preconception.saveIntimate(PreconceptionSave(owner),IntimateData(today().minusDays(2).toString(),note="敏感备注"))
        repo.preconception.savePregnancyTest(PreconceptionSave(owner),
            PregnancyTestData(date=today().minusDays(1).toString(),time="09:00",zoneId="Asia/Shanghai",result="UNCERTAIN"))
        repo.saveVisit(null,owner,today().plusDays(2),null,"合成医院","孕前咨询","")
        val drug=repo.medications.saveDrug(DrugForm(pregnancyId=owner,name="合成叶酸",specification="0.4mg",dosageForm="片剂"))
        val plan=repo.medications.save(MedicationForm(pregnancyId=owner,medicationId=drug,name="合成叶酸",
            specification="0.4mg",dosageForm="片剂",dose="0.4",unit="mg",frequency="DAILY_TIMES",times="08:00",
            startDate=today().minusDays(5).toString(),instructions="按医嘱"))
        repo.intakes.save(IntakeForm(pregnancyId=owner,planVersionId=plan,status="TAKEN",
            actualDate=today().minusDays(5).toString(),actualTime="08:05",note="合成实际服用"))
        repo.saveCustomReminder(null,owner,"测体温提醒","",today().plusDays(1),LocalTime.NOON,"DAILY",today().plusDays(7))
        importer.enqueueForRecord("PERIOD",period,listOf(source()),schedule=false)
        importer.process(db.journalDao().pendingImports().single {it.preconceptionRecordId==period}.id)
        return owner
    }

    @Test fun journeyStateSurvivesBackupReplaceDeviceAndProjectsIntoExport()=runBlocking {
        val owner=seedJourney()
        val recovery=RecoveryKey.create()
        val slot=RecoverySlots.create(material,recovery)
        val archive=File(root,"journey.yunji")
        // The exact capture path the exporter uses: real validation runs over the journey rows.
        val pinned=importer.objectProtection.capture(material.id,UUID.randomUUID().toString(),1,clock.millis())
        try {
            val store=EncryptedFileStore(importer.objectDirectory,material)
            LocalBackupArchive.write(pinned.snapshot,material,slot,store,archive)
        } finally { pinned.release() }
        // 换机：密钥恢复校验 → 隔离恢复 → 逐表与原件比对
        LocalBackupArchive.verify(archive,recovery,root).use {verified->
            IsolatedRestore.withDatabase(base,verified){restored->
                val dao=restored.journalDao();val pre=restored.preconceptionDao()
                assertEquals(1,pre.allProfiles().size)
                assertEquals("合成旅程备份",pre.allProfiles().single().title)
                assertEquals(1,pre.allPeriods().size)
                assertEquals(1,pre.allObservations().size)
                assertEquals(1,pre.allLhTests().size)
                assertEquals(1,pre.allTemperatures().size)
                assertEquals(1,pre.allPrimaries().size)
                assertEquals(1,pre.allIntimates().size)
                assertEquals(1,pre.allPregnancyTests().size)
                assertEquals(1,dao.allVisits().count {it.pregnancyId==owner})
                assertEquals(1,dao.allMedicationPlans().count {it.pregnancyId==owner})
                assertEquals(1,dao.allIntakes().count {it.pregnancyId==owner})
                assertEquals(1,dao.allCustomReminders().count {it.pregnancyId==owner})
                assertEquals(1,dao.allAttachments().size)
                assertEquals(1,pre.allAttachmentLinks().size)
                assertEquals("PRECONCEPTION",dao.careProfile(owner)?.kind)
                assertEquals("36.50",pre.allTemperatures().single().decimalValue)
                assertEquals("敏感备注",pre.allIntimates().single().note)
                val attachment=dao.allAttachments().single()
                val plain=File(verified.directory,"journey-report")
                EncryptedFileStore(File(verified.directory,"objects"),verified.material).decryptTo(
                    cn.yunji.journal.core.storage.StoredObject(attachment.objectId ?: attachment.id,
                        attachment.plainSize,attachment.cipherSize,attachment.plainSha256,attachment.cipherSha256),plain)
                assertTrue(plain.length()>0);plain.delete()
            }
        }
        // 导出：默认不含同房，确认后包含；其余旅程记录与原件均在所选范围
        val default=service.previewSections(ExportRequest()).associate {it.name to it.rows.size}
        assertEquals(1,default["preconception_profiles"])
        assertEquals(1,default["menstrual_periods"])
        assertEquals(1,default["daily_observations"])
        assertEquals(1,default["lh_tests"])
        assertEquals(1,default["basal_temperatures"])
        assertEquals(1,default["pregnancy_tests"])
        assertEquals(1,default["preconception_attachment_links"])
        assertNull("默认导出不得包含同房记录",default["intimate_records"])
        val sensitive=service.previewSections(ExportRequest(sections=ExportScope.ALL_SECTIONS,includeSensitive=true))
        assertEquals(1,sensitive.first {it.name=="intimate_records"}.rows.size)
        assertEquals("36.50",sensitive.first {it.name=="basal_temperatures"}.rows.single().values["decimalValue"])
        assertEquals(1,sensitive.first {it.name=="attachments"}.rows.size)
    }
}
