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
import java.time.LocalDate
import java.util.UUID

/**
 * B08 attachment ownership: one encrypted original per file, ordered link rows per record, and a link
 * removal that never deletes another record's access or the stored original.
 */
@RunWith(AndroidJUnit4::class)
class PreconceptionAttachmentTest {
    private val base get()=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var root: File
    private lateinit var db: JournalDatabase
    private lateinit var importer: DocumentImporter
    private lateinit var repo: PreconceptionRepository
    private val sources=mutableListOf<File>()

    @Before fun setUp() {
        root=File(base.cacheDir,"pre-attach-${UUID.randomUUID()}").apply {mkdirs()}
        val context=object: ContextWrapper(base) {
            override fun getNoBackupFilesDir()=root
            override fun getPackageName()="${base.packageName}.fixture"
        }
        db=JournalDatabase.open(base,File(root,"test.db"),VaultCrypto.randomKey())
        importer=DocumentImporter(context,db,VaultMaterial(UUID.randomUUID().toString(),VaultCrypto.randomKey()),Clock.systemUTC())
        repo=PreconceptionRepository(db,Clock.systemUTC())
    }
    @After fun tearDown() {
        runBlocking {importer.shutdown()}
        db.close();sources.forEach {it.delete()};root.deleteRecursively()
    }
    private fun source(): android.net.Uri {
        val bitmap=Bitmap.createBitmap(20,20,Bitmap.Config.ARGB_8888).apply {eraseColor(android.graphics.Color.RED)}
        val file=File(base.cacheDir,"capture/${UUID.randomUUID()}.png").apply {parentFile!!.mkdirs()}
        file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        sources+file
        return FileProvider.getUriForFile(base,"${base.packageName}.capture",file)
    }
    private suspend fun lhRecord(owner: String): String =
        repo.saveLhTest(PreconceptionSave(owner),LhTestData(date=LocalDate.now().minusDays(1).toString(),
            time="08:00",zoneId="Asia/Shanghai",result="POSITIVE"))

    @Test fun attachmentOwnsTheRecordAndAppearsOnlyThroughItsLink()=runBlocking {
        val owner=repo.createProfile("合成备孕",LocalDate.now().minusDays(10).toString())
        val record=lhRecord(owner)
        importer.enqueueForRecord("LH",record,listOf(source()),schedule=false)
        val id=db.journalDao().pendingImports().single().id
        importer.process(id)
        val attachment=requireNotNull(db.journalDao().attachment(id))
        assertEquals("LH",attachment.preconceptionKind)
        assertEquals(record,attachment.preconceptionRecordId)
        assertNull(attachment.visitId);assertNull(attachment.medicationId)
        assertEquals("image/png",attachment.mime)
        val links=db.preconceptionDao().attachmentLinks("LH",record)
        assertEquals(1,links.size);assertEquals(id,links.single().attachmentId);assertEquals(owner,links.single().ownerId)
        // The encrypted original is authenticated before preview is handed out.
        val preview=importer.openPreview(id)
        assertTrue(preview.file.exists());preview.close();assertFalse(preview.file.exists())
    }

    @Test fun secondRecordSharesTheOriginalWithoutCopyingIt()=runBlocking {
        val owner=repo.createProfile("合成备孕",LocalDate.now().minusDays(10).toString())
        val first=lhRecord(owner)
        val second=repo.saveObservation(PreconceptionSave(owner),ObservationData(LocalDate.now().minusDays(2).toString(),note="合成观察"))
        importer.enqueueForRecord("LH",first,listOf(source()),schedule=false)
        val id=db.journalDao().pendingImports().single().id
        importer.process(id)
        repo.linkAttachment("OBSERVATION",second,id)
        assertEquals(1,db.preconceptionDao().attachmentLinks("OBSERVATION",second).size)
        assertEquals(1,db.journalDao().allAttachments().size)
        assertEquals(attachmentCipherSize(id),db.journalDao().allAttachments().single().cipherSize)
        repo.unlinkAttachment("OBSERVATION",second,id)
        assertNotNull(db.preconceptionDao().attachmentLink("OBSERVATION",second,id)?.deletedAt)
        // The owner record keeps its own link and the stored original is untouched.
        assertEquals(1,db.preconceptionDao().attachmentLinks("LH",first).size)
        assertNull(db.journalDao().attachment(id)?.deletedAt)
        assertNotNull(importer.openPreview(id).also {it.close()})
    }

    @Test fun otherArchiveCannotLinkTheFileAndDeletedRecordHidesItsLinks()=runBlocking {
        val owner=repo.createProfile("合成备孕A",LocalDate.now().minusDays(10).toString())
        val other=repo.createProfile("合成备孕B",LocalDate.now().minusDays(10).toString())
        val first=lhRecord(owner)
        importer.enqueueForRecord("LH",first,listOf(source()),schedule=false)
        val id=db.journalDao().pendingImports().single().id
        importer.process(id)
        val foreign=repo.saveObservation(PreconceptionSave(other),ObservationData(LocalDate.now().minusDays(2).toString(),note="另一方"))
        assertTrue(runCatching {repo.linkAttachment("OBSERVATION",foreign,id)}.isFailure)
        assertNull(db.preconceptionDao().attachmentLink("OBSERVATION",foreign,id))
        repo.deleteRecord("LH",first,1)
        val link=db.preconceptionDao().attachmentLink("LH",first,id)
        assertNotNull(link?.deletedAt)
        // B08 新契约：没有其他记录关联的独占资料随记录进入回收站（批次可恢复/可清理）。
        val batch=db.journalDao().pendingDeletionBatches().single {it.kind=="LH"}
        assertNotNull(db.journalDao().attachment(id)?.deletedAt)
        assertEquals(batch.id,db.journalDao().attachment(id)?.deletionBatchId)
        // 恢复批次后记录与资料一同回到可用状态。
        val trash=cn.yunji.journal.data.TrashRepository(db,importer,java.time.Clock.systemUTC())
        trash.restore(batch.id)
        assertNull(db.journalDao().attachment(id)?.deletedAt)
        assertNull(db.preconceptionDao().lhTest(first)?.deletedAt)
        assertNotNull(importer.openPreview(id).also {it.close()})
    }

    @Test fun importingIntoMissingRecordOrWrongKindIsRejected()=runBlocking {
        val owner=repo.createProfile("合成备孕",LocalDate.now().minusDays(10).toString())
        val uri=source()
        assertTrue(runCatching {importer.enqueueForRecord("LH","missing-record",listOf(uri),schedule=false)}.isFailure)
        assertTrue(runCatching {importer.enqueueForRecord("VISIT","$owner",listOf(uri),schedule=false)}.isFailure)
        assertEquals(0,db.journalDao().allImportJobs().size)
    }

    private suspend fun attachmentCipherSize(id: String): Long = requireNotNull(db.journalDao().attachment(id)).cipherSize
}
