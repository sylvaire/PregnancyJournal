package cn.yunji.journal.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import cn.yunji.journal.core.database.PreconceptionProfileEntity
import cn.yunji.journal.core.database.VisitEntity
import cn.yunji.journal.core.designsystem.*
import java.time.LocalDate

internal fun visitStatusLabel(visit: VisitEntity)=when(visit.status) {
    "COMPLETED"->"已完成";"CANCELLED"->"已取消";else->"待就诊"
}

private fun visitWhen(visit: VisitEntity)=if(visit.status=="COMPLETED" && visit.actualDate!=null)
    displayDateTime(visit.actualDate,visit.actualTime ?: visit.scheduledTime)
else displayDateTime(visit.scheduledDate,visit.scheduledTime)

@Composable
internal fun PreconceptionVisitsScreen(profile: PreconceptionProfileEntity,visits: List<VisitEntity>,busy: Boolean,
    onAdd: ()->Unit,onOpen: (String)->Unit) {
    val owned=visits.filter {it.pregnancyId==profile.id && it.deletedAt==null}
    val scheduled=owned.filter {it.status=="SCHEDULED"}.sortedWith(compareBy<VisitEntity> {it.scheduledDate}.thenBy {it.scheduledTime ?: ""})
    val completed=owned.filter {it.status=="COMPLETED"}.sortedWith(compareByDescending<VisitEntity> {it.actualDate ?: it.scheduledDate})
    val cancelled=owned.filter {it.status=="CANCELLED"}
    LazyColumn(Modifier.testTag("preconception-visits-list"),contentPadding=PaddingValues(bottom=32.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("header") {Inset {PageHeader("就诊",profile.title)}}
        item("intro") {Inset {Text("记录孕前咨询、检查与复查；不要求填写孕周，也不强制定制检查套餐。",
            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}}
        item("add") {Inset {JournalButton("记录就诊或预约",Modifier.testTag("add-preconception-visit"),enabled=!busy,onClick=onAdd)}}
        item("scheduled-heading") {Inset {JournalSectionTitle("待就诊")}}
        if(scheduled.isEmpty())item("scheduled-empty") {Inset {JournalCard {Text("还没有待就诊的安排",
            style=MaterialTheme.typography.bodyMedium)}}}
        items(scheduled.size) {index->
            val visit=scheduled[index]
            Inset {RecordRow(visit.items.ifBlank {"就诊"},visitWhen(visit)+" · "+(visit.hospital.ifBlank {"未填写医院"}),
                "ic-calendar-check.svg",{if(!busy)onOpen(visit.id)},Modifier.testTag("pre-visit-${visit.id}"))}
        }
        item("completed-heading") {Inset {JournalSectionTitle("已完成")}}
        if(completed.isEmpty())item("completed-empty") {Inset {JournalCard {Text("还没有已完成的就诊记录",
            style=MaterialTheme.typography.bodyMedium)}}}
        items(completed.size) {index->
            val visit=completed[index]
            Inset {RecordRow(visit.items.ifBlank {"就诊"},
                visitWhen(visit)+" · "+visitStatusLabel(visit),"ic-history.svg",{if(!busy)onOpen(visit.id)},
                Modifier.testTag("pre-visit-${visit.id}"))}
        }
        if(cancelled.isNotEmpty())item("cancelled-heading") {Inset {JournalSectionTitle("已取消")}}
        items(cancelled.size) {index->
            val visit=cancelled[index]
            Inset {RecordRow(visit.items.ifBlank {"就诊"},visitWhen(visit)+" · 已取消","ic-history.svg",
                {if(!busy)onOpen(visit.id)},Modifier.testTag("pre-visit-${visit.id}"))}
        }
    }
}

@Composable
internal fun PreconceptionVisitDetailScreen(visit: VisitEntity?,busy: Boolean,onEdit: ()->Unit,onComplete: ()->Unit,
    onDocuments: ()->Unit,onCancel: (Boolean)->Unit,onFollowUp: (LocalDate,String,String)->Unit) {
    if(visit==null) {JournalError("就诊记录不存在，请返回列表");return}
    var followUp by remember{mutableStateOf(false)}
    var followUpDate by remember(visit.id){mutableStateOf(LocalDate.now().plusDays(28).toString())}
    LazyColumn(Modifier.testTag("pre-visit-detail"),contentPadding=PaddingValues(bottom=32.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("summary") {Inset {JournalCard {
            JournalContentHeading(visit.items.ifBlank {"就诊"},visitStatusLabel(visit))
            JournalKeyValue("日期",visitWhen(visit))
            if(visit.hospital.isNotBlank())JournalKeyValue("医院",visit.hospital)
            if(visit.preparation.isNotBlank())JournalKeyValue("准备事项",visit.preparation)
        }}}
        if(visit.status=="COMPLETED")item("actual") {Inset {JournalCard {
            Text("实际就诊",style=MaterialTheme.typography.titleMedium)
            JournalKeyValue("实际日期",displayDateTime(visit.actualDate.orEmpty(),visit.actualTime))
            if(!visit.actualHospital.isNullOrBlank())JournalKeyValue("实际医院",requireNotNull(visit.actualHospital))
            if(!visit.actualResult.isNullOrBlank())JournalKeyValue("检查结果",requireNotNull(visit.actualResult))
            if(visit.advice.isNotBlank())JournalKeyValue("医嘱",visit.advice)
        }}}
        if(visit.status=="SCHEDULED") {
            item("edit") {Inset {JournalSecondaryButton("修改预约",Modifier.testTag("edit-pre-visit"),enabled=!busy,onClick=onEdit)}}
            item("complete") {Inset {JournalButton("记录实际就诊",Modifier.testTag("complete-pre-visit"),enabled=!busy,onClick=onComplete)}}
            item("cancel") {Inset {JournalDangerButton("取消这次预约",Modifier.testTag("cancel-pre-visit"),enabled=!busy,
                onClick={onCancel(true)})}}
        }
        if(visit.status=="CANCELLED")item("restore") {Inset {JournalButton("恢复预约",Modifier.testTag("restore-pre-visit"),
            enabled=!busy,onClick={onCancel(false)})}}
        item("documents") {Inset {RecordRow("检查资料","报告、化验单与图片（加密保存）","ic-file-text.svg",onDocuments,
            Modifier.testTag("pre-visit-documents"))}}
        if(visit.status=="COMPLETED")item("follow-up") {Inset {JournalSecondaryButton("安排复查",
            Modifier.testTag("arrange-follow-up"),enabled=!busy,onClick={followUp=true})}}
    }
    if(followUp)AlertDialog(onDismissRequest={followUp=false},title={Text("安排复查")},
        text={Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("会用同一检查项目与医院新建一条待就诊安排，日期可再修改。",
                style=MaterialTheme.typography.bodySmall)
            DateField("复查日期",followUpDate,{followUpDate=it},required=true)
        }},
        confirmButton={TextButton({followUp=false
            onFollowUp(LocalDate.parse(followUpDate),visit.items,visit.hospital)},
            Modifier.testTag("confirm-follow-up")) {Text("保存复查安排")}},
        dismissButton={TextButton({followUp=false}) {Text("取消")}})
}
