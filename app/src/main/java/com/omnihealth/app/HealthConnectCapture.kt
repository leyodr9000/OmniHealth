package com.omnihealth.app

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.omnihealth.app.data.HealthConnectAvailability
import com.omnihealth.app.data.HealthConnectProvider
import com.omnihealth.app.data.HealthConnectReader
import com.omnihealth.app.data.HealthConnectSyncRecoveryGate
import com.omnihealth.app.data.HealthConnectSyncAttempt
import com.omnihealth.app.data.HealthConnectSyncRepository
import com.omnihealth.app.data.OmniDatabase
import com.omnihealth.app.data.StepCountEntry
import com.omnihealth.app.domain.formatHealthConnectPermissionState
import com.omnihealth.app.domain.formatHealthConnectSettingsUnavailable
import com.omnihealth.app.domain.recordFailureBestEffort
import com.omnihealth.app.domain.formatHealthConnectSyncStatus
import com.omnihealth.app.domain.nextHealthConnectPermissionRefresh
import com.omnihealth.app.domain.localDayWindow
import com.omnihealth.app.domain.mapHealthConnectSleepInterval
import com.omnihealth.app.domain.mapHealthConnectSteps
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class HealthConnectState(
    val message: String,
    val canReadSteps: Boolean?,
    val canReadSleep: Boolean?,
    val syncStatusMessage: String?,
    val clearLocalDate: (String, (Boolean) -> Unit) -> Unit,
    val clearAllLocalData: ((Boolean) -> Unit) -> Unit,
    val toggle: () -> Unit,
)

private val processSyncRecoveryGate = HealthConnectSyncRecoveryGate()

private val hcPermissions = setOf(
    HealthPermission.getReadPermission(StepsRecord::class),
    HealthPermission.getReadPermission(SleepSessionRecord::class),
)

