package cn.yunji.journal.feature

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cn.yunji.journal.core.database.PreconceptionProfileEntity
import cn.yunji.journal.core.designsystem.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

internal const val CALENDAR_FILTER_ALL="ALL"

private val calendarMonth=DateTimeFormatter.ofPattern("yyyy年M月",Locale.CHINA)
private val calendarWeekdays=listOf("一","二","三","四","五","六","日")

/** Actual-record markers for one day; no marker means "no record", never "no event". */
internal data class DayMarks(val period: Boolean=false,val test: Boolean=false,val temperature: Boolean=false,val other: Boolean=false) {
    val any get()=period||test||temperature||other
}

internal fun dayMarks(records: PreconceptionRecordsState,day: LocalDate): DayMarks {
    val iso=day.toString()
    val period=records.periods.any {it.startDate<=iso && (it.endDate==null || it.endDate>=iso)}
    val test=records.lhTests.any {it.localDate==iso} || records.pregnancyTests.any {it.localDate==iso}
    val temperature=records.temperatures.any {it.localDate==iso}
    val other=records.observations.any {(it.activeDate ?: it.localDate)==iso} || records.intimates.any {it.localDate==iso}
    return DayMarks(period,test,temperature,other)
}

private fun cellDescription(day: LocalDate,marks: DayMarks): String=buildString {
    append(day.monthValue).append("月").append(day.dayOfMonth).append("日")
    val parts=buildList {
        if(marks.period)add("月经")
        if(marks.test)add("检测")
        if(marks.temperature)add("体温")
        if(marks.other)add("观察或隐私记录")
    }
    append(if(parts.isEmpty())"，无实际记录" else "，有"+parts.joinToString("、"))
}

