package cn.yunji.journal

import cn.yunji.journal.domain.PreconceptionRules as Rules
import cn.yunji.journal.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class PreconceptionRulesTest {
    private val clock=Clock.fixed(Instant.parse("2026-11-18T12:00:00Z"),ZoneOffset.UTC)
    private fun fails(block: ()->Unit) {assertTrue(runCatching(block).isFailure)}
    @Test fun recordingFormsDoNotManufactureResultsOrAbsenceOfSymptoms() {
        assertNull(LhTestData().result);assertNull(PregnancyTestData().result)
        assertNull(ObservationData().flow);assertNull(ObservationData().pain);assertNull(ObservationData().spotting)
        assertNull(TemperatureData().factors);assertFalse(TemperatureData().makePrimary)
        assertNull(IntimateData().time);assertNull(IntimateData().offsetSeconds)
    }
    @Test fun actualDateRejectsFutureAndInvalidDates() {
        assertEquals(LocalDate.of(2024,2,29),Rules.date("2024-02-29",LocalDate.of(2026,11,18)))
        fails {Rules.date("2026-02-29",LocalDate.of(2026,11,18))}
        fails {Rules.date("2026-11-19",LocalDate.of(2026,11,18))}
    }
    @Test fun periodsUseInclusiveDatesAndUnknownEndRemainsOpen() {
        val first=LocalDate.of(2026,11,1);val fifth=first.plusDays(4)
        assertTrue(Rules.overlaps(first,fifth,fifth,first.plusDays(8)))
        assertFalse(Rules.overlaps(first,fifth,fifth.plusDays(1),null))
        assertTrue(Rules.overlaps(first,null,first.plusMonths(1),null))
        Rules.period(first,null);fails {Rules.period(fifth,first)}
    }
    @Test fun cycleDayAndLengthComeOnlyFromActualStarts() {
        val start=LocalDate.of(2026,11,1)
        assertEquals(1,Rules.cycleDay(start,start))
        assertEquals(18,Rules.cycleDay(start,start.plusDays(17)))
        // A date before the record has no day number; there is no negative or predicted day.
        assertNull(Rules.cycleDay(start,start.minusDays(1)))
        // Length needs two adjacent actual starts; a single record cannot produce one.
        assertNull(Rules.cycleLength(null,start))
        assertEquals(28,Rules.cycleLength(LocalDate.of(2026,10,4),start))
        assertNull(Rules.cycleLength(start,start))
    }
    @Test fun missingObservationsAreNotNegativeObservations() {
        fails {Rules.observation(null,null,null,"")}
        Rules.observation(null,"NONE",null,"")
        Rules.observation(null,null,false,"")
        Rules.observation(null,null,null,"合成备注")
        fails {Rules.observation("UNKNOWN_ENUM",null,null,"")}
    }
    @Test fun temperaturePrecisionIsPreservedWithoutFloatingPoint() {
        assertEquals("36.50",Rules.decimal("036.50",3,2,true))
        assertEquals("1.00",Rules.decimal("1.00",3,2,true))
        for(v in listOf("0","-1","NaN","Infinity","36.555","1e2","1000",""))fails {Rules.decimal(v,3,2,true)}
    }
    @Test fun factorsDistinguishUnknownAndExplicitNone() {
        assertNull(Rules.temperatureFactors(null,""))
        assertEquals("",Rules.temperatureFactors(emptySet(),""))
        assertEquals("FEVER,SLEEP_LOSS",Rules.temperatureFactors(setOf("SLEEP_LOSS","FEVER"),""))
        fails {Rules.temperatureFactors(null,"未选择其他因素")}
        fails {Rules.temperatureFactors(setOf("WRONG"),"")}
    }
    @Test fun daylightSavingGapIsRejectedAndFoldRequiresExplicitOffset() {
        fails {Rules.moment("2026-03-08","02:30","America/New_York",null,clock)}
        fails {Rules.moment("2026-11-01","01:30","America/New_York",null,clock)}
        val first=Rules.moment("2026-11-01","01:30","America/New_York",-4*3600,clock)
        val second=Rules.moment("2026-11-01","01:30","America/New_York",-5*3600,clock)
        assertEquals(3_600_000L,second.epochMillis-first.epochMillis)
        fails {Rules.moment("2026-11-01","01:30","America/New_York",0,clock)}
    }
    @Test fun recordDateUsesItsOwnZoneAndFutureInstantStillFails() {
        val edge=Clock.fixed(Instant.parse("2026-11-17T18:00:00Z"),ZoneOffset.UTC)
        assertEquals(LocalDate.of(2026,11,18),Rules.moment("2026-11-18","01:00","Asia/Shanghai",null,edge).date)
        fails {Rules.moment("2026-11-18","01:00","UTC",null,edge)}
        fails {Rules.moment("2026-11-18","03:00","Asia/Shanghai",null,edge)}
    }
    @Test fun labComparisonAndExactDecimalArePreserved() {
        assertEquals(Rules.LabValue("LT","5.00"),Rules.labValue("<5.00",null))
        assertEquals(Rules.LabValue("LE","0.125000"),Rules.labValue("≤ 0.125000","LE"))
        assertEquals(Rules.LabValue("EQ","0"),Rules.labValue("0",null))
        fails {Rules.labValue("<5","GE")};fails {Rules.labValue(">=<5",null)}
        fails {Rules.labValue("1.0000001",null)};fails {Rules.labValue("1234567890123",null)}
    }
    @Test fun textPreservesInternalLinesAndRejectsOverflowOrNullCharacter() {
        assertEquals("第一行\n第二行",Rules.text(" 第一行\n第二行 ",100))
        fails {Rules.text("a".repeat(4001),4000)}
        fails {Rules.text("a\u0000b",100)}
        fails {Rules.text(" ",100,true)}
    }
}
