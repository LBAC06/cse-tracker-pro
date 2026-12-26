package lk.csetracker.pro.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import lk.csetracker.pro.data.notifications.AlertNotifier
import lk.csetracker.pro.ui.components.StatusDot
import lk.csetracker.pro.ui.screens.AlertsScreen
import lk.csetracker.pro.ui.screens.GuardrailsScreen
import lk.csetracker.pro.ui.screens.MarketScreen
import lk.csetracker.pro.ui.screens.PortfolioScreen
import lk.csetracker.pro.ui.screens.PredictScreen
import lk.csetracker.pro.ui.screens.SettingsScreen
import lk.csetracker.pro.ui.screens.TradesScreen
import lk.csetracker.pro.ui.state.MainViewModel
import lk.csetracker.pro.ui.state.UiEvent
import lk.csetracker.pro.ui.theme.CseColors

enum class AppDest(val label: String, val icon: ImageVector) {
    PORTFOLIO("Portfolio", Icons.Outlined.AccountBalanceWallet),
    MARKET("Market", Icons.Outlined.ShowChart),
    TRADES("Trades", Icons.Outlined.ReceiptLong),
    ALERTS("Alerts", Icons.Outlined.NotificationsActive),
    PREDICT("Predict", Icons.Outlined.AutoGraph)
}

