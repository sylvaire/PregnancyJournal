package cn.yunji.journal.data

import cn.yunji.journal.core.database.*
import cn.yunji.journal.domain.PreconceptionRules as Rules
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.security.MessageDigest
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** All edits share the same transaction gate as legacy records and backup capture. */
class PreconceptionRepository(private val db: JournalDatabase,private val clock: Clock,
    private val localZone: ZoneId=ZoneId.systemDefault()) {
    private val dao=db.preconceptionDao()
    private val journal=db.journalDao()
    private val json=Json {encodeDefaults=true}
    val profiles get()=dao.profiles()
    suspend fun profile(id: String)=dao.profile(id)
    fun periods(id: String)=dao.observePeriods(id)
    fun observations(id: String)=dao.observeObservations(id)
    fun lhTests(id: String)=dao.observeLhTests(id)
    fun temperatures(id: String)=dao.observeTemperatures(id)
    fun primaries(id: String)=dao.primaries(id)
    fun intimates(id: String)=dao.observeIntimates(id)
    fun pregnancyTests(id: String)=dao.observePregnancyTests(id)
    suspend fun periodRecord(id: String)=dao.period(id)
    suspend fun observationRecord(id: String)=dao.observation(id)
    suspend fun lhTestRecord(id: String)=dao.lhTest(id)
    suspend fun temperatureRecord(id: String)=dao.temperature(id)
    suspend fun intimateRecord(id: String)=dao.intimate(id)
    suspend fun pregnancyTestRecord(id: String)=dao.pregnancyTest(id)
    fun attachments(kind: String,recordId: String)=dao.observeAttachments(kind,recordId)

    /**
     * Shares an already encrypted file with another record in the same archive: only a link row is added,
     * so replacing or removing one record's view never rewrites the single stored original.
     */
    suspend fun linkAttachment(kind: String,recordId: String,attachmentId: String): String {
        identifier(kind);identifier(recordId);identifier(attachmentId)
        require(kind in Rules.recordKinds) {"记录类型无效"}
        return db.journalWrite {
            val owner=requireNotNull(recordOwner(kind,recordId)) {"请先保存记录"}
            require(dao.profile(owner)?.let {it.deletedAt==null}==true) {"备孕档案不可用"}
            val attachment=requireNotNull(journal.attachment(attachmentId)) {"资料不存在"}
            require(attachment.deletedAt==null) {"资料已删除"}
            val currentOwner=attachment.preconceptionRecordId
            if(currentOwner!=null) {
                val currentKind=requireNotNull(attachment.preconceptionKind)
                require(recordOwner(currentKind,currentOwner)==owner) {"不能关联其他档案的资料"}
            } else require(attachment.visitId==null && attachment.medicationId==null) {"不能关联其他档案的资料"}
            dao.attachmentLink(kind,recordId,attachmentId)?.let {
                if(it.deletedAt==null)return@journalWrite attachmentId
                dao.putAttachmentLink(it.copy(deletedAt=null,createdAt=clock.millis()))
                return@journalWrite attachmentId
            }
            dao.putAttachmentLink(PreconceptionAttachmentLink(kind,recordId,owner,attachmentId,
                dao.attachmentLinks(kind,recordId).size,clock.millis()))
            attachmentId
        }
    }

    /** Removing a link never deletes the encrypted original; other records keep their own links. */
    suspend fun unlinkAttachment(kind: String,recordId: String,attachmentId: String,expectedRevision: Long?=null) {
        identifier(kind);identifier(recordId);identifier(attachmentId)
        db.journalWrite {
            val link=requireNotNull(dao.attachmentLink(kind,recordId,attachmentId)) {"资料关联不存在"}
            require(link.deletedAt==null) {"资料关联已移除"}
            val owner=requireNotNull(recordOwner(kind,recordId)) {"记录不存在"}
            require(link.ownerId==owner) {"资料关联不属于此档案"}
            if(expectedRevision!=null)require(expectedRevision==link.createdAt) {"资料关联已变化，请重新打开"}
            dao.putAttachmentLink(link.copy(deletedAt=clock.millis()))
        }
    }
    private fun today()=LocalDate.now(clock.withZone(localZone))
    private fun identifier(value: String) {require(Regex("[A-Za-z0-9_-]{1,160}").matches(value)) {"记录标识无效，请重新打开页面"}}
    private fun hash(value: String)=MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") {"%02x".format(it)}

    suspend fun createProfile(title: String,startDate: String,note: String="",requestId: String=UUID.randomUUID().toString()): String {
        identifier(requestId)
        val name=Rules.text(title,100,true);val date=Rules.date(startDate,today()).toString();val memo=Rules.text(note,4000)
        val payload=hash(buildJsonObject {put("kind","PROFILE");put("title",name);put("start",date);put("note",memo)}.toString())
        return db.journalWrite {
            dao.request(requestId)?.let {
                require(it.kind=="PROFILE" && it.payloadHash==payload) {"这次保存请求的内容已改变，请重新保存"}
                return@journalWrite it.recordId
            }
            val id=UUID.randomUUID().toString();val now=clock.millis()
            journal.insertCareProfile(CareProfileEntity(id,"PRECONCEPTION"))
            dao.putProfile(PreconceptionProfileEntity(id,name,date,memo,createdAt=now,updatedAt=now))
            dao.insertStage(PreconceptionStageHistoryEntity(UUID.randomUUID().toString(),id,null,"ONGOING",date,now))
            journal.recordChange(ChangeEntity(entityType="preconceptionProfile",entityId=id,revision=1,operation="UPSERT",createdAt=now))
            dao.insertRequest(PreconceptionRequestEntity(requestId,id,"PROFILE",id,payload,now))
            journal.clearDraft("preconceptionProfile","new")
            id
        }
    }

    suspend fun updateProfile(id: String,expectedRevision: Long,title: String,startDate: String,note: String,
        requestId: String=UUID.randomUUID().toString()): String {
        identifier(id);identifier(requestId)
        val name=Rules.text(title,100,true);val date=Rules.date(startDate,today()).toString();val memo=Rules.text(note,4000)
        val payload=hash(buildJsonObject {put("id",id);put("revision",expectedRevision);put("title",name);put("start",date);put("note",memo)}.toString())
        return db.journalWrite {
            val old=requireNotNull(dao.profile(id)) {"备孕档案不存在"}
            require(old.deletedAt==null && journal.careProfile(id)?.kind=="PRECONCEPTION") {"备孕档案不可用"}
            dao.request(requestId)?.let {
                require(it.ownerId==id && it.kind=="PROFILE_EDIT" && it.payloadHash==payload) {"这次保存请求的内容已改变，请重新保存"}
                return@journalWrite it.recordId
            }
            require(old.revision==expectedRevision && old.revision<Long.MAX_VALUE) {"档案已修改，请重新载入后再保存"}
            val now=clock.millis();val changed=old.copy(title=name,startDate=date,note=memo,updatedAt=now,revision=old.revision+1)
            dao.putProfile(changed)
            journal.recordChange(ChangeEntity(entityType="preconceptionProfile",entityId=id,revision=changed.revision,operation="UPSERT",createdAt=now))
            dao.insertRequest(PreconceptionRequestEntity(requestId,id,"PROFILE_EDIT",id,payload,now))
            journal.clearDraft("preconceptionProfile",id)
            id
        }
    }

    suspend fun changeStatus(id: String,expectedRevision: Long,status: String,effectiveDate: String,
        requestId: String=UUID.randomUUID().toString()): String {
        identifier(id);identifier(requestId);val date=Rules.date(effectiveDate,today()).toString()
        require(status in setOf("ONGOING","PAUSED","ENDED")) {"请选择有效档案状态"}
        val payload=hash(buildJsonObject {put("id",id);put("revision",expectedRevision);put("status",status);put("effectiveDate",date)}.toString())
        return db.journalWrite {
            val old=requireNotNull(dao.profile(id)) {"备孕档案不存在"}
            require(old.deletedAt==null && journal.careProfile(id)?.kind=="PRECONCEPTION") {"备孕档案不可用"}
            dao.request(requestId)?.let {
                require(it.ownerId==id && it.kind=="PROFILE_STAGE" && it.payloadHash==payload) {"这次操作请求已改变，请重新打开"}
                return@journalWrite id
            }
            require(old.revision==expectedRevision && old.revision<Long.MAX_VALUE) {"档案状态已改变，请重新打开"}
            val allowed=when(old.status) {"ONGOING"->setOf("PAUSED","ENDED");"PAUSED"->setOf("ONGOING","ENDED");"ENDED"->setOf("ONGOING");else->emptySet()}
            require(status in allowed) {"此档案不能执行该状态操作"}
            require(!LocalDate.parse(date).isBefore(LocalDate.parse(old.startDate))) {"阶段日期不能早于备孕开始日期"}
            val now=clock.millis();val changed=old.copy(status=status,updatedAt=now,revision=old.revision+1)
            dao.putProfile(changed)
            // A fresh stage identity also invalidates any earlier reminder opt-in when resuming.
            dao.insertStage(PreconceptionStageHistoryEntity(UUID.randomUUID().toString(),id,old.status,status,date,now))
            journal.recordChange(ChangeEntity(entityType="preconceptionProfile",entityId=id,revision=changed.revision,operation="STAGE",createdAt=now))
            dao.insertRequest(PreconceptionRequestEntity(requestId,id,"PROFILE_STAGE",id,payload,now))
            id
        }
    }


    /**
     * 转入孕期：新建或关联目标孕期，并把来源档案标记为 CONVERTED。
     * 不迁移任何备孕记录、不复制用药方案与提醒；同一请求重复确认不重复建档案。
     */
    suspend fun convertToPregnancy(id: String,expectedRevision: Long,targetPregnancyId: String?,lmpDate: String?,
        title: String?,effectiveDate: String,requestId: String=UUID.randomUUID().toString()): String {
        identifier(id);identifier(requestId)
        val date=Rules.date(effectiveDate,today()).toString()
        val target=targetPregnancyId?.takeIf {it.isNotBlank()}
        val name=Rules.text(title?:"",100,false)
        val lmp=lmpDate?.takeIf {it.isNotBlank()}?.let {Rules.date(it,today()).toString()}
        val payload=hash(buildJsonObject {put("id",id);put("revision",expectedRevision);put("target",target?:"");
            put("lmp",lmp?:"");put("title",name);put("date",date)}.toString())
        return db.journalWrite {
            dao.request(requestId)?.let {
                require(it.ownerId==id && it.kind=="PROFILE_CONVERT" && it.payloadHash==payload) {"这次操作请求已改变，请重新打开"}
                return@journalWrite requireNotNull(it.recordId)
            }
            val old=requireNotNull(dao.profile(id)) {"备孕档案不存在"}
            require(old.deletedAt==null && journal.careProfile(id)?.kind=="PRECONCEPTION") {"备孕档案不可用"}
            require(old.revision==expectedRevision && old.revision<Long.MAX_VALUE) {"档案状态已改变，请重新打开"}
            require(old.status in setOf("ONGOING","PAUSED")) {"只用进行中或已暂停的档案可以转入孕期"}
            require(!LocalDate.parse(date).isBefore(LocalDate.parse(old.startDate))) {"转入日期不能早于备孕开始日期"}
            // 末次月经只能来自本档案已记录的实际开始，避免用点滴出血或推算日期自动填充。
            if(lmp!=null && dao.activePeriods(id).none {it.startDate==lmp})
                throw IllegalArgumentException("末次月经需选择本档案已记录的实际开始日期")
            val now=clock.millis()
            val pregnancyId=if(target==null) {
                val newId=UUID.randomUUID().toString()
                journal.insertCareProfile(CareProfileEntity(newId,"PREGNANCY"))
                journal.putPregnancy(PregnancyEntity(id=newId,title=name.ifBlank {(old.title+"的孕期").take(100)},lmpDate=lmp,
                    hospital="",note="",status="ONGOING",createdAt=now,updatedAt=now))
                journal.recordChange(ChangeEntity(entityType="pregnancy",entityId=newId,revision=1,
                    operation="UPSERT",createdAt=now))
                newId
            } else {
                val pregnancy=requireNotNull(journal.pregnancy(target)) {"目标孕期不存在"}
                require(pregnancy.deletedAt==null) {"目标孕期已删除"}
                require(journal.careProfile(target)?.kind=="PREGNANCY") {"目标档案不是孕期档案"}
                require(dao.conversionsInto(target).none {it.id!=id}) {"该孕期已被其他备孕档案关联，请先处理原关联"}
                target
            }
            val updated=old.copy(status="CONVERTED",convertedPregnancyId=pregnancyId,updatedAt=now,revision=old.revision+1)
            dao.putProfile(updated)
            dao.insertStage(PreconceptionStageHistoryEntity(UUID.randomUUID().toString(),id,old.status,"CONVERTED",date,now,
                note="转入孕期"))
            journal.recordChange(ChangeEntity(entityType="preconceptionProfile",entityId=id,revision=updated.revision,
                operation="UPSERT",createdAt=now))
            dao.insertRequest(PreconceptionRequestEntity(requestId,id,"PROFILE_CONVERT",pregnancyId,payload,now))
            pregnancyId
        }
    }

    /**
     * 撤销转孕期：只解除关联并恢复来源档案阶段，不删除目标孕期或任何已新增记录。
     */
    suspend fun undoConversion(id: String,expectedRevision: Long,restoreStatus: String,effectiveDate: String,
        requestId: String=UUID.randomUUID().toString()): String {
        identifier(id);identifier(requestId)
        require(restoreStatus in setOf("ONGOING","PAUSED","ENDED")) {"请选择恢复后的阶段"}
        val date=Rules.date(effectiveDate,today()).toString()
        val payload=hash(buildJsonObject {put("id",id);put("revision",expectedRevision);
            put("status",restoreStatus);put("date",date)}.toString())
        return db.journalWrite {
            dao.request(requestId)?.let {
                require(it.ownerId==id && it.kind=="PROFILE_UNCONVERT" && it.payloadHash==payload) {"这次操作请求已改变，请重新打开"}
                return@journalWrite id
            }
            val old=requireNotNull(dao.profile(id)) {"备孕档案不存在"}
            require(old.deletedAt==null) {"备孕档案已删除"}
            require(old.revision==expectedRevision) {"档案状态已改变，请重新打开"}
            require(old.status=="CONVERTED") {"只有已转孕期的档案可以撤销关联"}
            require(!LocalDate.parse(date).isBefore(LocalDate.parse(old.startDate))) {"撤销日期不能早于备孕开始日期"}
            val now=clock.millis()
            val updated=old.copy(status=restoreStatus,convertedPregnancyId=null,updatedAt=now,revision=old.revision+1)
            dao.putProfile(updated)
            dao.insertStage(PreconceptionStageHistoryEntity(UUID.randomUUID().toString(),id,old.status,restoreStatus,date,now,
                note="撤销转孕期"))
            journal.recordChange(ChangeEntity(entityType="preconceptionProfile",entityId=id,revision=updated.revision,
                operation="UPSERT",createdAt=now))
            dao.insertRequest(PreconceptionRequestEntity(requestId,id,"PROFILE_UNCONVERT",id,payload,now))
            id
        }
    }
    private data class Stamp(val id: String,val createdAt: Long,val updatedAt: Long,val revision: Long)
    private suspend fun save(context: PreconceptionSave,kind: String,payload: String,
        read: suspend (String)->PreconceptionOwnedRecord?,write: suspend (Stamp)->Unit): String = db.journalWrite {
        identifier(context.ownerId);identifier(context.requestId);context.recordId?.let(::identifier)
        val owner=requireNotNull(dao.profile(context.ownerId)) {"请先创建备孕档案"}
        require(journal.careProfile(owner.id)?.kind=="PRECONCEPTION" && owner.deletedAt==null) {"备孕档案不可用"}
        val fingerprint=hash(json.encodeToString(context)+"\n"+kind+"\n"+payload)
        dao.request(context.requestId)?.let {
            require(it.ownerId==owner.id && it.kind==kind && it.payloadHash==fingerprint) {"这次保存请求的内容已改变，请重新保存"}
            return@journalWrite it.recordId
        }
        require(owner.status in Rules.stages) {"档案状态无效"}
        require(owner.status !in setOf("ENDED","CONVERTED") || context.historyEdit) {"请从历史补记或更正入口保存"}
        val old=context.recordId?.let {requireNotNull(read(it)) {"记录已不存在，请重新打开"}}
        if(old==null)require(context.expectedRevision==null) {"新记录不能携带旧修订号"}
        else {
            require(old.ownerId==owner.id && old.deletedAt==null) {"记录不属于此档案或已删除"}
            require(context.expectedRevision==old.revision && old.revision<Long.MAX_VALUE) {"记录已修改，请重新打开后再保存"}
        }
        val now=clock.millis();val stamp=Stamp(old?.id ?: UUID.randomUUID().toString(),old?.createdAt ?: now,now,(old?.revision ?: 0)+1)
        write(stamp)
        journal.recordChange(ChangeEntity(entityType="ttc$kind",entityId=stamp.id,revision=stamp.revision,operation="UPSERT",createdAt=now))
        dao.insertRequest(PreconceptionRequestEntity(context.requestId,owner.id,kind,stamp.id,fingerprint,now))
        stamp.id
    }

    suspend fun savePeriod(context: PreconceptionSave,data: PeriodData): String {
        val start=Rules.date(data.startDate,today());val end=data.endDate?.takeIf {it.isNotBlank()}?.let {Rules.date(it,today())}
        Rules.period(start,end);val note=Rules.text(data.note,4000)
        return save(context,"PERIOD",json.encodeToString(data),dao::period) {s->
            val others=dao.activePeriods(context.ownerId).filter {it.id!=context.recordId}
            // Only one unfinished interval may stay open; later recording must not silently create a second one.
            require(end!=null || others.none {it.endDate.isNullOrBlank()}) {"已有未结束的月经记录，请先记录结束日期"}
            require(others.none {
                Rules.overlaps(start,end,LocalDate.parse(it.startDate),it.endDate?.let(LocalDate::parse))
            }) {"日期与已有月经记录重叠，请更正日期或编辑原记录"}
            dao.putPeriod(MenstrualPeriodEntity(s.id,context.ownerId,start.toString(),end?.toString(),note,s.createdAt,s.updatedAt,s.revision))
        }
    }
    suspend fun saveObservation(context: PreconceptionSave,data: ObservationData): String {
        val date=Rules.date(data.date,today()).toString();val note=Rules.text(data.note,4000)
        Rules.observation(data.flow,data.pain,data.spotting,note)
        return save(context,"OBSERVATION",json.encodeToString(data),dao::observation) {s->
            require(dao.observationForDay(context.ownerId,date)?.let {it.id==context.recordId}!=false) {"这一天已有观察，请打开原记录更正"}
            dao.putObservation(DailyObservationEntity(s.id,context.ownerId,date,date,data.flow,data.pain,data.spotting,note,s.createdAt,s.updatedAt,s.revision))
        }
    }
    suspend fun saveLhTest(context: PreconceptionSave,data: LhTestData): String {
        val moment=Rules.moment(data.date,data.time,data.zoneId,data.offsetSeconds,clock)
        require(data.result in Rules.lhResults) {"请填写本次试纸判读结果"}
        val note=Rules.text(data.note,4000)
        return save(context,"LH",json.encodeToString(data),dao::lhTest) {s->
            dao.putLhTest(LhTestEntity(s.id,context.ownerId,moment.date.toString(),moment.time.toString(),moment.zone.id,
                moment.offset.totalSeconds,moment.epochMillis,requireNotNull(data.result),note,s.createdAt,s.updatedAt,s.revision))
        }
    }
    suspend fun saveTemperature(context: PreconceptionSave,data: TemperatureData): String {
        val moment=Rules.moment(data.date,data.time,data.zoneId,data.offsetSeconds,clock)
        val value=Rules.decimal(data.value,3,2,true);val factors=Rules.temperatureFactors(data.factors,data.otherFactor)
        val other=Rules.text(data.otherFactor,200);val note=Rules.text(data.note,4000)
        return save(context,"TEMPERATURE",json.encodeToString(data.copy(factors=data.factors?.toSortedSet())),dao::temperature) {s->
            val previous=dao.temperature(s.id)
            val wasPrimary=previous?.let {dao.primary(it.ownerId,it.localDate)?.recordId==it.id} ?: false
            // Remove the composite FK before changing this record's date.
            dao.clearPrimaryForRecord(s.id)
            dao.putTemperature(BasalTemperatureEntity(s.id,context.ownerId,moment.date.toString(),moment.time.toString(),moment.zone.id,
                moment.offset.totalSeconds,moment.epochMillis,value,factors=factors,otherFactor=other,note=note,
                createdAt=s.createdAt,updatedAt=s.updatedAt,revision=s.revision))
            if(data.makePrimary || wasPrimary && previous?.localDate==moment.date.toString())
                dao.putPrimary(TemperaturePrimaryEntity(context.ownerId,moment.date.toString(),s.id))
        }
    }
    suspend fun saveIntimate(context: PreconceptionSave,data: IntimateData): String {
        val moment=data.time?.takeIf {it.isNotBlank()}?.let {Rules.moment(data.date,it,requireNotNull(data.zoneId) {"请选择记录时区"},data.offsetSeconds,clock)}
        val date=moment?.date ?: Rules.date(data.date,today());val note=Rules.text(data.note,4000)
        require(moment!=null || data.offsetSeconds==null) {"未填写时刻时不能保存时区偏移"}
        return save(context,"INTIMATE",json.encodeToString(data),dao::intimate) {s->
            dao.putIntimate(IntimateRecordEntity(s.id,context.ownerId,date.toString(),moment?.time?.toString(),moment?.zone?.id,
                moment?.offset?.totalSeconds,moment?.epochMillis,note,s.createdAt,s.updatedAt,s.revision))
        }
    }
    suspend fun savePregnancyTest(context: PreconceptionSave,data: PregnancyTestData): String {
        val moment=Rules.moment(data.date,data.time,data.zoneId,data.offsetSeconds,clock);val note=Rules.text(data.note,4000)
        require(data.method in setOf("STRIP","BLOOD")) {"请选择检验方式"}
        val lab=if(data.method=="BLOOD")Rules.labValue(requireNotNull(data.value) {"请填写报告数值"},data.comparator) else null
        val metric=if(lab!=null)Rules.text(data.metric.orEmpty(),100,true) else null
        val unit=if(lab!=null)Rules.text(data.unit.orEmpty(),40,true) else null
        val reference=data.referenceRange?.let {Rules.text(it,1000)}
        if(lab==null) {
            require(data.result in Rules.stripResults) {"请填写本次验孕结果"}
            require(data.metric==null && data.value==null && data.unit==null && data.comparator==null && data.referenceRange==null) {"试纸记录不能包含血液检验字段"}
        }else require(data.result==null) {"血液检验保留报告数值，不填写试纸结果"}
        return save(context,"PREGNANCY_TEST",json.encodeToString(data),dao::pregnancyTest) {s->
            dao.putPregnancyTest(PregnancyTestEntity(s.id,context.ownerId,moment.date.toString(),moment.time.toString(),moment.zone.id,
                moment.offset.totalSeconds,moment.epochMillis,data.method,data.result,metric,lab?.comparator,lab?.decimal,unit,
                reference,note,s.createdAt,s.updatedAt,s.revision))
        }
    }

    /**
     * Soft delete for one owned record. The record keeps its identity, revision history and original values,
     * so an accidental delete never rewrites the user's dates or values; only its seating in lists changes.
     */
    suspend fun deleteRecord(kind: String,id: String,expectedRevision: Long,requestId: String=java.util.UUID.randomUUID().toString()): String {
        identifier(id);identifier(requestId)
        require(kind in Rules.recordKinds) {"记录类型无效"}
        return db.journalWrite {
            dao.request(requestId)?.let {
                require(it.recordId==id && it.kind=="DELETE_$kind") {"这次删除请求已改变，请重新打开"}
                return@journalWrite id
            }
            val now=clock.millis()
            val owner=requireNotNull(recordOwner(kind,id)) {"记录不存在"}
            val currentRevision=requireNotNull(recordRevision(kind,id)) {"记录不存在"}
            require(currentRevision==expectedRevision && expectedRevision<Long.MAX_VALUE) {"记录已修改，请重新打开后再删除"}
            // B08: a deleted record enters the global trash as its own batch, restorable and purgeable.
            val batch=DeletionBatchEntity(UUID.randomUUID().toString(),kind,id,now)
            journal.putDeletionBatch(batch)
            when(kind) {
                "PERIOD"->{val record=requireNotNull(dao.period(id));dao.putPeriod(record.copy(deletedAt=now,deletionBatchId=batch.id,revision=record.revision+1))}
                // Clearing activeDate releases the (owner,date) uniqueness so the day can be recorded again.
                "OBSERVATION"->{val record=requireNotNull(dao.observation(id));dao.putObservation(record.copy(activeDate=null,deletedAt=now,deletionBatchId=batch.id,revision=record.revision+1))}
                "LH"->{val record=requireNotNull(dao.lhTest(id));dao.putLhTest(record.copy(deletedAt=now,deletionBatchId=batch.id,revision=record.revision+1))}
                "TEMPERATURE"->{val record=requireNotNull(dao.temperature(id));dao.clearPrimaryForRecord(id)
                    dao.putTemperature(record.copy(deletedAt=now,deletionBatchId=batch.id,revision=record.revision+1))}
                "INTIMATE"->{val record=requireNotNull(dao.intimate(id));dao.putIntimate(record.copy(deletedAt=now,deletionBatchId=batch.id,revision=record.revision+1))}
                else->{val record=requireNotNull(dao.pregnancyTest(id));dao.putPregnancyTest(record.copy(deletedAt=now,deletionBatchId=batch.id,revision=record.revision+1))}
            }
            journal.recordChange(ChangeEntity(entityType="ttc$kind",entityId=id,revision=expectedRevision+1,operation="DELETE",createdAt=now))
            dao.insertRequest(PreconceptionRequestEntity(requestId,owner,"DELETE_$kind",id,hash("DELETE|$kind|$id|$expectedRevision"),now))
            // Deleting a record hides its own file links; the encrypted originals stay for other links.
            dao.attachmentLinks(kind,id).forEach {if(it.deletedAt==null)dao.putAttachmentLink(it.copy(deletedAt=now))}
            // Documents exclusively owned by this record follow it into the trash; shared originals stay
            // untouched so other records' links never lose their file.
            journal.attachmentsForRecord(kind,id).filter {it.deletedAt==null}.forEach {document ->
                val shared=dao.linksFor(document.id).any {it.recordId!=id && it.deletedAt==null}
                if(!shared) {
                    journal.putAttachment(document.copy(deletedAt=now,deletionBatchId=batch.id,revision=document.revision+1))
                    journal.importJob(document.id)?.let {job->journal.putImportJob(job.copy(state="DELETED",phase="DONE",error=null))}
                }
            }
            id
        }
    }

    private suspend fun recordOwner(kind: String,id: String): String? = when(kind) {
        "PERIOD"->requireNotNull(dao.period(id)).ownerId
        "OBSERVATION"->requireNotNull(dao.observation(id)).ownerId
        "LH"->requireNotNull(dao.lhTest(id)).ownerId
        "TEMPERATURE"->requireNotNull(dao.temperature(id)).ownerId
        "INTIMATE"->requireNotNull(dao.intimate(id)).ownerId
        else->requireNotNull(dao.pregnancyTest(id)).ownerId
    }

    private suspend fun recordRevision(kind: String,id: String): Long? = when(kind) {
        "PERIOD"->dao.period(id)?.revision
        "OBSERVATION"->dao.observation(id)?.revision
        "LH"->dao.lhTest(id)?.revision
        "TEMPERATURE"->dao.temperature(id)?.revision
        "INTIMATE"->dao.intimate(id)?.revision
        else->dao.pregnancyTest(id)?.revision
    }
}