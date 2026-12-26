package lk.csetracker.pro.ui.state

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import lk.csetracker.pro.data.repository.CseRepository
import lk.csetracker.pro.data.transfer.CsvAndBackupManager
import lk.csetracker.pro.data.worker.MarketSyncWorker
import lk.csetracker.pro.domain.model.AlertLogEntry
import lk.csetracker.pro.domain.model.AlertOp
import lk.csetracker.pro.domain.model.AppResult
import lk.csetracker.pro.domain.model.AppSettings
import lk.csetracker.pro.domain.model.BlockedStock
import lk.csetracker.pro.domain.model.FeeMode
import lk.csetracker.pro.domain.model.GuardrailRule
import lk.csetracker.pro.domain.model.MarketQuote
import lk.csetracker.pro.domain.model.PortfolioSummary
import lk.csetracker.pro.domain.model.Position
import lk.csetracker.pro.domain.model.PredictionResult
import lk.csetracker.pro.domain.model.PriceAlert
import lk.csetracker.pro.domain.model.ScreenerRow
import lk.csetracker.pro.domain.model.ScreenerSort
import lk.csetracker.pro.domain.model.TradeRecord
import lk.csetracker.pro.domain.model.TradeSide
import lk.csetracker.pro.domain.model.WatchItem
import lk.csetracker.pro.domain.portfolio.PortfolioCalculator
import lk.csetracker.pro.domain.screener.MarketScreener
import lk.csetracker.pro.domain.time.ColomboTime
import lk.csetracker.pro.domain.validation.ValidationResult
import lk.csetracker.pro.domain.validation.Validators

data class MarketFilterState(
    val query: String = "",
    val trustedOnly: Boolean = true,
    val ideasOnly: Boolean = false,
    val sort: ScreenerSort = ScreenerSort.ABS_CHANGE
)

data class PredictUiState(
    val selectedSymbol: String = "JKH.N0000",
    val isLoading: Boolean = false,
    val result: PredictionResult? = null,
    val error: String? = null
)

data class MainUiState(
    val settings: AppSettings = AppSettings(),
    val quotes: List<MarketQuote> = emptyList(),
    val quoteMap: Map<String, MarketQuote> = emptyMap(),
    val trades: List<TradeRecord> = emptyList(),
    val positions: Map<String, Position> = emptyMap(),
    val portfolio: PortfolioSummary = PortfolioCalculator.computeSummary(emptyList(), emptyMap(), emptyMap(), 0.0112),
    val targets: Map<String, Double> = emptyMap(),
    val watches: List<WatchItem> = emptyList(),
    val priceAlerts: List<PriceAlert> = emptyList(),
    val alertLogs: List<AlertLogEntry> = emptyList(),
    val blockedStocks: List<BlockedStock> = emptyList(),
    val rules: List<GuardrailRule> = emptyList(),
    val marketFilter: MarketFilterState = MarketFilterState(),
    val screenerRows: List<ScreenerRow> = emptyList(),
    val predictState: PredictUiState = PredictUiState(),
    val isFetching: Boolean = false,
    val fetchError: String? = null,
    val fetchedAtEpochMs: Long? = null,
    val updatedDisplay: String? = null,
    val quoteStatus: String = "NO SNAPSHOT YET",
    val quoteAgeSec: Long? = null,
    val marketOpen: Boolean = false,
    val symbolSuggestions: List<String> = AppSettings.DEFAULT_TRUSTED.toList()
)

sealed interface UiEvent {
    data class Snackbar(val message: String, val isError: Boolean = false) : UiEvent
    data class ShareText(val title: String, val text: String) : UiEvent
    data class CopyText(val label: String, val text: String) : UiEvent
    data class PendingExport(val fileName: String, val mimeType: String, val content: String) : UiEvent
}

private data class CoreDataBundle(
    val settings: AppSettings,
    val quotes: List<MarketQuote>,
    val trades: List<TradeRecord>,
    val targets: Map<String, Double>,
    val watches: List<WatchItem>
)

