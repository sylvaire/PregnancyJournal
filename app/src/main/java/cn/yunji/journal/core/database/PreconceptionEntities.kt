package cn.yunji.journal.core.database

import androidx.room3.*
import kotlinx.serialization.Serializable

interface PreconceptionOwnedRecord {
    val id: String
    val ownerId: String
    val createdAt: Long
    val updatedAt: Long
    val revision: Long
    val deletedAt: Long?
}

/** Stable ownership identity. Pregnancy details keep their original IDs and table. */
@Serializable
@Entity(tableName="care_profiles")
data class CareProfileEntity(@PrimaryKey val id: String,val kind: String)

@Serializable
@Entity(tableName="preconception_profiles",foreignKeys=[ForeignKey(entity=CareProfileEntity::class,parentColumns=["id"],childColumns=["id"])])
data class PreconceptionProfileEntity(@PrimaryKey val id: String,val title: String,val startDate: String,
    val note: String="",val status: String="ONGOING",val createdAt: Long,val updatedAt: Long,
    val revision: Long=1,val deletedAt: Long?=null,val deletionBatchId: String?=null,
    /** Set only while status is CONVERTED; undo clears it and keeps the target archive untouched. */
    val convertedPregnancyId: String?=null)

@Serializable
@Entity(tableName="preconception_stage_history",indices=[Index("ownerId")],foreignKeys=[ForeignKey(entity=PreconceptionProfileEntity::class,parentColumns=["id"],childColumns=["ownerId"])])
data class PreconceptionStageHistoryEntity(@PrimaryKey val id: String,val ownerId: String,
    val previousStatus: String?,val status: String,val effectiveDate: String,val changedAt: Long,val note: String="")

@Serializable
@Entity(tableName="menstrual_periods",indices=[Index(value=["ownerId","startDate"])],foreignKeys=[ForeignKey(entity=PreconceptionProfileEntity::class,parentColumns=["id"],childColumns=["ownerId"])])
data class MenstrualPeriodEntity(@PrimaryKey override val id: String,override val ownerId: String,val startDate: String,
    val endDate: String?,val note: String="",override val createdAt: Long,override val updatedAt: Long,
    override val revision: Long=1,override val deletedAt: Long?=null,val deletionBatchId: String?=null) : PreconceptionOwnedRecord

@Serializable
@Entity(tableName="daily_observations",indices=[Index(value=["ownerId","activeDate"],unique=true),Index(value=["ownerId","localDate"])],foreignKeys=[ForeignKey(entity=PreconceptionProfileEntity::class,parentColumns=["id"],childColumns=["ownerId"])])
data class DailyObservationEntity(@PrimaryKey override val id: String,override val ownerId: String,val localDate: String,
    val activeDate: String?,val flow: String?,val pain: String?,val spotting: Boolean?,val note: String="",
    override val createdAt: Long,override val updatedAt: Long,override val revision: Long=1,override val deletedAt: Long?=null,val deletionBatchId: String?=null) : PreconceptionOwnedRecord

@Serializable
@Entity(tableName="lh_tests",indices=[Index(value=["ownerId","localDate"])],foreignKeys=[ForeignKey(entity=PreconceptionProfileEntity::class,parentColumns=["id"],childColumns=["ownerId"])])
data class LhTestEntity(@PrimaryKey override val id: String,override val ownerId: String,val localDate: String,
    val localTime: String,val zoneId: String,val offsetSeconds: Int,val testedAt: Long,val result: String,
    val note: String="",override val createdAt: Long,override val updatedAt: Long,override val revision: Long=1,
    override val deletedAt: Long?=null,val deletionBatchId: String?=null) : PreconceptionOwnedRecord

