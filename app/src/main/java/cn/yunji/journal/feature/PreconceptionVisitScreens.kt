package cn.yunji.journal.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
    displayDateTime(visit.actualDate,visit.actualTime)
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
        item("header") { PageHeader("就诊", profile.title) }
        item("add") {Inset {JournalButton("记录就诊或预约",Modifier.testTag("add-preconception-visit"),enabled=!busy,onClick=onAdd)}}
        if (owned.isEmpty()) item("empty") { Inset { JournalEmptyState("还没有就诊记录") } }
        if (scheduled.isNotEmpty()) item("scheduled-heading") { Inset { JournalSectionTitle("待就诊") } }
        items(scheduled.size) {index->
            val visit=scheduled[index]
            Inset {RecordRow(visit.items.ifBlank {"就诊"},visitWhen(visit)+" · "+(visit.hospital.ifBlank {"未填写医院"}),
                "ic-calendar-check.svg",{if(!busy)onOpen(visit.id)},Modifier.testTag("pre-visit-${visit.id}"))}
        }
        if (completed.isNotEmpty()) item("completed-heading") { Inset { JournalSectionTitle("已完成") } }
        items(completed.size) {index->
            val visit=completed[index]
            Inset {RecordRow(visit.items.ifBlank {"就诊"},
                visitWhen(visit),"ic-history.svg",{if(!busy)onOpen(visit.id)},
                Modifier.testTag("pre-visit-${visit.id}"))}
        }
        if(cancelled.isNotEmpty())item("cancelled-heading") {Inset {JournalSectionTitle("已取消")}}
        items(cancelled.size) {index->
            val visit=cancelled[index]
            Inset {RecordRow(visit.items.ifBlank {"就诊"},visitWhen(visit),"ic-calendar-x.svg",
                {if(!busy)onOpen(visit.id)},Modifier.testTag("pre-visit-${visit.id}"))}
        }
    }
}

@Composable
internal fun PreconceptionVisitDetailScreen(visit: VisitEntity?,busy: Boolean,onEdit: ()->Unit,onComplete: ()->Unit,
    onDocuments: ()->Unit,onCancel: (Boolean)->Unit,onFollowUp: (LocalDate,String,String)->Unit) {
    if(visit==null) {JournalError("就诊记录不存在，请返回列表");return}
    var followUp by remember{mutableStateOf(false)}
    var showingActions by remember(visit.id) { mutableStateOf(false) }
    var followUpDate by remember(visit.id){mutableStateOf(LocalDate.now().plusDays(28).toString())}
    LazyColumn(Modifier.testTag("pre-visit-detail"),contentPadding=PaddingValues(bottom=32.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("summary") {Inset {JournalCard {
            JournalContentHeading(visit.items.ifBlank {"就诊"},visitStatusLabel(visit))
            JournalKeyValue("预约时间",displayDateTime(visit.scheduledDate,visit.scheduledTime))
            if(visit.hospital.isNotBlank())JournalKeyValue("预约医院",visit.hospital)
            if(visit.preparation.isNotBlank())JournalKeyValue("准备事项",visit.preparation)
        }}}
        if(visit.status=="COMPLETED")item("actual") {Inset {JournalCard {
            Text("实际就诊",style=MaterialTheme.typography.titleMedium)
            visit.actualDate?.let { JournalKeyValue("日期",displayDateTime(it,visit.actualTime)) }
            if(!visit.actualHospital.isNullOrBlank())JournalKeyValue("实际医院",requireNotNull(visit.actualHospital))
            if(!visit.actualResult.isNullOrBlank())JournalKeyValue("检查结果",requireNotNull(visit.actualResult))
            if(visit.advice.isNotBlank())JournalKeyValue("医嘱",visit.advice)
        }}}
        item("documents") {Inset {RecordRow("检查资料","","ic-file-text.svg",onDocuments,
            Modifier.testTag("pre-visit-documents"))}}
        if(visit.status=="SCHEDULED") {
            item("complete") {Inset {JournalButton("记录实际就诊",Modifier.testTag("complete-pre-visit"),enabled=!busy,onClick=onComplete)}}
            item("actions") { Inset { Box {
                JournalTextAction("更多操作", Modifier.testTag("pre-visit-more"), enabled = !busy,
                    onClick = { showingActions = true })
                JournalDropdownMenu(showingActions && !busy, { showingActions = false }) {
                    JournalMenuItem(
                        text = { Text("修改预约") },
                        leadingIcon = { DesignIcon("ic-edit.svg", size = 20.dp) },
                        modifier = Modifier.testTag("edit-pre-visit"),
                        onClick = { showingActions = false; onEdit() },
                    )
                    JournalDivider(Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                    JournalMenuItem(
                        text = { Text("取消这次预约", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { DesignIcon("ic-calendar-x.svg", size = 20.dp, tint = MaterialTheme.colorScheme.error) },
                        modifier = Modifier.testTag("cancel-pre-visit"),
                        onClick = { showingActions = false; onCancel(true) },
                    )
                }
            } } }
        }
        if(visit.status=="CANCELLED")item("restore") {Inset {JournalButton("恢复预约",Modifier.testTag("restore-pre-visit"),
            enabled=!busy,onClick={onCancel(false)})}}
        if(visit.status=="COMPLETED")item("follow-up") {Inset {JournalButton("安排复查",
            Modifier.testTag("arrange-follow-up"),enabled=!busy,onClick={followUp=true})}}
    }
    if (followUp) JournalAlertDialog(
        onDismissRequest = { followUp = false },
        title = "安排复查",
        confirmLabel = "保存复查安排",
        confirmModifier = Modifier.testTag("confirm-follow-up"),
        onConfirm = {
            followUp = false
            onFollowUp(LocalDate.parse(followUpDate), visit.items, visit.hospital)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DateField("复查日期", followUpDate, { followUpDate = it }, required = true)
        }
    }
}
