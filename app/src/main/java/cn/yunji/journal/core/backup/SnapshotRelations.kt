package cn.yunji.journal.core.backup

/** Linear graph checks before staging a database. Content/enum/file authentication follows separately. */
object SnapshotRelations {
    private val identifiers=Regex("[A-Za-z0-9_-]{1,160}")
    private val hashes=Regex("[0-9a-f]{64}")
    private val decimals=Regex("[0-9]{1,12}(\\.[0-9]{1,6})?")
    fun validate(s: LogicalSnapshot) {
        require(s.formatVersion==1 && s.schemaVersion in LogicalSnapshot.OLDEST_READABLE_SCHEMA..LogicalSnapshot.SCHEMA_VERSION) {"不支持的备份版本"}
        require(s.writerSequence>0 && s.capturedSequence>=0 && s.createdAt>=0)
        val groups=listOf(s.pregnancies,s.dateRevisions,s.visits,s.attachments,s.deletionBatches,s.medications,s.plans,s.occurrences,s.intakes,s.definitions,s.measurements,s.values,s.entries,s.customReminders,
            s.preconceptionProfiles,s.preconceptionStageHistory,s.periods,s.observations,s.lhTests,s.temperatures,s.temperaturePrimaries,s.intimates,s.pregnancyTests,s.preconceptionAttachmentLinks)
        require(groups.sumOf {it.size.toLong()}<=200_000) {"备份记录数量超过限制"}
        listOf(s.vaultId,s.snapshotId,s.writerId).forEach(::id)
        fun <T> index(rows: List<T>,key: (T)->String): Map<String,T> {
            val result=HashMap<String,T>()
            rows.forEach {row->val name=key(row);id(name);require(result.put(name,row)==null) {"备份记录标识重复"}}
            return result
        }
        val pregnancies=index(s.pregnancies){it.id};val dates=index(s.dateRevisions){it.id};val visits=index(s.visits){it.id}
        index(s.customReminders){it.id}
        val files=index(s.attachments){it.id};val batches=index(s.deletionBatches){it.id};val drugs=index(s.medications){it.id}
        val plans=index(s.plans){it.id};val points=index(s.occurrences){it.id};val definitions=index(s.definitions){it.id}
        val measures=index(s.measurements){it.id};index(s.intakes){it.id};index(s.entries){it.id}
        // Preconception archives are care roots too: shared rows may be owned by either kind.
        val profiles=index(s.preconceptionProfiles){it.id}
        val stages=index(s.preconceptionStageHistory){it.id}
        val periods=index(s.periods){it.id};val observations=index(s.observations){it.id}
        val lhTests=index(s.lhTests){it.id};val temperatures=index(s.temperatures){it.id}
        val intimates=index(s.intimates){it.id};val pregnancyTests=index(s.pregnancyTests){it.id}
        require(s.temperaturePrimaries.map {it.ownerId to it.localDate}.distinct().size==s.temperaturePrimaries.size) {"体温主记录重复"}
        require(s.preconceptionAttachmentLinks.map {Triple(it.kind,it.recordId,it.attachmentId)}.distinct().size==s.preconceptionAttachmentLinks.size) {"资料关联重复"}
        fun owner(value: String): Boolean = value in pregnancies || value in profiles
        fun batch(value: String?) {require(value==null || value in batches) {"删除批次引用缺失"}}
        s.pregnancies.forEach {batch(it.deletionBatchId)}
        s.preconceptionProfiles.forEach {batch(it.deletionBatchId)
            require(it.status in setOf("ONGOING","PAUSED","ENDED","CONVERTED")) {"备孕档案状态无效"}
            require(it.convertedPregnancyId==null || it.convertedPregnancyId in pregnancies) {"转孕期目标缺失"}
            require((it.status=="CONVERTED")==(it.convertedPregnancyId!=null)) {"转孕期状态与目标不一致"}}
        s.preconceptionStageHistory.forEach {require(it.ownerId in profiles) {"阶段历史缺少档案"}}
        s.periods.forEach {require(it.ownerId in profiles) {"月经记录缺少档案"};batch(it.deletionBatchId)}
        s.observations.forEach {require(it.ownerId in profiles) {"观察记录缺少档案"};batch(it.deletionBatchId)}
        s.lhTests.forEach {require(it.ownerId in profiles) {"试纸记录缺少档案"};batch(it.deletionBatchId)}
        s.temperatures.forEach {require(it.ownerId in profiles) {"体温记录缺少档案"};batch(it.deletionBatchId)}
        s.temperaturePrimaries.forEach {row->
            require(row.ownerId in profiles) {"体温主记录缺少档案"}
            require(temperatures[row.recordId]?.let {it.ownerId==row.ownerId && it.localDate==row.localDate}==true) {"体温主记录与实测不匹配"}}
        s.intimates.forEach {require(it.ownerId in profiles) {"隐私记录缺少档案"};batch(it.deletionBatchId)}
        s.pregnancyTests.forEach {require(it.ownerId in profiles) {"验孕记录缺少档案"};batch(it.deletionBatchId)}
        fun recordExists(kind: String,recordId: String): Boolean = when(kind) {
            "PERIOD"->periods[recordId]!=null;"OBSERVATION"->observations[recordId]!=null;"LH"->lhTests[recordId]!=null
            "TEMPERATURE"->temperatures[recordId]!=null;"INTIMATE"->intimates[recordId]!=null
            "PREGNANCY_TEST"->pregnancyTests[recordId]!=null;else->false }
        fun recordOwner(kind: String,recordId: String): String? = when(kind) {
            "PERIOD"->periods[recordId]?.ownerId;"OBSERVATION"->observations[recordId]?.ownerId;"LH"->lhTests[recordId]?.ownerId
            "TEMPERATURE"->temperatures[recordId]?.ownerId;"INTIMATE"->intimates[recordId]?.ownerId
            "PREGNANCY_TEST"->pregnancyTests[recordId]?.ownerId;else->null }
        s.preconceptionAttachmentLinks.forEach {row->
            require(row.kind in setOf("PERIOD","OBSERVATION","LH","TEMPERATURE","INTIMATE","PREGNANCY_TEST")) {"资料关联类型无效"}
            require(row.ownerId in profiles) {"资料关联缺少档案"}
            require(recordExists(row.kind,row.recordId) && recordOwner(row.kind,row.recordId)==row.ownerId) {"资料关联指向无效记录"}
            require(row.ordinal>=0) {"资料关联顺序无效"}
            require(files[row.attachmentId]?.let {it.preconceptionKind==row.kind && it.preconceptionRecordId==row.recordId}==true) {"资料关联与原件归属不一致"}}
        s.dateRevisions.forEach {require(owner(it.pregnancyId))}
        s.visits.forEach {row->require(owner(row.pregnancyId))
            require(row.dateRevisionId==null || dates[row.dateRevisionId]?.pregnancyId==row.pregnancyId)
            require(row.coverAttachmentId==null || files[row.coverAttachmentId]?.let {it.visitId==row.id && it.deletedAt==null}==true)
            batch(row.deletionBatchId)}
        s.medications.forEach {require(owner(it.pregnancyId));batch(it.deletionBatchId)}
        require(s.plans.map {it.logicalPlanId to it.version}.distinct().size==s.plans.size)
        s.plans.forEach {require(it.version>0 && owner(it.pregnancyId) && drugs[it.medicationId]?.pregnancyId==it.pregnancyId);batch(it.deletionBatchId)}
        s.occurrences.forEach {require(plans[it.planVersionId]?.pregnancyId==it.pregnancyId);batch(it.deletionBatchId)}
        require(s.intakes.mapNotNull {it.occurrenceId}.distinct().size==s.intakes.count {it.occurrenceId!=null})
        s.intakes.forEach {row->require(plans[row.planVersionId]?.pregnancyId==row.pregnancyId)
            require(row.sourceOccurrenceId==null || points[row.sourceOccurrenceId]?.let {it.planVersionId==row.planVersionId && it.pregnancyId==row.pregnancyId}==true)
            require(row.occurrenceId==null || row.occurrenceId==row.sourceOccurrenceId);batch(row.deletionBatchId)}
        require(s.definitions.map {it.logicalId to it.version}.distinct().size==s.definitions.size)
        s.definitions.forEach {require(it.version>0 && owner(it.pregnancyId));batch(it.deletionBatchId)}
        s.measurements.forEach {require(definitions[it.definitionId]?.pregnancyId==it.pregnancyId);batch(it.deletionBatchId)}
        val valueKeys=HashSet<Pair<String,String>>()
        s.values.forEach {require(it.measurementId in measures && valueKeys.add(it.measurementId to it.valueKey))
            require(it.valueKey.length in 1..64 && decimals.matches(it.decimalValue)) {"备份数值无效"}}
        val definitionKeys=s.definitions.associate {definition->
            val keys=definition.valueKeys.split(",")
            require(keys.size in 1..16 && keys.distinct().size==keys.size && keys.all {identifiers.matches(it) && it.length<=64})
            definition.id to keys.toSet()
        }
        val actualKeys=s.values.groupBy {it.measurementId}.mapValues {(_,rows)->rows.map {it.valueKey}.toSet()}
        s.measurements.forEach {row->
            val definition=requireNotNull(definitions[row.definitionId])
            val allowed=requireNotNull(definitionKeys[definition.id])
            val required=if(definition.kind=="PRESSURE") setOf("systolic","diastolic") else allowed
            val actual=actualKeys[row.id].orEmpty()
            // Permanent deletion keeps a scrubbed tombstone but deliberately removes its values.
            val purged=row.deletedAt!=null && batches[row.deletionBatchId]?.let {it.state=="PURGED" && it.kind=="MEASUREMENT" && it.rootId==row.id}==true
            require(if(purged) actual.isEmpty() else actual.all {it in allowed} && actual.containsAll(required)) {"备份测量值缺失或不匹配"}
        }
        s.entries.forEach {require(owner(it.pregnancyId));batch(it.deletionBatchId)}
        s.customReminders.forEach {require(owner(it.pregnancyId))}
        val objectMetadata=HashMap<String,List<Any>>()
        fun registerObject(objectId: String,plain: Long,cipher: Long,plainHash: String,cipherHash: String) {
            id(objectId);objectInfo(plain,cipher,plainHash,cipherHash)
            val metadata=listOf(plain,cipher,plainHash,cipherHash)
            val previous=objectMetadata.putIfAbsent(objectId,metadata)
            require(previous==null || previous==metadata) {"同一备份对象的校验信息冲突"}
        }
        s.attachments.forEach {row->require(listOf(row.visitId!=null,row.medicationId!=null,row.preconceptionRecordId!=null).count {it}==1)
            require(row.visitId==null || row.visitId in visits);require(row.medicationId==null || row.medicationId in drugs)
            require((row.preconceptionKind==null)==(row.preconceptionRecordId==null))
            require(row.preconceptionRecordId==null || (row.preconceptionKind!=null && recordExists(row.preconceptionKind,row.preconceptionRecordId) && recordOwner(row.preconceptionKind,row.preconceptionRecordId)!=null)) {"原件归属的备孕记录缺失"}
            registerObject(row.objectId ?: row.id,row.plainSize,row.cipherSize,row.plainSha256,row.cipherSha256)
            if(row.thumbnailId==null)require(listOf(row.thumbnailSize,row.thumbnailCipherSize,row.thumbnailSha256,row.thumbnailCipherSha256).all {it==null})
            else {registerObject(row.thumbnailId,requireNotNull(row.thumbnailSize),requireNotNull(row.thumbnailCipherSize),requireNotNull(row.thumbnailSha256),requireNotNull(row.thumbnailCipherSha256))}
            batch(row.deletionBatchId)}
        s.deletionBatches.forEach {require(it.state in setOf("DELETED","RESTORED","PURGED")) {"清理中的资料暂不能制作快照"}}
    }
    private fun id(value: String) {require(identifiers.matches(value)) {"备份标识无效"}}
    private fun objectInfo(plain: Long,cipher: Long,plainHash: String,cipherHash: String) {
        require(plain in 0..100L*1024*1024 && cipher==plain+32) {"备份对象长度无效"}
        require(hashes.matches(plainHash) && hashes.matches(cipherHash)) {"备份对象校验信息无效"}
    }
}