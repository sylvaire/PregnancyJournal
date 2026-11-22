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
 * B04 LH strip recording. Photo association and deletion are delivered by the shared B08 record
 * infrastructure, so this class only verifies the record fields, manual reading and same-day records.
 */
class PreconceptionLhTestUiTest {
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
        file=File(context.cacheDir,"pre-lh-ui-${UUID.randomUUID()}.db")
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
        ui.onNodeWithText("记录",substring=false).performClick();settle();waitTag("preconception-records-list")
    }
    private fun openNewLh() {clickIn("preconception-records-list","记录排卵试纸");waitTag("lh-editor-list")}
    private fun capture(name: String) {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val out=File(context.getExternalFilesDir(null),"verification/ttc-b04/$name.png").apply {parentFile!!.mkdirs()}
        out.outputStream().use {ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)}
    }

    @Test fun firstUseHasNoPreselectedResultAndUncertainStaysUncertain() {
        seedProfile();openRecords();openNewLh()
        ui.onNodeWithTag("lh-editor-list").performScrollToNode(hasTestTag("save-lh-test"))
        ui.onNodeWithTag("save-lh-test").assertIsNotEnabled()
        capture("01-lh-editor-empty")
        clickIn("lh-editor-list","不确定")
        ui.onNodeWithTag("lh-editor-list").performScrollToNode(hasTestTag("save-lh-test"))
        ui.onNodeWithTag("save-lh-test").assertIsEnabled()
        capture("02-lh-uncertain")
        ui.onNodeWithTag("save-lh-test").performClick()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allLhTests().size==1}}
        val row=runBlocking {db.preconceptionDao().allLhTests().single()}
        assertEquals("UNCERTAIN",row.result);assertEquals(LocalDate.now().toString(),row.localDate)
        assertTrue(row.localTime.matches(Regex("\\d{2}:\\d{2}")));assertTrue(row.zoneId.isNotBlank());assertTrue(row.testedAt>0)
        assertTrue(runBlocking {db.preconceptionDao().allPregnancyTests().isEmpty()})
        assertEquals("ONGOING",runBlocking {db.preconceptionDao().allProfiles().single().status})
        waitTag("preconception-records-list")
        ui.onNodeWithTag("preconception-records-list").performScrollToNode(hasText("本人判读：不确定",substring=true))
        capture("03-records-lh")
    }

    @Test fun sameDayTestsStayIndependentAndEditable() {
        val owner=seedProfile()
        val date = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).minusDays(1).toString()
        val first=runBlocking {repo.preconception.saveLhTest(PreconceptionSave(owner),
            LhTestData(date=date,time="08:00",zoneId="Asia/Shanghai",result="NEGATIVE",note="早晨合成记录"))}
        openRecords()
        ui.waitUntil(10_000){ui.onAllNodesWithTag("pre-lh-$first").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("pre-lh-$first").performScrollTo().performClick();waitTag("lh-editor-list")
        clickIn("lh-editor-list","阳性")
        ui.onNodeWithTag("lh-editor-list").performScrollToNode(hasTestTag("lh-note"))
        ui.onNodeWithTag("lh-note").performTextReplacement("人工复核为阳性")
        closeSoftKeyboard();settle()
        clickIn("lh-editor-list","保存修改")
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().lhTest(first)?.result=="POSITIVE"}}
        assertEquals("人工复核为阳性",runBlocking {db.preconceptionDao().lhTest(first)?.note})
        waitTag("preconception-records-list")
        val second=runBlocking {repo.preconception.saveLhTest(PreconceptionSave(owner),
            LhTestData(date=date,time="20:00",zoneId="Asia/Shanghai",result="WEAK_POSITIVE"))}
        ui.waitUntil(10_000){model.preconceptionRecords.value.lhTests.size==2}
        val all=runBlocking {db.preconceptionDao().allLhTests()}
        assertEquals(2,all.size)
        assertEquals(setOf(first,second),all.map {it.id}.toSet())
        assertEquals(listOf("08:00","20:00"),all.sortedBy {it.localTime}.map {it.localTime})
        assertEquals("POSITIVE",all.first {it.id==first}.result)
        assertEquals("WEAK_POSITIVE",all.first {it.id==second}.result)
        ui.onNodeWithTag("preconception-records-list").performScrollToNode(hasTestTag("pre-lh-$second"))
        capture("04-records-two-same-day")
    }

    @Test fun invalidTimeAndMissingResultStayInEditor() {
        seedProfile();openRecords();openNewLh()
        clickIn("lh-editor-list","阴性")
        ui.runOnIdle {model.updateLhTest(model.lhTestForm.value.copy(time="25:00"))}
        settle()
        ui.onNodeWithTag("lh-editor-list").performScrollToNode(hasText("请填写有效时刻",substring=true))
        ui.onNodeWithText("请填写有效时刻，例如 08:00").assertExists()
        ui.onNodeWithTag("lh-editor-list").performScrollToNode(hasTestTag("save-lh-test"))
        ui.onNodeWithTag("save-lh-test").assertIsNotEnabled()
        assertTrue(runBlocking {db.preconceptionDao().allLhTests().isEmpty()})
        capture("05-lh-invalid-time")
    }
}
