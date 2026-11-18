package cn.yunji.journal.data

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class PreconceptionSave(val ownerId: String,val requestId: String=UUID.randomUUID().toString(),
    val recordId: String?=null,val expectedRevision: Long?=null,val historyEdit: Boolean=false)

@Serializable data class PeriodData(val startDate: String="",val endDate: String?=null,val note: String="")
@Serializable data class ObservationData(val date: String="",val flow: String?=null,val pain: String?=null,
    val spotting: Boolean?=null,val note: String="")
@Serializable data class LhTestData(val date: String="",val time: String="",val zoneId: String="",
    val offsetSeconds: Int?=null,val result: String?=null,val note: String="")
@Serializable data class TemperatureData(val date: String="",val time: String="",val zoneId: String="",
    val offsetSeconds: Int?=null,val value: String="",val factors: Set<String>?=null,val otherFactor: String="",
    val makePrimary: Boolean=false,val note: String="")
@Serializable data class IntimateData(val date: String="",val time: String?=null,val zoneId: String?=null,
    val offsetSeconds: Int?=null,val note: String="")
@Serializable data class PregnancyTestData(val method: String="STRIP",val date: String="",val time: String="",
    val zoneId: String="",val offsetSeconds: Int?=null,val result: String?=null,val metric: String?=null,
    val comparator: String?=null,val value: String?=null,val unit: String?=null,val referenceRange: String?=null,
    val note: String="")
