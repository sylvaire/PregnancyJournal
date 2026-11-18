package cn.yunji.journal.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import cn.yunji.journal.core.database.DailyObservationEntity
import cn.yunji.journal.core.database.MenstrualPeriodEntity
import cn.yunji.journal.core.database.PreconceptionProfileEntity
import cn.yunji.journal.core.designsystem.*
import java.time.LocalDate

internal fun flowLabel(value: String?)=when(value) {
    "LIGHT"->"少";"MEDIUM"->"中";"HEAVY"->"多";else->"未填写"
}
internal fun painLabel(value: String?)=when(value) {
    "NONE"->"无";"MILD"->"轻";"MODERATE"->"中";"SEVERE"->"重";else->"未填写"
}
internal fun spottingLabel(value: Boolean?)=when(value) {
    true->"有";false->"无";null->"未填写"
}
internal fun periodRangeLabel(period: MenstrualPeriodEntity)=
    if(period.endDate.isNullOrBlank()) "${displayDate(period.startDate)} · 未结束"
    else "${displayDate(period.startDate)} – ${displayDate(period.endDate)}"

internal fun observationSummary(entry: DailyObservationEntity): String {
    val parts=buildList {
        if(entry.flow!=null)add("经量${flowLabel(entry.flow)}")
        if(entry.pain!=null)add("疼痛${painLabel(entry.pain)}")
        if(entry.spotting!=null)add("点滴出血${spottingLabel(entry.spotting)}")
    }
    return if(parts.isEmpty()) "仅备注" else parts.joinToString(" · ")
}

private fun validDate(value: String, min: LocalDate?=null): Boolean {
    val date=runCatching {LocalDate.parse(value)}.getOrNull() ?: return false
    return !date.isAfter(LocalDate.now()) && (min==null || !date.isBefore(min))
}

