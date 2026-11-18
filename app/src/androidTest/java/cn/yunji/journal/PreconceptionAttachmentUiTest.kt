package cn.yunji.journal

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.content.FileProvider
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import cn.yunji.journal.core.database.JournalDatabase
import cn.yunji.journal.core.designsystem.PregnancyTheme
import cn.yunji.journal.core.security.VaultCrypto
import cn.yunji.journal.core.security.VaultMaterial
import cn.yunji.journal.data.*
import cn.yunji.journal.feature.*
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.util.UUID

/** B08 attachment UI: an imported file is listed inside its own record and can be removed from view. */
class PreconceptionAttachmentUiTest {
    @get:Rule val ui=createAndroidComposeRule<ComponentActivity>()
    private lateinit var root: File
    private lateinit var db: JournalDatabase
    private lateinit var importer: DocumentImporter
    private lateinit var repo: JournalRepository
    private lateinit var model: JournalViewModel
    private lateinit var current: MutableState<JournalViewModel>
    private val sources=mutableListOf<File>()
    private val base get()=ApplicationProvider.getApplicationContext<Context>()
    private val preferences=object: ActivePregnancyPreferences {
        override val activePregnancy=MutableStateFlow<String?>(null)
        override val activePreconception=MutableStateFlow<String?>(null)
        override suspend fun selectPregnancy(id: String){activePregnancy.value=id;activePreconception.value=null}
        override suspend fun selectPreconception(id: String?){activePreconception.value=id}
    }
    @Before fun setUp() {
        root=File(base.cacheDir,"pre-attach-ui-${UUID.randomUUID()}").apply {mkdirs()}
        val context=object: ContextWrapper(base) {
            override fun getNoBackupFilesDir()=root
            override fun getPackageName()="${base.packageName}.fixture"
        }
        db=JournalDatabase.open(base,File(root,"test.db"),VaultCrypto.randomKey())
        importer=DocumentImporter(context,db,VaultMaterial(UUID.randomUUID().toString(),VaultCrypto.randomKey()),Clock.systemDefaultZone())
        repo=JournalRepository(db,Clock.systemDefaultZone())
        model=JournalViewModel(repo,SavedStateHandle(),preferences,documentImporter=dagger.Lazy {importer})
        current=mutableStateOf(model)
        ui.setContent {PregnancyTheme {key(current.value){JournalApp(current.value)}}}
        ui.waitUntil(10_000) {ui.onAllNodesWithTag("welcome-list").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun close() {
        // Tear down the composition first so no DAO flow queries a closed database.
        runCatching {ui.activityRule.scenario.close()}
        model.viewModelScope.cancel();runBlocking {importer.shutdown()}
        db.close();sources.forEach {it.delete()};root.deleteRecursively()
    }
    private fun waitTag(tag: String){ui.waitUntil(10_000){ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()};ui.waitForIdle()}
    private fun settle(){ui.waitForIdle();ui.mainClock.advanceTimeBy(450);ui.waitForIdle()}
    private fun capture(name: String) {
        val out=File(base.getExternalFilesDir(null),"verification/ttc-b08/$name.png").apply {parentFile!!.mkdirs()}
        out.outputStream().use {ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    private fun source(): android.net.Uri {
        val bitmap=Bitmap.createBitmap(40,30,Bitmap.Config.ARGB_8888).apply {eraseColor(android.graphics.Color.BLUE)}
        val file=File(base.cacheDir,"capture/${UUID.randomUUID()}.png").apply {parentFile!!.mkdirs()}
        file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        sources+file
        return FileProvider.getUriForFile(base,"${base.packageName}.capture",file)
    }

    @Test fun importedFileIsListedInItsRecordAndCanBeRemovedFromView() {
        val owner=runBlocking {repo.preconception.createProfile("合成备孕",LocalDate.now().minusDays(10).toString())}
        val record=runBlocking {repo.preconception.saveLhTest(PreconceptionSave(owner),
            LhTestData(date=LocalDate.now().minusDays(1).toString(),time="08:00",zoneId="Asia/Shanghai",result="POSITIVE"))}
        runBlocking {
            importer.enqueueForRecord("LH",record,listOf(source()),schedule=false)
            importer.process(db.journalDao().pendingImports().single().id)
        }
        val attachmentId=runBlocking {db.journalDao().allAttachments().single().id}
        ui.waitUntil(10_000){model.state.value.activePreconception?.id==owner}
        ui.onNodeWithText("记录",substring=false).performClick();settle()
        ui.waitUntil(10_000){model.preconceptionRecords.value.lhTests.any {it.id==record}}
        waitTag("preconception-records-list")
        ui.onNodeWithTag("preconception-records-list").performScrollToNode(hasTestTag("pre-lh-$record"))
        ui.onNodeWithTag("pre-lh-$record").performClick();waitTag("lh-editor-list")
        ui.onNodeWithTag("lh-editor-list").performScrollToNode(hasTestTag("record-attachment-$attachmentId"))
        ui.onNodeWithTag("record-attachment-$attachmentId").assertExists()
        ui.onNodeWithTag("add-record-attachment").assertExists()
        capture("05-record-attachment")
        ui.onNodeWithTag("lh-editor-list").performScrollToNode(hasTestTag("record-attachment-$attachmentId"))
        // Removing from view only deletes the link row; the encrypted original and its owner stay intact.
        ui.runOnIdle {runBlocking {repo.preconception.unlinkAttachment("LH",record,attachmentId)}}
        ui.waitUntil(10_000){ui.onAllNodesWithTag("record-attachment-$attachmentId").fetchSemanticsNodes().isEmpty()}
        assertNotNull(runBlocking {db.journalDao().attachment(attachmentId)})
        assertNull(runBlocking {db.journalDao().attachment(attachmentId)?.deletedAt})
        assertEquals(1,runBlocking {db.preconceptionDao().allLhTests().size})
    }
}
