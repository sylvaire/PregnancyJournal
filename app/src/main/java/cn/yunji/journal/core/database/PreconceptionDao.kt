package cn.yunji.journal.core.database

import androidx.room3.*
import kotlinx.coroutines.flow.Flow

@Dao
interface PreconceptionDao {
    @Query("SELECT * FROM preconception_profiles ORDER BY id") suspend fun allProfiles(): List<PreconceptionProfileEntity>
    @Query("SELECT * FROM preconception_profiles WHERE id=:id") suspend fun profile(id: String): PreconceptionProfileEntity?

    /** One valid conversion per target keeps two preconception archives from silently claiming it. */
    @Query("SELECT * FROM preconception_profiles WHERE convertedPregnancyId=:targetId AND deletedAt IS NULL") suspend fun conversionsInto(targetId: String): List<PreconceptionProfileEntity>
    @Upsert suspend fun putProfile(row: PreconceptionProfileEntity)
    @Query("SELECT * FROM preconception_profiles WHERE deletedAt IS NULL ORDER BY updatedAt DESC,id") fun profiles(): Flow<List<PreconceptionProfileEntity>>
    @Query("SELECT * FROM menstrual_periods ORDER BY id") suspend fun allPeriods(): List<MenstrualPeriodEntity>
    @Query("SELECT * FROM menstrual_periods WHERE id=:id") suspend fun period(id: String): MenstrualPeriodEntity?
    @Upsert suspend fun putPeriod(row: MenstrualPeriodEntity)
    @Query("SELECT * FROM menstrual_periods WHERE ownerId=:ownerId AND deletedAt IS NULL ORDER BY id") fun observePeriods(ownerId: String): Flow<List<MenstrualPeriodEntity>>
    @Query("SELECT * FROM daily_observations ORDER BY id") suspend fun allObservations(): List<DailyObservationEntity>
    @Query("SELECT * FROM daily_observations WHERE id=:id") suspend fun observation(id: String): DailyObservationEntity?
    @Upsert suspend fun putObservation(row: DailyObservationEntity)
    @Query("SELECT * FROM daily_observations WHERE ownerId=:ownerId AND deletedAt IS NULL ORDER BY id") fun observeObservations(ownerId: String): Flow<List<DailyObservationEntity>>
    @Query("SELECT * FROM lh_tests ORDER BY id") suspend fun allLhTests(): List<LhTestEntity>
    @Query("SELECT * FROM lh_tests WHERE id=:id") suspend fun lhTest(id: String): LhTestEntity?
    @Upsert suspend fun putLhTest(row: LhTestEntity)
    @Query("SELECT * FROM lh_tests WHERE ownerId=:ownerId AND deletedAt IS NULL ORDER BY id") fun observeLhTests(ownerId: String): Flow<List<LhTestEntity>>
    @Query("SELECT * FROM basal_temperatures ORDER BY id") suspend fun allTemperatures(): List<BasalTemperatureEntity>
    @Query("SELECT * FROM basal_temperatures WHERE id=:id") suspend fun temperature(id: String): BasalTemperatureEntity?
    @Upsert suspend fun putTemperature(row: BasalTemperatureEntity)
    @Query("SELECT * FROM basal_temperatures WHERE ownerId=:ownerId AND deletedAt IS NULL ORDER BY id") fun observeTemperatures(ownerId: String): Flow<List<BasalTemperatureEntity>>
    @Query("SELECT * FROM intimate_records ORDER BY id") suspend fun allIntimates(): List<IntimateRecordEntity>
    @Query("SELECT * FROM intimate_records WHERE id=:id") suspend fun intimate(id: String): IntimateRecordEntity?
    @Upsert suspend fun putIntimate(row: IntimateRecordEntity)
    @Query("SELECT * FROM intimate_records WHERE ownerId=:ownerId AND deletedAt IS NULL ORDER BY id") fun observeIntimates(ownerId: String): Flow<List<IntimateRecordEntity>>
    @Query("SELECT * FROM pregnancy_tests ORDER BY id") suspend fun allPregnancyTests(): List<PregnancyTestEntity>
    @Query("SELECT * FROM pregnancy_tests WHERE id=:id") suspend fun pregnancyTest(id: String): PregnancyTestEntity?
    @Upsert suspend fun putPregnancyTest(row: PregnancyTestEntity)
    @Query("SELECT * FROM pregnancy_tests WHERE ownerId=:ownerId AND deletedAt IS NULL ORDER BY id") fun observePregnancyTests(ownerId: String): Flow<List<PregnancyTestEntity>>
    @Query("SELECT * FROM daily_observations WHERE ownerId=:ownerId AND activeDate=:date") suspend fun observationForDay(ownerId: String,date: String): DailyObservationEntity?
    @Query("SELECT * FROM menstrual_periods WHERE ownerId=:ownerId AND deletedAt IS NULL ORDER BY startDate,id") suspend fun activePeriods(ownerId: String): List<MenstrualPeriodEntity>
    @Query("SELECT * FROM temperature_primary WHERE ownerId=:ownerId AND localDate=:date") suspend fun primary(ownerId: String,date: String): TemperaturePrimaryEntity?
    @Query("SELECT * FROM temperature_primary ORDER BY ownerId,localDate") suspend fun allPrimaries(): List<TemperaturePrimaryEntity>
    @Query("SELECT * FROM temperature_primary WHERE ownerId=:ownerId") fun primaries(ownerId: String): Flow<List<TemperaturePrimaryEntity>>
    @Upsert suspend fun putPrimary(row: TemperaturePrimaryEntity)
    @Query("DELETE FROM temperature_primary WHERE recordId=:id") suspend fun clearPrimaryForRecord(id: String)
    @Insert suspend fun insertStage(row: PreconceptionStageHistoryEntity)
    @Query("SELECT * FROM preconception_stage_history ORDER BY rowid") suspend fun allStages(): List<PreconceptionStageHistoryEntity>
    @Query("SELECT * FROM preconception_stage_history WHERE ownerId=:ownerId ORDER BY rowid DESC") fun stages(ownerId: String): Flow<List<PreconceptionStageHistoryEntity>>
    @Query("SELECT * FROM preconception_requests WHERE requestId=:id") suspend fun request(id: String): PreconceptionRequestEntity?
    @Insert suspend fun insertRequest(row: PreconceptionRequestEntity)
    @Query("SELECT * FROM preconception_stage_history WHERE ownerId=:ownerId ORDER BY rowid DESC LIMIT 1") suspend fun latestStage(ownerId: String): PreconceptionStageHistoryEntity?
    @Upsert suspend fun putPhaseLink(row: PhaseLinkEntity)
    @Query("SELECT * FROM phase_links ORDER BY createdAt,id") suspend fun allPhaseLinks(): List<PhaseLinkEntity>
    @Query("SELECT * FROM phase_links WHERE activeSourceId=:sourceId") suspend fun activePhaseLink(sourceId: String): PhaseLinkEntity?
    @Upsert suspend fun putAttachmentLink(row: PreconceptionAttachmentLink)
    @Query("SELECT * FROM preconception_attachment_links WHERE kind=:kind AND recordId=:recordId AND deletedAt IS NULL ORDER BY ordinal")
    suspend fun attachmentLinks(kind: String,recordId: String): List<PreconceptionAttachmentLink>
    /** Includes soft-deleted rows: restore brings back exactly the links hidden by a deletion batch. */
    @Query("SELECT * FROM preconception_attachment_links WHERE kind=:kind AND recordId=:recordId ORDER BY ordinal,attachmentId")
    suspend fun allLinks(kind: String,recordId: String): List<PreconceptionAttachmentLink>
    @Query("SELECT a.* FROM attachments a JOIN preconception_attachment_links l ON l.attachmentId=a.id WHERE l.kind=:kind AND l.recordId=:recordId AND l.deletedAt IS NULL AND a.deletedAt IS NULL ORDER BY l.ordinal,a.createdAt")
    fun observeAttachments(kind: String,recordId: String): Flow<List<AttachmentEntity>>
    @Query("SELECT * FROM preconception_attachment_links WHERE kind=:kind AND recordId=:recordId AND attachmentId=:attachmentId")
    suspend fun attachmentLink(kind: String,recordId: String,attachmentId: String): PreconceptionAttachmentLink?
    @Query("SELECT * FROM preconception_attachment_links ORDER BY kind,recordId,ordinal,attachmentId") suspend fun allAttachmentLinks(): List<PreconceptionAttachmentLink>
    @Query("SELECT * FROM preconception_attachment_links WHERE ownerId=:ownerId AND deletedAt IS NULL ORDER BY kind,recordId,ordinal") fun attachmentLinks(ownerId: String): Flow<List<PreconceptionAttachmentLink>>
    /** Includes soft-deleted rows: purge needs every link of an attachment to decide sharing. */
    @Query("SELECT * FROM preconception_attachment_links WHERE attachmentId=:attachmentId") suspend fun linksFor(attachmentId: String): List<PreconceptionAttachmentLink>
    /** A record batch that reaches PURGED also removes its link rows permanently. */
    @Query("DELETE FROM preconception_attachment_links WHERE kind=:kind AND recordId=:recordId") suspend fun purgeLinks(kind: String,recordId: String)
}