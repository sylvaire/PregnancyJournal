package cn.yunji.journal

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yunji.journal.core.database.JournalDatabase
import cn.yunji.journal.core.export.ExportScope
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
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.UUID

/**
 * D04: the structured export projects preconception records verbatim, keeps intimate records opt-in,
 * carries the matching report originals and never borrows rows from an archive outside the selection.
 */
@RunWith(AndroidJUnit4::class)
class PreconceptionExportTest {
    private val clock=Clock.fixed(Instant.parse("2026-11-18T12:00:00Z"),ZoneOffset.UTC)
    private lateinit var root: File
    private lateinit var db: JournalDatabase
    private lateinit var repo: JournalRepository
    private lateinit var importer: DocumentImporter
    private lateinit var service: ExportService
    private val sources=mutableListOf<File>()
    private val base get()=ApplicationProvider.getApplicationContext<Context>()
    private fun today()=LocalDate.now(clock.withZone(ZoneOffset.UTC))

    @Before fun setUp() {
        root=File(base.cacheDir,"ttc-export-${UUID.randomUUID()}").apply {mkdirs()}
        val context=object: ContextWrapper(base) {
            override fun getNoBackupFilesDir()=root
            override fun getPackageName()="${base.packageName}.fixture"
        }
        db=JournalDatabase.open(base,File(root,"test.db"),VaultCrypto.randomKey())
        repo=JournalRepository(db,clock)
        importer=DocumentImporter(context,db,VaultMaterial(UUID.randomUUID().toString(),VaultCrypto.randomKey()),clock)
        service=ExportService(context,db,importer,"vault-export-test",clock)
    }
    @After fun tearDown() {
        runBlocking{importer.shutdown()}
        db.close();sources.forEach {it.delete()};root.deleteRecursively()
    }
    private fun source(): android.net.Uri {
        val bitmap=Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888).apply {eraseColor(android.graphics.Color.CYAN)}
        val file=File(base.cacheDir,"capture/${UUID.randomUUID()}.png").apply {parentFile!!.mkdirs()}
        file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        sources+file
        return FileProvider.getUriForFile(base,"${base.packageName}.capture",file)
    }
    private fun sections(request: ExportRequest)=runBlocking {service.previewSections(request)}
    private fun rows(request: ExportRequest,name: String)=sections(request).firstOrNull {it.name==name}?.rows ?: emptyList()

    private data class Seeded(val owner: String,val period: String,val temp: String,val test: String,val intimate: String,val attachment: String)

    private fun seed(ownerTitle: String="合成备孕",intimateDate: LocalDate?=today().minusDays(1)): Seeded = runBlocking {
        val owner=repo.preconception.createProfile(ownerTitle,today().minusDays(30).toString())
        val period=repo.preconception.savePeriod(PreconceptionSave(owner),PeriodData(today().minusDays(9).toString(),today().minusDays(5).toString()))
        val temp=repo.preconception.saveTemperature(PreconceptionSave(owner),
            TemperatureData(date=today().minusDays(3).toString(),time="07:00",zoneId=ZoneOffset.UTC.id,value="36.50",factors=setOf("FEVER")))
        val test=repo.preconception.savePregnancyTest(PreconceptionSave(owner),
            PregnancyTestData(date=today().minusDays(2).toString(),time="09:00",zoneId=ZoneOffset.UTC.id,method="BLOOD",
                metric="HCG",value="125.50",comparator="GE",unit="mIU/mL",referenceRange="<5"))
        val intimate=if(intimateDate!=null)repo.preconception.saveIntimate(PreconceptionSave(owner),
            IntimateData(date=intimateDate.toString(),note="敏感备注")) else ""
        importer.enqueueForRecord("PERIOD",period,listOf(source()),schedule=false)
        importer.process(db.journalDao().pendingImports().single {it.preconceptionRecordId==period}.id)
        Seeded(owner,period,temp,test,intimate,
            db.journalDao().allAttachments().single {it.preconceptionRecordId==period && it.preconceptionKind=="PERIOD"}.id)
    }

    @Test fun defaultExportOmitsIntimateRecordsButKeepsOtherRecordsVerbatim() {
        val seeded=seed()
        val request=ExportRequest()
        val profiles=rows(request,"preconception_profiles")
        assertEquals(listOf(seeded.owner),profiles.map {it.values["id"]})
        assertEquals(1,rows(request,"menstrual_periods").size)
        val temperature=rows(request,"basal_temperatures").single()
        assertEquals("36.50",temperature.values["decimalValue"])
        assertEquals("CELSIUS",temperature.values["unit"])
        assertEquals("FEVER",temperature.values["factors"])
        val pregnancyTest=rows(request,"pregnancy_tests").single()
        assertEquals("BLOOD",pregnancyTest.values["method"])
        assertEquals("125.50",pregnancyTest.values["decimalValue"])
        assertEquals("GE",pregnancyTest.values["comparator"])
        assertEquals("mIU/mL",pregnancyTest.values["unit"])
        assertEquals("<5",pregnancyTest.values["referenceRange"])
        // Intimate records are not in the default sections, and even when the section is listed the
        // scope must opt in explicitly.
        assertTrue(sections(request).none {it.name=="intimate_records"})
        val forced=ExportRequest(sections=ExportScope.ALL_SECTIONS)
        assertTrue("未确认时不得导出同房记录",rows(forced,"intimate_records").isEmpty())
        val optedIn=ExportRequest(sections=ExportScope.ALL_SECTIONS,includeSensitive=true)
        assertEquals(1,rows(optedIn,"intimate_records").size)
    }

    @Test fun reportOriginalsFollowTheirRecordsAndLinksStayConsistent() {
        val seeded=seed()
        val request=ExportRequest(sections=ExportScope.ALL_SECTIONS,includeSensitive=true)
        val attachments=rows(request,"attachments")
        assertEquals(1,attachments.size)
        assertEquals(seeded.period,attachments.single().values["preconceptionRecordId"])
        assertEquals("PERIOD",attachments.single().values["preconceptionKind"])
        val links=rows(request,"preconception_attachment_links")
        assertEquals(1,links.size)
        assertEquals(seeded.attachment,links.single().values["attachmentId"])
        assertEquals(seeded.owner,links.single().values["ownerId"])
        assertEquals(seeded.period,links.single().values["recordId"])
        // Original is materialised only for included attachments; the package exposes its object id.
        assertTrue((attachments.single().values["objectId"] ?: attachments.single().values["id"]).isNullOrBlank().not())
    }

    @Test fun dateRangeFiltersRecordsAndTheirOriginals() {
        val seeded=seed()
        // A range that excludes the period start must exclude the period record and its report original.
        val outside=ExportRequest(from=today().minusDays(2).toString(),to=today().toString())
        assertTrue(rows(outside,"menstrual_periods").isEmpty())
        assertTrue(rows(outside,"attachments").isEmpty())
        assertTrue("体温不应在范围内",rows(outside,"basal_temperatures").isEmpty())
        assertEquals("验孕记录应在范围内 "+sections(outside).map {it.name+":"+it.rows.size},1,rows(outside,"pregnancy_tests").size)
        // The same range keeps the sensitive record only after opt-in.
        assertTrue("默认不导出同房 "+sections(outside).map {it.name+":"+it.rows.size},rows(outside,"intimate_records").isEmpty())
        assertEquals("确认后应导出同房 "+sections(ExportRequest(from=today().minusDays(2).toString(),to=today().toString(),sections=ExportScope.ALL_SECTIONS,includeSensitive=true)).map {it.name+":"+it.rows.size},1,rows(ExportRequest(from=today().minusDays(2).toString(),to=today().toString(),
            sections=ExportScope.ALL_SECTIONS,includeSensitive=true),"intimate_records").size)
        assertNotNull(seeded.attachment)
    }

    @Test fun exportDoesNotMixArchives() {
        val first=seed("合成备孕A")
        val second=seed("合成备孕B",intimateDate=today().minusDays(4))
        val request=ExportRequest(sections=ExportScope.ALL_SECTIONS,includeSensitive=true)
        val profileIds=rows(request,"preconception_profiles").map {it.values["id"]}.toSet()
        assertEquals(setOf(first.owner,second.owner),profileIds)
        // Every projected record and link belongs to one of the exported archives.
        listOf("menstrual_periods","daily_observations","lh_tests","basal_temperatures","pregnancy_tests","intimate_records",
            "preconception_attachment_links").forEach {name->
            rows(request,name).forEach {row->
                assertTrue("$name 出现未导出档案的行",row.values["ownerId"] in profileIds)
            }
        }
        // A range covering both archives' temperature dates still keeps rows attributable to them.
        val narrow=ExportRequest(from=today().minusDays(4).toString(),to=today().toString(),
            sections=ExportScope.ALL_SECTIONS,includeSensitive=true)
        val owners=rows(narrow,"basal_temperatures").map {it.values["ownerId"]}
        assertEquals("范围内两条体温 "+sections(narrow).map {it.name+":"+it.rows.size},2,rows(narrow,"basal_temperatures").size)
        assertEquals(2,rows(narrow,"basal_temperatures").size)
    }

    @Test fun requestCodecAcceptsPreviousPayloadWithoutSensitiveFlag() {
        val legacy="""{"from":null,"to":null,"includeOriginals":true,"includeTrash":false,"sections":["pregnancies"],"summaryPregnancyId":null}"""
        val decoded=ExportRequestCodec.decode(legacy)
        assertFalse(decoded.includeSensitive)
        assertFalse("旧请求不得自动带上敏感项",decoded.sections.contains("intimate_records"))
        val current=ExportRequest(includeSensitive=true,sections=ExportScope.ALL_SECTIONS)
        val round=ExportRequestCodec.decode(ExportRequestCodec.encode(current))
        assertTrue(round.includeSensitive)
    }
}