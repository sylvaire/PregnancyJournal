package cn.yunji.journal.feature

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.yunji.journal.core.database.MedicationPlanEntity
import cn.yunji.journal.core.database.MedicationEntity
import cn.yunji.journal.core.designsystem.*
import cn.yunji.journal.data.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.flowOf

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MedicationListScreen(pregnancyId: String?, model: JournalViewModel, add: () -> Unit, edit: (String) -> Unit, history: (String) -> Unit,catalog: ()->Unit) {
    if (pregnancyId == null) { Inset { Text("请先创建或恢复档案，再记录用药方案。") }; return }
    val plans by remember(pregnancyId, model) { model.medications.plans(pregnancyId) }.collectAsStateWithLifecycle(emptyList())
    val drugs by remember(pregnancyId, model) { model.medications.medications(pregnancyId) }.collectAsStateWithLifecycle(emptyList())
    val busy by model.busy.collectAsStateWithLifecycle()
    var statusChange by remember { mutableStateOf<Pair<String,String>?>(null) }
    LazyColumn(modifier = Modifier.testTag("medication-list"), contentPadding = PaddingValues(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Inset { JournalButton("新增用药方案", enabled = !busy, onClick = add) } }
        item {Inset {JournalButton("管理药品",secondary=true,onClick=catalog)}}
        if (plans.isEmpty()) item { Inset { JournalCard { JournalSectionTitle("还没有用药方案") } } }
        items(plans, key = { it.logicalPlanId }, contentType = { "medication-plan" }) { plan ->
            val drug = drugs.firstOrNull { it.id == plan.medicationId }
            var showingActions by remember { mutableStateOf(false) }
            Inset { JournalCard {
                JournalContentHeading(plan.medicationName.ifBlank {drug?.name ?: "药品"},"${medicationStatusLabel(plan.status)} · 第${plan.version}版")
                Text(listOf(plan.medicationSpecification,plan.medicationDosageForm).filter {it.isNotBlank()}.joinToString(" · "))
                PlanSummary(plan)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (plan.status != "ENDED") JournalTextAction("修改方案", enabled = !busy, onClick = { edit(plan.id) })
                    if (plan.status == "ENDED") {
                        JournalTextAction("历史版本", onClick = { history(plan.logicalPlanId) })
                    } else Box {
                        JournalTextAction("更多操作", Modifier.testTag("medication-more-${plan.logicalPlanId}"),
                            onClick = { showingActions = true })
                        JournalDropdownMenu(showingActions, { showingActions = false }) {
                            JournalMenuItem(text = { Text("历史版本") },
                                leadingIcon = { DesignIcon("ic-history.svg", size = 20.dp) },
                                onClick = {
                                showingActions = false
                                history(plan.logicalPlanId)
                            })
                            JournalMenuItem(text = { Text(if (plan.status == "ACTIVE") "暂停" else "恢复方案") },
                                leadingIcon = { DesignIcon(if (plan.status == "ACTIVE") "ic-clock.svg" else "ic-refresh.svg", size = 20.dp) },
                                enabled = !busy, onClick = {
                                    showingActions = false
                                    statusChange = plan.id to if (plan.status == "ACTIVE") "PAUSED" else "ACTIVE"
                                })
                            JournalDivider(Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                            JournalMenuItem(text = { Text("结束方案", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { DesignIcon("ic-calendar-x.svg", size = 20.dp, tint = MaterialTheme.colorScheme.error) },
                                enabled = !busy, onClick = {
                                    showingActions = false
                                    statusChange = plan.id to "ENDED"
                                })
                        }
                    }
                }
            } }
        }
    }
    statusChange?.let { (id, status) ->
        val label = when(status) { "PAUSED" -> "暂停"; "ACTIVE" -> "恢复"; else -> "结束" }
        JournalAlertDialog(
            onDismissRequest = { statusChange = null },
            title = "${label}记录中的方案？",
            confirmLabel = "确认$label",
            confirmDanger = status == "ENDED",
            confirmModifier = Modifier.testTag("confirm-medication-status"),
            onConfirm = { statusChange = null; model.medicationStatus(id, status) },
        ) {
            Text(if (status == "ENDED") "将记录为已结束，历史版本保留。需要再次记录时请新增方案；这里只记录状态，不代替医生的用药安排。" else "状态变更会保留为新版本，之前的内容仍可查看；这里只记录状态，不代替医生的用药安排。")
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun MedicationEditorScreen(form: MedicationForm, model: JournalViewModel, busy: Boolean) {
    val drugs by remember(form.pregnancyId, model) { model.medications.medications(form.pregnancyId) }.collectAsStateWithLifecycle(emptyList())
    var chooseDrug by remember { mutableStateOf(false) }
    var chooseFrequency by remember { mutableStateOf(false) }
    var attempted by rememberSaveable(form.id, form.pregnancyId) { mutableStateOf(false) }
    fun update(value: MedicationForm) { model.updateMedication(value) }
    val failure = remember(form) { runCatching { MedicationRules.normalize(form) }.exceptionOrNull() }
    val inputError = failure as? MedicationInputError
    val focus = remember { MedicationInput.entries.associateWith { FocusRequester() } }
    fun errorFor(input: MedicationInput): String? =
        inputError?.takeIf { attempted && it.input == input }?.message
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (form.id == null && drugs.isNotEmpty()) Box {
            JournalPickerField(
                label = if (form.medicationId == null) "选择已有药品（可选）" else "关联药品",
                value = if (form.medicationId == null) null else form.name.ifBlank { "已选药品" },
                onClick = { chooseDrug = true },
                enabled = !busy,
                icon = "cfd63.svg",
                iconRotation = 90f,
            )
            JournalDropdownMenu(chooseDrug, { chooseDrug = false }) {
                JournalMenuItem(text = { Text("录入新药品") },
                    trailingIcon = if (form.medicationId == null) ({ DesignIcon("ic-check.svg", size = 18.dp) }) else null,
                    onClick = { chooseDrug = false; update(form.copy(medicationId = null, name = "", specification = "", dosageForm = "",expectedMedicationRevision=null)) })
                drugs.forEach { drug -> JournalMenuItem(text = { Text(listOf(drug.name, drug.specification).filter { it.isNotBlank() }.joinToString(" · ")) },
                    trailingIcon = if (form.medicationId == drug.id) ({ DesignIcon("ic-check.svg", size = 18.dp) }) else null,
                    onClick = {
                    chooseDrug = false; update(form.copy(medicationId = drug.id, name = drug.name, specification = drug.specification, dosageForm = drug.dosageForm,expectedMedicationRevision=drug.revision))
                }) }
            }
        }
        JournalCard {
            JournalField(form.name, { update(form.copy(name = it.take(100))) }, "药品名称",
                readOnly = form.medicationId != null, modifier = Modifier.focusRequester(focus.getValue(MedicationInput.NAME)).testTag("medication-name"),
                isError = errorFor(MedicationInput.NAME) != null, supportingText = errorFor(MedicationInput.NAME))
            JournalField(form.specification, { update(form.copy(specification = it.take(120))) }, "规格",
                readOnly = form.medicationId != null)
            JournalField(form.dosageForm, { update(form.copy(dosageForm = it.take(40))) }, "剂型",
                readOnly = form.medicationId != null)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            JournalField(form.dose, { update(form.copy(dose = it.take(20))) }, "每次剂量",
                modifier = Modifier.weight(1f).focusRequester(focus.getValue(MedicationInput.DOSE)).testTag("medication-dose"),
                isError = errorFor(MedicationInput.DOSE) != null, supportingText = errorFor(MedicationInput.DOSE))
            JournalField(form.unit, { update(form.copy(unit = it.take(20))) }, "单位",
                modifier = Modifier.weight(1f).focusRequester(focus.getValue(MedicationInput.UNIT)).testTag("medication-unit"),
                isError = errorFor(MedicationInput.UNIT) != null, supportingText = errorFor(MedicationInput.UNIT))
        }
        Box {
            JournalPickerField(
                label = "用药频次",
                value = MEDICATION_FREQUENCIES.getValue(form.frequency),
                onClick = { chooseFrequency = true },
                enabled = !busy,
                icon = "cfd63.svg",
                iconRotation = 90f,
            )
            JournalDropdownMenu(chooseFrequency, { chooseFrequency = false }) { MEDICATION_FREQUENCIES.forEach { (key, label) -> JournalMenuItem(text = { Text(label) }, trailingIcon = if (form.frequency == key) ({ DesignIcon("ic-check.svg", size = 18.dp) }) else null, onClick = { chooseFrequency = false; update(form.copy(frequency = key)) }) } }
        }
        if (form.frequency in setOf("DAILY_TIMES", "WEEKLY_TIMES", "ONCE")) {
            RecordTimeField(form.times, { update(form.copy(times = it)) }, "固定时刻", enabled=!busy, appendToList=form.frequency!="ONCE")
        }
        if (form.frequency == "WEEKLY_TIMES") FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val weekdays = form.weekdays.split(',').filter(String::isNotBlank).toSet()
            listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日").forEachIndexed { index, label ->
                val day = (index + 1).toString()
                val selected = day in weekdays
                JournalTag(selected, onClick = {
                    val updated = if (selected) weekdays - day else weekdays + day
                    update(form.copy(weekdays = updated.sorted().joinToString(",")))
                }, label = { Text(label) }, enabled = !busy, multiSelect = true)
            }
        }
        DateField(if (form.frequency == "ONCE") "用药日期" else "开始日期", form.startDate, { update(form.copy(startDate = it)) }, required = true)
        if (form.frequency != "ONCE") {
            DateField("结束日期", form.endDate, { update(form.copy(endDate = it)) })
            if (form.endDate.isNotEmpty()) JournalTextAction("清除结束日期", onClick = { update(form.copy(endDate = "")) })
        }
        FormField("医嘱来源", form.source, { update(form.copy(source = it)) }, 240)
        FormField("医嘱原文与备注", form.instructions, { update(form.copy(instructions = it)) }, 10_000, false,
            modifier = Modifier.focusRequester(focus.getValue(MedicationInput.INSTRUCTIONS)),
            supportingError = errorFor(MedicationInput.INSTRUCTIONS))
        Text("按当前设备时区记录", style = MaterialTheme.typography.bodySmall)
        if (attempted && failure != null && inputError == null) {
            JournalError(failure.message ?: "请检查填写内容", Modifier.testTag("medication-validation"))
        }
        JournalButton(if (busy) "正在保存…" else "保存用药方案", enabled = !busy, onClick = {
            attempted = true
            if (failure == null) model.saveMedication()
            else inputError?.let { focus.getValue(it.input).requestFocus() }
        })
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
internal fun MedicationHistoryScreen(id: String, model: JournalViewModel,versionId: String?=null) {
    val history by remember(id, model) { model.medications.history(id) }.collectAsStateWithLifecycle(emptyList())
    val pregnancyId = history.firstOrNull()?.pregnancyId
    val drugs by remember(pregnancyId, model) { pregnancyId?.let { model.medications.medications(it) } ?: flowOf(emptyList<MedicationEntity>()) }.collectAsStateWithLifecycle(emptyList())
    val drug = drugs.firstOrNull { it.id == history.firstOrNull()?.medicationId }
    val currentDrugSummary = drug?.let { listOf(it.name, it.specification).filter(String::isNotBlank).joinToString(" · ") }.orEmpty()
    val latestDrugSummary = history.firstOrNull()?.let { listOf(it.medicationName, it.medicationSpecification).filter(String::isNotBlank).joinToString(" · ") }.orEmpty()
    val showCurrentDrug = currentDrugSummary.isNotBlank() && currentDrugSummary != latestDrugSummary
    val list=rememberLazyListState()
    LaunchedEffect(versionId,history,drug?.id,showCurrentDrug) {
        val index=history.indexOfFirst {it.id==versionId}
        if(versionId!=null && index>=0) list.scrollToItem(index+if(showCurrentDrug)1 else 0)
    }
    LazyColumn(state=list,contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (showCurrentDrug) item { Inset { JournalCard(soft = true) { JournalKeyValue("当前药品", currentDrugSummary) } } }
        items(history, key = { it.id }, contentType = { "plan-version" }) { plan -> Inset { Column(Modifier.testTag("plan-version-${plan.id}")) { JournalCard(soft=plan.id==versionId) {
            JournalContentHeading(plan.medicationName.ifBlank {drug?.name ?: "药品"},"第${plan.version}版 · ${medicationStatusLabel(plan.status)}")
            if(plan.medicationSpecification.isNotBlank() || plan.medicationDosageForm.isNotBlank())Text(listOf(plan.medicationSpecification,plan.medicationDosageForm).filter {it.isNotBlank()}.joinToString(" · "))
            Text("记录生效于 ${displayInstant(plan.effectiveAt, plan.zoneId)}", style = MaterialTheme.typography.bodySmall)
            PlanSummary(plan)
            Text("录入时区：${displayZoneName(plan.zoneId)}", style = MaterialTheme.typography.bodySmall)
        } } } }
    }
}

@Composable private fun PlanSummary(plan: MedicationPlanEntity) {
    JournalKeyValue("方案用量",if (plan.dose == null) "剂量未填写" else "每次 ${plan.dose} ${plan.unit}")
    Text(listOfNotNull(MEDICATION_FREQUENCIES[plan.frequencyType], plan.times.takeIf { it.isNotBlank() }?.replace(",", "、"), plan.weekdays.takeIf { it.isNotBlank() }?.split(',')?.joinToString("、") { "周${listOf("一","二","三","四","五","六","日")[it.toInt()-1]}" }).joinToString(" · "))
    JournalKeyValue("方案日期","${displayDate(plan.startDate)} 至 ${plan.endDate?.let(::displayDate) ?: "未设结束日期"}")
    if (plan.source.isNotBlank()) Text("来源：${plan.source}")
    if (plan.instructions.isNotBlank()) Text(plan.instructions)
}
