package cn.yunji.journal

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yunji.journal.core.database.JournalDatabase
import cn.yunji.journal.core.security.VaultCrypto
import cn.yunji.journal.core.security.VaultMaterial
import cn.yunji.journal.data.*
import cn.yunji.journal.domain.ReminderEvent
import cn.yunji.journal.domain.ReminderRules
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
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

/**
 * D02: preconception drafts and attachment previews live only in encrypted storage; locking clears
 * decrypted previews; reminders never put record type or content on the lock screen.
 */
@RunWith(AndroidJUnit4::class)
class PreconceptionPrivacyTest {
    private val clock=Clock.fixed(Instant.parse("2026-11-18T12:00:00Z"),ZoneOffset.UTC)
    private lateinit var root: File
    private lateinit var dbFile: File
    private lateinit var db: JournalDatabase
    private lateinit var repo: JournalRepository
    private lateinit var importer: DocumentImporter
    private val sources=mutableListOf<File>()
    private val base get()=ApplicationProvider.getApplicationContext<Context>()
    private fun today()=LocalDate.now(clock.withZone(ZoneOffset.UTC))

    @Before fun setUp() {
        root=File(base.cacheDir,"ttc-privacy-${UUID.randomUUID()}").apply {mkdirs()}
        val context=object: ContextWrapper(base) {
            override fun getNoBackupFilesDir()=root
            override fun getPackageName()="${base.packageName}.fixture"
        }
        dbFile=File(root,"test.db")
        db=JournalDatabase.open(base,dbFile,VaultCrypto.randomKey())
        repo=JournalRepository(db,clock)
        importer=DocumentImporter(context,db,VaultMaterial(UUID.randomUUID().toString(),VaultCrypto.randomKey()),clock)
    }
    @After fun tearDown() {
        runBlocking{importer.shutdown()}
        db.close();sources.forEach {it.delete()};root.deleteRecursively()
    }
    private fun source(): android.net.Uri {
        val bitmap=Bitmap.createBitmap(24,24,Bitmap.Config.ARGB_8888).apply {eraseColor(android.graphics.Color.MAGENTA)}
        val file=File(base.cacheDir,"capture/${UUID.randomUUID()}.png").apply {parentFile!!.mkdirs()}
        file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        sources+file
        return FileProvider.getUriForFile(base,"${base.packageName}.capture",file)
    }
    private fun rawDbBytes(): ByteArray = dbFile.readBytes()
    private fun contains(bytes: ByteArray,text: String): Boolean {
        val needle=text.toByteArray(Charsets.UTF_8)
        outer@ for(i in 0..bytes.size-needle.size) {
            for(j in needle.indices) if(bytes[i+j]!=needle[j]) continue@outer
            return true
        }
        return false
    }

    @Test fun draftTextExistsOnlyInsideTheEncryptedDatabaseAndIsCleared()=runBlocking {
        val marker="草稿私密标记PRIVACY-DRAFT-7731"
        repo.saveDraft("preconceptionPeriod","new:synthetic", """{"note":"$marker"}""")
        assertNotNull(db.journalDao().draft("preconceptionPeriod","new:synthetic"))
        val atRest=rawDbBytes()
        assertFalse("SQLCipher 库文件中不应出现明文草稿",contains(atRest,marker))
        assertFalse("SQLCipher 库文件中不应出现明文标记片段",contains(atRest,"PRIVACY-DRAFT"))
        repo.clearDraft("preconceptionPeriod","new:synthetic")
        assertNull(db.journalDao().draft("preconceptionPeriod","new:synthetic"))
        assertFalse(contains(rawDbBytes(),marker))
    }

    @Test fun attachmentPreviewPlaintextDisappearsOnLockAndOnClose()=runBlocking {
        val owner=repo.preconception.createProfile("合成备孕",today().minusDays(10).toString())
        val record=repo.preconception.savePeriod(PreconceptionSave(owner),PeriodData(today().minusDays(3).toString(),null))
        importer.enqueueForRecord("PERIOD",record,listOf(source()),schedule=false)
        val id=db.journalDao().pendingImports().single().id
        importer.process(id)
        // Opening a preview materializes a decrypted file; locking must delete every preview.
        val preview=importer.openPreview(id)
        assertTrue(preview.file.exists())
        val previewPath=preview.file.absolutePath
        importer.clearPreviews()
        assertFalse("锁定清理后不应保留解密预览：$previewPath",File(previewPath).exists())
        // The encrypted original is intact and can be previewed again, then cleaned on close.
        val again=importer.openPreview(id)
        assertTrue(again.file.exists());again.close()
        assertFalse(File(previewPath).exists())
        assertNotNull(db.journalDao().attachment(id))
    }

    @Test fun reminderNotificationNeverShowsTypeOrContentOnTheLockScreen() {
        val marker="测体温私密标记"
        val event=ReminderEvent(
            key="CUSTOM:privacy-test:${today()}",pregnancyId="owner",targetType="CUSTOM",targetId="reminder",
            triggerAt=System.currentTimeMillis()+60_000,title="自定义提醒",body=marker,
            publicBody="孕迹提醒：有一条待查看记录",
        )
        assertFalse("公开文案不能包含记录内容",event.publicBody.contains(marker))
        assertFalse("公开文案不能包含记录类型",event.publicBody.contains("体温"))
        // A preconception visit event also uses neutral public text and a neutral title.
        val visitEvent=ReminderRules.visitEvent(
            cn.yunji.journal.core.database.VisitEntity("v1","owner",today().toString(),"09:00",ZoneId.systemDefault().id,
                items="孕前检查",reminderDate=today().toString(),reminderTime="09:00",createdAt=1,updatedAt=1),
            0L,Long.MAX_VALUE,ZoneId.systemDefault(),preconception=true)!!
        assertEquals("就诊提醒",visitEvent.title)
        assertFalse(visitEvent.publicBody.contains("产检"))
        assertFalse(visitEvent.publicBody.contains("孕前检查"))
        // Posting keeps generic text on the notification itself and the public version only.
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(base.packageName,Manifest.permission.POST_NOTIFICATIONS)
        val manager=base.getSystemService(NotificationManager::class.java)
        manager.cancelAll()
        val notifier=ReminderNotifier(base)
        assertTrue(notifier.post(event,store()))
        // Notification posting is async; poll briefly and read only the system-exposed text.
        val notificationId=cn.yunji.journal.data.ReminderContract.notificationId(event.key)
        var posted: android.service.notification.StatusBarNotification?=null
        val deadline=System.currentTimeMillis()+5_000
        while(System.currentTimeMillis()<deadline) {
            posted=manager.activeNotifications.firstOrNull {it.id==notificationId}
            if(posted!=null)break
            Thread.sleep(100)
        }
        assertNotNull("通知未投递",posted)
        assertEquals(Notification.VISIBILITY_PRIVATE,posted!!.notification.visibility)
        val text=posted.notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?:""
        assertEquals("打开孕迹解锁后查看",text)
        val publicText=posted.notification.publicVersion?.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?:""
        assertEquals(event.publicBody,publicText)
        assertFalse(publicText.contains(marker))
        notifier.cancel(event.key)
        manager.cancelAll()
        notifier.cancel(event.key)
    }

    private fun store(): Long=cn.yunji.journal.data.ReminderStore(base).nextGeneration()
}