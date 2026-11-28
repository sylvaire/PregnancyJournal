package cn.yunji.journal.feature

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import cn.yunji.journal.BuildConfig
import cn.yunji.journal.core.designsystem.RecordRow
import cn.yunji.journal.core.network.GitHubUpdates
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun AppUpdateEntry() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var update by remember { mutableStateOf<GitHubUpdates.Update?>(null) }

    RecordRow(
        "检查更新",
        if (checking) "正在检查…" else "当前版本 ${BuildConfig.VERSION_NAME}",
        "ic-refresh.svg",
    ) {
        if (!checking) {
            checking = true
            scope.launch {
                try {
                    update = GitHubUpdates.check(BuildConfig.VERSION_NAME)
                    if (update == null) message = "已是最新版本。"
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    message = "暂时无法连接 GitHub，请稍后重试。"
                } finally {
                    checking = false
                }
            }
        }
    }
    val available = update
    val status = message
    if (available != null || status != null) {
        val dismiss = { update = null; message = null }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(available?.let { "发现新版本 ${it.version}" } ?: "检查更新") },
            text = {
                Text(status ?: if (available?.downloadUrl != null) {
                    "将在浏览器下载 APK，下载完成后可打开安装。"
                } else {
                    "新版的正式安装包尚未上线，可以到 GitHub 查看发布详情。"
                })
            },
            confirmButton = {
                TextButton({
                    val url = available?.downloadUrl ?: GitHubUpdates.releasesPage
                    dismiss()
                    if (available != null) {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        } catch (_: ActivityNotFoundException) {
                            message = "无法打开浏览器。"
                        }
                    }
                }) {
                    Text(if (available == null) "确定" else if (available.downloadUrl != null) "下载 APK" else "查看发布")
                }
            },
            dismissButton = if (available != null) {
                { TextButton(onClick = dismiss) { Text("稍后") } }
            } else null,
        )
    }
}
