package cn.yunji.journal

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import cn.yunji.journal.core.database.JournalDatabase
import cn.yunji.journal.core.designsystem.PregnancyTheme
import cn.yunji.journal.core.security.VaultCrypto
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

class PreconceptionProfileUiTest {
    @get:Rule val ui=createAndroidComposeRule<ComponentActivity>()
    private lateinit var db: JournalDatabase
    private lateinit var file: File
    private lateinit var repo: JournalRepository
    private lateinit var model: JournalViewModel
    private lateinit var current: MutableState<JournalViewModel>
    private val preferences=object: ActivePregnancyPreferences {
        override val activePregnancy=MutableStateFlow<String?>(null)
        override val activePreconception=MutableStateFlow<String?>(null)
        override suspend fun selectPregnancy(id: String){activePregnancy.value=id;activePreconception.value=null}
        override suspend fun selectPreconception(id: String?){activePreconception.value=id}
    }
    @Before fun setUp() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        file=File(context.cacheDir,"pre-profile-ui-${UUID.randomUUID()}.db")
        db=JournalDatabase.open(context,file,VaultCrypto.randomKey());repo=JournalRepository(db,Clock.systemDefaultZone())
        model=JournalViewModel(repo,SavedStateHandle(),preferences);current=mutableStateOf(model)
        ui.setContent {PregnancyTheme {key(current.value){JournalApp(current.value)}}}
        ui.waitUntil(10_000) {ui.onAllNodesWithTag("welcome-list").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun close() {
        // Tear down the composition first so no DAO flow queries a closed database.
        runCatching {ui.activityRule.scenario.close()}
        model.viewModelScope.cancel()
        // Let cancelled flow collectors finish before the encrypted database is closed.
        runBlocking {kotlinx.coroutines.delay(100)}
        db.close();listOf("","-wal","-shm").forEach {File(file.path+it).delete()}}
    private fun waitTag(tag: String){ui.waitUntil(10_000){ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()};ui.waitForIdle()}
    private fun settle(){ui.waitForIdle();ui.mainClock.advanceTimeBy(450);ui.waitForIdle()}
    private fun clickIn(list: String,text: String) {ui.onNodeWithTag(list).performScrollToNode(hasText(text));ui.onNodeWithText(text).performClick();settle()}
    private fun back(){ui.onNodeWithContentDescription("返回上一级").performClick();settle()}
    private fun create(name: String="合成备孕A"): String {
        clickIn("welcome-list","开始记录备孕");waitTag("pre-profile-editor-list")
        ui.onNodeWithTag("pre-profile-title").performTextReplacement(name)
        clickIn("pre-profile-editor-list","创建档案")
        ui.waitUntil(10_000){model.state.value.activePreconception?.title==name}
        waitTag("preconception-home-list")
        return model.state.value.activePreconception!!.id
    }
    private fun settings() {clickIn("preconception-home-list","档案设置");waitTag("pre-profile-settings-list")}
    private fun capture(name: String) {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val out=File(context.getExternalFilesDir(null),"verification/ttc-b02/$name.png").apply {parentFile!!.mkdirs()}
        out.outputStream().use {ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun welcomeCreatesPreconceptionWithoutPregnancyDates() {
        clickIn("welcome-list","开始记录备孕");waitTag("pre-profile-editor-list")
        ui.onNodeWithText("医生确认的预产期（选填）").assertDoesNotExist()
        ui.onNodeWithText("末次月经日期（选填）").assertDoesNotExist()
        capture("01-create")
        ui.onNodeWithTag("pre-profile-title").performTextReplacement("合成备孕A")
        clickIn("pre-profile-editor-list","创建档案");waitTag("preconception-home-list")
        assertTrue(runBlocking {db.journalDao().allPregnancies().isEmpty()})
        assertEquals("合成备孕A",model.state.value.activePreconception?.title)
        capture("02-home")
    }
    @Test fun cancelDoesNotWriteProfileAndEncryptedDraftReturnsOnReopen() {
        clickIn("welcome-list","开始记录备孕");waitTag("pre-profile-editor-list")
        ui.onNodeWithTag("pre-profile-title").performTextReplacement("未保存的合成草稿")
        clickIn("pre-profile-editor-list","取消");waitTag("welcome-list")
        ui.waitUntil(10_000){runBlocking {repo.draft("preconceptionProfile","new")!=null}}
        assertTrue(runBlocking {db.preconceptionDao().allProfiles().isEmpty()})
        clickIn("welcome-list","开始记录备孕");waitTag("pre-profile-editor-list")
        ui.onNodeWithTag("pre-profile-title").assertTextContains("未保存的合成草稿")
    }
    @Test fun editingCancelAndSavePreserveExistingRecord() {
        val id=create();val date=LocalDate.now().minusDays(3).toString()
        val period=runBlocking {repo.preconception.savePeriod(PreconceptionSave(id),PeriodData(date,LocalDate.now().minusDays(1).toString()))}
        val before=runBlocking {db.preconceptionDao().period(period)}
        settings();clickIn("pre-profile-settings-list","编辑档案");waitTag("pre-profile-editor-list")
        ui.onNodeWithTag("pre-profile-title").performTextReplacement("合成改名B")
        clickIn("pre-profile-editor-list","取消");waitTag("pre-profile-settings-list")
        assertEquals("合成备孕A",runBlocking {repo.preconception.profile(id)?.title})
        clickIn("pre-profile-settings-list","编辑档案");waitTag("pre-profile-editor-list")
        ui.onNodeWithTag("pre-profile-title").assertTextContains("合成改名B")
        clickIn("pre-profile-editor-list","保存修改")
        ui.waitUntil(10_000){model.state.value.activePreconception?.title=="合成改名B"}
        assertEquals(before,runBlocking {db.preconceptionDao().period(period)})
    }
    @Test fun pauseResumeEndAndRestartKeepHistoryAndRecords() {
        val id=create();val date=LocalDate.now().minusDays(2).toString()
        val period=runBlocking {repo.preconception.savePeriod(PreconceptionSave(id),PeriodData(date,LocalDate.now().minusDays(1).toString()))}
        settings();capture("03-settings")
        for((entry,confirm,status) in listOf(Triple("暂停备孕","确认暂停","PAUSED"),Triple("恢复备孕","确认恢复","ONGOING"),
            Triple("结束本次备孕","确认结束","ENDED"),Triple("重新开始本档案","确认恢复","ONGOING"))) {
            clickIn("pre-profile-settings-list",entry);waitTag("pre-stage-list")
            capture("stage-$status")
            clickIn("pre-stage-list",confirm)
            ui.waitUntil(10_000){model.state.value.activePreconception?.status==status}
            waitTag("pre-profile-settings-list")
        }
        assertNotNull(runBlocking {db.preconceptionDao().period(period)})
        assertEquals(5,runBlocking {db.preconceptionDao().allStages().size})
    }
    @Test fun selectingArchivesSeparatesRootTabsAndSurvivesFreshViewModel() {
        val pregnancy=runBlocking {repo.savePregnancy(null,"合成孕期旧档案",null,null,"","")}
        ui.waitUntil(10_000){model.state.value.active?.id==pregnancy}
        ui.onNodeWithText("我的",substring=false).performClick();settle()
        clickIn("profiles-root-list","我的档案");waitTag("care-profiles-list")
        clickIn("care-profiles-list","新建备孕档案");waitTag("pre-profile-editor-list")
        ui.onNodeWithTag("pre-profile-title").performTextReplacement("合成备孕选择")
        clickIn("pre-profile-editor-list","创建档案")
        ui.waitUntil(10_000){model.state.value.activePreconception?.title=="合成备孕选择"}
        val id=model.state.value.activePreconception!!.id
        waitTag("care-profiles-list");capture("04-profiles")
        back();ui.onNodeWithText("今天",substring=false).performClick();settle();waitTag("preconception-home-list")
        ui.onNodeWithText("合成孕期旧档案",substring=true).assertDoesNotExist()
        ui.onNodeWithText("记录",substring=false).performClick();settle();waitTag("preconception-records-list")
        ui.onNodeWithText("合成孕期旧档案",substring=true).assertDoesNotExist()
        ui.onNodeWithText("就诊",substring=false).performClick();settle();waitTag("preconception-visits-list")
        ui.onNodeWithText("合成孕期旧档案",substring=true).assertDoesNotExist()
        ui.runOnIdle {model.viewModelScope.cancel();model=JournalViewModel(repo,SavedStateHandle(),preferences);current.value=model}
        waitTag("preconception-home-list");assertEquals(id,model.state.value.activePreconception?.id)
        ui.onNodeWithText("我的",substring=false).performClick();settle();clickIn("profiles-root-list","我的档案")
        clickIn("care-profiles-list","合成孕期旧档案")
        ui.waitUntil(10_000){model.state.value.active?.id==pregnancy}
        assertNull(preferences.activePreconception.value)
        back();ui.onNodeWithText("今天",substring=false).performClick();settle();waitTag("home-list")
        ui.onNodeWithTag("preconception-home-list").assertDoesNotExist()
    }
    @Test fun staleDraftRequiresExplicitReloadInsteadOfOverwritingLatestProfile() {
        val id=create();settings();clickIn("pre-profile-settings-list","编辑档案");waitTag("pre-profile-editor-list")
        ui.onNodeWithTag("pre-profile-title").performTextReplacement("本地未保存草稿")
        runBlocking {repo.preconception.updateProfile(id,1,"另一次已保存修改",LocalDate.now().toString(),"")}
        clickIn("pre-profile-editor-list","保存修改")
        ui.waitUntil(10_000){model.preconceptionProfileForm.value.conflict}
        ui.onNodeWithTag("save-pre-profile").assertIsNotEnabled()
        capture("05-draft-conflict")
        clickIn("pre-profile-editor-list","重新载入已保存资料")
        ui.onNodeWithText("确认重新载入").performClick();settle()
        ui.waitUntil(10_000){!model.preconceptionProfileForm.value.conflict}
        ui.onNodeWithTag("pre-profile-title").assertTextContains("另一次已保存修改")
        assertEquals("另一次已保存修改",runBlocking {repo.preconception.profile(id)?.title})
    }
}
