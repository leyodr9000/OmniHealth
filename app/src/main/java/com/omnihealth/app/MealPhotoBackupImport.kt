package com.omnihealth.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.omnihealth.app.data.MealPhotoBackupContainerV2
import com.omnihealth.app.data.MealPhotoBackupRestoreRepository
import com.omnihealth.app.data.MealPhotoFileStore
import com.omnihealth.app.data.UserRecordsBackupRepository
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

@Composable
internal fun MealPhotoBackupImportCard(
    database: com.omnihealth.app.data.OmniDatabase,
    recordsRepository: UserRecordsBackupRepository,
    fileStore: MealPhotoFileStore,
    isMiuix: Boolean,
    snackbar: SnackbarHostState,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val restoreRepository = remember(database, fileStore) { MealPhotoBackupRestoreRepository(database, fileStore, recordsRepository) }
    var staged by remember { mutableStateOf<MealPhotoBackupContainerV2.StagedContainer?>(null) }
    var busy by remember { mutableStateOf(false) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            var ownedStage: MealPhotoBackupContainerV2.StagedContainer? = null
            try {
                val container = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri) ?: throw IOException("PHOTO_BACKUP_INPUT_UNAVAILABLE")
                    val importContext = currentCoroutineContext()
                    MealPhotoBackupContainerV2.readToStagingAndClose(input, fileStore, ensureActive = { importContext.ensureActive() })
                        .also { ownedStage = it }
                }
                staged = container
                ownedStage = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (error.message == "MEAL_PHOTO_STAGING_QUOTA_EXCEEDED") {
                    snackbar.showSnackbar("照片暂存空间已达 128 MiB 上限；本机数据未更改。可取消已有预览或等待过期暂存文件清理后重试")
                } else {
                    snackbar.showSnackbar("照片备份无效或损坏；本机数据未更改 (${error.message ?: "读取失败"})")
                }
            } finally {
                ownedStage?.let { candidate ->
                    val failed = fileStore.discardAllBestEffort(candidate.stagedPhotos)
                    if (failed > 0) android.util.Log.w("OmniHealthPhotoImport", "Abandoned staging cleanup failures: $failed")
                }
                busy = false
            }
        } else scope.launch { snackbar.showSnackbar("已取消选择照片备份；本机数据未更改") }
    }
    StyleCard(isMiuix, androidx.compose.ui.Modifier.fillMaxWidth()) {
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(14.dp)) {
            StyleText("照片附件恢复 v2", isMiuix, role = TextRole.SectionTitle)
            StyleText("对所选文件执行格式、MIME、图像解码和 SHA-256 完整性校验（不验证来源真实性）。仅导入可信备份；确认将替换而非合并备份范围记录，Health Connect 缓存/同步状态与应用设置不包含在备份范围内。", isMiuix)
            StyleButton(if (busy) "正在校验…" else if (staged != null) "请先处理当前备份预览" else "选择照片备份 v2", isMiuix, enabled = !busy && staged == null, onClick = {
                try { open.launch(arrayOf("application/vnd.omnihealth.backup", "application/octet-stream")) }
                catch (_: Exception) { scope.launch { snackbar.showSnackbar("无法打开文件选择器") } }
            })
        }
    }
    DisposableEffect(staged) {
        val candidate = staged
        onDispose {
            if (candidate != null) {
                val discarded = candidate.discardPreview(fileStore)
                if (!discarded) android.util.Log.d("OmniHealthPhotoImport", "Preview disposal skipped because restore already owns the staged files")
            }
        }
    }
    staged?.let { candidate ->
        val backup = candidate.backup
        val dismiss = { staged = null }
        FormAlert(
            onDismissRequest = { if (!busy) dismiss() },
            title = { Text("确认恢复照片备份 v2？") },
            text = { Text("将覆盖而非合并本机全部备份范围记录（不可通过撤销恢复）：餐食 ${backup.meals.size}、饮水 ${backup.hydration.size}、体重 ${backup.weights.size}、心情 ${backup.moods.size}、心率 ${backup.heartRates.size}、步数 ${backup.steps.size}、睡眠 ${backup.sleep.size}、训练 ${backup.trainingSessions.size}；照片附件 ${candidate.parsed.attachments.size} 张。Health Connect 缓存/同步状态和应用设置不在备份范围内。文件已通过格式/长度/MIME/SHA-256/图像解码检查并暂存在私有目录；哈希不证明备份来源可信。取消预览时会尝试删除暂存文件；若应用被强制停止，暂存可能保留至启动清理。") }, 
            confirmButton = {
                FormLink(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            restoreRepository.restore(candidate)
                            staged = null
                            snackbar.showSnackbar("照片备份 v2 恢复完成；Health Connect 数据与同步状态保留")
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            staged = null
                            snackbar.showSnackbar("恢复操作未能完成。Room 事务失败时数据库会回滚；新文件清理会尽力补偿。若应用被强制停止或系统中断，请重新打开应用并核对数据 (${error.message ?: "未知错误"})")
                        } finally { busy = false }
                    }
                }) { Text(if (busy) "正在恢复…" else "确认替换") }
            },
            dismissButton = { FormLink(enabled = !busy, onClick = dismiss) { Text("取消") } },
        )
    }
}

