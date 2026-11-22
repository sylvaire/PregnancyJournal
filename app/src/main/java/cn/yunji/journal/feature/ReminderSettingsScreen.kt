package cn.yunji.journal.feature

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import cn.yunji.journal.core.designsystem.*
import cn.yunji.journal.data.BackgroundAssist
import cn.yunji.journal.data.ReminderWorker
import cn.yunji.journal.core.database.CustomReminderEntity
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
internal fun ReminderSettingsScreen(model: JournalViewModel) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var notifications by remember { mutableStateOf(model.notificationsAllowed()) }
    var exact by remember { mutableStateOf(model.exactRemindersAllowed()) }
    var visits by remember { mutableStateOf(model.visitsReminderEnabled()) }
    var medications by remember { mutableStateOf(model.medicationsReminderEnabled()) }
    var batteryOk by remember { mutableStateOf(BackgroundAssist.ignoringBatteryOptimizations(context)) }
    var refresh by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(refresh) {
        val allowed=model.notificationsAllowed()
        if(allowed && !notifications)ReminderWorker.enqueue(context)
        notifications=allowed
        exact=model.exactRemindersAllowed()
        batteryOk=BackgroundAssist.ignoringBatteryOptimizations(context)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        val allowed=model.notificationsAllowed()
        if(allowed && !notifications)ReminderWorker.enqueue(context)
        notifications=allowed
    }
    val scope = rememberCoroutineScope()
    val state by model.state.collectAsState()
    val customReminders by model.customReminders.collectAsState()
    var editingReminder by remember { mutableStateOf<CustomReminderEntity?>(null) }
    var showReminderEditor by remember { mutableStateOf(false) }
    var deletingReminder by remember { mutableStateOf<CustomReminderEntity?>(null) }
    val permissionTarget = remember { BringIntoViewRequester() }
    val visitTarget = remember { BringIntoViewRequester() }
    val medicationTarget = remember { BringIntoViewRequester() }
    val customTarget = remember { BringIntoViewRequester() }
    val scheduleTarget = remember { BringIntoViewRequester() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("reminder-settings"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Inset { RecordRow("通知权限", if (notifications) "已允许" else "未允许", "ic-notification-permission.svg", { scope.launch { permissionTarget.bringIntoView() } }) }
        Inset { RecordRow(if (state.activePreconception!=null) "就诊提醒" else "产检提醒", reminderShortcutStatus(visits, notifications), "ic-calendar-check.svg", { scope.launch { visitTarget.bringIntoView() } }) }
        Inset { RecordRow("用药提醒", reminderShortcutStatus(medications, notifications), "ic-pill.svg", { scope.launch { medicationTarget.bringIntoView() } }) }
        Inset { RecordRow("自定义提醒", "", "ic-bell-plus.svg", { scope.launch { customTarget.bringIntoView() } }) }
        Inset { RecordRow("未来7天提醒", "", "ic-clock.svg", { scope.launch { scheduleTarget.bringIntoView() } }) }
        Inset { Text("详细设置", style = MaterialTheme.typography.titleLarge) }
        Box(Modifier.bringIntoViewRequester(permissionTarget)) {
        Inset { JournalCard {
            JournalSectionTitle("通知权限")
            Text(if (notifications) "已允许显示通知" else "未允许；只能使用应用内待办", modifier = Modifier.testTag("reminder-permission"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!notifications) JournalTextAction("开启通知权限", Modifier.testTag("request-notification"),
                    onClick = { if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS) })
                if (notifications) JournalTextAction("发送测试通知", Modifier.testTag("reminder-test"),
                    onClick = { model.sendTestReminder() })
                JournalTextAction("系统通知设置", onClick = {
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                })
            }
        } }
        }
        Inset { JournalCard {
            JournalSectionTitle("提醒时间")
            Text(if (exact) "可使用精确提醒" else "将使用非精确提醒，系统可能推迟", modifier = Modifier.testTag("reminder-exact"))
            if (!exact && Build.VERSION.SDK_INT >= 31) JournalTextAction("打开精确提醒系统设置", onClick = {
                runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri())) }
            })
        } }
        Inset { JournalCard {
            JournalSectionTitle("后台可靠性")
            Text(
                if (batteryOk) "已允许忽略电池优化；厂商后台限制仍可能影响提醒" else "未加入电池优化白名单；系统省电可能推迟或跳过提醒",
                modifier = Modifier.testTag("reminder-battery"),
            )
            if (!batteryOk) JournalTextAction("允许后台运行", Modifier.testTag("request-battery-ignore"), onClick = {
                runCatching { context.startActivity(BackgroundAssist.ignoreBatteryRequestIntent(context)) }
                    .onFailure { runCatching { context.startActivity(BackgroundAssist.batterySettingsIntent()) } }
            })
            val vendor = remember { BackgroundAssist.plan() }
            if (vendor != null) {
                Text(
                    vendor.hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("reminder-vendor-hint"),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    JournalTextAction("打开自启动设置", Modifier.testTag("open-autostart"), onClick = {
                        if (!BackgroundAssist.openAutostart(context)) BackgroundAssist.openAppDetails(context)
                    })
                    JournalTextAction("应用信息", Modifier.testTag("open-app-details"),
                        onClick = { BackgroundAssist.openAppDetails(context) })
                }
            } else {
                Text("未识别到已知厂商限制；如提醒被延迟，请在系统设置中允许孕迹后台运行。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                JournalTextAction("应用信息", Modifier.testTag("open-app-details"),
                    onClick = { BackgroundAssist.openAppDetails(context) })
            }
        } }
        Box(Modifier.bringIntoViewRequester(visitTarget)) {
        Inset { JournalCard {
            JournalSectionTitle("提醒类型")
            JournalSettingRow(if (state.activePreconception!=null) "就诊提醒" else "产检提醒", visits, { visits = it; model.setReminderTypeEnabled(true, it) },
                switchModifier = Modifier.testTag("reminder-visits"))
            JournalSettingRow("用药提醒", medications, { medications = it; model.setReminderTypeEnabled(null, it) },
                modifier = Modifier.bringIntoViewRequester(medicationTarget), switchModifier = Modifier.testTag("reminder-medications"))
        } }
        }
        Box(Modifier.bringIntoViewRequester(customTarget)) {
        Inset { JournalCard {
            JournalSectionTitle("自定义提醒")
            // Reminders belong to whichever archive is active: pregnancy or preconception, only while ongoing.
            val activeId = state.activeOwnerId?.takeIf {owner->
                state.active?.let {it.id==owner && it.status=="ONGOING" && it.deletedAt==null}==true ||
                    state.activePreconception?.let {it.id==owner && it.status=="ONGOING" && it.deletedAt==null}==true
            }
            val today=LocalDate.now()
            if (activeId == null) Text("请先创建或选择进行中的档案。", style = MaterialTheme.typography.bodySmall)
            else JournalButton("新建提醒", secondary = true, modifier = Modifier.testTag("custom-reminder-add")) {
                editingReminder = null; showReminderEditor = true
            }
            customReminders.filter { it.pregnancyId == activeId }.forEach { row ->
                var showingActions by remember(row.id) { mutableStateOf(false) }
                val repeatText = when(row.repeat) { "DAILY" -> "每天"; "WEEKLY" -> "每周"; else -> "仅一次" }
                Column(Modifier.testTag("custom-reminder-row-${row.id}").padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    JournalContentHeading(row.title,repeatText+(if(!row.enabled) " · 已暂停" else if(row.skipDate==today.toString()) " · 今天已跳过" else ""))
                    JournalKeyValue("提醒时间",displayDateTime(row.startDate,row.localTime))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        JournalTextAction("编辑", Modifier.testTag("custom-reminder-edit-${row.id}"),
                            onClick = { editingReminder = row; showReminderEditor = true })
                        Box {
                            JournalTextAction("更多操作", Modifier.testTag("custom-reminder-more-${row.id}"),
                                onClick = { showingActions = true })
                            DropdownMenu(showingActions, { showingActions = false }) {
                                DropdownMenuItem(text = { Text(if (row.enabled) "暂停" else "恢复") },
                                    modifier = Modifier.testTag("custom-reminder-toggle-${row.id}"), onClick = {
                                        showingActions = false
                                        scope.launch { model.setCustomReminderEnabled(row.id, !row.enabled) }
                                    })
                                if (row.enabled) {
                                    val skippedToday = row.skipDate == today.toString()
                                    val action = if (skippedToday) "unskip" else "skip"
                                    DropdownMenuItem(text = { Text(if (skippedToday) "取消跳过" else "跳过今天") },
                                        modifier = Modifier.testTag("custom-reminder-$action-${row.id}"), onClick = {
                                            showingActions = false
                                            scope.launch {
                                                if (skippedToday) model.clearCustomReminderSkip(row.id)
                                                else model.skipCustomReminderToday(row.id)
                                            }
                                        })
                                }
                                DropdownMenuItem(text = { Text("删除", color = MaterialTheme.colorScheme.error) },
                                    modifier = Modifier.testTag("custom-reminder-delete-${row.id}"), onClick = {
                                        showingActions = false
                                        deletingReminder = row
                                    })
                            }
                        }
                    }
                }
            }
        } }
        }
        Box(Modifier.bringIntoViewRequester(scheduleTarget)) {
        Inset { JournalCard {
            JournalSectionTitle("未来7天提醒")
            JournalButton("刷新未来7天提醒", secondary = true, modifier = Modifier.testTag("reminder-rebuild")) {
                scope.launch { model.rebuildReminders() }
            }
        } }
        }
        Inset { Text("提醒只在本机生成，不上传药名、医院或检查内容。系统省电、强行停止或拒绝权限时可能延迟或不显示；应用内待办始终保留。", style = MaterialTheme.typography.bodySmall) }
    }
    if (showReminderEditor) CustomReminderEditor(editingReminder,
        onDismiss = { showReminderEditor = false },
        onSave = { title,note,date,time,repeat,end ->
            val active = state.active ?: return@CustomReminderEditor
            model.saveCustomReminder(editingReminder?.id,active.id,title,note,date,time,repeat,end)
            showReminderEditor = false
        })
    deletingReminder?.let { row ->
        AlertDialog(onDismissRequest = { deletingReminder = null }, title = { Text("删除提醒？") },
            text = { Text("“${row.title}”将被删除，之后不会再通知。") },
            confirmButton = { TextButton(onClick = { model.deleteCustomReminder(row.id); deletingReminder = null },Modifier.testTag("custom-reminder-confirm-delete")) { Text("删除") } },
            dismissButton = { TextButton(onClick = { deletingReminder = null }) { Text("取消") } })
    }
}

