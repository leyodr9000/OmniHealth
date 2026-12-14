package com.omnihealth.app
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold as MaterialScaffold
import androidx.compose.material3.SnackbarDuration as MaterialSnackbarDuration
import androidx.compose.material3.SnackbarHost as MaterialSnackbarHost
import androidx.compose.material3.SnackbarHostState as MaterialSnackbarHostState
import androidx.compose.material3.SnackbarResult as MaterialSnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.room.Room
import com.omnihealth.app.data.HydrationDao
import com.omnihealth.app.data.HydrationEntry
import com.omnihealth.app.data.MIGRATION_1_2
import com.omnihealth.app.data.MIGRATION_2_3
import com.omnihealth.app.data.MIGRATION_3_4
import com.omnihealth.app.data.MIGRATION_4_5
import com.omnihealth.app.data.MIGRATION_5_6
import com.omnihealth.app.data.MIGRATION_6_7
import com.omnihealth.app.data.MIGRATION_7_8
import com.omnihealth.app.data.MIGRATION_8_9
import com.omnihealth.app.data.MIGRATION_11_12
import com.omnihealth.app.data.MIGRATION_12_13
import com.omnihealth.app.data.MIGRATION_13_14
import com.omnihealth.app.data.MealPhotoRepository
import com.omnihealth.app.data.MealPhotoMutationGate
import com.omnihealth.app.data.MealPhotoFileStore
import com.omnihealth.app.data.PhotoRestoreRecovery
import com.omnihealth.app.data.PhotoStoreReconciliationDiagnostics
import com.omnihealth.app.data.MealPhotoThumbnail
import com.omnihealth.app.data.MealPhotoBackupExportRepository
import com.omnihealth.app.data.MIGRATION_10_11
import com.omnihealth.app.data.MIGRATION_9_10
import com.omnihealth.app.data.HealthConnectStepDao
import com.omnihealth.app.data.HealthConnectSyncStateDao

import com.omnihealth.app.data.MealDao
import com.omnihealth.app.data.MoodDao
import com.omnihealth.app.data.MoodEntry
import com.omnihealth.app.data.HeartRateDao
import com.omnihealth.app.data.HeartRateEntry
import com.omnihealth.app.data.SleepDao
import com.omnihealth.app.data.SleepEntry
import com.omnihealth.app.data.StepCountDao
import com.omnihealth.app.data.TrainingDao
import com.omnihealth.app.domain.activeTrainingLoadState
import com.omnihealth.app.domain.activeTrainingForDisplay
import com.omnihealth.app.domain.canStartTraining
import com.omnihealth.app.domain.ActiveTrainingLoadState
import com.omnihealth.app.domain.formatSteps
import com.omnihealth.app.domain.summarizeStepSources
import com.omnihealth.app.domain.isUndoRestoreConflict
import com.omnihealth.app.domain.performDeleteAction
import com.omnihealth.app.domain.shouldSetLegacySystemBarColors
import com.omnihealth.app.data.TrainingSession
import com.omnihealth.app.data.MealEntity
import com.omnihealth.app.data.MealPhotoAttachment
import com.omnihealth.app.data.OmniDatabase
import com.omnihealth.app.data.UserRecordsBackupRepository
import com.omnihealth.app.data.WeightDao
import com.omnihealth.app.data.WeightEntry
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.basic.Text as MiuixText

import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.extra.SuperDialog as MiuixSuperDialog
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import androidx.compose.ui.graphics.toArgb

private const val MiuixStylePreference = "miuix_style_enabled"

@Volatile private var sharedDatabase: OmniDatabase? = null