private data class AlertAndGuardBundle(
    val priceAlerts: List<PriceAlert>,
    val alertLogs: List<AlertLogEntry>,
    val blocked: List<BlockedStock>,
    val rules: List<GuardrailRule>,
    val fetchedAtMs: Long?
)

private data class UiMetaBundle(
    val isFetching: Boolean,
    val fetchError: String?,
    val filter: MarketFilterState,
    val predict: PredictUiState
)

class MainViewModel(
    private val repo: CseRepository,
    private val appContext: Context
) : ViewModel() {

    private val _isFetching = MutableStateFlow(false)
    private val _filter = MutableStateFlow(MarketFilterState())
    private val _predict = MutableStateFlow(PredictUiState())
    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var pollingJob: Job? = null

    private val coreFlow = combine(
        repo.settingsFlow,
        repo.quotesFlow,
        repo.tradesFlow,
        repo.targetsFlow,
        repo.watchesFlow
    ) { settings, quotes, trades, targets, watches ->
        CoreDataBundle(settings, quotes, trades, targets, watches)
    }

    private val alertGuardFlow = combine(
        repo.priceAlertsFlow,
        repo.alertLogsFlow,
        repo.blockedFlow,
        repo.rulesFlow,
        repo.latestFetchTimeMsFlow
    ) { priceAlerts, alertLogs, blocked, rules, fetchedAtMs ->
        AlertAndGuardBundle(priceAlerts, alertLogs, blocked, rules, fetchedAtMs)
    }

    private val uiMetaFlow = combine(
        _isFetching,
        repo.lastFetchError,
        _filter,
        _predict
    ) { isFetching, fetchError, filter, predict ->
        UiMetaBundle(isFetching, fetchError, filter, predict)
    }

    val uiState: StateFlow<MainUiState> = combine(
        coreFlow,
        alertGuardFlow,
        uiMetaFlow
    ) { core, ag, meta ->
        val quoteMap = core.quotes.associateBy { it.symbol }
        val feeLeg = core.settings.feeLegFraction
        val positions = PortfolioCalculator.computePositions(core.trades, feeLeg)
        val portfolio = PortfolioCalculator.computeSummary(core.trades, quoteMap, core.targets, feeLeg)
        val blockedSet = ag.blocked.map { it.symbol.uppercase() }.toSet()
        val screenerRows = MarketScreener.filterAndSort(
            quotes = core.quotes,
            blockedSymbols = blockedSet,
            settings = core.settings,
            trustedOnly = meta.filter.trustedOnly,
            ideasOnly = meta.filter.ideasOnly,
            query = meta.filter.query,
            sort = meta.filter.sort
        )

        val nowSlt = ColomboTime.now()
        val fetchedSlt = ag.fetchedAtMs?.let { ColomboTime.parseEpochMillis(it) }
        val (status, ageSec) = ColomboTime.quoteStatusLabel(nowSlt, fetchedSlt, meta.fetchError != null)

        val suggestions = linkedSetOf<String>().apply {
            addAll(positions.keys)
            addAll(core.watches.map { it.symbol })
            addAll(core.settings.trustedSymbols)
            addAll(core.quotes.map { it.symbol })
        }.toList().sorted()

        MainUiState(
            settings = core.settings,
            quotes = core.quotes,
            quoteMap = quoteMap,
            trades = core.trades,
            positions = positions,
            portfolio = portfolio,
            targets = core.targets,
            watches = core.watches,
            priceAlerts = ag.priceAlerts,
            alertLogs = ag.alertLogs,
            blockedStocks = ag.blocked,
            rules = ag.rules,
            marketFilter = meta.filter,
            screenerRows = screenerRows,
            predictState = meta.predict,
            isFetching = meta.isFetching,
            fetchError = meta.fetchError,
            fetchedAtEpochMs = ag.fetchedAtMs,
            updatedDisplay = fetchedSlt?.format(ColomboTime.DISPLAY_TIME),
            quoteStatus = status,
            quoteAgeSec = ageSec,
            marketOpen = ColomboTime.isMarketOpen(nowSlt),
            symbolSuggestions = suggestions
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MainUiState()
    )

    init {
        fetchLive(silent = true)
    }

    /** Lifecycle-aware foreground polling started in ON_START and stopped in ON_STOP. */
    fun startForegroundPolling() {
        if (pollingJob?.isActive == true) return
        pollingJob = viewModelScope.launch {
            while (isActive) {
                val settings = uiState.value.settings
                val waitMs = (settings.pollSec.coerceIn(15, 3600) * 1000L)
                delay(waitMs)
                val now = ColomboTime.now()
                val shouldPoll = settings.autoPollForeground && (
                    ColomboTime.isMarketOpen(now) ||
                        ColomboTime.isCloseWindow(now) ||
                        uiState.value.fetchedAtEpochMs == null
                    )
                if (shouldPoll && !_isFetching.value) {
                    fetchLive(silent = true)
                }
            }
        }
    }

    fun stopForegroundPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    fun fetchLive(silent: Boolean = false) {
        if (_isFetching.value) return
        viewModelScope.launch {
            _isFetching.value = true
            when (val res = repo.refreshQuotesAndEvaluateAlerts(postNotifications = true)) {
                is AppResult.Success -> {
                    val firedCount = res.data
                    if (firedCount > 0) {
                        _events.emit(UiEvent.Snackbar("$firedCount alert${if (firedCount > 1) "s" else ""} triggered!"))
                    } else if (!silent) {
                        _events.emit(UiEvent.Snackbar("Quotes updated (${uiState.value.quotes.size} tickers)."))
                    }
                }
                is AppResult.Error -> {
                    if (!silent) {
                        _events.emit(UiEvent.Snackbar(res.message, isError = true))
                    }
                }
            }
            _isFetching.value = false
        }
    }

    // ─── Trades ──────────────────────────────────────────────────────────
    fun addTrade(rawSymbol: String, side: TradeSide, rawPrice: String, rawQty: String, dateTimeSlt: String, note: String) {
        val sym = Validators.normalizeSymbol(rawSymbol)
        val heldQty = uiState.value.positions[sym]?.qty ?: 0
        when (val v = Validators.validateTrade(rawSymbol, side, rawPrice, rawQty, heldQty)) {
            is ValidationResult.Invalid -> emitSnackbar(v.message, isError = true)
            is ValidationResult.Valid -> {
                viewModelScope.launch {
                    val stamp = dateTimeSlt.trim().ifEmpty { ColomboTime.nowStamp() }
                    repo.addTrade(
                        TradeRecord(
                            symbol = v.value.symbol,
                            side = v.value.side,
                            price = v.value.price,
                            qty = v.value.qty,
                            dateTimeSlt = stamp,
                            note = note.trim()
                        )
                    )
                    val msg = if (v.warning != null) "Trade saved. Warning: ${v.warning}" else "Trade saved."
                    emitSnackbar(msg)
                }
            }
        }
    }

    fun deleteTrade(id: Long) {
        viewModelScope.launch {
            repo.deleteTrade(id)
            emitSnackbar("Trade deleted.")
        }
    }

    fun deleteTrades(ids: List<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            repo.deleteTrades(ids)
            emitSnackbar("Deleted ${ids.size} trade${if (ids.size > 1) "s" else ""}.")
        }
    }

    fun setTargetPrice(symbol: String, rawPrice: String) {
        val trimmed = rawPrice.trim()
        viewModelScope.launch {
            if (trimmed.isEmpty()) {
                repo.setTargetPrice(symbol, null)
                emitSnackbar("Target cleared for $symbol.")
            } else {
                val valNum = trimmed.toDoubleOrNull()
                if (valNum == null || !valNum.isFinite() || valNum <= 0.0) {
                    emitSnackbar("Enter a positive target price or leave blank to clear.", isError = true)
                } else {
                    repo.setTargetPrice(symbol, valNum)
                    emitSnackbar("Target saved for $symbol.")
                }
            }
        }
    }

    fun quickWatchFromPortfolio(symbol: String) {
        viewModelScope.launch {
            repo.addWatch(
                WatchItem(
                    symbol = Validators.normalizeSymbol(symbol),
                    manualCost = null,
                    feeMode = FeeMode.WITH_FEES,
                    targetPct = 5.0,
                    stopPct = 4.0,
                    targetPrice = null,
                    stopPrice = null
                )
            )
            emitSnackbar("Added $symbol to watchlist (+5% / -4% net).")
        }
    }

    // ─── Watchlist & Price Alerts ────────────────────────────────────────
    fun addWatch(
        rawSymbol: String,
        rawCost: String,
        feeMode: FeeMode,
        rawTargetPct: String,
        rawStopPct: String,
        rawTargetPrice: String,
        rawStopPrice: String
    ) {
        when (val v = Validators.validateWatch(rawSymbol, rawCost, rawTargetPct, rawStopPct, rawTargetPrice, rawStopPrice)) {
            is ValidationResult.Invalid -> emitSnackbar(v.message, isError = true)
            is ValidationResult.Valid -> viewModelScope.launch {
                repo.addWatch(
                    WatchItem(
                        symbol = v.value.symbol,
                        manualCost = v.value.cost,
                        feeMode = feeMode,
                        targetPct = v.value.targetPct,
                        stopPct = v.value.stopPct,
                        targetPrice = v.value.targetPrice,
                        stopPrice = v.value.stopPrice
                    )
                )
                emitSnackbar("Watching ${v.value.symbol}.")
            }
        }
    }

    fun toggleWatch(item: WatchItem) = viewModelScope.launch {
        repo.toggleWatch(item.id, item.enabled)
    }

    fun deleteWatch(id: Long) = viewModelScope.launch {
        repo.deleteWatch(id)
        emitSnackbar("Watch item removed.")
    }

    fun addPriceAlert(rawSymbol: String, op: AlertOp, rawValue: String, once: Boolean) {
        val sym = Validators.normalizeSymbol(rawSymbol)
        val livePrice = uiState.value.quoteMap[sym]?.price
        val known = uiState.value.quoteMap.keys
        when (val v = Validators.validatePriceAlert(rawSymbol, op, rawValue, livePrice, known)) {
            is ValidationResult.Invalid -> emitSnackbar(v.message, isError = true)
            is ValidationResult.Valid -> viewModelScope.launch {
                repo.addPriceAlert(
                    PriceAlert(
                        symbol = v.value.symbol,
                        op = v.value.op,
                        value = v.value.value,
                        once = once,
                        active = true,
                        fired = false,
                        createdSlt = ColomboTime.nowStamp()
                    )
                )
                emitSnackbar("Price alert created for ${v.value.symbol}.")
            }
        }
    }

    fun togglePriceAlert(alert: PriceAlert) = viewModelScope.launch {
        repo.togglePriceAlert(alert)
    }

    fun deletePriceAlert(id: Long) = viewModelScope.launch {
        repo.deletePriceAlert(id)
        emitSnackbar("Price alert deleted.")
    }

    fun clearAlertLogs() = viewModelScope.launch {
        repo.clearAlertLogs()
        emitSnackbar("Alert history cleared.")
    }

    // ─── Market Screener ─────────────────────────────────────────────────
    fun updateMarketQuery(q: String) {
        _filter.value = _filter.value.copy(query = q)
    }

    fun updateMarketTrustedOnly(trusted: Boolean) {
        _filter.value = _filter.value.copy(trustedOnly = trusted)
    }

    fun updateMarketIdeasOnly(ideas: Boolean) {
        _filter.value = _filter.value.copy(ideasOnly = ideas)
    }

    fun updateMarketSort(sort: ScreenerSort) {
        _filter.value = _filter.value.copy(sort = sort)
    }

    // ─── Predictor ───────────────────────────────────────────────────────
    fun selectPredictSymbol(symbol: String) {
        _predict.value = _predict.value.copy(selectedSymbol = symbol.uppercase())
    }

    fun runPrediction(rawSymbol: String = _predict.value.selectedSymbol, forceRefresh: Boolean = false) {
        val sym = Validators.normalizeSymbol(rawSymbol)
        if (!Validators.isValidSymbol(sym)) {
            _predict.value = _predict.value.copy(error = "Enter a valid CSE symbol (e.g. JKH.N0000).")
            return
        }
        viewModelScope.launch {
            _predict.value = _predict.value.copy(selectedSymbol = sym, isLoading = true, error = null)
            when (val res = repo.predictSymbol(sym, forceRefresh)) {
                is AppResult.Success -> _predict.value = _predict.value.copy(isLoading = false, result = res.data, error = null)
                is AppResult.Error -> _predict.value = _predict.value.copy(isLoading = false, error = res.message)
            }
        }
    }

    fun runDemoPrediction() {
        viewModelScope.launch {
            _predict.value = _predict.value.copy(selectedSymbol = "DEMO.N0000", isLoading = true, error = null)
            when (val res = repo.analyzeDemo("DEMO.N0000")) {
                is AppResult.Success -> _predict.value = _predict.value.copy(isLoading = false, result = res.data, error = null)
                is AppResult.Error -> _predict.value = _predict.value.copy(isLoading = false, error = res.message)
            }
        }
    }

    fun importCsvHistoryForPrediction(rawCsv: String, fileLabel: String) {
        viewModelScope.launch {
            _predict.value = _predict.value.copy(isLoading = true, error = null)
            val parsed = withContext(Dispatchers.Default) {
                CsvAndBackupManager.parseDailyCloseCsv(rawCsv)
            }
            if (parsed.rows.size < 60) {
                _predict.value = _predict.value.copy(
                    isLoading = false,
                    error = "CSV needs at least 60 valid daily closes (got ${parsed.rows.size}, skipped ${parsed.skippedRows})."
                )
                return@launch
            }
            val sym = _predict.value.selectedSymbol.ifBlank { "CSV" }
            when (val res = repo.analyzeCustomHistory(sym, parsed.rows, "CSV Import ($fileLabel)")) {
                is AppResult.Success -> {
                    _predict.value = _predict.value.copy(isLoading = false, result = res.data, error = null)
                    emitSnackbar("Loaded ${parsed.rows.size} rows from CSV (${parsed.skippedRows} skipped).")
                }
                is AppResult.Error -> _predict.value = _predict.value.copy(isLoading = false, error = res.message)
            }
        }
    }

    fun copyAiPrompt() {
        val prompt = _predict.value.result?.aiPrompt ?: return
        viewModelScope.launch { _events.emit(UiEvent.CopyText("CSE AI Prompt", prompt)) }
    }

    fun shareAiPrompt() {
        val res = _predict.value.result ?: return
        viewModelScope.launch { _events.emit(UiEvent.ShareText("${res.symbol} AI Analysis Prompt", res.aiPrompt)) }
    }

    fun requestExportAiFeed(asPrompt: Boolean) {
        val res = _predict.value.result ?: return
        val content = if (asPrompt) res.aiPrompt else res.aiFeedJson
        val ext = if (asPrompt) "md" else "json"
        val mime = if (asPrompt) "text/markdown" else "application/json"
        viewModelScope.launch {
            _events.emit(UiEvent.PendingExport("${res.symbol}_feed.$ext", mime, content))
        }
    }

    // ─── Guardrails ──────────────────────────────────────────────────────
    fun addBlockedStock(symbol: String, reason: String) {
        if (!Validators.isValidSymbol(symbol)) {
            emitSnackbar("Enter a valid CSE ticker (e.g. PARQ.N0000).", isError = true)
            return
        }
        viewModelScope.launch {
            repo.addBlocked(symbol, reason)
            emitSnackbar("${Validators.normalizeSymbol(symbol)} added to blocked list.")
        }
    }

    fun removeBlockedStock(symbol: String) = viewModelScope.launch {
        repo.removeBlocked(symbol)
        emitSnackbar("$symbol removed from blocked list.")
    }

    fun addRule(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            repo.addRule(text)
            emitSnackbar("Rule added.")
        }
    }

    fun removeRule(id: Long) = viewModelScope.launch {
        repo.removeRule(id)
    }

    // ─── Settings & Backup / Export ──────────────────────────────────────
    fun saveSettings(newSettings: AppSettings) {
        viewModelScope.launch {
            val prev = uiState.value.settings
            val clean = Validators.sanitizeSettings(newSettings)
            val feeChanged = prev.feeLegPct != clean.feeLegPct
            repo.updateSettings(clean, feeChanged = feeChanged)
            MarketSyncWorker.schedule(appContext, clean.bgSyncEnabled, clean.bgSyncIntervalMin)
            emitSnackbar(if (feeChanged) "Settings saved (watch thresholds reset for new fee)." else "Settings saved.")
        }
    }

    fun clearPredictorCache() = viewModelScope.launch {
        repo.clearPredictorCache()
        emitSnackbar("Predictor history cache cleared.")
    }

    fun testNotification() {
        val ok = repo.sendTestNotification()
        if (ok) emitSnackbar("Test notification posted.")
        else emitSnackbar("Notification permission not granted. Enable it in Android Settings.", isError = true)
    }

    fun requestExportBackupJson() = viewModelScope.launch {
        val content = repo.exportBackupJson()
        _events.emit(UiEvent.PendingExport("cse_tracker_backup.json", "application/json", content))
    }

    fun requestExportTradesCsv() = viewModelScope.launch {
        val content = repo.exportTradesCsv()
        _events.emit(UiEvent.PendingExport("cse_trades.csv", "text/csv", content))
    }

    fun importBackupJson(raw: String) = viewModelScope.launch {
        when (val res = repo.importBackupJson(raw)) {
            is AppResult.Success -> emitSnackbar(res.data)
            is AppResult.Error -> emitSnackbar(res.message, isError = true)
        }
    }

    fun sharePortfolioSummary() {
        val s = uiState.value
        val p = s.portfolio
        val summary = buildString {
            appendLine("CSE Tracker Pro — Portfolio Summary (${ColomboTime.nowStamp()} SLT)")
            appendLine("Market value: LKR ${"%.2f".format(p.totalMarketValue)}")
            appendLine("Net unrealized P/L (after fees): ${"%+.2f".format(p.netUnrealizedPnl)} (${"%+.2f".format(p.netUnrealizedPct)}%)")
            appendLine("Realized P/L (after fees): ${"%+.2f".format(p.realizedNet)}")
            appendLine("Fee per leg: ${"%.2f".format(s.settings.feeLegPct)}%")
            appendLine()
            p.holdings.forEach { h ->
                appendLine("• ${h.position.symbol}: ${h.position.qty} @ avg ${"%.2f".format(h.position.avgCost)} | now ${h.livePrice?.let { "%.2f".format(it) } ?: "N/A"} | net ${h.netPnl?.let { "%+.2f".format(it) } ?: "N/A"}")
            }
        }
        viewModelScope.launch { _events.emit(UiEvent.ShareText("Portfolio Summary", summary)) }
    }

    private fun emitSnackbar(msg: String, isError: Boolean = false) {
        viewModelScope.launch { _events.emit(UiEvent.Snackbar(msg, isError)) }
    }

    class Factory(
        private val repo: CseRepository,
        private val appContext: Context
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repo, appContext.applicationContext) as T
        }
    }
}
