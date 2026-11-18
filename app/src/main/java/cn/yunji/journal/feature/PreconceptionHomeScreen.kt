package cn.yunji.journal.feature

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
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
            },"ic-calendar-check.svg")
    }
    records.observations.filter {(it.activeDate ?: it.localDate)==day}.forEach {entry->
        out+=TodayRecord(PRE_RECORD_OBSERVATION,entry.id,"日常观察",observationSummary(entry),"ic-notebook.svg")
    }
    records.lhTests.filter {it.localDate==day}.forEach {test->
        out+=TodayRecord(PRE_RECORD_LH,test.id,"排卵试纸 · ${test.localTime}",
            "本人判读：${lhResultLabel(test.result)}","ic-check.svg")
    }
    records.temperatures.filter {it.localDate==day}.forEach {entry->
        out+=TodayRecord(PRE_RECORD_TEMPERATURE,entry.id,"基础体温 · ${entry.localTime}",
            "${entry.decimalValue}°C · ${factorSummary(entry.factors)}","ic-activity.svg")
    }
    records.pregnancyTests.filter {it.localDate==day}.forEach {test->
        out+=TodayRecord(PRE_RECORD_PREGNANCY_TEST,test.id,"验孕 · ${test.localTime}",
            pregnancyTestSummary(test),"ic-check.svg")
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
        item("header") {PageHeader("今天",profile.title)}
        if(profile.status!="ONGOING")item("stage") {Inset {JournalCard(soft=true) {
            Text(preconceptionStageLabel(profile.status),style=MaterialTheme.typography.titleMedium)
            Text(if(profile.status=="PAUSED")"暂停期间不补发提醒；仍可查看、更正与补记。"
                else "本阶段提醒已停止；历史记录保留，可补记或更正。",
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }}}
        item("cycle") {Inset {JournalCard {
            if(cycleStart==null) {
                Text("周期变化",style=MaterialTheme.typography.titleMedium)
                Text("还没有记录月经开始，不推算周期天数或排卵日。",
                    style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val title=when {
                    openPeriod!=null->"经期第${cycleDay ?: 1}天"
                    else->"周期第${cycleDay ?: 1}天"
                }
                JournalContentHeading(title,if(openPeriod!=null)"尚未记录结束" else "按实际开始计算")
                JournalKeyValue("最近一次开始",displayDate(cycleStart.toString()))
                if(cycleLength!=null)JournalKeyValue("上次周期长度","$cycleLength 天 · 仅按两次实际开始")
                Text(if(openPeriod!=null)"结束后可补记结束日期；不自动补齐天数。"
                    else "天数只按实际记录计算，不预测下次经期或排卵日。",
                    style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }}}
        item("calendar") {Inset {RecordRow("实录日历","按日期查看已保存的实际记录","ic-calendar-check.svg",onOpenCalendar,
            Modifier.testTag("home-calendar"))}}
        item("today-heading") {Inset {JournalSectionTitle("今天的记录")}}
        if(todays.isEmpty() && intimateCount==0)item("today-empty") {Inset {JournalCard {
            Text("今天还没有记录",style=MaterialTheme.typography.bodyMedium)
            Text("可从下方快速记录；未填写不代表没有症状。",style=MaterialTheme.typography.bodySmall,
                color=MaterialTheme.colorScheme.onSurfaceVariant)
        }}}
        items(todays.size) {index->
            val entry=todays[index]
            Inset {RecordRow(entry.title,entry.detail,entry.icon,{if(!busy)onEdit(entry.kind,entry.id)},
                Modifier.testTag("today-record-${entry.kind}-${entry.id}"))}
        }
        if(intimateCount>0)item("today-intimate") {Inset {RecordRow("隐私记录",
            "今天 $intimateCount 条，点开查看","ic-lock.svg",{if(!busy)onOpenRecords()},
            Modifier.testTag("today-intimate"))}}
        item("today-more") {Inset {JournalTextAction("查看全部记录",enabled=!busy,onClick=onOpenRecords)}}
        item("quick-heading") {Inset {JournalSectionTitle("快速记录")}}
        item("quick") {Inset {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf(PRE_RECORD_PERIOD to "月经",PRE_RECORD_LH to "试纸",PRE_RECORD_TEMPERATURE to "体温",
                PRE_RECORD_PREGNANCY_TEST to "验孕",PRE_RECORD_INTIMATE to "同房",
                PRE_RECORD_OBSERVATION to "日常观察").forEach {(kind,label)->
                QuickRecordChip(label,kind,enabled=!busy) {onAdd(kind)}
            }
        }}}
        item("tests-heading") {Inset {JournalSectionTitle("近期检测")}}
        if(recentTests.isEmpty())item("tests-empty") {Inset {JournalCard {Text("还没有试纸或验孕记录",
            style=MaterialTheme.typography.bodyMedium)}}}
        items(recentTests.size) {index->
            val (label,date,detail)=recentTests[index]
            Inset {JournalCard {
                Text(label,style=MaterialTheme.typography.titleMedium)
                JournalKeyValue("日期",displayDate(date))
                Text(detail,style=MaterialTheme.typography.bodySmall)
            }}
        }
        item("visit-heading") {Inset {JournalSectionTitle("近期就诊")}}
        if(nextVisit==null)item("visit-empty") {Inset {JournalCard {Text("还没有就诊记录",
            style=MaterialTheme.typography.bodyMedium)}}}
        else item("visit") {Inset {RecordRow(
            nextVisit.items.ifBlank {"就诊"},displayDate(nextVisit.scheduledDate)+
                (nextVisit.scheduledTime?.let {" · "+it} ?: "")+" · "+nextVisit.hospital,"ic-calendar-check.svg",
            onOpenVisits,Modifier.testTag("home-next-visit"))}}
        item("settings") {Inset {JournalSecondaryButton("档案设置",Modifier.testTag("home-settings"),enabled=!busy,onClick=onSettings)}}
        item("profiles") {Inset {JournalTextAction("我的档案",enabled=!busy,onClick=onProfiles)}}
    }
}

@Composable
private fun QuickRecordChip(label: String,kind: String,enabled: Boolean,onClick: ()->Unit) {
    val interaction=remember {MutableInteractionSource()}
    Surface(Modifier.heightIn(min=52.dp).defaultMinSize(minWidth=96.dp)
        .journalPressable(interaction)
        .clickable(interactionSource=interaction,indication=null,enabled=enabled,role=Role.Button,
            onClickLabel=label,onClick=onClick),
        shape=MaterialTheme.shapes.large,
        color=MaterialTheme.colorScheme.surface,
        border=androidx.compose.foundation.BorderStroke(1.dp,MaterialTheme.colorScheme.outline),
        contentColor=MaterialTheme.colorScheme.onSurface) {
        Box(Modifier.padding(horizontal=16.dp,vertical=12.dp),contentAlignment=Alignment.Center) {
            Text(label,style=MaterialTheme.typography.labelLarge)
        }
    }
}