@Composable
internal fun PreconceptionCalendarScreen(profile: PreconceptionProfileEntity,records: PreconceptionRecordsState,
    busy: Boolean,onEdit: (String,String)->Unit,onOpenRecords: ()->Unit) {
    var month by remember {mutableStateOf(YearMonth.now())}
    var selected by remember {mutableStateOf(LocalDate.now())}
    var filter by remember {mutableStateOf(CALENDAR_FILTER_ALL)}
    val today=LocalDate.now()
    val monthStart=month.atDay(1)
    val monthEnd=month.atEndOfMonth()
    val leading=monthStart.dayOfWeek.value-1
    val cells=buildList {
        repeat(leading){add(null)}
        (1..monthEnd.dayOfMonth).forEach {add(month.atDay(it))}
        while(size%7!=0)add(null)
    }
    LazyColumn(Modifier.testTag("preconception-calendar-list"),contentPadding=PaddingValues(bottom=32.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("month") {Inset {JournalCard {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                JournalTextAction("上个月",Modifier.testTag("calendar-prev"),enabled=!busy,
                    onClick={month=month.minusMonths(1)})
                Text(month.format(calendarMonth),Modifier.weight(1f),
                    style=MaterialTheme.typography.titleMedium,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                JournalTextAction("下个月",Modifier.testTag("calendar-next"),enabled=!busy,
                    onClick={month=month.plusMonths(1)})
            }
            Row(Modifier.fillMaxWidth()) {
                calendarWeekdays.forEach {label->Text(label,Modifier.weight(1f),
                    style=MaterialTheme.typography.bodySmall,textAlign=androidx.compose.ui.text.style.TextAlign.Center,
                    color=MaterialTheme.colorScheme.onSurfaceVariant)}
            }
            cells.chunked(7).forEach {week->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(2.dp)) {
                week.forEach {day->
                    if(day==null)Box(Modifier.weight(1f).height(48.dp))
                    else CalendarDayCell(day,dayMarks(records,day),selected==day,today==day,
                        Modifier.weight(1f),{if(!busy)selected=day})
                }
            }}
            Text("标记只代表已保存的实际记录；没有标记不代表没有发生任何事，也不表示预测。",
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }}}
        item("filters") {Inset {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf(CALENDAR_FILTER_ALL to "全部",PRE_RECORD_PERIOD to "月经",PRE_RECORD_LH to "试纸",
                PRE_RECORD_TEMPERATURE to "体温",PRE_RECORD_INTIMATE to "同房",PRE_RECORD_PREGNANCY_TEST to "验孕",
                PRE_RECORD_OBSERVATION to "观察").forEach {(value,label)->
                JournalTag(filter==value,{filter=value},label={Text(label)},enabled=!busy,
                    modifier=Modifier.testTag("calendar-filter-$value"))
            }
        }}}
        item("day-heading") {Inset {JournalSectionTitle(displayDate(selected.toString())+" · 实际记录")}}
        val entries=dayEntries(records,selected,filter)
        if(entries.isEmpty())item("day-empty") {Inset {JournalCard {
            Text("这一天没有对应记录",style=MaterialTheme.typography.bodyMedium)
            Text("可以从「记录」页补记；已删除的记录不会出现在日历。",
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }}}
        items(entries.size) {index->
            val entry=entries[index]
            Inset {RecordRow(entry.title,entry.detail,entry.icon,{if(!busy)onEdit(entry.kind,entry.id)},
                Modifier.testTag("calendar-record-${entry.kind}-${entry.id}"))}
        }
        item("open-records") {Inset {JournalTextAction("查看全部记录",enabled=!busy,onClick=onOpenRecords)}}
    }
}

private data class CalendarEntry(val kind: String,val id: String,val title: String,val detail: String,val icon: String)

private fun dayEntries(records: PreconceptionRecordsState,day: LocalDate,filter: String): List<CalendarEntry> {
    val iso=day.toString()
    val out=mutableListOf<CalendarEntry>()
    fun wanted(kind: String)=filter==CALENDAR_FILTER_ALL || filter==kind
    if(wanted(PRE_RECORD_PERIOD))records.periods.filter {it.startDate<=iso && (it.endDate==null || it.endDate>=iso)}
        .forEach {out+=CalendarEntry(PRE_RECORD_PERIOD,it.id,"月经 · "+periodRangeLabel(it),
            if(it.note.isBlank())"实际开始与结束记录" else it.note,"ic-calendar-check.svg")}
    if(wanted(PRE_RECORD_LH))records.lhTests.filter {it.localDate==iso}.forEach {
        out+=CalendarEntry(PRE_RECORD_LH,it.id,it.localTime+" · 排卵试纸","本人判读：${lhResultLabel(it.result)}",
            "ic-check.svg")}
    if(wanted(PRE_RECORD_TEMPERATURE))records.temperatures.filter {it.localDate==iso}.forEach {
        out+=CalendarEntry(PRE_RECORD_TEMPERATURE,it.id,it.localTime+" · 基础体温",
            it.decimalValue+"°C · "+factorSummary(it.factors),"ic-activity.svg")}
    if(wanted(PRE_RECORD_PREGNANCY_TEST))records.pregnancyTests.filter {it.localDate==iso}.forEach {
        out+=CalendarEntry(PRE_RECORD_PREGNANCY_TEST,it.id,it.localTime+" · 验孕",pregnancyTestSummary(it),"ic-check.svg")}
    if(wanted(PRE_RECORD_OBSERVATION))records.observations.filter {(it.activeDate ?: it.localDate)==iso}.forEach {
        out+=CalendarEntry(PRE_RECORD_OBSERVATION,it.id,"日常观察",observationSummary(it).let {summary->
            if(it.note.isBlank())summary else summary+" · "+it.note},"ic-notebook.svg")}
    if(wanted(PRE_RECORD_INTIMATE))records.intimates.filter {it.localDate==iso}.forEach {
        out+=CalendarEntry(PRE_RECORD_INTIMATE,it.id,"隐私记录","点开查看或更正","ic-lock.svg")}
    return out

}
@Composable
private fun CalendarDayCell(day: LocalDate,marks: DayMarks,selected: Boolean,today: Boolean,
    modifier: Modifier,onClick: ()->Unit) {
    val interaction=remember {MutableInteractionSource()}
    val description=cellDescription(day,marks)
    Surface(modifier.height(48.dp)
        .journalPressable(interaction)
        .clickable(interactionSource=interaction,indication=null,onClickLabel=description,onClick=onClick)
        .semantics {contentDescription=description}
        .testTag("cal-day-${day}"),
        shape=if(selected||today)MaterialTheme.shapes.medium else CircleShape,
        color=when {selected->MaterialTheme.colorScheme.primaryContainer
            today->MaterialTheme.colorScheme.surface
            else->Color.Transparent},
        border=if(today&&!selected)BorderStroke(1.dp,MaterialTheme.colorScheme.outline) else null) {
        Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.Center) {
            Text(day.dayOfMonth.toString(),style=MaterialTheme.typography.bodyMedium,
                color=if(selected)MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
            if(marks.any)Row(horizontalArrangement=Arrangement.spacedBy(2.dp)) {
                val dotModifier=Modifier.size(5.dp)
                if(marks.period)Dot(MaterialTheme.colorScheme.primary,dotModifier)
                if(marks.test)Dot(MaterialTheme.colorScheme.secondary,dotModifier)
                if(marks.temperature)Dot(MaterialTheme.colorScheme.tertiary,dotModifier)
                if(marks.other)Dot(MaterialTheme.colorScheme.onSurfaceVariant,dotModifier)
            } else Spacer(Modifier.height(7.dp))
        }
    }
}

@Composable
private fun Dot(color: Color,modifier: Modifier) {
    Surface(modifier,shape=CircleShape,color=color) {}
}