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
 * E02: the whole preconception journey through the real UI on isolated synthetic data —
 * create the archive, record all six kinds (edit and delete included), query the calendar,
 * record a visit and a medication plan, pause/resume the archive, convert into a pregnancy
 * and undo the conversion. Backup/replace-device and export are covered on the same journey
 * shape by [PreconceptionJourneyBackupTest].
 */
class PreconceptionJourneyUiTest {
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
        file=File(context.cacheDir,"pre-journey-ui-${UUID.randomUUID()}.db")
        db=JournalDatabase.open(context,file,VaultCrypto.randomKey());repo=JournalRepository(db,Clock.systemDefaultZone())
        model=JournalViewModel(repo,SavedStateHandle(),preferences);current=mutableStateOf(model)
        ui.setContent {PregnancyTheme {key(current.value){JournalApp(current.value)}}}
        ui.waitUntil(10_000) {ui.onAllNodesWithTag("welcome-list").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun close() {
        runCatching {ui.activityRule.scenario.close()}
        model.viewModelScope.cancel()
        runBlocking {kotlinx.coroutines.delay(100)}
        db.close();listOf("","-wal","-shm").forEach {File(file.path+it).delete()}}

    private fun waitTag(tag: String){ui.waitUntil(10_000){ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()};ui.waitForIdle()}
    private fun settle(){ui.waitForIdle();ui.mainClock.advanceTimeBy(450);ui.waitForIdle()}
    private fun clickIn(list: String,text: String) {ui.onNodeWithTag(list).performScrollToNode(hasText(text));ui.onNodeWithText(text).performClick();settle()}
    /** Tag-based clicks stay deterministic while the list keeps growing with every saved record. */
    private fun clickTagged(list: String,tag: String) {ui.onNodeWithTag(list).performScrollToNode(hasTestTag(tag));ui.onNodeWithTag(tag).performClick();settle()}
    /** The saved-snackbar overlays the bottom-most add buttons; expire it before the next click. */
    private fun afterSave(){ui.waitForIdle();ui.mainClock.advanceTimeBy(5_000);ui.waitForIdle()}
    /** Espresso's keyboard close is unreliable here; hide the IME via insets, wait, then click. */
    private fun clickWithImeClosed(label: String) {
        val activity=ui.activity
        val decor=activity.window.decorView
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().runOnMainSync {
            androidx.core.view.WindowInsetsControllerCompat(activity.window,decor)
                .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        }
        ui.waitUntil(5_000){androidx.core.view.ViewCompat.getRootWindowInsets(decor)
            ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())==false}
        ui.onNodeWithText(label).performScrollTo().performClick();settle()
    }
    private fun capture(name: String) {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val out=File(context.getExternalFilesDir(null),"verification/ttc-e02/$name.png").apply {parentFile!!.mkdirs()}
        out.outputStream().use {ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    private fun openRecords() {
        ui.waitUntil(10_000){model.state.value.activePreconception!=null}
        ui.onNodeWithText("记录",substring=false).performClick();settle();waitTag("preconception-records-list")
    }
    /** 我的 → 我的档案 → 选中备孕档案 → 再次点击进入档案设置。 */
    private fun selectPreconceptionThenOpenSettings(ownerId: String) {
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

    @Test fun createArchiveSixRecordsEditDeleteAndCalendarQuery() {
        // 1 创建备孕档案
        clickIn("welcome-list","开始记录备孕");waitTag("pre-profile-editor-list")
        ui.onNodeWithTag("pre-profile-title").performTextReplacement("合成旅程备孕");closeSoftKeyboard();settle()
        capture("01-profile-editor")
        clickIn("pre-profile-editor-list","创建档案");waitTag("preconception-home-list")
        val owner=runBlocking {db.preconceptionDao().allProfiles().single().id}
        openRecords()

        // 2 六类记录逐项录入（日期默认今天，均可保存）
        clickTagged("preconception-records-list","add-period");waitTag("period-editor-list")
        ui.onNodeWithTag("period-note").performTextInput("旅程首日");closeSoftKeyboard();settle()
        ui.onNodeWithTag("period-editor-list").performScrollToNode(hasTestTag("save-period"))
        ui.onNodeWithTag("save-period").performClick();settle()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allPeriods().size==1}}
        afterSave();waitTag("preconception-records-list")

        clickTagged("preconception-records-list","add-observation");waitTag("observation-editor-list")
        clickIn("observation-editor-list","多")
        ui.onNodeWithTag("observation-editor-list").performScrollToNode(hasTestTag("save-observation"))
        ui.onNodeWithTag("save-observation").performClick();settle()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allObservations().size==1}}
        afterSave();waitTag("preconception-records-list")