private enum class OverlayPage { NONE, SETTINGS, GUARDRAILS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CseTrackerRoot(
    viewModel: MainViewModel,
    notifier: AlertNotifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var currentTab by remember { mutableStateOf(AppDest.PORTFOLIO) }
    var overlayPage by remember { mutableStateOf(OverlayPage.NONE) }
    var hasNotifPerm by remember { mutableStateOf(notifier.hasNotificationPermission()) }
    var pendingExportContent by remember { mutableStateOf<String?>(null) }

    // Lifecycle-aware foreground quote polling
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    hasNotifPerm = notifier.hasNotificationPermission()
                    viewModel.startForegroundPolling()
                }
                Lifecycle.Event.ON_STOP -> viewModel.stopForegroundPolling()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopForegroundPolling()
        }
    }

    // Android 13+ notification permission launcher
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = granted || notifier.hasNotificationPermission()
        scope.launch {
            snackbarHostState.showSnackbar(
                if (hasNotifPerm) "Notifications enabled." else "Notifications denied."
            )
        }
    }

    // SAF CreateDocument launcher for JSON/CSV/MD exports
    val createDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val content = pendingExportContent
        pendingExportContent = null
        if (uri != null && content != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { os ->
                            os.write(content.toByteArray(Charsets.UTF_8))
                        } ?: error("Unable to open output stream")
                    }.isSuccess
                }
                snackbarHostState.showSnackbar(if (ok) "Export saved successfully." else "Failed to write export file.")
            }
        }
    }

    // SAF OpenDocument launcher for JSON backup import
    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    }.getOrNull()
                }
                if (text != null) viewModel.importBackupJson(text)
                else snackbarHostState.showSnackbar("Unable to read selected JSON file.")
            }
        }
    }

    // SAF OpenDocument launcher for CSV daily close history import
    val importCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    }.getOrNull()
                }
                if (text != null) {
                    viewModel.importCsvHistoryForPrediction(text, uri.lastPathSegment ?: "csv")
                } else {
                    snackbarHostState.showSnackbar("Unable to read selected CSV file.")
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.Snackbar -> snackbarHostState.showSnackbar(event.message)
                is UiEvent.CopyText -> {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText(event.label, event.text))
                    snackbarHostState.showSnackbar("${event.label} copied to clipboard.")
                }
                is UiEvent.ShareText -> {
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, event.title)
                        putExtra(Intent.EXTRA_TEXT, event.text)
                    }
                    context.startActivity(Intent.createChooser(sendIntent, event.title))
                }
                is UiEvent.PendingExport -> {
                    pendingExportContent = event.content
                    createDocLauncher.launch(event.fileName)
                }
            }
        }
    }

    val openPredictFor: (String) -> Unit = { sym ->
        overlayPage = OverlayPage.NONE
        currentTab = AppDest.PREDICT
        viewModel.selectPredictSymbol(sym)
        viewModel.runPrediction(sym, forceRefresh = false)
    }

    Scaffold(
        containerColor = CseColors.Bg,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = CseColors.CardElevated,
                    contentColor = CseColors.Text
                )
            }
        },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = CseColors.Bg,
                    titleContentColor = CseColors.Text
                ),
                navigationIcon = {
                    if (overlayPage != OverlayPage.NONE) {
                        IconButton(onClick = { overlayPage = OverlayPage.NONE }) {
                            Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = CseColors.Text)
                        }
                    }
                },
                title = {
                    when (overlayPage) {
                        OverlayPage.SETTINGS -> Text("Settings", fontWeight = FontWeight.Bold)
                        OverlayPage.GUARDRAILS -> Text("Guardrails & Blocked", fontWeight = FontWeight.Bold)
                        OverlayPage.NONE -> Column {
                            Text("CSE Tracker Pro", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StatusDot(online = state.marketOpen)
                                Spacer(Modifier.width(5.dp))
                                val statusLine = buildString {
                                    append(if (state.marketOpen) "Open" else "Closed")
                                    append(" · ")
                                    append(state.updatedDisplay?.let { "Fetched $it" } ?: "Tap refresh")
                                    if (state.quotes.isNotEmpty()) append(" · ${state.quotes.size}")
                                }
                                Text(
                                    text = statusLine,
                                    color = if (state.fetchError != null) CseColors.Warn else CseColors.Muted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                },
                actions = {
                    if (overlayPage == OverlayPage.NONE) {
                        IconButton(onClick = { viewModel.fetchLive(silent = false) }, enabled = !state.isFetching) {
                            if (state.isFetching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = CseColors.Accent
                                )
                            } else {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Fetch live quotes", tint = CseColors.Accent)
                            }
                        }
                        IconButton(onClick = { overlayPage = OverlayPage.GUARDRAILS }) {
                            Icon(Icons.Outlined.Shield, contentDescription = "Guardrails", tint = CseColors.Muted)
                        }
                        IconButton(onClick = { overlayPage = OverlayPage.SETTINGS }) {
                            Icon(Icons.Outlined.Settings, contentDescription = "Settings", tint = CseColors.Muted)
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (overlayPage == OverlayPage.NONE) {
                NavigationBar(
                    containerColor = CseColors.Card,
                    tonalElevation = 0.dp
                ) {
                    AppDest.entries.forEach { dest ->
                        val selected = currentTab == dest
                        NavigationBarItem(
                            selected = selected,
                            onClick = { currentTab = dest },
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            label = { Text(dest.label, maxLines = 1, fontSize = 10.5.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = CseColors.Accent,
                                selectedTextColor = CseColors.Accent,
                                unselectedIconColor = CseColors.Muted,
                                unselectedTextColor = CseColors.Muted,
                                indicatorColor = CseColors.Accent.copy(alpha = 0.14f)
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CseColors.Bg)
                .padding(innerPadding)
        ) {
            when (overlayPage) {
                OverlayPage.SETTINGS -> SettingsScreen(
                    settings = state.settings,
                    onSaveSettings = viewModel::saveSettings,
                    onExportBackup = viewModel::requestExportBackupJson,
                    onImportBackup = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) },
                    onClearCache = viewModel::clearPredictorCache,
                    onOpenGuardrails = { overlayPage = OverlayPage.GUARDRAILS }
                )

                OverlayPage.GUARDRAILS -> GuardrailsScreen(
                    state = state,
                    onAddBlocked = viewModel::addBlockedStock,
                    onRemoveBlocked = viewModel::removeBlockedStock,
                    onAddRule = viewModel::addRule,
                    onRemoveRule = viewModel::removeRule
                )

                OverlayPage.NONE -> Crossfade(targetState = currentTab, label = "mainTab") { tab ->
                    when (tab) {
                        AppDest.PORTFOLIO -> PortfolioScreen(
                            state = state,
                            onSetTarget = viewModel::setTargetPrice,
                            onQuickWatch = { sym ->
                                viewModel.quickWatchFromPortfolio(sym)
                                currentTab = AppDest.ALERTS
                            },
                            onAnalyzeSymbol = openPredictFor,
                            onShareSummary = viewModel::sharePortfolioSummary,
                            onGoToTrades = { currentTab = AppDest.TRADES }
                        )

                        AppDest.MARKET -> MarketScreen(
                            state = state,
                            onQueryChange = viewModel::updateMarketQuery,
                            onTrustedOnlyChange = viewModel::updateMarketTrustedOnly,
                            onIdeasOnlyChange = viewModel::updateMarketIdeasOnly,
                            onSortChange = viewModel::updateMarketSort,
                            onAnalyzeSymbol = openPredictFor,
                            onFetchLive = { viewModel.fetchLive(silent = false) }
                        )

                        AppDest.TRADES -> TradesScreen(
                            state = state,
                            onAddTrade = viewModel::addTrade,
                            onDeleteTrade = viewModel::deleteTrade,
                            onBatchDeleteTrades = viewModel::deleteTrades,
                            onExportTradesCsv = viewModel::requestExportTradesCsv
                        )

                        AppDest.ALERTS -> AlertsScreen(
                            state = state,
                            hasNotificationPermission = hasNotifPerm,
                            onRequestNotificationPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onTestNotification = viewModel::testNotification,
                            onAddWatch = viewModel::addWatch,
                            onToggleWatch = viewModel::toggleWatch,
                            onDeleteWatch = viewModel::deleteWatch,
                            onAddPriceAlert = viewModel::addPriceAlert,
                            onTogglePriceAlert = viewModel::togglePriceAlert,
                            onDeletePriceAlert = viewModel::deletePriceAlert,
                            onClearAlertLogs = viewModel::clearAlertLogs
                        )

                        AppDest.PREDICT -> PredictScreen(
                            state = state,
                            onSymbolChange = viewModel::selectPredictSymbol,
                            onRunAnalysis = { force -> viewModel.runPrediction(forceRefresh = force) },
                            onRunDemo = viewModel::runDemoPrediction,
                            onImportCsv = { importCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*")) },
                            onCopyPrompt = viewModel::copyAiPrompt,
                            onSharePrompt = viewModel::shareAiPrompt,
                            onExportFeedJson = { viewModel.requestExportAiFeed(asPrompt = false) },
                            onExportFeedPrompt = { viewModel.requestExportAiFeed(asPrompt = true) }
                        )
                    }
                }
            }
        }
    }
}
