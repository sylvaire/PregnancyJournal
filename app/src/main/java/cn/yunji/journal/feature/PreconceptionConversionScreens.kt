package cn.yunji.journal.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import cn.yunji.journal.core.database.MenstrualPeriodEntity
import cn.yunji.journal.core.database.PreconceptionProfileEntity
import cn.yunji.journal.core.database.PregnancyEntity
import cn.yunji.journal.core.designsystem.*
import java.time.LocalDate
import java.util.UUID

/**
 * 转入孕期确认页：新建或关联目标孕期，末次月经只能从本档案已记录的实际开始中选择。
 * 页面明确说明备孕历史保留、提醒停止、用药方案不默认沿用。
 */
@Composable
internal fun PreconceptionConvertScreen(profile: PreconceptionProfileEntity,pregnancies: List<PregnancyEntity>,
    periods: List<MenstrualPeriodEntity>,busy: Boolean,confirm: (Long,String?,String?,String)->Unit,cancel: ()->Unit) {
    var mode by rememberSaveable(profile.id) {mutableStateOf("CREATE")}
    var target by rememberSaveable(profile.id) {mutableStateOf(pregnancies.firstOrNull {it.deletedAt==null}?.id)}
    var lmp by rememberSaveable(profile.id) {mutableStateOf("")}
    var title by rememberSaveable(profile.id) {mutableStateOf(profile.title+"的孕期")}
    val revision=rememberSaveable(profile.id) {profile.revision}
    val starts=periods.filter {it.deletedAt==null}.map {it.startDate}.distinct().sortedDescending()
    val valid=when(mode) {
        "LINK"->target!=null
        else->title.trim().isNotEmpty() && title.trim().length<=100
    }
    LazyColumn(Modifier.testTag("pre-convert-list"),contentPadding=PaddingValues(bottom=24.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("intro") {Inset {JournalCard {
            Text("转入孕期",style=MaterialTheme.typography.titleMedium)
            Text("备孕记录会保留在原档案；本档案提醒停止；用药方案不默认沿用，需要在目标孕期重新确认。",
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }}}
        item("mode") {Inset {Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            JournalSectionTitle("目标孕期")
            JournalTag(mode=="CREATE",{mode="CREATE"},label={Text("新建孕期档案")},enabled=!busy,modifier=Modifier.testTag("convert-mode-create"))
            JournalTag(mode=="LINK",{mode="LINK"},label={Text("关联已有孕期")},enabled=!busy && pregnancies.any {it.deletedAt==null},
                modifier=Modifier.testTag("convert-mode-link"))
        }}}
        if(mode=="CREATE")item("title") {Inset {JournalField(title,{title=it.take(100)},"孕期档案名称",
            Modifier.testTag("convert-title"),enabled=!busy,isError=title.trim().isEmpty())}}
        else item("target") {Inset {Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            if(pregnancies.none {it.deletedAt==null})Text("没有可关联的孕期档案，请改为新建。",style=MaterialTheme.typography.bodySmall)
            pregnancies.filter {it.deletedAt==null}.forEach {pregnancy->
                JournalTag(target==pregnancy.id,{target=pregnancy.id},label={Text(pregnancy.title)},enabled=!busy,
                    modifier=Modifier.testTag("convert-target-${pregnancy.id}"))
            }
        }}}
        item("lmp") {Inset {Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            JournalSectionTitle("末次月经（选填）")
            Text("只能选择本档案已记录的实际开始日期，不自动推算。",
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            JournalTag(lmp.isEmpty(),{lmp=""},label={Text("不填写")},enabled=!busy,modifier=Modifier.testTag("convert-lmp-none"))
            starts.forEach {start->
                JournalTag(lmp==start,{lmp=start},label={Text(displayDate(start))},enabled=!busy,
                    modifier=Modifier.testTag("convert-lmp-$start"))
            }
        }}}
        item("impact") {Inset {JournalCard(soft=true) {
            Text("确认后",style=MaterialTheme.typography.titleMedium)
            Text("本档案标记为已转孕期，可更正与补记；原备孕记录不移动；目标孕期已有数据不会被覆盖。",
                style=MaterialTheme.typography.bodySmall)
        }}}
        item("confirm") {Inset {JournalButton("确认转入孕期",Modifier.testTag("confirm-convert"),
            enabled=!busy && valid,onClick={confirm(revision,if(mode=="LINK")target else null,lmp.takeIf {it.isNotBlank()},title.trim())})}}
        item("cancel") {Inset {JournalSecondaryButton("取消",Modifier.testTag("cancel-convert"),enabled=!busy,onClick=cancel)}}
    }
}

/** 撤销只解除关联；恢复阶段由用户明确选择，目标孕期与新增记录都保留。 */
@Composable
internal fun PreconceptionUndoConversionScreen(profile: PreconceptionProfileEntity,targetTitle: String?,busy: Boolean,
    confirm: (Long,String,String)->Unit,cancel: ()->Unit) {
    var restore by rememberSaveable(profile.id) {mutableStateOf("ONGOING")}
    var date by rememberSaveable(profile.id) {mutableStateOf(LocalDate.now().toString())}
    val revision=rememberSaveable(profile.id) {profile.revision}
    LazyColumn(Modifier.testTag("pre-undo-conversion-list"),contentPadding=PaddingValues(bottom=24.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item("intro") {Inset {JournalCard {
            Text("撤销转孕期",style=MaterialTheme.typography.titleMedium)
            Text("只解除与本档案的关联并恢复阶段。${targetTitle?.let {"目标孕期「$it」"} ?: "目标孕期"}及其转入后新增的记录都会保留，不会自动结束。",
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }}}
        item("restore") {Inset {Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            JournalSectionTitle("恢复为")
            listOf("ONGOING" to "进行中","PAUSED" to "已暂停","ENDED" to "已结束").forEach {(status,label)->
                JournalTag(restore==status,{restore=status},label={Text(label)},enabled=!busy,
                    modifier=Modifier.testTag("undo-status-$status"))
            }
            Text("提醒不会自动恢复；需要时请在提醒设置中重新打开。",
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }}}
        item("date") {Inset {DateField("撤销日期",date,{date=it},required=true,maxDate=LocalDate.now(),enabled=!busy)}}
        item("confirm") {Inset {JournalButton("确认撤销关联",Modifier.testTag("confirm-undo-conversion"),
            enabled=!busy,onClick={confirm(revision,restore,date)})}}
        item("cancel") {Inset {JournalSecondaryButton("取消",Modifier.testTag("cancel-undo-conversion"),enabled=!busy,onClick=cancel)}}
    }
}

internal fun newConversionRequest()=UUID.randomUUID().toString()