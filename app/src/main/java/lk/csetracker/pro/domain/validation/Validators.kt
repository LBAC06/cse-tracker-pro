package lk.csetracker.pro.domain.validation

import lk.csetracker.pro.domain.model.AlertOp
import lk.csetracker.pro.domain.model.AppSettings
import lk.csetracker.pro.domain.model.TradeSide

object Validators {
    // Prevents path traversal / malformed input; allows standard CSE symbols like JKH.N0000, COMB.X0000, SAMP.R0000
    private val SYMBOL_REGEX = Regex("^[A-Z0-9][A-Z0-9._-]{0,19}$")

    fun normalizeSymbol(raw: String): String = raw.trim().uppercase()

    fun isValidSymbol(raw: String): Boolean {
        val sym = normalizeSymbol(raw)
        return sym.isNotEmpty() && !sym.contains("..") && SYMBOL_REGEX.matches(sym)
    }

    fun validateTrade(
        rawSymbol: String,
        side: TradeSide,
        rawPrice: String,
        rawQty: String,
        heldQty: Int
    ): ValidationResult<ValidatedTrade> {
        val sym = normalizeSymbol(rawSymbol)
        if (!isValidSymbol(sym)) {
            return ValidationResult.Invalid("Enter a valid CSE symbol (e.g. JKH.N0000).")
        }
        val price = rawPrice.trim().toDoubleOrNull()
        if (price == null || !price.isFinite() || price <= 0.0) {
            return ValidationResult.Invalid("Enter a positive finite price.")
        }
        val qty = rawQty.trim().toIntOrNull()
        if (qty == null || qty <= 0) {
            return ValidationResult.Invalid("Enter a positive whole-number quantity.")
        }
        val warning = if (side == TradeSide.SELL && qty > heldQty) {
            "Selling $qty shares, but current recorded holding is $heldQty."
        } else null
        return ValidationResult.Valid(ValidatedTrade(sym, side, price, qty), warning)
    }

    fun validateWatch(
        rawSymbol: String,
        rawCost: String,
        rawTargetPct: String,
        rawStopPct: String,
        rawTargetPrice: String,
        rawStopPrice: String
    ): ValidationResult<ValidatedWatch> {
        val sym = normalizeSymbol(rawSymbol)
        if (!isValidSymbol(sym)) {
            return ValidationResult.Invalid("Enter a valid CSE symbol (e.g. JKH.N0000).")
        }
        val cost = parseOptionalPositive(rawCost)
            ?: if (rawCost.isBlank()) null else return ValidationResult.Invalid("Average cost must be a positive number or blank.")
        val targetPct = parseOptionalPositive(rawTargetPct)
            ?: if (rawTargetPct.isBlank()) null else return ValidationResult.Invalid("Target % must be a positive number or blank.")
        val stopPct = parseOptionalPositive(rawStopPct)
            ?: if (rawStopPct.isBlank()) null else return ValidationResult.Invalid("Stop % must be a positive number or blank.")
        val targetPrice = parseOptionalPositive(rawTargetPrice)
            ?: if (rawTargetPrice.isBlank()) null else return ValidationResult.Invalid("Target price must be positive or blank.")
        val stopPrice = parseOptionalPositive(rawStopPrice)
            ?: if (rawStopPrice.isBlank()) null else return ValidationResult.Invalid("Stop price must be positive or blank.")

        if (targetPct == null && stopPct == null && targetPrice == null && stopPrice == null) {
            return ValidationResult.Invalid("Add at least one target or stop condition.")
        }
        return ValidationResult.Valid(
            ValidatedWatch(sym, cost, targetPct, stopPct, targetPrice, stopPrice)
        )
    }

    fun validatePriceAlert(
        rawSymbol: String,
        op: AlertOp,
        rawValue: String,
        livePrice: Double?,
        knownSymbols: Set<String>
    ): ValidationResult<ValidatedPriceAlert> {
        val sym = normalizeSymbol(rawSymbol)
        if (!isValidSymbol(sym)) {
            return ValidationResult.Invalid("Enter a valid CSE symbol (e.g. JKH.N0000).")
        }
        val value = rawValue.trim().toDoubleOrNull()
        if (value == null || !value.isFinite() || value <= 0.0) {
            return ValidationResult.Invalid("Enter a positive alert price.")
        }
        if (knownSymbols.isNotEmpty() && sym !in knownSymbols) {
            return ValidationResult.Invalid("$sym was not found in CSE quotes. Use the full code, e.g. JKH.N0000.")
        }
        if (livePrice != null && livePrice > 0.0) {
            if (op == AlertOp.ABOVE && livePrice >= value) {
                return ValidationResult.Invalid("$sym is already ${"%.2f".format(livePrice)}. Pick a value above the current price.")
            }
            if (op == AlertOp.BELOW && livePrice <= value) {
                return ValidationResult.Invalid("$sym is already ${"%.2f".format(livePrice)}. Pick a value below the current price.")
            }
        }
        return ValidationResult.Valid(ValidatedPriceAlert(sym, op, value))
    }

    fun sanitizeSettings(settings: AppSettings): AppSettings = settings.copy(
        pollSec = settings.pollSec.coerceIn(15, 3600),
        feeLegPct = settings.feeLegPct.takeIf { it.isFinite() }?.coerceIn(0.0, 5.0) ?: 1.12,
        bgSyncIntervalMin = settings.bgSyncIntervalMin.coerceIn(15, 120),
        minTurnover = settings.minTurnover.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 500_000.0,
        dipThresholdPct = settings.dipThresholdPct.takeIf { it.isFinite() }?.coerceIn(-50.0, -0.1) ?: -2.0,
        surgeThresholdPct = settings.surgeThresholdPct.takeIf { it.isFinite() }?.coerceIn(0.1, 50.0) ?: 2.5,
        trustedSymbols = settings.trustedSymbols.map(::normalizeSymbol).filter(::isValidSymbol).toSet()
    )

    private fun parseOptionalPositive(raw: String): Double? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val v = trimmed.toDoubleOrNull() ?: return null
        return if (v.isFinite() && v > 0.0) v else null
    }
}

sealed interface ValidationResult<out T> {
    data class Valid<T>(val value: T, val warning: String? = null) : ValidationResult<T>
    data class Invalid(val message: String) : ValidationResult<Nothing>
}

data class ValidatedTrade(
    val symbol: String,
    val side: TradeSide,
    val price: Double,
    val qty: Int
)

data class ValidatedWatch(
    val symbol: String,
    val cost: Double?,
    val targetPct: Double?,
    val stopPct: Double?,
    val targetPrice: Double?,
    val stopPrice: Double?
)

data class ValidatedPriceAlert(
    val symbol: String,
    val op: AlertOp,
    val value: Double
)
