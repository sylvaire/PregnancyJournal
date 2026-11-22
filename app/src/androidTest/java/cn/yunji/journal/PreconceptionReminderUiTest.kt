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
import java.time.LocalTime
import java.util.UUID

/** C05: a preconception archive owns its reminder list, with a one-day skip and pause/resume in the UI. */
class PreconceptionReminderUiTest {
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
        context.getSharedPreferences("reminder-state",android.content.Context.MODE_PRIVATE).edit().clear().commit()
        file=File(context.cacheDir,"ttc-reminder-ui-${UUID.randomUUID()}.db")
        db=JournalDatabase.open(context,file,VaultCrypto.randomKey());repo=JournalRepository(db,Clock.systemDefaultZone())
        model=JournalViewModel(repo,SavedStateHandle(),preferences);current=mutableStateOf(model)
        ui.setContent {PregnancyTheme {key(current.value){JournalApp(current.value)}}}
        ui.waitUntil(10_000) {ui.onAllNodesWithTag("welcome-list").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun close() {
        // Tear down the composition first so no DAO flow queries a closed database.
        runCatching {ui.activityRule.scenario.close()}
        model.viewModelScope.cancel()
        runBlocking {kotlinx.coroutines.delay(100)}
        db.close();listOf("","-wal","-shm").forEach {File(file.path+it).delete()}
        ApplicationProvider.getApplicationContext<android.content.Context>()
            .getSharedPreferences("reminder-state",android.content.Context.MODE_PRIVATE).edit().clear().commit()
    }
    private fun waitTag(tag: String){ui.waitUntil(10_000){ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()};ui.waitForIdle()}
    private fun settle(){ui.waitForIdle();ui.mainClock.advanceTimeBy(450);ui.waitForIdle()}
    private fun capture(name: String) {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val out=File(context.getExternalFilesDir(null),"verification/ttc-c05/$name.png").apply {parentFile!!.mkdirs()}
        out.outputStream().use {ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    private fun seedProfile(): String=runBlocking {repo.preconception.createProfile("合成备孕",LocalDate.now().minusDays(20).toString())}
    private fun openReminderSettings() {
        ui.waitUntil(10_000){model.state.value.activePreconception!=null}
        ui.onNodeWithText("我的",substring=false).performClick();settle();waitTag("profiles-root-list")
        ui.onNodeWithTag("profiles-root-list").performScrollToNode(hasText("提醒设置"))
        ui.onNodeWithText("提醒设置").performClick();settle();waitTag("reminder-settings")
    }

    @Test fun preconceptionCustomReminderIsListedAndSkipTodayThenPauseWorks() {
        val owner=seedProfile()
        val id=runBlocking {repo.saveCustomReminder(null,owner,"测体温提醒","",LocalDate.now().plusDays(1),LocalTime.NOON,"DAILY",LocalDate.now().plusDays(5))}
        ui.waitUntil(20_000){model.state.value.activeOwnerId==owner || model.state.value.activePreconception?.id==owner}
        openReminderSettings()
        // The list composes from a flow that settles after the screen opens; wait for the row itself.
        ui.waitUntil(10_000){ui.onAllNodesWithTag("custom-reminder-row-$id").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("reminder-settings").performScrollToNode(hasTestTag("custom-reminder-row-$id"))
        ui.onNodeWithTag("custom-reminder-row-$id").assertExists()
        // No pregnancy archive exists, so the list must come from the preconception owner.
        assertNull(runBlocking {db.journalDao().allPregnancies()}.firstOrNull())
        ui.onNodeWithTag("reminder-settings").performScrollToNode(hasTestTag("custom-reminder-more-$id"))
        ui.onNodeWithTag("custom-reminder-more-$id").performClick()
        ui.onNodeWithTag("custom-reminder-skip-$id").performClick()
        ui.waitUntil(10_000){runBlocking {db.journalDao().customReminder(id)?.skipDate==LocalDate.now().toString()}}
        ui.onNodeWithText("今天已跳过",substring=true).assertExists()
        capture("01-reminder-skipped-today")
        ui.onNodeWithTag("reminder-settings").performScrollToNode(hasTestTag("custom-reminder-more-$id"))
        ui.onNodeWithTag("custom-reminder-more-$id").performClick()
        ui.onNodeWithTag("custom-reminder-toggle-$id").performClick()
        ui.waitUntil(10_000){runBlocking {db.journalDao().customReminder(id)?.enabled==false}}
        ui.onNodeWithText("已暂停",substring=true).assertExists()
        capture("02-reminder-paused")
        ui.onNodeWithTag("reminder-settings").performScrollToNode(hasTestTag("custom-reminder-more-$id"))
        ui.onNodeWithTag("custom-reminder-more-$id").performClick()
        ui.onNodeWithTag("custom-reminder-toggle-$id").performClick()
        ui.waitUntil(10_000){runBlocking {db.journalDao().customReminder(id)?.enabled==true}}
        ui.onNodeWithText("已暂停",substring=true).assertDoesNotExist()
    }

    @Test fun endedArchiveShowsNoCreateEntry() {
        val owner=runBlocking {
            val id=repo.preconception.createProfile("合成备孕",LocalDate.now().minusDays(20).toString())
            repo.preconception.changeStatus(id,1,"ENDED",LocalDate.now().toString())
            id
        }
        ui.waitUntil(10_000){model.state.value.activeOwnerId!=null || model.state.value.activePreconception!=null}
        openReminderSettings()
        ui.onNodeWithTag("reminder-settings").performScrollToNode(hasText("请先创建或选择进行中的档案。"))
        ui.onNodeWithText("请先创建或选择进行中的档案。").assertExists()
        assertNotNull(owner)
    }
}
