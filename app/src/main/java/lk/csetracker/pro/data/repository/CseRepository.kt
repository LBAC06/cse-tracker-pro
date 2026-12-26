package lk.csetracker.pro.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import lk.csetracker.pro.data.local.AlertLogEntity
import lk.csetracker.pro.data.local.BlockedStockEntity
import lk.csetracker.pro.data.local.CseDatabase
import lk.csetracker.pro.data.local.DailyHistoryEntity
import lk.csetracker.pro.data.local.GuardrailRuleEntity
import lk.csetracker.pro.data.local.TargetPriceEntity
import lk.csetracker.pro.data.local.toDomain
import lk.csetracker.pro.data.local.toEntity
import lk.csetracker.pro.data.notifications.AlertNotifier
import lk.csetracker.pro.data.preferences.SettingsRepository
import lk.csetracker.pro.data.remote.CseApiClient
import lk.csetracker.pro.data.transfer.CsvAndBackupManager
import lk.csetracker.pro.domain.analysis.MarketAnalyzer
import lk.csetracker.pro.domain.math.TechnicalIndicators
import lk.csetracker.pro.domain.model.AlertLogEntry
import lk.csetracker.pro.domain.model.AlertOp
import lk.csetracker.pro.domain.model.AppResult
import lk.csetracker.pro.domain.model.AppSettings
import lk.csetracker.pro.domain.model.BlockedStock
import lk.csetracker.pro.domain.model.CompanyInfo
import lk.csetracker.pro.domain.model.DailyClose
import lk.csetracker.pro.domain.model.FeeMode
import lk.csetracker.pro.domain.model.GuardrailRule
import lk.csetracker.pro.domain.model.IntradayAnalysis
import lk.csetracker.pro.domain.model.IntradayStatus
import lk.csetracker.pro.domain.model.MarketQuote
import lk.csetracker.pro.domain.model.PredictionResult
import lk.csetracker.pro.domain.model.PriceAlert
import lk.csetracker.pro.domain.model.TradeRecord
import lk.csetracker.pro.domain.model.TradeSide
import lk.csetracker.pro.domain.model.WatchItem
import lk.csetracker.pro.domain.portfolio.PortfolioCalculator
import lk.csetracker.pro.domain.time.ColomboTime
import lk.csetracker.pro.domain.validation.Validators
import java.time.Instant

