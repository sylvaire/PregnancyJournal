package cn.yunji.journal.core.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * 全站统一的次要按钮规格。
 *
 * 原来 10 处 `OutlinedButton` 各写一套：4 处显式 `heightIn(min = 56.dp)`、6 处不设高度（M3 默认 40dp），
 * 而主按钮 `JournalButton` 是 52dp —— 出现了「次按钮比主按钮更高」的倒挂。
 * 这里固定 52dp / 26dp 圆角 / outline 描边，与主按钮同高同圆角，只差填充。
 *
 * 用于「选择药品」「选择日期」「展开范围」这类**与主按钮并列**的次要动作。
 * 行内小操作（如「删除」「重试」）请用 `JournalTextAction`。
 */
@Composable fun JournalSecondaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true,
    icon: String? = null, onClick: () -> Unit) {
    OutlinedButton(onClick, modifier.fillMaxWidth().heightIn(min = 52.dp), enabled,
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.dp, if (enabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary)) {
        JournalButtonLabel(text, icon)
    }
}

/**
 * 行内动作（普通操作为文字，危险操作为警示描边按钮）。
 *
 * 全站 167 处 `TextButton` 承担了 4 种语义却没统一规格。这里收敛出两种：
 * - `danger = true`：错误色描边，用于「删除」「彻底删除」「清除连接」等警示操作；
 * - `danger = false`：主色，用于「重试」「刷新」「查看全部」等。
 *
 * 统一 `heightIn(min = 48.dp)` 保证触摸目标达标（此前 `JournalApp` 的「查看备份状态」只有 18dp 高）。
 */
@Composable fun JournalTextAction(text: String, modifier: Modifier = Modifier, enabled: Boolean = true,
    danger: Boolean = false, onClick: () -> Unit) {
    if (danger) {
        OutlinedButton(onClick, modifier.heightIn(min = 48.dp), enabled = enabled,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = if (enabled) 0.6f else 0.12f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
        return
    }
    TextButton(onClick, modifier.heightIn(min = 48.dp), enabled = enabled,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge,
            color = if (!enabled) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            else MaterialTheme.colorScheme.primary)
    }
}

/** 短标题/摘要分列，完整内容放不下时上下排列，避免等分宽度造成单字折行。 */
@Composable fun JournalContentHeading(title:String,summary:String) {
    val titleStyle = MaterialTheme.typography.titleMedium
    val summaryStyle = MaterialTheme.typography.bodyLarge
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val required = measurer.measure(AnnotatedString(title), titleStyle).size.width +
            measurer.measure(AnnotatedString(summary), summaryStyle).size.width + with(density) {16.dp.roundToPx()}
        if (required > with(density) {maxWidth.roundToPx()}) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = titleStyle)
                Text(summary, style = summaryStyle, color = MaterialTheme.colorScheme.primary)
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                Text(title, Modifier.weight(1f), style = titleStyle)
                Text(summary, style = summaryStyle, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** 统一小节标题的字号与颜色。 */
@Composable fun JournalSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground)
}

/**
 * 统一的表单字段（对应 Ardot `孕迹/Field`，56 dp 高）。
 *
 * 设计稿 `7:2485 孕迹/Field` 早已定义 56dp 高，但代码侧 48 处 `OutlinedTextField` 全是裸调用、
 * 高度各写各的。这里按设计稿固定 56dp / 16dp 圆角，错误态走主题 error 色。
 */
@Composable fun JournalField(value: String, onValueChange: (String) -> Unit, label: String,
    modifier: Modifier = Modifier, enabled: Boolean = true, isError: Boolean = false,
    singleLine: Boolean = true, minLines: Int = 1, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    placeholder: String? = null, supportingText: String? = null, readOnly: Boolean = false,
    trailingIcon: (@Composable () -> Unit)? = null,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions(),
    visualTransformation: VisualTransformation = VisualTransformation.None) {
    OutlinedTextField(value, onValueChange, modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = enabled,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = supportingText?.let { { Text(it) } },
        trailingIcon = trailingIcon,
        isError = isError, singleLine = singleLine, minLines = minLines, maxLines = maxLines, readOnly = readOnly,
        shape = RoundedCornerShape(16.dp), keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation)
}

/**
 * 统一的勾选框。
 *
 * 3 处裸 `Checkbox` 用的是 Material3 默认样式（2dp 近直角），与全站 12/16/20/26dp 圆角体系肉眼可见断裂。
 * M3 的 `Checkbox` 没有 `shape` 参数，只能靠 `Modifier.clip` 把方角裁成 6dp 圆角。
 * 整行可点（含文字），保证 48dp 触摸目标。
 */
@Composable fun JournalCheckboxRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit, label: String,
    modifier: Modifier = Modifier, enabled: Boolean = true) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        JournalCheckbox(checked, onCheckedChange = null, enabled = enabled)
        Text(label, style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f))
    }
}

/** 仅勾选框本体（需自行布局标签时用）。 */
@Composable fun JournalCheckbox(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier,
    enabled: Boolean = true) {
    Checkbox(checked, onCheckedChange, modifier.clip(RoundedCornerShape(6.dp)), enabled = enabled,
        colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary,
            uncheckedColor = MaterialTheme.colorScheme.outline, checkmarkColor = MaterialTheme.colorScheme.onPrimary))
}

