@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package cn.yunji.journal.feature

import androidx.activity.BackEventCompat
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.*
import androidx.navigation3.ui.NavDisplay
import cn.yunji.journal.core.designsystem.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlinx.serialization.Serializable

@Serializable data object TodayRoute : NavKey
@Serializable data object VisitsRoute : NavKey
@Serializable data object ProfilesRoute : NavKey
@Serializable data object RecordsRoute : NavKey
@Serializable data class TimelineRoute(val type: String = "") : NavKey
@Serializable data class TimelineSourceRoute(val pregnancyId: String,val type: String,val id: String) : NavKey
@Serializable data class JournalEntryEditorRoute(val pregnancyId: String,val id: String? = null) : NavKey
@Serializable data object CareProfilesRoute : NavKey
@Serializable data class PreconceptionProfileEditorRoute(val id: String?=null): NavKey
@Serializable data class PreconceptionProfileSettingsRoute(val id: String): NavKey
@Serializable data class PreconceptionStageRoute(val id: String,val target: String): NavKey
@Serializable data class PreconceptionPeriodEditorRoute(val id: String?=null): NavKey
@Serializable data class PreconceptionObservationEditorRoute(val id: String?=null,val date: String?=null): NavKey
@Serializable data class PreconceptionLhTestEditorRoute(val id: String?=null): NavKey
@Serializable data class PreconceptionTemperatureEditorRoute(val id: String?=null): NavKey
@Serializable data object PreconceptionTemperatureHistoryRoute : NavKey
@Serializable data object PreconceptionCalendarRoute : NavKey
@Serializable data class PreconceptionVisitDetailRoute(val id: String) : NavKey
@Serializable data class PreconceptionConvertRoute(val id: String) : NavKey
@Serializable data class PreconceptionUndoConversionRoute(val id: String) : NavKey
@Serializable data class PreconceptionIntimateEditorRoute(val id: String?=null): NavKey
@Serializable data class PreconceptionPregnancyTestEditorRoute(val id: String?=null): NavKey
@Serializable data object PregnancyManagerRoute : NavKey
@Serializable data object TrashRoute : NavKey
@Serializable data object MedicationsRoute : NavKey
@Serializable data object DrugCatalogRoute : NavKey
@Serializable data class DrugEditorRoute(val pregnancyId: String,val id: String?=null): NavKey
@Serializable data class DrugPhotosRoute(val id: String): NavKey
@Serializable data object ReminderSettingsRoute : NavKey
@Serializable data object CloudConnectionRoute : NavKey
@Serializable data object RecoveryRoute : NavKey
@Serializable data object ExportRoute : NavKey
@Serializable data class MedicationEditorRoute(val pregnancyId: String, val id: String? = null) : NavKey
@Serializable data class MedicationHistoryRoute(val id: String,val versionId: String?=null) : NavKey
@Serializable data object IntakesRoute : NavKey
@Serializable data object MeasurementsRoute : NavKey
@Serializable data class MeasurementEditorRoute(val pregnancyId: String, val id: String? = null) : NavKey
@Serializable data class IntakeEditorRoute(val pregnancyId: String, val occurrenceId: String? = null, val recordId: String? = null, val status: String = "TAKEN", val date: String? = null) : NavKey
@Serializable data class PregnancyHistoryRoute(val id: String) : NavKey
@Serializable data class PregnancyEditorRoute(val id: String? = null) : NavKey
@Serializable data class VisitEditorRoute(val pregnancyId: String, val id: String? = null) : NavKey
@Serializable data class VisitDetailRoute(val id: String) : NavKey
@Serializable data class VisitDocumentsRoute(val id: String) : NavKey
@Serializable data class VisitRecordRoute(val pregnancyId: String, val id: String) : NavKey

internal fun isRoot(key: Any?) = key == TodayRoute || key == VisitsRoute || key == ProfilesRoute || key == RecordsRoute

private fun rootTabId(key: Any?): String = when (key) {
    VisitsRoute -> "VISITS"
    RecordsRoute -> "RECORDS"
    ProfilesRoute -> "PROFILES"
    else -> "TODAY"
}

private fun rootTabKey(id: String): NavKey = when (id) {
    "VISITS" -> VisitsRoute
    "RECORDS" -> RecordsRoute
    "PROFILES" -> ProfilesRoute
    else -> TodayRoute
}

private const val PageSlideDurationMillis = 270

