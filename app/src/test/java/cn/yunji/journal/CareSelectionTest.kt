package cn.yunji.journal

import cn.yunji.journal.core.database.PreconceptionProfileEntity
import cn.yunji.journal.core.database.PregnancyEntity
import cn.yunji.journal.feature.JournalState
import org.junit.Assert.*
import org.junit.Test

class CareSelectionTest {
    private val pregnancy=PregnancyEntity("preg","合成孕期",createdAt=1,updatedAt=1)
    private val pre=PreconceptionProfileEntity("pre","合成备孕","2026-11-01",createdAt=1,updatedAt=1)
    @Test fun explicitPreconceptionSelectionCannotRenderLegacyPregnancy() {
        val state=JournalState(false,listOf(pregnancy),activeId="preg",preconceptions=listOf(pre),activePreconceptionId="pre")
        assertNull(state.active);assertEquals("pre",state.activeOwnerId);assertEquals("合成备孕",state.activeOwnerTitle)
    }
    @Test fun unavailablePreconceptionSelectionNeverFallsBackToAnotherArchive() {
        val state=JournalState(false,listOf(pregnancy),activeId="preg",activePreconceptionId="missing")
        assertNull(state.active);assertNull(state.activePreconception);assertNull(state.activeOwnerId)
    }
    @Test fun explicitPregnancySelectionRestoresLegacyIdentity() {
        val state=JournalState(false,listOf(pregnancy),activeId="preg",preconceptions=listOf(pre),activePreconceptionId="")
        assertNull(state.activePreconception);assertEquals("preg",state.activeOwnerId)
    }
    @Test fun restoreWithOnlyPreconceptionsCanOpenAnAvailableArchive() {
        val state=JournalState(loading=false,preconceptions=listOf(pre.copy(id="ended",status="ENDED"),pre))
        assertEquals("pre",state.activePreconception?.id);assertNull(state.active)
    }
}
