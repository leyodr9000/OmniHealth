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
import com.omnihealth.app.data.MealPhotoBackupExportRepository
import com.omnihealth.app.data.MealPhotoBackupExportWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PHOTO_BACKUP_MIME = "application/vnd.omnihealth.backup"

@Composable
internal fun MealPhotoBackupExportCard(repository: MealPhotoBackupExportRepository, isMiuix: Boolean, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    val createDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(PHOTO_BACKUP_MIME)) { uri ->
        if (uri == null) {
            exporting = false
            scope.launch { snackbar.showSnackbar("已取消创建；没有导出附件备份") }
        } else scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    MealPhotoBackupExportWriter.write(
                        snapshot = repository::snapshot,
                        openOutput = { context.contentResolver.openOutputStream(uri, "wt") },
                    )
                }
                snackbar.showSnackbar("已导出照片附件备份 v2；包含餐食记录和校验后的照片文件")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                snackbar.showSnackbar("v2 导出失败：目标文件可能为空或不完整，请删除后重试（${error.message ?: "未知错误"}）")
            } finally {
                exporting = false
            }
        }
    }
    StyleCard(isMiuix, Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            StyleText("含餐食照片备份 v2（实验）", isMiuix, role = TextRole.SectionTitle)
            StyleText("单独二进制格式，最多 500 张/64 MiB 图片；无压缩。下方可选择 v2 备份并预览后恢复；两项仍属实验功能，写入中断可能留下部分文件。", isMiuix)
            Row(Modifier.fillMaxWidth()) {
                StyleButton(if (exporting) "正在导出…" else "导出照片备份 v2", isMiuix, enabled = !exporting, onClick = {
                    exporting = true
                    try {
                        createDocument.launch("OmniHealth-photo-backup-v2.ohb")
                    } catch (_: Exception) {
                        exporting = false
                        scope.launch { snackbar.showSnackbar("无法打开系统文件选择器；没有写入备份") }
                    }
                })
            }
        }
    }
}
