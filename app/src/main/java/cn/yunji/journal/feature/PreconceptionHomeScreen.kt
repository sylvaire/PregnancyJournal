package cn.yunji.journal.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import cn.yunji.journal.core.database.PreconceptionProfileEntity
import cn.yunji.journal.core.database.VisitEntity
import cn.yunji.journal.core.designsystem.*
import cn.yunji.journal.domain.PreconceptionRules
import java.time.LocalDate

/** One line of today's actual records; sensitive kinds only contribute a count. */
private data class TodayRecord(val kind: String, val id: String, val title: String, val detail: String, val icon: String)

private fun todayRecords(records: PreconceptionRecordsState,today: LocalDate): List<TodayRecord> {
    val day=today.toString()
    val out=mutableListOf<TodayRecord>()
    records.periods.filter {it.startDate<=day && (it.endDate==null || it.endDate>=day)}.forEach {period->
        val start=runCatching {LocalDate.parse(period.startDate)}.getOrNull()
        val dayNumber=start?.let {PreconceptionRules.cycleDay(it,today)}
        out+=TodayRecord(PRE_RECORD_PERIOD,period.id,"月经记录",
            buildString {
                append(if(period.endDate==null)"经期第${dayNumber ?: 1}天 · 未记录结束" else "经期第${dayNumber ?: 1}天 · 已记录结束")
                if(period.note.isNotBlank())append(" · ").append(period.note)
            },"ic-period.svg")
    }
    records.observations.filter {(it.activeDate ?: it.localDate)==day}.forEach {entry->
        out+=TodayRecord(PRE_RECORD_OBSERVATION,entry.id,"日常观察",observationSummary(entry),"ic-notebook.svg")
    }
    records.lhTests.filter {it.localDate==day}.forEach {test->
        out+=TodayRecord(PRE_RECORD_LH,test.id,"排卵试纸 · ${test.localTime}",
            "本人判读：${lhResultLabel(test.result)}","ic-lh-strip.svg")
    }
    records.temperatures.filter {it.localDate==day}.forEach {entry->
        out+=TodayRecord(PRE_RECORD_TEMPERATURE,entry.id,"基础体温 · ${entry.localTime}",
            "${entry.decimalValue}°C · ${factorSummary(entry.factors)}","ic-thermometer.svg")
    }
    records.pregnancyTests.filter {it.localDate==day}.forEach {test->
        out+=TodayRecord(PRE_RECORD_PREGNANCY_TEST,test.id,"验孕 · ${test.localTime}",
            pregnancyTestSummary(test),"ic-pregnancy-test.svg")
    }
    return out
}

