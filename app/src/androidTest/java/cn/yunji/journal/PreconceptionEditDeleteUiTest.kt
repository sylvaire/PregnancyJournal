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
 * B08 shared edit/delete/draft behaviour for preconception records: cancel keeps the stored record,
 * drafts survive reopening, and delete is an explicit confirmed soft delete that keeps original values.
 */
class PreconceptionEditDeleteUiTest {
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
        file=File(context.cacheDir,"pre-edit-ui-${UUID.randomUUID()}.db")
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
    private fun seedProfile(name: String="合成备孕"): String=runBlocking {repo.preconception.createProfile(name,LocalDate.now().minusDays(30).toString())}
    private fun openRecords() {
        ui.waitUntil(10_000){model.state.value.activePreconception!=null}
        ui.onNodeWithText("记录",substring=false).performClick();settle();waitTag("preconception-records-list")
    }
    private fun capture(name: String) {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val out=File(context.getExternalFilesDir(null),"verification/ttc-b08/$name.png").apply {parentFile!!.mkdirs()}
        out.outputStream().use {ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)}
    }

    @Test fun cancelledEditKeepsStoredRecordAndDraftReopens() {
        val owner=seedProfile()
        val start=LocalDate.now().minusDays(8)
        val id=runBlocking {repo.preconception.savePeriod(PreconceptionSave(owner),
            PeriodData(start.toString(),LocalDate.now().minusDays(5).toString(),"原始备注"))}
        openRecords()
        ui.waitUntil(10_000){ui.onAllNodesWithTag("pre-period-$id").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("pre-period-$id").performScrollTo().performClick();waitTag("period-editor-list")
        ui.onNodeWithTag("period-note").performTextReplacement("未保存的草稿备注")
        closeSoftKeyboard();settle()
        clickIn("period-editor-list","取消")
        waitTag("preconception-records-list")
        ui.waitUntil(10_000){runBlocking {repo.draft("preconceptionPeriod",id)!=null}}
        assertEquals("原始备注",runBlocking {db.preconceptionDao().period(id)?.note})
        assertEquals(start.toString(),runBlocking {db.preconceptionDao().period(id)?.startDate})
        ui.onNodeWithTag("pre-period-$id").performScrollTo().performClick();waitTag("period-editor-list")
        ui.onNodeWithTag("period-note").assertTextContains("未保存的草稿备注")
        capture("01-draft-restored")
    }

    @Test fun deleteIsConfirmedAndHidesRecordWithoutRewritingValues() {
        val owner=seedProfile()
        val start=LocalDate.now().minusDays(9)
        val id=runBlocking {repo.preconception.savePeriod(PreconceptionSave(owner),
            PeriodData(start.toString(),LocalDate.now().minusDays(7).toString(),"待删除合成记录"))}
        openRecords()
        ui.waitUntil(10_000){ui.onAllNodesWithTag("pre-period-$id").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("pre-period-$id").performScrollTo().performClick();waitTag("period-editor-list")
        ui.onNodeWithTag("period-editor-list").performScrollToNode(hasTestTag("delete-period"))
        ui.onNodeWithTag("delete-period").performClick()
        ui.waitUntil(10_000){ui.onAllNodesWithText("删除这条记录？").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("delete-cancel").performClick();settle()
        assertNull(runBlocking {db.preconceptionDao().period(id)?.deletedAt})
        ui.onNodeWithTag("delete-period").performClick()
        ui.waitUntil(10_000){ui.onAllNodesWithText("删除这条记录？").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("delete-confirm").performClick()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().period(id)?.deletedAt!=null}}
        val row=runBlocking {db.preconceptionDao().period(id)!!}
        assertEquals(start.toString(),row.startDate);assertEquals("待删除合成记录",row.note);assertEquals(2L,row.revision)
        waitTag("preconception-records-list")
        ui.waitUntil(10_000){ui.onAllNodesWithTag("pre-period-$id").fetchSemanticsNodes().isEmpty()}
        ui.waitUntil(10_000){ui.onAllNodesWithText("还没有月经记录",substring=true).fetchSemanticsNodes().isNotEmpty()}
        capture("03-records-after-delete")
        // The freed interval can be recorded again because the deleted row no longer participates.
        val again=runBlocking {repo.preconception.savePeriod(PreconceptionSave(owner),PeriodData(start.toString()))}
        assertNotNull(runBlocking {db.preconceptionDao().period(again)})
    }

    @Test fun temperatureDeleteClearsPrimaryWithoutTouchingTheOtherReading() {
        val owner=seedProfile()
        val day=LocalDate.now().minusDays(2).toString()
        val first=runBlocking {repo.preconception.saveTemperature(PreconceptionSave(owner),
            TemperatureData(date=day,time="07:00",zoneId="Asia/Shanghai",value="36.45",makePrimary=true))}
        val second=runBlocking {repo.preconception.saveTemperature(PreconceptionSave(owner),
            TemperatureData(date=day,time="07:30",zoneId="Asia/Shanghai",value="36.51",makePrimary=true))}
        assertEquals(second,runBlocking {db.preconceptionDao().primary(owner,day)?.recordId})
        openRecords()
        ui.waitUntil(10_000){ui.onAllNodesWithTag("pre-temperature-$second").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("pre-temperature-$second").performScrollTo().performClick();waitTag("temperature-editor-list")
        ui.onNodeWithTag("temperature-editor-list").performScrollToNode(hasTestTag("delete-temperature"))
        ui.onNodeWithTag("delete-temperature").performClick()
        ui.waitUntil(10_000){ui.onAllNodesWithText("删除这条记录？").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("delete-confirm").performClick()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().temperature(second)?.deletedAt!=null}}
        assertNull(runBlocking {db.preconceptionDao().primary(owner,day)})
        assertEquals("36.45",runBlocking {db.preconceptionDao().temperature(first)?.decimalValue})
        assertNull(runBlocking {db.preconceptionDao().temperature(first)?.deletedAt})
    }

    @Test fun observationDeleteFreesTheDayForANewRecord() {
        val owner=seedProfile()
        val day=LocalDate.now().minusDays(3).toString()
        val id=runBlocking {repo.preconception.saveObservation(PreconceptionSave(owner),
            ObservationData(day,flow="LIGHT",note="待删除观察"))}
        openRecords()
        ui.waitUntil(10_000){model.preconceptionRecords.value.observations.isNotEmpty()}
        ui.onNodeWithTag("preconception-records-list").performScrollToNode(hasTestTag("pre-observation-$id"))
        ui.onNodeWithTag("pre-observation-$id").performClick();waitTag("observation-editor-list")
        ui.onNodeWithTag("observation-editor-list").performScrollToNode(hasTestTag("delete-observation"))
        ui.onNodeWithTag("delete-observation").performClick()
        ui.waitUntil(10_000){ui.onAllNodesWithText("删除这条记录？").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("delete-confirm").performClick()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().observation(id)?.deletedAt!=null}}
        assertNull(runBlocking {db.preconceptionDao().observation(id)?.activeDate})
        assertEquals("LIGHT",runBlocking {db.preconceptionDao().observation(id)?.flow})
        val again=runBlocking {repo.preconception.saveObservation(PreconceptionSave(owner),
            ObservationData(day,pain="MILD"))}
        assertNotEquals(id,again)
        assertEquals(2,runBlocking {db.preconceptionDao().allObservations().size})
    }

    @Test fun deleteWithStaleRevisionIsRejectedAndRecordKept() {
        val owner=seedProfile()
        val id=runBlocking {repo.preconception.saveLhTest(PreconceptionSave(owner),
            LhTestData(date=LocalDate.now().minusDays(1).toString(),time="08:00",zoneId="Asia/Shanghai",result="NEGATIVE"))}
        openRecords()
        ui.waitUntil(10_000){ui.onAllNodesWithTag("pre-lh-$id").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("pre-lh-$id").performScrollTo().performClick();waitTag("lh-editor-list")
        runBlocking {repo.preconception.saveLhTest(PreconceptionSave(owner,recordId=id,expectedRevision=1),
            LhTestData(date=LocalDate.now().minusDays(1).toString(),time="08:00",zoneId="Asia/Shanghai",result="POSITIVE"))}
        ui.onNodeWithTag("lh-editor-list").performScrollToNode(hasTestTag("delete-lh-test"))
        ui.onNodeWithTag("delete-lh-test").performClick()
        ui.waitUntil(10_000){ui.onAllNodesWithText("删除这条记录？").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("delete-confirm").performClick()
        ui.waitUntil(10_000){ui.onAllNodesWithText("记录已修改",substring=true).fetchSemanticsNodes().isNotEmpty()}
        capture("04-stale-delete-rejected")
        assertNull(runBlocking {db.preconceptionDao().lhTest(id)?.deletedAt})
        assertEquals("POSITIVE",runBlocking {db.preconceptionDao().lhTest(id)?.result})
    }

    @Test fun deletedRecordIsNotCountedInAnotherArchivesList() {
        val first=seedProfile("合成备孕A")
        val second=seedProfile("合成备孕B")
        val id=runBlocking {repo.preconception.saveLhTest(PreconceptionSave(first),
            LhTestData(date=LocalDate.now().minusDays(1).toString(),time="08:00",zoneId="Asia/Shanghai",result="WEAK_POSITIVE"))}
        runBlocking {repo.preconception.deleteRecord("LH",id,1)}
        openRecords()
        ui.waitUntil(10_000){model.state.value.activePreconception?.id==second}
        ui.waitUntil(10_000){model.preconceptionRecords.value.loaded && model.preconceptionRecords.value.lhTests.isEmpty()}
        assertEquals(0,model.preconceptionRecords.value.lhTests.size)
        assertEquals(1,runBlocking {db.preconceptionDao().allLhTests().size})
        assertNotNull(runBlocking {db.preconceptionDao().lhTest(id)?.deletedAt})
    }
}