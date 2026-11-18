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
import java.time.YearMonth
import java.util.UUID

/** C02 actual-record calendar: marks come only from saved records and the day list follows the filter. */
class PreconceptionCalendarUiTest {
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
        file=File(context.cacheDir,"pre-cal-ui-${UUID.randomUUID()}.db")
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
    private fun seedProfile(): String=runBlocking {repo.preconception.createProfile("合成备孕",LocalDate.now().minusDays(30).toString())}
    private fun openCalendar() {
        ui.waitUntil(10_000){model.state.value.activePreconception!=null}
        waitTag("preconception-home-list")
        ui.waitUntil(10_000){model.preconceptionRecords.value.loaded}
        ui.onNodeWithTag("preconception-home-list").performScrollToNode(hasTestTag("home-calendar"))
        ui.onNodeWithTag("home-calendar").performClick();settle();waitTag("preconception-calendar-list")
    }
    private fun capture(name: String) {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val out=File(context.getExternalFilesDir(null),"verification/ttc-c02/$name.png").apply {parentFile!!.mkdirs()}
        out.outputStream().use {ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    private fun today()=LocalDate.now()
    private fun descriptionOf(tag: String): String? = ui.onNodeWithTag(tag).fetchSemanticsNode().config
        .getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription) {null}
        ?.joinToString()

    @Test fun marksComeOnlyFromSavedRecords() {
        val owner=seedProfile()
        val day=today().minusDays(5)
        runBlocking {
            repo.preconception.savePeriod(PreconceptionSave(owner),PeriodData(day.toString(),day.plusDays(3).toString()))
            repo.preconception.saveTemperature(PreconceptionSave(owner),
                TemperatureData(date=day.plusDays(1).toString(),time="07:00",zoneId="Asia/Shanghai",value="36.50"))
        }
        openCalendar()
        ui.onNodeWithTag("preconception-calendar-list").performScrollToNode(hasTestTag("cal-day-$day"))
        ui.onNodeWithTag("cal-day-$day").assertExists()
        ui.onNodeWithTag("cal-day-${day.plusDays(1)}").assertExists()
        // A day without records has no marker in its accessibility description.
        ui.onNodeWithTag("cal-day-${day.plusDays(6)}").assertExists()
        val description=descriptionOf("cal-day-$day")
        assertNotNull(description);assertTrue(description!!.contains("月经"))
        val emptyDescription=descriptionOf("cal-day-${day.plusDays(6)}")
        assertTrue(emptyDescription!!.contains("无实际记录"))
        capture("01-calendar-marks")
    }

    @Test fun selectingADayListsOnlyThatDaysActualRecords() {
        val owner=seedProfile()
        val day=today().minusDays(1)
        val yesterday=runBlocking {repo.preconception.saveObservation(PreconceptionSave(owner),
            ObservationData(day.toString(),pain="MILD",note="前一天合成观察"))}
        val todays=runBlocking {repo.preconception.saveObservation(PreconceptionSave(owner),
            ObservationData(today().toString(),flow="LIGHT",note="今天的合成观察"))}
        openCalendar()
        ui.onNodeWithTag("preconception-calendar-list").performScrollToNode(hasTestTag("cal-day-$day"))
        ui.onNodeWithTag("cal-day-$day").performClick();settle()
        ui.onNodeWithTag("preconception-calendar-list")
            .performScrollToNode(hasTestTag("calendar-record-${cn.yunji.journal.feature.PRE_RECORD_OBSERVATION}-$yesterday"))
        ui.onNodeWithTag("calendar-record-${cn.yunji.journal.feature.PRE_RECORD_OBSERVATION}-$yesterday").assertExists()
        assertTrue(ui.onAllNodesWithTag("calendar-record-${cn.yunji.journal.feature.PRE_RECORD_OBSERVATION}-$todays")
            .fetchSemanticsNodes().isEmpty())
        // Month navigation changes the header and the grid keeps only real records for the shown month.
        ui.onNodeWithTag("preconception-calendar-list").performScrollToNode(hasTestTag("calendar-next"))
        ui.onNodeWithTag("calendar-next").performClick();settle()
        assertTrue(ui.onAllNodesWithText(YearMonth.now().plusMonths(1).let {"${it.year}年${it.monthValue}月"})
            .fetchSemanticsNodes().isNotEmpty())
        capture("02-calendar-next-month")
    }

    @Test fun filterNarrowsTheDayListAndShowsAnEmptyHint() {
        val owner=seedProfile()
        val day=today().minusDays(1)
        runBlocking {
            repo.preconception.saveLhTest(PreconceptionSave(owner),
                LhTestData(date=day.toString(),time="08:00",zoneId="Asia/Shanghai",result="POSITIVE"))
        }
        openCalendar()
        ui.onNodeWithTag("preconception-calendar-list").performScrollToNode(hasTestTag("cal-day-$day"))
        ui.onNodeWithTag("cal-day-$day").performClick();settle()
        ui.onNodeWithTag("preconception-calendar-list").performScrollToNode(hasTestTag("calendar-filter-${cn.yunji.journal.feature.PRE_RECORD_PREGNANCY_TEST}"))
        ui.onNodeWithTag("calendar-filter-${cn.yunji.journal.feature.PRE_RECORD_PREGNANCY_TEST}").performClick();settle()
        ui.onNodeWithTag("preconception-calendar-list").performScrollToNode(hasText("这一天没有对应记录",substring=true))
        ui.onNodeWithText("这一天没有对应记录").assertExists()
        ui.onNodeWithTag("calendar-filter-${cn.yunji.journal.feature.PRE_RECORD_LH}").performClick();settle()
        ui.onNodeWithTag("preconception-calendar-list").performScrollToNode(hasText("本人判读：阳性",substring=true))
        capture("03-calendar-filter")
    }

    @Test fun editingTheDateMovesTheRecordToItsNewDayGroup() {
        val owner=seedProfile()
        val original=today().minusDays(3)
        val moved=today().minusDays(1)
        val observation=runBlocking {repo.preconception.saveObservation(PreconceptionSave(owner),
            ObservationData(original.toString(),pain="MILD",note="改期前合成观察"))}
        openCalendar()
        ui.onNodeWithTag("preconception-calendar-list").performScrollToNode(hasTestTag("cal-day-$original"))
        ui.onNodeWithTag("cal-day-$original").performClick();settle()
        ui.onNodeWithTag("preconception-calendar-list")
            .performScrollToNode(hasTestTag("calendar-record-${cn.yunji.journal.feature.PRE_RECORD_OBSERVATION}-$observation"))
        ui.onNodeWithTag("calendar-record-${cn.yunji.journal.feature.PRE_RECORD_OBSERVATION}-$observation").performClick()
        waitTag("observation-editor-list")
        ui.runOnIdle {model.updateObservation(model.observationForm.value.copy(date=moved.toString()))}
        settle()
        ui.onNodeWithTag("observation-editor-list").performScrollToNode(hasTestTag("save-observation"))
        ui.onNodeWithTag("save-observation").performClick()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().observation(observation)?.activeDate==moved.toString()}}
        waitTag("preconception-calendar-list")
        ui.onNodeWithTag("preconception-calendar-list").performScrollToNode(hasTestTag("cal-day-$moved"))
        ui.onNodeWithTag("cal-day-$moved").performClick();settle()
        ui.onNodeWithTag("preconception-calendar-list")
            .performScrollToNode(hasTestTag("calendar-record-${cn.yunji.journal.feature.PRE_RECORD_OBSERVATION}-$observation"))
        ui.onNodeWithTag("calendar-record-${cn.yunji.journal.feature.PRE_RECORD_OBSERVATION}-$observation").assertExists()
        assertEquals(moved.toString(),runBlocking {db.preconceptionDao().observation(observation)?.localDate})
    }
    @Test fun calendarHidesIntimateDetailsButKeepsTheRecordReachable() {
        val owner=seedProfile()
        val day=today().minusDays(1)
        val intimate=runBlocking {repo.preconception.saveIntimate(PreconceptionSave(owner),
            IntimateData(date=day.toString(),time="20:30",zoneId="Asia/Shanghai",note="不可外泄的日历备注"))}
        openCalendar()
        ui.onNodeWithTag("preconception-calendar-list").performScrollToNode(hasTestTag("cal-day-$day"))
        ui.onNodeWithTag("cal-day-$day").performClick();settle()
        ui.onNodeWithTag("preconception-calendar-list").performScrollToNode(hasTestTag("calendar-record-${cn.yunji.journal.feature.PRE_RECORD_INTIMATE}-$intimate"))
        ui.onNodeWithTag("calendar-record-${cn.yunji.journal.feature.PRE_RECORD_INTIMATE}-$intimate").assertExists()
        assertTrue(ui.onAllNodesWithText("不可外泄的日历备注").fetchSemanticsNodes().isEmpty())
        assertTrue(ui.onAllNodesWithText("20:30").fetchSemanticsNodes().isEmpty())
        capture("04-calendar-intimate-hidden")
    }
}
