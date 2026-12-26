package lk.csetracker.pro.data.transfer

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import lk.csetracker.pro.domain.model.AlertOp
import lk.csetracker.pro.domain.model.AppSettings
import lk.csetracker.pro.domain.model.BlockedStock
import lk.csetracker.pro.domain.model.CsvParseResult
import lk.csetracker.pro.domain.model.DailyClose
import lk.csetracker.pro.domain.model.FeeMode
import lk.csetracker.pro.domain.model.PriceAlert
import lk.csetracker.pro.domain.model.TradeRecord
import lk.csetracker.pro.domain.model.TradeSide
import lk.csetracker.pro.domain.model.WatchItem
import lk.csetracker.pro.domain.time.ColomboTime
import lk.csetracker.pro.domain.validation.Validators
import java.time.LocalDate

@Serializable
data class BackupTradeDto(
    val symbol: String,
    val side: String,
    val price: Double,
    val qty: Int,
    val datetime: String,
    val note: String = ""
)

@Serializable
data class BackupWatchDto(
    val symbol: String,
    val cost: Double? = null,
    val fees: String = "with",
    val target_pct: Double? = null,
    val stop_pct: Double? = null,
    val target_price: Double? = null,
    val stop_price: Double? = null,
    val enabled: Boolean = true
)

@Serializable
data class BackupPriceAlertDto(
    val symbol: String,
    val op: String = "above",
    val value: Double,
    val once: Boolean = true,
    val active: Boolean = true,
    val created: String = "",
    val triggered: String = ""
)

@Serializable
data class BackupBlockedDto(
    val symbol: String,
    val reason: String = ""
)

/**
 * Schema-compatible with cse_v2.py's cse_tracker_data.json so existing Python backups
 * can be imported seamlessly into the native Android app!
 */
@Serializable
data class TrackerBackupDto(
    val version: Int = 2,
    val trades: List<BackupTradeDto> = emptyList(),
    val watch: List<BackupWatchDto> = emptyList(),
    val price_alerts: List<BackupPriceAlertDto> = emptyList(),
    val targets: Map<String, Double> = emptyMap(),
    val dont_ever_try: List<BackupBlockedDto> = emptyList(),
    val rules: List<String> = emptyList(),
    val settings: AppSettings? = null
)

object CsvAndBackupManager {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun exportBackupJson(
        trades: List<TradeRecord>,
        watches: List<WatchItem>,
        priceAlerts: List<PriceAlert>,
        targets: Map<String, Double>,
        blocked: List<BlockedStock>,
        rules: List<String>,
        settings: AppSettings
    ): String {
        val dto = TrackerBackupDto(
            version = 2,
            trades = trades.map {
                BackupTradeDto(it.symbol, it.side.name, it.price, it.qty, it.dateTimeSlt, it.note)
            },
            watch = watches.map {
                BackupWatchDto(
                    symbol = it.symbol,
                    cost = it.manualCost,
                    fees = if (it.feeMode == FeeMode.WITHOUT_FEES) "without" else "with",
                    target_pct = it.targetPct,
                    stop_pct = it.stopPct,
                    target_price = it.targetPrice,
                    stop_price = it.stopPrice,
                    enabled = it.enabled
                )
            },
            price_alerts = priceAlerts.map {
                BackupPriceAlertDto(
                    symbol = it.symbol,
                    op = if (it.op == AlertOp.BELOW) "below" else "above",
                    value = it.value,
                    once = it.once,
                    active = it.active,
                    created = it.createdSlt,
                    triggered = it.triggeredSlt
                )
            },
            targets = targets,
            dont_ever_try = blocked.map { BackupBlockedDto(it.symbol, it.reason) },
            rules = rules,
            settings = settings
        )
        return json.encodeToString(TrackerBackupDto.serializer(), dto)
    }

    fun parseBackupJson(raw: String): TrackerBackupDto =
        json.decodeFromString(TrackerBackupDto.serializer(), raw)

    /** Parse close-only CSV (date,close), skipping headers/bad rows and reporting skipped count. */
    fun parseDailyCloseCsv(raw: String): CsvParseResult {
        val cleaned = raw.removePrefix("\uFEFF")
        val byDate = sortedMapOf<LocalDate, Double>()
        var skipped = 0
        for (line in cleaned.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val cols = trimmed.split(",")
            if (cols.size < 2) {
                skipped++
                continue
            }
            val date = ColomboTime.parseExchangeDate(cols[0].trim().trim('"'))
            val price = cols[1].trim().trim('"').toDoubleOrNull()
            if (date == null || price == null || !price.isFinite() || price <= 0.0) {
                skipped++
                continue
            }
            byDate[date] = price
        }
        return CsvParseResult(
            rows = byDate.map { (d, p) -> DailyClose(d, p) },
            skippedRows = skipped
        )
    }

    fun exportTradesCsv(trades: List<TradeRecord>): String = buildString {
        appendLine("id,symbol,side,price,qty,datetime_slt,note")
        for (t in trades) {
            val safeNote = "\"" + t.note.replace("\"", "\"\"") + "\""
            appendLine("${t.id},${Validators.normalizeSymbol(t.symbol)},${t.side.name},${t.price},${t.qty},${t.dateTimeSlt},$safeNote")
        }
    }
}
