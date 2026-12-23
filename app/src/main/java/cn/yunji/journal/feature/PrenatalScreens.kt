@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package cn.yunji.journal.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import cn.yunji.journal.core.database.VisitEntity
import cn.yunji.journal.core.designsystem.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

internal fun visitStatus(visit: VisitEntity): String = when (visit.status) {
    "COMPLETED" -> "已完成"
    "CANCELLED" -> "已取消"
    else -> if (visit.scheduledDate < LocalDate.now().toString()) "待补录就诊情况" else "待进行"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VisitsScreen(state: JournalState, onAdd: () -> Unit, onSelect: (String) -> Unit) {
    var calendar by rememberSaveable { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf("ALL") }
    var monthText by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var day by rememberSaveable { mutableStateOf("") }
    var monthPickerExpanded by rememberSaveable { mutableStateOf(false) }
    val month = YearMonth.parse(monthText)
    val visits = state.visits.filter { it.pregnancyId == state.active?.id }
    val shown = visits.filter { (status == "ALL" || it.status == status) &&
        (!calendar || it.scheduledDate.startsWith(monthText) && (day.isBlank() || it.scheduledDate == day)) }
    val today = rememberHomeDate()
    val featured = if (calendar) null else shown.asSequence()
        .filter { it.status == "SCHEDULED" && it.scheduledDate >= today.toString() }
        .minWithOrNull(compareBy<VisitEntity> { it.scheduledDate }
            .thenBy { it.scheduledTime?.takeIf(String::isNotBlank) ?: "24:00" }
            .thenBy { it.id })
    val featuredDate = featured?.let { runCatching { LocalDate.parse(it.scheduledDate) }.getOrNull() }
    Column(Modifier.fillMaxSize()) {
    LazyColumn(modifier = Modifier.weight(1f).testTag("visits-list"), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PageHeader(if (calendar) "产检日历" else "产检", "") }
        if (!calendar) item { Inset { JournalButton("新建产检预约", enabled = state.active != null, onClick = onAdd) } }
        item { Inset { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            JournalTag(selected = !calendar, onClick = { calendar = false }, label = { VisitViewLabel("列表", "ic-list.svg") })
            JournalTag(selected = calendar, onClick = { calendar = true }, label = { VisitViewLabel("日历", "42641.svg") })
        } } }
        item { Inset { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("ALL" to "全部", "SCHEDULED" to "待进行", "COMPLETED" to "已完成", "CANCELLED" to "已取消").forEach { (key, label) ->
                JournalTag(selected = status == key, onClick = { status = key }, label = { Text(label) })
            }
        } } }
        if (calendar) item { Inset { FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${month.year}年${month.monthValue}月", style = MaterialTheme.typography.titleLarge)
            JournalTextAction("切换月份", onClick = { monthPickerExpanded = !monthPickerExpanded })
        } } }
        if (calendar) item {
            JournalExpandable(visible = monthPickerExpanded) {
                Inset { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    JournalTextAction("上月", onClick = { monthText = month.minusMonths(1).toString(); day = "" })
                    JournalTextAction("本月", onClick = { monthText = YearMonth.now().toString(); day = "" })
                    JournalTextAction("下月", onClick = { monthText = month.plusMonths(1).toString(); day = "" })
                } }
            }
        }
        if (calendar) item { Inset { Surface(shape = JournalCardShape, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth()) { listOf("一", "二", "三", "四", "五", "六", "日").forEach { label ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } }
            val offset = month.atDay(1).dayOfWeek.value - 1
            val todayIso = today.toString()
            repeat((offset + month.lengthOfMonth() + 6) / 7) { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    repeat(7) { weekday ->
                        val number = week * 7 + weekday - offset + 1
                        if (number in 1..month.lengthOfMonth()) {
                            val cellDate = month.atDay(number)
                            val date = cellDate.toString()
                            val hasVisit = visits.any { it.scheduledDate == date && it.status != "CANCELLED" }
                            val description = cellDate.format(DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", Locale.CHINA))
                            JournalCalendarDayCell(
                                dayNumber = number,
                                selected = day == date,
                                today = date == todayIso,
                                onClick = { day = if (day == date) "" else date },
                                modifier = Modifier.weight(1f).semantics {
                                    contentDescription = description
                                    selected = day == date
                                    stateDescription = if (hasVisit) "有产检安排" else "暂无产检安排"
                                },
                                onClickLabel = description,
                            ) {
                                if (hasVisit) {
                                    Box(Modifier.size(5.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                                }
                            }
                        } else {
                            Box(Modifier.weight(1f).height(48.dp))
                        }
                    }
                }
            }
            if (day.isNotBlank()) {
                JournalTextAction("查看整月", onClick = { day = "" })
            }
            }
        } } }
        if (shown.isEmpty()) item { Inset { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            JournalEmptyState(
                title = when {
                    visits.isEmpty() -> "还没有产检记录"
                    status != "ALL" -> "当前筛选下没有记录"
                    calendar && day.isNotBlank() -> "当天没有产检记录"
                    else -> "本月没有产检记录"
                },
            )
            if (visits.isNotEmpty() && status != "ALL") {
                JournalTextAction("查看全部状态", onClick = { status = "ALL" })
            }
        } } }
        if (featured != null && featuredDate != null) {
            item("featured-month") { Inset {
                JournalSectionTitle("${featuredDate.year}年${featuredDate.monthValue}月")
            } }
            item("featured-visit:${featured.id}") { Inset {
                FeaturedVisitCard(featured, featuredDate, today) { onSelect(featured.id) }
            } }
        }
        items(shown.filterNot { featuredDate != null && it.id == featured.id }, key = { it.id }, contentType = { "visit" }) { v -> Inset {
            val title = "${displayDate(v.scheduledDate)} · ${v.items.ifBlank { "产检预约" }}"
            val summary = "${v.scheduledTime?.takeIf(String::isNotBlank) ?: "时间待定"} · ${visitStatus(v)}"
            if (!calendar && v.status == "SCHEDULED") {
                RecordRow(title, summary, "42641.svg", { onSelect(v.id) },
                    Modifier.testTag("visit-appointment-${v.id}"))
            } else {
                val cardInteraction = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier.fillMaxWidth().journalClickableCard(
                        interactionSource = cardInteraction,
                        shape = JournalCardShape,
                        onClickLabel = title,
                        onClick = { onSelect(v.id) },
                    ),
                    shape = JournalCardShape,
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        JournalContentHeading(title, summary)
                    }
                }
            }
        } }
    }
    if (calendar) Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
        .padding(horizontal = 24.dp, vertical = 8.dp)) {
        JournalButton("新建产检预约", enabled = state.active != null, onClick = onAdd)
    }
    }
}