/**
 * 统一的加载态。
 *
 * 22 处裸 `CircularProgressIndicator` 分布在 8 个文件，有的居中、有的左对齐、有的带文案有的不带。
 * 这里给出「居中 + 可选文案」的标准形态。
 */
@Composable fun JournalLoading(modifier: Modifier = Modifier, text: String? = null) {
    Column(modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        if (text != null) Text(text, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * 统一的错误提示。
 *
 * 29 处裸 `Text(..., color = colorScheme.error)` 有的在卡片里、有的贴边、有的带重试、有的不带。
 * 这里统一为「errorContainer 圆角块 + error 文字 + 可选重试动作」。
 */
@Composable fun JournalError(message: String, modifier: Modifier = Modifier,
    retry: (() -> Unit)? = null, retryLabel: String = "重试") {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer)
            if (retry != null) JournalTextAction(retryLabel, onClick = retry)
        }
    }
}

/**
 * 统一的分隔线。
 *
 * 2 处裸 `HorizontalDivider` 用 M3 默认 1dp + 默认色，与全站 outline 色不一致。
 */
@Composable fun JournalDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier, thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
}

/**
 * 全屏二级页顶栏（用于 `Dialog(usePlatformDefaultWidth = false)` 的全屏容器）。
 *
 * `DocumentPreview` 与 `ReminderSettingsScreen` 各自手写了一套顶栏，且两者互不相同
 * （前者 `titleLarge` + 「返回」文字按钮，后者 `headlineMedium` 但无返回键）。
 * 这里抽出与 `JournalPageHeader` 完全一致的视觉：28sp 标题 + 12sp 副标题 + 左侧旋转 chevron。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun JournalFullScreenHeader(title: String, subtitle: String? = null,
    onBack: (() -> Unit)? = null, compact: Boolean = false, actions: @Composable FlowRowScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars)
        .padding(horizontal = 12.dp, vertical = 8.dp)) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalAlignment = Alignment.CenterVertically) {
        // 全屏 Dialog 会叠在 JournalPage 之上，两者顶栏若都用 navigate-up 会让语义树出现两个
        // 同名返回键；这里用 fullscreen-navigate-up 区分，页面顶栏仍是 navigate-up。
        if (onBack != null) IconButton(onBack, Modifier.testTag("fullscreen-navigate-up")) {
            Box(Modifier.rotate(if (LocalLayoutDirection.current == LayoutDirection.Ltr) 180f else 0f)) {
                DesignIcon("cfd63.svg", description = "返回上一级")
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, Modifier.semantics { heading() }, style = if(compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineMedium)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if(compact)1 else 2, overflow = TextOverflow.Ellipsis)
        }
        if(compact) FlowRow(Modifier.widthIn(max=320.dp),horizontalArrangement=Arrangement.End,content=actions)
      }
      if(!compact) FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, content = actions)
    }
}

/**
 * 可点卡片的统一按压反馈。
 *
 * 全站可点行（RecordRow、TimelineRecordRow、HomeQuickAction、杏色备注卡）此前只有 Material 默认水波纹，
 * 没有任何缩放/提亮反馈，在深色背景或软绿卡片上水波纹几乎看不见，点下去像没反应。
 * 按下立即缩到 0.97，松手后平滑回位。缩放只作用于绘制层。
 */
fun Modifier.journalPressable(interactionSource: MutableInteractionSource): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale = animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = if (pressed) snap() else tween(120, easing = LinearOutSlowInEasing),
        label = "pressScale")
    this.graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

/**
 * 详情页的键值行（`标签  值` 两端对齐）。
 *
 * 「原始记录详情」「恢复预览」「云端清理统计」等页面此前各自手写
 * `Row(SpaceBetween){ Text(label); Text(value) }`，标签与数值的字重、颜色都不统一，
 * 长数值还会把标签挤成两行。这里统一：
 * 短内容在一行内两端对齐；放大字体或长内容放不下时改为上下排列，完整保留标签和值。
 */
@Composable fun JournalKeyValue(label: String, value: String, modifier: Modifier = Modifier,
    emphasize: Boolean = false) {
    val style = MaterialTheme.typography.bodyMedium
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        val requiredWidth = measurer.measure(AnnotatedString(label), style).size.width +
            measurer.measure(AnnotatedString(value), style).size.width + with(density) { 16.dp.roundToPx() }
        if (requiredWidth > with(density) { maxWidth.roundToPx() }) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(label, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = style,
                    color = if (emphasize) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                Text(label, Modifier.weight(1f), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = style,
                    color = if (emphasize) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** 为设置文字预留可换行空间，开关保持完整尺寸与固定间距。 */
@Composable fun JournalSettingRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true, switchModifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        JournalSwitch(checked, onCheckedChange, modifier = switchModifier, enabled = enabled)
    }
}

/** 将菜单项的按压和焦点反馈限制在内缩的圆角区域。 */
@Composable
fun JournalMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) {
    DropdownMenuItem(
        text = text,
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 4.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .then(modifier),
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 8.dp),
    )
}
