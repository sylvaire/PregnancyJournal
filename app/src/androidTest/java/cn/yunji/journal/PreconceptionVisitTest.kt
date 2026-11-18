package cn.yunji.journal

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yunji.journal.core.database.*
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
 * C04: visits (pre-pregnancy check) belong to a care root. A preconception visit has no pregnancy-age
 * snapshot and no pregnancy row, while the pregnancy path keeps its gestational days.
 */
@RunWith(AndroidJUnit4::class)
class PreconceptionVisitTest {
    private val clock=Clock.fixed(Instant.parse("2026-11-18T12:00:00Z"),ZoneOffset.UTC)
    private lateinit var root: File
    private lateinit var db: JournalDatabase
    private lateinit var repo: JournalRepository
    private lateinit var importer: DocumentImporter
    private val sources=mutableListOf<File>()
    private val base get()=ApplicationProvider.getApplicationContext<Context>()
    private fun today()=LocalDate.now(clock.withZone(ZoneOffset.UTC))

    @Before fun setUp() {
        root=File(base.cacheDir,"ttc-visit-${UUID.randomUUID()}").apply {mkdirs()}
        val context=object: ContextWrapper(base) {
            override fun getNoBackupFilesDir()=root
            override fun getPackageName()="${base.packageName}.fixture"
        }
        db=JournalDatabase.open(base,File(root,"test.db"),VaultCrypto.randomKey())
        repo=JournalRepository(db,clock)
        importer=DocumentImporter(context,db,VaultMaterial(UUID.randomUUID().toString(),VaultCrypto.randomKey()),clock)
    }
    @After fun tearDown() {
        runBlocking{importer.shutdown()}
        db.close();sources.forEach {it.delete()};root.deleteRecursively()
    }
    private fun source(): android.net.Uri {
        val bitmap=Bitmap.createBitmap(24,24,Bitmap.Config.ARGB_8888).apply {eraseColor(android.graphics.Color.GREEN)}
        val file=File(base.cacheDir,"capture/${UUID.randomUUID()}.png").apply {parentFile!!.mkdirs()}
        file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        sources+file
        return FileProvider.getUriForFile(base,"${base.packageName}.capture",file)
    }

    @Test fun preconceptionVisitHasNoPregnancyRowOrGestationalAge()=runBlocking {
        val owner=repo.preconception.createProfile("合成备孕",today().minusDays(20).toString())
        assertNull(db.journalDao().pregnancy(owner))
        val id=repo.saveVisit(null,owner,today().plusDays(2),LocalTime.of(9,0),"合成医院","孕前咨询","空腹")
        val row=requireNotNull(db.journalDao().visit(id))
        assertEquals(owner,row.pregnancyId)
        assertEquals("SCHEDULED",row.status)
        assertNull("备孕就诊不写孕周快照",row.gestationalDays)
        assertNull("备孕就诊不挂孕期日期依据",row.dateRevisionId)
        assertEquals("孕前咨询",row.items)
        assertEquals("空腹",row.preparation)
        // Editing keeps the same identity and stays date-only.
        repo.saveVisit(id,owner,today().plusDays(3),null,"合成医院","孕前检查","空腹")
        assertEquals(today().plusDays(3).toString(),db.journalDao().visit(id)?.scheduledDate)
        assertNull(db.journalDao().visit(id)?.gestationalDays)
    }

    @Test fun visitLifecycleWorksForPreconceptionArchive()=runBlocking {
        val owner=repo.preconception.createProfile("合成备孕",today().minusDays(20).toString())
        val scheduled=repo.saveVisit(null,owner,today().plusDays(1),null,"合成医院","孕前检查","")
        repo.setVisitCancelled(scheduled,true)
        assertEquals("CANCELLED",db.journalDao().visit(scheduled)?.status)
        repo.setVisitCancelled(scheduled,false)
        assertEquals("SCHEDULED",db.journalDao().visit(scheduled)?.status)
        repo.completeVisit(scheduled,today(),"补充叶酸，三月后复查",null,"合成医院","结果正常")
        val done=requireNotNull(db.journalDao().visit(scheduled))
        assertEquals("COMPLETED",done.status)
        assertEquals(today().toString(),done.actualDate)
        assertEquals("补充叶酸，三月后复查",done.advice)
        assertEquals("结果正常",done.actualResult)
        assertNull(done.gestationalDays)
        // Reminder can be set for a later appointment in this archive.
        val later=repo.saveVisit(null,owner,today().plusDays(30),LocalTime.of(9,30),"合成医院","复查","")
        repo.setVisitReminder(later,today().plusDays(29).toString(),"18:00")
        assertEquals(today().plusDays(29).toString(),db.journalDao().visit(later)?.reminderDate)
        repo.clearVisitReminder(later)
        assertNull(db.journalDao().visit(later)?.reminderDate)
    }

    @Test fun pregnancyVisitStillStoresGestationalDays()=runBlocking {
        val lmp=today().minusDays(70)
        val pregnancy=repo.savePregnancy(null,"合成孕期",lmp,null,"","")
        val id=repo.saveVisit(null,pregnancy,today().plusDays(3),null,"合成医院","产检","")
        val row=requireNotNull(db.journalDao().visit(id))
        assertEquals(73L,row.gestationalDays)
        assertNotNull(row.dateRevisionId)
    }

    @Test fun reportsAttachToAPreconceptionVisitAndPreviewDecrypts()=runBlocking {
        val owner=repo.preconception.createProfile("合成备孕",today().minusDays(20).toString())
        val visit=repo.saveVisit(null,owner,today(),null,"合成医院","孕前检查","")
        importer.enqueue(visit,listOf(source()),schedule=false)
        val id=db.journalDao().pendingImports().single().id
        importer.process(id)
        val attachment=requireNotNull(db.journalDao().attachment(id))
        assertEquals(visit,attachment.visitId)
        assertNull(attachment.preconceptionRecordId)
        assertEquals("image/png",attachment.mime)
        val preview=importer.openPreview(id)
        assertTrue(preview.file.exists());preview.close();assertFalse(preview.file.exists())
    }

    @Test fun deletingTheArchiveStopsNewVisitWrites()=runBlocking {
        val owner=repo.preconception.createProfile("合成备孕",today().minusDays(20).toString())
        val existing=repo.saveVisit(null,owner,today(),null,"合成医院","孕前检查","")
        db.journalWrite {
            db.preconceptionDao().putProfile(requireNotNull(db.preconceptionDao().profile(owner)).copy(deletedAt=1))
        }
        assertTrue(runCatching {repo.saveVisit(null,owner,today().plusDays(1),null,"合成医院","不应写入","")}.isFailure)
        assertNull(db.journalDao().visit(existing)?.let {null})
        assertNotNull(db.journalDao().visit(existing))
    }
}
