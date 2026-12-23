package cn.yunji.journal.feature

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cn.yunji.journal.core.database.BasalTemperatureEntity
import cn.yunji.journal.core.database.DailyObservationEntity
import cn.yunji.journal.core.database.IntimateRecordEntity
import cn.yunji.journal.core.database.LhTestEntity
import cn.yunji.journal.core.database.MenstrualPeriodEntity
import cn.yunji.journal.core.database.PreconceptionProfileEntity
import cn.yunji.journal.core.database.PregnancyTestEntity
import cn.yunji.journal.core.designsystem.*
import java.time.LocalDate

internal const val PRE_RECORD_PERIOD="PERIOD"
internal const val PRE_RECORD_OBSERVATION="OBSERVATION"
internal const val PRE_RECORD_LH="LH"
internal const val PRE_RECORD_TEMPERATURE="TEMPERATURE"
internal const val PRE_RECORD_INTIMATE="INTIMATE"
internal const val PRE_RECORD_PREGNANCY_TEST="PREGNANCY_TEST"

internal fun flowLabel(value: String?)=when(value) {
    "LIGHT"->"少";"MEDIUM"->"中";"HEAVY"->"多";else->"未填写"
}
internal fun painLabel(value: String?)=when(value) {
    "NONE"->"无";"MILD"->"轻";"MODERATE"->"中";"SEVERE"->"重";else->"未填写"
}
internal fun spottingLabel(value: Boolean?)=when(value) {
    true->"有";false->"无";null->"未填写"
}
internal fun lhResultLabel(value: String?)=when(value) {
    "NEGATIVE"->"阴性";"WEAK_POSITIVE"->"弱阳";"POSITIVE"->"阳性";"STRONG_POSITIVE"->"强阳"
    "UNCERTAIN"->"不确定";else->"未填写"
}
internal fun stripResultLabel(value: String?)=when(value) {
    "NEGATIVE"->"阴性";"POSITIVE"->"阳性";"UNCERTAIN"->"不确定";else->"未填写"
}
internal fun factorLabel(value: String)=when(value) {
    "SLEEP_LOSS"->"睡眠不足";"FEVER"->"发热";"OTHER"->"其他";else->"其他"
}
internal fun factorSummary(factors: String?)=when {
    factors==null->"影响因素未填写"
    factors.isBlank()->"无干扰"
    else->factors.split(',').filter(String::isNotBlank).joinToString(" · ") {factorLabel(it)}
}
internal fun comparatorSymbol(value: String?)=when(value) {
    "LT"->"<";"LE"->"≤";"GT"->">";"GE"->"≥";else->""
}
internal fun pregnancyTestSummary(test: PregnancyTestEntity)=if(test.method=="BLOOD")
    "血液检测 · ${test.metric.orEmpty()} ${comparatorSymbol(test.comparator)}${test.decimalValue.orEmpty()} ${test.unit.orEmpty()}".trim()
