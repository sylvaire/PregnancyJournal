package cn.yunji.journal

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yunji.journal.core.database.JournalDatabase
import cn.yunji.journal.core.security.VaultCrypto
import cn.yunji.journal.core.security.VaultMaterial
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
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.UUID

/**
 * B08: the six preconception record kinds enter the global trash as their own deletion batches —
 * restorable with original values (and their hidden file links), and purgeable to tombstones while
 * shared originals survive for other records. Preconception-owned shared rows (visit) restore through
 * the same trash now that ownership checks accept a care root.
 */
@RunWith(AndroidJUnit4::class)
class PreconceptionTrashTest {
    private val clock=Clock.fixed(Instant.parse("2026-11-18T12:00:00Z"),ZoneOffset.UTC)
    private val base get()=ApplicationProvider.getApplicationContext<Context>()
    private lateinit var root: File
    private lateinit var db: JournalDatabase
    private lateinit var repo: JournalRepository
    private lateinit var importer: DocumentImporter
    private lateinit var trash: TrashRepository
    private val sources=mutableListOf<File>()
    private fun today()=LocalDate.now(clock.withZone(ZoneOffset.UTC))
    private suspend fun fails(block: suspend ()->Unit) {assertTrue(runCatching {block()}.isFailure)}

    @Before fun setUp() {
        root=File(base.cacheDir,"ttc-trash-${UUID.randomUUID()}").apply {mkdirs()}
        val wrapped=object: ContextWrapper(base) {
            override fun getNoBackupFilesDir()=root
            override fun getPackageName()="${base.packageName}.fixture"
        }
        db=JournalDatabase.open(base,File(root,"test.db"),VaultCrypto.randomKey())
        repo=JournalRepository(db,clock)
        importer=DocumentImporter(wrapped,db,VaultMaterial(UUID.randomUUID().toString(),VaultCrypto.randomKey()),clock)
        trash=TrashRepository(db,importer,clock)
    }
    @After fun tearDown() {
        runBlocking{importer.shutdown()}
        db.close();sources.forEach {it.delete()};root.deleteRecursively()
    }
    private fun source(): android.net.Uri {
        val bitmap=Bitmap.createBitmap(14,14,Bitmap.Config.ARGB_8888).apply {eraseColor(android.graphics.Color.RED)}
        val file=File(base.cacheDir,"capture/${UUID.randomUUID()}.png").apply {parentFile!!.mkdirs()}
        file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        sources+file
        return FileProvider.getUriForFile(base,"${base.packageName}.capture",file)
    }
    private fun seed(): String = runBlocking {
        val owner=repo.preconception.createProfile("合成回收站",today().minusDays(30).toString())
        repo.preconception.savePeriod(PreconceptionSave(owner),PeriodData(today().minusDays(9).toString(),today().minusDays(5).toString(),note="回收站备注"))
        owner
    }

    @Test fun deletedPeriodEntersTrashRestoresWithValuesAndPurgesToTombstone()=runBlocking {
        val owner=seed()
        val id=db.preconceptionDao().allPeriods().single {it.ownerId==owner}.id
        repo.preconception.deleteRecord("PERIOD",id,revisionOf("PERIOD",id))
        // 批次已创建且带标题进入全局回收站。
        val batch=db.journalDao().pendingDeletionBatches().single()
        assertEquals("PERIOD",batch.kind);assertEquals(id,batch.rootId)
        val row=trash.batches.first().single()
        assertEquals("月经记录 · ${today().minusDays(9)}",row.title)
        // 恢复：原值与修订号递增。
        trash.restore(batch.id)
        val restored=db.preconceptionDao().period(id)!!
        assertNull(restored.deletedAt);assertNull(restored.deletionBatchId)
        assertEquals(today().minusDays(9).toString(),restored.startDate)
        assertEquals("回收站备注",restored.note)
        assertEquals("RESTORED",db.journalDao().deletionBatch(batch.id)?.state)
        // 再次删除后彻底清理：墓碑保留但内容清空。
        repo.preconception.deleteRecord("PERIOD",id,restored.revision)
        val second=db.journalDao().pendingDeletionBatches().single()
        trash.purge(second.id)
        trash.resume()
        val purged=db.preconceptionDao().period(id)!!
        assertNotNull(purged.deletedAt)
        assertEquals("1970-01-01",purged.startDate);assertNull(purged.endDate);assertEquals("",purged.note)
        assertEquals("PURGED",db.journalDao().deletionBatch(second.id)?.state)
    }

