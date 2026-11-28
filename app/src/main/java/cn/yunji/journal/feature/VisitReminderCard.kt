package cn.yunji.journal.feature

import cn.yunji.journal.core.designsystem.JournalMenuItem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cn.yunji.journal.core.designsystem.DesignIcon
import cn.yunji.journal.core.designsystem.JournalCardShape

@Composable
internal fun VisitReminderCard(
    date: String?,
    time: String?,
    busy: Boolean,
    onEdit: () -> Unit,
    onClear: () -> Unit,
) {
    val configured = date != null && time != null
    val summary = if (date != null && time != null) "提醒 · ${displayDate(date)} $time" else "提醒未设置"
    val colors = MaterialTheme.colorScheme
    var expanded by remember(date, time) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(if (date == null) "visit-reminder-set" else "visit-reminder-actions")
                .clip(JournalCardShape)
                .clickable(
                    enabled = !busy,
                    role = Role.Button,
                    onClickLabel = if (date == null) "设置提醒" else "管理提醒",
                    onClick = { if (date == null) onEdit() else expanded = true },
                ),
            shape = JournalCardShape,
            color = colors.surface,
        ) {
            Row(
                Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DesignIcon("ic-bell.svg", size = 18.dp, tint = colors.onSurfaceVariant)
                Text(
                    summary,
                    Modifier.weight(1f).testTag("visit-reminder-value"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                DesignIcon("cfd63.svg", size = 16.dp, tint = colors.onSurfaceVariant)
            }
        }
        Box(Modifier.align(Alignment.BottomEnd)) {
            DropdownMenu(
                expanded = expanded && !busy,
                onDismissRequest = { expanded = false },
                shape = JournalCardShape,
                containerColor = colors.surface,
                tonalElevation = 0.dp,
                shadowElevation = 4.dp,
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                JournalMenuItem(
                    text = { Text(if (configured) "修改提醒" else "设置提醒", Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                    modifier = Modifier.testTag("visit-reminder-set"),
                    onClick = { expanded = false; onEdit() },
                )
                JournalMenuItem(
                    text = { Text("关闭提醒", Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                    modifier = Modifier.testTag("clear-visit-reminder"),
                    onClick = { expanded = false; onClear() },
                )
            }
        }
    }
}
