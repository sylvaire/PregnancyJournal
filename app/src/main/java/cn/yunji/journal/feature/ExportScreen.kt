package cn.yunji.journal.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.yunji.journal.core.designsystem.JournalButton
import cn.yunji.journal.core.designsystem.JournalError
import cn.yunji.journal.core.designsystem.JournalCheckboxRow
import cn.yunji.journal.core.designsystem.JournalField
import cn.yunji.journal.core.designsystem.JournalSectionTitle
import cn.yunji.journal.core.designsystem.JournalTextAction
import cn.yunji.journal.core.designsystem.JournalCard
import cn.yunji.journal.core.designsystem.JournalExpandable
import cn.yunji.journal.core.designsystem.JournalSettingRow
import cn.yunji.journal.core.designsystem.RecordRow

@Composable
fun ExportScreen(controller: ExportController) {
    val state by controller.state.collectAsStateWithLifecycle()
    ExportContent(state, controller::updateRange, controller::toggleSection, controller::setOriginals,
        controller::setTrash, controller::setSensitive, controller::acknowledgePlaintext, controller::preview,
        controller::startDataExport, controller::startSummaryPdf, controller::cancel)
}

@Composable
internal fun ExportContent(state: ExportUiState, updateRange: (String, String) -> Unit,
    toggleSection: (String) -> Unit, setOriginals: (Boolean) -> Unit, setTrash: (Boolean) -> Unit,
    setSensitive: (Boolean) -> Unit,
    acknowledge: (Boolean) -> Unit, preview: () -> Unit, exportData: () -> Unit, exportSummary: () -> Unit,
    cancel: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp).testTag("export-screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        var scopeExpanded by rememberSaveable { mutableStateOf(false) }

        JournalField(state.from, { updateRange(it, state.to) }, "开始日期（选填）",
            placeholder = "不限", enabled = !state.busy, modifier = Modifier.testTag("export-from"))
        JournalField(state.to, { updateRange(state.from, it) }, "结束日期（选填）",
            placeholder = "不限", enabled = !state.busy, modifier = Modifier.testTag("export-to"))
        if (!state.rangeValid) JournalError("日期范围无效，请检查起止日期。")

        RecordRow("选择导出内容", "已选择 ${state.sections.size} 类资料",
            "ic-filter.svg", { scopeExpanded = !scopeExpanded }, Modifier.testTag("export-scope-toggle"),
            expanded = scopeExpanded)
        JournalExpandable(visible = scopeExpanded) {
            JournalCard {
                cn.yunji.journal.core.export.ExportScope.ALL_SECTIONS.forEach { section ->
                    val sensitive = section in cn.yunji.journal.core.export.ExportScope.SENSITIVE_SECTIONS
                    JournalCheckboxRow(
                        checked = section in state.sections,
                        onCheckedChange = { toggleSection(section) },
                        label = sectionLabel(section) + if (sensitive) "（敏感，默认不导出）" else "",
                        enabled = !state.busy && (!sensitive || state.includeSensitive),
                        modifier = Modifier.testTag("export-section-$section"),
                    )
                }
            }
        }
        JournalCard {
        JournalSettingRow("包含原件", state.includeOriginals, setOriginals, enabled = !state.busy,
            switchModifier = Modifier.testTag("export-originals"))
        JournalSettingRow("包含回收站记录", state.includeTrash, setTrash, enabled = !state.busy,
            switchModifier = Modifier.testTag("export-trash"))
        JournalSettingRow("包含同房等敏感记录", state.includeSensitive, setSensitive, enabled = !state.busy,
            switchModifier = Modifier.testTag("export-sensitive"))
        }

        JournalTextAction(if (state.loading) "正在统计…" else "统计当前范围",
            Modifier.testTag("export-preview"), enabled = !state.loading && !state.busy, onClick = preview)
        if (state.preview.isNotEmpty()) {
            JournalCard {
                val total = state.preview.values.sum()
                Text("当前范围共 $total 条记录", Modifier.testTag("export-preview-total"))
                state.preview.filterValues { it > 0 }.forEach { (name, count) ->
                    Text("$name：$count", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        JournalCard(soft = state.plaintextAcknowledged) {
            JournalCheckboxRow(state.plaintextAcknowledged, acknowledge, "我了解导出内容为明文，将自行妥善保管",
                enabled = !state.busy, modifier = Modifier.testTag("export-ack"))
        }
        JournalButton("导出数据包 ZIP", Modifier.testTag("export-data"), enabled = state.canStart, icon = "ic-export.svg", onClick = exportData)
        JournalButton("生成就诊摘要 PDF", Modifier.testTag("export-summary"), enabled = state.canStart, secondary = true, icon = "ic-file-text.svg", onClick = exportSummary)
        if (state.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            JournalButton("取消导出", secondary = true, onClick = cancel)
        }
        state.message?.let { Text(it, color = if (state.lastResult != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("export-message")) }
        state.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("export-detail")) }
    }
}

private fun sectionLabel(section: String) = when (section) {
    "pregnancies" -> "孕期档案"
    "date_revisions" -> "日期依据历史"
    "visits" -> "产检记录"
    "attachments" -> "资料与原件"
    "deletion_batches" -> "删除批次"
    "medications" -> "药品"
    "medication_plans" -> "用药方案"
    "medication_occurrences" -> "服药计划点"
    "medication_intakes" -> "服药记录"
    "metric_definitions" -> "指标定义"
    "measurements" -> "健康测量"
    "measurement_values" -> "测量数值"
    "journal_entries" -> "日常记录"
    "custom_reminders" -> "自定义提醒"
    "preconception_profiles" -> "备孕档案"
    "preconception_stage_history" -> "备孕阶段历史"
    "menstrual_periods" -> "月经记录"
    "daily_observations" -> "日常观察"
    "lh_tests" -> "排卵试纸"
    "basal_temperatures" -> "基础体温"
    "temperature_primaries" -> "体温主记录"
    "pregnancy_tests" -> "验孕记录"
    "preconception_attachment_links" -> "资料与记录关联"
    "intimate_records" -> "同房记录"
    else -> section
}