    @Test fun observationRestoreRefusesWhenTheDayIsTakenAndTemperaturePrimaryComesBack()=runBlocking {
        val owner=seed()
        val day=today().minusDays(3).toString()
        val first=repo.preconception.saveObservation(PreconceptionSave(owner),ObservationData(day,flow="HEAVY",note="原观察"))
        repo.preconception.deleteRecord("OBSERVATION",first,revisionOf("OBSERVATION",first))
        // 删除释放了当天的唯一性，可再记一条新的观察。
        val replacement=repo.preconception.saveObservation(PreconceptionSave(owner),ObservationData(day,pain="MILD"))
        val batch=db.journalDao().pendingDeletionBatches().single {it.kind=="OBSERVATION"}
        fails {trash.restore(batch.id)} // 这一天已有新的观察，拒绝恢复
        repo.preconception.deleteRecord("OBSERVATION",replacement,revisionOf("OBSERVATION",replacement))
        trash.restore(batch.id)
        val restored=db.preconceptionDao().observation(first)!!
        assertEquals(day,restored.activeDate);assertNull(restored.deletedAt)
        assertEquals("HEAVY",restored.flow);assertEquals("原观察",restored.note)

        // 体温主记录随删除释放、随恢复回归（当天没有更新的实测）。
        val temp=repo.preconception.saveTemperature(PreconceptionSave(owner),
            TemperatureData(day,"07:00","Asia/Shanghai",value="36.50",makePrimary=true))
        assertEquals(temp,db.preconceptionDao().primary(owner,day)?.recordId)
        repo.preconception.deleteRecord("TEMPERATURE",temp,revisionOf("TEMPERATURE",temp))
        assertNull(db.preconceptionDao().primary(owner,day)?.recordId)
        val tempBatch=db.journalDao().pendingDeletionBatches().single {it.kind=="TEMPERATURE"}
        trash.restore(tempBatch.id)
        assertEquals(temp,db.preconceptionDao().primary(owner,day)?.recordId)
        assertEquals("36.50",db.preconceptionDao().temperature(temp)?.decimalValue)
    }

    @Test fun sharedOriginalsSurvivePurgeWhileExclusiveDocumentsAreRemoved()=runBlocking {
        val owner=seed()
        val period=db.preconceptionDao().allPeriods().single()
        val observation=repo.preconception.saveObservation(PreconceptionSave(owner),ObservationData(today().minusDays(2).toString(),note="共享载体"))
        // 独占资料：只挂在月经记录上。
        importer.enqueueForRecord("PERIOD",period.id,listOf(source()),schedule=false)
        importer.process(db.journalDao().pendingImports().single {it.preconceptionRecordId==period.id}.id)
        val exclusive=db.journalDao().allAttachments().single {it.preconceptionRecordId==period.id}
        // 共享资料：挂在月经记录上，同时关联到观察记录。
        importer.enqueueForRecord("PERIOD",period.id,listOf(source()),schedule=false)
        importer.process(db.journalDao().pendingImports().single {it.preconceptionKind=="PERIOD" && it.id!=exclusive.id}.id)
        val shared=db.journalDao().allAttachments().single {it.preconceptionRecordId==period.id && it.id!=exclusive.id}
        repo.preconception.linkAttachment("OBSERVATION",observation,shared.id)
        assertEquals(1,db.preconceptionDao().attachmentLinks("OBSERVATION",observation).size)

        repo.preconception.deleteRecord("PERIOD",period.id,period.revision)
        // 独占资料随记录进入回收站；共享资料保持可用并保留另一记录的关联。
        assertNotNull(db.journalDao().attachment(exclusive.id)?.deletedAt)
        assertNull(db.journalDao().attachment(shared.id)?.deletedAt)
        assertEquals(1,db.preconceptionDao().attachmentLinks("OBSERVATION",observation).size)

        val batch=db.journalDao().pendingDeletionBatches().single {it.kind=="PERIOD"}
        trash.purge(batch.id);trash.resume()
        // 独占原件被移除，共享原件仍在且观察记录的链接未受影响。
        assertNull(db.journalDao().attachment(exclusive.id))
        val surviving=db.journalDao().attachment(shared.id)!!
        assertNull(surviving.deletedAt)
        assertEquals(1,db.preconceptionDao().attachmentLinks("OBSERVATION",observation).size)
        // 被清理记录的关联行被永久移除。
        assertTrue(db.preconceptionDao().allLinks("PERIOD",period.id).isEmpty())
        assertEquals("PURGED",db.journalDao().deletionBatch(batch.id)?.state)
        // 清理后所属记录是墓碑：预览按归属校验正确拒绝，但共享原件文件仍在，供观察记录的链接继续使用。
        assertTrue(runCatching {importer.openPreview(shared.id)}.isFailure)
        val storePath=File(importer.objectDirectory,"${surviving.objectId ?: surviving.id}.bin")
        assertTrue("共享原件应保留在加密存储",storePath.isFile)
    }