@Composable
private fun VisitViewLabel(label: String, icon: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        DesignIcon(icon, size = 18.dp, tint = LocalContentColor.current)
        Text(label)
    }
}

@Composable
private fun FeaturedVisitCard(visit: VisitEntity, date: LocalDate, today: LocalDate, onOpen: () -> Unit) {
    val days = ChronoUnit.DAYS.between(today, date)
    val colors = MaterialTheme.colorScheme
    val styles = MaterialTheme.typography
    val time = visit.scheduledTime?.takeIf(String::isNotBlank) ?: "时间待定"
    val reminderDate = visit.reminderDate?.takeIf(String::isNotBlank)
    val reminderTime = visit.reminderTime?.takeIf(String::isNotBlank)
    val interaction = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier.fillMaxWidth()
            .testTag("visit-appointment-${visit.id}")
            .journalClickableCard(
                interactionSource = interaction,
                shape = JournalCardShape,
                onClickLabel = "查看产检详情",
                onClick = onOpen,
            ),
        shape = JournalCardShape,
        color = colors.surface,
        contentColor = colors.onSurface,
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val relativeDate = when (days) { 0L -> "今天"; 1L -> "明天"; else -> "$days 天后" }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text(relativeDate, style = styles.labelMedium, color = colors.primary)
                DesignIcon("cfd63.svg", size = 20.dp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(date.format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA)),
                    style = styles.titleMedium, color = colors.onSurface)
                Text("$time · ${visit.items.ifBlank { "产检预约" }}",
                    style = if (visit.scheduledTime.isNullOrBlank()) styles.titleLarge else styles.headlineMedium,
                    color = colors.primary)
                if (visit.hospital.isNotBlank()) {
                    Text(visit.hospital, style = styles.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
            if (visit.preparation.isNotBlank()) {
                Text("准备事项：${visit.preparation}", Modifier.padding(top = 4.dp),
                    style = styles.bodyMedium, color = colors.onSurfaceVariant)
            }
            if (reminderDate != null && reminderTime != null) {
                val day = when (reminderDate) {
                    visit.scheduledDate -> "当天"
                    date.minusDays(1).toString() -> "前一天"
                    else -> displayDate(reminderDate)
                }
                Text("提醒：$day $reminderTime", style = styles.bodySmall, color = colors.primary)
            }
        }
    }
}

@Composable
internal fun VisitTimeField(value: String, update: (String) -> Unit) {
    Column {
        RecordTimeField(value,update,"预约时间（选填）")
        if (value.isNotBlank()) JournalTextAction("设为时间待定", onClick = { update("") })
    }
}

