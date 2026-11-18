package cn.yunji.journal.core.backup
import cn.yunji.journal.core.database.JournalDatabase
object SnapshotReadback {
    suspend fun verify(db: JournalDatabase,snapshot: LogicalSnapshot) {
        val dao=db.journalDao()
        require(dao.allPregnancies().toSet()==snapshot.pregnancies.toSet())
        require(dao.allDateRevisions().toSet()==snapshot.dateRevisions.toSet())
        require(dao.allVisits().toSet()==snapshot.visits.toSet())
        require(dao.allCustomReminders().toSet()==snapshot.customReminders.toSet())
        require(dao.allAttachments().toSet()==snapshot.attachments.toSet())
        require(dao.allDeletionBatches().toSet()==snapshot.deletionBatches.toSet())
        require(dao.allMedications().toSet()==snapshot.medications.toSet())
        require(dao.allMedicationPlans().toSet()==snapshot.plans.toSet())
        require(dao.allOccurrences().toSet()==snapshot.occurrences.toSet())
        require(dao.allIntakes().toSet()==snapshot.intakes.toSet())
        require(dao.allMetricDefinitions().toSet()==snapshot.definitions.toSet())
        require(dao.allMeasurements().toSet()==snapshot.measurements.toSet())
        require(dao.allMeasurementValues().toSet()==snapshot.values.toSet())
        require(dao.allJournalEntries().toSet()==snapshot.entries.toSet())
        // Preconception archives and their records; empty for older snapshots.
        val preconception=db.preconceptionDao()
        require(preconception.allProfiles().toSet()==snapshot.preconceptionProfiles.toSet())
        require(preconception.allStages().toSet()==snapshot.preconceptionStageHistory.toSet())
        require(preconception.allPeriods().toSet()==snapshot.periods.toSet())
        require(preconception.allObservations().toSet()==snapshot.observations.toSet())
        require(preconception.allLhTests().toSet()==snapshot.lhTests.toSet())
        require(preconception.allTemperatures().toSet()==snapshot.temperatures.toSet())
        require(preconception.allPrimaries().toSet()==snapshot.temperaturePrimaries.toSet())
        require(preconception.allIntimates().toSet()==snapshot.intimates.toSet())
        require(preconception.allPregnancyTests().toSet()==snapshot.pregnancyTests.toSet())
        require(preconception.allAttachmentLinks().toSet()==snapshot.preconceptionAttachmentLinks.toSet())
        require(dao.currentSequence()==snapshot.capturedSequence)
    }
}