internal fun android.content.Context.omniDatabase(): OmniDatabase =
    sharedDatabase ?: synchronized(OmniDatabase::class.java) {
        sharedDatabase ?:
        Room.databaseBuilder(applicationContext, OmniDatabase::class.java, "omnihealth.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14)
            .build().also { sharedDatabase = it }
    }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        val database = omniDatabase()
        val photoFileStore = MealPhotoFileStore(applicationContext)
        val settings = getSharedPreferences("ui_settings", MODE_PRIVATE)
        setContent {
            var selectedDateIso by rememberSaveable { mutableStateOf(LocalDate.now(ZoneId.systemDefault()).toString()) }
            val selectedDate = remember(selectedDateIso) { LocalDate.parse(selectedDateIso) }
            var homeDestination by rememberSaveable { mutableStateOf(com.omnihealth.app.domain.HomeDestination.TODAY) }
            // Keep each destination independent, including across theme changes.
            val pageScrollStates = listOf(rememberLazyListState(), rememberLazyListState(), rememberLazyListState(), rememberLazyListState())
            var navigationDirection by remember { mutableIntStateOf(1) }
            val navigateHome: (com.omnihealth.app.domain.HomeDestination) -> Unit = { next ->
                if (next != homeDestination) {
                    navigationDirection = if (next.ordinal > homeDestination.ordinal) 1 else -1
                    homeDestination = next
                }
            }
            var startupReady by remember { mutableStateOf(false) }
            var startupFailed by remember { mutableStateOf(false) }
            var startupAttempt by remember { mutableIntStateOf(0) }
            val retryStartup: () -> Unit = {
                startupReady = false
                startupFailed = false
                startupAttempt++
            }
            LaunchedEffect(startupAttempt) {
                startupReady = false
                startupFailed = false
                try {
                    withContext(Dispatchers.IO) {
                        val recovered = PhotoRestoreRecovery(database, photoFileStore).recoverPendingOperations()
                        if (recovered > 0) android.util.Log.i("OmniHealthPhotoRestore", "Recovered pending photo restore operations=$recovered")
                        val cutoff = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
                        val report = MealPhotoMutationGate.withLock {
                            val references = database.mealPhotoAttachmentDao().getAll()
                            photoFileStore.reconcileOrphans(references, cutoff)
                        }
                        val recorded = PhotoStoreReconciliationDiagnostics.record(applicationContext, System.currentTimeMillis(), report)
                        val message = "Startup photo reconciliation refs=${report.checkedReferenceCount} missing=${report.missingReferencedKeys.size} invalid=${report.invalidReferencedKeys.size} deletedStaging=${report.deletedStagingFiles} deletedOrphans=${report.deletedOrphanFiles} failedStagingDeletes=${report.failedStagingDeletes} failedOrphanDeletes=${report.failedOrphanDeletes} summarySaved=$recorded"
                        if (report.missingReferencedKeys.isNotEmpty() || report.invalidReferencedKeys.isNotEmpty() || report.failedStagingDeletes > 0 || report.failedOrphanDeletes > 0) {
                            android.util.Log.w("OmniHealthPhotoStore", message)
                        } else if (report.deletedStagingFiles > 0 || report.deletedOrphanFiles > 0) {
                            android.util.Log.i("OmniHealthPhotoStore", message)
                        }
                        if (!recorded) android.util.Log.w("OmniHealthPhotoStore", "Unable to persist latest reconciliation summary")
                    }
                    startupReady = true
                } catch (error: kotlinx.coroutines.CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    android.util.Log.w("OmniHealthPhotoStore", "Startup photo recovery/reconciliation failed; blocking app data UI", error)
                    startupFailed = true
                }
            }
            val miuixState = remember { mutableStateOf(settings.getBoolean(MiuixStylePreference, false)) }
            val isMiuix = miuixState.value
            val applyStyle: () -> Unit = {
                val nextStyle = !miuixState.value
                miuixState.value = nextStyle
                settings.edit { putBoolean(MiuixStylePreference, nextStyle) }
            }
            val stepCapture = if (startupReady) rememberStepCapture() else null
            DisplayMode {
            ThemeReveal(homeDestination==com.omnihealth.app.domain.HomeDestination.SETTINGS,applyStyle) { toggleStyle ->
            GardenTheme(isMiuix) {
            if (isMiuix) {
                MiuixTheme(controller = remember { ThemeController(ColorSchemeMode.System) }) {
                    UpdateSystemBars(isMiuix = true, dark = isSystemInDarkTheme())
                    if (startupReady) {
                        MealHome(database.mealDao(), database.hydrationDao(), database.weightDao(), database.moodDao(), database.heartRateDao(), database.sleepDao(), database.trainingDao(), database.stepCountDao(), requireNotNull(stepCapture), database, true, selectedDate, { selectedDateIso = it.toString() }, homeDestination, navigateHome, navigationDirection, pageScrollStates, toggleStyle)
                    } else {
                        MaterialTheme {
                            Surface(Modifier.fillMaxSize()) {
                                StartupRecoveryPanel(startupFailed, retryStartup)
                            }
                        }
                    }
                }
            } else {
                    UpdateSystemBars(isMiuix = false, dark = isSystemInDarkTheme())
                    Surface(Modifier.fillMaxSize()) {
                        if (startupReady) {
                            MealHome(database.mealDao(), database.hydrationDao(), database.weightDao(), database.moodDao(), database.heartRateDao(), database.sleepDao(), database.trainingDao(), database.stepCountDao(), requireNotNull(stepCapture), database, false, selectedDate, { selectedDateIso = it.toString() }, homeDestination, navigateHome, navigationDirection, pageScrollStates, toggleStyle)
                        } else {
                            StartupRecoveryPanel(startupFailed, retryStartup)
                        }
                    }
                }
            }
            }
            }
        }
    }

    @Composable
    private fun UpdateSystemBars(isMiuix: Boolean, dark: Boolean) {
        val color = if (isMiuix) MiuixTheme.colorScheme.background.toArgb() else MaterialTheme.colorScheme.background.toArgb()
        SideEffect {
            if (shouldSetLegacySystemBarColors(Build.VERSION.SDK_INT)) {
                @Suppress("DEPRECATION")
                run {
                    window.statusBarColor = color
                    window.navigationBarColor = color
                }
            }
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
}

@Composable
private fun StartupRecoveryPanel(failed: Boolean, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (failed) {
            Text(
                "为保护本机数据，恢复检查未完成。数据功能暂不可用；请重试。若持续失败，请保留本机数据并寻求支持。",
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(16.dp))
            FormButton(onClick = onRetry) { Text("重试") }
        } else {
            if(LocalMi.current) top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator() else CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text("正在安全检查本地恢复状态…")
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun MealHome(dao: MealDao, hydrationDao: HydrationDao, weightDao: WeightDao, moodDao: MoodDao, heartRateDao: HeartRateDao, sleepDao: SleepDao, trainingDao: TrainingDao, stepCountDao: StepCountDao, stepCapture: StepCaptureState, database: OmniDatabase, isMiuix: Boolean, selectedDate: LocalDate, onSelectedDateChange: (LocalDate) -> Unit, destination: com.omnihealth.app.domain.HomeDestination, onDestinationChange: (com.omnihealth.app.domain.HomeDestination) -> Unit, navigationDirection: Int, pageScrollStates: List<LazyListState>, onToggleStyle: () -> Unit) {
    val clock = rememberHomeClock()
    val zone = clock.zone
    val hcState = rememberHealthConnect(database, selectedDate)
    val stepFlow = remember(selectedDate, stepCountDao) { stepCountDao.observeByDate(selectedDate.toString()) }
    val stepEntries by stepFlow.collectAsState(initial = emptyList())
    val stepSummary = summarizeStepSources(stepEntries)
    val healthConnectSteps = stepEntries.firstOrNull { it.source == "HEALTH_CONNECT" }?.steps
    val mealsFlow: Flow<List<MealEntity>> = remember(selectedDate) { dao.observeByDate(selectedDate.toString()) }
    val meals by mealsFlow.collectAsState(initial = emptyList())
    val hydrationFlow: Flow<List<HydrationEntry>> = remember(selectedDate) { hydrationDao.observeByDate(selectedDate.toString()) }
    val hydrationEntries by hydrationFlow.collectAsState(initial = emptyList())
    val hydrationSummary = com.omnihealth.app.domain.summarizeHydration(hydrationEntries)
    val weightFlow: Flow<List<WeightEntry>> = remember(selectedDate) { weightDao.observeByDate(selectedDate.toString()) }
    val weightEntries by weightFlow.collectAsState(initial = emptyList())
    val weightSummary = com.omnihealth.app.domain.summarizeWeight(weightEntries)
    val moodFlow: Flow<List<MoodEntry>> = remember(selectedDate) { moodDao.observeByDate(selectedDate.toString()) }
    val moodEntries by moodFlow.collectAsState(initial = emptyList())
    val moodSummary = com.omnihealth.app.domain.summarizeMood(moodEntries)
    val heartRateFlow: Flow<List<HeartRateEntry>> = remember(selectedDate) { heartRateDao.observeByDate(selectedDate.toString()) }
    val heartRateEntries by heartRateFlow.collectAsState(initial = emptyList())
    val heartRateSummary = com.omnihealth.app.domain.summarizeHeartRate(heartRateEntries)
    val sleepFlow: Flow<List<SleepEntry>> = remember(selectedDate) { sleepDao.observeByDate(selectedDate.toString()) }
    val sleepEntries by sleepFlow.collectAsState(initial = emptyList())
    val sleepSummary = com.omnihealth.app.domain.summarizeSleep(sleepEntries)
    val trainingFlow: Flow<List<TrainingSession>> = remember(selectedDate) { trainingDao.observeByDate(selectedDate.toString()) }
    val trainingEntries by androidx.compose.runtime.key(selectedDate) { trainingFlow.collectAsState(initial = emptyList()) }
    var racedActiveTraining by remember(trainingDao) { mutableStateOf<TrainingSession?>(null) }
    val activeTrainingFlow: Flow<ActiveTrainingLoadState> = remember(trainingDao) {
        trainingDao.observeActive().map(::activeTrainingLoadState).onEach { racedActiveTraining = null }
    }
    val activeTrainingState by activeTrainingFlow.collectAsState(initial = ActiveTrainingLoadState(loaded = false, session = null))
    val activeTraining = activeTrainingForDisplay(activeTrainingState, racedActiveTraining)
    var trainingActionPending by remember { mutableStateOf(false) }
    var now by remember(
        activeTraining?.id,
        activeTraining?.pausedAtEpochMillis,
        activeTraining?.totalPausedMillis,
    ) { mutableStateOf(Instant.now()) }
    LaunchedEffect(
        activeTraining?.id,
        activeTraining?.pausedAtEpochMillis,
        activeTraining?.totalPausedMillis,
    ) {
        now = Instant.now()
        while (activeTraining != null && activeTraining.pausedAtEpochMillis == null) {
            kotlinx.coroutines.delay(1_000)
            now = Instant.now()
        }
    }
    val trainingSummary = com.omnihealth.app.domain.summarizeTraining(trainingEntries)
    val coverage = com.omnihealth.app.domain.summarizeMeals(meals)
    val snackbar = remember { MaterialSnackbarHostState() }
    val backupRepository = remember(database) { UserRecordsBackupRepository(database) }
    val scope = rememberCoroutineScope()
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val photoFileStore = remember(appContext) { MealPhotoFileStore(appContext) }
    val photoRepository = remember(database, photoFileStore) { MealPhotoRepository(database, photoFileStore) }
    val photoBackupRepository = remember(database, photoFileStore, backupRepository) { MealPhotoBackupExportRepository(database, photoFileStore, backupRepository) }
    var showMealDialog by remember { mutableStateOf(false) }
    var editingMeal by remember { mutableStateOf<MealEntity?>(null) }
    var showHydrationDialog by remember { mutableStateOf(false) }
    var editingHydration by remember { mutableStateOf<HydrationEntry?>(null) }
    var showWeightDialog by remember { mutableStateOf(false) }
    var editingWeight by remember { mutableStateOf<WeightEntry?>(null) }
    var showMoodDialog by remember { mutableStateOf(false) }
    var editingMood by remember { mutableStateOf<MoodEntry?>(null) }
    var showHeartRateDialog by remember { mutableStateOf(false) }
    var editingHeartRate by remember { mutableStateOf<HeartRateEntry?>(null) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showClearHealthConnectDateDialog by remember { mutableStateOf(false) }
    var showClearAllHealthConnectDialog by remember { mutableStateOf(false) }
    var healthConnectClearInProgress by remember { mutableStateOf(false) }
    var editingSleep by remember { mutableStateOf<SleepEntry?>(null) }
    val formatter = remember { DateTimeFormatter.ofPattern("HH:mm") }
    val isToday = selectedDate == clock.date
    val trendFlow = remember(selectedDate, dao) {
        dao.observeBetweenDates(selectedDate.minusDays(6).toString(), selectedDate.toString())
    }
    val trendMeals by trendFlow.collectAsState(initial = emptyList())
    val mealTrend = remember(trendMeals, selectedDate) {
        com.omnihealth.app.domain.summarizeMealTrend(trendMeals, selectedDate)
    }

    val homePrefs = remember { appContext.getSharedPreferences("ui_settings",0) }
    var orderOpen by rememberSaveable { mutableStateOf(false) }
    var blockOrder by remember {
        val saved = homePrefs.getString("blockOrder","").orEmpty().split(",").mapNotNull { it.toIntOrNull() }
        mutableStateOf(saved.takeIf { it.sorted() == homeBlocks.indices.toList() } ?: homeBlocks.indices.toList())
    }
    var syncOpen by rememberSaveable { mutableStateOf(false) }
    var backupOpen by rememberSaveable { mutableStateOf(false) }
    var sensorOpen by rememberSaveable { mutableStateOf(false) }
    var capture by rememberSaveable { mutableStateOf<String?>(null) }
    // Modal components own Back (including their nested UI and locked states).
    // Do not navigate the underlying page while one is present.
    val modalOpen = sensorOpen || capture != null || showMealDialog || showHydrationDialog || showWeightDialog ||
        showMoodDialog || showHeartRateDialog || showSleepDialog ||
        showClearHealthConnectDateDialog || showClearAllHealthConnectDialog
    BackHandler(enabled = destination != com.omnihealth.app.domain.HomeDestination.TODAY && !modalOpen) {
        onDestinationChange(com.omnihealth.app.domain.HomeDestination.TODAY)
    }
    BackHandler(enabled = showMealDialog) {
        showMealDialog = false
        editingMeal = null
    }
    val addMeal: () -> Unit = { capture="meal" }
    var sport by rememberSaveable { mutableStateOf("步行") }
    val addDrink = { editingHydration = null; showHydrationDialog = true }
    // The journal and trends share a read-only date cursor. Never change the real recording date.
    val journal=LocalJournalSession.current
    val demo=journal.demo
    var timelineFilter by rememberSaveable { mutableStateOf(TimelineFilter.ALL) }
    val previewAnchor=journal.anchor
    val journalDate=if(demo) journal.date else selectedDate
    val changeJournalDate:(LocalDate)->Unit={ day ->
        if(demo) journal.date=day else onSelectedDateChange(day)
    }
    val changePreview:(Boolean)->Unit={ enabled ->
        if(enabled) {
            journal.anchor=LocalDate.now(zone)
            journal.date=journal.anchor
        }
        journal.demo=enabled
        pageScrollStates[com.omnihealth.app.domain.HomeDestination.TIMELINE.ordinal].requestScrollToItem(0)
    }
    val journalMeals=remember(demo,journalDate,previewAnchor,meals) {
        if(demo) PreviewRecords.meals(journalDate,previewAnchor)
        else meals.filter { it.localDate==journalDate.toString() }
    }
    val dayRecords=remember(selectedDate,meals,hydrationEntries,trainingEntries,sleepEntries,weightEntries,heartRateEntries,moodEntries) {
        val day=selectedDate.toString()
        buildList<JournalItem> {
            meals.forEach { if(it.localDate==day) add(JournalItem.Meal(it)) }
            hydrationEntries.forEach { if(it.localDate==day) add(JournalItem.Water(it)) }
            trainingEntries.forEach { if(it.localDate==day) add(JournalItem.Training(it)) }
            sleepEntries.forEach { if(it.sleepDate==day) add(JournalItem.Sleep(it)) }
            weightEntries.forEach { if(it.localDate==day) add(JournalItem.Weight(it)) }
            heartRateEntries.forEach { if(it.localDate==day) add(JournalItem.Heart(it)) }
            moodEntries.forEach { if(it.localDate==day) add(JournalItem.Mood(it)) }
        }.sortedWith(compareByDescending<JournalItem> { it.at }.thenBy { it.id })
    }
    val journalRecords=if(demo) remember(journalDate,previewAnchor) { previewJournal(journalDate,previewAnchor) } else dayRecords
    val journalTrend=if(!demo) mealTrend else remember(journalDate,previewAnchor) {
        com.omnihealth.app.domain.summarizeMealTrend(emptyList(),journalDate)
    }
    val reduceMotion = LocalReduceMotion.current
    val glass=rememberDockBackdrop(isMiuix)
    val page: @Composable (PaddingValues) -> Unit = { contentPadding ->
        Surface(Modifier.fillMaxSize().recordBackdrop(glass), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
        AnimatedContent(
            targetState = destination,
            transitionSpec = {
                if (reduceMotion) EnterTransition.None togetherWith ExitTransition.None
                else if(isMiuix) {
                    val dir = navigationDirection
                    (slideInHorizontally(tween(270)) { dir*it/4 } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(195)) { -dir*it/5 } + fadeOut(tween(145)))
                } else if (navigationDirection > 0) {
                    (slideInHorizontally(tween(220)) { it / 10 } + fadeIn(tween(180))) togetherWith
                        (slideOutHorizontally(tween(160)) { -it / 10 } + fadeOut(tween(120)))
                } else {
                    (slideInHorizontally(tween(220)) { -it / 10 } + fadeIn(tween(180))) togetherWith
                        (slideOutHorizontally(tween(160)) { it / 10 } + fadeOut(tween(120)))
                }
            },
            label = "destination-transition",
        ) { pageDestination ->
        val settingsPage=pageDestination==com.omnihealth.app.domain.HomeDestination.SETTINGS
        if(pageDestination==com.omnihealth.app.domain.HomeDestination.TIMELINE) {
            JournalPager(contentPadding,journalDate,changeJournalDate,timelineFilter,{ timelineFilter=it },demo) { filter ->
                val visibleRecords=remember(journalRecords,filter) {
                    if(filter==TimelineFilter.ALL) journalRecords else journalRecords.filter { it.group==filter }
                }
                val journalSteps=if(!demo && (filter==TimelineFilter.ALL || filter==TimelineFilter.ACTIVITY))
                    summarizeStepSources(stepEntries.filter { it.localDate==journalDate.toString() }).totalSteps else null
                val rows: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
                        if(filter==TimelineFilter.MEALS) item(key="journal-overview") {
                            JournalHeader(journalMeals,demo) { changePreview(!demo) }
                        } else item(key="journal-summary") {
                            JournalSummary(visibleRecords.size,filter,journalSteps,stepSummary.localSteps!=null,demo) { changePreview(!demo) }
                        }
                        if(visibleRecords.isEmpty() && journalSteps==null && filter!=TimelineFilter.MEALS) item(key="empty-log") {
                            Text(if(demo) "这天暂无示例，可查看近 14 天" else "这天还没有${if(filter==TimelineFilter.ALL) "" else filter.title}记录",
                                color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(16.dp))
                        }
                        if(!demo && filter==TimelineFilter.MEALS && journalMeals.isEmpty()) item(key="journal-empty") {
                            Column(Modifier.fillMaxWidth().padding(vertical=18.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                                Artwork("饮食",Modifier.width(84.dp).height(84.dp))
                                Text("这天还没有餐食",fontSize=17.sp,fontWeight=FontWeight.Bold)
                                Text("点底部加号记录",color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        items(visibleRecords,key={ "journal-$demo-${it.id}" }) { record ->
                            Box(if(reduceMotion) Modifier else Modifier.animateItem(
                                fadeInSpec=tween(185),placementSpec=tween(230),fadeOutSpec=tween(115))) {
                                val time=Instant.ofEpochMilli(record.at).atZone(ZoneId.of(record.zone)).format(formatter)
                                when(record) {
                                    is JournalItem.Sample -> TimelineRecord(time,record.icon,record.title,record.detail,edit=null,delete=null)
                                    is JournalItem.Meal -> {
                                        val meal=record.value
                                        MealLine(meal,time,database.mealPhotoAttachmentDao(),photoFileStore,preview=demo || meal.id<0,edit={ editingMeal=meal;showMealDialog=true }) {
                                                    RecordMenu(edit={ editingMeal=meal;showMealDialog=true },delete={
                                                        scope.launch {
                                                            var deletedAttachments: List<MealPhotoAttachment> = emptyList()
                                                            performDeleteAction(
                                                                delete = {
                                                                    MealPhotoMutationGate.withLock {
                                                                        deletedAttachments = database.mealPhotoAttachmentDao().observeForMeal(meal.id).first()
                                                                        dao.deleteById(meal.id)
                                                                    }
                                                                },
                                                                onDeleted = {
                                                                    val undo = snackbar.showSnackbar("已删除：${meal.title}", "撤销", withDismissAction = true, duration = MaterialSnackbarDuration.Long) == MaterialSnackbarResult.ActionPerformed
                                                                    MealPhotoMutationGate.withLock {
                                                                        if (undo) {
                                                                            if (isUndoRestoreConflict(dao.restore(meal))) snackbar.showSnackbar("记录已变化，未覆盖现有饮食记录")
                                                                            else deletedAttachments.forEach { database.mealPhotoAttachmentDao().insert(it) }
                                                                        } else deletedAttachments.forEach { photoFileStore.delete(it.storageKey) }
                                                                    }
                                                                },
                                                                onMissing = { snackbar.showSnackbar("记录已不存在") },
                                                                onFailure = { snackbar.showSnackbar("删除或撤销失败，请检查记录状态") },
                                                            )
                                                        }
                                                    })
                                                }
                                    }
                                    is JournalItem.Water -> {
                                        val entry=record.value
                                        TimelineRecord(time,"饮水","${entry.volumeMl} mL","饮水",
                                            edit={editingHydration=entry;showHydrationDialog=true},delete=recordDeleteWithUndo(scope,snackbar,
                                                {hydrationDao.deleteById(entry.id)},{hydrationDao.restore(entry)},"已删除饮水记录：${entry.volumeMl} mL",
                                                "记录已变化，未覆盖现有饮水记录","饮水记录已不存在","删除或撤销饮水记录失败，请检查记录状态"))
                                    }
                                    is JournalItem.Training -> {
                                        val session=record.value
                                        val duration=session.durationSeconds?.let { com.omnihealth.app.domain.formatTrainingDuration(it) } ?: if(session.pausedAtEpochMillis!=null) "已暂停" else "进行中"
                                        val remove:(()->Unit)?=if(session.endedAtEpochMillis==null) null else ({
                                            scope.launch {
                                                try {
                                                    if(trainingDao.deleteById(session.id)==1) {
                                                        val undo=snackbar.showSnackbar("已删除训练记录","撤销",withDismissAction=true,duration=MaterialSnackbarDuration.Long)==MaterialSnackbarResult.ActionPerformed
                                                        if(undo && !trainingDao.restoreCompleted(session)) snackbar.showSnackbar("训练记录已变化，未覆盖现有数据")
                                                    } else snackbar.showSnackbar("训练记录已变化，未执行删除")
                                                } catch(cancelled:kotlinx.coroutines.CancellationException) { throw cancelled }
                                                catch(_:Exception) { snackbar.showSnackbar("删除训练记录失败，请重试") }
                                            }
                                            Unit
                                        })
                                        TimelineRecord(time,"运动",session.title,duration,edit=null,training=session,delete=remove)
                                    }
                                    is JournalItem.Sleep -> {
                                        val entry=record.value
                                        val start=Instant.ofEpochMilli(entry.startAtEpochMillis).atZone(ZoneId.of(entry.timeZoneId))
                                        val end=Instant.ofEpochMilli(entry.endAtEpochMillis).atZone(ZoneId.of(entry.timeZoneId))
                                        val editable=com.omnihealth.app.domain.canEditSleepEntry(entry)
                                        TimelineRecord(time,"睡眠",com.omnihealth.app.domain.formatSleepDuration(entry.durationMinutes),
                                            "${if(end.toLocalDate()>start.toLocalDate()) "次日" else ""}${end.format(formatter)} 起床 · ${com.omnihealth.app.domain.formatSleepEntrySource(entry,hcState.canReadSleep)}",
                                            edit=if(editable) ({editingSleep=entry;showSleepDialog=true}) else null,
                                            deleteLabel=if(entry.source=="HEALTH_CONNECT") "删除本地副本" else "删除",
                                            delete=recordDeleteWithUndo(scope,snackbar,{sleepDao.deleteById(entry.id)},{sleepDao.restore(entry)},
                                                if(entry.source=="HEALTH_CONNECT") "已移除本地副本；Health Connect 源记录未删除，下次同步可能重新导入" else "已删除睡眠记录",
                                                "撤销未覆盖已有记录；Health Connect 副本可由后续同步重新导入","睡眠记录已不存在","删除或撤销睡眠记录失败，请检查记录状态"))
                                    }
                                    is JournalItem.Weight -> {
                                        val entry=record.value
                                        TimelineRecord(time,"体重","${"%.1f".format(entry.weightKg)} kg","体重",edit={editingWeight=entry;showWeightDialog=true},
                                            delete=recordDeleteWithUndo(scope,snackbar,{weightDao.deleteById(entry.id)},{weightDao.restore(entry)},"已删除体重记录","记录已变化，未覆盖现有体重记录","体重记录已不存在","删除或撤销体重记录失败，请检查记录状态"))
                                    }
                                    is JournalItem.Heart -> {
                                        val entry=record.value
                                        TimelineRecord(time,"心率","${entry.beatsPerMinute} 次/分","心率",edit={editingHeartRate=entry;showHeartRateDialog=true},
                                            delete=recordDeleteWithUndo(scope,snackbar,{heartRateDao.deleteById(entry.id)},{heartRateDao.restore(entry)},"已删除心率记录","记录已变化，未覆盖现有心率记录","心率记录已不存在","删除或撤销心率记录失败，请检查记录状态"))
                                    }
                                    is JournalItem.Mood -> {
                                        val entry=record.value
                                        val label=com.omnihealth.app.domain.moodLabels[entry.moodLevel] ?: "未知"
                                        TimelineRecord(time,"心情","${entry.moodLevel}/5 · $label","心情"+(if(entry.note.isBlank()) "" else "\n${entry.note}"),edit={editingMood=entry;showMoodDialog=true},
                                            delete=recordDeleteWithUndo(scope,snackbar,{moodDao.deleteById(entry.id)},{moodDao.restore(entry)},"已删除心情记录","记录已变化，未覆盖现有心情记录","心情记录已不存在","删除或撤销心情记录失败，请检查记录状态"))
                                    }
                                }
                            }
                        }
                }
                rows
            }
        } else LazyColumn(
            state = pageScrollStates[pageDestination.ordinal],
            modifier = Modifier.fillMaxSize().padding(if(isMiuix) PaddingValues(top=contentPadding.calculateTopPadding()) else contentPadding),
            contentPadding = if(settingsPage) PaddingValues(start=16.dp,end=16.dp,top=12.dp,bottom=if(isMiuix) 120.dp else 14.dp) else if(isMiuix) PaddingValues(start=14.dp,end=14.dp,top=12.dp,bottom=120.dp) else PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(if(isMiuix && !settingsPage) 10.dp else 12.dp)
        ) {
            if (pageDestination == com.omnihealth.app.domain.HomeDestination.TODAY) {
                item {
                    Column {
                        val heading=if(isToday) clock.greeting else "日览"
                        if(isMiuix) MiTitle(heading,selectedDate,onSelectedDateChange,week=true) else DayHeader(heading, selectedDate, onSelectedDateChange, true)
                    }
                }

                blockOrder.forEach { block -> when(block) {
                0 -> item(key="walk") {
                    val tracking=stepCapture.active && isToday
                    val steps=stepSummary.totalSteps ?: 0L.takeIf { tracking }
                    val label=when {
                        stepSummary.localSteps==null && stepSummary.healthConnectSteps!=null -> "Health Connect"
                        tracking -> "计步中"
                        isToday -> "计步设置"
                        else -> "本机记录"
                    }
                    if(isMiuix) MiSteps(steps,tracking,label,isToday) { sensorOpen=true }
                    else WalkCard(steps,label,isToday) { sensorOpen=true }
                }
                1 -> item(key = "nutrition") {
                    if(isMiuix) MiGroup {
                        MiItem("饮食","饮食","已记录 ${coverage.mealCount} 餐"+(coverage.caloriesKcal?.let { " · 约 $it 千卡" } ?: ""),androidx.compose.ui.graphics.Color(0xffff9433),addMeal)
                        MiItem("饮水","饮水","${hydrationSummary.totalMl} mL",click=addDrink)
                    } else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        HealthTile("饮食",0xffd26b24,coverage.mealCount.toString(),Modifier.weight(1f),"餐","记一餐",
                            coverage.caloriesKcal?.let { "已知 $it 千卡" } ?: if(meals.isEmpty()) null else "热量未估算",click=addMeal)
                        HealthTile("饮水",0xff2478dc,hydrationSummary.totalMl.toString(),Modifier.weight(1f),"mL","记饮水",
                            if(hydrationEntries.isEmpty()) null else "已记 ${hydrationEntries.size} 次",click=addDrink)
                    }
                }
                2 -> {
                item(key = "workout") {
                    Workout(isToday,trainingSummary,sport,{ sport = it },activeTraining,
                        activeTraining?.let { com.omnihealth.app.domain.elapsedTrainingSeconds(it,now) } ?: 0L,
                        canStartTraining(activeTrainingState,isToday,trainingActionPending),trainingActionPending,
                        start = {
                                if (!trainingActionPending) {
                                    trainingActionPending = true
                                    scope.launch {
                                        try {
                                            val result = trainingDao.insertIfNoActive(
                                                com.omnihealth.app.domain.startTraining(sport, Instant.now(), zone),
                                            )
                                            if (!result.inserted) {
                                                racedActiveTraining = result.session
                                                snackbar.showSnackbar("已有训练正在进行，已显示当前训练状态")
                                            }
                                        } catch (failure: kotlinx.coroutines.CancellationException) {
                                            throw failure
                                        } catch (_: Exception) {
                                            snackbar.showSnackbar("训练启动失败，请重试")
                                        } finally {
                                            trainingActionPending = false
                                        }
                                    }
                                }
                        }, pause = {
                                if (!trainingActionPending) {
                                    trainingActionPending = true
                                    val session = activeTraining!!
                                    scope.launch {
                                        try {
                                            val nowInstant = Instant.now()
                                            val changed = if (session.pausedAtEpochMillis == null) {
                                                com.omnihealth.app.domain.pauseTraining(session, nowInstant)
                                            } else {
                                                com.omnihealth.app.domain.resumeTraining(session, nowInstant)
                                            }
                                            if (!trainingDao.updateWithoutCreatingDuplicateActive(changed, session)) {
                                                racedActiveTraining = trainingDao.getActive()
                                                snackbar.showSnackbar("训练状态已变化，请确认当前训练")
                                            }
                                        } catch (failure: kotlinx.coroutines.CancellationException) {
                                            throw failure
                                        } catch (_: Exception) {
                                            snackbar.showSnackbar("训练状态保存失败，请重试")
                                        } finally { trainingActionPending = false }
                                    }
                                }
                        }, finish = {
                                if (!trainingActionPending) {
                                    trainingActionPending = true
                                    val session = activeTraining!!
                                    scope.launch {
                                        try {
                                            if (!trainingDao.updateWithoutCreatingDuplicateActive(com.omnihealth.app.domain.finishTraining(session, Instant.now()), session)) {
                                                racedActiveTraining = trainingDao.getActive()
                                                snackbar.showSnackbar("训练状态已变化，请确认当前训练")
                                            }
                                        } catch (failure: kotlinx.coroutines.CancellationException) {
                                            throw failure
                                        } catch (_: Exception) {
                                            snackbar.showSnackbar("训练状态保存失败，请重试")
                                        } finally { trainingActionPending = false }
                                    }
                                }
                        })
                }
                }
                3 -> {
                item(key = "vitals-heading") {
                    if(isMiuix) top.yukonga.miuix.kmp.basic.SmallTitle("身体与状态") else Text("身体与状态",fontWeight = FontWeight.Bold,fontSize = 20.sp,modifier = Modifier.padding(top = 4.dp))
                }
                item(key = "vitals") {
                    if(isMiuix) MiGroup {
                        MiItem("体重","体重",weightSummary.latestKg?.let { "%.1f kg".format(it) } ?: "未记录",androidx.compose.ui.graphics.Color(0xff1ab587)) { editingWeight=null; showWeightDialog=true }
                        MiItem("睡眠","睡眠",if(sleepSummary.sessionCount>0) com.omnihealth.app.domain.formatSleepDuration(sleepSummary.totalMinutes) else "未记录",androidx.compose.ui.graphics.Color(0xff9169ed)) { editingSleep=null; showSleepDialog=true }
                        MiItem("心率","心率",heartRateSummary.latestBpm?.let { "$it 次/分" } ?: "未记录",androidx.compose.ui.graphics.Color(0xfffa5269)) { editingHeartRate=null; showHeartRateDialog=true }
                        MiItem("心情","心情",moodSummary.latestLevel?.let { com.omnihealth.app.domain.moodLabels[it] } ?: "未记录",androidx.compose.ui.graphics.Color(0xffedaa21)) { editingMood=null; showMoodDialog=true }
                    } else Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            HealthTile("体重",0xff00997e,weightSummary.latestKg?.let { "%.1f".format(it) },Modifier.weight(1f),"kg") { editingWeight=null;showWeightDialog=true }
                            HealthTile("睡眠",0xff8361dd,if(sleepSummary.sessionCount>0) "%02d:%02d".format(sleepSummary.totalMinutes/60,sleepSummary.totalMinutes%60) else null,Modifier.weight(1f),"时长") { editingSleep=null;showSleepDialog=true }
                        }
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            HealthTile("心率",0xffdc4766,heartRateSummary.latestBpm?.toString(),Modifier.weight(1f),"次/分") { editingHeartRate=null;showHeartRateDialog=true }
                            HealthTile("心情",0xffd28d16,moodSummary.latestLevel?.let { com.omnihealth.app.domain.moodLabels[it] },Modifier.weight(1f),mood=moodSummary.latestLevel) { editingMood=null;showMoodDialog=true }
                        }
                    }
                }
                }
                } }
                if(dayRecords.isNotEmpty()) item(key="day-records") {
                    DayLogLink(dayRecords,isToday) {
                        timelineFilter=TimelineFilter.ALL
                        changePreview(false)
                        onDestinationChange(com.omnihealth.app.domain.HomeDestination.TIMELINE)
                    }
                }
            } else {
                when (pageDestination) {
                    com.omnihealth.app.domain.HomeDestination.TODAY -> Unit
                    com.omnihealth.app.domain.HomeDestination.TIMELINE -> Unit
                    com.omnihealth.app.domain.HomeDestination.TRENDS -> {
                        item { if(isMiuix) MiTitle("趋势",journalDate,changeJournalDate) else DayHeader("趋势",journalDate,changeJournalDate,false) }
                        item {
                            Insights(journalTrend,hydrationDao,sleepDao,weightDao,demo,changePreview,previewAnchor) { metric ->
                                when(metric) {
                                    0 -> addMeal()
                                    1 -> addDrink()
                                    2 -> { editingSleep=null; showSleepDialog=true }
                                    3 -> { editingWeight=null; showWeightDialog=true }
                                }
                            }
                        }
                    }
                    com.omnihealth.app.domain.HomeDestination.SETTINGS -> {
                        item(key="appearance") {
                            Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                Box(Modifier.fillMaxWidth().heightIn(min=60.dp),contentAlignment=Alignment.CenterStart) {
                                    if(isMiuix) MiTitle("设置") else MdTitle("设置")
                                    Row(Modifier.align(Alignment.CenterEnd),verticalAlignment=Alignment.CenterVertically,
                                        horizontalArrangement=Arrangement.spacedBy(8.dp,Alignment.CenterHorizontally)) {
                                        Box(Modifier.width(29.dp).height(29.dp).then(Modifier.graphicsLayer {
                                            shape=continuousShape(9.dp)
                                            clip=true
                                        })) {
                                            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.qinghe_background),null,Modifier.fillMaxSize())
                                            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.qinghe_mark),null,
                                                Modifier.fillMaxSize().graphicsLayer { scaleX=1.52f;scaleY=1.52f })
                                        }
                                        Text(androidx.compose.ui.res.stringResource(R.string.edition_label),
                                            color=MaterialTheme.colorScheme.onSurfaceVariant,fontSize=13.sp)
                                    }
                                }
                                if(isMiuix) MiAppearance(onToggleStyle) else AppearanceCard(false,onToggleStyle)
                            }
                        }
                        item { if(isMiuix) MiGroup { MiItem("AI 速记","录音","本地语音转写、图片识别与 API",color=null) { capture="settings" } } else Fold("AI 速记与 API 设置",false) { capture="settings" } }
                        item(key="orderOpen") { SettingsSection("自定义首页",orderOpen,{ orderOpen = !orderOpen }) {
                            Panel { WeatherCitySetting() }
                            CardOrder(blockOrder) { next ->
                                blockOrder = next
                                homePrefs.edit().putString("blockOrder", next.joinToString(",")).apply()
                            }
                        }

                        }
                        item(key="syncOpen") { SettingsSection("健康同步  ·  Health Connect",syncOpen,{ syncOpen = !syncOpen }) {
                            Panel {
                                Text("所选日期  $selectedDate")
                        StyleText(hcState.message, isMiuix)
                        hcState.syncStatusMessage?.let { StyleText(it, isMiuix) }
                        com.omnihealth.app.domain.formatHealthConnectStepSnapshot(healthConnectSteps, selectedDate, hcState.canReadSteps)?.let { StyleText(it, isMiuix) }
                        StyleTextButton(if (healthConnectClearInProgress) "正在清除 Health Connect 本地副本…" else "连接/刷新 Health Connect", isMiuix, onClick = hcState.toggle, enabled = !healthConnectClearInProgress)
                        StyleTextButton("清除所选日期的 Health Connect 本地副本", isMiuix, onClick = { showClearHealthConnectDateDialog = true }, enabled = !healthConnectClearInProgress)
                        StyleTextButton("清除全部 Health Connect 本地副本", isMiuix, onClick = { showClearAllHealthConnectDialog = true }, enabled = !healthConnectClearInProgress)
                    }
                }
                        }
                        item(key="backupOpen") { SettingsSection("本机数据与备份",backupOpen,{ backupOpen = !backupOpen }) {
            UserRecordsBackupExportCard(backupRepository, isMiuix, snackbar)
            MealPhotoBackupExportCard(photoBackupRepository, isMiuix, snackbar)
            MealPhotoBackupImportCard(database, backupRepository, photoFileStore, isMiuix, snackbar)
            UserRecordsBackupImportCard(backupRepository, isMiuix, snackbar)
                        }
                        }

                    }
                }
            }
        }
        }
        }
    }
    QuickWheelHost(isMiuix,{ mode ->
        if(demo && (destination == com.omnihealth.app.domain.HomeDestination.TIMELINE ||
            destination == com.omnihealth.app.domain.HomeDestination.TRENDS)) {
            scope.launch { snackbar.showSnackbar("示例只供预览，请退出示例后再记录") }
        } else capture=mode
    }) {
    if(isMiuix) MiuixScaffold(
        bottomBar = { MiDock(destination,onDestinationChange,glass) },
        snackbarHost = { MiFeedback(snackbar) }, content = page
    ) else MaterialScaffold(
        bottomBar = { Dock(destination,onDestinationChange) },
        snackbarHost = { MaterialSnackbarHost(hostState = snackbar) }, content = page
    )

    }
    if(sensorOpen) EntryPanel({ sensorOpen=false }) {
        Column(Modifier.fillMaxWidth().padding(horizontal=if(isMiuix) 4.dp else 22.dp,vertical=18.dp),
            verticalArrangement=Arrangement.spacedBy(16.dp)) {
            StepOptions(stepCapture,stepSummary.localSteps,isToday)
            stepSummary.healthConnectSteps?.let {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("Health Connect",Modifier.weight(1f))
                    Text(formatSteps(it))
                }
            }
            FormLink(onClick={ sensorOpen=false },modifier=Modifier.fillMaxWidth()) { Text("完成") }
        }
    }
    capture?.let { mode ->
        CaptureSheet(mode,selectedDate,{ capture=null },{
            capture=null
            editingMeal=null
            showMealDialog=true
        }) { draft,bytes ->
            try {
                val at=Instant.now()
                val day=if(draft.timed) LocalDate.parse(draft.startDay) else selectedDate
                when(draft.kind) {
                    "sleep","training" -> {
                        val (start,end)=draft.interval(zone) ?: return@CaptureSheet "请核对日期和时长"
                        if(draft.kind=="sleep") {
                            sleepDao.insert(com.omnihealth.app.domain.newSleepEntry(day,start.toLocalTime(),end.toLocalDate(),end.toLocalTime(),zone))
                        } else {
                            val session=com.omnihealth.app.domain.startTraining(draft.value,start.toInstant(),zone)
                            trainingDao.insert(com.omnihealth.app.domain.finishTraining(session,end.toInstant()))
                        }
                        if(day!=selectedDate) onSelectedDateChange(day)
                    }
                    "water" -> hydrationDao.insert(com.omnihealth.app.domain.newHydrationEntry(draft.value.toInt(),day,zone,at))
                    "weight" -> weightDao.insert(com.omnihealth.app.domain.newWeightEntry(draft.value.toDouble(),day,zone,at))
                    "pulse" -> heartRateDao.insert(com.omnihealth.app.domain.newHeartRateEntry(draft.value.toInt(),day,zone,at))
                    "meal" -> {
                        val mealId=dao.insert(com.omnihealth.app.domain.newMealRecord(draft.value,draft.meal,day,zone,at,draft.kcal.toIntOrNull())
                            .copy(note=if(draft.kcal.isNotBlank()) draft.energySource else ""))
                        if(bytes!=null) {
                            try { photoRepository.attachPhoto(mealId,bytes.inputStream()) }
                            catch(e:kotlinx.coroutines.CancellationException) { throw e }
                            catch(_:Exception) {
                                scope.launch { snackbar.showSnackbar("餐食已保存，照片未保存，请在时间线重新添加") }
                                return@CaptureSheet null
                            }
                        }
                    }
                }
                scope.launch { snackbar.showSnackbar("已保存到 $day") }
                null
            } catch(e:kotlinx.coroutines.CancellationException) { throw e }
            catch(_:Exception) { "未能保存记录，请核对数值后再试" }
        }
    }
    if (showMealDialog) AddMealDialog(isMiuix, editingMeal, database.mealPhotoAttachmentDao(), {
        showMealDialog = false
        editingMeal = null
    }) { title, type, calories, photoUri, removePhoto, energySource ->
        val existing = editingMeal
        scope.launch {
            val mealId = if (existing != null) {
                dao.update(existing.copy(title = title.trim(), mealType = type, note = if(existing.note.isBlank() || existing.note==AI_ENERGY || existing.note==LOCAL_ENERGY) energySource else existing.note, caloriesKcal = calories, nutritionStatus = if (calories == null) "NOT_ESTIMATED" else "CONFIRMED_MANUAL"))
                existing.id
            } else dao.insert(com.omnihealth.app.domain.newMealRecord(title, type, selectedDate, zone, Instant.now(), calories).copy(note=energySource))
            val existingAttachment = database.mealPhotoAttachmentDao().observeForMeal(mealId).first().firstOrNull()
            if (photoUri != null) {
                runCatching {
                    val input = appContext.contentResolver.openInputStream(photoUri)
                        ?: error("无法读取所选照片")
                    photoRepository.replacePhoto(mealId, existingAttachment?.attachmentId, input)
                }.onFailure { error ->
                    val message = if (error.message == "MEAL_PHOTO_STAGING_QUOTA_EXCEEDED") {
                        "照片暂存空间已达 128 MiB 上限；可取消照片备份预览或等待过期暂存清理后重试"
                    } else "照片未能保存：${error.message ?: "请重试"}；餐食记录已保存"
                    snackbar.showSnackbar(message)
                }
            } else if (removePhoto && existingAttachment != null) {
                runCatching { photoRepository.removeAttachment(existingAttachment.attachmentId) }
                    .onFailure { snackbar.showSnackbar("照片未能移除：${it.message ?: "请重试"}") }
            }
        }
        showMealDialog = false
        editingMeal = null
    }
    if (showHydrationDialog) HydrationDialog(isMiuix, editingHydration, { showHydrationDialog = false }) { volume ->
        val existing = editingHydration
        scope.launch {
            if (existing != null) hydrationDao.update(existing.copy(volumeMl = volume))
            else hydrationDao.insert(com.omnihealth.app.domain.newHydrationEntry(volume, selectedDate, zone, Instant.now()))
        }
        showHydrationDialog = false
        editingHydration = null
    }
    if (showWeightDialog) NumberSheet(false,editingWeight?.weightKg?.toString(), { showWeightDialog = false }) { kg ->
        val existing = editingWeight
        scope.launch {
            if (existing != null) weightDao.update(existing.copy(weightKg = kg))
            else weightDao.insert(com.omnihealth.app.domain.newWeightEntry(kg, selectedDate, zone, Instant.now()))
        }
        showWeightDialog = false
        editingWeight = null
    }
    if (showClearHealthConnectDateDialog) {
        FormAlert(
            onDismissRequest = { showClearHealthConnectDateDialog = false },
            title = { Text("清除 Health Connect 本地副本？") },
            text = { Text("仅清除此应用中 $selectedDate 的步数来源、日汇总、睡眠副本和同步状态；不会删除 Health Connect 原始数据。之后刷新仍可能重新导入。") },
            confirmButton = {
                FormLink(onClick = {
                    showClearHealthConnectDateDialog = false
                    healthConnectClearInProgress = true
                    hcState.clearLocalDate(selectedDate.toString()) { succeeded ->
                        healthConnectClearInProgress = false
                        scope.launch { snackbar.showSnackbar(if (succeeded) "已清除所选日期的 Health Connect 本地副本" else "清除失败，未确认本地数据已删除") }
                    }
                }) { Text("清除此日本地数据") }
            },
            dismissButton = { FormLink(onClick = { showClearHealthConnectDateDialog = false }) { Text("取消") } },
        )
    }

    if (showClearAllHealthConnectDialog) {
        FormAlert(
            onDismissRequest = { showClearAllHealthConnectDialog = false },
            title = { Text("清除全部 Health Connect 本地副本？") },
            text = { Text("仅删除此应用内所有日期的 Health Connect 步数来源、日汇总、睡眠副本和同步状态；保留手工记录，不会删除 Health Connect 原始数据。之后刷新可能重新导入。") },
            confirmButton = {
                FormLink(onClick = {
                    showClearAllHealthConnectDialog = false
                    healthConnectClearInProgress = true
                    hcState.clearAllLocalData { succeeded ->
                        healthConnectClearInProgress = false
                        scope.launch { snackbar.showSnackbar(if (succeeded) "已清除全部 Health Connect 本地副本" else "清除失败，未确认本地数据已删除") }
                    }
                }) { Text("清除全部本地副本") }
            },
            dismissButton = { FormLink(onClick = { showClearAllHealthConnectDialog = false }) { Text("取消") } },
        )
    }

    if (showSleepDialog) RestSheet(editingSleep, selectedDate, zone, { showSleepDialog = false }) { startDate, startTime, endDate, endTime ->
        val existing = editingSleep
        scope.launch {
            val proposed = if (existing != null) {
                com.omnihealth.app.domain.editSleepEntry(existing, startDate, startTime, endDate, endTime)
            } else {
                com.omnihealth.app.domain.newSleepEntry(startDate, startTime, endDate, endTime, zone)
            }
            if (existing != null) sleepDao.update(proposed) else sleepDao.insert(proposed)
        }
        showSleepDialog = false
        editingSleep = null
    }
    if (showHeartRateDialog) NumberSheet(true,editingHeartRate?.beatsPerMinute?.toString(), { showHeartRateDialog = false }) { reading ->
        val bpm = reading.toInt()
        val existing = editingHeartRate
        scope.launch {
            if (existing != null) heartRateDao.update(existing.copy(beatsPerMinute = bpm))
            else heartRateDao.insert(com.omnihealth.app.domain.newHeartRateEntry(bpm, selectedDate, zone, Instant.now()))
        }
        showHeartRateDialog = false
        editingHeartRate = null
    }
    if (showMoodDialog) FeelingSheet(editingMood, { showMoodDialog = false }) { level, note ->
        val existing = editingMood
        scope.launch {
            if (existing != null) moodDao.update(existing.copy(moodLevel = level, note = note.trim()))
            else moodDao.insert(com.omnihealth.app.domain.newMoodEntry(level, note, selectedDate, zone, Instant.now()))
        }
        showMoodDialog = false
        editingMood = null
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddMealDialog(isMiuix: Boolean, initialMeal: MealEntity?, attachmentDao: com.omnihealth.app.data.MealPhotoAttachmentDao, onDismiss: () -> Unit, onSave: (String, String, Int?, android.net.Uri?, Boolean, String) -> Unit) {
    val photoFlow = remember(initialMeal?.id) { initialMeal?.let { attachmentDao.observeForMeal(it.id) } }
    val existingPhotos = photoFlow?.collectAsState(initial = emptyList())?.value.orEmpty()
    val hasPhoto = existingPhotos.isNotEmpty()
    var photoUri by remember(initialMeal?.id) { mutableStateOf<android.net.Uri?>(null) }
    var removePhoto by remember(initialMeal?.id) { mutableStateOf(false) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { photoUri = it }
    var title by remember(initialMeal?.id) { mutableStateOf(initialMeal?.title.orEmpty()) }
    var type by remember(initialMeal?.id) { mutableStateOf(initialMeal?.mealType ?: when(java.time.LocalTime.now().hour) { in 5..10 -> "早餐"; in 11..14 -> "午餐"; in 17..21 -> "晚餐"; else -> "加餐" }) }
    var caloriesText by remember(initialMeal?.id) { mutableStateOf(initialMeal?.caloriesKcal?.toString().orEmpty()) }
    var energySource by remember(initialMeal?.id) { mutableStateOf(initialMeal?.note?.takeIf { it==AI_ENERGY || it==LOCAL_ENERGY }.orEmpty()) }
    fun changeTitle(value:String) {
        if(energySource.isNotEmpty()) { caloriesText="";energySource="" }
        title=value
    }
    val calories = caloriesText.toIntOrNull()
    val caloriesValid = caloriesText.isBlank() || (calories != null && calories in 0..5000)
    val valid = title.isNotBlank() && caloriesValid
    val save = { if (valid) onSave(title, type, calories, photoUri, removePhoto, energySource) }
    val dialogTitle = if (initialMeal == null) "记录餐食" else "编辑餐食"
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val dialogContentMaxHeight = when {
        imeVisible && isMiuix -> 250.dp
        imeVisible -> 340.dp
        else -> 540.dp
    }
    if (isMiuix) {
        val show = remember(initialMeal?.id) { mutableStateOf(true) }
        MiuixSuperDialog(show = show, title = dialogTitle, onDismissRequest = onDismiss) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(
                    Modifier.heightIn(max = dialogContentMaxHeight).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MealType(type) { type = it }
                    FormField(title, { changeTitle(it) }, label = "吃了什么",  singleLine = true)
                    FormField(caloriesText, { caloriesText = it; energySource="" }, label = "热量（千卡，选填）", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                EnergyAssistant(title,caloriesText) { value,source -> caloriesText=value.toString(); energySource=source }
                    
                    if (!caloriesValid) StyleText("请输入 0–5000 的整数", true)
                    StyleTextButton(if (photoUri == null) "添加照片" else "已选照片 · 更换", true, onClick = { photoPicker.launch("image/*") })
                    StyleText("JPEG/PNG · 最多 8 MiB", true)
                    if (hasPhoto && !removePhoto) StyleTextButton("移除现有照片", true, onClick = { removePhoto = true })
                    if (removePhoto) StyleText("保存后将移除照片", true)
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    FormButton(onDismiss,Modifier.weight(1f),secondary=true) { Text("取消") }
                    FormButton(save,Modifier.weight(1f),enabled=valid) { Text("保存") }
                }
            }
        }
    } else AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            Column(Modifier.heightIn(max = dialogContentMaxHeight).verticalScroll(rememberScrollState())) {
                MealType(type) { type = it }
                OutlinedTextField(title, { changeTitle(it) }, label = { Text("吃了什么") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(caloriesText, { caloriesText = it; energySource="" }, label = { Text("热量（千卡，选填）") }, supportingText = { if (!caloriesValid) Text("请输入 0–5000 的整数")  }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                EnergyAssistant(title,caloriesText) { value,source -> caloriesText=value.toString(); energySource=source }
                androidx.compose.material3.TextButton(onClick = { photoPicker.launch("image/*") }) { Text(if (photoUri == null) "添加照片" else "已选照片 · 更换") }
                StyleText("JPEG/PNG · 最多 8 MiB", isMiuix)
                if (hasPhoto && !removePhoto) androidx.compose.material3.TextButton(onClick = { removePhoto = true }) { Text("移除现有照片") }
                if (removePhoto) Text("保存后将移除照片")
            }
        },
        confirmButton = { androidx.compose.material3.Button(onClick = save, enabled = valid) { Text("保存") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun HydrationDialog(isMiuix: Boolean, initialEntry: HydrationEntry?, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    DrinkSheet(initialEntry,onDismiss,onSave)
}
