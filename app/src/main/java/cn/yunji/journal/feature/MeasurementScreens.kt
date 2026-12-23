package cn.yunji.journal.feature

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.yunji.journal.core.database.*
import cn.yunji.journal.core.designsystem.*
import cn.yunji.journal.data.MeasurementForm
import cn.yunji.journal.domain.MeasurementRules
import cn.yunji.journal.domain.PregnancyRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.*
import java.time.format.DateTimeFormatter

internal fun measurementKeyLabel(key: String) = when(key) { "systolic" -> "收缩压"; "diastolic" -> "舒张压"; "pulse" -> "心率（可选）"; else -> "测量值" }
private fun scenarioLabel(row: MeasurementEntity) = when(row.scenario) { "FASTING" -> "空腹"; "POST_MEAL" -> "餐后${row.postMealMinutes}分钟"; "OTHER" -> "其他场景"; else -> "" }
private fun measuredLabel(row: MeasurementEntity) = displayInstant(row.measuredAt, row.zoneId)

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun MeasurementScreen(pregnancy: PregnancyEntity?, model: JournalViewModel, edit: (String?) -> Unit) {
    if (pregnancy == null) { Inset { Text("请先创建或恢复孕期档案。") }; return }
    val id = pregnancy.id
    val definitions by remember(id,model) { model.measurements.definitions(id) }.collectAsStateWithLifecycle(emptyList())
    val records by remember(id,model) { model.measurements.records(id) }.collectAsStateWithLifecycle(emptyList())
    val values by remember(id,model) { model.measurements.values(id) }.collectAsStateWithLifecycle(emptyList())
    val busy by model.busy.collectAsStateWithLifecycle()
    var loading by remember(id) { mutableStateOf(true) }
    var failure by remember(id) { mutableStateOf<String?>(null) }
    LaunchedEffect(id) { try { model.measurements.ensureBuiltIns(id) } catch(e: CancellationException) { throw e } catch(_: Exception) { failure="暂时无法读取指标，请返回后重试" } finally { loading=false } }
    var trends by rememberSaveable(id) { mutableStateOf(false) }
    var days by rememberSaveable(id) { mutableIntStateOf(30) }
    var gestational by rememberSaveable(id) { mutableStateOf(false) }
    var selectedGroup by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var selected by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    var definitionEditorId by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val definitionEditor = definitions.firstOrNull {it.id==definitionEditorId}
    var newDefinition by rememberSaveable(id) { mutableStateOf(false) }
    val filtered = records.filter { days == 0 || it.measuredAt >= Instant.now().minusSeconds(days * 86400L).toEpochMilli() }
    val groups = remember(definitions,filtered,values) { MeasurementRules.groups(definitions,filtered,values).entries.toList() }
    fun groupId(g: MeasurementRules.Group) = listOf(g.logicalId,g.unit,g.scenario,g.minutes,g.key).joinToString("|")
    val group = groups.firstOrNull { groupId(it.key) == selectedGroup } ?: groups.firstOrNull()
    val latestDefinitions = definitions.groupBy { it.logicalId }.values.map { rows -> rows.maxBy { it.version } }
    LazyColumn(Modifier.testTag("measurement-list"), contentPadding=PaddingValues(bottom=32.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item { Inset { JournalButton("记录测量", enabled=!busy && !loading && failure==null, onClick={ edit(null) }) } }
        item { Inset { Column { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            JournalTag(!trends,{trends=false},{Text("原始记录")}); JournalTag(trends,{trends=true},{Text("分组趋势")})
        }
            JournalTextAction("自定义指标", onClick = { newDefinition = true })
        } } }
        if (loading) item { Inset { JournalLoading() } }
        failure?.let { message -> item { Inset { JournalError(message) } } }
        if (!trends) {
            if (records.isEmpty() && !loading && failure == null) item {
                Inset { JournalEmptyState("还没有测量记录", icon = "ic-activity.svg") }
            }
            items(records,key={it.id},contentType={"measurement"}) { row ->
                val def = definitions.firstOrNull { it.id==row.definitionId }
                Inset { JournalCard {
                    JournalContentHeading(def?.name ?: "指标",values.filter { it.measurementId==row.id }.joinToString(" · ") { "${measurementKeyLabel(it.valueKey)} ${it.decimalValue} ${if(it.valueKey=="pulse") "次/分" else def?.unit.orEmpty()}" })
                    Text(listOf(measuredLabel(row),scenarioLabel(row)).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        JournalTextAction("详情", onClick = { selected = row.id })
                        JournalTextAction("修改", onClick = { edit(row.id) })
                        JournalTextAction("删除", danger = true, onClick = { deleting = row.id })
                    }
                } }
            }
            items(latestDefinitions.filter {it.kind=="CUSTOM"},key={"definition-${it.id}"},contentType={"definition"}) { def -> Inset { JournalTextAction("管理指标：${def.name} · ${def.unit}（第${def.version}版）",
                onClick = { definitionEditorId = def.id }) } }
        } else {
            item { Inset { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { listOf(7,30,0).forEach { range -> JournalTag(days==range,{days=range},{Text(if(range==0) "全部" else "近${range}天")}) } } } }
            if (groups.isEmpty() && !loading && failure == null) item { Inset {
                JournalEmptyState("此范围没有测量数据。", action = {
                    if (days != 0 && records.size > filtered.size) {
                        JournalTextAction("查看全部日期", onClick = { days = 0 })
                    }
                })
            } }
            item { Inset { Column { groups.forEach { (key,points) -> JournalTag(group?.key==key,{selectedGroup=groupId(key)},{Text("${points.last().definition.name} · ${if(key.key=="pulse") "次/分" else key.unit} · ${measurementKeyLabel(key.key)} ${scenarioLabel(points.last().measurement)}")}) } } } }
            group?.let { entry ->
                val points=entry.value
                item { Inset { JournalCard {
                    JournalSectionTitle("${points.size}条原始读数")
                    MeasurementPlot(points,if(entry.key.key=="pulse") "次/分" else entry.key.unit){selected=it}
                    JournalTag(gestational,{gestational=!gestational},{Text(if(gestational) "按当前孕期依据显示孕周" else "按日期显示")})
                    Text("最小 ${points.minOf { it.value.toBigDecimal() }.toPlainString()} · 最大 ${points.maxOf { it.value.toBigDecimal() }.toPlainString()} ${if(entry.key.key=="pulse") "次/分" else entry.key.unit}")
                } } }
                items(points.asReversed(),key={"point-${it.measurement.id}"},contentType={"trend-value"}) { point ->
                    val date=Instant.ofEpochMilli(point.measurement.measuredAt).atZone(ZoneId.of(point.measurement.zoneId)).toLocalDate()
                    val age=if(gestational) PregnancyRules.age(date,pregnancy.lmpDate?.let(LocalDate::parse),pregnancy.confirmedEdd?.let(LocalDate::parse))?.label() ?: "孕周未知" else ""
                    Inset { JournalTextAction("${measuredLabel(point.measurement)} $age · ${point.value}", onClick = { selected = point.measurement.id }) }
                }
            }
        }
    }
    if(newDefinition || definitionEditor!=null) DefinitionDialog(id,definitionEditor,model,{newDefinition=false;definitionEditorId=null})
    selected?.let { recordId -> records.firstOrNull {it.id==recordId}?.let { row ->
        val def=definitions.firstOrNull {it.id==row.definitionId}
        JournalAlertDialog(
            onDismissRequest = { selected = null },
            title = def?.name ?: "测量详情",
            confirmLabel = "关闭",
            onConfirm = { selected = null },
            dismissLabel = null,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(measuredLabel(row))
                Text("时区：${displayZoneName(row.zoneId)}")
                if (scenarioLabel(row).isNotBlank()) Text(scenarioLabel(row))
                values.filter { it.measurementId == row.id }.forEach { Text("${measurementKeyLabel(it.valueKey)}：${it.decimalValue} ${if (it.valueKey == "pulse") "次/分" else def?.unit.orEmpty()}") }
                Text("原指标第${def?.version ?: 1}版 · 来源：${row.source.ifBlank { "未填写" }}")
                if (row.note.isNotBlank()) Text(row.note)
                Text("录入时间：${displayInstant(row.recordedAt, row.zoneId)}")
            }
        }
    } }
    deleting?.let { recordId ->
        JournalAlertDialog(
            onDismissRequest = { deleting = null },
            title = "删除这条测量？",
            confirmLabel = "删除",
            onConfirm = { deleting = null; model.deleteRoot("MEASUREMENT", recordId) },
            confirmDanger = true,
            confirmModifier = Modifier.testTag("confirm-measurement-delete"),
        ) { Text("移入全局回收站，可恢复；30天后安排清理。") }
    }
}