    @Test fun preconceptionOwnedSharedRowsRestoreThroughTheTrash()=runBlocking {
        val owner=seed()
        val visit=repo.saveVisit(null,owner,today().plusDays(3),null,"合成医院","孕前检查","")
        trash.delete("VISIT",visit)
        assertNotNull(db.journalDao().visit(visit)?.deletedAt)
        // 备孕归属的就诊不再被“请先恢复所属孕期”挡住，可恢复且状态保持待就诊。
        trash.restore(db.journalDao().pendingDeletionBatches().single {it.kind=="VISIT"}.id)
        val restored=db.journalDao().visit(visit)!!
        assertNull(restored.deletedAt);assertEquals("SCHEDULED",restored.status)
        assertEquals("合成医院",restored.hospital)
    }

    @Test fun backupCaptureAcceptsSoftDeletedPreconceptionRecordsWithTheirBatches()=runBlocking {
        val owner=seed()
        val id=repo.preconception.saveLhTest(PreconceptionSave(owner),
            LhTestData(today().minusDays(1).toString(),"08:00","Asia/Shanghai",result="POSITIVE"))
        repo.preconception.deleteRecord("LH",id,revisionOf("LH",id))
        // 携带回收站批次的快照通过完整关系校验（备份可导出）。
        val material=VaultMaterial(UUID.randomUUID().toString(),VaultCrypto.randomKey())
        val snapshotImporter=DocumentImporter(object: ContextWrapper(base) {
            override fun getNoBackupFilesDir()=root
        },db,material,clock)
        val pinned=snapshotImporter.objectProtection.capture(material.id,UUID.randomUUID().toString(),1,clock.millis())
        try { assertNotNull(pinned.snapshot.deletionBatches.single {it.kind=="LH"}) }
        finally { pinned.release() }
        runBlocking { }
        // 恢复路径照常工作。
        trash.restore(db.journalDao().pendingDeletionBatches().single {it.kind=="LH"}.id)
        assertEquals("POSITIVE",db.preconceptionDao().lhTest(id)?.result)
        assertNull(db.preconceptionDao().lhTest(id)?.deletedAt)
    }

    private suspend fun revisionOf(kind: String,id: String): Long = when(kind) {
        "PERIOD"->requireNotNull(db.preconceptionDao().period(id)).revision
        "OBSERVATION"->requireNotNull(db.preconceptionDao().observation(id)).revision
        "LH"->requireNotNull(db.preconceptionDao().lhTest(id)).revision
        "TEMPERATURE"->requireNotNull(db.preconceptionDao().temperature(id)).revision
        "INTIMATE"->requireNotNull(db.preconceptionDao().intimate(id)).revision
        "PREGNANCY_TEST"->requireNotNull(db.preconceptionDao().pregnancyTest(id)).revision
        else->error("unreachable")
    }
}
