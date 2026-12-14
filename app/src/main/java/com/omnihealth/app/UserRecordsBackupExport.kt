package com.omnihealth.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.omnihealth.app.data.UserRecordsBackupCodecV1
import com.omnihealth.app.data.UserRecordsBackupExportPolicy
import com.omnihealth.app.data.UserRecordsBackupRepository
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val BACKUP_MIME_TYPE = "application/json"
private val BACKUP_FILENAME_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)

/** SAF export entry point. Import/restore is intentionally not implied by this control. */
@Composable
internal fun UserRecordsBackupExportCard(
    repository: UserRecordsBackupRepository,
    isMiuix: Boolean,
    snackbar: SnackbarHostState,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    val createDocument = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(BACKUP_MIME_TYPE),
    ) { uri ->
        if (uri == null) {
            exporting = false
            scope.launch { snackbar.showSnackbar("已取消创建文件，未导出备份") }
        } else {
            scope.launch {
                try {
                    val snapshot = withContext(Dispatchers.IO) {
                        val snapshot = repository.snapshot()
                        UserRecordsBackupCodecV1.measureUtf8Bytes(snapshot)
                        val output = context.contentResolver.openOutputStream(uri, "wt")
                            ?: throw IOException("Could not open destination")
                        output.use { UserRecordsBackupCodecV1.writeTo(snapshot, it) }
                        snapshot
                    }
                    val count = snapshot.meals.size + snapshot.hydration.size + snapshot.weights.size + snapshot.moods.size +
                        snapshot.heartRates.size + snapshot.steps.size + snapshot.sleep.size + snapshot.trainingSessions.size
                    snackbar.showSnackbar("已导出 JSON v1：$count 条本机用户记录；不含 Health Connect 缓存/同步状态")
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    val message = when {
                        error is IllegalArgumentException && error.message == "BACKUP_TOO_LARGE" ->
                            "导出失败：内容超过 16 MiB，未写入备份；系统可能已创建空文件，可删除"
                        error is IllegalArgumentException && error.message == "BACKUP_TOO_MANY_RECORDS" ->
                            "导出失败：记录超过 ${UserRecordsBackupExportPolicy.MAX_RECORDS} 条限制；系统可能已创建空文件，可删除"
                        else -> "导出失败：目标文件可能为空或仅部分写入；请删除不完整文件后重试"
                    }
                    snackbar.showSnackbar(message)
                } finally {
                    exporting = false
                }
            }
        }
    }

    StyleCard(isMiuix, Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            StyleText("本机数据备份", isMiuix, role = TextRole.SectionTitle)
            StyleText("导出 JSON v1 用户记录；不含 Health Connect 来源快照、同步状态、附件或应用设置。本卡仅创建备份文件；导入/恢复请使用独立入口并先预览确认。", isMiuix)
            Row(Modifier.fillMaxWidth()) {
                StyleButton(
                    text = if (exporting) "正在导出…" else "导出 JSON 备份",
                    isMiuix = isMiuix,
                    enabled = !exporting,
                    onClick = {
                        exporting = true
                        val filename = "OmniHealth-backup-v1-${BACKUP_FILENAME_TIME.format(LocalDateTime.now())}.json"
                        try {
                            createDocument.launch(filename)
                        } catch (error: Exception) {
                            exporting = false
                            scope.launch { snackbar.showSnackbar("无法打开系统文件选择器；没有生成备份") }
                        }
                    },
                )
            }
        }
    }
}