private fun measurementPointOffset(
    point: MeasurementRules.Point,
    start: Long,
    end: Long,
    min: Double,
    max: Double,
    height: Float,
    plotStart: Float,
    plotEnd: Float,
    padY: Float,
): Offset {
    val x = if (end == start) 0.5 else (point.measurement.measuredAt - start).toDouble() / (end - start)
    val y = if (max == min) 0.5 else (point.value.toDouble() - min) / (max - min)
    return Offset(plotStart + (plotEnd - plotStart) * x.toFloat(), padY + (height - padY * 2f) * (1 - y.toFloat()))
}

@Composable
private fun MeasurementPlot(all: List<MeasurementRules.Point>, unit: String, select: (String)->Unit) {
    val points=all.takeLast(120)
    val color=MaterialTheme.colorScheme.primary
    val axis=MaterialTheme.colorScheme.outlineVariant
    // Plot coordinates may use doubles, while persisted/displayed values stay exact decimal strings.
    val min=points.minOf {it.value.toDouble()}; val max=points.maxOf {it.value.toDouble()}
    val start=points.first().measurement.measuredAt; val end=points.last().measurement.measuredAt
    fun axisLabel(value: java.math.BigDecimal): String {
        val rounded=value.round(java.math.MathContext(5)).stripTrailingZeros()
        return (if(rounded.compareTo(value)!=0) "约" else "")+rounded.toEngineeringString()
    }
    Text("数值（$unit）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.background,
    ) {
        Row(Modifier.fillMaxWidth().height(168.dp).padding(horizontal = 12.dp, vertical = 12.dp)) {
            Column(Modifier.fillMaxHeight().widthIn(max = 96.dp).padding(end = 8.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text(axisLabel(points.maxOf { it.value.toBigDecimal() }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(axisLabel(points.minOf { it.value.toBigDecimal() }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val guideColor = axis.copy(alpha = 0.65f)
            val haloColor = color.copy(alpha = 0.2f)
            Canvas(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = "测量散点趋势，详细数值见下方列表" }.pointerInput(points) {
                detectTapGestures { tap ->
                    val plotStart = 18.dp.toPx()
                    val plotEnd = (size.width - 14.dp.toPx()).coerceAtLeast(plotStart)
                    val padY = 12.dp.toPx()
                    points.indices.minByOrNull {
                        (measurementPointOffset(points[it], start, end, min, max, size.height.toFloat(), plotStart, plotEnd, padY) - tap).getDistance()
                    }?.let { select(points[it].measurement.id) }
                }
            }) {
                val axisX = 6.dp.toPx()
                val plotStart = 18.dp.toPx()
                val plotEnd = (size.width - 14.dp.toPx()).coerceAtLeast(plotStart)
                val padY = 12.dp.toPx()
                val topY = padY
                val bottomY = size.height - padY
                val midY = (topY + bottomY) / 2f
                val lineEnd = size.width - 6.dp.toPx()
                drawLine(guideColor, Offset(axisX, topY), Offset(lineEnd, topY), strokeWidth = 1.dp.toPx())
                drawLine(guideColor, Offset(axisX, midY), Offset(lineEnd, midY), strokeWidth = 1.dp.toPx())
                drawLine(axis, Offset(axisX, bottomY), Offset(lineEnd, bottomY), strokeWidth = 1.dp.toPx())
                drawLine(axis, Offset(axisX, topY), Offset(axisX, bottomY), strokeWidth = 1.dp.toPx())
                val lastIndex = points.lastIndex
                points.indices.forEach { idx ->
                    val center = measurementPointOffset(points[idx], start, end, min, max, size.height, plotStart, plotEnd, padY)
                    if (idx == lastIndex) {
                        drawCircle(haloColor, 9.dp.toPx(), center)
                        drawCircle(color, 5.5.dp.toPx(), center)
                    } else {
                        drawCircle(color, 4.5.dp.toPx(), center)
                    }
                }
            }
        }
    }
    Text("最近一条：${points.last().value} $unit · ${measuredLabel(points.last().measurement)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    Text("纵轴随读数范围缩放", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (start != end) {
        Text("${measuredLabel(points.first().measurement)} 至 ${measuredLabel(points.last().measurement)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (all.size > points.size) {
        Text("图中显示最近 ${points.size} 条，下方列出全部读数", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DefinitionDialog(pregnancyId: String, previous: MetricDefinitionEntity?, model: JournalViewModel, close: ()->Unit) {
    var name by rememberSaveable(previous?.id){mutableStateOf(previous?.name.orEmpty())}
    var unit by rememberSaveable(previous?.id){mutableStateOf(previous?.unit.orEmpty())}
    var saving by remember {mutableStateOf(false)}
    var error by remember {mutableStateOf<String?>(null)}
    val scope=rememberCoroutineScope()
    JournalAlertDialog(
        onDismissRequest = { if (!saving) close() },
        title = if (previous == null) "自定义指标" else "更新指标定义",
        confirmLabel = "保存指标",
        confirmEnabled = !saving,
        dismissEnabled = !saving,
        onDismiss = close,
        onConfirm = {
            saving = true
            scope.launch {
                try { model.measurements.saveDefinition(pregnancyId, name, unit, previous?.id); close() }
                catch (e: CancellationException) { throw e }
                catch (e: IllegalArgumentException) { error = e.message ?: "请核对指标" }
                catch (_: Exception) { error = "保存失败，原指标已保留" }
                finally { saving = false }
            }
        },
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            JournalField(name, { name = it }, "指标名称")
            JournalField(unit, { unit = it }, "单位")
            Text("自定义指标使用一个数值字段。修改会保留旧版本及历史单位。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            error?.let { JournalError(it) }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun MeasurementEditorScreen(form: MeasurementForm, model: JournalViewModel, busy: Boolean) {
    val definitions by remember(form.pregnancyId,model){model.measurements.definitions(form.pregnancyId)}.collectAsStateWithLifecycle(emptyList())
    val available=definitions.groupBy {it.logicalId}.values.map {it.maxBy {d->d.version}}
    val def=definitions.firstOrNull {it.id==form.definitionId}
    var expanded by remember {mutableStateOf(false)}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        if(form.id==null) Box {
            JournalPickerField(
                label = "指标",
                value = def?.let { "${it.name} · ${it.unit}" },
                onClick = { expanded = true },
                enabled = !busy,
                icon = "cfd63.svg",
                iconRotation = 90f,
            )
            JournalDropdownMenu(expanded,{expanded=false}) { available.forEach { item -> JournalMenuItem(
                text = { Text("${item.name} · ${item.unit}") },
                trailingIcon = if (form.definitionId == item.id) ({ DesignIcon("ic-check.svg", size = 18.dp) }) else null,
                onClick = { expanded=false; model.updateMeasurement(form.copy(definitionId=item.id,values=emptyMap())) }) } }
        } else JournalCard {
            Text("${def?.name.orEmpty()} · ${def?.unit.orEmpty()} · 原指标第${def?.version ?: 1}版",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        JournalCard {
            def?.valueKeys?.split(",")?.forEach {key ->
                JournalField(form.values[key].orEmpty(),{model.updateMeasurement(form.copy(values=form.values+(key to it)))},
                    "${measurementKeyLabel(key)}（${if(key=="pulse") "次/分" else def.unit}）",
                    modifier=Modifier.testTag("measurement-$key"), enabled=!busy)
            }
            if(def?.kind=="GLUCOSE") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { listOf("FASTING" to "空腹","POST_MEAL" to "餐后","OTHER" to "其他").forEach {(value,label)->JournalTag(form.scenario==value,{model.updateMeasurement(form.copy(scenario=value))},{Text(label)},enabled=!busy)} }
                if(form.scenario=="POST_MEAL") JournalField(form.minutes,{model.updateMeasurement(form.copy(minutes=it))}, "餐后分钟数", enabled=!busy)
            }
            DateField("测量日期",form.date,{model.updateMeasurement(form.copy(date=it))},required=true,maxDate=LocalDate.now())
            RecordTimeField(form.time,{model.updateMeasurement(form.copy(time=it))}, "测量时间（时:分:秒）", enabled=!busy, seconds=true)
            Text("测量时区：${if(form.zoneId==ZoneId.systemDefault().id)"本机当前时区" else displayZoneName(form.zoneId)}",style=MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val offsets=runCatching {ZoneId.of(form.zoneId).rules.getValidOffsets(LocalDate.parse(form.date).atTime(LocalTime.parse(form.time)))}.getOrDefault(emptyList())
            if(offsets.size>1) Column {Text("该时刻重复出现，请选择："); offsets.forEachIndexed { index,offset -> JournalTag(offset.totalSeconds==(form.offsetSeconds?.takeIf {seconds->offsets.any {it.totalSeconds==seconds}} ?: offsets.first().totalSeconds),{model.updateMeasurement(form.copy(offsetSeconds=offset.totalSeconds))},{Text("第${index+1}次（UTC$offset）")})} }
            JournalField(form.source,{model.updateMeasurement(form.copy(source=it))}, "来源（可选）", enabled=!busy)
        }
        JournalSectionTitle("补充说明")
        JournalCard {
            JournalField(form.note,{model.updateMeasurement(form.copy(note=it))}, "备注（可选）", singleLine=false, minLines=3, enabled=!busy)
        }
        JournalButton("保存测量",enabled=!busy && def!=null,onClick=model::saveMeasurement)
        Text("保留原始读数，记录仅供自行整理。",style=MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(32.dp))
    }
}