@Composable
internal fun ActualVisitEditor(form: VisitForm, busy: Boolean, update: (VisitForm) -> Unit, save: () -> Unit) {
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Inset { DateField("实际就诊日期", form.actualDate, { update(form.copy(actualDate = it)) }, required = true, maxDate = LocalDate.now()) } }
        item { Inset { RecordTimeField(form.actualTime, { update(form.copy(actualTime = it.take(5))) }, "就诊时间（选填）",
            modifier = Modifier.testTag("actual-visit-time"), enabled=!busy) } }
        item { Inset { FormField("就诊医院（选填）", form.actualHospital, { update(form.copy(actualHospital = it)) }, 120,
            modifier = Modifier.fillMaxWidth().testTag("actual-visit-hospital")) } }
        item { Inset { FormField("检查结果（选填）", form.actualResult, { update(form.copy(actualResult = it)) }, 10_000, false,
            modifier = Modifier.fillMaxWidth().testTag("actual-visit-result")) } }
        item { Inset { FormField("就诊备注（选填）", form.advice, { update(form.copy(advice = it)) }, 10_000, false) } }
        item { Inset { Text("关联预约", style = MaterialTheme.typography.titleMedium) } }
        item { Inset { RecordRow(form.items.ifBlank { "本次产检预约" },
            "原预约 ${displayDate(form.date)}${form.hospital.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()}", "ic-calendar-check.svg") } }
        item { Inset { JournalButton(if (busy) "正在保存…" else "保存就诊记录", enabled = !busy && form.actualDate.isNotBlank(), onClick = save) } }
    }
}

@Composable
internal fun PregnancyHistoryScreen(state: JournalState, id: String) {
    val history = state.dateRevisions.filter { it.pregnancyId == id }.sortedByDescending { it.effectiveAt }
    var filter by rememberSaveable(id) { mutableStateOf("全部") }
    var query by rememberSaveable(id) { mutableStateOf("") }
    var expandedId by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val visible = history.filter { revision ->
        (filter == "全部" || filter == "预产期" && revision.confirmedEdd != null ||
            filter == "末次月经" && revision.lmpDate != null || filter == "修订" && revision.id != history.firstOrNull()?.id) &&
            (query.isBlank() || listOf(revision.lmpDate, revision.confirmedEdd, revision.source).any { it?.contains(query.trim(), ignoreCase = true) == true })
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Inset { Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("全部", "预产期", "末次月经", "修订").forEach { name -> JournalTag(filter == name, { filter = name }, { Text(name) }) }
        } } }
        item { Inset { JournalSearchField(query, { query = it }, modifier = Modifier.testTag("dating-history-search"),
            placeholder = "搜索日期或依据说明") } }
        if (history.isEmpty()) item { Inset { JournalEmptyState("暂无日期修订记录") } }
        else if (visible.isEmpty()) item { Inset {
            JournalEmptyState("没有找到相关依据", action = {
                JournalTextAction(
                    if (filter == "全部") "清除搜索" else if (query.isBlank()) "清除筛选" else "清除搜索与筛选",
                    onClick = { query = ""; filter = "全部" },
                )
            })
        } }
        items(visible, key = { it.id }, contentType = { "dating" }) { revision -> Inset {
            val current = revision.id == history.firstOrNull()?.id
            val expanded = expandedId == revision.id
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RecordRow(if (current) "当前日期依据" else "历史日期依据",
                    listOfNotNull(revision.lmpDate?.let { "末次月经 ${displayDate(it)}" },
                        revision.confirmedEdd?.let { "预产期 ${displayDate(it)}" }).joinToString(" · ").ifBlank { "日期未填写" },
                    "cdc29.svg", { expandedId = if (expanded) null else revision.id },
                    Modifier, expanded = expanded)
                Text("生效于 ${displayInstant(revision.effectiveAt, ZoneId.systemDefault().id)}",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                JournalExpandable(visible = expanded) {
                    JournalCard(soft = current) {
                        JournalKeyValue("医生确认预产期", revision.confirmedEdd?.let(::displayDate) ?: "未填写")
                        JournalKeyValue("末次月经", revision.lmpDate?.let(::displayDate) ?: "未填写")
                        JournalKeyValue("依据说明", revision.source.ifBlank { "未填写" })
                        Text("生效时间：${displayInstant(revision.effectiveAt, ZoneId.systemDefault().id)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        } }
        item { Inset { Text("每次日期调整会留下记录，已记录产检的孕周依据保持不变。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
    }
}