@Composable
internal fun PreconceptionRecordsScreen(profile: PreconceptionProfileEntity,records: PreconceptionRecordsState,
    busy: Boolean,onAddPeriod: ()->Unit,onEditPeriod: (String)->Unit,onAddObservation: ()->Unit,
    onEditObservation: (String)->Unit,onSettings: ()->Unit) {
    LazyColumn(Modifier.testTag("preconception-records-list"),contentPadding=PaddingValues(bottom=32.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("header") {Inset {PageHeader("备孕记录",profile.title)}}
        item("settings") {Inset {RecordRow("档案设置","名称与当前阶段","ic-user.svg",onSettings)}}
        item("period-heading") {Inset {JournalSectionTitle("月经记录")}}
        if(!records.loaded)item("period-loading") {Inset {JournalLoading(text="正在读取记录…")}}
        else if(records.periods.isEmpty())item("period-empty") {Inset {JournalCard {
            Text("还没有月经记录",style=MaterialTheme.typography.bodyMedium)
            Text("只记录实际开始/结束，不推算周期或排卵日。",style=MaterialTheme.typography.bodySmall,
                color=MaterialTheme.colorScheme.onSurfaceVariant)
        }}}
        items(records.periods,key={"period:"+it.id},contentType={"menstrual-period"}) {period->Inset {
            val note=period.note.ifBlank {if(period.endDate.isNullOrBlank())"点开可记录结束日期" else "点开可更正日期"}
            RecordRow(periodRangeLabel(period),note,"ic-calendar-check.svg",{if(!busy)onEditPeriod(period.id)},
                Modifier.testTag("pre-period-${period.id}"))
        }}
        item("add-period") {Inset {JournalButton("记录本次月经",Modifier.testTag("add-period"),enabled=!busy,onClick=onAddPeriod)}}
        item("observation-heading") {Inset {JournalSectionTitle("日常观察")}}
        if(records.loaded && records.observations.isEmpty())item("observation-empty") {Inset {JournalCard {
            Text("还没有日常观察",style=MaterialTheme.typography.bodyMedium)
            Text("经量、疼痛与点滴出血是独立观察，不会自动开始一次月经。",style=MaterialTheme.typography.bodySmall,
                color=MaterialTheme.colorScheme.onSurfaceVariant)
        }}}
        items(records.observations,key={"observation:"+it.id},contentType={"daily-observation"}) {entry->Inset {
            RecordRow(displayDate(entry.activeDate ?: entry.localDate),observationSummary(entry).let {
                if(entry.note.isBlank())it else "$it · ${entry.note}"},"ic-notebook.svg",
                {if(!busy)onEditObservation(entry.id)},Modifier.testTag("pre-observation-${entry.id}"))
        }}
        item("add-observation") {Inset {JournalSecondaryButton("记录今天的观察",Modifier.testTag("add-observation"),enabled=!busy,onClick=onAddObservation)}}
    }
}

@Composable
internal fun MenstrualPeriodEditorScreen(form: PeriodForm,busy: Boolean,update: (PeriodForm)->Unit,
    save: ()->Unit,cancel: ()->Unit) {
    val startValid=validDate(form.startDate)
    val endValid=!form.open && validDate(form.endDate,runCatching {LocalDate.parse(form.startDate)}.getOrNull())
    val endBeforeStart=!form.open && form.endDate.isNotBlank() && form.startDate.isNotBlank() &&
        runCatching {LocalDate.parse(form.endDate).isBefore(LocalDate.parse(form.startDate))}.getOrDefault(false)
    val valid=startValid && (form.open || endValid) && form.note.trim().length<=4000
    LazyColumn(Modifier.testTag("period-editor-list"),contentPadding=PaddingValues(bottom=32.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("intro") {Inset {Text(
            if(form.id==null)"先记录实际开始日期；没有结束也保存为未结束，之后可补记结束日期。"
            else "更正实际日期，不自动补造其他记录。",
            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}}
        item("start") {Inset {DateField("开始日期",form.startDate,{update(form.copy(startDate=it))},
            required=true,maxDate=LocalDate.now(),enabled=!busy)}}
        item("status") {Inset {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            JournalTag(form.open,{update(form.copy(open=true,endDate=""))},label={Text("未结束")},enabled=!busy)
            JournalTag(!form.open,{update(form.copy(open=false,endDate=form.endDate.ifBlank {LocalDate.now().toString()}))},
                label={Text("已结束")},enabled=!busy)
        }}}
        if(!form.open)item("end") {Inset {DateField("结束日期",form.endDate,{update(form.copy(endDate=it))},
            required=true,maxDate=LocalDate.now(),enabled=!busy)}}
        if(endBeforeStart)item("date-error") {Inset {JournalError("结束日期早于开始日期，请调整日期")}}
        item("note") {Inset {JournalField(form.note,{update(form.copy(note=it))},"备注（选填）",
            Modifier.testTag("period-note"),enabled=!busy,isError=form.note.trim().length>4000,singleLine=false,minLines=3)}}
        item("save") {Inset {JournalButton(if(busy)"正在保存…" else if(form.id==null)"保存月经记录" else "保存修改",
            Modifier.testTag("save-period"),enabled=!busy && valid,onClick=save)}}
        item("cancel") {Inset {JournalSecondaryButton("取消",Modifier.testTag("cancel-period"),enabled=!busy,onClick=cancel)}}
    }
}

@Composable
internal fun DailyObservationEditorScreen(form: ObservationForm,busy: Boolean,update: (ObservationForm)->Unit,
    save: ()->Unit,cancel: ()->Unit) {
    val hasContent=form.flow!=null || form.pain!=null || form.spotting!=null || form.note.isNotBlank()
    val valid=validDate(form.date) && hasContent && form.note.trim().length<=4000
    LazyColumn(Modifier.testTag("observation-editor-list"),contentPadding=PaddingValues(bottom=32.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("intro") {Inset {Text("未填写不等于没有症状；只有明确选择才会记为观察值。",
            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}}
        item("date") {Inset {DateField("记录日期",form.date,{update(form.copy(date=it))},
            required=true,maxDate=LocalDate.now(),enabled=!busy)}}
        item("flow-title") {Inset {JournalSectionTitle("经量（选填）")}}
        item("flow") {Inset {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            JournalTag(form.flow==null,{update(form.copy(flow=null))},label={Text("未填写")},enabled=!busy)
            listOf("LIGHT" to "少","MEDIUM" to "中","HEAVY" to "多").forEach {(value,label)->
                JournalTag(form.flow==value,{update(form.copy(flow=value))},label={Text(label)},enabled=!busy)
            }
        }}}
        item("pain-title") {Inset {JournalSectionTitle("疼痛（选填）")}}
        item("pain") {Inset {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            JournalTag(form.pain==null,{update(form.copy(pain=null))},label={Text("未填写")},enabled=!busy)
            listOf("NONE" to "无","MILD" to "轻","MODERATE" to "中","SEVERE" to "重").forEach {(value,label)->
                JournalTag(form.pain==value,{update(form.copy(pain=value))},label={Text(label)},enabled=!busy)
            }
        }}}
        item("spotting") {Inset {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            JournalTag(form.spotting==null,{update(form.copy(spotting=null))},label={Text("点滴出血未填写")},enabled=!busy)
            JournalTag(form.spotting==false,{update(form.copy(spotting=false))},label={Text("无点滴出血")},enabled=!busy)
            JournalTag(form.spotting==true,{update(form.copy(spotting=true))},label={Text("有点滴出血")},enabled=!busy)
        }}}
        item("note") {Inset {JournalField(form.note,{update(form.copy(note=it))},"备注（选填）",
            Modifier.testTag("observation-note"),enabled=!busy,isError=form.note.trim().length>4000,singleLine=false,minLines=3)}}
        if(!hasContent)item("hint") {Inset {Text("请至少选择一项观察或填写备注。",
            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}}
        item("save") {Inset {JournalButton(if(busy)"正在保存…" else "保存观察",
            Modifier.testTag("save-observation"),enabled=!busy && valid,onClick=save)}}
        item("cancel") {Inset {JournalSecondaryButton("取消",Modifier.testTag("cancel-observation"),enabled=!busy,onClick=cancel)}}
    }
}
