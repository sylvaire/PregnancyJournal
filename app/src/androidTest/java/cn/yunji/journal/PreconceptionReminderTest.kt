package cn.yunji.journal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yunji.journal.core.database.JournalDatabase
import cn.yunji.journal.core.security.VaultCrypto
import cn.yunji.journal.data.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/**
 * C05: reminders are projected from the active archive kind, support a one-day skip and pause,
 * and stop when the archive ends. Public text never names a medical type.
 */
@RunWith(AndroidJUnit4::class)
class PreconceptionReminderTest {
    private lateinit var context: Context
    private lateinit var root: File
    private lateinit var db: JournalDatabase
    private lateinit var repo: JournalRepository
    private lateinit var store: ReminderStore
    private lateinit var scheduler: ReminderScheduler
    private val clock: Clock = Clock.systemUTC()
    private val now get()=clock.millis()
    private val zone: ZoneId get()=ZoneId.systemDefault()

    @Before fun setUp() {
        context=ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("reminder-state",Context.MODE_PRIVATE).edit().clear().commit()
        root=File(context.cacheDir,"ttc-reminder-${UUID.randomUUID()}").apply {mkdirs()}
        db=JournalDatabase.open(context,File(root,"test.db"),VaultCrypto.randomKey())
        repo=JournalRepository(db,clock)
        store=ReminderStore(context)
        scheduler=ReminderScheduler(context,db,clock,store,ReminderNotifier(context))
        scheduler.requestRebuildEnabled=false
    }
    @After fun tearDown() {
        if(::db.isInitialized)db.close()
        if(::root.isInitialized)root.deleteRecursively()
        context.getSharedPreferences("reminder-state",Context.MODE_PRIVATE).edit().clear().commit()
    }
    private suspend fun profile(status: String="ONGOING"): String {
        val id=repo.preconception.createProfile("合成备孕",LocalDate.now(clock).minusDays(20).toString())
        if(status!="ONGOING")repo.preconception.changeStatus(id,1,status,LocalDate.now(clock).toString())
        return id
    }
    private fun events()=runBlocking {scheduler.events(now,zone)}

    @Test fun customReminderBelongsToPreconceptionArchiveAndStaysNeutral()=runBlocking {
        val owner=profile()
        val tomorrow=LocalDate.now(clock).plusDays(1)
        val id=repo.saveCustomReminder(null,owner,"测体温","",tomorrow,LocalTime.NOON,"NONE",null)
        val projected=events().filter {it.targetType=="CUSTOM"}
        assertEquals(1,projected.size)
        assertEquals(id,projected.single().targetId)
        assertEquals(owner,projected.single().pregnancyId)
        // Public text never names the type or content.
        assertFalse(projected.single().publicBody.contains("体温"))
        assertFalse(projected.single().publicBody.contains("用药"))
        assertTrue(runBlocking {scheduler.stillValid(projected.single())})
    }

    @Test fun skippingTodaySuppressesOnlyThatDay()=runBlocking {
        val owner=profile()
        val today=LocalDate.now(clock)
        val first=LocalTime.now(clock).plusHours(1).withSecond(0).withNano(0)
        val id=repo.saveCustomReminder(null,owner,"每天测量","",today,first,"DAILY",today.plusDays(3))
        assertTrue(events().any {it.targetType=="CUSTOM" && it.targetId==id})
        repo.setCustomReminderSkipDate(id,today)
        val afterSkip=events().filter {it.targetType=="CUSTOM" && it.targetId==id}
        assertTrue("跳过当天后当天不再提醒",afterSkip.none {it.key.contains(today.toString())})
        assertTrue("跳过当天不影响后续重复提醒",afterSkip.any {it.key.contains(today.plusDays(1).toString())})
        assertTrue(runBlocking {scheduler.stillValid(afterSkip.first())})
        repo.setCustomReminderSkipDate(id,null)
        assertTrue(events().any {it.targetType=="CUSTOM" && it.key.contains(today.toString())})
    }

    @Test fun pausingStopsProjectionAndResumingRestoresIt()=runBlocking {
        val owner=profile()
        val id=repo.saveCustomReminder(null,owner,"合成提醒","",LocalDate.now(clock).plusDays(1),LocalTime.NOON,"NONE",null)
        repo.setCustomReminderEnabled(id,false)
        assertTrue(events().none {it.targetId==id})
        assertFalse(runBlocking {db.journalDao().customReminder(id)?.enabled==true})
        repo.setCustomReminderEnabled(id,true)
        assertTrue(events().any {it.targetId==id})
    }

    @Test fun endedOrPausedArchiveStopsItsReminders()=runBlocking {
        val owner=profile()
        repo.saveCustomReminder(null,owner,"合成提醒","",LocalDate.now(clock).plusDays(1),LocalTime.NOON,"NONE",null)
        assertTrue(events().any {it.targetType=="CUSTOM"})
        val row=db.preconceptionDao().profile(owner)!!
        repo.preconception.changeStatus(owner,row.revision,"PAUSED",LocalDate.now(clock).toString())
        assertTrue("暂停档案不产生提醒",events().none {it.targetType=="CUSTOM"})
        val paused=db.preconceptionDao().profile(owner)!!
        repo.preconception.changeStatus(owner,paused.revision,"ONGOING",LocalDate.now(clock).toString())
        assertTrue("恢复进行中后提醒重新投影",events().any {it.targetType=="CUSTOM"})
    }

    @Test fun preconceptionVisitReminderUsesNeutralVisitText()=runBlocking {
        val owner=profile()
        val visit=repo.saveVisit(null,owner,LocalDate.now(clock).plusDays(2),LocalTime.of(9,0),"合成医院","孕前咨询","")
        repo.setVisitReminder(visit,LocalDate.now(clock).plusDays(1).toString(),"09:30")
        val event=events().single {it.targetType=="VISIT" && it.targetId==visit}
        assertEquals("就诊提醒",event.title)
        assertFalse(event.publicBody.contains("产检"))
        assertFalse(event.body.contains("孕周"))
        assertTrue(runBlocking {scheduler.stillValid(event)})
    }

    @Test fun medicationReminderIsProjectedForPreconceptionArchive()=runBlocking {
        val owner=profile()
        val drug=repo.medications.saveDrug(DrugForm(pregnancyId=owner,name="合成叶酸",specification="0.4mg",dosageForm="片剂"))
        repo.medications.save(MedicationForm(pregnancyId=owner,medicationId=drug,name="合成叶酸",
            specification="0.4mg",dosageForm="片剂",dose="0.4",unit="mg",frequency="DAILY_TIMES",times="08:00",
            startDate=LocalDate.now(clock).toString()))
        val projected=events().filter {it.targetType=="MEDICATION"}
        assertTrue("备孕用药应产生提醒事件",projected.isNotEmpty())
        assertTrue(projected.all {it.pregnancyId==owner})
    }
}
