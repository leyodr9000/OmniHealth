package com.omnihealth.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.omnihealth.app.data.UserRecordsBackupImportPolicy
import com.omnihealth.app.data.UserRecordsBackupRepository
import com.omnihealth.app.data.UserRecordsBackupV1
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class BackupRestorePreview(
    val imported: UserRecordsBackupV1,
    val current: UserRecordsBackupV1,
    val activeTrainingCountAtPreview: Int,
    val photoAttachmentCountAtPreview: Int,
)

/** Bounded SAF read, validated preview, and explicit replace-scope restore confirmation. */
@Composable
internal fun UserRecordsBackupImportCard(
    repository: UserRecordsBackupRepository,
    isMiuix: Boolean,
    snackbar: SnackbarHostState,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<BackupRestorePreview?>(null) }

    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            working = false
            scope.launch { snackbar.showSnackbar("已取消选择；本机数据未更改") }
        } else {
            working = true
            scope.launch {
                try {
                    val loaded = withContext(Dispatchers.IO) {
                        val input = context.contentResolver.openInputStream(uri)
                            ?: throw IOException("Could not open selected backup")
                        val bytes = input.use { UserRecordsBackupImportPolicy.readBounded(it) }
                        val imported = UserRecordsBackupImportPolicy.decodeDocument(bytes)
                        val current = repository.snapshot(createdAtEpochMillis = 0L)
                        val activeTrainingCount = repository.countAllActiveTrainingSessions()
                        BackupRestorePreview(
                            imported = imported,
                            current = current,
                            activeTrainingCountAtPreview = activeTrainingCount,
                            photoAttachmentCountAtPreview = repository.countMealPhotoAttachments(),
                        )
                    }
                    preview = loaded
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    snackbar.showSnackbar(importErrorMessage(error))
                } finally {
                    working = false
                }
            }
        }
    }

    StyleCard(isMiuix, Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            StyleText("恢复本机数据", isMiuix, role = TextRole.SectionTitle)
            StyleText("选择 JSON v1 文件后先查看覆盖范围和记录数；只有确认后才会替换本机用户记录。Health Connect 数据和同步状态保留。", isMiuix)
            Row(Modifier.fillMaxWidth()) {
                StyleButton(
                    text = if (working) "正在读取/恢复…" else "选择备份并预览",
                    isMiuix = isMiuix,
                    enabled = !working && preview == null,
                    onClick = {
                        working = true
                        try {
                            openDocument.launch(arrayOf("application/json", "text/json"))
                        } catch (error: Exception) {
                            working = false
                            scope.launch { snackbar.showSnackbar("无法打开系统文件选择器；本机数据未更改") }
                        }
                    },
                )
            }
        }
    }

    preview?.let { candidate ->
        val importedTotal = candidate.imported.totalRecords()
        val currentTotal = candidate.current.totalRecords()
        val counts = listOf(
            "餐食" to (candidate.current.meals.size to candidate.imported.meals.size),
            "饮水" to (candidate.current.hydration.size to candidate.imported.hydration.size),
            "体重" to (candidate.current.weights.size to candidate.imported.weights.size),
            "心情" to (candidate.current.moods.size to candidate.imported.moods.size),
            "心率" to (candidate.current.heartRates.size to candidate.imported.heartRates.size),
            "本机步数" to (candidate.current.steps.size to candidate.imported.steps.size),
            "手工睡眠" to (candidate.current.sleep.size to candidate.imported.sleep.size),
            "训练" to (candidate.current.trainingSessions.size to candidate.imported.trainingSessions.size),
        )
        val createdAt = remember(candidate.imported.createdAtEpochMillis) {
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z").format(
                Instant.ofEpochMilli(candidate.imported.createdAtEpochMillis).atZone(ZoneId.systemDefault()),
            )
        }
        FormAlert(
            onDismissRequest = { if (!working) preview = null },
            title = { Text("确认替换本机备份范围？") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("格式：JSON v${com.omnihealth.app.data.UserRecordsBackupCodecV1.FORMAT_VERSION} · schema ${com.omnihealth.app.data.UserRecordsBackupCodecV1.ROOM_SCHEMA_VERSION} · 创建于 $createdAt")
                    Text(if (importedTotal == 0) "警告：此文件没有记录；确认后将清空备份范围内全部本机用户记录。再次选择同一文件仍是替换，不会累积记录。" else "操作：替换当前备份范围内全部手工/本机用户记录。读取预览时当前 $currentTotal 条 → 文件 $importedTotal 条；此后新增的范围内记录也会被替换。空记录类别也会清空该类别的现有范围记录。再次选择同一文件仍是替换，不会累积记录。")
                    counts.forEach { (label, amounts) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(label)
                            Text("${amounts.first} → ${amounts.second}")
                        }
                    }
                    Text("Health Connect 原始/缓存行与同步状态不在文件中，恢复时会保留；附件、设置与 Room ID 不备份，恢复后由 Room 生成新 ID。")
                    if (candidate.photoAttachmentCountAtPreview > 0) Text("当前有 ${candidate.photoAttachmentCountAtPreview} 张餐食照片附件；JSON v1 不含附件，为防止恢复后丢失照片关联，本次恢复将被拒绝。请先逐张移除附件或保留现状，待便携附件备份格式实现后再恢复。")
                    if (candidate.activeTrainingCountAtPreview > 0 || candidate.imported.trainingSessions.any { it.endedAtEpochMillis == null }
                    ) {
                        Text("包含活动训练会话；应用最多允许一个活动会话。若与未包含的数据冲突，恢复会失败并回滚。")
                    }
                    Text("取消不会更改本机数据。")
                }
            },
            confirmButton = {
                FormLink(
                    enabled = !working && candidate.photoAttachmentCountAtPreview == 0,
                    onClick = {
                        if (!working && candidate.photoAttachmentCountAtPreview == 0) {
                            working = true
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { repository.replaceUserRecords(candidate.imported) }
                                    preview = null
                                    snackbar.showSnackbar("恢复完成：$importedTotal 条用户记录；Health Connect 数据与同步状态保留")
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    snackbar.showSnackbar("恢复失败；本机数据未更改（若已开始写入事务则已回滚）。请检查冲突或备份内容后重试。")
                                } finally {
                                    working = false
                                }
                            }
                        }
                    },
                ) { Text(if (working) "正在恢复…" else "确认替换") }
            },
            dismissButton = {
                FormLink(enabled = !working, onClick = { preview = null }) { Text("取消") }
            },
        )
    }
}

private fun UserRecordsBackupV1.totalRecords(): Int =
    meals.size + hydration.size + weights.size + moods.size + heartRates.size + steps.size + sleep.size + trainingSessions.size

private fun importErrorMessage(error: Exception): String = when {
    error is IllegalArgumentException && error.message == "BACKUP_TOO_LARGE" -> "导入失败：文件超过 16 MiB 限制；本机数据未更改"
    error is IllegalArgumentException && error.message == "BACKUP_TOO_MANY_RECORDS" -> "导入失败：记录超过 50,000 条限制；本机数据未更改"
    error is SecurityException -> "无法读取所选文件；本机数据未更改"
    else -> "备份文件为空、损坏或版本不受支持；本机数据未更改"
}

