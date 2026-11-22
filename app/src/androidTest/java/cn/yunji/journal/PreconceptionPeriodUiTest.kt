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
import androidx.test.espresso.Espresso.closeSoftKeyboard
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

/**
 * B03 menstrual intervals and daily observations through the real Compose UI and encrypted database.
 *
 * The shared Chinese date picker is covered by PickerExperienceTest; tests that need dates other than
 * the form default set the same form state the picker produces, then assert the UI validation and the
 * persisted record, so the date-picker widget itself is not re-tested here.
 */
class PreconceptionPeriodUiTest {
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
        file=File(context.cacheDir,"pre-period-ui-${UUID.randomUUID()}.db")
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
    private fun seedProfile(name: String="合成备孕"): String=runBlocking {
        repo.preconception.createProfile(name,LocalDate.now().minusDays(30).toString())
    }
    private fun openRecords() {
        ui.waitUntil(10_000){model.state.value.activePreconception!=null}
        ui.onNodeWithText("记录",substring=false).performClick();settle()
        ui.waitUntil(10_000){model.preconceptionRecords.value.loaded}
        waitTag("preconception-records-list")
    }
    private fun newPeriod() {clickIn("preconception-records-list","记录本次月经");waitTag("period-editor-list")}
    private fun updatePeriod(dateStart: LocalDate?=null,dateEnd: LocalDate?=null,open: Boolean?=null,note: String?=null) {
        ui.runOnIdle {
            val form=model.periodForm.value
            model.updatePeriod(form.copy(startDate=dateStart?.toString() ?: form.startDate,
                endDate=dateEnd?.toString() ?: form.endDate,open=open ?: form.open,note=note ?: form.note))
        }
        settle()
    }
    private fun capture(name: String) {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val out=File(context.getExternalFilesDir(null),"verification/ttc-b03/$name.png").apply {parentFile!!.mkdirs()}
        out.outputStream().use {ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)}
    }

    @Test fun ongoingPeriodSavesFirstAndEndDateCanBeAddedLater() {
        seedProfile();openRecords()
        ui.waitUntil(10_000){ui.onAllNodesWithText("还没有月经记录",substring=true).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("preconception-records-list").performScrollToNode(hasText("还没有月经记录",substring=true))
        ui.onNodeWithText("还没有月经记录",substring=true).assertExists()
        newPeriod();capture("01-period-editor")
        clickIn("period-editor-list","保存月经记录")
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allPeriods().size==1}}
        waitTag("preconception-records-list")
        val row=runBlocking {db.preconceptionDao().allPeriods().single()}
        assertNull(row.endDate);assertEquals(LocalDate.now().toString(),row.startDate)
        capture("02-records-ongoing")
        ui.onNodeWithTag("pre-period-${row.id}").performScrollTo().performClick();waitTag("period-editor-list")
        clickIn("period-editor-list","已结束")
        capture("03-period-ended")
        clickIn("period-editor-list","保存修改")
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().period(row.id)?.endDate!=null}}
        assertEquals(LocalDate.now().toString(),runBlocking {db.preconceptionDao().period(row.id)?.endDate})
        waitTag("preconception-records-list")
        ui.onNodeWithTag("pre-period-${row.id}").performScrollTo().assertExists()
    }

    @Test fun endBeforeStartShowsErrorAndIsNotSaved() {
        val owner=seedProfile()
        val start=LocalDate.now().minusDays(5)
        val id=runBlocking {repo.preconception.savePeriod(PreconceptionSave(owner),PeriodData(start.toString()))}
        openRecords()
        ui.waitUntil(10_000){ui.onAllNodesWithTag("pre-period-$id").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("pre-period-$id").performScrollTo().performClick();waitTag("period-editor-list")
        updatePeriod(open=false,dateEnd=LocalDate.now().minusDays(10))
        ui.onNodeWithTag("period-editor-list").performScrollToNode(hasText("结束日期早于开始日期",substring=true))
        ui.onNodeWithText("结束日期早于开始日期，请调整日期").assertExists()
        ui.onNodeWithTag("save-period").assertIsNotEnabled()
        capture("04-end-before-start")
        assertEquals(start.toString(),runBlocking {db.preconceptionDao().period(id)?.startDate})
        assertNull(runBlocking {db.preconceptionDao().period(id)?.endDate})
    }

    @Test fun overlappingPeriodIsRejectedAndOriginalRecordKept() {
        val owner=seedProfile()
        val start=LocalDate.now().minusDays(10);val end=LocalDate.now().minusDays(6)
        val existing=runBlocking {repo.preconception.savePeriod(PreconceptionSave(owner),PeriodData(start.toString(),end.toString()))}
        openRecords();newPeriod()
        updatePeriod(dateStart=LocalDate.now().minusDays(8))
        clickIn("period-editor-list","保存月经记录")
        ui.waitUntil(10_000){ui.onAllNodesWithText("日期与已有月经记录重叠",substring=true).fetchSemanticsNodes().isNotEmpty()}
        capture("05-overlap-error")
        assertEquals(1,runBlocking {db.preconceptionDao().allPeriods().size})
        assertEquals(existing,runBlocking {db.preconceptionDao().allPeriods().single().id})
        assertEquals(start.toString(),runBlocking {db.preconceptionDao().period(existing)?.startDate})
    }

    @Test fun spottingObservationDoesNotStartMenstrualPeriod() {
        seedProfile();openRecords()
        clickIn("preconception-records-list","记录今天的观察");waitTag("observation-editor-list")
        clickIn("observation-editor-list","有点滴出血")
        capture("06-observation-editor")
        clickIn("observation-editor-list","保存观察")
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allObservations().size==1}}
        assertEquals(0,runBlocking {db.preconceptionDao().allPeriods().size})
        val observation=runBlocking {db.preconceptionDao().allObservations().single()}
        assertEquals(true,observation.spotting);assertNull(observation.flow);assertNull(observation.pain)
        waitTag("preconception-records-list")
        ui.onNodeWithTag("preconception-records-list").performScrollToNode(hasText("点滴出血有",substring=true))
        capture("07-records-spotting")
    }

    @Test fun secondUnfinishedPeriodIsRejectedWithGuidance() {
        val owner=seedProfile()
        val first=runBlocking {repo.preconception.savePeriod(PreconceptionSave(owner),
            PeriodData(LocalDate.now().minusDays(20).toString()))}
        openRecords();newPeriod()
        clickIn("period-editor-list","保存月经记录")
        ui.waitUntil(10_000){ui.onAllNodesWithText("已有未结束的月经记录",substring=true).fetchSemanticsNodes().isNotEmpty()}
        capture("10-second-open-rejected")
        assertEquals(1,runBlocking {db.preconceptionDao().allPeriods().size})
        assertEquals(first,runBlocking {db.preconceptionDao().allPeriods().single().id})
        assertNull(runBlocking {db.preconceptionDao().period(first)?.endDate})
    }

    @Test fun observationWithoutAnyValueCannotBeSaved() {
        seedProfile();openRecords()
        clickIn("preconception-records-list","记录今天的观察");waitTag("observation-editor-list")
        ui.onNodeWithTag("observation-editor-list").performScrollToNode(hasTestTag("save-observation"))
        ui.onNodeWithTag("save-observation").assertIsNotEnabled()
        ui.onNodeWithTag("observation-editor-list").performScrollToNode(hasTestTag("observation-note"))
        ui.onNodeWithTag("observation-note").performTextInput("仅备注的合成观察")
        closeSoftKeyboard();settle()
        ui.onNodeWithTag("observation-editor-list").performScrollToNode(hasTestTag("save-observation"))
        ui.onNodeWithTag("save-observation").assertIsEnabled()
        ui.onNodeWithTag("save-observation").performClick()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allObservations().size==1}}
        val row=runBlocking {db.preconceptionDao().allObservations().single()}
        assertNull(row.flow);assertNull(row.pain);assertNull(row.spotting);assertEquals("仅备注的合成观察",row.note)
    }

    @Test fun crossMonthPeriodKeepsExactRecordDates() {
        seedProfile();openRecords();newPeriod()
        val end = LocalDate.now().minusDays(1).withDayOfMonth(1)
        val start = end.minusDays(3)
        assertTrue("test dates must cross a month boundary",start.monthValue!=end.monthValue)
        updatePeriod(open=false,dateStart=start,dateEnd=end)
        capture("08-cross-month")
        clickIn("period-editor-list","保存月经记录")
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allPeriods().size==1}}
        val row=runBlocking {db.preconceptionDao().allPeriods().single()}
        assertEquals(start.toString(),row.startDate);assertEquals(end.toString(),row.endDate)
    }

    @Test fun otherArchiveRecordsNeverAppearInCurrentRecordsList() {
        val first=seedProfile("合成备孕A")
        val period=runBlocking {repo.preconception.savePeriod(PreconceptionSave(first),
            PeriodData(LocalDate.now().minusDays(4).toString(),LocalDate.now().minusDays(2).toString()))}
        val second=seedProfile("合成备孕B")
        openRecords()
        ui.waitUntil(10_000){model.state.value.activePreconception?.id==second}
        ui.waitUntil(10_000){model.preconceptionRecords.value.loaded && model.preconceptionRecords.value.periods.isEmpty()}
        ui.waitUntil(10_000){ui.onAllNodesWithText("还没有月经记录",substring=true).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("preconception-records-list").performScrollToNode(hasText("还没有月经记录",substring=true))
        ui.onNodeWithText("还没有月经记录",substring=true).assertExists()
        model.selectPreconception(first)
        ui.waitUntil(10_000){model.state.value.activePreconception?.id==first}
        waitTag("preconception-records-list")
        ui.waitUntil(10_000){ui.onAllNodesWithTag("pre-period-$period").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("pre-period-$period").performScrollTo().assertExists()
        capture("09-records-switched-archive")
        assertEquals(first,runBlocking {db.preconceptionDao().period(period)?.ownerId})
    }
}