private fun reminderShortcutStatus(enabled: Boolean, notifications: Boolean): String = when {
    !enabled -> "已关闭"
    !notifications -> "待开启通知权限"
    else -> "已开启"
}

@Composable
private fun CustomReminderEditor(row: CustomReminderEntity?, onDismiss: () -> Unit,
    onSave: (String,String,String,String,String,String?) -> Unit) {
    val context = LocalContext.current
    val pickerContext = chinesePickerContext()
    val focusManager = LocalFocusManager.current
    val initial = remember { java.time.LocalDateTime.now().plusHours(1) }
    var title by remember(row?.id) { mutableStateOf(row?.title.orEmpty()) }
    var note by remember(row?.id) { mutableStateOf(row?.note.orEmpty()) }
    var date by remember(row?.id) { mutableStateOf(row?.startDate ?: initial.toLocalDate().toString()) }
    var time by remember(row?.id) { mutableStateOf(row?.localTime ?: initial.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))) }
    var showTimePicker by remember(row?.id) { mutableStateOf(false) }
    if (showTimePicker) {
        val selected = remember { runCatching { LocalTime.parse(time) }.getOrDefault(LocalTime.now()) }
        JournalTimePicker(selected, onDismiss = { showTimePicker = false }) { hour, minute ->
            time = LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern("HH:mm"))
        }
    }
    var repeat by remember(row?.id) { mutableStateOf(row?.repeat ?: "NONE") }
    var end by remember(row?.id) { mutableStateOf(row?.endDate) }
    var error by remember(row?.id) { mutableStateOf<String?>(null) }
    fun pickDate(current: String?, accept: (String)->Unit) {
        val initial = runCatching { LocalDate.parse(current) }.getOrDefault(LocalDate.now())
        android.app.DatePickerDialog(pickerContext,{ _,year,month,day -> accept(LocalDate.of(year,month+1,day).toString()) },
            initial.year,initial.monthValue-1,initial.dayOfMonth).show()
    }
    fun save() {
            error=when {
                title.isBlank()->"请输入提醒标题"
                runCatching {LocalDate.parse(date);LocalTime.parse(time)}.isFailure->"日期或时间无效"
                end!=null && runCatching {LocalDate.parse(end).isBefore(LocalDate.parse(date))}.getOrDefault(true)->"结束日期不能早于开始日期"
                repeat=="NONE" && runCatching {cn.yunji.journal.domain.MedicationSchedule.resolve(LocalDate.parse(date),LocalTime.parse(time),java.time.ZoneId.systemDefault()).toEpochMilli()<=System.currentTimeMillis()}.getOrDefault(true)->"单次提醒时间必须在未来"
                else->null
            }
            if(error==null)onSave(title,note,date,time,repeat,if(repeat=="NONE")null else end)
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        val dark = isSystemInDarkTheme()
        DisposableEffect(view, dark) {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                window.setDimAmount(0f)
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            onDispose { }
        }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                JournalFullScreenHeader(
                    title = if (row == null) "新建自定义提醒" else "编辑自定义提醒",
                    subtitle = "返回提醒设置 · 内容仅保存在本机",
                    onBack = onDismiss,
                )
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    JournalField(title, { title = it.take(100) }, "提醒标题",
                        modifier = Modifier.testTag("custom-reminder-title"))
                    JournalField(note, { note = it.take(1000) }, "备注（选填）", singleLine = false, minLines = 2,
                        maxLines = 3, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(onClick = { focusManager.clearFocus(); pickDate(date) { date = it } },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                        Column(Modifier.fillMaxWidth()) {
                            Text("提醒日期", style = MaterialTheme.typography.bodySmall)
                            Text(displayDate(date), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    OutlinedButton(onClick = {
                        focusManager.clearFocus()
                        showTimePicker = true
                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                        Column(Modifier.fillMaxWidth()) {
                            Text("提醒时间", style = MaterialTheme.typography.bodySmall)
                            Text(time, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    Text("重复规则", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("NONE" to "一次", "DAILY" to "每天", "WEEKLY" to "每周").forEach { (value, label) ->
                            JournalTag(repeat == value, { repeat = value }, label = { Text(label) },
                                modifier = Modifier.testTag("custom-reminder-repeat-$value"))
                        }
                    }
                    if (repeat != "NONE") FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        JournalTextAction(if (end == null) "设置结束日期" else "结束 ${end?.let(::displayDate)}",
                            onClick = { focusManager.clearFocus(); pickDate(end) { end = it } })
                        if (end != null) JournalTextAction("不限期", onClick = { end = null })
                    }
                    Text("提醒预览", style = MaterialTheme.typography.titleMedium)
                    RecordRow("${when (repeat) { "DAILY" -> "每天"; "WEEKLY" -> "每周"; else -> displayDate(date) }} $time",
                        "通知默认隐藏私人信息", "ic-bell.svg")
                    error?.let { JournalError(it) }
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    JournalButton("保存提醒", modifier = Modifier.testTag("custom-reminder-save"), onClick = ::save)
                    JournalTextAction("返回提醒设置", Modifier.fillMaxWidth(), onClick = onDismiss)
                }
            }
        }
    }
}
