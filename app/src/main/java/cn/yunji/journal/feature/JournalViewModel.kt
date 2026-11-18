package cn.yunji.journal.feature

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.yunji.journal.core.database.PregnancyEntity
import cn.yunji.journal.core.database.CustomReminderEntity
import cn.yunji.journal.core.database.VisitEntity
import cn.yunji.journal.core.database.PregnancyDateRevisionEntity
import cn.yunji.journal.core.database.PreconceptionProfileEntity
import cn.yunji.journal.data.JournalRepository
import cn.yunji.journal.data.ActivePregnancyPreferences
import cn.yunji.journal.data.MedicationForm
import cn.yunji.journal.data.IntakeForm
import cn.yunji.journal.data.PreconceptionSave
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

data class JournalState(
    val loading: Boolean = true,
    val pregnancies: List<PregnancyEntity> = emptyList(),
    val visits: List<VisitEntity> = emptyList(),
    val activeId: String? = null,
    val error: String? = null,
    val dateRevisions: List<PregnancyDateRevisionEntity> = emptyList(),
    val preconceptions: List<PreconceptionProfileEntity> = emptyList(),
    val activePreconceptionId: String? = null,
) {
    val activePreconception get() = preconceptions.firstOrNull {it.id==activePreconceptionId}
        ?: if(activePreconceptionId==null && pregnancies.isEmpty())preconceptions.firstOrNull {it.status=="ONGOING"} ?: preconceptions.firstOrNull() else null
    // An unavailable preconception selection must never fall back to another person's pregnancy records.
    val active get() = if(!activePreconceptionId.isNullOrBlank() || activePreconception!=null)null else
        pregnancies.firstOrNull { it.id == activeId } ?: pregnancies.firstOrNull { it.status == "ONGOING" } ?: pregnancies.firstOrNull()
    val activeOwnerId get()=activePreconception?.id ?: active?.id
    val activeOwnerTitle get()=activePreconception?.title ?: active?.title
}

@Serializable
data class PreconceptionProfileForm(val id: String?=null,val expectedRevision: Long?=null,
    val requestId: String=java.util.UUID.randomUUID().toString(),val title: String="我的备孕",
    val startDate: String=LocalDate.now().toString(),val note: String="",val conflict: Boolean=false)

@Serializable
data class PeriodForm(val id: String?=null,val expectedRevision: Long?=null,
    val requestId: String=java.util.UUID.randomUUID().toString(),val ownerId: String="",
    val open: Boolean=true,val startDate: String=LocalDate.now().toString(),val endDate: String="",val note: String="")

@Serializable
data class ObservationForm(val id: String?=null,val expectedRevision: Long?=null,
    val requestId: String=java.util.UUID.randomUUID().toString(),val ownerId: String="",
    val date: String=LocalDate.now().toString(),val flow: String?=null,val pain: String?=null,
    val spotting: Boolean?=null,val note: String="")

@Serializable
data class LhTestForm(val id: String?=null,val expectedRevision: Long?=null,
    val requestId: String=java.util.UUID.randomUUID().toString(),val ownerId: String="",
    val date: String=LocalDate.now().toString(),
    val time: String=LocalTime.now().withSecond(0).withNano(0).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")),
    val zoneId: String=java.time.ZoneId.systemDefault().id,val result: String?=null,val note: String="")

@Serializable
data class TemperatureForm(val id: String?=null,val expectedRevision: Long?=null,
    val requestId: String=java.util.UUID.randomUUID().toString(),val ownerId: String="",
    val date: String=LocalDate.now().toString(),
    val time: String=LocalTime.now().withSecond(0).withNano(0).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")),
    val zoneId: String=java.time.ZoneId.systemDefault().id,val value: String="",
    val factors: Set<String>?=null,val otherFactor: String="",val makePrimary: Boolean=false,val note: String="")

@Serializable
data class IntimateForm(val id: String?=null,val expectedRevision: Long?=null,
    val requestId: String=java.util.UUID.randomUUID().toString(),val ownerId: String="",
    val date: String=LocalDate.now().toString(),val time: String="",
    val zoneId: String=java.time.ZoneId.systemDefault().id,val note: String="")

@Serializable
data class PregnancyTestForm(val id: String?=null,val expectedRevision: Long?=null,
    val requestId: String=java.util.UUID.randomUUID().toString(),val ownerId: String="",
    val method: String="STRIP",val date: String=LocalDate.now().toString(),
    val time: String=LocalTime.now().withSecond(0).withNano(0).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")),
    val zoneId: String=java.time.ZoneId.systemDefault().id,val result: String?=null,
    val metric: String="",val comparator: String="EQ",val value: String="",val unit: String="",
    val referenceRange: String="",val note: String="")

data class PreconceptionRecordsState(
    val periods: List<cn.yunji.journal.core.database.MenstrualPeriodEntity> = emptyList(),
    val observations: List<cn.yunji.journal.core.database.DailyObservationEntity> = emptyList(),
    val lhTests: List<cn.yunji.journal.core.database.LhTestEntity> = emptyList(),
    val temperatures: List<cn.yunji.journal.core.database.BasalTemperatureEntity> = emptyList(),
    val primaries: List<cn.yunji.journal.core.database.TemperaturePrimaryEntity> = emptyList(),
    val intimates: List<cn.yunji.journal.core.database.IntimateRecordEntity> = emptyList(),
    val pregnancyTests: List<cn.yunji.journal.core.database.PregnancyTestEntity> = emptyList(),
    val loaded: Boolean = false)

@Serializable
data class PregnancyForm(val id: String? = null, val title: String = "我的孕期", val lmp: String = "", val edd: String = "", val hospital: String = "", val note: String = "")

@Serializable
data class VisitForm(val id: String? = null, val pregnancyId: String = "", val date: String = LocalDate.now().toString(), val time: String = "", val hospital: String = "", val items: String = "", val preparation: String = "", val actualDate: String = LocalDate.now().toString(), val advice: String = "", val actualTime: String = "", val actualHospital: String = "", val actualResult: String = "")

sealed interface JournalEvent {
    data object Saved : JournalEvent
    data class Error(val message: String) : JournalEvent
    data class Notice(val message: String) : JournalEvent
    data class Deleted(val message: String) : JournalEvent
    data class FollowUpScheduled(val message: String) : JournalEvent
    data class Converted(val message: String) : JournalEvent
    data class ConversionUndone(val message: String) : JournalEvent
    data class DocumentRemoved(val id: String?, val message: String) : JournalEvent
    data class RootRemoved(val batch: String, val kind: String, val rootId: String) : JournalEvent
}

