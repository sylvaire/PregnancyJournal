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

/** D01: active conversion from an archive page and the non-destructive undo flow. */
class PreconceptionConversionUiTest {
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
        file=File(context.cacheDir,"ttc-convert-ui-${UUID.randomUUID()}.db")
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
    }
    private fun waitTag(tag: String){ui.waitUntil(10_000){ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()};ui.waitForIdle()}
    private fun settle(){ui.waitForIdle();ui.mainClock.advanceTimeBy(450);ui.waitForIdle()}
    private fun capture(name: String) {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val out=File(context.getExternalFilesDir(null),"verification/ttc-d01/$name.png").apply {parentFile!!.mkdirs()}
        out.outputStream().use {ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    private fun seed(): Pair<String,LocalDate> = runBlocking {
        val owner=repo.preconception.createProfile("合成备孕",LocalDate.now().minusDays(30).toString())
        val start=LocalDate.now().minusDays(9)
        repo.preconception.savePeriod(PreconceptionSave(owner),PeriodData(start.toString(),start.plusDays(4).toString()))
        owner to start
    }
    private fun openSettingsFromHome() {
        waitTag("preconception-home-list")
        ui.onNodeWithTag("preconception-home-list").performScrollToNode(hasText("档案设置"))
        ui.onNodeWithText("档案设置").performClick();settle();waitTag("pre-profile-settings-list")
    }
    /** 我的 → 我的档案 → 选中备孕档案 → 再次点击进入档案设置。 */
    private fun selectPreconceptionThenOpenSettings(ownerId: String) {
        ui.waitUntil(10_000){model.state.value.activeOwnerId!=null}
        ui.onNodeWithText("我的",substring=false).performClick();settle();waitTag("profiles-root-list")
        ui.onNodeWithTag("profiles-root-list").performScrollToNode(hasText("我的档案"))
        ui.onNodeWithText("我的档案").performClick();settle();waitTag("care-profiles-list")
        ui.waitUntil(10_000){model.state.value.preconceptions.any {it.id==ownerId}}
        ui.onNodeWithTag("care-profiles-list").performScrollToNode(hasTestTag("pre-profile-$ownerId"))
        ui.onNodeWithTag("pre-profile-$ownerId").performClick();settle()
        if(ui.onAllNodesWithTag("pre-profile-settings-list").fetchSemanticsNodes().isEmpty()) {
            ui.onNodeWithTag("care-profiles-list").performScrollToNode(hasTestTag("pre-profile-$ownerId"))
            ui.onNodeWithTag("pre-profile-$ownerId").performClick();settle()
        }
        waitTag("pre-profile-settings-list")
    }
    @Test fun convertFromArchiveSettingsCreatesPregnancyAndUndoKeepsRecords() {
        val (owner,start)=seed()
        openSettingsFromHome()
        ui.onNodeWithTag("pre-profile-settings-list").performScrollToNode(hasTestTag("start-conversion"))
        ui.onNodeWithTag("start-conversion").performClick();settle();waitTag("pre-convert-list")
        // 末次月经选项由档案的月经数据流驱动；等选项本身出现后再滚动。
        ui.waitUntil(10_000){ui.onAllNodesWithTag("convert-lmp-${start}").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("pre-convert-list").performScrollToNode(hasTestTag("convert-lmp-${start}"))
        ui.onNodeWithTag("convert-lmp-$start").performClick()
        ui.onNodeWithTag("pre-convert-list").performScrollToNode(hasTestTag("confirm-convert"))
        capture("01-convert-confirm")
        ui.onNodeWithTag("confirm-convert").performClick()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().profile(owner)?.status=="CONVERTED"}}
        val pregnancyId=runBlocking {requireNotNull(db.preconceptionDao().profile(owner)?.convertedPregnancyId)}
        val pregnancy=runBlocking {requireNotNull(db.journalDao().pregnancy(pregnancyId))}
        assertEquals(start.toString(),pregnancy.lmpDate)
        // Conversion lands on the target pregnancy home.
        ui.waitUntil(10_000){model.state.value.activeId==pregnancyId}
        waitTag("home-list")
        capture("02-target-pregnancy-home")
        // Undo from the converted archive keeps the pregnancy and its records.
        runBlocking {repo.saveVisit(null,pregnancyId,LocalDate.now().plusDays(2),null,"合成医院","产检","")}
        selectPreconceptionThenOpenSettings(owner)
        ui.onNodeWithTag("pre-profile-settings-list").performScrollToNode(hasTestTag("start-undo-conversion"))
        ui.onNodeWithTag("start-undo-conversion").performClick();settle();waitTag("pre-undo-conversion-list")
        capture("03-undo-conversion")
        ui.onNodeWithTag("pre-undo-conversion-list").performScrollToNode(hasTestTag("confirm-undo-conversion"))
        ui.onNodeWithTag("confirm-undo-conversion").performClick()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().profile(owner)?.status=="ONGOING"}}
        assertNull(runBlocking {db.preconceptionDao().profile(owner)?.convertedPregnancyId})
        assertNotNull(runBlocking {db.journalDao().pregnancy(pregnancyId)})
        assertEquals(1,runBlocking {db.journalDao().allVisits().size})
    }

    @Test fun linkModeRequiresAnExistingPregnancy() {
        val (owner,_)=seed()
        runBlocking {repo.savePregnancy(null,"已有孕期",null,null,"","")}
        val existing=runBlocking {db.journalDao().allPregnancies().single().id}
        selectPreconceptionThenOpenSettings(owner)
        ui.onNodeWithTag("pre-profile-settings-list").performScrollToNode(hasTestTag("start-conversion"))
        ui.onNodeWithTag("start-conversion").performClick();settle();waitTag("pre-convert-list")
        ui.onNodeWithTag("pre-convert-list").performScrollToNode(hasTestTag("convert-mode-link"))
        ui.onNodeWithTag("convert-mode-link").performClick();settle()
        ui.onNodeWithTag("pre-convert-list").performScrollToNode(hasTestTag("convert-target-$existing"))
        ui.onNodeWithTag("convert-target-$existing").performClick()
        ui.onNodeWithTag("pre-convert-list").performScrollToNode(hasTestTag("confirm-convert"))
        ui.onNodeWithTag("confirm-convert").performClick()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().profile(owner)?.status=="CONVERTED"}}
        assertEquals(existing,runBlocking {db.preconceptionDao().profile(owner)?.convertedPregnancyId})
        assertEquals(1,runBlocking {db.journalDao().allPregnancies().size})
    }
}