@Serializable
@Entity(tableName="basal_temperatures",indices=[Index(value=["ownerId","localDate"]),Index(value=["id","ownerId","localDate"],unique=true)],foreignKeys=[ForeignKey(entity=PreconceptionProfileEntity::class,parentColumns=["id"],childColumns=["ownerId"])])
data class BasalTemperatureEntity(@PrimaryKey override val id: String,override val ownerId: String,val localDate: String,
    val localTime: String,val zoneId: String,val offsetSeconds: Int,val measuredAt: Long,
    val decimalValue: String,val unit: String="CELSIUS",val factors: String?=null,val otherFactor: String="",
    val note: String="",override val createdAt: Long,override val updatedAt: Long,override val revision: Long=1,
    override val deletedAt: Long?=null,val deletionBatchId: String?=null) : PreconceptionOwnedRecord

@Serializable
@Entity(tableName="temperature_primary",primaryKeys=["ownerId","localDate"],indices=[Index(value=["recordId","ownerId","localDate"])],foreignKeys=[
    ForeignKey(entity=BasalTemperatureEntity::class,parentColumns=["id","ownerId","localDate"],childColumns=["recordId","ownerId","localDate"])])
data class TemperaturePrimaryEntity(val ownerId: String,val localDate: String,val recordId: String)

@Serializable
@Entity(tableName="intimate_records",indices=[Index(value=["ownerId","localDate"])],foreignKeys=[ForeignKey(entity=PreconceptionProfileEntity::class,parentColumns=["id"],childColumns=["ownerId"])])
data class IntimateRecordEntity(@PrimaryKey override val id: String,override val ownerId: String,val localDate: String,
    val localTime: String?,val zoneId: String?,val offsetSeconds: Int?,val occurredAt: Long?,
    val note: String="",override val createdAt: Long,override val updatedAt: Long,override val revision: Long=1,
    override val deletedAt: Long?=null,val deletionBatchId: String?=null) : PreconceptionOwnedRecord

@Serializable
@Entity(tableName="pregnancy_tests",indices=[Index(value=["ownerId","localDate"])],foreignKeys=[ForeignKey(entity=PreconceptionProfileEntity::class,parentColumns=["id"],childColumns=["ownerId"])])
data class PregnancyTestEntity(@PrimaryKey override val id: String,override val ownerId: String,val localDate: String,
    val localTime: String,val zoneId: String,val offsetSeconds: Int,val testedAt: Long,val method: String,
    val result: String?,val metric: String?,val comparator: String?,val decimalValue: String?,val unit: String?,
    val referenceRange: String?=null,val note: String="",override val createdAt: Long,override val updatedAt: Long,
    override val revision: Long=1,override val deletedAt: Long?=null,val deletionBatchId: String?=null) : PreconceptionOwnedRecord

@Serializable
@Entity(tableName="preconception_attachment_links",primaryKeys=["kind","recordId","attachmentId"],indices=[Index("ownerId"),Index("attachmentId")],foreignKeys=[
    ForeignKey(entity=PreconceptionProfileEntity::class,parentColumns=["id"],childColumns=["ownerId"]),
    ForeignKey(entity=AttachmentEntity::class,parentColumns=["id"],childColumns=["attachmentId"])])
data class PreconceptionAttachmentLink(val kind: String,val recordId: String,val ownerId: String,
    val attachmentId: String,val ordinal: Int,val createdAt: Long,val deletedAt: Long?=null)

@Serializable
@Entity(tableName="phase_links",indices=[Index("sourceId"),Index("targetId"),Index(value=["activeSourceId"],unique=true)],foreignKeys=[
    ForeignKey(entity=PreconceptionProfileEntity::class,parentColumns=["id"],childColumns=["sourceId"]),
    ForeignKey(entity=PregnancyEntity::class,parentColumns=["id"],childColumns=["targetId"])])
data class PhaseLinkEntity(@PrimaryKey val id: String,val sourceId: String,val targetId: String,
    val activeSourceId: String?,val previousStatus: String,val createdTarget: Boolean,val createdAt: Long,
    val revokedAt: Long?=null)

/** Local save coordination, excluded from portable medical snapshots and restored drafts. */
@Entity(tableName="preconception_requests",indices=[Index("ownerId")])
data class PreconceptionRequestEntity(@PrimaryKey val requestId: String,val ownerId: String,
    val kind: String,val recordId: String,val payloadHash: String,val createdAt: Long)
