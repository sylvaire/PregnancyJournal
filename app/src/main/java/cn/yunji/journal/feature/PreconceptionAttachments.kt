package cn.yunji.journal.feature

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.yunji.journal.core.database.AttachmentEntity
import cn.yunji.journal.core.designsystem.*

/**
 * Files belong to one record (single encrypted original) and are shown through ordered link rows.
 * Removing a link only hides it here; the original and any other record's link stay untouched.
 */
@Composable
internal fun PreconceptionAttachmentSection(kind: String,recordId: String,model: JournalViewModel,busy: Boolean) {
    val store=model.attachmentStore ?: return
    var preview by remember {mutableStateOf<AttachmentEntity?>(null)}
    val attachments by remember(kind,recordId) {store.recordAttachments(kind,recordId)}
        .collectAsStateWithLifecycle(emptyList())
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {uris->
        if(uris.isNotEmpty())model.importRecordAttachments(kind,recordId,uris)
    }
    JournalSectionTitle("照片或报告")
    if(attachments.isEmpty())JournalCard {
        Text("还没有资料",style=MaterialTheme.typography.bodyMedium)
        Text("照片与报告加密保存，只在此记录中显示；移除显示不会删除原件。",
            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
    attachments.forEach {attachment->RecordRow(attachment.name,
        if (attachment.mime == "application/pdf") "PDF · 点开预览" else "图片 · 点开预览",
        if (attachment.mime == "application/pdf") "ic-file-text.svg" else "ic-image.svg",
        {if(!busy)preview=attachment},Modifier.testTag("record-attachment-${attachment.id}"))
    }
    JournalSecondaryButton("添加照片或报告",Modifier.testTag("add-record-attachment"),enabled=!busy,
        onClick={runCatching {picker.launch(arrayOf("image/*","application/pdf"))}})
    preview?.let {attachment->DocumentPreviewDialog(attachment,model,close={preview=null},remove={
        model.removeRecordAttachment(kind,recordId,attachment.id)
        preview=null
    })}
}
