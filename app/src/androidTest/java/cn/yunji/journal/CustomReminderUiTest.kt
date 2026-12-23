package cn.yunji.journal

import android.view.View
import android.widget.TimePicker
import androidx.compose.ui.test.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.withId
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Uses the isolated encrypted fixture from PageMatrixBaseTest; never touches the installed journal. */
class CustomReminderUiTest : PageMatrixBaseTest() {
    @Test fun invalidTitleAndPastSingleReminderStayInEditor() {
        val initialDate = java.time.LocalDateTime.now().plusHours(1).toLocalDate()
        val pastDate = LocalDate.now().minusDays(1)
        launchApp();openProfileRow("提醒设置")
        ui.onNodeWithTag("custom-reminder-add").performScrollTo().performClick()
        ui.onNodeWithTag("custom-reminder-save").performClick()
        ui.onNodeWithText("请输入提醒标题").assertExists()
        assertTrue(runBlocking { db.journalDao().allCustomReminders().isEmpty() })
        ui.onNodeWithTag("custom-reminder-title").performTextInput("过期测试")
        closeSoftKeyboard();settle()
        ui.onNodeWithText("提醒日期",substring=true).performScrollTo().assertIsDisplayed().performClick()
        pickComposeDate(initialDate, pastDate)
        ui.onNodeWithTag("custom-reminder-save").performClick()
        ui.onNodeWithText("单次提醒时间必须在未来").assertExists()
        assertTrue(runBlocking { db.journalDao().allCustomReminders().isEmpty() })
    }