@HiltViewModel
class JournalViewModel @Inject constructor(private val repository: JournalRepository, private val savedState: SavedStateHandle,
    private val preferences: ActivePregnancyPreferences,
    private val documentImporter: dagger.Lazy<cn.yunji.journal.data.DocumentImporter> = dagger.Lazy { error("Import dependency required") },
    private val reminderScheduler: dagger.Lazy<cn.yunji.journal.data.ReminderScheduler> = dagger.Lazy { error("Reminder dependency required") },
    private val cloudRepository: dagger.Lazy<cn.yunji.journal.data.CloudConnectionRepository> = dagger.Lazy { error("Cloud dependency required") },
    private val recoverySettings: dagger.Lazy<cn.yunji.journal.data.RecoverySettings> = dagger.Lazy { error("Recovery dependency required") },
    private val cloudBackupAccess: dagger.Lazy<cn.yunji.journal.data.CloudBackupAccess> = dagger.Lazy { error("Cloud backup dependency required") },
    private val exportAccess: dagger.Lazy<cn.yunji.journal.data.ExportAccess> = dagger.Lazy { error("Export dependency required") },
    private val cloudCleanupAccess: dagger.Lazy<cn.yunji.journal.data.CloudCleanupAccess> = dagger.Lazy { error("Cloud cleanup dependency required") },
    private val cloudCleanupStatus: dagger.Lazy<cn.yunji.journal.data.CloudCleanupStatusStore> = dagger.Lazy { error("Cloud cleanup status dependency required") },
) : ViewModel() {
    private val cloudDelegate=lazy {CloudConnectionController(viewModelScope,cloudRepository.get())}
    val cloud get()=cloudDelegate.value
    private val recoveryDelegate=lazy {RecoveryController(viewModelScope,recoverySettings.get())}
    val recovery get()=recoveryDelegate.value
    private val cloudBackupDelegate=lazy {CloudBackupController(viewModelScope,cloudBackupAccess.get(),
        recoveryConfigured = {runCatching {recoverySettings.get().configured()}.getOrDefault(true)})}
    val cloudBackup get()=cloudBackupDelegate.value
    private val cloudCleanupDelegate=lazy {CloudCleanupController(viewModelScope,cloudCleanupAccess.get(),cloudCleanupStatus.get(),
        backupRunning={runCatching{cloudBackupAccess.get().isRunning()}.getOrDefault(false)})}
    val cloudCleanup get()=cloudCleanupDelegate.value
    /** The Activity supplies the SAF launcher; without it the wizard reports that no location can be chosen. */
    // 每次调用时读取当前 launcher：Activity 可能在 ViewModel 构造后才设置，
    // 且恢复/重建后会更换实例，直接捕获旧值会让后续导出静默失败。
    private val exportDelegate=lazy {ExportController(viewModelScope,exportAccess.get(),exportLaunchBridge)}
    private val exportLaunchBridge: (String, String, String) -> Unit = { kind, payload, fileName ->
        val target = exportLauncher
        if (target == null) throw IllegalStateException("当前环境无法选择保存位置")
        target(kind, payload, fileName)
    }
    val export get()=exportDelegate.value
    var exportLauncher: ((kind: String,payload: String,fileName: String)->Unit)?=null
    /** 后台挂起：清除敏感运行状态，但保留导出向导的界面选择（范围/明文确认）。 */
    fun clearSensitiveCloud() {
        if(cloudDelegate.isInitialized())cloudDelegate.value.leave()
        if(recoveryDelegate.isInitialized())recoveryDelegate.value.leave()
        if(cloudBackupDelegate.isInitialized())cloudBackupDelegate.value.leave()
        if(cloudCleanupDelegate.isInitialized())cloudCleanupDelegate.value.leave()
        if(exportDelegate.isInitialized())exportDelegate.value.leave()
    }
    override fun onCleared() {
        // 会话真正结束：连导出范围与确认一并清空。
        if(exportDelegate.isInitialized())exportDelegate.value.reset()
        clearSensitiveCloud();super.onCleared()
    }
    /** Null when the attachment pipeline is not wired (isolated previews and unit harnesses). */
    val attachmentStore: cn.yunji.journal.data.DocumentImporter? get() = runCatching {documentImporter.get()}.getOrNull()
    val documents get() = documentImporter.get()
    val medications get() = repository.medications
    private val _drugForm=MutableStateFlow(cn.yunji.journal.data.DrugForm())
    val drugForm=_drugForm.asStateFlow()
    fun hasDrugEditor(pregnancyId: String,id: String?)=_formReady.value && editing=="drug" && _drugForm.value.pregnancyId==pregnancyId && _drugForm.value.id==id
    fun editDrug(pregnancyId: String,id: String?): Job {
        val previous=flushDraft();_formReady.value=false
        editorGeneration++;draftRevision=0;persistedDraftRevision=0
        loadingForm?.cancel();draftJob?.cancel();editing="drug"
        return viewModelScope.launch {
            previous?.join()
            try {
                val initial=medications.drugForm(pregnancyId,id)
                val restored=repository.draft("drug",initial.draftKey)?.let {Json.decodeFromString<cn.yunji.journal.data.DrugForm>(it)}?.takeIf {it.pregnancyId==pregnancyId && it.id==id}
                _drugForm.value=restored ?: initial;_formReady.value=true
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){channel.send(JournalEvent.Error("无法打开药品，原记录与草稿已保留"))}
        }.also {loadingForm=it}
    }
    fun updateDrug(form: cn.yunji.journal.data.DrugForm){if(_drugForm.value!=form){_drugForm.value=form;draftRevision++;scheduleDraft()}}
    fun saveDrug()=action {require(_formReady.value);draftJob?.cancel();flushJob?.join();medications.saveDrug(_drugForm.value);editing=null;channel.send(JournalEvent.Saved)}
    val intakes get() = repository.intakes
    val measurements get() = repository.measurements
    val journalEntries get() = repository.journalEntries
    private val _journalEntryForm = MutableStateFlow(cn.yunji.journal.data.JournalEntryForm())
    val journalEntryForm = _journalEntryForm.asStateFlow()
    fun hasJournalEntryEditor(pregnancyId: String,id: String?) = _formReady.value && editing=="journalEntry" && _journalEntryForm.value.pregnancyId==pregnancyId && _journalEntryForm.value.id==id
    fun editJournalEntry(pregnancyId: String,id: String?): Job {
        val previous=flushDraft();_formReady.value=false
        editorGeneration++;draftRevision=0;persistedDraftRevision=0
        loadingForm?.cancel();draftJob?.cancel();editing="journalEntry"
        return viewModelScope.launch {
            previous?.join()
            try {
                val initial=journalEntries.form(pregnancyId,id)
                val restored=repository.draft("journalEntry",initial.draftKey)?.let {Json.decodeFromString<cn.yunji.journal.data.JournalEntryForm>(it)}?.takeIf {it.pregnancyId==pregnancyId && it.id==id}
                _journalEntryForm.value=restored ?: initial;_formReady.value=true
            } catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){channel.send(JournalEvent.Error("无法打开日常记录，原记录与草稿已保留"))}
        }.also {loadingForm=it}
    }
    fun updateJournalEntry(form: cn.yunji.journal.data.JournalEntryForm) {if(_journalEntryForm.value!=form){_journalEntryForm.value=form;draftRevision++;scheduleDraft()}}
    fun saveJournalEntry() = action {
        require(_formReady.value);draftJob?.cancel();flushJob?.join()
        journalEntries.save(_journalEntryForm.value);editing=null;channel.send(JournalEvent.Saved)
    }
    private val _measurementForm = MutableStateFlow(cn.yunji.journal.data.MeasurementForm())
    val measurementForm = _measurementForm.asStateFlow()
    fun hasMeasurementEditor(pregnancyId: String, id: String?) = _formReady.value && editing == "measurement" && _measurementForm.value.pregnancyId == pregnancyId && _measurementForm.value.id == id
    fun editMeasurement(pregnancyId: String, id: String?): Job {
        val previous = flushDraft()
        _formReady.value = false
        editorGeneration++; draftRevision = 0; persistedDraftRevision = 0
        loadingForm?.cancel(); draftJob?.cancel(); editing = "measurement"
        return viewModelScope.launch {
            previous?.join()
            try {
                val initial = measurements.form(pregnancyId,id)
                val restored = repository.draft("measurement",initial.draftKey)?.let { Json.decodeFromString<cn.yunji.journal.data.MeasurementForm>(it) }
                    ?.takeIf { it.id == id && it.pregnancyId == pregnancyId }
                _measurementForm.value = restored ?: initial; _formReady.value = true
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { channel.send(JournalEvent.Error("无法打开测量记录，原记录与草稿已保留")) }
        }.also { loadingForm = it }
    }
    fun updateMeasurement(form: cn.yunji.journal.data.MeasurementForm) { if (_measurementForm.value != form) { _measurementForm.value = form; draftRevision++; scheduleDraft() } }
    fun saveMeasurement() = action {
        require(_formReady.value); draftJob?.cancel(); flushJob?.join()
        measurements.save(_measurementForm.value); editing = null; channel.send(JournalEvent.Saved)
    }
    private val _intakeForm = MutableStateFlow(IntakeForm())
    val intakeForm = _intakeForm.asStateFlow()
    fun hasIntakeEditor(pregnancyId: String, occurrenceId: String?, recordId: String?) = _formReady.value && editing == "intake" &&
        _intakeForm.value.pregnancyId == pregnancyId && (recordId != null || _intakeForm.value.occurrenceId == occurrenceId) && _intakeForm.value.recordId == recordId
    fun editIntake(pregnancyId: String, occurrenceId: String?, recordId: String?, status: String, date: String?): Job {
        val previous = flushDraft()
        _formReady.value = false
        editorGeneration++; draftRevision = 0; persistedDraftRevision = 0
        loadingForm?.cancel(); draftJob?.cancel(); editing = "intake"
        return viewModelScope.launch {
            previous?.join()
            try {
                val initial = intakes.form(pregnancyId, occurrenceId, recordId, status, date)
                val restored = repository.draft("intake", initial.draftKey)?.let { Json.decodeFromString<IntakeForm>(it) }
                    ?.takeIf { it.pregnancyId == pregnancyId && it.occurrenceId == initial.occurrenceId && it.recordId == initial.recordId }
                    ?.copy(plannedDate = initial.plannedDate, plannedTime = initial.plannedTime, plannedZoneId = initial.plannedZoneId)
                _intakeForm.value = if (restored != null && recordId == null && occurrenceId != null) restored.copy(status = status) else restored ?: initial
                _formReady.value = true
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: IllegalArgumentException) { channel.send(JournalEvent.Error(e.message ?: "无法打开服药记录")) }
            catch (_: Exception) { channel.send(JournalEvent.Error("无法读取服药记录，原记录与草稿已保留")) }
        }.also { loadingForm = it }
    }
    fun updateIntake(form: IntakeForm) { if (_intakeForm.value != form) { _intakeForm.value = form; draftRevision++; scheduleDraft() } }
    fun saveIntake() = action {
        require(_formReady.value)
        draftJob?.cancel(); flushJob?.join()
        intakes.save(_intakeForm.value)
        editing = null; channel.send(JournalEvent.Saved)
    }
    private val _medicationForm = MutableStateFlow(MedicationForm())
    val medicationForm = _medicationForm.asStateFlow()
    fun hasMedicationEditor(id: String?, pregnancyId: String) = _formReady.value && editing == "medicationPlan" && _medicationForm.value.id == id && _medicationForm.value.pregnancyId == pregnancyId
    fun editMedication(id: String?, pregnancyId: String): Job {
        val previous = flushDraft()
        _formReady.value = false
        editorGeneration++; draftRevision = 0; persistedDraftRevision = 0
        loadingForm?.cancel(); draftJob?.cancel(); editing = "medicationPlan"
        return viewModelScope.launch {
            previous?.join()
            try {
                val initial = medications.form(pregnancyId, id)
                val draft = repository.draft("medicationPlan", id ?: "new:$pregnancyId")?.let { Json.decodeFromString<MedicationForm>(it) }
                _medicationForm.value = draft?.takeIf { it.id == id && it.pregnancyId == pregnancyId } ?: initial
                _formReady.value = true
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { channel.send(JournalEvent.Error("无法读取用药方案，原有记录和草稿已保留")) }
        }.also { loadingForm = it }
    }
    fun updateMedication(form: MedicationForm) { if (_medicationForm.value != form) { _medicationForm.value = form; draftRevision++; scheduleDraft() } }
    fun saveMedication() = action {
        require(_formReady.value)
        draftJob?.cancel(); flushJob?.join()
        medications.save(_medicationForm.value)
        editing = null; channel.send(JournalEvent.Saved)
    }
    fun medicationStatus(id: String, status: String) = action { medications.changeStatus(id, status) }
    val trash get() = documents.trashRepository
    fun deleteRoot(kind: String, id: String) = viewModelScope.launch {
        if (_busy.value) return@launch
        _busy.value = true
        try {
            val batch = trash.delete(kind, id)
            channel.send(JournalEvent.RootRemoved(batch, kind, id))
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { channel.send(JournalEvent.Error("删除未完成，请稍后重试")) }
        finally { _busy.value = false; requestReminderRebuild(); requestCloudBackup() }
    }
    fun restoreBatch(id: String) = documentAction { trash.restore(id) }
    fun purgeBatch(id: String) = documentAction { trash.purge(id) }
    fun removeDocument(id: String) = documentAction {
        val recycled = documents.trash(id)
        channel.send(JournalEvent.DocumentRemoved(if (recycled) id else null, if (recycled) "已移入回收站" else "已取消导入并移除"))
    }
    fun restoreDocument(id: String) = documentAction { documents.restore(id) }
    fun purgeDocument(id: String) = documentAction { documents.purge(id) }
    fun editDocument(id: String, name: String, category: String, date: String?=null,hospital: String?=null,note: String?=null) = documentAction { documents.updateMetadata(id, name, category,date,hospital,note) }
    fun setDocumentCover(attachmentId: String, visitId: String) = documentAction {
        documents.setCover(attachmentId, visitId)
        channel.send(JournalEvent.Notice("已设为本次产检封面"))
    }
    fun clearDocumentCover(visitId: String) = documentAction {
        documents.clearCover(visitId); channel.send(JournalEvent.Notice("已取消封面"))
    }
    fun relinkDocument(id: String, targetVisitId: String, expectedRevision: Long?=null) = documentAction {
        documents.relink(id, targetVisitId, expectedRevision); channel.send(JournalEvent.Notice("已重新关联产检"))
    }
    fun exportDocument(id: String, destination: android.net.Uri, expectedRevision: Long?=null) = documentAction {
        documents.exportOriginal(id, destination, expectedRevision); channel.send(JournalEvent.Notice("原件已导出"))
    }
    fun replaceDocument(id: String, source: android.net.Uri, expectedRevision: Long?=null) = documentAction {
        documents.replaceOriginal(id, source, expectedRevision); channel.send(JournalEvent.Notice("原件已替换并重新加密"))
    }
    private fun documentAction(block: suspend () -> Unit) = viewModelScope.launch {
        try { block() }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: IllegalArgumentException) { channel.send(JournalEvent.Error(e.message ?: "操作未完成，资料状态已保留")) }
        catch (_: Exception) { channel.send(JournalEvent.Error("操作未完成，资料状态已保留，请稍后重试")) }
        finally { requestReminderRebuild(); requestCloudBackup() }
    }
    fun importDocuments(visitId: String, uris: List<android.net.Uri>) = viewModelScope.launch {
        try { documents.enqueue(visitId, uris) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { channel.send(JournalEvent.Error("无法加入导入队列，请确认文件可读取且一次不超过20项")) }
    }
    fun importMedicationPhotos(id: String,uris: List<android.net.Uri>)=viewModelScope.launch {
        try {documents.enqueueMedication(id,uris)}catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(_:Exception){channel.send(JournalEvent.Error("无法加入包装照片队列，请确认图片可读取"))}
    }
    fun retryDocument(id: String, uri: android.net.Uri? = null) = viewModelScope.launch {
        try { documents.retry(id, uri) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { channel.send(JournalEvent.Error("无法重新导入，请稍后重试")) }
    }
    private val selected = savedState.getStateFlow<String?>("activePregnancy", null)
    private val selectedPreconception=savedState.getStateFlow<String?>("activePreconception",null)
    private val careSelection=savedState.getStateFlow<String?>("careSelection",null)
    val preconception get()=repository.preconception
    private data class PreSelection(val rows: List<PreconceptionProfileEntity>,val id: String?)
    private val preSelection=combine(preconception.profiles,selectedPreconception,preferences.activePreconception) {rows,id,persisted->PreSelection(rows,id ?: persisted)}
    private val pregnancyState = combine(repository.pregnancies, repository.visits, repository.dateRevisions, selected, preferences.activePregnancy) { pregnancies, visits, dates, id, persistedId ->
        JournalState(false, pregnancies, visits, id ?: persistedId, dateRevisions = dates)
    }
    val state=combine(pregnancyState,preSelection,careSelection) {old,pre,explicit->
        when {
            explicit?.startsWith("PRE|")==true->old.copy(preconceptions=pre.rows,activePreconceptionId=explicit.substringAfter('|'))
            explicit?.startsWith("PREG|")==true->old.copy(activeId=explicit.substringAfter('|'),preconceptions=pre.rows,activePreconceptionId="")
            else->old.copy(preconceptions=pre.rows,activePreconceptionId=pre.id)
        }
    }
        .catch { emit(JournalState(loading = false, error = "暂时无法读取加密资料。原始文件已保留，请勿清除应用数据。")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), JournalState())
    val customReminders: StateFlow<List<CustomReminderEntity>> = repository.customReminders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val channel = Channel<JournalEvent>(Channel.BUFFERED)
    val events = channel.receiveAsFlow()
    private val _pregnancyForm = MutableStateFlow(PregnancyForm())
    val pregnancyForm = _pregnancyForm.asStateFlow()
    private val _preconceptionProfileForm=MutableStateFlow(PreconceptionProfileForm())
    val preconceptionProfileForm=_preconceptionProfileForm.asStateFlow()
    private val _visitForm = MutableStateFlow(VisitForm())
    val visitForm = _visitForm.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private var draftJob: Job? = null
    private var flushJob: Job? = null
    private var loadingForm: Job? = null
    private var editing: String? = null
    private var editorGeneration = 0L
    private var draftRevision = 0L
    private var persistedDraftRevision = 0L
    private val _formReady = MutableStateFlow(false)
    val formReady = _formReady.asStateFlow()

    fun select(id: String) {
        savedState["careSelection"]="PREG|$id"
        savedState["activePreconception"]=""
        savedState["activePregnancy"] = id
        viewModelScope.launch { runCatching { preferences.selectPregnancy(id) } }
    }

    private suspend fun applyPreconceptionSelection(id: String) {
        val profile=requireNotNull(preconception.profile(id)) {"备孕档案不可用"}
        require(profile.deletedAt==null) {"备孕档案不可用"}
        savedState["careSelection"]="PRE|$id"
        savedState["activePreconception"]=id
        try {preferences.selectPreconception(id)}catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(_:Exception){channel.send(JournalEvent.Notice("本次已切换，暂时无法记住档案选择"))}
    }
    fun selectPreconception(id: String) {
        if(_busy.value)return
        _busy.value=true
        viewModelScope.launch {
            try {applyPreconceptionSelection(id)}catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){channel.send(JournalEvent.Error("暂时无法切换备孕档案，请重试"))}
            finally {_busy.value=false}
        }
    }

    fun hasPreconceptionProfileEditor(id: String?)=_formReady.value && editing=="preconceptionProfile" && _preconceptionProfileForm.value.id==id
    fun editPreconceptionProfile(id: String?): Job {
        val previous=flushDraft();_formReady.value=false
        editorGeneration++;val generation=editorGeneration;draftRevision=0;persistedDraftRevision=0
        loadingForm?.cancel();draftJob?.cancel();editing="preconceptionProfile"
        return viewModelScope.launch {
            try {
                previous?.join()
                val stored=id?.let {requireNotNull(preconception.profile(it)) {"备孕档案不存在"}}
                require(stored?.deletedAt==null) {"备孕档案已删除"}
                val draft=repository.draft("preconceptionProfile",id ?: "new")?.let {Json.decodeFromString<PreconceptionProfileForm>(it)}
                require(draft==null || draft.id==id) {"草稿归属不一致"}
                val form=draft?.copy(conflict=stored!=null && draft.expectedRevision!=stored.revision)
                    ?: stored?.let {PreconceptionProfileForm(it.id,it.revision,title=it.title,startDate=it.startDate,note=it.note)}
                    ?: PreconceptionProfileForm()
                if(editorGeneration==generation){_preconceptionProfileForm.value=form;_formReady.value=true}
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){if(editorGeneration==generation)channel.send(JournalEvent.Error("无法读取备孕档案草稿，原资料已保留"))}
        }.also {loadingForm=it}
    }
    fun updatePreconceptionProfile(form: PreconceptionProfileForm) {
        if(_preconceptionProfileForm.value==form)return
        _preconceptionProfileForm.value=form;draftRevision++;scheduleDraft()
    }
    fun reloadPreconceptionProfile()=action {
        val id=requireNotNull(_preconceptionProfileForm.value.id)
        draftJob?.cancel();flushJob?.join();repository.clearDraft("preconceptionProfile",id)
        editing=null;_formReady.value=false;editPreconceptionProfile(id).join()
    }
    fun savePreconceptionProfile()=action {
        require(hasPreconceptionProfileEditor(_preconceptionProfileForm.value.id)) {"请等待档案读取完成"}
        draftJob?.cancel();flushJob?.join()
        val form=_preconceptionProfileForm.value
        val id=if(form.id==null)preconception.createProfile(form.title,form.startDate,form.note,form.requestId)
        else {
            val stored=requireNotNull(preconception.profile(form.id)) {"备孕档案不存在"}
            if(stored.revision!=form.expectedRevision){_preconceptionProfileForm.value=form.copy(conflict=true);throw IllegalArgumentException("档案已修改，请重新载入后再保存")}
            preconception.updateProfile(form.id,requireNotNull(form.expectedRevision),form.title,form.startDate,form.note,form.requestId)
        }
        applyPreconceptionSelection(id);editing=null;_formReady.value=false
        channel.send(JournalEvent.Saved)
    }
    fun importRecordAttachments(kind: String,recordId: String,uris: List<android.net.Uri>) = viewModelScope.launch {
        try {
            val store=attachmentStore ?: throw IllegalStateException("当前环境无法添加资料")
            store.enqueueForRecord(kind,recordId,uris)
            channel.send(JournalEvent.Notice("正在加密保存资料"))
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: IllegalArgumentException) { channel.send(JournalEvent.Error(e.message ?: "无法添加资料")) }
        catch (_: Exception) { channel.send(JournalEvent.Error("资料保存失败，原记录未改变")) }
    }

    fun removeRecordAttachment(kind: String,recordId: String,attachmentId: String) = viewModelScope.launch {
        try {
            preconception.unlinkAttachment(kind,recordId,attachmentId)
            channel.send(JournalEvent.Notice("已从这条记录移除显示，原件仍保留"))
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: IllegalArgumentException) { channel.send(JournalEvent.Error(e.message ?: "无法移除资料")) }
        catch (_: Exception) { channel.send(JournalEvent.Error("移除失败，资料未改变")) }
    }

    fun linkRecordAttachment(kind: String,recordId: String,attachmentId: String) = viewModelScope.launch {
        try {
            preconception.linkAttachment(kind,recordId,attachmentId)
            channel.send(JournalEvent.Notice("已关联已有资料"))
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: IllegalArgumentException) { channel.send(JournalEvent.Error(e.message ?: "无法关联资料")) }
        catch (_: Exception) { channel.send(JournalEvent.Error("关联失败，资料未改变")) }
    }
    fun deletePreconceptionRecord(kind: String,id: String,revision: Long)=action {
        preconception.deleteRecord(kind,id,revision)
        editing=null;_formReady.value=false
        channel.send(JournalEvent.Deleted("记录已删除，原始数值未被改写"))
    }
    fun changePreconceptionStatus(id: String,revision: Long,status: String,date: String,requestId: String)=action {
        preconception.changeStatus(id,revision,status,date,requestId)
        channel.send(JournalEvent.Saved)
    }

    /** Records of the currently selected preconception archive only; a selection change unsubscribes the old one. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val preconceptionRecords: StateFlow<PreconceptionRecordsState> = state
        .map {it.activePreconception?.id}
        .distinctUntilChanged()
        .flatMapLatest {owner->
            if(owner==null)flowOf(PreconceptionRecordsState())
            else combine(
                combine(preconception.periods(owner),preconception.observations(owner),preconception.lhTests(owner)) {periods,observations,lhTests->
                    PreconceptionRecordsState(
                        periods=periods.sortedWith(compareByDescending<cn.yunji.journal.core.database.MenstrualPeriodEntity>{it.startDate}
                            .thenByDescending {it.createdAt}),
                        observations=observations.sortedWith(compareByDescending<cn.yunji.journal.core.database.DailyObservationEntity>{it.activeDate ?: it.localDate}
                            .thenByDescending {it.createdAt}),
                        lhTests=lhTests.sortedWith(compareByDescending<cn.yunji.journal.core.database.LhTestEntity>{it.testedAt}
                            .thenByDescending {it.createdAt}))
                },
                combine(preconception.temperatures(owner),preconception.primaries(owner),preconception.intimates(owner)) {temps,primaries,intimates->
                    Triple(temps.sortedWith(compareByDescending<cn.yunji.journal.core.database.BasalTemperatureEntity>{it.measuredAt}
                        .thenByDescending {it.createdAt}),primaries,intimates)
                },
                preconception.pregnancyTests(owner)
            ) {base,tempData,pregnancyTests->
                base.copy(
                    temperatures=tempData.first,
                    primaries=tempData.second,
                    intimates=tempData.third.sortedWith(compareByDescending<cn.yunji.journal.core.database.IntimateRecordEntity>{it.localDate}
                        .thenByDescending {it.createdAt}),
                    pregnancyTests=pregnancyTests.sortedWith(compareByDescending<cn.yunji.journal.core.database.PregnancyTestEntity>{it.testedAt}
                        .thenByDescending {it.createdAt}),
                    loaded=true)
            }
        }
        .catch {emit(PreconceptionRecordsState())}
        .stateIn(viewModelScope,SharingStarted.WhileSubscribed(5_000),PreconceptionRecordsState())

    private val _periodForm=MutableStateFlow(PeriodForm())
    val periodForm=_periodForm.asStateFlow()
    fun hasPeriodEditor(id: String?)=_formReady.value && editing=="preconceptionPeriod" && _periodForm.value.id==id
    fun editPeriod(id: String?): Job {
        val previous=flushDraft();_formReady.value=false
        editorGeneration++;val generation=editorGeneration;draftRevision=0;persistedDraftRevision=0
        loadingForm?.cancel();draftJob?.cancel();editing="preconceptionPeriod"
        return viewModelScope.launch {
            try {
                previous?.join()
                val owner=requireNotNull(state.value.activePreconception) {"请先选择备孕档案"}
                val stored=id?.let {requireNotNull(preconception.periodRecord(it)) {"月经记录不存在"}}
                require(stored==null || stored.ownerId==owner.id) {"记录不属于当前备孕档案"}
                require(stored?.deletedAt==null) {"月经记录已删除"}
                val draft=repository.draft("preconceptionPeriod",id ?: "new:${owner.id}")?.let {
                    runCatching {Json.decodeFromString<PeriodForm>(it)}.getOrNull()}
                    ?.takeIf {it.id==id && it.ownerId==owner.id}
                val form=draft ?: stored?.let {PeriodForm(it.id,it.revision,ownerId=it.ownerId,open=it.endDate==null,
                    startDate=it.startDate,endDate=it.endDate.orEmpty(),note=it.note)} ?: PeriodForm(ownerId=owner.id)
                if(editorGeneration==generation){_periodForm.value=form;_formReady.value=true}
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){if(editorGeneration==generation)channel.send(JournalEvent.Error("无法读取月经记录，原资料已保留"))}
        }.also {loadingForm=it}
    }
    fun updatePeriod(form: PeriodForm) {if(_periodForm.value!=form){_periodForm.value=form;draftRevision++;scheduleDraft()}}
    fun savePeriod()=action {
        require(hasPeriodEditor(_periodForm.value.id)) {"请等待记录读取完成"}
        val form=_periodForm.value
        val end=if(form.open)null else form.endDate.ifBlank {throw IllegalArgumentException("请选择结束日期，或标记为未结束")}
        if(form.id!=null)require(form.expectedRevision!=null) {"请重新打开记录后再保存"}
        preconception.savePeriod(PreconceptionSave(form.ownerId,form.requestId,form.id,form.expectedRevision),
            cn.yunji.journal.data.PeriodData(form.startDate,end,form.note))
        repository.clearDraft("preconceptionPeriod",form.id ?: "new:${form.ownerId}")
        editing=null;_formReady.value=false
        channel.send(JournalEvent.Saved)
    }

    private val _observationForm=MutableStateFlow(ObservationForm())
    val observationForm=_observationForm.asStateFlow()
    fun hasObservationEditor(id: String?)=_formReady.value && editing=="preconceptionObservation" && _observationForm.value.id==id
    fun editObservation(id: String?,date: String?=null): Job {
        val previous=flushDraft();_formReady.value=false
        editorGeneration++;val generation=editorGeneration;draftRevision=0;persistedDraftRevision=0
        loadingForm?.cancel();draftJob?.cancel();editing="preconceptionObservation"
        return viewModelScope.launch {
            try {
                previous?.join()
                val owner=requireNotNull(state.value.activePreconception) {"请先选择备孕档案"}
                val stored=id?.let {requireNotNull(preconception.observationRecord(it)) {"日常观察不存在"}}
                require(stored==null || stored.ownerId==owner.id) {"记录不属于当前备孕档案"}
                require(stored?.deletedAt==null) {"日常观察已删除"}
                val draftKey=id ?: "new:${owner.id}:${date?.takeIf {it.isNotBlank()} ?: LocalDate.now()}"
                val draft=repository.draft("preconceptionObservation",draftKey)?.let {
                    runCatching {Json.decodeFromString<ObservationForm>(it)}.getOrNull()}
                    ?.takeIf {it.id==id && it.ownerId==owner.id}
                val form=draft ?: stored?.let {ObservationForm(it.id,it.revision,ownerId=it.ownerId,
                    date=it.activeDate ?: it.localDate,flow=it.flow,pain=it.pain,spotting=it.spotting,note=it.note)}
                    ?: ObservationForm(ownerId=owner.id,date=date?.takeIf {it.isNotBlank()} ?: LocalDate.now().toString())
                if(editorGeneration==generation){_observationForm.value=form;_formReady.value=true}
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){if(editorGeneration==generation)channel.send(JournalEvent.Error("无法读取日常观察，原资料已保留"))}
        }.also {loadingForm=it}
    }
    fun updateObservation(form: ObservationForm) {if(_observationForm.value!=form){_observationForm.value=form;draftRevision++;scheduleDraft()}}
    fun saveObservation()=action {
        require(hasObservationEditor(_observationForm.value.id)) {"请等待记录读取完成"}
        val form=_observationForm.value
        if(form.id!=null)require(form.expectedRevision!=null) {"请重新打开记录后再保存"}
        preconception.saveObservation(PreconceptionSave(form.ownerId,form.requestId,form.id,form.expectedRevision),
            cn.yunji.journal.data.ObservationData(form.date,form.flow,form.pain,form.spotting,form.note))
        repository.clearDraft("preconceptionObservation",form.id ?: "new:${form.ownerId}:${form.date}")
        editing=null;_formReady.value=false
        channel.send(JournalEvent.Saved)
    }

    private val _lhTestForm=MutableStateFlow(LhTestForm())
    val lhTestForm=_lhTestForm.asStateFlow()
    fun hasLhTestEditor(id: String?)=_formReady.value && editing=="preconceptionLh" && _lhTestForm.value.id==id
    fun editLhTest(id: String?): Job {
        val previous=flushDraft();_formReady.value=false
        editorGeneration++;val generation=editorGeneration;draftRevision=0;persistedDraftRevision=0
        loadingForm?.cancel();draftJob?.cancel();editing="preconceptionLh"
        return viewModelScope.launch {
            try {
                previous?.join()
                val owner=requireNotNull(state.value.activePreconception) {"请先选择备孕档案"}
                val stored=id?.let {requireNotNull(preconception.lhTestRecord(it)) {"排卵试纸记录不存在"}}
                require(stored==null || stored.ownerId==owner.id) {"记录不属于当前备孕档案"}
                require(stored?.deletedAt==null) {"排卵试纸记录已删除"}
                val draft=repository.draft("preconceptionLh",id ?: "new:${owner.id}")?.let {
                    runCatching {Json.decodeFromString<LhTestForm>(it)}.getOrNull()}
                    ?.takeIf {it.id==id && it.ownerId==owner.id}
                val form=stored?.let {LhTestForm(it.id,it.revision,ownerId=it.ownerId,date=it.localDate,
                    time=it.localTime,zoneId=it.zoneId,result=it.result,note=it.note)} ?: LhTestForm(ownerId=owner.id)
                if(editorGeneration==generation){_lhTestForm.value=form;_formReady.value=true}
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){if(editorGeneration==generation)channel.send(JournalEvent.Error("无法读取排卵试纸记录，原资料已保留"))}
        }.also {loadingForm=it}
    }
    fun updateLhTest(form: LhTestForm) {if(_lhTestForm.value!=form){_lhTestForm.value=form;draftRevision++;scheduleDraft()}}
    fun saveLhTest()=action {
        require(hasLhTestEditor(_lhTestForm.value.id)) {"请等待记录读取完成"}
        val form=_lhTestForm.value
        require(form.result!=null) {"请填写本次试纸判读结果"}
        if(form.id!=null)require(form.expectedRevision!=null) {"请重新打开记录后再保存"}
        preconception.saveLhTest(PreconceptionSave(form.ownerId,form.requestId,form.id,form.expectedRevision),
            cn.yunji.journal.data.LhTestData(form.date,form.time,form.zoneId,result=form.result,note=form.note))
        repository.clearDraft("preconceptionLh",form.id ?: "new:${form.ownerId}")
        editing=null;_formReady.value=false
        channel.send(JournalEvent.Saved)
    }

    private val _temperatureForm=MutableStateFlow(TemperatureForm())
    val temperatureForm=_temperatureForm.asStateFlow()
    fun hasTemperatureEditor(id: String?)=_formReady.value && editing=="preconceptionTemperature" && _temperatureForm.value.id==id
    fun editTemperature(id: String?): Job {
        val previous=flushDraft();_formReady.value=false
        editorGeneration++;val generation=editorGeneration;draftRevision=0;persistedDraftRevision=0
        loadingForm?.cancel();draftJob?.cancel();editing="preconceptionTemperature"
        return viewModelScope.launch {
            try {
                previous?.join()
                val owner=requireNotNull(state.value.activePreconception) {"请先选择备孕档案"}
                val stored=id?.let {requireNotNull(preconception.temperatureRecord(it)) {"基础体温记录不存在"}}
                require(stored==null || stored.ownerId==owner.id) {"记录不属于当前备孕档案"}
                require(stored?.deletedAt==null) {"基础体温记录已删除"}
                val factors=stored?.factors?.let {text->if(text.isBlank())emptySet() else text.split(',').toSet()}
                val draft=repository.draft("preconceptionTemperature",id ?: "new:${owner.id}")?.let {
                    runCatching {Json.decodeFromString<TemperatureForm>(it)}.getOrNull()}
                    ?.takeIf {it.id==id && it.ownerId==owner.id}
                val form=stored?.let {TemperatureForm(it.id,it.revision,ownerId=it.ownerId,date=it.localDate,
                    time=it.localTime,zoneId=it.zoneId,value=it.decimalValue,factors=factors,
                    otherFactor=it.otherFactor,note=it.note)} ?: TemperatureForm(ownerId=owner.id)
                if(editorGeneration==generation){_temperatureForm.value=form;_formReady.value=true}
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){if(editorGeneration==generation)channel.send(JournalEvent.Error("无法读取基础体温记录，原资料已保留"))}
        }.also {loadingForm=it}
    }
    fun updateTemperature(form: TemperatureForm) {if(_temperatureForm.value!=form){_temperatureForm.value=form;draftRevision++;scheduleDraft()}}
    fun saveTemperature()=action {
        require(hasTemperatureEditor(_temperatureForm.value.id)) {"请等待记录读取完成"}
        val form=_temperatureForm.value
        if(form.id!=null)require(form.expectedRevision!=null) {"请重新打开记录后再保存"}
        preconception.saveTemperature(PreconceptionSave(form.ownerId,form.requestId,form.id,form.expectedRevision),
            cn.yunji.journal.data.TemperatureData(date=form.date,time=form.time,zoneId=form.zoneId,
                value=form.value,factors=form.factors,otherFactor=form.otherFactor,makePrimary=form.makePrimary,note=form.note))
        repository.clearDraft("preconceptionTemperature",form.id ?: "new:${form.ownerId}")
        editing=null;_formReady.value=false
        channel.send(JournalEvent.Saved)
    }

    private val _intimateForm=MutableStateFlow(IntimateForm())
    val intimateForm=_intimateForm.asStateFlow()
    fun hasIntimateEditor(id: String?)=_formReady.value && editing=="preconceptionIntimate" && _intimateForm.value.id==id
    fun editIntimate(id: String?): Job {
        val previous=flushDraft();_formReady.value=false
        editorGeneration++;val generation=editorGeneration;draftRevision=0;persistedDraftRevision=0
        loadingForm?.cancel();draftJob?.cancel();editing="preconceptionIntimate"
        return viewModelScope.launch {
            try {
                previous?.join()
                val owner=requireNotNull(state.value.activePreconception) {"请先选择备孕档案"}
                val stored=id?.let {requireNotNull(preconception.intimateRecord(it)) {"同房记录不存在"}}
                require(stored==null || stored.ownerId==owner.id) {"记录不属于当前备孕档案"}
                require(stored?.deletedAt==null) {"同房记录已删除"}
                val draft=repository.draft("preconceptionIntimate",id ?: "new:${owner.id}")?.let {
                    runCatching {Json.decodeFromString<IntimateForm>(it)}.getOrNull()}
                    ?.takeIf {it.id==id && it.ownerId==owner.id}
                val form=stored?.let {IntimateForm(it.id,it.revision,ownerId=it.ownerId,date=it.localDate,
                    time=it.localTime.orEmpty(),zoneId=it.zoneId ?: java.time.ZoneId.systemDefault().id,note=it.note)}
                    ?: IntimateForm(ownerId=owner.id)
                if(editorGeneration==generation){_intimateForm.value=form;_formReady.value=true}
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){if(editorGeneration==generation)channel.send(JournalEvent.Error("无法读取同房记录，原资料已保留"))}
        }.also {loadingForm=it}
    }
    fun updateIntimate(form: IntimateForm) {if(_intimateForm.value!=form){_intimateForm.value=form;draftRevision++;scheduleDraft()}}
    fun saveIntimate()=action {
        require(hasIntimateEditor(_intimateForm.value.id)) {"请等待记录读取完成"}
        val form=_intimateForm.value
        if(form.id!=null)require(form.expectedRevision!=null) {"请重新打开记录后再保存"}
        preconception.saveIntimate(PreconceptionSave(form.ownerId,form.requestId,form.id,form.expectedRevision),
            cn.yunji.journal.data.IntimateData(date=form.date,time=form.time.trim().ifBlank {null},
                zoneId=form.time.trim().ifBlank {null}?.let {form.zoneId},note=form.note))
        repository.clearDraft("preconceptionIntimate",form.id ?: "new:${form.ownerId}")
        editing=null;_formReady.value=false
        channel.send(JournalEvent.Saved)
    }

    private val _pregnancyTestForm=MutableStateFlow(PregnancyTestForm())
    val pregnancyTestForm=_pregnancyTestForm.asStateFlow()
    fun hasPregnancyTestEditor(id: String?)=_formReady.value && editing=="preconceptionPregnancyTest" && _pregnancyTestForm.value.id==id
    fun editPregnancyTest(id: String?): Job {
        val previous=flushDraft();_formReady.value=false
        editorGeneration++;val generation=editorGeneration;draftRevision=0;persistedDraftRevision=0
        loadingForm?.cancel();draftJob?.cancel();editing="preconceptionPregnancyTest"
        return viewModelScope.launch {
            try {
                previous?.join()
                val owner=requireNotNull(state.value.activePreconception) {"请先选择备孕档案"}
                val stored=id?.let {requireNotNull(preconception.pregnancyTestRecord(it)) {"验孕记录不存在"}}
                require(stored==null || stored.ownerId==owner.id) {"记录不属于当前备孕档案"}
                require(stored?.deletedAt==null) {"验孕记录已删除"}
                val draft=repository.draft("preconceptionPregnancyTest",id ?: "new:${owner.id}")?.let {
                    runCatching {Json.decodeFromString<PregnancyTestForm>(it)}.getOrNull()}
                    ?.takeIf {it.id==id && it.ownerId==owner.id}
                val form=stored?.let {PregnancyTestForm(it.id,it.revision,ownerId=it.ownerId,method=it.method,
                    date=it.localDate,time=it.localTime,zoneId=it.zoneId,result=it.result,
                    metric=it.metric.orEmpty(),comparator=it.comparator ?: "EQ",value=it.decimalValue.orEmpty(),
                    unit=it.unit.orEmpty(),referenceRange=it.referenceRange.orEmpty(),note=it.note)}
                    ?: PregnancyTestForm(ownerId=owner.id)
                if(editorGeneration==generation){_pregnancyTestForm.value=form;_formReady.value=true}
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){if(editorGeneration==generation)channel.send(JournalEvent.Error("无法读取验孕记录，原资料已保留"))}
        }.also {loadingForm=it}
    }
    fun updatePregnancyTest(form: PregnancyTestForm) {if(_pregnancyTestForm.value!=form){_pregnancyTestForm.value=form;draftRevision++;scheduleDraft()}}
    fun savePregnancyTest()=action {
        require(hasPregnancyTestEditor(_pregnancyTestForm.value.id)) {"请等待记录读取完成"}
        val form=_pregnancyTestForm.value
        if(form.id!=null)require(form.expectedRevision!=null) {"请重新打开记录后再保存"}
        val blood=form.method=="BLOOD"
        if(blood)require(form.metric.isNotBlank() && form.unit.isNotBlank() && form.value.isNotBlank()) {"请填写指标名称、数值和单位"}
        else require(form.result!=null) {"请填写本次验孕结果"}
        preconception.savePregnancyTest(PreconceptionSave(form.ownerId,form.requestId,form.id,form.expectedRevision),
            cn.yunji.journal.data.PregnancyTestData(method=form.method,date=form.date,time=form.time,zoneId=form.zoneId,
                result=if(blood)null else form.result,metric=if(blood)form.metric else null,
                comparator=if(blood)form.comparator else null,value=if(blood)form.value else null,
                unit=if(blood)form.unit else null,referenceRange=if(blood)form.referenceRange.ifBlank {null} else null,
                note=form.note))
        repository.clearDraft("preconceptionPregnancyTest",form.id ?: "new:${form.ownerId}")
        editing=null;_formReady.value=false
        channel.send(JournalEvent.Saved)
    }

    fun hasPregnancyEditor(id: String?) = _formReady.value && editing == "pregnancy" && _pregnancyForm.value.id == id
    fun hasVisitEditor(id: String?, pregnancyId: String, actual: Boolean = false) = _formReady.value &&
        editing == (if (actual) "actualVisit" else "visit") && _visitForm.value.id == id && _visitForm.value.pregnancyId == pregnancyId

    fun editPregnancy(id: String?): Job {
        val previousDraft = flushDraft()
        _formReady.value = false
        editorGeneration++; draftRevision = 0; persistedDraftRevision = 0
        loadingForm?.cancel(); draftJob?.cancel(); editing = "pregnancy"
        return viewModelScope.launch {
            previousDraft?.join()
            runCatching {
                val draft = repository.draft("pregnancy", id ?: "new")
                _pregnancyForm.value = if (draft != null) Json.decodeFromString<PregnancyForm>(draft) else {
                    val entity = id?.let { repository.pregnancy(it) }
                    if (entity != null) PregnancyForm(entity.id, entity.title, entity.lmpDate.orEmpty(), entity.confirmedEdd.orEmpty(), entity.hospital, entity.note) else PregnancyForm()
                }
                _formReady.value = true
            }.onFailure { channel.send(JournalEvent.Error("无法读取草稿，已保留原始资料")) }
        }.also { loadingForm = it }
    }

    fun updatePregnancy(form: PregnancyForm) {
        if (_pregnancyForm.value == form) return
        _pregnancyForm.value = form
        draftRevision++
        scheduleDraft()
    }

    fun editVisit(id: String?, pregnancyId: String, actual: Boolean = false): Job {
        val previousDraft = flushDraft()
        _formReady.value = false
        editorGeneration++; draftRevision = 0; persistedDraftRevision = 0
        loadingForm?.cancel(); draftJob?.cancel(); editing = if (actual) "actualVisit" else "visit"
        return viewModelScope.launch {
            previousDraft?.join()
            runCatching {
                val feature = if (actual) "actualVisit" else "visit"
                val key = id ?: "new:$pregnancyId"
                // Migrate old unscoped drafts only when their pregnancy matches this editor.
                if (!actual && id == null && repository.draft(feature, key) == null) {
                    repository.draft("visit", "new")?.let { legacy ->
                        if (Json.decodeFromString<VisitForm>(legacy).pregnancyId == pregnancyId)
                            repository.moveDraft("visit", "new", key, legacy)
                    }
                }
                val draft = repository.draft(feature, key)
                val restored = draft?.let { Json.decodeFromString<VisitForm>(it) }
                _visitForm.value = if (restored != null && restored.pregnancyId == pregnancyId) restored else {
                    val entity = id?.let { repository.visit(it) }
                    if (entity != null) VisitForm(entity.id, entity.pregnancyId, entity.scheduledDate, entity.scheduledTime.orEmpty(), entity.hospital, entity.items, entity.preparation, entity.actualDate ?: LocalDate.now().toString(), entity.advice,
                        entity.actualTime.orEmpty(), entity.actualHospital.orEmpty(), entity.actualResult.orEmpty())
                    else VisitForm(pregnancyId = pregnancyId, hospital = state.value.active?.hospital.orEmpty())
                }
                _formReady.value = true
            }.onFailure { channel.send(JournalEvent.Error("无法读取预约草稿")) }
        }.also { loadingForm = it }
    }

    fun updateVisit(form: VisitForm) {
        if (_visitForm.value == form) return
        _visitForm.value = form; draftRevision++; scheduleDraft()
    }

    private fun scheduleDraft() {
        if (!_formReady.value) return
        draftJob?.cancel()
        draftJob = viewModelScope.launch {
            delay(250)
            draftJob = null
            flushDraft()?.join()
        }
    }

    fun flushDraft(): Job? {
        if (!_formReady.value || _busy.value) return null
        if (draftRevision == persistedDraftRevision) return flushJob
        val feature = editing ?: return null
        val generation = editorGeneration
        val revision = draftRevision
        val (id, payload) = when (feature) {
            "preconceptionProfile" -> (_preconceptionProfileForm.value.id ?: "new") to Json.encodeToString(_preconceptionProfileForm.value)
            "pregnancy" -> (_pregnancyForm.value.id ?: "new") to Json.encodeToString(_pregnancyForm.value)
            "medicationPlan" -> (_medicationForm.value.id ?: "new:${_medicationForm.value.pregnancyId}") to Json.encodeToString(_medicationForm.value)
            "intake" -> _intakeForm.value.draftKey to Json.encodeToString(_intakeForm.value)
            "measurement" -> _measurementForm.value.draftKey to Json.encodeToString(_measurementForm.value)
            "journalEntry" -> _journalEntryForm.value.draftKey to Json.encodeToString(_journalEntryForm.value)
            "drug" -> _drugForm.value.draftKey to Json.encodeToString(_drugForm.value)
            "preconceptionPeriod" -> (_periodForm.value.id ?: "new:${_periodForm.value.ownerId}") to Json.encodeToString(_periodForm.value)
            "preconceptionObservation" -> (_observationForm.value.id ?: "new:${_observationForm.value.ownerId}") to Json.encodeToString(_observationForm.value)
            "preconceptionLh" -> (_lhTestForm.value.id ?: "new:${_lhTestForm.value.ownerId}") to Json.encodeToString(_lhTestForm.value)
            "preconceptionTemperature" -> (_temperatureForm.value.id ?: "new:${_temperatureForm.value.ownerId}") to Json.encodeToString(_temperatureForm.value)
            "preconceptionIntimate" -> (_intimateForm.value.id ?: "new:${_intimateForm.value.ownerId}") to Json.encodeToString(_intimateForm.value)
            "preconceptionPregnancyTest" -> (_pregnancyTestForm.value.id ?: "new:${_pregnancyTestForm.value.ownerId}") to Json.encodeToString(_pregnancyTestForm.value)
            "visit", "actualVisit" -> (_visitForm.value.id ?: "new:${_visitForm.value.pregnancyId}") to Json.encodeToString(_visitForm.value)
            else -> return null
        }
        draftJob?.cancel()
        val previous = flushJob
        return viewModelScope.launch {
            previous?.join()
            try {
                repository.saveDraft(feature, id, payload)
                if (editorGeneration == generation) persistedDraftRevision = maxOf(persistedDraftRevision, revision)
            }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { channel.send(JournalEvent.Error("草稿暂未保存，请返回编辑后重试")) }
        }.also { flushJob = it }
    }

    fun savePregnancy() = action {
        require(_formReady.value) { "请等待档案读取完成" }
        draftJob?.cancel()
        flushJob?.join()
        val f = _pregnancyForm.value
        val id = repository.savePregnancy(f.id, f.title, f.lmp.takeIf(String::isNotBlank)?.let(LocalDate::parse),
            f.edd.takeIf(String::isNotBlank)?.let(LocalDate::parse), f.hospital, f.note)
        select(id); editing = null; channel.send(JournalEvent.Saved)
    }

    fun saveVisit() = action {
        require(_formReady.value) { "请等待预约读取完成" }
        draftJob?.cancel()
        flushJob?.join()
        val f = _visitForm.value
        repository.saveVisit(f.id, f.pregnancyId, LocalDate.parse(f.date), f.time.takeIf(String::isNotBlank)?.let(LocalTime::parse), f.hospital, f.items, f.preparation)
        editing = null; channel.send(JournalEvent.Saved)
    }

    fun saveActualVisit() = action {
        require(_formReady.value) { "请等待记录读取完成" }
        draftJob?.cancel()
        flushJob?.join()
        val f = _visitForm.value
        repository.completeVisit(requireNotNull(f.id), LocalDate.parse(f.actualDate), f.advice,
            f.actualTime.takeIf(String::isNotBlank)?.let(LocalTime::parse), f.actualHospital, f.actualResult)
        editing = null
        channel.send(JournalEvent.Saved)
    }

    /** Follow-up keeps the same item and hospital but creates a new scheduled visit the user can edit. */
    fun schedulePreconceptionFollowUp(ownerId: String,date: LocalDate,items: String,hospital: String)=action {
        repository.saveVisit(null,ownerId,date,null,hospital,items,"")
        // A dedicated event lets the caller pop back to the visit list even while the save is still busy.
        channel.send(JournalEvent.FollowUpScheduled("已安排复查，可在待就诊中修改日期"))
    }

    fun cancelVisit(id: String, cancelled: Boolean) = action { repository.setVisitCancelled(id, cancelled) }

    fun setVisitReminder(id: String, date: String, time: String) = action {
        repository.setVisitReminder(id, date, time)
        channel.send(JournalEvent.Notice("提醒已设置"))
    }

    fun clearVisitReminder(id: String) = action {
        repository.clearVisitReminder(id)
        channel.send(JournalEvent.Notice("提醒已关闭"))
    }

    fun saveCustomReminder(id: String?, pregnancyId: String, title: String, note: String,
        startDate: String, localTime: String, repeat: String, endDate: String?) = action {
        repository.saveCustomReminder(id,pregnancyId,title,note,LocalDate.parse(startDate),LocalTime.parse(localTime),
            repeat,endDate?.takeIf { it.isNotBlank() }?.let(LocalDate::parse))
        channel.send(JournalEvent.Notice("提醒已保存"))
    }

    fun deleteCustomReminder(id: String) = action {
        repository.deleteCustomReminder(id)
        channel.send(JournalEvent.Notice("提醒已删除"))
    }

    /** Pausing keeps the reminder for later; the scheduler stops projecting it immediately. */
    fun setCustomReminderEnabled(id: String, enabled: Boolean) = action {
        repository.setCustomReminderEnabled(id, enabled)
        channel.send(JournalEvent.Notice(if (enabled) "提醒已恢复" else "提醒已暂停"))
    }

    /** Skips only today's occurrence; repeating reminders continue from the next eligible day. */
    fun skipCustomReminderToday(id: String) = action {
        repository.setCustomReminderSkipDate(id, LocalDate.now())
        channel.send(JournalEvent.Notice("今天不再提醒"))
    }

    /** 转入孕期：成功后切换到目标孕期首页；不会复制用药方案或提醒。 */
    fun convertPreconception(profileId: String,expectedRevision: Long,targetPregnancyId: String?,lmpDate: String?,
        title: String,effectiveDate: String)=action {
        val pregnancyId=repository.preconception.convertToPregnancy(profileId,expectedRevision,targetPregnancyId,
            lmpDate,title.takeIf {it.isNotBlank()},effectiveDate)
        select(pregnancyId)
        channel.send(JournalEvent.Converted("已转入孕期，备孕记录保留在原档案"))
    }

    /** 撤销只解除关联并恢复来源阶段，目标孕期与转入后新增记录都不删除。 */
    fun undoPreconceptionConversion(profileId: String,expectedRevision: Long,restoreStatus: String,effectiveDate: String)=action {
        repository.preconception.undoConversion(profileId,expectedRevision,restoreStatus,effectiveDate)
        channel.send(JournalEvent.ConversionUndone("已撤销关联；目标孕期与记录保留"))
    }
    fun clearCustomReminderSkip(id: String) = action {
        repository.setCustomReminderSkipDate(id, null)
        channel.send(JournalEvent.Notice("已取消跳过"))
    }

    fun rebuildReminders() = viewModelScope.launch {
        try {
            val result = reminderScheduler.get().rebuild()
            channel.send(JournalEvent.Notice("已重建未来7天提醒：${result.scheduled}项"))
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { channel.send(JournalEvent.Error("提醒重建失败，稍后会自动重试")) }
    }

    fun sendTestReminder() = viewModelScope.launch {
        val shown = runCatching { reminderScheduler.get().postTest() }.getOrDefault(false)
        channel.send(if (shown) JournalEvent.Notice("测试通知已发送") else JournalEvent.Error("通知权限未开启，请在系统设置中允许通知"))
    }

    fun setReminderTypeEnabled(visits: Boolean?, enabled: Boolean) {
        runCatching { if (visits == null) reminderScheduler.get().setMedicationsEnabled(enabled) else reminderScheduler.get().setVisitsEnabled(enabled) }
    }
    fun notificationsAllowed(): Boolean = runCatching { reminderScheduler.get().notificationPermissionGranted() }.getOrDefault(false)
    fun exactRemindersAllowed(): Boolean = runCatching { reminderScheduler.get().exactAllowed() }.getOrDefault(false)
    fun visitsReminderEnabled(): Boolean = runCatching { reminderScheduler.get().visitsEnabled() }.getOrDefault(true)
    fun medicationsReminderEnabled(): Boolean = runCatching { reminderScheduler.get().medicationsEnabled() }.getOrDefault(true)
    private fun requestReminderRebuild() { runCatching { reminderScheduler.get().requestRebuild() } }

    /** Local edits mark the vault dirty; the unique worker coalesces bursts into one upload. */
    private fun requestCloudBackup() {
        if (!cloudBackupDelegate.isInitialized()) return
        runCatching {
            val access = cloudBackupAccess.get()
            if (access.scheduler().autoActive) access.scheduleAuto()
        }
    }

    fun changeStatus(id: String, status: String) = action { repository.setPregnancyStatus(id, status) }

    private fun action(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try { block() }
            catch (_: java.time.format.DateTimeParseException) { channel.send(JournalEvent.Error("日期或时间格式不正确")) }
            catch (e: IllegalArgumentException) { channel.send(JournalEvent.Error(e.message ?: "请检查填写内容")) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { channel.send(JournalEvent.Error("保存失败，已保留现有资料，请稍后重试")) }
            finally { _busy.value = false; requestReminderRebuild(); requestCloudBackup() }
        }
    }
}