@Composable
fun JournalApp(model: JournalViewModel,externalStack: NavBackStack<NavKey>?=null,onSecurity: (()->Unit)?=null) {
    val state by model.state.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    var deletingRoot by remember { mutableStateOf<Pair<String, String>?>(null) }
    val stack = externalStack ?: rememberNavBackStack(TodayRoute)
    var activeTabId by rememberSaveable { mutableStateOf(rootTabId(stack.firstOrNull())) }
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }
    // Root tabs retain their own list/calendar state even when replaced in the back stack.
    val tabsState = rememberSaveableStateHolder()
    val snackbar = remember { SnackbarHostState() }
    var conversionNotice by remember { mutableStateOf<String?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val navigationGate=remember {NavigationTapGate()}
    fun acceptNavigation(action: Any): Boolean {
        if(!navigationGate.accept(action))return false
        keyboard?.hide()
        return true
    }
    val navigationScope = rememberCoroutineScope()
    var preparing by remember { mutableStateOf(false) }
    fun push(key: NavKey) {
        if (busy || preparing || stack.lastOrNull() == key || !acceptNavigation("push" to key)) return
        // A notice from the previous screen must not cover actions in a newly opened editor.
        snackbar.currentSnackbarData?.dismiss()
        preparing = true
        navigationScope.launch {
            try {
                val prepared = when (key) {
                    is DrugEditorRoute -> {model.editDrug(key.pregnancyId,key.id).join();model.hasDrugEditor(key.pregnancyId,key.id)}
                    is JournalEntryEditorRoute -> {model.editJournalEntry(key.pregnancyId,key.id).join();model.hasJournalEntryEditor(key.pregnancyId,key.id)}
                    is MeasurementEditorRoute -> { model.editMeasurement(key.pregnancyId,key.id).join(); model.hasMeasurementEditor(key.pregnancyId,key.id) }
                    is IntakeEditorRoute -> { model.editIntake(key.pregnancyId, key.occurrenceId, key.recordId, key.status, key.date).join(); model.hasIntakeEditor(key.pregnancyId, key.occurrenceId, key.recordId) }
                    is MedicationEditorRoute -> { model.editMedication(key.id, key.pregnancyId).join(); model.hasMedicationEditor(key.id, key.pregnancyId) }
                    is PreconceptionProfileEditorRoute -> {model.editPreconceptionProfile(key.id).join();model.hasPreconceptionProfileEditor(key.id)}
                    is PreconceptionPeriodEditorRoute -> {model.editPeriod(key.id).join();model.hasPeriodEditor(key.id)}
                    is PreconceptionObservationEditorRoute -> {model.editObservation(key.id,key.date).join();model.hasObservationEditor(key.id)}
                    is PreconceptionLhTestEditorRoute -> {model.editLhTest(key.id).join();model.hasLhTestEditor(key.id)}
                    is PreconceptionTemperatureEditorRoute -> {model.editTemperature(key.id).join();model.hasTemperatureEditor(key.id)}
                    is PreconceptionIntimateEditorRoute -> {model.editIntimate(key.id).join();model.hasIntimateEditor(key.id)}
                    is PreconceptionPregnancyTestEditorRoute -> {model.editPregnancyTest(key.id).join();model.hasPregnancyTestEditor(key.id)}
                    is PregnancyEditorRoute -> { model.editPregnancy(key.id).join(); model.hasPregnancyEditor(key.id) }
                    is VisitEditorRoute -> { model.editVisit(key.id, key.pregnancyId).join(); model.hasVisitEditor(key.id, key.pregnancyId) }
                    is VisitRecordRoute -> { model.editVisit(key.id, key.pregnancyId, actual = true).join(); model.hasVisitEditor(key.id, key.pregnancyId, actual = true) }
                    else -> true
                }
                if (prepared) {
                    conversionNotice = null
                    stack.add(key)
                }
            } finally { preparing = false }
        }
    }
    fun pop(force: Boolean = false) {
        if (stack.size > 1 && (force || !busy && !preparing && acceptNavigation("back"))) {
            model.flushDraft()
            stack.removeAt(stack.lastIndex)
        }
    }
    fun switchTab(key: NavKey) {
        val targetId = rootTabId(key)
        if (busy || preparing || (stack.size == 1 && activeTabId == targetId) || !acceptNavigation("tab" to key)) return
        conversionNotice = null
        activeTabId = targetId
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
    }
    // One record-kind router shared by the preconception home and records pages.
    val addPreRecord: (String)->Unit = {kind->when(kind) {
        PRE_RECORD_PERIOD->push(PreconceptionPeriodEditorRoute())
        PRE_RECORD_OBSERVATION->push(PreconceptionObservationEditorRoute())
        PRE_RECORD_LH->push(PreconceptionLhTestEditorRoute())
        PRE_RECORD_TEMPERATURE->push(PreconceptionTemperatureEditorRoute())
        PRE_RECORD_INTIMATE->push(PreconceptionIntimateEditorRoute())
        PRE_RECORD_PREGNANCY_TEST->push(PreconceptionPregnancyTestEditorRoute())
        else->Unit }}
    val editPreRecord: (String,String)->Unit = {kind,id->when(kind) {
        PRE_RECORD_PERIOD->push(PreconceptionPeriodEditorRoute(id))
        PRE_RECORD_OBSERVATION->push(PreconceptionObservationEditorRoute(id))
        PRE_RECORD_LH->push(PreconceptionLhTestEditorRoute(id))
        PRE_RECORD_TEMPERATURE->push(PreconceptionTemperatureEditorRoute(id))
        PRE_RECORD_INTIMATE->push(PreconceptionIntimateEditorRoute(id))
        PRE_RECORD_PREGNANCY_TEST->push(PreconceptionPregnancyTestEditorRoute(id))
        else->Unit }}

    val lifecycle = LocalLifecycleOwner.current
    DisposableEffect(lifecycle, model) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) model.flushDraft() }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(model) {
        model.events.collect { event ->
            when (event) {
                JournalEvent.Saved -> { pop(force = true); launch { snackbar.showSnackbar("已保存到本机") } }
                is JournalEvent.Deleted -> { pop(force = true); launch { snackbar.showSnackbar(event.message) } }
                is JournalEvent.FollowUpScheduled -> { pop(force = true); launch { snackbar.showSnackbar(event.message) } }
                is JournalEvent.Converted -> {
                    snackbar.currentSnackbarData?.dismiss()
                    conversionNotice = event.message
                    activeTabId = "TODAY"
                    while (stack.size > 1) stack.removeAt(stack.lastIndex)
                }
                is JournalEvent.ConversionUndone -> { pop(force = true); launch { snackbar.showSnackbar(event.message) } }
                is JournalEvent.Error -> launch { snackbar.showSnackbar(event.message) }
                is JournalEvent.Notice -> launch { snackbar.showSnackbar(event.message) }
                is JournalEvent.RootRemoved -> {
                    snackbar.currentSnackbarData?.dismiss()
                    if (event.kind == "VISIT" && stack.lastOrNull() == VisitDetailRoute(event.rootId)) pop(force = true)
                    launch {
                        if (snackbar.showSnackbar("已移入全局回收站", actionLabel = "撤销", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) model.restoreBatch(event.batch)
                    }
                }
                is JournalEvent.DocumentRemoved -> { snackbar.currentSnackbarData?.dismiss(); launch {
                    val result = snackbar.showSnackbar(event.message, actionLabel = if (event.id != null) "撤销" else null,
                        duration = SnackbarDuration.Long)
                    if (result == SnackbarResult.ActionPerformed && event.id != null) model.restoreDocument(event.id)
                } }
            }
        }
    }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val activeTab = rootTabKey(activeTabId)
    @Composable fun RootTabShell() {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                Column(Modifier.onSizeChanged { bottomBarHeightPx = it.height }) {
                    JournalDivider()
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        val preconception = state.activePreconception != null
                        listOf(
                            Triple(TodayRoute, "今天", "acf3f.svg"),
                            Triple(VisitsRoute, if (preconception) "就诊" else "产检", "da483.svg"),
                            Triple(RecordsRoute, "记录", "cdc29.svg"),
                            Triple(ProfilesRoute, "我的", "d9f3c.svg"),
                        ).forEach { (key, label, icon) ->
                            NavigationBarItem(
                                selected = activeTab == key,
                                onClick = { switchTab(key) },
                                icon = { DesignIcon(icon, tint = LocalContentColor.current) },
                                label = { Text(label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                }
            },
        ) { padding ->
            AnimatedContent(
                targetState = activeTab,
                modifier = Modifier.fillMaxSize().padding(padding),
                transitionSpec = {
                    fadeIn(tween(160, easing = JournalEnterEasing)) togetherWith
                        fadeOut(tween(120, easing = FastOutSlowInEasing))
                },
                label = "rootTabContent",
            ) { tab ->
                Box(Modifier.fillMaxSize().testTag(tab.toString())) {
                    when (tab) {
                        TodayRoute -> tabsState.SaveableStateProvider("today:" + state.activeOwnerId) {
                            if (state.activePreconception != null) {
                                val records by model.preconceptionRecords.collectAsStateWithLifecycle()
                                PreconceptionHomeScreen(state.activePreconception!!, records, state.visits, rememberHomeDate(), busy,
                                    addPreRecord, editPreRecord, { switchTab(RecordsRoute) }, { push(PreconceptionCalendarRoute) }, { switchTab(VisitsRoute) },
                                    { push(PreconceptionProfileSettingsRoute(state.activePreconception!!.id)) }, { push(CareProfilesRoute) })
                            } else if (!state.activePreconceptionId.isNullOrBlank()) {
                                if (busy) JournalLoading() else Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    JournalError("当前档案暂不可用，请选择其他档案")
                                    JournalButton("我的档案", onClick = { push(CareProfilesRoute) })
                                }
                            } else if (state.active == null) WelcomeScreen(onCreate = { push(PregnancyEditorRoute()) }, onPreconception = { push(PreconceptionProfileEditorRoute()) }, onRestore = { push(RecoveryRoute) })
                            else HomeScreen(state, { push(PregnancyManagerRoute) }, { push(VisitEditorRoute(state.active!!.id)) }, { push(VisitDetailRoute(it)) }, model,
                                onIntakes = { push(IntakesRoute) }, onVisits = { switchTab(VisitsRoute) }, onDocuments = { push(TimelineRoute("DOCUMENT")) },
                                onMeasurements = { push(MeasurementsRoute) }, onJournal = { push(JournalEntryEditorRoute(state.active!!.id)) },
                                onDocument = { push(TimelineSourceRoute(state.active!!.id, "DOCUMENT", it)) }, onBackup = { push(CloudConnectionRoute) },
                                onEditPregnancy = { push(PregnancyEditorRoute(state.active!!.id)) },
                                onRecords = { push(TimelineRoute()) }, conversionNotice = conversionNotice)
                        }
                        VisitsRoute -> tabsState.SaveableStateProvider("visits:" + state.activeOwnerId) {
                            if (state.activePreconception != null) {
                                val profile = state.activePreconception!!
                                PreconceptionVisitsScreen(profile, state.visits, busy,
                                    { push(VisitEditorRoute(profile.id)) }, { push(PreconceptionVisitDetailRoute(it)) })
                            } else VisitsScreen(state, { state.active?.let { push(VisitEditorRoute(it.id)) } }, { push(VisitDetailRoute(it)) })
                        }
                        RecordsRoute -> tabsState.SaveableStateProvider("records:" + state.activeOwnerId) {
                            if (state.activePreconception != null) {
                                val records by model.preconceptionRecords.collectAsStateWithLifecycle()
                                PreconceptionRecordsScreen(state.activePreconception!!, records, busy, addPreRecord, editPreRecord,
                                    { push(PreconceptionTemperatureHistoryRoute) },
                                    { push(PreconceptionProfileSettingsRoute(state.activePreconception!!.id)) })
                            } else RecordsHub(state.active?.title, state.active != null, { push(TimelineRoute()) }, { push(TimelineRoute("JOURNAL")) },
                                { push(MedicationsRoute) }, { push(IntakesRoute) }, { push(MeasurementsRoute) }, { push(TimelineRoute("DOCUMENT")) },
                                { state.active?.let { push(JournalEntryEditorRoute(it.id)) } })
                        }
                        ProfilesRoute -> tabsState.SaveableStateProvider("profiles") {
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("profiles-root-list"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                PageHeader("我的", "")
                                Inset { JournalSectionTitle("档案与记录") }
                                Inset { RecordRow("我的档案", "", "d9f3c.svg") { push(CareProfilesRoute) } }
                                Inset { RecordRow("用药方案", "", "ic-pill.svg") { push(MedicationsRoute) } }
                                Inset { RecordRow("服药记录", "", "ic-pill-check.svg") { push(IntakesRoute) } }
                                Inset { RecordRow("健康指标", "", "ic-activity.svg") { push(MeasurementsRoute) } }
                                Inset { JournalSectionTitle("数据保护") }
                                Inset { RecordRow("全局回收站", "", "ic-trash.svg") { push(TrashRoute) } }
                                if (onSecurity != null) Inset { RecordRow("安全设置", "应用锁、严格模式与立即锁定", "ic-shield.svg", onSecurity) }
                                Inset { RecordRow("云盘连接", "", "ic-cloud.svg") { push(CloudConnectionRoute) } }
                                Inset { RecordRow("本地备份", "加密备份与恢复密钥", "ic-backup.svg") { push(RecoveryRoute) } }
                                Inset { RecordRow("导出资料", "数据包与就诊摘要 PDF", "ic-export.svg") { push(ExportRoute) } }
                                Inset { JournalSectionTitle("偏好与提醒") }
                                Inset { RecordRow("提醒设置", "", "ic-bell.svg") { push(ReminderSettingsRoute) } }
                                Inset { AppUpdateEntry() }
                                Spacer(Modifier.height(12.dp))
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black).clipToBounds()) {
        if (state.loading || state.error != null) Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                if (state.error != null) Box(Modifier.padding(24.dp)) { JournalError(state.error!!) } else JournalLoading()
            }
        } else NavDisplay(
            backStack = stack, modifier = Modifier.fillMaxSize(), onBack = { pop() }, sizeTransform = null,
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
            transitionSpec = {
                if (initialState.metadata["root"] == true && targetState.metadata["root"] == true)
                    fadeIn(tween(160)) togetherWith fadeOut(tween(120))
                else (slideInHorizontally(tween(PageSlideDurationMillis, easing = FastOutSlowInEasing)) { it * direction } togetherWith
                    (slideOutHorizontally(tween(PageSlideDurationMillis, easing = FastOutSlowInEasing)) { -it * direction / 4 } +
                        fadeOut(tween(PageSlideDurationMillis, easing = FastOutSlowInEasing), targetAlpha = 0.88f)))
                    .apply { targetContentZIndex = 1f }
            },
            popTransitionSpec = {
                ((slideInHorizontally(tween(PageSlideDurationMillis, easing = FastOutSlowInEasing)) { -it * direction / 4 } +
                    fadeIn(tween(PageSlideDurationMillis, easing = FastOutSlowInEasing), initialAlpha = 0.88f)) togetherWith
                    slideOutHorizontally(tween(PageSlideDurationMillis, easing = FastOutSlowInEasing)) { it * direction }).apply { targetContentZIndex = -1f }
            },
            predictivePopTransitionSpec = { edge ->
                val sign = if (edge == BackEventCompat.EDGE_RIGHT) -1 else 1
                ((slideInHorizontally(tween(PageSlideDurationMillis, easing = FastOutSlowInEasing)) { -it * sign / 4 } +
                    fadeIn(tween(PageSlideDurationMillis, easing = FastOutSlowInEasing), initialAlpha = 0.88f)) togetherWith
                    slideOutHorizontally(tween(PageSlideDurationMillis, easing = FastOutSlowInEasing)) { it * sign }).apply { targetContentZIndex = -1f }
            },
            entryProvider = entryProvider {
                entry<TodayRoute>(metadata = mapOf("root" to true)) { RootTabShell() }
                entry<VisitsRoute>(metadata = mapOf("root" to true)) { RootTabShell() }
                entry<ProfilesRoute>(metadata = mapOf("root" to true)) { RootTabShell() }
                entry<RecordsRoute>(metadata = mapOf("root" to true)) { RootTabShell() }
                entry<TimelineRoute> { route ->
                    val pregnancy = state.active
                    if (route.type == "DOCUMENT") {
                        // 方案 A：资料类型不再进入 Timeline 筛选；「全部资料」改为独立资料列表页。
                        JournalPage(title = "全部资料", back = { pop() }) {
                            AllDocumentsScreen(pregnancy?.id, model) { id ->
                                pregnancy?.let { push(TimelineSourceRoute(it.id, "DOCUMENT", id)) }
                            }
                        }
                    } else {
                        val title = if (route.type == "JOURNAL") "日常记录" else "孕期时间线"
                        JournalPage(title = title, back = { pop() }) {
                            key(pregnancy?.id) {
                                TimelineScreen(pregnancy, route.type, model,
                                    { pregnancy?.let { push(JournalEntryEditorRoute(it.id)) } }) { event ->
                                    pregnancy?.let { p ->
                                        when (event.type) {
                                            "VISIT" -> push(VisitDetailRoute(event.id))
                                            "PLAN" -> push(MedicationHistoryRoute(requireNotNull(event.parentId), event.id))
                                            else -> push(TimelineSourceRoute(p.id, event.type, event.id))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                entry<TimelineSourceRoute> { source ->
                    JournalPage(title="原始记录",back={pop()}) {
                        TimelineSourceScreen(source.pregnancyId,source.type,source.id,model) {
                            when(source.type) {
                                "JOURNAL" -> push(JournalEntryEditorRoute(source.pregnancyId,source.id))
                                "MEASUREMENT" -> push(MeasurementEditorRoute(source.pregnancyId,source.id))
                                "INTAKE" -> push(IntakeEditorRoute(source.pregnancyId,recordId=source.id))
                            }
                        }
                    }
                }
                entry<JournalEntryEditorRoute> { route ->
                    LaunchedEffect(route) {if(!model.hasJournalEntryEditor(route.pregnancyId,route.id))model.editJournalEntry(route.pregnancyId,route.id)}
                    val form by model.journalEntryForm.collectAsStateWithLifecycle()
                    val ready by model.formReady.collectAsStateWithLifecycle()
                    JournalPage(title=if(route.id==null)"写日常记录" else "修改日常记录",back={pop()}) {
                        if(ready) JournalEntryEditorScreen(form,model,busy) else JournalLoading(text = "正在准备…")
                    }
                }
                entry<CareProfilesRoute> {
                    JournalPage(title="我的档案",back={pop()}) {
                        CareProfilesScreen(state,busy,{push(PreconceptionProfileEditorRoute())},{push(PregnancyEditorRoute())},
                            {push(PreconceptionProfileSettingsRoute(it))},model::selectPreconception,model::select,{push(PregnancyManagerRoute)})
                    }
                }
                entry<PreconceptionProfileEditorRoute> {route->
                    LaunchedEffect(route) {if(!model.hasPreconceptionProfileEditor(route.id))model.editPreconceptionProfile(route.id)}
                    val form by model.preconceptionProfileForm.collectAsStateWithLifecycle()
                    val ready by model.formReady.collectAsStateWithLifecycle()
                    JournalPage(title=if(route.id==null)"创建备孕档案" else "编辑备孕档案",back={pop()}) {
                        if(ready && model.hasPreconceptionProfileEditor(route.id))PreconceptionProfileEditorScreen(form,busy,
                            model::updatePreconceptionProfile,model::savePreconceptionProfile,{pop()},model::reloadPreconceptionProfile)
                        else JournalLoading(text="正在准备…")
                    }
                }
                entry<PreconceptionProfileSettingsRoute> {route->
                    JournalPage(title="档案设置",back={pop()}) {
                        val profile=state.preconceptions.firstOrNull {it.id==route.id}
                        PreconceptionProfileSettingsScreen(profile,busy,
                            {push(PreconceptionProfileEditorRoute(it))},{id,target->push(PreconceptionStageRoute(id,target))},{push(CareProfilesRoute)},
                            {push(PreconceptionConvertRoute(route.id))},{push(PreconceptionUndoConversionRoute(route.id))},
                            { linked -> model.select(linked); activeTabId = "TODAY"; while (stack.size > 1) stack.removeAt(stack.lastIndex) },
                            profile?.convertedPregnancyId?.let {id->state.pregnancies.firstOrNull {it.id==id}?.title})
                    }
                }
                entry<PreconceptionConvertRoute> {route->
                    JournalPage(title="转入孕期",back={pop()}) {
                        val profile=state.preconceptions.firstOrNull {it.id==route.id}
                        val records by model.preconceptionRecords.collectAsStateWithLifecycle()
                        if(profile==null)JournalError("备孕档案暂不可用，请返回选择其他档案")
                        else PreconceptionConvertScreen(profile,state.pregnancies,records.periods,busy,
                            {revision,target,lmp,title->model.convertPreconception(route.id,revision,target,lmp,title,LocalDate.now().toString())},
                            {pop()})
                    }
                }
                entry<PreconceptionUndoConversionRoute> {route->
                    JournalPage(title="撤销转孕期关联",back={pop()}) {
                        val profile=state.preconceptions.firstOrNull {it.id==route.id}
                        val linkedTitle=profile?.convertedPregnancyId?.let {id->state.pregnancies.firstOrNull {it.id==id}?.title}
                        if(profile==null)JournalError("备孕档案暂不可用，请返回选择其他档案")
                        else PreconceptionUndoConversionScreen(profile,linkedTitle,busy,
                            {revision,status,date->model.undoPreconceptionConversion(route.id,revision,status,date)},
                            {pop()})
                    }
                }
                entry<PreconceptionStageRoute> {route->
                    JournalPage(title=when(route.target){"PAUSED"->"暂停备孕";"ENDED"->"结束本次备孕";else->"恢复备孕"},back={pop()}) {
                        PreconceptionStageScreen(state.preconceptions.firstOrNull {it.id==route.id},route.target,busy,
                            {revision,date,request->model.changePreconceptionStatus(route.id,revision,route.target,date,request)},{pop()})
                    }
                }
                entry<PreconceptionPeriodEditorRoute> {route->
                    LaunchedEffect(route) {if(!model.hasPeriodEditor(route.id))model.editPeriod(route.id)}
                    val form by model.periodForm.collectAsStateWithLifecycle()
                    val ready by model.formReady.collectAsStateWithLifecycle()
                    JournalPage(title=if(route.id==null)"记录月经" else "更正月经记录",back={pop()}) {
                        if(ready && model.hasPeriodEditor(route.id))MenstrualPeriodEditorScreen(form,busy,
                        model::updatePeriod,model::savePeriod,{pop()},form.id,form.expectedRevision,{revision->model.deletePreconceptionRecord(PRE_RECORD_PERIOD,requireNotNull(form.id),revision)},attach={form.id?.let {id->PreconceptionAttachmentSection(PRE_RECORD_PERIOD,id,model,busy)}})
                        else JournalLoading(text="正在准备…")
                    }
                }
                entry<PreconceptionObservationEditorRoute> {route->
                    LaunchedEffect(route) {if(!model.hasObservationEditor(route.id))model.editObservation(route.id,route.date)}
                    val form by model.observationForm.collectAsStateWithLifecycle()
                    val ready by model.formReady.collectAsStateWithLifecycle()
                    JournalPage(title="日常观察",back={pop()}) {
                        if(ready && model.hasObservationEditor(route.id))DailyObservationEditorScreen(form,busy,
                        model::updateObservation,model::saveObservation,{pop()},form.id,form.expectedRevision,{revision->model.deletePreconceptionRecord(PRE_RECORD_OBSERVATION,requireNotNull(form.id),revision)},attach={form.id?.let {id->PreconceptionAttachmentSection(PRE_RECORD_OBSERVATION,id,model,busy)}})
                        else JournalLoading(text="正在准备…")
                    }
                }
                entry<PreconceptionLhTestEditorRoute> {route->
                    LaunchedEffect(route) {if(!model.hasLhTestEditor(route.id))model.editLhTest(route.id)}
                    val form by model.lhTestForm.collectAsStateWithLifecycle()
                    val ready by model.formReady.collectAsStateWithLifecycle()
                    JournalPage(title=if(route.id==null)"记录排卵试纸" else "更正排卵试纸",back={pop()}) {
                        if(ready && model.hasLhTestEditor(route.id))LhTestEditorScreen(form,busy,
                        model::updateLhTest,model::saveLhTest,{pop()},form.id,form.expectedRevision,{revision->model.deletePreconceptionRecord(PRE_RECORD_LH,requireNotNull(form.id),revision)},attach={form.id?.let {id->PreconceptionAttachmentSection(PRE_RECORD_LH,id,model,busy)}})
                        else JournalLoading(text="正在准备…")
                    }
                }
                entry<PreconceptionTemperatureEditorRoute> {route->
                    LaunchedEffect(route) {if(!model.hasTemperatureEditor(route.id))model.editTemperature(route.id)}
                    val form by model.temperatureForm.collectAsStateWithLifecycle()
                    val ready by model.formReady.collectAsStateWithLifecycle()
                    JournalPage(title=if(route.id==null)"记录基础体温" else "更正基础体温",back={pop()}) {
                        if(ready && model.hasTemperatureEditor(route.id))TemperatureEditorScreen(form,busy,
                        model::updateTemperature,model::saveTemperature,{pop()},form.id,form.expectedRevision,{revision->model.deletePreconceptionRecord(PRE_RECORD_TEMPERATURE,requireNotNull(form.id),revision)},attach={form.id?.let {id->PreconceptionAttachmentSection(PRE_RECORD_TEMPERATURE,id,model,busy)}})
                        else JournalLoading(text="正在准备…")
                    }
                }
                entry<PreconceptionVisitDetailRoute> {route->
                    JournalPage(title="就诊详情",back={pop()}) {
                        val visit=state.visits.firstOrNull {it.id==route.id}
                        PreconceptionVisitDetailScreen(visit,busy,
                            {visit?.let {push(VisitEditorRoute(it.pregnancyId,it.id))}},
                            {visit?.let {push(VisitRecordRoute(it.pregnancyId,it.id))}},
                            {push(VisitDocumentsRoute(route.id))},
                            {cancelled->model.cancelVisit(route.id,cancelled)},
                            {date,items,hospital->
                                val owner=visit?.pregnancyId ?: state.activeOwnerId
                                if(owner!=null)model.schedulePreconceptionFollowUp(owner,date,items,hospital)
                            })
                    }
                }
                entry<PreconceptionCalendarRoute> {
                    val records by model.preconceptionRecords.collectAsStateWithLifecycle()
                    JournalPage(title="实录日历",subtitle=state.activePreconception?.title,back={pop()}) {
                        val profile=state.activePreconception
                        if(profile==null)JournalError("请先选择备孕档案")
                        else PreconceptionCalendarScreen(profile,records,busy,editPreRecord,{switchTab(RecordsRoute)})
                    }
                }
                entry<PreconceptionTemperatureHistoryRoute> {
                    val records by model.preconceptionRecords.collectAsStateWithLifecycle()
                    JournalPage(title="基础体温趋势",back={pop()}) {
                        TemperatureTrendScreen(records,busy,{push(PreconceptionTemperatureEditorRoute())},
                            {push(PreconceptionTemperatureEditorRoute(it))})
                    }
                }
                entry<PreconceptionIntimateEditorRoute> {route->
                    LaunchedEffect(route) {if(!model.hasIntimateEditor(route.id))model.editIntimate(route.id)}
                    val form by model.intimateForm.collectAsStateWithLifecycle()
                    val ready by model.formReady.collectAsStateWithLifecycle()
                    JournalPage(title=if(route.id==null)"记录同房" else "更正同房记录",back={pop()}) {
                        if(ready && model.hasIntimateEditor(route.id))IntimateEditorScreen(form,busy,
                        model::updateIntimate,model::saveIntimate,{pop()},form.id,form.expectedRevision,{revision->model.deletePreconceptionRecord(PRE_RECORD_INTIMATE,requireNotNull(form.id),revision)},attach={form.id?.let {id->PreconceptionAttachmentSection(PRE_RECORD_INTIMATE,id,model,busy)}})
                        else JournalLoading(text="正在准备…")
                    }
                }
                entry<PreconceptionPregnancyTestEditorRoute> {route->
                    LaunchedEffect(route) {if(!model.hasPregnancyTestEditor(route.id))model.editPregnancyTest(route.id)}
                    val form by model.pregnancyTestForm.collectAsStateWithLifecycle()
                    val ready by model.formReady.collectAsStateWithLifecycle()
                    JournalPage(title=if(route.id==null)"记录验孕" else "更正验孕记录",back={pop()}) {
                        if(ready && model.hasPregnancyTestEditor(route.id))PregnancyTestEditorScreen(form,busy,
                        model::updatePregnancyTest,model::savePregnancyTest,{pop()},form.id,form.expectedRevision,{revision->model.deletePreconceptionRecord(PRE_RECORD_PREGNANCY_TEST,requireNotNull(form.id),revision)},attach={form.id?.let {id->PreconceptionAttachmentSection(PRE_RECORD_PREGNANCY_TEST,id,model,busy)}})
                        else JournalLoading(text="正在准备…")
                    }
                }
                entry<PregnancyManagerRoute> {
                    JournalPage(title = "管理孕期", back = { pop() }) {
                        ProfilesScreen(state, busy, { push(PregnancyEditorRoute()) }, { push(PregnancyEditorRoute(it)) }, model::select,
                            { id, status -> model.changeStatus(id, status) }, { push(PregnancyHistoryRoute(it)) }, { deletingRoot = "PREGNANCY" to it },
                            onRecords = { push(TimelineRoute()) })
                    }
                }
                entry<PregnancyHistoryRoute> { key ->
                    JournalPage(title = "日期依据历史", back = { pop() }) { PregnancyHistoryScreen(state, key.id) }
                }
                entry<PregnancyEditorRoute> { key ->
                    LaunchedEffect(key) { if (!model.hasPregnancyEditor(key.id)) model.editPregnancy(key.id) }
                    val form by model.pregnancyForm.collectAsStateWithLifecycle()
                    val ready by model.formReady.collectAsStateWithLifecycle()
                    JournalPage(title = if (key.id == null) "创建孕期档案" else "编辑孕期档案", back = { pop() }) {
                        if (ready) PregnancyEditor(form, busy, model::updatePregnancy, model::savePregnancy) else JournalLoading(text = "正在准备…")
                    }
                }
                entry<VisitEditorRoute> { key ->
                    LaunchedEffect(key) { if (!model.hasVisitEditor(key.id, key.pregnancyId)) model.editVisit(key.id, key.pregnancyId) }
                    val form by model.visitForm.collectAsStateWithLifecycle()
                    val ready by model.formReady.collectAsStateWithLifecycle()
                    JournalPage(title = if (key.id == null) (if(state.activePreconception!=null)"记录就诊或预约" else "新建产检预约") else (if(state.activePreconception!=null)"修改就诊预约" else "修改产检预约"), back = { pop() }) {
                        if (ready) VisitEditor(form, busy, model::updateVisit, model::saveVisit) else JournalLoading(text = "正在准备…")
                    }
                }
                entry<VisitRecordRoute> { key ->
                    LaunchedEffect(key) { if (!model.hasVisitEditor(key.id, key.pregnancyId, actual = true)) model.editVisit(key.id, key.pregnancyId, actual = true) }
                    val form by model.visitForm.collectAsStateWithLifecycle()
                    val ready by model.formReady.collectAsStateWithLifecycle()
                    JournalPage(title = "实际就诊记录", back = { pop() }) {
                        if (ready) ActualVisitEditor(form, busy, model::updateVisit, model::saveActualVisit) else JournalLoading(text = "正在准备…")
                    }
                }
                entry<VisitDetailRoute> { key ->
                    val visit = state.visits.firstOrNull { it.id == key.id }
                    JournalPage(title = "产检详情", back = { pop() }) {
                        VisitDetail(visit, busy, { visit?.let { push(VisitEditorRoute(it.pregnancyId, it.id)) } },
                            { visit?.let { push(VisitRecordRoute(it.pregnancyId, it.id)) } }, { cancelled -> model.cancelVisit(key.id, cancelled) },
                            { push(VisitDocumentsRoute(key.id)) }, { deletingRoot = "VISIT" to key.id },
                            { date, time -> model.setVisitReminder(key.id, date, time) }, { model.clearVisitReminder(key.id) })
                    }
                }
                entry<VisitDocumentsRoute> { key ->
                    val visit = state.visits.firstOrNull { it.id == key.id }
                    JournalPage(title = "产检资料", back = { pop() }) {
                        DocumentScreen(key.id, model,
                            visits = state.visits.filter { it.id != key.id && it.pregnancyId == visit?.pregnancyId && it.deletedAt == null },
                            coverAttachmentId = visit?.coverAttachmentId)
                    }
                }
                entry<TrashRoute> {
                    JournalPage(title = "全局回收站", back = { pop() }) { TrashScreen(model) }
                }
                entry<ReminderSettingsRoute> {
                    JournalPage(title = "提醒设置", back = { pop() }) { ReminderSettingsScreen(model) }
                }
                  entry<CloudConnectionRoute> {JournalPage(title="云盘连接",back={pop()}) {CloudConnectionScreen(model.cloud,model.cloudBackup,model.cloudCleanup)}}
                  entry<RecoveryRoute> {JournalPage(title="本地加密备份",back={pop()}) {RecoveryScreen(model.recovery)}}
                  entry<ExportRoute> {JournalPage(title="导出资料",back={pop()}) {ExportScreen(model.export)}}
                entry<DrugCatalogRoute> {JournalPage(title="管理药品",back={pop()}) {
                    DrugCatalogScreen(state.activeOwnerId,model,{id->state.activeOwnerId?.let {push(DrugEditorRoute(it,id))}},{push(DrugPhotosRoute(it))})
                }}
                entry<DrugEditorRoute> {route ->
                    LaunchedEffect(route){if(!model.hasDrugEditor(route.pregnancyId,route.id))model.editDrug(route.pregnancyId,route.id)}
                    val form by model.drugForm.collectAsStateWithLifecycle();val ready by model.formReady.collectAsStateWithLifecycle()
                    JournalPage(title=if(route.id==null)"新增药品" else "编辑药品",back={pop()}){if(ready)DrugEditorScreen(form,model,busy) else JournalLoading(text = "正在准备…")}
                }
                entry<DrugPhotosRoute> {route ->JournalPage(title="药品包装照片",back={pop()}){DocumentScreen(route.id,model,medication=true)}}
                entry<MedicationsRoute> {
                    JournalPage(title = "用药方案", back = { pop() }) {
                        MedicationListScreen(state.activeOwnerId, model, { state.activeOwnerId?.let { push(MedicationEditorRoute(it)) } },
                            { state.activeOwnerId?.let { p -> push(MedicationEditorRoute(p, it)) } }, { push(MedicationHistoryRoute(it)) },{push(DrugCatalogRoute)})
                    }
                }
                entry<MedicationEditorRoute> { key ->
                    LaunchedEffect(key) { if (!model.hasMedicationEditor(key.id, key.pregnancyId)) model.editMedication(key.id, key.pregnancyId) }
                    val form by model.medicationForm.collectAsStateWithLifecycle()
                    val ready by model.formReady.collectAsStateWithLifecycle()
                    JournalPage(title = if (key.id == null) "新增用药方案" else "修改用药方案", back = { pop() }) {
                        if (ready) MedicationEditorScreen(form, model, busy) else JournalLoading(text = "正在准备…")
                    }
                }
                entry<MedicationHistoryRoute> { key -> JournalPage(title = "用药历史版本", back = { pop() }) { MedicationHistoryScreen(key.id, model,key.versionId) } }
                entry<IntakesRoute> {
                    JournalPage(title = "服药记录", back = { pop() }) {
                        IntakeScreen(state.activeOwnerId, model, openPlans = { push(MedicationsRoute) }) { point, record, status, date -> state.activeOwnerId?.let { push(IntakeEditorRoute(it, point, record, status, date)) } }
                    }
                }
                entry<MeasurementsRoute> {
                    JournalPage(title = "健康指标", back = { pop() }) {
                        MeasurementScreen(state.active, model) { id -> state.active?.let { push(MeasurementEditorRoute(it.id,id)) } }
                    }
                }
                entry<MeasurementEditorRoute> { key ->
                    LaunchedEffect(key) { if (!model.hasMeasurementEditor(key.pregnancyId,key.id)) model.editMeasurement(key.pregnancyId,key.id) }
                    val form by model.measurementForm.collectAsStateWithLifecycle()
                    val ready by model.formReady.collectAsStateWithLifecycle()
                    JournalPage(title = if (key.id == null) "记录测量" else "修改测量", back = { pop() }) {
                        if (ready) MeasurementEditorScreen(form, model, busy) else JournalLoading(text = "正在准备…")
                    }
                }
                entry<IntakeEditorRoute> { key ->
                    LaunchedEffect(key) { if (!model.hasIntakeEditor(key.pregnancyId, key.occurrenceId, key.recordId)) model.editIntake(key.pregnancyId, key.occurrenceId, key.recordId, key.status, key.date) }
                    val form by model.intakeForm.collectAsStateWithLifecycle()
                    val ready by model.formReady.collectAsStateWithLifecycle()
                    JournalPage(title = if (key.recordId != null) "修改服药记录" else if (key.occurrenceId == null) "补记服药" else "记录服药", back = { pop() }) {
                        if (ready) IntakeEditorScreen(form, model, busy) else JournalLoading(text = "正在准备…")
                    }
                }
            })
        deletingRoot?.let { (kind, id) -> RootDeletionDialog(kind, id, model, { deletingRoot = null }) }
        if (preparing) CircularProgressIndicator(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp).size(20.dp), strokeWidth = 2.dp)
        val density = LocalDensity.current
        val onRoot = isRoot(stack.lastOrNull())
        val snackbarBottom = if (onRoot) {
            (with(density) { bottomBarHeightPx.toDp() }.takeIf { it > 0.dp } ?: 92.dp) + 8.dp
        } else 12.dp
        SnackbarHost(
            snackbar,
            Modifier.align(Alignment.BottomCenter)
                .then(if (onRoot) Modifier else Modifier.navigationBarsPadding())
                .imePadding()
                .padding(horizontal = 12.dp)
                .padding(bottom = snackbarBottom),
        ) { data ->
            // 默认 Snackbar 是直角矩形，与全站 20 dp 圆角卡片不一致；
            // 无操作按钮的轻提示改用非拦截容器，避免保存后立即点击底部按钮时被 Surface 吞掉触摸事件。
            if (data.visuals.actionLabel != null || data.visuals.withDismissAction) {
                Snackbar(
                    snackbarData = data,
                    shape = RoundedCornerShape(16.dp),
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                )
            } else {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                        .shadow(6.dp, RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.inverseSurface, RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Text(
                        data.visuals.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                    )
                }
            }
        }
    }
}

/** Each scene owns its insets and bars, so the parent never resizes halfway through a pop. */
@Composable
internal fun JournalPage(title: String? = null, root: NavKey? = null, hasProfile: Boolean = false,
    back: (() -> Unit)? = null, subtitle: String? = null, switchTab: (NavKey) -> Unit = {}, preconception: Boolean=false, content: @Composable () -> Unit) {
    Scaffold(modifier = Modifier.testTag(title ?: root.toString()), containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { if (title != null) JournalPageHeader(title = title, subtitle = subtitle, onBack = back) },
        bottomBar = { if (root != null) Column { JournalDivider(); NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
            listOf(Triple(TodayRoute, "今天", "acf3f.svg"), Triple(VisitsRoute, if(preconception)"就诊" else "产检", "da483.svg"),Triple(RecordsRoute,"记录","cdc29.svg"), Triple(ProfilesRoute, "我的", "d9f3c.svg")).forEach { (key, label, icon) ->
                NavigationBarItem(selected = root == key, onClick = { switchTab(key) }, icon = { DesignIcon(icon, tint = LocalContentColor.current) }, label = { Text(label) },
                    colors = NavigationBarItemDefaults.colors(selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer, unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant))
            }
        } } }) { padding -> Box(Modifier.fillMaxSize().padding(padding)) { content() } }
}