    @Test fun dateTimeAndWeeklyEndPickersPersistChosenValues() {
        val initialDate = java.time.LocalDateTime.now().plusHours(1).toLocalDate()
        val start=LocalDate.now().plusDays(2)
        val end=start.plusDays(7)
        launchApp();openProfileRow("提醒设置")
        ui.onNodeWithTag("custom-reminder-add").performScrollTo().performClick()
        ui.onNodeWithTag("custom-reminder-title").performTextInput("选择器合成提醒")
        closeSoftKeyboard()
        ui.onNodeWithText("提醒日期",substring=true).performScrollTo().performClick()
        pickComposeDate(initialDate, start)
        ui.onNode(hasText("提醒时间",substring=true) and hasClickAction()).performScrollTo().performClick()
        onView(isAssignableFrom(TimePicker::class.java)).perform(changeTime(10,15))
        onView(isAssignableFrom(TimePicker::class.java)).check { view, error ->
            if(error!=null)throw error
            assertEquals(10,(view as TimePicker).hour)
            assertEquals(15,view.minute)
        }
        onView(withId(android.R.id.button1)).perform(click())
        ui.waitUntil(5_000) { ui.onAllNodes(hasText("10:15", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("custom-reminder-repeat-WEEKLY").performScrollTo().performClick()
        ui.onNodeWithText("设置结束日期").performScrollTo().performClick()
        pickComposeDate(start, end)
        ui.onNodeWithTag("custom-reminder-save").performClick()
        ui.waitUntil(10_000) { runBlocking { db.journalDao().allCustomReminders().size==1 } }
        val row=runBlocking { db.journalDao().allCustomReminders().single() }
        assertEquals(start.toString(),row.startDate)
        assertEquals("10:15",row.localTime)
        assertEquals("WEEKLY",row.repeat)
        assertEquals(end.toString(),row.endDate)
    }

    private fun pickComposeDate(initial: LocalDate, target: LocalDate) {
        ui.waitUntil(5_000) { ui.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
        val delta = (target.year - initial.year) * 12 + (target.monthValue - initial.monthValue)
        val navLabel = if (delta >= 0) "转到下个月" else "转到上个月"
        repeat(kotlin.math.abs(delta)) {
            ui.onNodeWithContentDescription(navLabel).performClick()
            ui.waitForIdle()
        }
        val dayLabel = target.format(DateTimeFormatter.ofPattern("yyyy年M月d日EEEE", Locale.CHINA))
        if (ui.onAllNodesWithText(dayLabel).fetchSemanticsNodes().isEmpty() ||
            runCatching { ui.onNodeWithText(dayLabel).assertIsDisplayed() }.isFailure) {
            repeat(2) { ui.onNodeWithTag("date-picker-scroll").performTouchInput { swipeUp() } }
        }
        ui.onNodeWithText(dayLabel).performClick()
        ui.onNodeWithText("确定").performClick()
        ui.waitForIdle()
    }

    private fun changeTime(hour:Int,minute:Int)=object:ViewAction {
        override fun getConstraints(): Matcher<View> = isAssignableFrom(TimePicker::class.java)
        override fun getDescription()="set time to $hour:$minute"
        override fun perform(controller:UiController,view:View) {
            view.clearFocus()
            (view as TimePicker).hour=hour
            view.minute=minute
            view.clearFocus()
            controller.loopMainThreadUntilIdle()
        }
    }

    @Test fun createEditAndDeleteFromReminderSettings() {
        launchApp()
        openProfileRow("提醒设置")
        ui.onNodeWithTag("custom-reminder-add").performScrollTo().performClick()
        ui.onNodeWithTag("custom-reminder-title").performTextInput("合成自定义提醒")
        closeSoftKeyboard();settle()
        ui.onNodeWithTag("custom-reminder-repeat-DAILY").performScrollTo().assertIsDisplayed().performClick()
        // 标签选中态有 160 ms 颜色过渡；全量负载下点击可能落在过渡/滚动动画期间。
        // 先等选中态进入语义树再保存（只同步，不放宽断言）。
        ui.onNodeWithTag("custom-reminder-repeat-DAILY").assertIsSelected()
        ui.onNodeWithTag("custom-reminder-save").performClick()
        ui.waitUntil(10_000) { runBlocking { db.journalDao().allCustomReminders().size == 1 } }
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("custom-reminder-save").fetchSemanticsNodes().isEmpty() }
        val id = runBlocking { db.journalDao().allCustomReminders().single().id }
        assertEquals("DAILY",runBlocking { db.journalDao().customReminder(id)?.repeat })

        ui.onNodeWithTag("custom-reminder-edit-$id").performScrollTo().performClick()
        ui.onNodeWithTag("custom-reminder-title").performTextReplacement("修改后的提醒")
        closeSoftKeyboard();settle()
        ui.onNodeWithTag("custom-reminder-save").performClick()
        try { ui.waitUntil(10_000) { runBlocking { db.journalDao().customReminder(id)?.title == "修改后的提醒" } } }
        catch (timeout: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError("修改提醒未保存：当前=${runBlocking { db.journalDao().customReminder(id) }}；界面=${ui.onRoot().printToString()}", timeout)
        }
        assertEquals(2L,runBlocking { db.journalDao().customReminder(id)?.revision })
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("custom-reminder-save").fetchSemanticsNodes().isEmpty() }
        // The save snackbar is transient feedback and can cover this row in a short viewport.
        // Snackbar delay uses the Compose clock; wall-clock polling alone may leave it visible.
        ui.mainClock.advanceTimeBy(10_000)
        ui.waitUntil(10_000) { ui.onAllNodesWithText("提醒已保存").fetchSemanticsNodes().isEmpty() }
        settle()

        ui.onNodeWithTag("custom-reminder-more-$id").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("custom-reminder-delete-$id").assertDoesNotExist()
        settle()
        val evidence=java.io.File(context.getExternalFilesDir(null),"verification/ux-next-reminder").apply {mkdirs()}
        java.io.File(evidence,"before-delete.txt").writeText(ui.onRoot().printToString())
        val bitmap=ui.onRoot().captureToImage()
        java.io.File(evidence,"before-delete.png").outputStream().use {bitmap.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
        ui.onNodeWithTag("custom-reminder-more-$id").performClick()
        ui.onNodeWithTag("custom-reminder-delete-$id").assertIsDisplayed().performClick()
        // The confirmation dialog is a separate composition; under cold/loaded emulators it may take a
        // frame or two to appear, so wait for it instead of clicking immediately.
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("custom-reminder-confirm-delete").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("custom-reminder-confirm-delete").performClick()
        ui.waitUntil(10_000) { runBlocking { db.journalDao().customReminder(id) == null } }
        assertTrue(runBlocking { db.journalDao().allCustomReminders().isEmpty() })
    }
}
