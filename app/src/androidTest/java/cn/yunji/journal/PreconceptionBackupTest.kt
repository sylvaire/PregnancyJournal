package cn.yunji.journal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yunji.journal.core.backup.*
import cn.yunji.journal.core.database.*
import cn.yunji.journal.core.security.*
import cn.yunji.journal.core.storage.EncryptedFileStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** D03: a preconception archive, its records, report originals and shared rows survive a full archive restore. */
@RunWith(AndroidJUnit4::class)
class PreconceptionBackupTest {
    private val context get()=ApplicationProvider.getApplicationContext<Context>()

    @After fun cleanup() { }

    private fun attachment(
        visitId: String?,objectId: String,plainSize: Long,cipherSize: Long,plainSha: String,cipherSha: String,
        preconceptionKind: String?,recordId: String?,
    )=AttachmentEntity(objectId,visitId,"合成报告","image/png",plainSize,cipherSize,plainSha,cipherSha,
        null,null,null,null,null,1,preconceptionKind=preconceptionKind,preconceptionRecordId=recordId)

    @Test fun fullPreconceptionArchiveRoundTripsAllRecordsAndReportOriginals()=runBlocking {
        val root=File(context.cacheDir,"ttc-backup-${UUID.randomUUID()}").apply {mkdirs()}
        val vault=VaultMaterial(UUID.randomUUID().toString(),VaultCrypto.randomKey())
        try {
            val recovery=RecoveryKey.create();val slot=RecoverySlots.create(vault,recovery)
            val store=EncryptedFileStore(File(root,"source"),vault)
            val bytes="synthetic preconception report".toByteArray()
            val original=store.put(bytes.inputStream())
            val profile=PreconceptionProfileEntity("pre","合成备孕","2026-10-01",createdAt=1,updatedAt=1)
            val stage=PreconceptionStageHistoryEntity("stage","pre",null,"ONGOING","2026-10-01",1)
            val period=MenstrualPeriodEntity("per","pre","2026-10-01","2026-10-05","",1,1)
            val observation=DailyObservationEntity("obs","pre","2026-10-06","2026-10-06","LIGHT",null,null,"合成观察",1,1)
            val lh=LhTestEntity("lh","pre","2026-10-07","08:00","UTC",0,1,"POSITIVE","",1,1)
            val temperature=BasalTemperatureEntity("temp","pre","2026-10-08","07:00","UTC",0,1,"36.50","CELSIUS",null,"","",1,1)
            val primary=TemperaturePrimaryEntity("pre","2026-10-08","temp")
            val intimate=IntimateRecordEntity("int","pre","2026-10-09",null,null,null,null,"",1,1)
            val pregnancyTest=PregnancyTestEntity("pt","pre","2026-10-10","09:00","UTC",0,1,"STRIP","POSITIVE",
                null,null,null,null,null,"",1,1)
            // Shared tables owned by the preconception archive.
            val visit=VisitEntity("visit","pre","2026-10-11",zoneId="UTC",items="孕前检查",createdAt=1,updatedAt=1)
            val drug=MedicationEntity("drug","pre","合成叶酸","0.4mg","片剂",1)
            val plan=MedicationPlanEntity("plan","pre",drug.id,"logical",1,"0.4","mg","DAILY_TIMES","08:00","","UTC",
                "2026-10-01",null,"ACTIVE","按医嘱","",1)
            val file=AttachmentEntity(original.id,null,"合成报告","image/png",original.plainSize,original.cipherSize,
                original.plainSha256,original.cipherSha256,null,null,null,null,null,1,
                preconceptionKind="PERIOD",preconceptionRecordId=period.id)
            val reminder=CustomReminderEntity("rem","pre","测体温","","2026-10-12","08:00","DAILY",null,createdAt=1,updatedAt=1)
            val link=PreconceptionAttachmentLink("PERIOD",period.id,profile.id,file.id,0,1)
            val snapshot=LogicalSnapshot(vaultId=vault.id,snapshotId=UUID.randomUUID().toString(),
                writerId=UUID.randomUUID().toString(),writerSequence=1,capturedSequence=42,createdAt=1,
                preconceptionProfiles=listOf(profile),preconceptionStageHistory=listOf(stage),
                periods=listOf(period),observations=listOf(observation),lhTests=listOf(lh),temperatures=listOf(temperature),
                temperaturePrimaries=listOf(primary),intimates=listOf(intimate),pregnancyTests=listOf(pregnancyTest),
                visits=listOf(visit),medications=listOf(drug),plans=listOf(plan),customReminders=listOf(reminder),
                attachments=listOf(file),preconceptionAttachmentLinks=listOf(link))
            // Relations/content validation runs during encode and decode.
            val archive=File(root,"preconception.yunji")
            LocalBackupArchive.write(snapshot,vault,slot,store,archive)
            val verified=LocalBackupArchive.verify(archive,recovery,root)
            val directory=verified.directory
            verified.use {
                IsolatedRestore.withDatabase(context,it){db->
                    val dao=db.journalDao();val pre=db.preconceptionDao()
                    assertEquals(listOf(profile),pre.allProfiles())
                    assertEquals(listOf(stage),pre.allStages())
                    assertEquals(listOf(period),pre.allPeriods())
                    assertEquals(listOf(observation),pre.allObservations())
                    assertEquals(listOf(lh),pre.allLhTests())
                    assertEquals(listOf(temperature),pre.allTemperatures())
                    assertEquals(listOf(primary),pre.allPrimaries())
                    assertEquals(listOf(intimate),pre.allIntimates())
                    assertEquals(listOf(pregnancyTest),pre.allPregnancyTests())
                    assertEquals(listOf(link),pre.allAttachmentLinks())
                    assertEquals("PRECONCEPTION",dao.careProfile(profile.id)?.kind)
                    assertEquals(listOf(visit),dao.allVisits())
                    assertEquals(listOf(drug),dao.allMedications())
                    assertEquals(listOf(plan),dao.allMedicationPlans())
                    assertEquals(listOf(reminder),dao.allCustomReminders())
                    assertEquals(listOf(file),dao.allAttachments())
                    val job=dao.allImportJobs().single()
                    assertEquals("PERIOD",job.preconceptionKind);assertEquals(period.id,job.preconceptionRecordId)
                    assertEquals("READY",job.state)
                    assertEquals(42L,dao.currentSequence())
                    // Report original decrypts byte-for-byte after restore.
                    val plain=File(directory,"check-report")
                    EncryptedFileStore(File(directory,"objects"),it.material).decryptTo(original,plain)
                    assertArrayEquals(bytes,plain.readBytes());plain.delete()
                }
            }
            assertFalse(directory.exists())
        } finally {vault.master.fill(0);root.deleteRecursively()}
    }