@Composable
internal fun rememberHealthConnect(
    database: OmniDatabase,
    selectedDate: LocalDate,
): HealthConnectState {
    val syncStateDao = database.healthConnectSyncStateDao()
    val syncRepository = remember(database) { HealthConnectSyncRepository(database) }
    val stepsSyncState by remember(syncStateDao, selectedDate) {
        syncStateDao.observe("STEPS", selectedDate.toString())
    }.collectAsState(initial = null)
    val sleepSyncState by remember(syncStateDao, selectedDate) {
        syncStateDao.observe("SLEEP", selectedDate.toString())
    }.collectAsState(initial = null)
    val syncStatusMessage = listOfNotNull(
        formatHealthConnectSyncStatus("STEPS", stepsSyncState),
        formatHealthConnectSyncStatus("SLEEP", sleepSyncState),
    ).joinToString(" · ").ifBlank { null }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var available by remember { mutableStateOf(HealthConnectProvider.availability(context)) }
    var canReadSteps by remember { mutableStateOf(false) }
    var canReadSleep by remember { mutableStateOf(false) }
    var permissionsKnown by remember { mutableStateOf(false) }
    var permissionQueryGeneration by remember { mutableIntStateOf(0) }
    var lifecycleActiveState by remember { mutableStateOf(false) }
    var refreshRequest by remember { mutableIntStateOf(0) }
    var message by remember(available) {
        mutableStateOf(formatHealthConnectPermissionState(available, false, false, false))
    }
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    val permissionRequest = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract(),
    ) { _ ->
        nextHealthConnectPermissionRefresh(refreshRequest, lifecycleActiveState)?.let { refreshRequest = it }
    }

    LifecycleResumeEffect(available, selectedDate, refreshRequest) {
        lifecycleActiveState = true
        permissionsKnown = false
        val permissionQuery = ++permissionQueryGeneration
        val currentAvailability = HealthConnectProvider.availability(context)
        available = currentAvailability
        message = formatHealthConnectPermissionState(currentAvailability, false, false, false)
        val client = HealthConnectProvider.client(context, currentAvailability)
        val syncDate = selectedDate.toString()
        val syncEpoch = syncRepository.currentSyncEpoch()
        var active = true
        val isCurrentCapture = {
            com.omnihealth.app.domain.isCurrentHealthConnectPermissionQuery(permissionQuery, permissionQueryGeneration, active) &&
                syncRepository.isCurrentSyncEpoch(syncEpoch)
        }
        var syncJob: kotlinx.coroutines.Job? = null
        syncJob = scope.launch {
            var stepAttemptAt: Long? = null
            var sleepAttemptAt: Long? = null
            try {
                processSyncRecoveryGate.recoverOnce {
                    syncRepository.cancelInterruptedAttempts()
                }
                if (client != null) {
                    val permissions = client.permissionController.getGrantedPermissions()
                    if (!isCurrentCapture()) return@launch
                    canReadSteps = permissions.contains(HealthPermission.getReadPermission(StepsRecord::class))
                    canReadSleep = permissions.contains(HealthPermission.getReadPermission(SleepSessionRecord::class))
                    permissionsKnown = true
                    if (!canReadSteps && !canReadSleep) {
                        message = formatHealthConnectPermissionState(currentAvailability, permissionsKnown, canReadSteps, canReadSleep)
                        return@launch
                    }
                    message = formatHealthConnectPermissionState(currentAvailability, permissionsKnown, canReadSteps, canReadSleep)
                    val zone = ZoneId.systemDefault()
                    val date = syncDate
                    val (start, end) = localDayWindow(selectedDate, zone)
                    val now = System.currentTimeMillis()
                    if (!isCurrentCapture()) return@launch
                    if (canReadSteps) syncRepository.recordAttempt(
                        "STEPS", date, now,
                        isCurrent = { isCurrentCapture() },
                        onRecorded = { stepAttemptAt = it },
                    )
                    if (!isCurrentCapture()) {
                        throw CancellationException("Health Connect sync superseded")
                    }
                    if (canReadSleep) syncRepository.recordAttempt(
                        "SLEEP", date, now,
                        isCurrent = { isCurrentCapture() },
                        onRecorded = { sleepAttemptAt = it },
                    )
                    if (!isCurrentCapture()) {
                        throw CancellationException("Health Connect sync superseded")
                    }

                    val reader = HealthConnectReader(client)
                    var stepFailure: Exception? = null
                    var sleepFailure: Exception? = null
                    var stepRecordCount = 0
                    var sleepRecordCount = 0
                    if (canReadSteps) try {
                        val records = reader.readSteps(start, end)
                        val mapped = mapHealthConnectSteps(records, zone)
                        val total = reader.aggregateSteps(start, end)
                        val committed = syncRepository.commitStepsSnapshot(
                            entries = mapped,
                            dailyEntry = StepCountEntry(
                                steps = total,
                                occurredAtEpochMillis = end.toEpochMilli() - 1,
                                localDate = date,
                                timeZoneId = zone.id,
                                source = "HEALTH_CONNECT",
                                sourceRecordId = "daily:$date",
                            ),
                            date = date,
                            attemptAtEpochMillis = requireNotNull(stepAttemptAt),
                            syncedAtEpochMillis = System.currentTimeMillis(),
                            isCurrent = {
                                isCurrentCapture()
                            },
                        )
                        if (!committed) throw CancellationException("Health Connect steps attempt superseded")
                        stepRecordCount = mapped.size
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (failure: Exception) {
                        stepFailure = failure
                        stepAttemptAt?.let { attempt ->
                            recordFailureBestEffort { syncRepository.recordFailure("STEPS", date, attempt, failure.javaClass.simpleName) }
                        }
                    }
                    if (canReadSleep) try {
                        val records = reader.readSleep(start, end)
                        val sleepEntries = records.mapNotNull { record ->
                            mapHealthConnectSleepInterval(
                                record.startTime,
                                record.endTime,
                                record.metadata.id,
                                start,
                                end,
                                zone,
                            )
                        }
                        val committed = syncRepository.commitSleepSnapshot(
                            date = date,
                            entries = sleepEntries,
                            attemptAtEpochMillis = requireNotNull(sleepAttemptAt),
                            syncedAtEpochMillis = System.currentTimeMillis(),
                            isCurrent = {
                                isCurrentCapture()
                            },
                        )
                        if (!committed) throw CancellationException("Health Connect sleep attempt superseded")
                        sleepRecordCount = sleepEntries.size
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (failure: Exception) {
                        sleepFailure = failure
                        sleepAttemptAt?.let { attempt ->
                            recordFailureBestEffort { syncRepository.recordFailure("SLEEP", date, attempt, failure.javaClass.simpleName) }
                        }
                    }
                    if (isCurrentCapture()) {
                        message = if (stepFailure == null && sleepFailure == null && canReadSteps && canReadSleep) {
                            "Health Connect 已同步 ${stepRecordCount} 段步数来源与 ${sleepRecordCount} 段睡眠（唯读）"
                        } else {
                            val stepStatus = when { !canReadSteps -> "未授权"; stepFailure != null -> "失败"; else -> "成功 $stepRecordCount 段" }
                            val sleepStatus = when { !canReadSleep -> "未授权"; sleepFailure != null -> "失败"; else -> "成功 $sleepRecordCount 段" }
                            "Health Connect 同步：步数 $stepStatus，睡眠 $sleepStatus；可授权或重试，本地记录仍可使用"
                        }
                    }
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                if (isCurrentCapture()) message = "Health Connect 读取失败；本地记录仍可使用"
            } finally {
                withContext(NonCancellable) {
                    val possiblyUnfinishedAttempts = buildList {
                        stepAttemptAt?.let { add(HealthConnectSyncAttempt("STEPS", syncDate, it)) }
                        sleepAttemptAt?.let { add(HealthConnectSyncAttempt("SLEEP", syncDate, it)) }
                    }
                    try {
                        syncRepository.cancelAttempts(possiblyUnfinishedAttempts)
                    } catch (_: Exception) {
                        // Preserve the original failure/cancellation; process recovery remains a fallback.
                    }
                }
            }
            }
        onPauseOrDispose {
            active = false
            lifecycleActiveState = false
            syncJob?.cancel()
        }
    }

    return HealthConnectState(
        message = message,
        canReadSteps = canReadSteps.takeIf { permissionsKnown },
        canReadSleep = canReadSleep.takeIf { permissionsKnown },
        syncStatusMessage = syncStatusMessage,
        clearLocalDate = { date, onComplete ->
            // Fence current work before scheduling DB deletion; later captures are blocked until it ends.
            syncRepository.beginLocalDataClear()
            permissionQueryGeneration++
            val released = java.util.concurrent.atomic.AtomicBoolean(false)
            fun releaseGate() {
                if (released.compareAndSet(false, true)) syncRepository.endLocalDataClear()
            }
            val clearJob = scope.launch {
                var succeeded = false
                try {
                    syncRepository.clearHealthConnectLocalDate(date)
                    succeeded = true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    succeeded = false
                } finally {
                    releaseGate()
                    onComplete(succeeded)
                }
            }
            clearJob.invokeOnCompletion { cause ->
                if (released.compareAndSet(false, true)) {
                    syncRepository.endLocalDataClear()
                    if (cause != null) onComplete(false)
                }
            }
        },
        clearAllLocalData = { onComplete ->
            syncRepository.beginLocalDataClear()
            permissionQueryGeneration++
            val released = java.util.concurrent.atomic.AtomicBoolean(false)
            fun releaseGate() {
                if (released.compareAndSet(false, true)) syncRepository.endLocalDataClear()
            }
            val clearJob = scope.launch {
                var succeeded = false
                try {
                    syncRepository.clearAllHealthConnectLocalData()
                    succeeded = true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    succeeded = false
                } finally {
                    releaseGate()
                    onComplete(succeeded)
                }
            }
            clearJob.invokeOnCompletion { cause ->
                if (released.compareAndSet(false, true)) {
                    syncRepository.endLocalDataClear()
                    if (cause != null) onComplete(false)
                }
            }
        },
    ) {
        when (com.omnihealth.app.data.healthConnectToggleAction(available, canReadSteps, canReadSleep)) {
            com.omnihealth.app.data.HealthConnectToggleAction.Refresh -> refreshRequest++
            com.omnihealth.app.data.HealthConnectToggleAction.RequestPermissions -> permissionRequest.launch(hcPermissions)
            com.omnihealth.app.data.HealthConnectToggleAction.OpenSettings -> try {
                settingsLauncher.launch(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
            } catch (_: Exception) {
                message = formatHealthConnectSettingsUnavailable()
            }
        }
    }
}