@Composable
internal fun PreconceptionHomeScreen(profile: PreconceptionProfileEntity,records: PreconceptionRecordsState,
    visits: List<VisitEntity>,today: LocalDate,busy: Boolean,onAdd: (String)->Unit,onEdit: (String,String)->Unit,
    onOpenRecords: ()->Unit,onOpenCalendar: ()->Unit,onOpenVisits: ()->Unit,onSettings: ()->Unit,onProfiles: ()->Unit) {
    val ownedVisits=visits.filter {it.pregnancyId==profile.id && it.deletedAt==null}
        .sortedWith(compareBy<VisitEntity> {it.scheduledDate}.thenBy {it.scheduledTime ?: ""})
    val nextVisit=ownedVisits.firstOrNull {it.scheduledDate>=today.toString()} ?: ownedVisits.lastOrNull()
    val latestPeriod=records.periods.maxByOrNull {it.startDate}
    val openPeriod=records.periods.firstOrNull {it.endDate==null}
    val cycleStart=latestPeriod?.startDate?.let {runCatching {LocalDate.parse(it)}.getOrNull()}
    val cycleDay=cycleStart?.let {PreconceptionRules.cycleDay(it,today)}
    val previousStart=records.periods.mapNotNull {runCatching {LocalDate.parse(it.startDate)}.getOrNull()}
        .sorted().let {dates->if(dates.size>=2)dates[dates.size-2] else null}
    val cycleLength=cycleStart?.let {PreconceptionRules.cycleLength(previousStart,it)}
    val todays=todayRecords(records,today)
    val intimateCount=records.intimates.count {it.localDate==today.toString()}
    val recentTests=buildList {
        records.lhTests.firstOrNull()?.let {add(Triple("排卵试纸",it.localDate,it.localTime+" · 本人判读：${lhResultLabel(it.result)}"))}
        records.pregnancyTests.firstOrNull()?.let {add(Triple("验孕",it.localDate,it.localTime+" · ${pregnancyTestSummary(it)}"))}
    }
    LazyColumn(Modifier.testTag("preconception-home-list"),contentPadding=PaddingValues(bottom=24.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("header") {HomeProfileHeader(today, profile.title, "切换档案", onProfiles, "preconception-home-title", enabled = !busy)}
        if(profile.status!="ONGOING")item("stage") {Inset {JournalCard(soft=true) {
            Text(preconceptionStageLabel(profile.status),style=MaterialTheme.typography.titleMedium)
        }}}
        item("cycle") {Inset {JournalCard(soft = cycleStart != null) {
            if(cycleStart==null) {
                Text("还没有月经记录", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            } else {
                val title=when {
                    openPeriod!=null->"经期第${cycleDay ?: 1}天"
                    else->"周期第${cycleDay ?: 1}天"
                }
                Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                if (openPeriod != null) Text("尚未记录结束", style = MaterialTheme.typography.bodySmall)
                JournalKeyValue("最近一次开始",displayDate(cycleStart.toString()))
                if(cycleLength!=null)JournalKeyValue("上次周期长度","$cycleLength 天")
            }
            JournalTextAction(
                "实录日历",
                Modifier.testTag("home-calendar"),
                enabled = !busy,
                onClick = onOpenCalendar,
            )
        }}}
        item("quick-heading") {Inset {JournalSectionTitle("快速记录")}}
        item("quick") {Inset {
            HomeQuickActionGrid(listOf(
                Triple("月经", "ic-period.svg") { onAdd(PRE_RECORD_PERIOD) },
                Triple("试纸", "ic-lh-strip.svg") { onAdd(PRE_RECORD_LH) },
                Triple("体温", "ic-thermometer.svg") { onAdd(PRE_RECORD_TEMPERATURE) },
                Triple("验孕", "ic-pregnancy-test.svg") { onAdd(PRE_RECORD_PREGNANCY_TEST) },
                Triple("同房", "ic-lock.svg") { onAdd(PRE_RECORD_INTIMATE) },
                Triple("日常观察", "ic-notebook.svg") { onAdd(PRE_RECORD_OBSERVATION) },
            ), enabled = !busy)
        }}
        item("today-heading") {Inset {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("今天的记录", Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.titleLarge)
                JournalTextAction("查看全部记录", Modifier.align(Alignment.CenterVertically), enabled = !busy, onClick = onOpenRecords)
            }
        }}
        if (todays.isEmpty() && intimateCount == 0) item("today-empty") {
            Inset {
                Text("今天还没有记录", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(todays.size) {index->
            val entry=todays[index]
            Inset {RecordRow(entry.title,entry.detail,entry.icon,{if(!busy)onEdit(entry.kind,entry.id)},
                Modifier.testTag("today-record-${entry.kind}-${entry.id}"))}
        }
        if(intimateCount>0)item("today-intimate") {Inset {RecordRow("隐私记录",
            "今天 $intimateCount 条","ic-lock.svg",{if(!busy)onOpenRecords()},
            Modifier.testTag("today-intimate"))}}
        item("tests-heading") {
            Inset {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    JournalSectionTitle("近期检测")
                    if (recentTests.isEmpty()) {
                        Text(
                            "还没有试纸或验孕记录",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        items(recentTests.size) {index->
            val (label,date,detail)=recentTests[index]
            Inset {JournalCard {
                Text(label,style=MaterialTheme.typography.titleMedium)
                JournalKeyValue("日期",displayDate(date))
                Text(detail,style=MaterialTheme.typography.bodySmall)
            }}
        }
        item("visit-heading") {
            Inset {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    JournalSectionTitle("近期就诊")
                    if (nextVisit == null) {
                        Text(
                            "还没有就诊记录",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if(nextVisit!=null)item("visit") {Inset {RecordRow(
            nextVisit.items.ifBlank {"就诊"},displayDate(nextVisit.scheduledDate)+
                (nextVisit.scheduledTime?.let {" · "+it} ?: "")+" · "+nextVisit.hospital,"ic-calendar-check.svg",
            onOpenVisits,Modifier.testTag("home-next-visit"))}}
        item("settings") {Inset {JournalSecondaryButton("档案设置",Modifier.testTag("home-settings"),enabled=!busy,onClick=onSettings)}}
        item("profiles") {Inset {JournalTextAction("我的档案",enabled=!busy,onClick=onProfiles)}}
    }
}