else "试纸 · ${stripResultLabel(test.result)}"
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
    busy: Boolean,onAdd: (String)->Unit,onEdit: (String,String)->Unit,onTemperatureHistory: ()->Unit,onSettings: ()->Unit) {
    LazyColumn(Modifier.testTag("preconception-records-list"),contentPadding=PaddingValues(bottom=32.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("header") { PageHeader("备孕记录", profile.title) }
        item("settings") {Inset {RecordRow("档案设置","名称与当前阶段","ic-user.svg",onSettings)}}
        item("period-heading") {Inset {JournalSectionTitle("月经记录")}}
        if(!records.loaded)item("period-loading") {Inset {JournalLoading(text="正在读取记录…")}}
        else if(records.periods.isEmpty())item("period-empty") {Inset {JournalEmptyState("还没有月经记录")}}
        items(records.periods,key={"period:"+it.id},contentType={"menstrual-period"}) {period->Inset {
            RecordRow(periodRangeLabel(period),period.note,"ic-period.svg",{if(!busy)onEdit(PRE_RECORD_PERIOD,period.id)},
                Modifier.testTag("pre-period-${period.id}"))
        }}
        item("add-period") {Inset {JournalButton("记录本次月经",Modifier.testTag("add-period"),enabled=!busy,icon="ic-period.svg",
            onClick={onAdd(PRE_RECORD_PERIOD)})}}
        item("lh-heading") {Inset {JournalSectionTitle("排卵试纸")}}
        if(records.loaded && records.lhTests.isEmpty())item("lh-empty") {Inset {JournalEmptyState("还没有试纸记录")}}
        items(records.lhTests,key={"lh:"+it.id},contentType={"lh-test"}) {test->Inset {
            val subtitle="本人判读：${lhResultLabel(test.result)}"+if(test.note.isBlank())"" else " · ${test.note}"
            RecordRow(displayDateTime(test.localDate,test.localTime),subtitle,"ic-lh-strip.svg",
                {if(!busy)onEdit(PRE_RECORD_LH,test.id)},Modifier.testTag("pre-lh-${test.id}"))
        }}
        item("add-lh") {Inset {JournalSecondaryButton("记录排卵试纸",Modifier.testTag("add-lh-test"),enabled=!busy,icon="ic-lh-strip.svg",
            onClick={onAdd(PRE_RECORD_LH)})}}
        item("temperature-heading") {Inset {JournalSectionTitle("基础体温")}}
        if(records.loaded && records.temperatures.isEmpty())item("temperature-empty") {Inset {JournalEmptyState("还没有体温记录")}}
        if(records.temperatures.isNotEmpty())item("temperature-history") {Inset {
            RecordRow("基础体温趋势","","ic-trend.svg",onTemperatureHistory)
        }}
        items(records.temperatures.take(8),key={"temperature:"+it.id},contentType={"temperature"}) {entry->Inset {
            val primary=records.primaries.firstOrNull {it.recordId==entry.id}!=null
            val subtitle="${entry.decimalValue}°C · ${factorSummary(entry.factors)}"+if(primary)" · 当天主记录" else ""
            RecordRow(displayDateTime(entry.localDate,entry.localTime),subtitle,"ic-thermometer.svg",
                {if(!busy)onEdit(PRE_RECORD_TEMPERATURE,entry.id)},Modifier.testTag("pre-temperature-${entry.id}"))
        }}
        item("add-temperature") {Inset {JournalSecondaryButton("记录基础体温",Modifier.testTag("add-temperature"),enabled=!busy,icon="ic-thermometer.svg",
            onClick={onAdd(PRE_RECORD_TEMPERATURE)})}}
        item("intimate-heading") {Inset {JournalSectionTitle("同房记录")}}
        if(records.loaded && records.intimates.isEmpty())item("intimate-empty") {Inset {JournalEmptyState("还没有同房记录")}}
        items(records.intimates,key={"intimate:"+it.id},contentType={"intimate"}) {entry->Inset {
            RecordRow("隐私记录","","ic-lock.svg",{if(!busy)onEdit(PRE_RECORD_INTIMATE,entry.id)},
                Modifier.testTag("pre-intimate-${entry.id}"))
        }}
        item("add-intimate") {Inset {JournalSecondaryButton("记录同房",Modifier.testTag("add-intimate"),enabled=!busy,icon="ic-lock.svg",
            onClick={onAdd(PRE_RECORD_INTIMATE)})}}
        item("pregnancy-test-heading") {Inset {JournalSectionTitle("验孕记录")}}
        if(records.loaded && records.pregnancyTests.isEmpty())item("pregnancy-test-empty") {Inset {JournalEmptyState("还没有验孕记录")}}
        items(records.pregnancyTests,key={"pregnancy-test:"+it.id},contentType={"pregnancy-test"}) {test->Inset {
            val subtitle=pregnancyTestSummary(test)+if(test.note.isBlank())"" else " · ${test.note}"
            RecordRow(displayDateTime(test.localDate,test.localTime),subtitle,"ic-pregnancy-test.svg",
                {if(!busy)onEdit(PRE_RECORD_PREGNANCY_TEST,test.id)},Modifier.testTag("pre-pregtest-${test.id}"))
        }}
        item("add-pregnancy-test") {Inset {JournalSecondaryButton("记录验孕",Modifier.testTag("add-pregnancy-test"),enabled=!busy,icon="ic-pregnancy-test.svg",
            onClick={onAdd(PRE_RECORD_PREGNANCY_TEST)})}}
        item("observation-heading") {Inset {JournalSectionTitle("日常观察")}}
        if(records.loaded && records.observations.isEmpty())item("observation-empty") {Inset {JournalEmptyState("还没有日常观察")}}
        items(records.observations,key={"observation:"+it.id},contentType={"daily-observation"}) {entry->Inset {
            RecordRow(displayDate(entry.activeDate ?: entry.localDate),observationSummary(entry).let {
                if(entry.note.isBlank())it else "$it · ${entry.note}"},"ic-notebook.svg",
                {if(!busy)onEdit(PRE_RECORD_OBSERVATION,entry.id)},Modifier.testTag("pre-observation-${entry.id}"))
        }}
        item("add-observation") {Inset {JournalSecondaryButton("记录今天的观察",Modifier.testTag("add-observation"),enabled=!busy,icon="ic-notebook.svg",
            onClick={onAdd(PRE_RECORD_OBSERVATION)})}}
    }
}
@Composable
internal fun MenstrualPeriodEditorScreen(form: PeriodForm,busy: Boolean,update: (PeriodForm)->Unit,
    save: ()->Unit,cancel: ()->Unit,id: String?=null,expectedRevision: Long?=null,onDelete: ((Long)->Unit)?=null,attach: (@Composable ()->Unit)?=null) {
    val startValid=validDate(form.startDate)
    val endValid=!form.open && validDate(form.endDate,runCatching {LocalDate.parse(form.startDate)}.getOrNull())
    val endBeforeStart=!form.open && form.endDate.isNotBlank() && form.startDate.isNotBlank() &&
        runCatching {LocalDate.parse(form.endDate).isBefore(LocalDate.parse(form.startDate))}.getOrDefault(false)
    val valid=startValid && (form.open || endValid) && form.note.trim().length<=4000
    LazyColumn(Modifier.testTag("period-editor-list"),contentPadding=PaddingValues(bottom=32.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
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
        if(attach!=null)item("attachments") {Inset {Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {attach()}}}
        if(id!=null && onDelete!=null)item("delete") {Inset {DeleteRecordAction("delete-period",enabled=!busy) {
            val revision=requireNotNull(expectedRevision) {"请重新打开记录后再删除"}
            onDelete(revision)
        }}}
        item("cancel") {Inset {JournalSecondaryButton("取消",Modifier.testTag("cancel-period"),enabled=!busy,onClick=cancel)}}
    }
}

@Composable
internal fun DailyObservationEditorScreen(form: ObservationForm,busy: Boolean,update: (ObservationForm)->Unit,
    save: ()->Unit,cancel: ()->Unit,id: String?=null,expectedRevision: Long?=null,onDelete: ((Long)->Unit)?=null,attach: (@Composable ()->Unit)?=null) {
    val hasContent=form.flow!=null || form.pain!=null || form.spotting!=null || form.note.isNotBlank()
    val valid=validDate(form.date) && hasContent && form.note.trim().length<=4000
    LazyColumn(Modifier.testTag("observation-editor-list"),contentPadding=PaddingValues(bottom=32.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("date") {Inset {DateField("记录日期",form.date,{update(form.copy(date=it))},
            required=true,maxDate=LocalDate.now(),enabled=!busy)}}
        item("flow-title") {Inset {JournalSectionTitle("经量")}}
        item("flow") {Inset {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            JournalTag(form.flow==null,{update(form.copy(flow=null))},label={Text("未填写")},enabled=!busy)
            listOf("LIGHT" to "少","MEDIUM" to "中","HEAVY" to "多").forEach {(value,label)->
                JournalTag(form.flow==value,{update(form.copy(flow=value))},label={Text(label)},enabled=!busy)
            }
        }}}
        item("pain-title") {Inset {JournalSectionTitle("疼痛")}}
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
        if(!hasContent)item("hint") {Inset {Text("至少填写一项观察或备注",style=MaterialTheme.typography.bodySmall)}}
        item("save") {Inset {JournalButton(if(busy)"正在保存…" else "保存观察",
            Modifier.testTag("save-observation"),enabled=!busy && valid,onClick=save)}}
        if(attach!=null)item("attachments") {Inset {Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {attach()}}}
        if(id!=null && onDelete!=null)item("delete") {Inset {DeleteRecordAction("delete-observation",enabled=!busy) {
            val revision=requireNotNull(expectedRevision) {"请重新打开记录后再删除"}
            onDelete(revision)
        }}}
        item("cancel") {Inset {JournalSecondaryButton("取消",Modifier.testTag("cancel-observation"),enabled=!busy,onClick=cancel)}}
    }
}

@Composable
internal fun LhTestEditorScreen(form: LhTestForm,busy: Boolean,update: (LhTestForm)->Unit,
    save: ()->Unit,cancel: ()->Unit,id: String?=null,expectedRevision: Long?=null,onDelete: ((Long)->Unit)?=null,attach: (@Composable ()->Unit)?=null) {
    val timeValid=runCatching {java.time.LocalTime.parse(form.time)}.isSuccess
    val valid=validDate(form.date) && timeValid && form.result!=null && form.note.trim().length<=4000
    LazyColumn(Modifier.testTag("lh-editor-list"),contentPadding=PaddingValues(bottom=32.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("date") {Inset {DateField("检测日期",form.date,{update(form.copy(date=it))},
            required=true,maxDate=LocalDate.now(),enabled=!busy)}}
        item("time") {Inset {RecordTimeField(form.time,{update(form.copy(time=it))},"检测时刻",
            Modifier.testTag("lh-time"),enabled=!busy)}}
        if(!timeValid)item("time-error") {Inset {JournalError("请填写有效时刻，例如 08:00")}}
        item("result-title") {Inset {JournalSectionTitle("本人判读结果")}}
        item("result") {Inset {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("NEGATIVE" to "阴性","WEAK_POSITIVE" to "弱阳","POSITIVE" to "阳性",
                "STRONG_POSITIVE" to "强阳","UNCERTAIN" to "不确定").forEach {(value,label)->
                JournalTag(form.result==value,{update(form.copy(result=value))},label={Text(label)},enabled=!busy)
            }
        }}}
        item("note") {Inset {JournalField(form.note,{update(form.copy(note=it))},"备注（选填）",
            Modifier.testTag("lh-note"),enabled=!busy,isError=form.note.trim().length>4000,singleLine=false,minLines=3)}}
        item("save") {Inset {JournalButton(if(busy)"正在保存…" else if(form.id==null)"保存试纸记录" else "保存修改",
            Modifier.testTag("save-lh-test"),enabled=!busy && valid,onClick=save)}}
        if(attach!=null)item("attachments") {Inset {Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {attach()}}}
        if(id!=null && onDelete!=null)item("delete") {Inset {DeleteRecordAction("delete-lh-test",enabled=!busy) {
            val revision=requireNotNull(expectedRevision) {"请重新打开记录后再删除"}
            onDelete(revision)
        }}}
        item("cancel") {Inset {JournalSecondaryButton("取消",Modifier.testTag("cancel-lh-test"),enabled=!busy,onClick=cancel)}}
    }
}

private fun validTime(value: String)=runCatching {java.time.LocalTime.parse(value)}.isSuccess

@Composable
internal fun TemperatureEditorScreen(form: TemperatureForm,busy: Boolean,update: (TemperatureForm)->Unit,
    save: ()->Unit,cancel: ()->Unit,id: String?=null,expectedRevision: Long?=null,onDelete: ((Long)->Unit)?=null,attach: (@Composable ()->Unit)?=null) {
    val valueOk=form.value.isNotBlank() && runCatching {
        cn.yunji.journal.domain.PreconceptionRules.decimal(form.value,3,2,true)}.isSuccess
    val valid=validDate(form.date) && validTime(form.time) && valueOk &&
        form.note.trim().length<=4000 && form.otherFactor.trim().length<=200
    fun toggle(factor: String) {
        val current=form.factors ?: emptySet()
        val next=if(factor in current)current-factor else current+factor
        update(form.copy(factors=next.ifEmpty {null}))
    }
    LazyColumn(Modifier.testTag("temperature-editor-list"),contentPadding=PaddingValues(bottom=32.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("date") {Inset {DateField("测量日期",form.date,{update(form.copy(date=it))},
            required=true,maxDate=LocalDate.now(),enabled=!busy)}}
        item("time") {Inset {RecordTimeField(form.time,{update(form.copy(time=it))},"测量时刻",
            Modifier.testTag("temperature-time"),enabled=!busy)}}
        if(!validTime(form.time))item("time-error") {Inset {JournalError("请填写有效时刻，例如 07:00")}}
        item("value") {Inset {JournalField(form.value,{update(form.copy(value=it))},"体温（°C）",
            Modifier.testTag("temperature-value"),enabled=!busy,
            isError=form.value.isNotBlank() && !valueOk,singleLine=true,
            placeholder="例如 36.51")}}
        if(form.value.isNotBlank() && !valueOk)item("value-error") {Inset {JournalError("请输入大于 0 的数值，最多三位整数和两位小数")}}
        item("factor-title") {Inset {JournalSectionTitle("影响因素")}}
        item("factors") {Inset {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            JournalTag(form.factors!=null && form.factors.isEmpty(),{update(form.copy(factors=emptySet()))},
                label={Text("无干扰")},enabled=!busy)
            listOf("SLEEP_LOSS" to "睡眠不足","FEVER" to "发热","OTHER" to "其他").forEach {(value,label)->
                JournalTag(form.factors?.contains(value)==true,{toggle(value)},label={Text(label)},enabled=!busy)
            }
        }}}
        if(form.factors?.contains("OTHER")==true)item("other-factor") {Inset {JournalField(form.otherFactor,
            {update(form.copy(otherFactor=it))},"其他干扰说明",Modifier.testTag("temperature-other"),enabled=!busy,
            isError=form.otherFactor.trim().length>200,singleLine=false,minLines=2)}}
        item("primary") {Inset {JournalCheckboxRow(form.makePrimary,{update(form.copy(makePrimary=it))},
            "设为当天趋势主记录",enabled=!busy)}}
        item("note") {Inset {JournalField(form.note,{update(form.copy(note=it))},"备注（选填）",
            Modifier.testTag("temperature-note"),enabled=!busy,isError=form.note.trim().length>4000,singleLine=false,minLines=3)}}
        item("save") {Inset {JournalButton(if(busy)"正在保存…" else if(form.id==null)"保存体温记录" else "保存修改",
            Modifier.testTag("save-temperature"),enabled=!busy && valid,onClick=save)}}
        if(attach!=null)item("attachments") {Inset {Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {attach()}}}
        if(id!=null && onDelete!=null)item("delete") {Inset {DeleteRecordAction("delete-temperature",enabled=!busy) {
            val revision=requireNotNull(expectedRevision) {"请重新打开记录后再删除"}
            onDelete(revision)
        }}}
        item("cancel") {Inset {JournalSecondaryButton("取消",Modifier.testTag("cancel-temperature"),enabled=!busy,onClick=cancel)}}
    }
}

private fun temperaturePointOffset(
    index: Int,
    count: Int,
    decimalValue: String,
    min: Double,
    span: Double,
    height: Float,
    plotStart: Float,
    plotEnd: Float,
    padY: Float,
): Offset {
    val value = decimalValue.toDoubleOrNull() ?: min
    val x = plotStart + (plotEnd - plotStart) * (if (count == 1) 0.5f else index / (count - 1f))
    val y = padY + (height - padY * 2f) * (1f - ((value - min) / span).toFloat())
    return Offset(x, y)
}

@Composable
internal fun TemperatureTrendScreen(records: PreconceptionRecordsState,busy: Boolean,onAdd: ()->Unit,onEdit: (String)->Unit) {
    val ordered=records.temperatures.sortedBy {it.measuredAt}
    val points=ordered.takeLast(20)
    val primaryIds=records.primaries.map {it.recordId}.toSet()
    LazyColumn(Modifier.testTag("temperature-trend-list"),contentPadding=PaddingValues(bottom=32.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("chart") { Inset { JournalCard {
            val axis = MaterialTheme.colorScheme.outlineVariant
            val guideColor = axis.copy(alpha = 0.65f)
            val dot = MaterialTheme.colorScheme.primary
            val halo = dot.copy(alpha = 0.2f)
            val values = points.mapNotNull { it.decimalValue.toDoubleOrNull() }
            if (points.size < 2 || values.size < 2) {
                Text("至少两条测量后显示趋势点。", style = MaterialTheme.typography.bodyMedium)
            } else {
                val min = values.min()
                val max = values.max()
                val span = (max - min).takeIf { it > 1e-6 } ?: 1.0
                Text("基础体温（°C）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    Row(Modifier.fillMaxWidth().height(180.dp).padding(horizontal = 12.dp, vertical = 12.dp)) {
                        Column(Modifier.fillMaxHeight().widthIn(max = 64.dp).padding(end = 8.dp), verticalArrangement = Arrangement.SpaceBetween) {
                            Text(String.format(java.util.Locale.ROOT, "%.2f", max), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(String.format(java.util.Locale.ROOT, "%.2f", min), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Canvas(
                            Modifier.weight(1f).fillMaxHeight()
                                .semantics { contentDescription = "基础体温散点趋势，详细数值见下方列表" }
                                .pointerInput(points, busy) {
                                    detectTapGestures { tap ->
                                        if (!busy) {
                                            val plotStart = 18.dp.toPx()
                                            val plotEnd = (size.width - 14.dp.toPx()).coerceAtLeast(plotStart)
                                            val padY = 12.dp.toPx()
                                            points.indices.minByOrNull {
                                                (temperaturePointOffset(it, points.size, points[it].decimalValue, min, span, size.height.toFloat(), plotStart, plotEnd, padY) - tap).getDistance()
                                            }?.let { onEdit(points[it].id) }
                                        }
                                    }
                                },
                        ) {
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
                            points.forEachIndexed { index, item ->
                                val center = temperaturePointOffset(index, points.size, item.decimalValue, min, span, size.height, plotStart, plotEnd, padY)
                                if (index == lastIndex) {
                                    drawCircle(halo, 9.dp.toPx(), center)
                                    drawCircle(dot, 5.5.dp.toPx(), center)
                                } else {
                                    drawCircle(dot, 4.5.dp.toPx(), center)
                                }
                            }
                        }
                    }
                }
                Text("最近一次：${points.last().decimalValue}°C · ${displayDateTime(points.last().localDate, points.last().localTime)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                Text("纵轴随读数范围缩放", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } } }
        items(ordered.reversed(),key={"trend:"+it.id},contentType={"trend-temperature"}) {entry->Inset {
            val subtitle="${entry.decimalValue}°C · ${factorSummary(entry.factors)}"+
                if(entry.id in primaryIds)" · 当天主记录" else ""
            RecordRow(displayDateTime(entry.localDate,entry.localTime),subtitle,"ic-thermometer.svg",
                {if(!busy)onEdit(entry.id)},Modifier.testTag("trend-temperature-${entry.id}"))
        }}
        item("add") {Inset {JournalButton("记录基础体温",Modifier.testTag("trend-add-temperature"),enabled=!busy,icon="ic-thermometer.svg",onClick=onAdd)}}
    }
}

@Composable
internal fun IntimateEditorScreen(form: IntimateForm,busy: Boolean,update: (IntimateForm)->Unit,
    save: ()->Unit,cancel: ()->Unit,id: String?=null,expectedRevision: Long?=null,onDelete: ((Long)->Unit)?=null,attach: (@Composable ()->Unit)?=null) {
    val timeOk=form.time.isBlank() || validTime(form.time)
    val valid=validDate(form.date) && timeOk && form.note.trim().length<=4000
    LazyColumn(Modifier.testTag("intimate-editor-list"),contentPadding=PaddingValues(bottom=32.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("date") {Inset {DateField("日期",form.date,{update(form.copy(date=it))},
            required=true,maxDate=LocalDate.now(),enabled=!busy)}}
        item("time") {Inset {RecordTimeField(form.time,{update(form.copy(time=it))},"时刻（选填）",
            Modifier.testTag("intimate-time"),enabled=!busy)}}
        if(!timeOk)item("time-error") {Inset {JournalError("请填写有效时刻，例如 21:30")}}
        if(form.time.isNotBlank())item("clear-time") {Inset {JournalTextAction("清除时刻",enabled=!busy,
            onClick={update(form.copy(time=""))})}}
        item("note") {Inset {JournalField(form.note,{update(form.copy(note=it))},"备注（选填）",
            Modifier.testTag("intimate-note"),enabled=!busy,isError=form.note.trim().length>4000,singleLine=false,minLines=3)}}
        item("save") {Inset {JournalButton(if(busy)"正在保存…" else if(form.id==null)"保存记录" else "保存修改",
            Modifier.testTag("save-intimate"),enabled=!busy && valid,onClick=save)}}
        if(attach!=null)item("attachments") {Inset {Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {attach()}}}
        if(id!=null && onDelete!=null)item("delete") {Inset {DeleteRecordAction("delete-intimate",enabled=!busy) {
            val revision=requireNotNull(expectedRevision) {"请重新打开记录后再删除"}
            onDelete(revision)
        }}}
        item("cancel") {Inset {JournalSecondaryButton("取消",Modifier.testTag("cancel-intimate"),enabled=!busy,onClick=cancel)}}
    }
}

@Composable
internal fun PregnancyTestEditorScreen(form: PregnancyTestForm,busy: Boolean,update: (PregnancyTestForm)->Unit,
    save: ()->Unit,cancel: ()->Unit,id: String?=null,expectedRevision: Long?=null,onDelete: ((Long)->Unit)?=null,attach: (@Composable ()->Unit)?=null) {
    var pendingMethod by remember {mutableStateOf<String?>(null)}
    val strip=form.method=="STRIP"
    val valueOk=form.value.isNotBlank() && runCatching {
        cn.yunji.journal.domain.PreconceptionRules.labValue(form.value,form.comparator)}.isSuccess
    val valid=validDate(form.date) && validTime(form.time) && form.note.trim().length<=4000 && if(strip)
        form.result!=null else (form.metric.isNotBlank() && form.unit.isNotBlank() && valueOk &&
            form.metric.length<=100 && form.unit.length<=40 && form.referenceRange.length<=1000)
    val hasConflictInput=if(strip) form.result!=null || form.note.isNotBlank()
        else form.metric.isNotBlank() || form.value.isNotBlank() || form.unit.isNotBlank() || form.note.isNotBlank()
    fun switchMethod(target: String) {
        if(target==form.method)return
        if(hasConflictInput)pendingMethod=target
        else update(form.copy(method=target,result=null,metric="",comparator="EQ",value="",unit="",referenceRange=""))
    }
    LazyColumn(Modifier.testTag("pregnancy-test-editor-list"),contentPadding=PaddingValues(bottom=32.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("method") {Inset {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            JournalTag(strip,{switchMethod("STRIP")},label={Text("试纸")},enabled=!busy)
            JournalTag(!strip,{switchMethod("BLOOD")},label={Text("血液检测")},enabled=!busy)
        }}}
        item("date") {Inset {DateField("检测日期",form.date,{update(form.copy(date=it))},
            required=true,maxDate=LocalDate.now(),enabled=!busy)}}
        item("time") {Inset {RecordTimeField(form.time,{update(form.copy(time=it))},"检测时刻",
            Modifier.testTag("pregnancy-test-time"),enabled=!busy)}}
        if(!validTime(form.time))item("time-error") {Inset {JournalError("请填写有效时刻，例如 08:00")}}
        if(strip) {
            item("result-title") {Inset {JournalSectionTitle("本人记录的结果")}}
            item("result") {Inset {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),
                verticalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf("NEGATIVE" to "阴性","POSITIVE" to "阳性","UNCERTAIN" to "不确定").forEach {(value,label)->
                    JournalTag(form.result==value,{update(form.copy(result=value))},label={Text(label)},enabled=!busy)
                }
            }}}
        } else {
            item("metric") {Inset {JournalField(form.metric,{update(form.copy(metric=it))},"指标名称",
                Modifier.testTag("pregnancy-test-metric"),enabled=!busy,isError=form.metric.length>100)}}
            item("comparator-title") {Inset {JournalSectionTitle("报告比较符号")}}
            item("comparator") {Inset {FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),
                verticalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf("EQ" to "=","LT" to "<","LE" to "≤","GT" to ">","GE" to "≥").forEach {(value,label)->
                    JournalTag(form.comparator==value,{update(form.copy(comparator=value))},label={Text(label)},enabled=!busy)
                }
            }}}
            item("value") {Inset {JournalField(form.value,{update(form.copy(value=it))},"报告数值",
                Modifier.testTag("pregnancy-test-value"),enabled=!busy,isError=form.value.isNotBlank() && !valueOk,
                placeholder="例如 25.4")}}
            if(form.value.isNotBlank() && !valueOk)item("value-error") {Inset {JournalError("请输入报告中的有效数值，保留原始精度")}}
            item("unit") {Inset {JournalField(form.unit,{update(form.copy(unit=it))},"单位",
                Modifier.testTag("pregnancy-test-unit"),enabled=!busy,isError=form.unit.length>40)}}
            item("reference") {Inset {JournalField(form.referenceRange,{update(form.copy(referenceRange=it))},
                "参考范围原文",Modifier.testTag("pregnancy-test-reference"),enabled=!busy,
                isError=form.referenceRange.length>1000,singleLine=false,minLines=2)}}
        }
        item("note") {Inset {JournalField(form.note,{update(form.copy(note=it))},"备注（选填）",
            Modifier.testTag("pregnancy-test-note"),enabled=!busy,isError=form.note.trim().length>4000,singleLine=false,minLines=3)}}
        item("save") {Inset {JournalButton(if(busy)"正在保存…" else if(form.id==null)"保存验孕记录" else "保存修改",
            Modifier.testTag("save-pregnancy-test"),enabled=!busy && valid,onClick=save)}}
        if(attach!=null)item("attachments") {Inset {Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {attach()}}}
        if(id!=null && onDelete!=null)item("delete") {Inset {DeleteRecordAction("delete-pregnancy-test",enabled=!busy) {
            val revision=requireNotNull(expectedRevision) {"请重新打开记录后再删除"}
            onDelete(revision)
        }}}
        item("cancel") {Inset {JournalSecondaryButton("取消",Modifier.testTag("cancel-pregnancy-test"),enabled=!busy,onClick=cancel)}}
    }
    if (pendingMethod != null) JournalAlertDialog(
        onDismissRequest = { pendingMethod = null },
        title = "切换检验方式？",
        confirmLabel = "切换",
        confirmDanger = true,
        dismissLabel = "保留当前方式",
        onConfirm = {
            val target = requireNotNull(pendingMethod)
            pendingMethod = null
            update(form.copy(method = target, result = null, metric = "", comparator = "EQ", value = "", unit = "", referenceRange = ""))
        },
    ) { Text("切换会清空当前填写的检验结果。") }
}
/** Soft delete with an explicit confirmation; the original values stay in the record and its revision history. */
@Composable
private fun DeleteRecordAction(tag: String, enabled: Boolean, onConfirm: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    JournalDangerButton("删除这条记录", Modifier.testTag(tag), enabled = enabled, onClick = { confirming = true })
    if (confirming) JournalAlertDialog(
        onDismissRequest = { confirming = false },
        title = "删除这条记录？",
        confirmLabel = "确认删除",
        confirmDanger = true,
        confirmModifier = Modifier.testTag("delete-confirm"),
        dismissModifier = Modifier.testTag("delete-cancel"),
        onConfirm = { confirming = false; onConfirm() },
    ) { Text("可在回收站恢复。仅此记录使用的资料会一并移入回收站。") }
}
