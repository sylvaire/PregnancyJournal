package cn.yunji.journal.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import cn.yunji.journal.core.database.PreconceptionProfileEntity
import cn.yunji.journal.core.database.VisitEntity
import cn.yunji.journal.core.designsystem.*
import java.time.LocalDate
import java.util.UUID

internal fun preconceptionStageLabel(status: String)=when(status) {
    "ONGOING"->"进行中";"PAUSED"->"已暂停";"ENDED"->"已结束";"CONVERTED"->"已转孕期";else->"状态待核对"
}

@Composable
internal fun CareProfilesScreen(state: JournalState,busy: Boolean,onNewPre: ()->Unit,onNewPregnancy: ()->Unit,
    onPreSettings: (String)->Unit,onSelectPre: (String)->Unit,onSelectPregnancy: (String)->Unit,onPregnancyManagement: ()->Unit) {
    LazyColumn(Modifier.testTag("care-profiles-list"),contentPadding=PaddingValues(bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        state.activeOwnerTitle?.let {title->item("current") {Inset {JournalCard(soft=true) {
            Text("当前档案",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            JournalContentHeading(title,state.activePreconception?.let {preconceptionStageLabel(it.status)} ?: "孕期")
        }}}}
        item("pre-heading") {Inset {JournalSectionTitle("备孕档案")}}
        if(state.preconceptions.isEmpty())item("pre-empty") {Inset {JournalCard {Text("还没有备孕档案")}}}
        items(state.preconceptions,key={"pre:"+it.id},contentType={"pre-profile"}) {profile->Inset {
            RecordRow(profile.title,(if(state.activePreconception?.id==profile.id)"当前档案" else "切换到此档案")+" · "+preconceptionStageLabel(profile.status),"ic-user.svg",{
                if(!busy){if(state.activePreconception?.id==profile.id)onPreSettings(profile.id) else onSelectPre(profile.id)}
            },Modifier.testTag("pre-profile-${profile.id}"))
        }}
        item("create-pre") {Inset {JournalButton("新建备孕档案",enabled=!busy,onClick=onNewPre)}}
        item("preg-heading") {Inset {JournalSectionTitle("孕期档案")}}
        items(state.pregnancies,key={"preg:"+it.id},contentType={"preg-profile"}) {profile->Inset {
            RecordRow(profile.title,if(state.active?.id==profile.id)"当前孕期档案" else "切换到此孕期档案","ic-user.svg") {if(!busy)onSelectPregnancy(profile.id)}
        }}
        item("create-preg") {Inset {JournalSecondaryButton("创建孕期档案",enabled=!busy,onClick=onNewPregnancy)}}
        if(state.pregnancies.isNotEmpty())item("preg-management") {Inset {
            RecordRow("管理孕期","日期依据、归档与回收","ic-history.svg",onPregnancyManagement)
        }}
    }
}

@Composable
internal fun PreconceptionProfileEditorScreen(form: PreconceptionProfileForm,busy: Boolean,
    update: (PreconceptionProfileForm)->Unit,save: ()->Unit,cancel: ()->Unit,reload: ()->Unit) {
    var confirmReload by rememberSaveable {mutableStateOf(false)}
    val validDate=runCatching {LocalDate.parse(form.startDate)}.getOrNull()?.let {!it.isAfter(LocalDate.now())}==true
    val valid=form.title.isNotBlank() && form.title.trim().length<=100 && form.note.trim().length<=4000 && validDate && !form.conflict
    LazyColumn(Modifier.testTag("pre-profile-editor-list"),contentPadding=PaddingValues(bottom=32.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        if(form.conflict)item("conflict") {Inset {Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
            JournalError("档案已有新的修改。当前输入已保留，请重新载入后再编辑。")
            JournalSecondaryButton("重新载入已保存资料",enabled=!busy,onClick={confirmReload=true})
        }}}
        item("title") {Inset {JournalField(form.title,{update(form.copy(title=it))},"档案名称",Modifier.testTag("pre-profile-title"),enabled=!busy,isError=form.title.trim().length>100)}}
        item("date") {Inset {DateField("开始备孕日期",form.startDate,{update(form.copy(startDate=it))},required=true,maxDate=LocalDate.now(),enabled=!busy)}}
        item("note") {Inset {JournalField(form.note,{update(form.copy(note=it))},"备注（选填）",Modifier.testTag("pre-profile-note"),enabled=!busy,
            isError=form.note.trim().length>4000,singleLine=false,minLines=3)}}
        item("save") {Inset {JournalButton(if(form.id==null)"创建档案" else "保存修改",Modifier.testTag("save-pre-profile"),enabled=!busy && valid,onClick=save)}}
        item("cancel") {Inset {JournalSecondaryButton("取消",enabled=!busy,onClick=cancel)}}
    }
    if(confirmReload)AlertDialog(onDismissRequest={confirmReload=false},title={Text("重新载入档案？")},
        text={Text("当前未保存的草稿会移除，已保存的档案和记录不受影响。")},
        confirmButton={TextButton({confirmReload=false;reload()}) {Text("确认重新载入")}},dismissButton={TextButton({confirmReload=false}) {Text("保留草稿")}})
}

@Composable
internal fun PreconceptionProfileSettingsScreen(profile: PreconceptionProfileEntity?,busy: Boolean,
    edit: (String)->Unit,stage: (String,String)->Unit,profiles: ()->Unit,convert: ()->Unit,undo: ()->Unit,
    openLinkedPregnancy: (String)->Unit,linkedPregnancyTitle: String?) {
    if(profile==null){JournalError("备孕档案暂不可用，请返回选择其他档案");return}
    LazyColumn(Modifier.testTag("pre-profile-settings-list"),contentPadding=PaddingValues(bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("profile") {Inset {JournalCard {
            JournalContentHeading(profile.title,preconceptionStageLabel(profile.status))
            JournalKeyValue("开始备孕",displayDate(profile.startDate))
        }}}
        item("edit") {Inset {JournalSecondaryButton("编辑档案",enabled=!busy,onClick={edit(profile.id)})}}
        if(profile.status=="ONGOING")item("pause") {Inset {JournalSecondaryButton("暂停备孕",enabled=!busy,onClick={stage(profile.id,"PAUSED")})}}
        if(profile.status in setOf("ONGOING","PAUSED")) {
            item("end") {Inset {JournalSecondaryButton("结束本次备孕",enabled=!busy,onClick={stage(profile.id,"ENDED")})}}
            item("convert") {Inset {JournalButton("转入孕期",Modifier.testTag("start-conversion"),enabled=!busy,onClick=convert)}}
        }
        if(profile.status in setOf("PAUSED","ENDED"))item("resume") {Inset {JournalButton(if(profile.status=="ENDED")"重新开始本档案" else "恢复备孕",enabled=!busy,onClick={stage(profile.id,"ONGOING")})}}
        if(profile.status=="CONVERTED") {
            item("linked") {Inset {JournalCard(soft=true) {
                Text("已转孕期",style=MaterialTheme.typography.titleMedium)
                Text("备孕记录与资料保留在本档案；本档案提醒已停止。",
                    style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                val linked=profile.convertedPregnancyId
                if(linked!=null)JournalSecondaryButton(linkedPregnancyTitle?.let {"查看关联孕期：$it"} ?: "查看关联孕期",
                    Modifier.testTag("open-linked-pregnancy"),enabled=!busy,onClick={openLinkedPregnancy(linked)})
            }}}
            item("undo") {Inset {JournalSecondaryButton("撤销转孕期关联",Modifier.testTag("start-undo-conversion"),
                enabled=!busy,onClick=undo)}}
        }
        item("profiles") {Inset {RecordRow("管理与切换档案","查看历史与当前选择","ic-user.svg",profiles)}}
    }
}

@Composable
internal fun PreconceptionStageScreen(profile: PreconceptionProfileEntity?,target: String,busy: Boolean,
    confirm: (Long,String,String)->Unit,cancel: ()->Unit) {
    if(profile==null){JournalError("备孕档案暂不可用，请返回选择其他档案");return}
    val revision=rememberSaveable(profile.id,target) {profile.revision}
    val request=rememberSaveable(profile.id,target) {UUID.randomUUID().toString()}
    var date by rememberSaveable(profile.id,target) {mutableStateOf(LocalDate.now().toString())}
    val label=when(target){"PAUSED"->"暂停";"ENDED"->"结束";else->"恢复"}
    val valid=runCatching {LocalDate.parse(date).let {!it.isAfter(LocalDate.now()) && !it.isBefore(LocalDate.parse(profile.startDate))}}.getOrDefault(false)
    LazyColumn(Modifier.testTag("pre-stage-list"),contentPadding=PaddingValues(bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("impact") {Inset {JournalCard {
            Text(if(target=="ONGOING")"历史记录继续保留" else "${label}后保留全部记录",style=MaterialTheme.typography.titleMedium)
            Text(if(target=="ONGOING")"不补发暂停期间的提醒。需要提醒时，请重新选择。" else "本阶段未来提醒将停止，仍可查看、更正和补记。")
        }}}
        item("date") {Inset {DateField("${label}日期",date,{date=it},required=true,maxDate=LocalDate.now(),enabled=!busy)}}
        if(revision!=profile.revision)item("stale") {Inset {JournalError("档案状态已改变，请返回后重新打开")}}
        item("confirm") {Inset {JournalButton("确认$label",Modifier.testTag("confirm-pre-stage"),enabled=!busy && valid && revision==profile.revision,onClick={confirm(revision,date,request)})}}
        item("cancel") {Inset {JournalSecondaryButton("取消",enabled=!busy,onClick=cancel)}}
    }
}

@Composable
internal fun PreconceptionOverviewScreen(profile: PreconceptionProfileEntity,onSettings: ()->Unit,onProfiles: ()->Unit) {
    LazyColumn(Modifier.testTag("preconception-home-list"),contentPadding=PaddingValues(bottom=24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("header") {PageHeader("今天",profile.title)}
        item("profile") {Inset {JournalCard {
            JournalContentHeading(profile.title,preconceptionStageLabel(profile.status))
            JournalKeyValue("开始备孕",displayDate(profile.startDate))
        }}}
        item("settings") {Inset {JournalButton("档案设置",onClick=onSettings)}}
        item("profiles") {Inset {JournalSecondaryButton("我的档案",onClick=onProfiles)}}
    }
}

@Composable
internal fun PreconceptionVisitsOverview(profile: PreconceptionProfileEntity,visits: List<VisitEntity>) {
    val owned=visits.filter {it.pregnancyId==profile.id}
    LazyColumn(Modifier.testTag("preconception-visits-overview"),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("header") {PageHeader("就诊",profile.title)}
        if(owned.isEmpty())item("empty") {Inset {JournalCard {Text("暂无就诊记录")}}}
        items(owned,key={it.id},contentType={"pre-visit"}) {visit->Inset {JournalCard {
            Text(visit.items.ifBlank {"就诊"},style=MaterialTheme.typography.titleMedium)
            JournalKeyValue("日期",displayDate(visit.scheduledDate));Text(visit.hospital)
        }}}
    }
}