    @Test fun olderSnapshotWithoutPreconceptionTablesStillRestores()=runBlocking {
        val root=File(context.cacheDir,"ttc-backup-old-${UUID.randomUUID()}").apply {mkdirs()}
        val vault=VaultMaterial(UUID.randomUUID().toString(),VaultCrypto.randomKey())
        try {
            val recovery=RecoveryKey.create();val slot=RecoverySlots.create(vault,recovery)
            val store=EncryptedFileStore(File(root,"source"),vault)
            val pregnancy=PregnancyEntity("p","旧版备份档案",createdAt=1,updatedAt=1)
            val visit=VisitEntity("visit",pregnancy.id,"2026-10-19",zoneId="UTC",createdAt=1,updatedAt=1)
            // schemaVersion 12 snapshot as produced before preconception tables existed.
            val snapshot=LogicalSnapshot(schemaVersion=12,vaultId=vault.id,snapshotId=UUID.randomUUID().toString(),
                writerId=UUID.randomUUID().toString(),writerSequence=1,capturedSequence=7,createdAt=1,
                pregnancies=listOf(pregnancy),visits=listOf(visit))
            val archive=File(root,"old.yunji")
            LocalBackupArchive.write(snapshot,vault,slot,store,archive)
            LocalBackupArchive.verify(archive,recovery,root).use {verified->
                IsolatedRestore.withDatabase(context,verified){db->
                    assertEquals(listOf(pregnancy),db.journalDao().allPregnancies())
                    assertEquals(listOf(visit),db.journalDao().allVisits())
                    assertTrue(db.preconceptionDao().allProfiles().isEmpty())
                    assertTrue(db.preconceptionDao().allAttachmentLinks().isEmpty())
                }
            }
        } finally {vault.master.fill(0);root.deleteRecursively()}
    }

    @Test fun brokenRelationshipsAreRejectedBeforeAnArchiveIsWritten()=runBlocking {
        val root=File(context.cacheDir,"ttc-backup-bad-${UUID.randomUUID()}").apply {mkdirs()}
        val vault=VaultMaterial(UUID.randomUUID().toString(),VaultCrypto.randomKey())
        try {
            val recovery=RecoveryKey.create();val slot=RecoverySlots.create(vault,recovery)
            val store=EncryptedFileStore(File(root,"source"),vault)
            val profile=PreconceptionProfileEntity("pre","合成备孕","2026-10-01",createdAt=1,updatedAt=1)
            // Link points to a record that is not in the snapshot.
            val dangling=PreconceptionAttachmentLink("PERIOD","missing",profile.id,"missing-file",0,1)
            val snapshot=LogicalSnapshot(vaultId=vault.id,snapshotId=UUID.randomUUID().toString(),
                writerId=UUID.randomUUID().toString(),writerSequence=1,capturedSequence=0,createdAt=1,
                preconceptionProfiles=listOf(profile),preconceptionAttachmentLinks=listOf(dangling))
            val destination=File(root,"bad.yunji")
            assertTrue("指向缺失记录的关联必须被拒绝",
                runCatching {LocalBackupArchive.write(snapshot,vault,slot,store,destination)}.isFailure)
            assertFalse(destination.exists())
        } finally {vault.master.fill(0);root.deleteRecursively()}
    }
}