package cn.yunji.journal

import cn.yunji.journal.feature.displayZoneName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DisplayZoneNameTest {
    @Test fun knownZoneUsesReadableNameWithoutChangingItsStoredId() {
        val label = displayZoneName("Asia/Shanghai")
        assertFalse(label.contains('/'))
        assertFalse(label.isBlank())
    }

    @Test fun invalidZoneFallsBackToOriginalValue() {
        assertEquals("not/a-zone", displayZoneName("not/a-zone"))
    }
}
