package cn.yunji.journal

import androidx.compose.ui.test.*
import cn.yunji.journal.core.designsystem.PregnancyTheme
import cn.yunji.journal.data.ActivePregnancyPreferences
import cn.yunji.journal.data.PeriodData
import cn.yunji.journal.data.PreconceptionSave
import cn.yunji.journal.feature.JournalApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/**
 * E03: preconception pages under the extreme matrix “系统字体200% + 深色 + 横屏”.
 * Home/records, actual-record calendar, visits, archive settings with pause and conversion
 * confirm pages, reminder settings and the export page with its sensitive switch.
 *
 * Only runs when the device is switched to the extreme configuration (same Assume pattern as
 * [ExtremeLayoutMatrixPagesTest]); the ordinary-font portrait pass is the regular UI suite.
 */
class PreconceptionPagesMatrixTest : PageMatrixBaseTest() {
    override fun requiresExtremeConfiguration() = true

    private lateinit var ownerId: String

    override fun seedExtraArchives() {
        ownerId = runBlocking {
            val owner = repository.preconception.createProfile("极端矩阵备孕", LocalDate.now().minusDays(30).toString())
            repository.preconception.savePeriod(PreconceptionSave(owner), PeriodData(LocalDate.now().minusDays(9).toString(), LocalDate.now().minusDays(5).toString()))
            repository.preconception.saveObservation(PreconceptionSave(owner),
                cn.yunji.journal.data.ObservationData(LocalDate.now().minusDays(1).toString(), flow = "HEAVY", note = "极端矩阵观察备注，长度适中"))
            repository.preconception.saveLhTest(PreconceptionSave(owner),
                cn.yunji.journal.data.LhTestData(LocalDate.now().minusDays(1).toString(), "08:00", "Asia/Shanghai", result = "POSITIVE"))
            repository.preconception.saveTemperature(PreconceptionSave(owner),
                cn.yunji.journal.data.TemperatureData(LocalDate.now().minusDays(1).toString(), "07:00", "Asia/Shanghai", value = "36.50", makePrimary = true))
            repository.preconception.saveIntimate(PreconceptionSave(owner),
                cn.yunji.journal.data.IntimateData(LocalDate.now().minusDays(2).toString()))
            repository.preconception.savePregnancyTest(PreconceptionSave(owner),
                cn.yunji.journal.data.PregnancyTestData(date = LocalDate.now().minusDays(1).toString(), time = "09:00", zoneId = "Asia/Shanghai", result = "UNCERTAIN"))
            repository.saveVisit(null, owner, LocalDate.now().plusDays(3), null, "极端矩阵医院", "孕前咨询", "")
            repository.saveCustomReminder(null, owner, "测体温提醒", "", LocalDate.now().plusDays(1), LocalTime.NOON, "DAILY", LocalDate.now().plusDays(7))
            owner
        }
    }

    override fun createPreferences(): ActivePregnancyPreferences {
        val pregnancy = MutableStateFlow<String?>(null)
        val preconception = MutableStateFlow<String?>(ownerId)
        return object : ActivePregnancyPreferences {
            override val activePregnancy = pregnancy
            override val activePreconception = preconception
            override suspend fun selectPregnancy(id: String) { pregnancy.value = id; preconception.value = null }
            override suspend fun selectPreconception(id: String?) { preconception.value = id }
        }
    }

    /** 导出页需要真实投影统计：直接经种子库构建 ExportService，不接触任何真实数据。 */
    override fun createExportAccess(): dagger.Lazy<cn.yunji.journal.data.ExportAccess> = dagger.Lazy {
        val importer = requireNotNull(fixtureImporter) { "fixture importer missing" }
        val service = cn.yunji.journal.data.ExportService(context, db, importer, "pages-matrix-vault", java.time.Clock.systemUTC())
        object : cn.yunji.journal.data.ExportAccess {
            override suspend fun preview(request: cn.yunji.journal.data.ExportRequest) = service.preview(request)
            override suspend fun exportData(destination: android.net.Uri, request: cn.yunji.journal.data.ExportRequest) =
                service.exportDataPackage(destination, request)
            override suspend fun exportSummary(destination: android.net.Uri, request: cn.yunji.journal.data.ExportRequest) =
                service.exportSummaryPdf(destination, request)
        }
    }