        clickTagged("preconception-records-list","add-lh-test");waitTag("lh-editor-list")
        clickIn("lh-editor-list","阳性")
        ui.onNodeWithTag("lh-editor-list").performScrollToNode(hasTestTag("save-lh-test"))
        ui.onNodeWithTag("save-lh-test").performClick();settle()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allLhTests().size==1}}
        afterSave();waitTag("preconception-records-list")

        clickTagged("preconception-records-list","add-temperature");waitTag("temperature-editor-list")
        ui.onNodeWithTag("temperature-value").performTextInput("36.6");closeSoftKeyboard();settle()
        ui.onNodeWithTag("temperature-editor-list").performScrollToNode(hasTestTag("save-temperature"))
        ui.onNodeWithTag("save-temperature").performClick();settle()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allTemperatures().size==1}}
        afterSave();waitTag("preconception-records-list")

        clickTagged("preconception-records-list","add-intimate");waitTag("intimate-editor-list")
        ui.onNodeWithTag("intimate-editor-list").performScrollToNode(hasTestTag("save-intimate"))
        ui.onNodeWithTag("save-intimate").performClick();settle()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allIntimates().size==1}}
        afterSave();waitTag("preconception-records-list")

        clickTagged("preconception-records-list","add-pregnancy-test");waitTag("pregnancy-test-editor-list")
        clickIn("pregnancy-test-editor-list","阴性")
        ui.onNodeWithTag("pregnancy-test-editor-list").performScrollToNode(hasTestTag("save-pregnancy-test"))
        ui.onNodeWithTag("save-pregnancy-test").performClick();settle()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allPregnancyTests().size==1}}
        afterSave();waitTag("preconception-records-list")
        capture("02-six-records-saved")

        // 记录内容按录入原样保存
        runBlocking {
            assertEquals("旅程首日",db.preconceptionDao().allPeriods().single().note)
            assertEquals("HEAVY",db.preconceptionDao().allObservations().single().flow)
            assertEquals("POSITIVE",db.preconceptionDao().allLhTests().single().result)
            assertEquals("36.6",db.preconceptionDao().allTemperatures().single().decimalValue)
            assertNull(db.preconceptionDao().allIntimates().single().localTime)
            assertEquals("STRIP",db.preconceptionDao().allPregnancyTests().single().method)
            assertEquals("NEGATIVE",db.preconceptionDao().allPregnancyTests().single().result)
        }

        // 3 更正月经记录（编辑）
        val periodId=runBlocking {db.preconceptionDao().allPeriods().single().id}
        ui.onNodeWithTag("preconception-records-list").performScrollToNode(hasTestTag("pre-period-$periodId"))
        ui.onNodeWithTag("pre-period-$periodId").performClick();waitTag("period-editor-list")
        ui.onNodeWithTag("period-note").performTextReplacement("更正后的备注");closeSoftKeyboard();settle()
        clickIn("period-editor-list","保存修改")
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().period(periodId)?.let {it.revision==2L && it.note=="更正后的备注"}==true}}
        afterSave();waitTag("preconception-records-list")

        // 4 删除试纸记录（软删除，原值保留）
        val lhId=runBlocking {db.preconceptionDao().allLhTests().single().id}
        ui.onNodeWithTag("preconception-records-list").performScrollToNode(hasTestTag("pre-lh-$lhId"))
        ui.onNodeWithTag("pre-lh-$lhId").performClick();waitTag("lh-editor-list")
        clickIn("lh-editor-list","删除这条记录")
        ui.onNodeWithText("确认删除").performClick();settle()
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().allLhTests().single().deletedAt!=null}}
        afterSave();waitTag("preconception-records-list")
        capture("03-after-edit-delete")

        // 5 查询：实录日历按日期聚合当天记录
        ui.onNodeWithText("今天",substring=false).performClick();settle();waitTag("preconception-home-list")
        ui.onNodeWithTag("preconception-home-list").performScrollToNode(hasTestTag("home-calendar"))
        ui.onNodeWithTag("home-calendar").performClick();settle();waitTag("preconception-calendar-list")
        ui.onNodeWithTag("cal-day-${LocalDate.now()}").assertExists()
        capture("04-calendar-query")
    }

    @Test fun visitMedicationPauseResumeConvertAndUndoJourney() = pregnancyJourney(endPregnancy = false)

    @Test fun convertedPregnancyEndsAndKeepsVisit() = pregnancyJourney(endPregnancy = true)

    private fun pregnancyJourney(endPregnancy: Boolean) {
        val owner=runBlocking {
            val id=repo.preconception.createProfile("合成旅程B",LocalDate.now().minusDays(30).toString())
            repo.preconception.savePeriod(PreconceptionSave(id),PeriodData(LocalDate.now().toString(),null))
            id
        }
        // 就诊预约（共用表，归属备孕档案）
        ui.onNodeWithText("就诊",substring=false).performClick();settle();waitTag("preconception-visits-list")
        ui.onNodeWithText("记录就诊或预约").performClick();settle()
        ui.waitUntil(10_000){ui.onAllNodesWithText("检查项目（选填）").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("检查项目（选填）").performTextInput("孕前咨询");closeSoftKeyboard();settle()
        ui.onNodeWithText("医院（选填）").performTextInput("合成医院");closeSoftKeyboard();settle()
        capture("05-new-visit")
        ui.onNodeWithText("保存预约").performScrollTo().performClick()
        ui.waitUntil(10_000){runBlocking {db.journalDao().allVisits().count {it.pregnancyId==owner && it.status=="SCHEDULED"}==1}}
        waitTag("preconception-visits-list")

        // 用药方案（共用表，归属备孕档案）
        ui.onNodeWithText("我的",substring=false).performClick();settle();waitTag("profiles-root-list")
        clickIn("profiles-root-list","用药方案");waitTag("medication-list")
        ui.onNodeWithText("新增用药方案").performClick();settle()
        ui.waitUntil(10_000){ui.onAllNodesWithTag("medication-name").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("medication-name").performScrollTo().performTextInput("合成叶酸");closeSoftKeyboard();settle()
        ui.onNodeWithText("固定时刻").performScrollTo().performTextInput("08:00");closeSoftKeyboard();settle()
        capture("06-medication-editor")
        clickWithImeClosed("保存用药方案")
        ui.waitUntil(10_000){runBlocking {db.journalDao().allMedicationPlans().count {it.pregnancyId==owner}==1}}
        waitTag("medication-list")
        // 用药方案是压栈页面：先返回“我的”根，底部标签才可见。
        ui.onNodeWithContentDescription("返回上一级").performClick();settle();waitTag("profiles-root-list")

        // 暂停 → 恢复
        ui.onNodeWithText("今天",substring=false).performClick();settle();waitTag("preconception-home-list")
        ui.onNodeWithTag("preconception-home-list").performScrollToNode(hasTestTag("home-settings"))
        ui.onNodeWithTag("home-settings").performClick();settle();waitTag("pre-profile-settings-list")
        clickIn("pre-profile-settings-list","暂停备孕");waitTag("pre-stage-list")
        capture("07-pause-confirm")
        clickIn("pre-stage-list","确认暂停")
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().profile(owner)?.status=="PAUSED"}}
        waitTag("pre-profile-settings-list")
        clickIn("pre-profile-settings-list","恢复备孕");waitTag("pre-stage-list")
        clickIn("pre-stage-list","确认恢复")
        ui.waitUntil(10_000){runBlocking {db.preconceptionDao().profile(owner)?.status=="ONGOING"}}
        waitTag("pre-profile-settings-list")

        // 转入孕期（末次月经取本档案实际开始）
        ui.onNodeWithTag("pre-profile-settings-list").performScrollToNode(hasTestTag("start-conversion"))
        ui.onNodeWithTag("start-conversion").performClick();settle();waitTag("pre-convert-list")
        ui.onNodeWithTag("pre-convert-list").performScrollToNode(hasTestTag("convert-lmp-${LocalDate.now()}"))
        ui.onNodeWithTag("convert-lmp-${LocalDate.now()}").performClick()
        ui.onNodeWithTag("convert-mode-link").assertIsNotEnabled()
        ui.onNodeWithText("暂无可关联的孕期档案，可新建档案后继续。").assertExists()
        capture("08-convert-confirm")
        ui.onNodeWithTag("pre-convert-list").performScrollToNode(hasTestTag("confirm-convert"))
        ui.onNodeWithTag("confirm-convert").performClick()
        ui.waitUntil(10_000){runBlocking {
            val profile=db.preconceptionDao().profile(owner)
            profile?.status=="CONVERTED" && profile.convertedPregnancyId!=null
        }}
        val pregnancyId=runBlocking {requireNotNull(db.preconceptionDao().profile(owner)?.convertedPregnancyId)}
        ui.waitUntil(10_000){model.state.value.activeId==pregnancyId}
        waitTag("home-list")
        ui.onNodeWithText("已转入孕期，备孕记录保留在原档案").assertIsDisplayed()
        capture("09-pregnancy-home-after-convert")
        assertEquals(LocalDate.now().toString(),runBlocking {db.journalDao().pregnancy(pregnancyId)?.lmpDate})
        // 备孕记录不被复制：孕期侧只有新档案本身
        assertTrue(runBlocking {db.preconceptionDao().allPeriods().single {it.ownerId==owner}.id.isNotEmpty()})

        if (endPregnancy) {
            val visitId = runBlocking {
                repo.saveVisit(null, pregnancyId, LocalDate.now(), null, "", "合成孕期检查", "")
            }
            afterSave()
            ui.onNodeWithText("我的", substring = false).performClick()
            settle()
            waitTag("profiles-root-list")
            clickIn("profiles-root-list", "我的档案")
            waitTag("care-profiles-list")
            clickIn("care-profiles-list", "管理孕期")
            waitTag("profiles-list")
            clickIn("profiles-list", "结束本次孕期")
            ui.onNodeWithText("已有记录会完整保留，你仍可以查看和补录。").assertIsDisplayed()
            ui.onNodeWithText("取消").performClick()
            assertEquals("ONGOING", runBlocking { db.journalDao().pregnancy(pregnancyId)?.status })
            clickIn("profiles-list", "结束本次孕期")
            ui.onNodeWithText("确认结束").performClick()
            ui.waitUntil(10_000) {
                runBlocking { db.journalDao().pregnancy(pregnancyId)?.status == "ENDED" }
            }
            assertEquals(pregnancyId, runBlocking { db.preconceptionDao().profile(owner)?.convertedPregnancyId })
            ui.waitUntil(10_000) { ui.onAllNodesWithText("已结束", substring = false).fetchSemanticsNodes().isNotEmpty() }
            capture("11-ended-pregnancy")
            clickIn("profiles-list", "查看本次记录")
            waitTag("timeline-list")

            assertTrue(runBlocking { db.journalDao().allVisits().any { it.id == visitId && it.pregnancyId == pregnancyId } })
            return
        }

        // 撤销转孕期关联：恢复阶段，目标孕期与就诊保留
        selectPreconceptionThenOpenSettings(owner)
        clickIn("pre-profile-settings-list","撤销转孕期关联");waitTag("pre-undo-conversion-list")
        capture("10-undo-conversion")
        ui.onNodeWithTag("pre-undo-conversion-list").performScrollToNode(hasTestTag("undo-status-ONGOING"))
        ui.onNodeWithTag("undo-status-ONGOING").performClick()
        ui.onNodeWithTag("pre-undo-conversion-list").performScrollToNode(hasTestTag("confirm-undo-conversion"))
        ui.onNodeWithTag("confirm-undo-conversion").performClick()
        ui.waitUntil(10_000){runBlocking {
            val profile=db.preconceptionDao().profile(owner)
            profile?.status=="ONGOING" && profile.convertedPregnancyId==null
        }}
        assertNotNull(runBlocking {db.journalDao().pregnancy(pregnancyId)})
        assertEquals(1,runBlocking {db.journalDao().allVisits().count {it.pregnancyId==owner}})
        assertEquals(1,runBlocking {db.journalDao().allMedicationPlans().count {it.pregnancyId==owner}})
    }
}
