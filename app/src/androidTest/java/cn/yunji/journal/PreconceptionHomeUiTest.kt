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

/** B/C01 preconception home: actual-day summary, quick recording, recent tests and visits. */
class PreconceptionHomeUiTest {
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
        file=File(context.cacheDir,"pre-home-ui-${UUID.randomUUID()}.db")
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
    private fun seedProfile(name: String="合成备孕"): String=runBlocking {repo.preconception.createProfile(name,LocalDate.now().minusDays(30).toString())}
    private fun openHome() {ui.waitUntil(10_000){model.state.value.activePreconception!=null};waitTag("preconception-home-list")
        ui.waitUntil(10_000){model.preconceptionRecords.value.loaded};ui.waitForIdle()}
    private fun capture(name: String) {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val out=File(context.getExternalFilesDir(null),"verification/ttc-c01/$name.png").apply {parentFile!!.mkdirs()}
        out.outputStream().use {ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)}
    }

    @Test fun homeWithoutMenstrualRecordNeverShowsACycleDay() {
        seedProfile();openHome()
        ui.onNodeWithTag("preconception-home-list").performScrollToNode(hasText("还没有记录月经开始",substring=true))
        ui.onNodeWithText("还没有记录月经开始，不推算周期天数或排卵日。").assertExists()
        assertTrue(ui.onAllNodesWithText("周期第",substring=true).fetchSemanticsNodes().isEmpty())
        assertTrue(ui.onAllNodesWithText("排卵日",substring=true).fetchSemanticsNodes().isEmpty() ||
            ui.onAllNodesWithText("排卵日",substring=true).fetchSemanticsNodes().size==1)
        capture("01-home-empty")
    }

    @Test fun openPeriodShowsActualDayAndClosedPeriodsShowLength() {
        val owner=seedProfile()
        val start=LocalDate.now().minusDays(17)
        runBlocking {
            repo.preconception.savePeriod(PreconceptionSave(owner),
                PeriodData(start.minusDays(28).toString(),start.minusDays(24).toString()))
            repo.preconception.savePeriod(PreconceptionSave(owner),PeriodData(start.toString(),start.plusDays(4).toString()))
        }
        openHome()
        ui.onNodeWithTag("preconception-home-list").performScrollToNode(hasText("周期第",substring=true))
        ui.onNodeWithText("周期第${18}天").assertExists()
        ui.onNodeWithText("上次周期长度").assertExists()
        ui.onNodeWithText("28 天 · 仅按两次实际开始").assertExists()
        capture("02-home-cycle")
        // Open a new unfinished period and the home switches to "intermenstrual day n".
        runBlocking {repo.preconception.savePeriod(PreconceptionSave(owner),PeriodData(LocalDate.now().minusDays(2).toString()))}
        ui.waitUntil(10_000){ui.onAllNodesWithText("经期第3天").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("尚未记录结束").assertExists()
    }

    @Test fun todayRecordsAppearAndOpenTheirEditor() {
        val owner=seedProfile()
        val observation=runBlocking {repo.preconception.saveObservation(PreconceptionSave(owner),
            ObservationData(LocalDate.now().toString(),pain="MILD",note="合成今日观察"))}
        openHome()
        ui.onNodeWithTag("preconception-home-list").performScrollToNode(hasTestTag("today-record-OBSERVATION-$observation"))
        ui.onNodeWithTag("today-record-OBSERVATION-$observation").performClick();waitTag("observation-editor-list")
        ui.onNodeWithText("合成今日观察").assertExists()
    }

    @Test fun intimateTodayIsCountedWithoutShowingDetails() {
        val owner=seedProfile()
        runBlocking {repo.preconception.saveIntimate(PreconceptionSave(owner),
            IntimateData(date=LocalDate.now().toString(),note="不可外泄的合成备注"))}
        openHome()
        ui.onNodeWithTag("preconception-home-list").performScrollToNode(hasTestTag("today-intimate"))
        ui.onNodeWithTag("today-intimate").assertExists()
        assertTrue(ui.onAllNodesWithText("不可外泄的合成备注").fetchSemanticsNodes().isEmpty())
        assertTrue(ui.onAllNodesWithText("隐私记录").fetchSemanticsNodes().isNotEmpty())
        capture("03-home-intimate-hidden")
    }

    @Test fun quickRecordChipsOpenEachEditor() {
        seedProfile();openHome()
        val chips=listOf("月经" to "period-editor-list","试纸" to "lh-editor-list","体温" to "temperature-editor-list",
            "验孕" to "pregnancy-test-editor-list","同房" to "intimate-editor-list","日常观察" to "observation-editor-list")
        for((chip,tag) in chips) {
            ui.onNodeWithTag("preconception-home-list").performScrollToNode(hasText(chip))
            ui.onNodeWithText(chip).performClick();settle();waitTag(tag)
            ui.onNodeWithContentDescription("返回上一级").performClick();settle();waitTag("preconception-home-list")
        }
    }

    @Test fun nextVisitIsShownAndOpensVisitsTab() {
        val owner=seedProfile()
        runBlocking {
            // C04 will add a preconception visit entry point; this fixture seeds the row that home renders.
            db.journalDao().putVisit(cn.yunji.journal.core.database.VisitEntity("pre-visit",owner,
                LocalDate.now().plusDays(2).toString(),"09:00","Asia/Shanghai",hospital="合成医院",
                items="孕前咨询",status="SCHEDULED",createdAt=1,updatedAt=1))
        }
        openHome()
        ui.onNodeWithTag("preconception-home-list").performScrollToNode(hasTestTag("home-next-visit"))
        ui.onNodeWithTag("home-next-visit").performClick();settle();waitTag("preconception-visits-list")
        // The intro sentence also mentions 孕前咨询, so assert the seeded row tag and its hospital.
        ui.onNodeWithTag("pre-visit-pre-visit").assertExists()
        ui.onNodeWithText("合成医院",substring=true).assertExists()
    }
}