    private fun launchPreconceptionApp() {
        ui.setContent { PregnancyTheme { JournalApp(model) } }
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("preconception-home-list").fetchSemanticsNodes().isNotEmpty() }
        settle()
    }

    private fun openPreTab(label: String, pageTag: String) {
        ui.onNode(hasText(label) and hasClickAction()).performClick()
        settle()
        ui.waitUntil(10_000) { ui.onAllNodes(hasTestTag(pageTag)).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag(pageTag).assertIsDisplayed()
    }

    private fun auditAndShoot(listTag: String, label: String, shot: String, rounds: Int = 2) {
        scrollAndAudit(listTag, label, rounds)
        screenshot(shot, listTag)
    }

    // ---------- p1. 备孕首页 + 记录页（六类记录种子后） ----------
    @Test fun p1PreconceptionHomeAndRecordsExtreme() {
        assertExtreme()
        launchPreconceptionApp()
        assertNoTruncationOnAllTexts("备孕首页")
        assertTrue("备孕首页可点击节点过少", auditClickableSemantics("备孕首页") >= 3)
        screenshot("pre-p1-home.png", "preconception-home-list")

        openPreTab("记录", "preconception-records-list")
        assertNoTruncationOnAllTexts("记录页首屏")
        // 六个分区标题与每条种子记录都可读、可达（顺序与列表一致，保证惰性向前滚动可达）。
        listOf("月经记录", "排卵试纸", "基础体温", "同房记录（隐私）", "验孕记录", "日常观察").forEach { heading ->
            scrollListTo("preconception-records-list", heading, substring = true)
            assertNoTruncation(hasText(heading, substring = true), "记录分区“$heading”")
        }
        auditAndShoot("preconception-records-list", "备孕记录页", "pre-p1-records.png", rounds = 3)
        val audited = auditClickableSemantics("备孕记录页")
        assertTrue("备孕记录页可点击节点过少，实际 $audited", audited >= 6)
    }

    // ---------- p2. 实录日历 ----------
    @Test fun p2PreconceptionCalendarExtreme() {
        assertExtreme()
        launchPreconceptionApp()
        ui.onNodeWithTag("preconception-home-list").performScrollToNode(hasTestTag("home-calendar"))
        ui.onNodeWithTag("home-calendar").performClick(); settle()
        ui.waitUntil(10_000) { ui.onAllNodes(hasTestTag("preconception-calendar-list")).fetchSemanticsNodes().isNotEmpty() }
        // 筛选标签与当日格在横屏 200% 字体下不截断。
        listOf("月经", "观察", "试纸", "体温", "验孕").forEach { chip ->
            ui.onNodeWithTag("preconception-calendar-list").performScrollToNode(hasText(chip, substring = true))
        }
        auditAndShoot("preconception-calendar-list", "实录日历", "pre-p2-calendar.png", rounds = 2)
    }

    // ---------- p3. 就诊列表 + 就诊编辑长表单 ----------
    @Test fun p3PreconceptionVisitsExtreme() {
        assertExtreme()
        launchPreconceptionApp()
        openPreTab("就诊", "preconception-visits-list")
        assertNoTruncationOnAllTexts("就诊页首屏")
        ui.onNodeWithTag("preconception-visits-list").performScrollToNode(hasText("记录就诊或预约"))
        ui.onNodeWithText("记录就诊或预约").assertIsDisplayed().performClick(); settle()
        ui.waitUntil(10_000) { ui.onAllNodesWithText("检查项目（选填）").fetchSemanticsNodes().isNotEmpty() }
        hideKeyboard()
        assertNoTruncationOnAllTexts("就诊编辑表单")
        assertTrue("就诊编辑表单可点击节点过少", auditClickableSemantics("就诊编辑表单") >= 2)
        ui.onNodeWithContentDescription("返回上一级").performClick(); settle()
        ui.waitUntil(10_000) { ui.onAllNodes(hasTestTag("preconception-visits-list")).fetchSemanticsNodes().isNotEmpty() }
        scrollListTo("preconception-visits-list", "孕前咨询", substring = true)
        assertNoTruncation(hasText("孕前咨询", substring = true), "就诊行说明")
        screenshot("pre-p3-visits.png", "preconception-visits-list")
    }

    // ---------- p4. 档案设置 + 暂停确认 + 转入孕期确认 ----------
    @Test fun p4ArchiveSettingsLifecyclePagesExtreme() {
        assertExtreme()
        launchPreconceptionApp()
        ui.onNodeWithTag("preconception-home-list").performScrollToNode(hasTestTag("home-settings"))
        ui.onNodeWithTag("home-settings").performClick(); settle()
        ui.waitUntil(10_000) { ui.onAllNodes(hasTestTag("pre-profile-settings-list")).fetchSemanticsNodes().isNotEmpty() }
        assertNoTruncationOnAllTexts("档案设置")
        screenshot("pre-p4-settings.png", "pre-profile-settings-list")
        // 暂停确认页：影响说明与确认按钮完整可达。
        ui.onNodeWithTag("pre-profile-settings-list").performScrollToNode(hasText("暂停备孕"))
        ui.onNodeWithText("暂停备孕").assertIsDisplayed().performClick(); settle()
        ui.waitUntil(10_000) { ui.onAllNodes(hasTestTag("pre-stage-list")).fetchSemanticsNodes().isNotEmpty() }
        assertNoTruncationOnAllTexts("暂停确认页")
        screenshot("pre-p4-pause.png", "pre-stage-list")
        ui.onNodeWithContentDescription("返回上一级").performClick(); settle()
        ui.waitUntil(10_000) { ui.onAllNodes(hasTestTag("pre-profile-settings-list")).fetchSemanticsNodes().isNotEmpty() }
        // 转入孕期确认页：影响清单 + 末次月经选项 + 确认按钮。
        ui.onNodeWithTag("pre-profile-settings-list").performScrollToNode(hasTestTag("start-conversion"))
        ui.onNodeWithTag("start-conversion").assertIsDisplayed().performClick(); settle()
        ui.waitUntil(10_000) { ui.onAllNodes(hasTestTag("pre-convert-list")).fetchSemanticsNodes().isNotEmpty() }
        // 极端字体下确认按钮在折叠线以下；先滚动到按钮文本使其组合，再断言与截图。
        scrollListTo("pre-convert-list", "确认转入孕期")
        assertNoTruncationOnAllTexts("转入孕期确认页")
        assertEquals("转入确认页可点击节点不足", 3, auditClickableSemantics("转入孕期确认页"))
        screenshot("pre-p4-convert.png", "pre-convert-list")
    }

    // ---------- p5. 提醒设置 + 导出资料（含敏感开关） ----------
    @Test fun p5ReminderSettingsAndExportExtreme() {
        assertExtreme()
        launchPreconceptionApp()
        openProfileRow("提醒设置")
        ui.waitUntil(10_000) { ui.onAllNodes(hasTestTag("reminder-settings")).fetchSemanticsNodes().isNotEmpty() }
        // 备孕自定义提醒行与“就诊提醒”标题在极端配置下完整。
        scrollListTo("reminder-settings", "测体温提醒")
        assertNoTruncation(hasText("测体温提醒"), "备孕自定义提醒行")
        auditAndShoot("reminder-settings", "提醒设置", "pre-p5-reminders.png", rounds = 2)
        ui.onNodeWithContentDescription("返回上一级").performClick(); settle()
        ui.waitUntil(10_000) { ui.onAllNodes(hasTestTag("profiles-root-list")).fetchSemanticsNodes().isNotEmpty() }

        openProfileRow("导出资料")
        ui.waitUntil(10_000) { ui.onAllNodes(hasTestTag("export-screen")).fetchSemanticsNodes().isNotEmpty() }
        // 敏感开关按其稳定 testTag 定位（行本身不可点，开关才可点）。
        ui.onNodeWithTag("export-screen").performScrollToNode(hasTestTag("export-sensitive"))
        ui.onNodeWithTag("export-sensitive").assertExists()
        assertNoTruncation(hasText("包含同房等敏感记录"), "敏感开关行")
        // 展开范围后，同房分区标注“（敏感，默认不导出）”，默认未勾选。
        ui.onNodeWithTag("export-scope-toggle").performScrollTo().performClick(); settle()
        ui.onNode(hasText("同房记录（敏感，默认不导出）")).performScrollTo()
        assertNoTruncation(hasText("同房记录（敏感，默认不导出）"), "同房分区标注")
        assertNoTruncationOnAllTexts("导出资料页")
        screenshot("pre-p5-export.png", "export-screen")
    }
}
