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

/** C04: preconception visit recording, completion, follow-up and report entry points. */
class PreconceptionVisitUiTest {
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
        file=File(context.cacheDir,"pre-visit-ui-${UUID.randomUUID()}.db")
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
    private fun openVisits() {
        ui.waitUntil(10_000){model.state.value.activePreconception!=null}
        ui.onNodeWithText("就诊",substring=false).performClick();settle();waitTag("preconception-visits-list")
    }
    private fun capture(name: String) {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val out=File(context.getExternalFilesDir(null),"verification/ttc-c04/$name.png").apply {parentFile!!.mkdirs()}
        out.outputStream().use {ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)}
    }

    @Test fun createAndCompletePreconceptionVisit() {
        seedProfile();openVisits()
        ui.onNodeWithText("记录就诊或预约").performClick();settle()
        ui.waitUntil(10_000){ui.onAllNodesWithText("检查项目（选填）").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("检查项目（选填）").performTextInput("孕前咨询")
        closeSoftKeyboard();settle()
        ui.onNodeWithText("医院（选填）").performTextInput("合成医院")
        closeSoftKeyboard();settle()
        capture("01-new-visit")
        ui.onNodeWithText("保存预约").performScrollTo().performClick()
        ui.waitUntil(10_000){runBlocking {db.journalDao().allVisits().count {it.status=="SCHEDULED"}==1}}
        // Saving a new appointment returns to the list, not to a detail page.
        waitTag("preconception-visits-list")
        ui.waitUntil(10_000) { !model.busy.value }
        ui.mainClock.advanceTimeBy(10_000)
        settle()
        val id=runBlocking {db.journalDao().allVisits().single().id}
        ui.onNodeWithTag("preconception-visits-list").performScrollToNode(hasTestTag("pre-visit-$id"))
        ui.onNodeWithTag("pre-visit-$id").performClick();waitTag("pre-visit-detail")
        capture("02-visit-detail")
        ui.onNodeWithTag("pre-visit-detail").performScrollToNode(hasText("记录实际就诊"))
        ui.onNodeWithText("记录实际就诊").performClick();settle()
        ui.waitUntil(10_000){ui.onAllNodesWithText("检查结果（选填）").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("检查结果（选填）").performTextInput("结果正常")
        closeSoftKeyboard();settle()
        ui.onNodeWithText("保存就诊记录").performScrollTo().performClick()
        ui.waitUntil(10_000){runBlocking {db.journalDao().visit(id)?.status=="COMPLETED"}}
        waitTag("pre-visit-detail")
        ui.onNodeWithText("已完成").assertExists()
        capture("03-visit-completed")
    }

    @Test fun completedVisitCanScheduleFollowUpAppointment() {
        val owner=seedProfile()
        val visit=runBlocking {
            val id=repo.saveVisit(null,owner,LocalDate.now().minusDays(1),java.time.LocalTime.of(8, 15),"合成医院","孕前咨询","")
            repo.completeVisit(id,LocalDate.now(),"三个月后复查",null,"合成医院","结果正常")
            id
        }
        openVisits()
        ui.waitUntil(10_000){model.state.value.visits.any {it.id==visit && it.status=="COMPLETED"}}
        ui.onNodeWithTag("preconception-visits-list").performScrollToNode(hasTestTag("pre-visit-$visit"))
        ui.onNodeWithText("08:15", substring = true).assertDoesNotExist()
        ui.onNodeWithTag("pre-visit-$visit").performClick();waitTag("pre-visit-detail")
        ui.onNodeWithText("预约时间").assertExists()
        ui.onNodeWithText("08:15", substring = true).assertExists()
        ui.onNodeWithTag("pre-visit-detail").performScrollToNode(hasText("实际就诊", substring = false))
        ui.onNodeWithText("实际就诊", substring = false).assertIsDisplayed()
        ui.onNodeWithTag("pre-visit-detail").performScrollToNode(hasText("安排复查"))
        ui.onNodeWithText("安排复查").performClick()
        ui.waitUntil(10_000){ui.onAllNodesWithTag("confirm-follow-up").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("confirm-follow-up").performClick()
        ui.waitUntil(10_000){runBlocking {db.journalDao().allVisits().count {it.status=="SCHEDULED"}==1}}
        waitTag("preconception-visits-list")
        settle()
        
        
        
        settle()
        val followUp=runBlocking {db.journalDao().allVisits().first {it.status=="SCHEDULED"}}
        assertEquals("孕前咨询",followUp.items);assertEquals("合成医院",followUp.hospital)
        assertEquals(LocalDate.now().plusDays(28).toString(),followUp.scheduledDate)
        capture("05-visits-after-follow-up")
    }
    @Test fun reportsEntryOpensForPreconceptionVisit() {
        val owner=seedProfile()
        val visit=runBlocking {repo.saveVisit(null,owner,LocalDate.now(),null,"合成医院","孕前检查","")}
        openVisits()
        ui.waitUntil(10_000){model.state.value.visits.any {it.id==visit && it.status=="SCHEDULED"}}
        ui.onNodeWithTag("preconception-visits-list").performScrollToNode(hasTestTag("pre-visit-$visit"))
        ui.onNodeWithTag("pre-visit-$visit").performClick();waitTag("pre-visit-detail")
        // The entry point is present for a preconception visit; the encrypted document pipeline itself
        // (import/preview) is verified at data level by PreconceptionVisitTest.
        ui.onNodeWithTag("pre-visit-detail").performScrollToNode(hasTestTag("pre-visit-documents"))
        ui.onNodeWithTag("pre-visit-documents").assertExists()
        capture("04-visit-detail")
    }

    @Test fun cancelAndRestorePreconceptionVisit() {
        val owner=seedProfile()
        val visit=runBlocking {repo.saveVisit(null,owner,LocalDate.now().plusDays(2),null,"合成医院","孕前检查","")}
        openVisits()
        ui.waitUntil(10_000){model.state.value.visits.any {it.id==visit && it.status=="SCHEDULED"}}
        ui.onNodeWithTag("preconception-visits-list").performScrollToNode(hasTestTag("pre-visit-$visit"))
        ui.onNodeWithTag("pre-visit-$visit").performClick();waitTag("pre-visit-detail")
        ui.onNodeWithTag("pre-visit-detail").performScrollToNode(hasTestTag("pre-visit-more"))
        ui.onNodeWithTag("cancel-pre-visit").assertDoesNotExist()
        ui.onNodeWithTag("pre-visit-more").performClick()
        ui.onNodeWithTag("edit-pre-visit").assertIsDisplayed()
        ui.onNodeWithTag("cancel-pre-visit").performClick()
        ui.waitUntil(10_000){runBlocking {db.journalDao().visit(visit)?.status=="CANCELLED"}}
        ui.onNodeWithTag("pre-visit-detail").performScrollToNode(hasTestTag("restore-pre-visit"))
        ui.onNodeWithTag("restore-pre-visit").performClick()
        ui.waitUntil(10_000){runBlocking {db.journalDao().visit(visit)?.status=="SCHEDULED"}}
        assertEquals(LocalDate.now().plusDays(2).toString(),runBlocking {db.journalDao().visit(visit)?.scheduledDate})
    }
}
