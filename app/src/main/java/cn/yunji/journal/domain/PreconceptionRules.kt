package cn.yunji.journal.domain

import java.math.BigDecimal
import java.time.*

/** Recording rules only. No fertility prediction, medical result inference or normal-range classification. */
object PreconceptionRules {
    val stages=setOf("ONGOING","PAUSED","ENDED","CONVERTED")
    /** Record kinds share one contract so list, detail, delete and (later) attachment code cannot drift apart. */
    val recordKinds=setOf("PERIOD","OBSERVATION","LH","TEMPERATURE","INTIMATE","PREGNANCY_TEST")
    val lhResults=setOf("NEGATIVE","WEAK_POSITIVE","POSITIVE","STRONG_POSITIVE","UNCERTAIN")
    val stripResults=setOf("NEGATIVE","POSITIVE","UNCERTAIN")
    val flows=setOf("LIGHT","MEDIUM","HEAVY")
    val pains=setOf("NONE","MILD","MODERATE","SEVERE")
    val factors=setOf("SLEEP_LOSS","FEVER","OTHER")

    fun text(value: String,max: Int,required: Boolean=false): String {
        val clean=value.trim()
        require(clean.length<=max && '\u0000' !in clean && (!required || clean.isNotBlank())) {"请核对填写内容及长度"}
        return clean
    }
    fun date(value: String,today: LocalDate): LocalDate {
        val parsed=runCatching { LocalDate.parse(value) }.getOrElse {throw IllegalArgumentException("请选择有效日期")}
        require(!parsed.isAfter(today)) {"实际记录日期不能晚于今天"}
        return parsed
    }
    fun period(start: LocalDate,end: LocalDate?) {
        require(end==null || !end.isBefore(start)) {"结束日期不能早于开始日期"}
    }
    /**
     * Cycle day counted only from an actual recorded start; there is no day number before the first record
     * and no future period/ovulation prediction anywhere in this feature.
     */
    fun cycleDay(start: LocalDate,today: LocalDate): Int? =
        if(today.isBefore(start)) null else java.time.temporal.ChronoUnit.DAYS.between(start,today).toInt()+1
    /** Length between two adjacent actual starts; null when either record is missing. */
    fun cycleLength(previousStart: LocalDate?,start: LocalDate): Int? {
        if(previousStart==null) return null
        val days=java.time.temporal.ChronoUnit.DAYS.between(previousStart,start).toInt()
        return days.takeIf {it>0}
    }
    fun overlaps(start: LocalDate,end: LocalDate?,otherStart: LocalDate,otherEnd: LocalDate?): Boolean =
        !start.isAfter(otherEnd ?: LocalDate.MAX) && !otherStart.isAfter(end ?: LocalDate.MAX)

    fun decimal(value: String,integerDigits: Int,fractionDigits: Int,positive: Boolean): String {
        val clean=value.trim()
        require(Regex("[0-9]{1,$integerDigits}(\\.[0-9]{1,$fractionDigits})?").matches(clean)) {"请输入有效数值，并核对小数位数"}
        val number=BigDecimal(clean)
        require(if(positive) number.signum()>0 else number.signum()>=0) {"请核对记录数值"}
        return number.toPlainString()
    }
    data class Moment(val date: LocalDate,val time: LocalTime,val zone: ZoneId,val offset: ZoneOffset,val epochMillis: Long)
    fun moment(date: String,time: String,zoneId: String,offsetSeconds: Int?,clock: Clock): Moment {
        val zone=runCatching { ZoneId.of(zoneId) }.getOrElse {throw IllegalArgumentException("请选择有效时区")}
        val day=date(date,LocalDate.now(clock.withZone(zone)))
        val local=runCatching {LocalTime.parse(time)}.getOrElse {throw IllegalArgumentException("请选择有效时刻")}
        val value=day.atTime(local)
        val offsets=zone.rules.getValidOffsets(value)
        require(offsets.isNotEmpty()) {"该当地时刻不存在，请重新选择"}
        val offset=if(offsetSeconds==null) {
            require(offsets.size==1) {"该时刻存在两个时区偏移，请确认后保存"}
            offsets.single()
        }else {
            offsets.firstOrNull {it.totalSeconds==offsetSeconds} ?: throw IllegalArgumentException("时区偏移与记录时刻不一致")
        }
        val instant=value.toInstant(offset)
        require(!instant.isAfter(clock.instant())) {"实际记录时刻不能在未来"}
        return Moment(day,local,zone,offset,instant.toEpochMilli())
    }
    fun observation(flow: String?,pain: String?,spotting: Boolean?,note: String) {
        require(flow==null || flow in flows) {"请选择有效经量"}
        require(pain==null || pain in pains) {"请选择有效疼痛情况"}
        require(flow!=null || pain!=null || spotting!=null || note.isNotBlank()) {"请至少记录一项观察或备注"}
    }
    fun temperatureFactors(selected: Set<String>?,other: String): String? {
        require(selected==null || selected.all {it in factors}) {"请核对测量影响因素"}
        text(other,200)
        require(other.isBlank() || selected?.contains("OTHER")==true) {"请先选择其他影响因素"}
        return selected?.sorted()?.joinToString(",") // null=unknown, empty string=explicitly none.
    }
    data class LabValue(val comparator: String,val decimal: String)
    fun labValue(value: String,comparison: String?): LabValue {
        val clean=value.trim()
        val embedded=when {clean.startsWith("<=")->"LE";clean.startsWith(">=")->"GE";clean.startsWith("≤")->"LE";clean.startsWith("≥")->"GE";clean.startsWith("<")->"LT";clean.startsWith(">")->"GT";else->null}
        require(comparison==null || comparison in setOf("EQ","LT","LE","GT","GE")) {"请核对检验比较符号"}
        require(embedded==null || comparison==null || comparison==embedded) {"数值中的比较符号与所选条件不一致"}
        val prefixLength=if(clean.startsWith("<=") || clean.startsWith(">=")) 2 else if(embedded!=null) 1 else 0
        val raw=clean.drop(prefixLength).trim()
        return LabValue(embedded ?: comparison ?: "EQ",decimal(raw,12,6,false))
    }
}
