package cn.yunji.journal.feature

import android.app.TimePickerDialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.ContextThemeWrapper
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import cn.yunji.journal.core.designsystem.DesignIcon
import cn.yunji.journal.core.designsystem.JournalField
import cn.yunji.journal.core.designsystem.JournalError
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pickers follow this Chinese-only application's language, without changing the device locale. */
@Composable internal fun ChinesePickerContent(content: @Composable () -> Unit) {
    val configuration = LocalConfiguration.current
    val chinese = remember(configuration) { Configuration(configuration).apply { setLocale(Locale.SIMPLIFIED_CHINESE) } }
    val context = chinesePickerContext()
    CompositionLocalProvider(LocalConfiguration provides chinese, LocalContext provides context, content = content)
}

@Composable internal fun chinesePickerContext(): Context {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) {
        ContextThemeWrapper(context, android.R.style.Theme_DeviceDefault_Dialog).apply {
            applyOverrideConfiguration(Configuration(configuration).apply { setLocale(Locale.SIMPLIFIED_CHINESE) })
        }
    }
}

/** A clock picker assists entry; manual input retains seconds and existing time-zone validation. */
@Composable internal fun RecordTimeField(value: String, update: (String) -> Unit, label: String,
    modifier: Modifier = Modifier, enabled: Boolean = true, seconds: Boolean = false, appendToList: Boolean = false,
    isError: Boolean = false) {
    var show by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(enabled) { if (!enabled) show = false }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    JournalField(value, { error=null;update(it.take(if(appendToList)100 else 18)) }, label, modifier=modifier, enabled=enabled, isError=isError,
        placeholder=if(appendToList) "例如 08:00,20:00" else if(seconds) "例如 09:30:00" else "例如 09:30",
        trailingIcon={ IconButton(onClick={focus.clearFocus();show=true},enabled=enabled) {
            DesignIcon("ic-clock.svg", description="选择$label")
        } })
    error?.let {JournalError(it)}
    if(show && enabled) {
        val initial = remember {
            runCatching {LocalTime.parse(if(appendToList)value.substringAfterLast(',').trim() else value)}
                .getOrDefault(LocalTime.of(9,0))
        }
        JournalTimePicker(initial, onDismiss = { show = false }) { hour, minute ->
            val result=LocalTime.of(hour,minute,initial.second,initial.nano)
            val selected=result.format(if(initial.nano!=0) DateTimeFormatter.ISO_LOCAL_TIME else
                DateTimeFormatter.ofPattern(if(seconds || initial.second!=0) "HH:mm:ss" else "HH:mm",Locale.ROOT))
            val candidate=if(appendToList) (value.split(',').map(String::trim).filter(String::isNotBlank)+selected).distinct().joinToString(",") else selected
            if(candidate.length>100) error="时刻过多，请先删除不需要的时刻。" else {error=null;update(candidate)}
        }
    }
}

@Composable
internal fun JournalTimePicker(initial: LocalTime, onDismiss: () -> Unit, onConfirm: (Int, Int) -> Unit) {
    val context = chinesePickerContext()
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh.toArgb()
    val primary = MaterialTheme.colorScheme.primary.toArgb()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val density = LocalDensity.current
    val containerWidth = LocalWindowInfo.current.containerSize.width
    val radius = with(density) { 24.dp.toPx() }
    val inset = with(density) { 16.dp.roundToPx() }
    val width = minOf(containerWidth, with(density) { 392.dp.roundToPx() })
    val dismiss by rememberUpdatedState(onDismiss)
    val confirm by rememberUpdatedState(onConfirm)
    DisposableEffect(context, surface, primary, muted, radius, inset, width) {
        val dialog = TimePickerDialog(
            context, cn.yunji.journal.R.style.JournalTimePickerDialog,
            { _, hour, minute -> confirm(hour, minute) }, initial.hour, initial.minute, true,
        )
        dialog.setOnDismissListener { dismiss() }
        dialog.show()
        val background = GradientDrawable().apply {
            setColor(surface)
            cornerRadius = radius
        }
        dialog.window?.apply {
            setBackgroundDrawable(InsetDrawable(background, inset))
            setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
        }
        dialog.getButton(TimePickerDialog.BUTTON_POSITIVE).setTextColor(primary)
        dialog.getButton(TimePickerDialog.BUTTON_NEGATIVE).setTextColor(muted)
        onDispose {
            dialog.setOnDismissListener(null)
            dialog.dismiss()
        }
    }
}

/** 全站统一的中文日期选择弹窗，遵循主题容器色与 24 dp 圆角。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JournalDatePickerDialog(
    initialDate: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    maxDate: LocalDate? = null,
) {
    ChinesePickerContent {
        val initial = initialDate?.takeIf(String::isNotBlank)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val state = rememberDatePickerState(
            initialSelectedDateMillis = initial?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    maxDate == null || !Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().isAfter(maxDate)
            },
        )
        val calendarMaxHeight = with(LocalDensity.current) {
            (LocalWindowInfo.current.containerSize.height.toDp() - 100.dp).coerceAtLeast(120.dp)
        }
        val surface = MaterialTheme.colorScheme.surface
        DatePickerDialog(
            onDismissRequest = onDismiss,
            shape = RoundedCornerShape(24.dp),
            colors = DatePickerDefaults.colors(containerColor = surface),
            confirmButton = {
                TextButton(
                    enabled = state.selectedDateMillis != null,
                    onClick = {
                        state.selectedDateMillis?.let {
                            onConfirm(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString())
                        }
                        onDismiss()
                    },
                ) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        ) {
            Box(
                Modifier.heightIn(max = calendarMaxHeight).testTag("date-picker-scroll")
                    .verticalScroll(rememberScrollState()),
            ) {
                ChinesePickerContent {
                    DatePicker(
                        state = state,
                        colors = DatePickerDefaults.colors(containerColor = surface),
                        headline = {
                            val selected = state.selectedDateMillis?.let {
                                Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                            }
                            Text(
                                selected?.format(DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.CHINA)) ?: "未选择日期",
                                Modifier.padding(start = 24.dp, end = 12.dp, bottom = 12.dp),
                                style = if (LocalDensity.current.fontScale > 1.3f) MaterialTheme.typography.titleMedium
                                    else MaterialTheme.typography.headlineSmall,
                            )
                        },
                    )
                }
            }
        }
    }
}
