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

/** C03: the existing 用药方案/服药记录 entries work for a preconception archive and stay archive-scoped. */
class PreconceptionMedicationUiTest {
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
        file=File(context.cacheDir,"pre-med-ui-${UUID.randomUUID()}.db")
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
    private fun openMine() {
        ui.waitUntil(10_000){model.state.value.activePreconception!=null}
        ui.onNodeWithText("我的",substring=false).performClick();settle();waitTag("profiles-root-list")
    }
    private fun capture(name: String) {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val out=File(context.getExternalFilesDir(null),"verification/ttc-c03/$name.png").apply {parentFile!!.mkdirs()}
        out.outputStream().use {ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)}
    }

    @Test fun existingMedicationAndIntakeEntriesWorkForPreconceptionArchive() {
        val owner=seedProfile()
        val date = LocalDate.now().minusDays(1).toString()
        runBlocking {
            val drug=repo.medications.saveDrug(DrugForm(pregnancyId=owner,name="合成叶酸",specification="0.4mg",dosageForm="片剂"))
            val plan=repo.medications.save(MedicationForm(pregnancyId=owner,medicationId=drug,name="合成叶酸",
                specification="0.4mg",dosageForm="片剂",dose="0.4",unit="mg",frequency="DAILY_TIMES",times="08:00",
                startDate=date,instructions="按医嘱"))
            repo.intakes.save(IntakeForm(pregnancyId=owner,planVersionId=plan,status="TAKEN",
                actualDate=date,actualTime="08:05",note="合成实际服用"))
        }
        openMine()
        ui.onNodeWithTag("profiles-root-list").performScrollToNode(hasText("用药方案"))
        ui.onNodeWithText("用药方案").performClick();settle();waitTag("medication-list")
        // 方案列表由数据流驱动；等行文本出现再断言（全量批次下偶发慢一拍）。
        ui.waitUntil(10_000) { ui.onAllNodesWithText("合成叶酸", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("合成叶酸",substring=true).assertExists()
        assertTrue(ui.onAllNodesWithText("请先创建或恢复档案",substring=true).fetchSemanticsNodes().isEmpty())
        capture("01-medication-list")
        ui.onNodeWithContentDescription("返回上一级").performClick();settle();waitTag("profiles-root-list")
        ui.onNodeWithTag("profiles-root-list").performScrollToNode(hasText("服药记录"))
        ui.onNodeWithText("服药记录").performClick();settle();waitTag("intake-list")
        // The manual backfill lands in the history tab; its note is shown when the row is expanded.
        ui.onNodeWithTag("intake-list").performScrollToNode(hasText("历史"))
        ui.onNodeWithText("历史").performClick();settle()
        ui.waitUntil(10_000){ui.onAllNodesWithText("已服用",substring=true).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("已服用",substring=true).assertExists()
        capture("02-intake-history")
    }

    @Test fun medicationListsStayScopedToTheirOwnArchive() {
        val first=seedProfile("合成备孕A")
        val second=seedProfile("合成备孕B")
        runBlocking {
            val drug=repo.medications.saveDrug(DrugForm(pregnancyId=first,name="只在A的合成药品",specification="1片",dosageForm="片剂"))
            repo.medications.save(MedicationForm(pregnancyId=first,medicationId=drug,name="只在A的合成药品",
                specification="1片",dosageForm="片剂",dose="1",unit="片",frequency="DAILY_TIMES",times="08:00",
                startDate=LocalDate.now().toString()))
        }
        openMine()
        ui.onNodeWithTag("profiles-root-list").performScrollToNode(hasText("用药方案"))
        ui.onNodeWithText("用药方案").performClick();settle();waitTag("medication-list")
        assertTrue(ui.onAllNodesWithText("只在A的合成药品",substring=true).fetchSemanticsNodes().isEmpty())
        model.selectPreconception(first)
        ui.waitUntil(10_000){model.state.value.activePreconception?.id==first}
        ui.onNodeWithContentDescription("返回上一级").performClick();settle();waitTag("profiles-root-list")
        ui.onNodeWithTag("profiles-root-list").performScrollToNode(hasText("用药方案"))
        ui.onNodeWithText("用药方案").performClick();settle();waitTag("medication-list")
        ui.onNodeWithText("只在A的合成药品",substring=true).assertExists()
        assertEquals(second,runBlocking {db.preconceptionDao().allProfiles()}.first {it.id==second}.id)
    }
}