class CseRepository(
    private val db: CseDatabase,
    private val api: CseApiClient,
    private val settingsRepo: SettingsRepository,
    private val notifier: AlertNotifier
) {
    private val predictionMutex = Mutex()
    private val predictionCache = LinkedHashMap<String, PredictionResult>(16, 0.75f, true)
    private val maxPredCacheEntries = 20
    private val predTtlMs = 5L * 60L * 1000L // 5 min
    private val historyTtlMs = 12L * 60L * 60L * 1000L // 12 hours

    private val _lastFetchError = MutableStateFlow<String?>(null)
    val lastFetchError: StateFlow<String?> = _lastFetchError.asStateFlow()

    val tradesFlow: Flow<List<TradeRecord>> = db.tradeDao().observeAll().map { it.map { e -> e.toDomain() } }
    val watchesFlow: Flow<List<WatchItem>> = db.watchDao().observeAll().map { it.map { e -> e.toDomain() } }
    val priceAlertsFlow: Flow<List<PriceAlert>> = db.priceAlertDao().observeAll().map { it.map { e -> e.toDomain() } }
    val alertLogsFlow: Flow<List<AlertLogEntry>> = db.alertLogDao().observeRecent().map { it.map { e -> e.toDomain() } }
    val targetsFlow: Flow<Map<String, Double>> = db.targetPriceDao().observeAll().map { list ->
        list.associate { it.symbol to it.targetPrice }
    }
    val blockedFlow: Flow<List<BlockedStock>> = db.guardrailDao().observeBlocked().map { it.map { e -> e.toDomain() } }
    val rulesFlow: Flow<List<GuardrailRule>> = db.guardrailDao().observeRules().map { it.map { e -> e.toDomain() } }
    val quotesFlow: Flow<List<MarketQuote>> = db.quoteCacheDao().observeAll().map { it.map { e -> e.toDomain() } }
    val latestFetchTimeMsFlow: Flow<Long?> = db.quoteCacheDao().observeLatestFetchTime()
    val settingsFlow: Flow<AppSettings> = settingsRepo.settingsFlow

    suspend fun refreshQuotesAndEvaluateAlerts(postNotifications: Boolean = true): AppResult<Int> {
        return when (val res = api.fetchTradeSummary()) {
            is AppResult.Error -> {
                _lastFetchError.value = res.message
                res
            }
            is AppResult.Success -> {
                val nowInstant = Instant.now()
                val nowMs = nowInstant.toEpochMilli()
                val nowSlt = ColomboTime.now(nowInstant)
                val quotes = res.data
                db.quoteCacheDao().replaceSnapshot(quotes.map { it.toEntity(nowMs) })
                _lastFetchError.value = null

                if (nowSlt.dayOfWeek.value <= 5 && (nowSlt.hour * 60 + nowSlt.minute) >= ColomboTime.SESSION_CLOSE_MIN) {
                    settingsRepo.setClosedSessionDate(nowSlt.toLocalDate().toString())
                }

                // Evaluate alerts on Dispatchers.Default, write only changed rows
                val newLogs = evaluateAlertsNow(quotes.associateBy { it.symbol }, postNotifications)
                AppResult.Success(newLogs.size)
            }
        }
    }

    private suspend fun evaluateAlertsNow(
        quoteMap: Map<String, MarketQuote>,
        postNotifications: Boolean
    ): List<AlertLogEntry> {
        val settings = settingsRepo.getSettings()
        val feeLeg = settings.feeLegFraction
        val trades = db.tradeDao().getAllAsc().map { it.toDomain() }
        val watches = db.watchDao().getAll().map { it.toDomain() }
        val priceAlerts = db.priceAlertDao().getAll().map { it.toDomain() }

        val eval = withContext(Dispatchers.Default) {
            val positions = PortfolioCalculator.computePositions(trades, feeLeg)
            PortfolioCalculator.evaluateAlerts(
                watches = watches,
                priceAlerts = priceAlerts,
                positions = positions,
                quotes = quoteMap,
                feeLeg = feeLeg
            )
        }

        if (eval.updatedWatches.isNotEmpty() || eval.updatedPriceAlerts.isNotEmpty() || eval.newLogs.isNotEmpty()) {
            db.withTransaction {
                if (eval.updatedWatches.isNotEmpty()) {
                    db.watchDao().updateAll(eval.updatedWatches.map { it.toEntity() })
                }
                if (eval.updatedPriceAlerts.isNotEmpty()) {
                    db.priceAlertDao().updateAll(eval.updatedPriceAlerts.map { it.toEntity() })
                }
                if (eval.newLogs.isNotEmpty()) {
                    db.alertLogDao().insertAll(eval.newLogs.map {
                        AlertLogEntity(timeSlt = it.timeSlt, symbol = it.symbol, kind = it.kind, text = it.text)
                    })
                    db.alertLogDao().pruneOld()
                }
            }
        }

        if (postNotifications && settings.notifyEnabled && eval.newLogs.isNotEmpty()) {
            eval.newLogs.forEach { log ->
                notifier.postAlert("CSE alert: ${log.symbol}", log.text)
            }
        }
        return eval.newLogs
    }

    suspend fun addTrade(trade: TradeRecord): Long = db.tradeDao().insert(trade.toEntity())
    suspend fun deleteTrade(id: Long) = db.tradeDao().deleteById(id)
    suspend fun deleteTrades(ids: List<Long>) = db.tradeDao().deleteByIds(ids)

    suspend fun setTargetPrice(symbol: String, price: Double?) {
        val sym = Validators.normalizeSymbol(symbol)
        if (!Validators.isValidSymbol(sym)) return
        if (price == null || !price.isFinite() || price <= 0.0) {
            db.targetPriceDao().delete(sym)
        } else {
            db.targetPriceDao().upsert(TargetPriceEntity(sym, price))
        }
    }

    suspend fun addWatch(item: WatchItem): Long = db.watchDao().insert(item.toEntity())
    suspend fun toggleWatch(id: Long, currentlyEnabled: Boolean) =
        db.watchDao().setEnabledAndReset(id, !currentlyEnabled)
    suspend fun deleteWatch(id: Long) = db.watchDao().deleteById(id)

    suspend fun addPriceAlert(alert: PriceAlert): Long = db.priceAlertDao().insert(alert.toEntity())
    suspend fun togglePriceAlert(alert: PriceAlert) {
        val nextActive = !alert.active
        db.priceAlertDao().setState(
            id = alert.id,
            active = nextActive,
            fired = if (nextActive) false else alert.fired,
            triggeredSlt = if (nextActive) "" else alert.triggeredSlt
        )
    }
    suspend fun deletePriceAlert(id: Long) = db.priceAlertDao().deleteById(id)
    suspend fun clearAlertLogs() = db.alertLogDao().clearAll()

    suspend fun addBlocked(symbol: String, reason: String) {
        val sym = Validators.normalizeSymbol(symbol)
        if (!Validators.isValidSymbol(sym)) return
        db.guardrailDao().upsertBlocked(
            BlockedStockEntity(sym, reason.trim().ifEmpty { "Personal rule / avoid" })
        )
    }
    suspend fun removeBlocked(symbol: String) = db.guardrailDao().deleteBlocked(symbol)

    suspend fun addRule(text: String) {
        val trimmed = text.trim()
        if (trimmed.isNotEmpty()) db.guardrailDao().insertRule(GuardrailRuleEntity(text = trimmed))
    }
    suspend fun removeRule(id: Long) = db.guardrailDao().deleteRule(id)

    suspend fun updateSettings(settings: AppSettings, feeChanged: Boolean = false) {
        settingsRepo.updateSettings(settings)
        // Only reset watch alert states when fee setting actually changes (avoids spurious re-fires)
        if (feeChanged) {
            db.watchDao().resetAllStates()
        }
    }

    suspend fun clearPredictorCache() {
        predictionMutex.withLock {
            predictionCache.clear()
        }
        db.dailyHistoryDao().clearAll()
    }

    /**
     * Thread-safe multi-timeframe prediction using cached 12h daily history + live period=1 ticks.
     */
    suspend fun predictSymbol(rawSymbol: String, forceRefresh: Boolean = false): AppResult<PredictionResult> {
        val sym = Validators.normalizeSymbol(rawSymbol)
        if (!Validators.isValidSymbol(sym)) {
            return AppResult.Error("Invalid symbol format. Use full CSE code e.g. JKH.N0000.")
        }

        if (!forceRefresh) {
            predictionMutex.withLock {
                val cached = predictionCache[sym]
                if (cached != null && System.currentTimeMillis() - cached.fetchedAtEpochMs < predTtlMs) {
                    return AppResult.Success(cached)
                }
            }
        }

        val info: CompanyInfo? = when (val infoRes = api.fetchCompanyInfo(sym)) {
            is AppResult.Success -> infoRes.data
            is AppResult.Error -> null
        }

        // Intraday ticks (period=1) -> 15m and 1h OHLCV bars
        val (intraday15m, intraday1h) = try {
            val stockId = info?.stockId
            if (stockId.isNullOrBlank()) {
                IntradayAnalysis(IntradayStatus.UNAVAILABLE, "15m", 0, message = "Company stock ID unavailable from CSE.") to
                    IntradayAnalysis(IntradayStatus.UNAVAILABLE, "1h", 0, message = "Company stock ID unavailable from CSE.")
            } else {
                when (val ticksRes = api.fetchIntradayTicks(stockId)) {
                    is AppResult.Error -> {
                        val msg = ticksRes.message
                        IntradayAnalysis(IntradayStatus.ERROR, "15m", 0, message = msg) to
                            IntradayAnalysis(IntradayStatus.ERROR, "1h", 0, message = msg)
                    }
                    is AppResult.Success -> withContext(Dispatchers.Default) {
                        val nowSlt = ColomboTime.now()
                        val b15 = MarketAnalyzer.aggregateIntradayBars(ticksRes.data, 15, nowSlt)
                        val b1h = MarketAnalyzer.aggregateIntradayBars(ticksRes.data, 60, nowSlt)
                        MarketAnalyzer.analyzeIntraday(b15, "15m") to
                            MarketAnalyzer.analyzeIntraday(b1h, "1h")
                    }
                }
            }
        } catch (e: Exception) {
            val msg = e.message ?: "Intraday aggregation error"
            IntradayAnalysis(IntradayStatus.ERROR, "15m", 0, message = msg) to
                IntradayAnalysis(IntradayStatus.ERROR, "1h", 0, message = msg)
        }

        // Daily history with 12-hour Room cache
        var closes = db.dailyHistoryDao().getForSymbol(sym).map { it.toDomain() }
        val cachedAt = db.dailyHistoryDao().getCachedAt(sym) ?: 0L
        val isStale = (System.currentTimeMillis() - cachedAt) > historyTtlMs
        if (forceRefresh || isStale || closes.size < 60) {
            when (val freshRes = api.fetchDailyHistory(sym, info?.stockId, "5")) {
                is AppResult.Success -> {
                    closes = freshRes.data
                    val stamp = System.currentTimeMillis()
                    db.dailyHistoryDao().replaceForSymbol(
                        sym,
                        closes.map { DailyHistoryEntity(sym, it.date.toString(), it.close, stamp) }
                    )
                }
                is AppResult.Error -> {
                    if (closes.size < 60) {
                        return AppResult.Error("Not enough history for $sym. ${freshRes.message}")
                    }
                }
            }
        }

        if (closes.size < 60) {
            return AppResult.Error("Need at least 60 daily closes for $sym (received ${closes.size}).")
        }

        val liveQuote = db.quoteCacheDao().getAll()
            .firstOrNull { it.symbol.equals(sym, ignoreCase = true) }
        val result = buildPredictionResult(
            symbol = sym,
            closes = closes,
            info = info,
            liveQuotePrice = liveQuote?.price ?: info?.lastTradedPrice,
            quoteTimeRaw = liveQuote?.lastTradedTimeRaw ?: info?.lastTradedTimeRaw,
            intraday15m = intraday15m,
            intraday1h = intraday1h,
            sourceLabel = "CSE Live"
        )

        predictionMutex.withLock {
            predictionCache[sym] = result
            while (predictionCache.size > maxPredCacheEntries) {
                val eldest = predictionCache.entries.firstOrNull()?.key ?: break
                predictionCache.remove(eldest)
            }
        }
        return AppResult.Success(result)
    }

    suspend fun analyzeCustomHistory(
        symbol: String,
        closes: List<DailyClose>,
        sourceLabel: String
    ): AppResult<PredictionResult> {
        if (closes.size < 60) {
            return AppResult.Error("Need at least 60 valid daily closes; received ${closes.size}.")
        }
        val sym = Validators.normalizeSymbol(symbol).ifBlank { "DEMO" }
        val unavailable15 = IntradayAnalysis(IntradayStatus.UNAVAILABLE, "15m", 0, message = "Intraday ticks unavailable in $sourceLabel mode.")
        val unavailable1h = IntradayAnalysis(IntradayStatus.UNAVAILABLE, "1h", 0, message = "Intraday ticks unavailable in $sourceLabel mode.")
        val result = buildPredictionResult(
            symbol = sym,
            closes = closes,
            info = null,
            liveQuotePrice = null,
            quoteTimeRaw = null,
            intraday15m = unavailable15,
            intraday1h = unavailable1h,
            sourceLabel = sourceLabel
        )
        return AppResult.Success(result)
    }

    suspend fun analyzeDemo(symbol: String = "DEMO.N0000"): AppResult<PredictionResult> {
        val closes = withContext(Dispatchers.Default) {
            TechnicalIndicators.demoHistory(n = 500, seed = 7L, endDate = ColomboTime.today())
        }
        return analyzeCustomHistory(symbol, closes, "Synthetic Demo")
    }

    private suspend fun buildPredictionResult(
        symbol: String,
        closes: List<DailyClose>,
        info: CompanyInfo?,
        liveQuotePrice: Double?,
        quoteTimeRaw: String?,
        intraday15m: IntradayAnalysis,
        intraday1h: IntradayAnalysis,
        sourceLabel: String
    ): PredictionResult = withContext(Dispatchers.Default) {
        val daily = MarketAnalyzer.analyzeDaily(closes.map { it.close }, horizon = 5)
        val alignment = MarketAnalyzer.computeAlignment(daily.trend, intraday1h, intraday15m)
        val quality = MarketAnalyzer.evaluateDataQuality(closes)
        val feedJson = MarketAnalyzer.buildAiFeedJson(symbol, closes, daily, info)
        val prompt = MarketAnalyzer.buildAiPrompt(feedJson, alignment, intraday15m, intraday1h)
        PredictionResult(
            symbol = symbol,
            lastBarDate = closes.last().date,
            closes = closes,
            liveQuote = liveQuotePrice,
            quoteTimeRaw = quoteTimeRaw,
            daily = daily,
            intraday15m = intraday15m,
            intraday1h = intraday1h,
            alignment = alignment,
            dataQuality = quality,
            aiFeedJson = feedJson,
            aiPrompt = prompt,
            sourceLabel = sourceLabel
        )
    }

    suspend fun exportBackupJson(): String {
        return CsvAndBackupManager.exportBackupJson(
            trades = db.tradeDao().getAllAsc().map { it.toDomain() },
            watches = db.watchDao().getAll().map { it.toDomain() },
            priceAlerts = db.priceAlertDao().getAll().map { it.toDomain() },
            targets = db.targetPriceDao().getAll().associate { it.symbol to it.targetPrice },
            blocked = db.guardrailDao().getBlocked().map { it.toDomain() },
            rules = db.guardrailDao().getRules().map { it.text },
            settings = settingsRepo.getSettings()
        )
    }

    suspend fun importBackupJson(rawJson: String): AppResult<String> {
        return try {
            val dto = CsvAndBackupManager.parseBackupJson(rawJson)
            db.withTransaction {
                db.tradeDao().clearAll()
                db.tradeDao().insertAll(dto.trades.mapNotNull { t ->
                    val sym = Validators.normalizeSymbol(t.symbol)
                    if (!Validators.isValidSymbol(sym) || t.price <= 0 || t.qty <= 0) return@mapNotNull null
                    TradeRecord(
                        symbol = sym,
                        side = if (t.side.equals("SELL", ignoreCase = true)) TradeSide.SELL else TradeSide.BUY,
                        price = t.price,
                        qty = t.qty,
                        dateTimeSlt = t.datetime.ifBlank { ColomboTime.nowStamp() },
                        note = t.note
                    ).toEntity()
                })

                db.watchDao().clearAll()
                db.watchDao().insertAll(dto.watch.mapNotNull { w ->
                    val sym = Validators.normalizeSymbol(w.symbol)
                    if (!Validators.isValidSymbol(sym)) return@mapNotNull null
                    WatchItem(
                        symbol = sym,
                        manualCost = w.cost,
                        feeMode = if (w.fees.equals("without", ignoreCase = true)) FeeMode.WITHOUT_FEES else FeeMode.WITH_FEES,
                        targetPct = w.target_pct,
                        stopPct = w.stop_pct,
                        targetPrice = w.target_price,
                        stopPrice = w.stop_price,
                        enabled = w.enabled
                    ).toEntity()
                })

                db.priceAlertDao().clearAll()
                db.priceAlertDao().insertAll(dto.price_alerts.mapNotNull { a ->
                    val sym = Validators.normalizeSymbol(a.symbol)
                    if (!Validators.isValidSymbol(sym) || a.value <= 0) return@mapNotNull null
                    PriceAlert(
                        symbol = sym,
                        op = if (a.op.equals("below", ignoreCase = true)) AlertOp.BELOW else AlertOp.ABOVE,
                        value = a.value,
                        once = a.once,
                        active = a.active,
                        createdSlt = a.created,
                        triggeredSlt = a.triggered
                    ).toEntity()
                })

                db.targetPriceDao().clearAll()
                db.targetPriceDao().upsertAll(dto.targets.mapNotNull { (k, v) ->
                    val sym = Validators.normalizeSymbol(k)
                    if (!Validators.isValidSymbol(sym) || v <= 0) null else TargetPriceEntity(sym, v)
                })

                if (dto.dont_ever_try.isNotEmpty()) {
                    db.guardrailDao().clearBlocked()
                    db.guardrailDao().upsertAllBlocked(dto.dont_ever_try.mapNotNull { b ->
                        val sym = Validators.normalizeSymbol(b.symbol)
                        if (!Validators.isValidSymbol(sym)) null else BlockedStockEntity(sym, b.reason.ifBlank { "Personal rule / avoid" })
                    })
                }

                if (dto.rules.isNotEmpty()) {
                    db.guardrailDao().clearRules()
                    db.guardrailDao().insertAllRules(dto.rules.filter { it.isNotBlank() }.map { GuardrailRuleEntity(text = it) })
                }
            }
            dto.settings?.let { settingsRepo.updateSettings(it) }
            AppResult.Success("Imported ${dto.trades.size} trades, ${dto.watch.size} watches, ${dto.price_alerts.size} alerts.")
        } catch (e: Exception) {
            AppResult.Error("Backup import failed: ${e.message}")
        }
    }

    suspend fun exportTradesCsv(): String =
        CsvAndBackupManager.exportTradesCsv(db.tradeDao().getAllAsc().map { it.toDomain() })

    fun sendTestNotification(): Boolean =
        notifier.postAlert("CSE Tracker Pro", "Test notification — alerts are working.")
}
