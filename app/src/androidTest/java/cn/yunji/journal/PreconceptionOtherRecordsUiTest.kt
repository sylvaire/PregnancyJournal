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
 * B05 basal temperature, B06 intimate privacy record and B07 pregnancy test UI/data rules.
 * Photo/report attachment, delete and draft recovery belong to the shared B08 infrastructure.
 */
class PreconceptionOtherRecordsUiTest {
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
        file=File(context.cacheDir,"pre-other-ui-${UUID.randomUUID()}.db")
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
    private fun seedProfile(): String=runBlocking {repo.preconception.createProfile("合成备孕",LocalDate.now().minusDays(30).toString())}
    private fun openRecords() {
        ui.waitUntil(10_000){model.state.value.activePreconception!=null}
        ui.onNodeWithText("记录",substring=false).performClick();settle();waitTag("preconception-records-list")
    }
    private fun capture(name: String) {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val out=File(context.getExternalFilesDir(null),"verification/ttc-b05-b07/$name.png").apply {parentFile!!.mkdirs()}
        out.outputStream().use {ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)}
    }

    @Test fun temperatureSameDayMultipleKeepsPrecisionAndSwitchesPrimary() {
        seedProfile();openRecords()
        clickIn("preconception-records-list","记录基础体温");waitTag("temperature-editor-list")
        ui.onNodeWithTag("temperature-value").performTextInput("36.5")
        closeSoftKeyboard();settle()
        capture("01-temperature-editor")
        clickIn("temperature-editor-list","保存体温记录")
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allTemperatures().size==1}}
        waitTag("preconception-records-list")
        val first=runBlocking {db.preconceptionDao().allTemperatures().single()}
        assertEquals("36.5",first.decimalValue);assertNull(first.factors)
        assertNull(runBlocking {db.preconceptionDao().primary(first.ownerId,first.localDate)?.recordId})
        clickIn("preconception-records-list","记录基础体温");waitTag("temperature-editor-list")
        ui.onNodeWithTag("temperature-value").performTextInput("36.51")
        closeSoftKeyboard();settle()
        clickIn("temperature-editor-list","无干扰")
        ui.onNodeWithText("设为当天趋势主记录（同日只保留一条主记录）").performScrollTo().performClick();settle()
        clickIn("temperature-editor-list","保存体温记录")
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allTemperatures().size==2}}
        val all=runBlocking {db.preconceptionDao().allTemperatures()}
        val second=all.first {it.id!=first.id}
        assertEquals("36.51",second.decimalValue);assertEquals("",second.factors)
        assertEquals(second.id,runBlocking {db.preconceptionDao().primary(second.ownerId,second.localDate)?.recordId})
        assertNotNull(runBlocking {db.preconceptionDao().temperature(first.id)})
        waitTag("preconception-records-list")
        ui.onNodeWithTag("preconception-records-list").performScrollToNode(hasTestTag("pre-temperature-${second.id}"))
        capture("02-records-temperature")
    }

    @Test fun temperatureInvalidPrecisionStaysInEditor() {
        seedProfile();openRecords()
        clickIn("preconception-records-list","记录基础体温");waitTag("temperature-editor-list")
        ui.onNodeWithTag("temperature-value").performTextInput("36.555")
        closeSoftKeyboard();settle()
        ui.onNodeWithTag("temperature-editor-list").performScrollToNode(hasText("请输入大于 0 的数值",substring=true))
        ui.onNodeWithText("请输入大于 0 的数值，最多三位整数和两位小数").assertExists()
        ui.onNodeWithTag("temperature-editor-list").performScrollToNode(hasTestTag("save-temperature"))
        ui.onNodeWithTag("save-temperature").assertIsNotEnabled()
        capture("03-temperature-invalid")
        assertTrue(runBlocking {db.preconceptionDao().allTemperatures().isEmpty()})
    }

    @Test fun temperatureTrendDrawsOnlyActualMeasurements() {
        val owner=seedProfile();val dao=db.preconceptionDao()
        val d1=LocalDate.now().minusDays(3).toString();val d2=LocalDate.now().minusDays(1).toString()
        val first=runBlocking {repo.preconception.saveTemperature(PreconceptionSave(owner),
            TemperatureData(date=d1,time="07:00",zoneId="Asia/Shanghai",value="36.45",makePrimary=true))}
        val second=runBlocking {repo.preconception.saveTemperature(PreconceptionSave(owner),
            TemperatureData(date=d2,time="07:10",zoneId="Asia/Shanghai",value="36.62"))}
        openRecords()
        ui.waitUntil(10_000){ui.onAllNodesWithText("基础体温趋势",substring=true).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("preconception-records-list").performScrollToNode(hasText("基础体温趋势",substring=true))
        ui.onNodeWithText("基础体温趋势").performClick();waitTag("temperature-trend-list")
        ui.onNodeWithTag("temperature-trend-list").performScrollToNode(hasTestTag("trend-temperature-$first"))
        ui.onNodeWithTag("temperature-trend-list").performScrollToNode(hasTestTag("trend-temperature-$second"))
        ui.onNodeWithTag("trend-temperature-$first").assertExists();ui.onNodeWithTag("trend-temperature-$second").assertExists()
        assertEquals(2,runBlocking {dao.allTemperatures().size})
        capture("04-temperature-trend")
    }

    @Test fun intimateDateOnlySavesWithoutTimeAndListHidesDetails() {
        seedProfile();openRecords()
        clickIn("preconception-records-list","记录同房");waitTag("intimate-editor-list")
        ui.onNodeWithTag("intimate-editor-list").performScrollToNode(hasTestTag("intimate-note"))
        ui.onNodeWithTag("intimate-note").performTextInput("合成私密备注")
        closeSoftKeyboard();settle()
        capture("05-intimate-editor")
        ui.onNodeWithTag("intimate-editor-list").performScrollToNode(hasTestTag("save-intimate"))
        ui.onNodeWithTag("save-intimate").performClick()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allIntimates().size==1}}
        val row=runBlocking {db.preconceptionDao().allIntimates().single()}
        assertNull(row.localTime);assertNull(row.zoneId);assertNull(row.occurredAt);assertEquals("合成私密备注",row.note)
        waitTag("preconception-records-list")
        assertTrue(ui.onAllNodesWithText("合成私密备注").fetchSemanticsNodes().isEmpty())
        assertTrue(ui.onAllNodesWithText("${LocalDate.now().monthValue}月${LocalDate.now().dayOfMonth}日").fetchSemanticsNodes().isEmpty())
        ui.onNodeWithTag("preconception-records-list").performScrollToNode(hasTestTag("pre-intimate-${row.id}"))
        capture("06-records-intimate-hidden")
        ui.onNodeWithTag("pre-intimate-${row.id}").performClick();waitTag("intimate-editor-list")
        ui.onNodeWithTag("intimate-editor-list").performScrollToNode(hasTestTag("intimate-note"))
        ui.onNodeWithTag("intimate-note").assertTextContains("合成私密备注")
    }

    @Test fun intimateOptionalTimeStaysOptionalWhenCleared() {
        val pastTime=java.time.LocalTime.now().minusHours(2).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
        seedProfile();openRecords()
        clickIn("preconception-records-list","记录同房");waitTag("intimate-editor-list")
        ui.onNodeWithTag("intimate-time").performTextReplacement(pastTime)
        closeSoftKeyboard();settle()
        ui.onNodeWithTag("intimate-editor-list").performScrollToNode(hasTestTag("save-intimate"))
        ui.onNodeWithTag("save-intimate").performClick()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allIntimates().size==1}}
        val row=runBlocking {db.preconceptionDao().allIntimates().single()}
        assertEquals(pastTime,row.localTime);assertNotNull(row.zoneId);assertNotNull(row.occurredAt)
        waitTag("preconception-records-list")
        ui.onNodeWithTag("preconception-records-list").performScrollToNode(hasTestTag("pre-intimate-${row.id}"))
        ui.onNodeWithTag("pre-intimate-${row.id}").performClick();waitTag("intimate-editor-list")
        clickIn("intimate-editor-list","清除时刻")
        ui.onNodeWithTag("intimate-editor-list").performScrollToNode(hasTestTag("save-intimate"))
        ui.onNodeWithTag("save-intimate").performClick()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().intimate(row.id)?.localTime==null}}
        assertNull(runBlocking {db.preconceptionDao().intimate(row.id)?.zoneId})
    }

    @Test fun stripUncertainDoesNotConfirmPregnancyOrChangeStage() {
        seedProfile();openRecords()
        clickIn("preconception-records-list","记录验孕");waitTag("pregnancy-test-editor-list")
        clickIn("pregnancy-test-editor-list","不确定")
        capture("07-pregnancy-test-strip")
        ui.onNodeWithTag("pregnancy-test-editor-list").performScrollToNode(hasTestTag("save-pregnancy-test"))
        ui.onNodeWithTag("save-pregnancy-test").performClick()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allPregnancyTests().size==1}}
        val row=runBlocking {db.preconceptionDao().allPregnancyTests().single()}
        assertEquals("STRIP",row.method);assertEquals("UNCERTAIN",row.result)
        assertNull(row.metric);assertNull(row.decimalValue);assertNull(row.unit)
        assertEquals("ONGOING",runBlocking {db.preconceptionDao().allProfiles().single().status})
        assertTrue(runBlocking {db.preconceptionDao().allPhaseLinks().isEmpty()})
        assertTrue(runBlocking {db.preconceptionDao().allLhTests().isEmpty()})
    }

    @Test fun bloodReportKeepsComparatorPrecisionAndUnit() {
        seedProfile();openRecords()
        clickIn("preconception-records-list","记录验孕");waitTag("pregnancy-test-editor-list")
        clickIn("pregnancy-test-editor-list","血液检测")
        ui.onNodeWithTag("pregnancy-test-editor-list").performScrollToNode(hasTestTag("pregnancy-test-metric"))
        ui.onNodeWithTag("pregnancy-test-metric").performTextInput("hCG")
        ui.onNodeWithTag("pregnancy-test-editor-list").performScrollToNode(hasTestTag("pregnancy-test-value"))
        ui.onNodeWithTag("pregnancy-test-value").performTextInput("5.00")
        ui.onNodeWithTag("pregnancy-test-editor-list").performScrollToNode(hasTestTag("pregnancy-test-unit"))
        ui.onNodeWithTag("pregnancy-test-unit").performTextInput("mIU/mL")
        closeSoftKeyboard();settle()
        clickIn("pregnancy-test-editor-list","<")
        ui.onNodeWithTag("pregnancy-test-editor-list").performScrollToNode(hasTestTag("pregnancy-test-reference"))
        ui.onNodeWithTag("pregnancy-test-reference").performTextInput("参考范围原文 0-5 mIU/mL")
        closeSoftKeyboard();settle()
        capture("08-pregnancy-test-blood")
        ui.onNodeWithTag("pregnancy-test-editor-list").performScrollToNode(hasTestTag("save-pregnancy-test"))
        ui.onNodeWithTag("save-pregnancy-test").performClick()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allPregnancyTests().size==1}}
        val row=runBlocking {db.preconceptionDao().allPregnancyTests().single()}
        assertEquals("BLOOD",row.method);assertEquals("hCG",row.metric);assertEquals("LT",row.comparator)
        assertEquals("5.00",row.decimalValue);assertEquals("mIU/mL",row.unit)
        assertEquals("参考范围原文 0-5 mIU/mL",row.referenceRange);assertNull(row.result)
        assertEquals("ONGOING",runBlocking {db.preconceptionDao().allProfiles().single().status})
    }

    @Test fun switchMethodRequiresConfirmationAndClearsOtherFields() {
        seedProfile();openRecords()
        clickIn("preconception-records-list","记录验孕");waitTag("pregnancy-test-editor-list")
        clickIn("pregnancy-test-editor-list","阴性")
        clickIn("pregnancy-test-editor-list","血液检测")
        ui.waitUntil(10_000){ui.onAllNodesWithText("切换检验方式？").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("保留当前方式").performClick();settle()
        assertEquals("STRIP",model.pregnancyTestForm.value.method)
        assertEquals("NEGATIVE",model.pregnancyTestForm.value.result)
        capture("09-method-conflict-before-switch")
        clickIn("pregnancy-test-editor-list","血液检测")
        ui.waitUntil(10_000){ui.onAllNodesWithText("切换检验方式？").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("切换").performClick();settle()
        assertEquals("BLOOD",model.pregnancyTestForm.value.method);assertNull(model.pregnancyTestForm.value.result)
    }

    @Test fun bloodMissingRequiredFieldsCannotBeSaved() {
        seedProfile();openRecords()
        clickIn("preconception-records-list","记录验孕");waitTag("pregnancy-test-editor-list")
        clickIn("pregnancy-test-editor-list","血液检测")
        ui.onNodeWithTag("pregnancy-test-editor-list").performScrollToNode(hasTestTag("save-pregnancy-test"))
        ui.onNodeWithTag("save-pregnancy-test").assertIsNotEnabled()
        assertTrue(runBlocking {db.preconceptionDao().allPregnancyTests().isEmpty()})
    }
}
