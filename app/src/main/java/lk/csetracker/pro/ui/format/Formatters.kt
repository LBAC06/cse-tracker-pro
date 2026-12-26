package lk.csetracker.pro.ui.format

import java.text.NumberFormat
import java.util.Locale

object Formatters {
    private val num2: NumberFormat
        get() = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }

    private val num0: NumberFormat
        get() = NumberFormat.getNumberInstance(Locale.US).apply {
            maximumFractionDigits = 0
        }

    fun f2(v: Double): String = String.format(Locale.US, "%.2f", v)

    fun f3(v: Double): String = String.format(Locale.US, "%.3f", v)

    fun fmt2(v: Double): String = num2.format(v)

    fun fmt0(v: Double): String = num0.format(v)

    fun fmtLong(v: Long): String = num0.format(v)

    fun signed2(v: Double): String = String.format(Locale.US, "%+.2f", v)

    fun signedMoney(v: Double): String {
        val prefix = if (v >= 0.0) "+" else "-"
        return prefix + num2.format(kotlin.math.abs(v))
    }

    fun signedPct(v: Double): String = String.format(Locale.US, "%+.2f%%", v)

    fun feePctClean(feeLegPct: Double): String =
        String.format(Locale.US, "%.3f", feeLegPct).trimEnd('0').trimEnd('.')

    fun compactTurnover(v: Double): String = when {
        v >= 1_000_000_000.0 -> String.format(Locale.US, "%.2fB", v / 1_000_000_000.0)
        v >= 1_000_000.0 -> String.format(Locale.US, "%.2fM", v / 1_000_000.0)
        v >= 1_000.0 -> String.format(Locale.US, "%.1fK", v / 1_000.0)
        else -> fmt0(v)
    }
}
