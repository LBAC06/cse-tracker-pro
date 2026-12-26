package lk.csetracker.pro.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import lk.csetracker.pro.domain.model.AlertLogEntry
import lk.csetracker.pro.domain.model.AlertOp
import lk.csetracker.pro.domain.model.BlockedStock
import lk.csetracker.pro.domain.model.DailyClose
import lk.csetracker.pro.domain.model.FeeMode
import lk.csetracker.pro.domain.model.GuardrailRule
import lk.csetracker.pro.domain.model.MarketQuote
import lk.csetracker.pro.domain.model.PriceAlert
import lk.csetracker.pro.domain.model.TradeRecord
import lk.csetracker.pro.domain.model.TradeSide
import lk.csetracker.pro.domain.model.WatchItem
import java.time.LocalDate

@Entity(tableName = "trades")
data class TradeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val symbol: String,
    val side: String,
    val price: Double,
    val qty: Int,
    val dateTimeSlt: String,
    val note: String = ""
)

fun TradeEntity.toDomain(): TradeRecord = TradeRecord(
    id = id,
    symbol = symbol,
    side = if (side == "SELL") TradeSide.SELL else TradeSide.BUY,
    price = price,
    qty = qty,
    dateTimeSlt = dateTimeSlt,
    note = note
)

fun TradeRecord.toEntity(): TradeEntity = TradeEntity(
    id = id,
    symbol = symbol.trim().uppercase(),
    side = side.name,
    price = price,
    qty = qty,
    dateTimeSlt = dateTimeSlt,
    note = note
)

@Entity(tableName = "watch_items")
data class WatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val symbol: String,
    val manualCost: Double?,
    val feeMode: String,
    val targetPct: Double?,
    val stopPct: Double?,
    val targetPrice: Double?,
    val stopPrice: Double?,
    val enabled: Boolean,
    val stateTarget: Boolean,
    val stateStop: Boolean,
    val stateUp: Boolean,
    val stateDown: Boolean
)

fun WatchEntity.toDomain(): WatchItem = WatchItem(
    id = id,
    symbol = symbol,
    manualCost = manualCost,
    feeMode = if (feeMode == "WITHOUT_FEES") FeeMode.WITHOUT_FEES else FeeMode.WITH_FEES,
    targetPct = targetPct,
    stopPct = stopPct,
    targetPrice = targetPrice,
    stopPrice = stopPrice,
    enabled = enabled,
    stateTarget = stateTarget,
    stateStop = stateStop,
    stateUp = stateUp,
    stateDown = stateDown
)

fun WatchItem.toEntity(): WatchEntity = WatchEntity(
    id = id,
    symbol = symbol.trim().uppercase(),
    manualCost = manualCost,
    feeMode = feeMode.name,
    targetPct = targetPct,
    stopPct = stopPct,
    targetPrice = targetPrice,
    stopPrice = stopPrice,
    enabled = enabled,
    stateTarget = stateTarget,
    stateStop = stateStop,
    stateUp = stateUp,
    stateDown = stateDown
)

@Entity(tableName = "price_alerts")
data class PriceAlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val symbol: String,
    val op: String,
    val value: Double,
    val once: Boolean,
    val active: Boolean,
    val fired: Boolean,
    val createdSlt: String,
    val triggeredSlt: String
)

fun PriceAlertEntity.toDomain(): PriceAlert = PriceAlert(
    id = id,
    symbol = symbol,
    op = if (op == "BELOW") AlertOp.BELOW else AlertOp.ABOVE,
    value = value,
    once = once,
    active = active,
    fired = fired,
    createdSlt = createdSlt,
    triggeredSlt = triggeredSlt
)

fun PriceAlert.toEntity(): PriceAlertEntity = PriceAlertEntity(
    id = id,
    symbol = symbol.trim().uppercase(),
    op = op.name,
    value = value,
    once = once,
    active = active,
    fired = fired,
    createdSlt = createdSlt,
    triggeredSlt = triggeredSlt
)

@Entity(tableName = "alert_logs")
data class AlertLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timeSlt: String,
    val symbol: String,
    val kind: String,
    val text: String
)

fun AlertLogEntity.toDomain(): AlertLogEntry = AlertLogEntry(
    id = id,
    timeSlt = timeSlt,
    symbol = symbol,
    kind = kind,
    text = text
)

@Entity(tableName = "target_prices")
data class TargetPriceEntity(
    @PrimaryKey val symbol: String,
    val targetPrice: Double
)

@Entity(tableName = "blocked_stocks")
data class BlockedStockEntity(
    @PrimaryKey val symbol: String,
    val reason: String
)

fun BlockedStockEntity.toDomain(): BlockedStock = BlockedStock(symbol, reason)

@Entity(tableName = "guardrail_rules")
data class GuardrailRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val text: String
)

fun GuardrailRuleEntity.toDomain(): GuardrailRule = GuardrailRule(id, text)

@Entity(tableName = "quote_cache")
data class QuoteCacheEntity(
    @PrimaryKey val symbol: String,
    val name: String,
    val price: Double,
    val percentageChange: Double,
    val change: Double,
    val previousClose: Double?,
    val high: Double?,
    val low: Double?,
    val turnover: Double,
    val shareVolume: Long,
    val tradeVolume: Long,
    val lastTradedTimeRaw: String?,
    val fetchedAtEpochMs: Long
)

fun QuoteCacheEntity.toDomain(): MarketQuote = MarketQuote(
    symbol = symbol,
    name = name,
    price = price,
    percentageChange = percentageChange,
    change = change,
    previousClose = previousClose,
    high = high,
    low = low,
    turnover = turnover,
    shareVolume = shareVolume,
    tradeVolume = tradeVolume,
    lastTradedTimeRaw = lastTradedTimeRaw
)

fun MarketQuote.toEntity(fetchedAtEpochMs: Long): QuoteCacheEntity = QuoteCacheEntity(
    symbol = symbol.trim().uppercase(),
    name = name,
    price = price,
    percentageChange = percentageChange,
    change = change,
    previousClose = previousClose,
    high = high,
    low = low,
    turnover = turnover,
    shareVolume = shareVolume,
    tradeVolume = tradeVolume,
    lastTradedTimeRaw = lastTradedTimeRaw,
    fetchedAtEpochMs = fetchedAtEpochMs
)

@Entity(tableName = "daily_history_cache", primaryKeys = ["symbol", "dateIso"])
data class DailyHistoryEntity(
    val symbol: String,
    val dateIso: String,
    val closePrice: Double,
    val cachedAtEpochMs: Long
)

fun DailyHistoryEntity.toDomain(): DailyClose = DailyClose(
    date = LocalDate.parse(dateIso),
    close = closePrice
)
