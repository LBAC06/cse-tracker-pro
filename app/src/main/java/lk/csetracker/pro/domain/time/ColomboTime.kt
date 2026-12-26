package lk.csetracker.pro.domain.time

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Colombo Stock Exchange (Asia/Colombo, UTC+05:30, no DST) time utilities.
 */
object ColomboTime {
    val ZONE: ZoneId = ZoneId.of("Asia/Colombo")
    const val SESSION_OPEN_MIN = 9 * 60 + 30   // 570 (09:30 SLT)
    const val SESSION_CLOSE_MIN = 14 * 60 + 30 // 870 (14:30 SLT)

    val DISPLAY_DT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    val DISPLAY_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun now(instant: Instant = Instant.now()): ZonedDateTime = instant.atZone(ZONE)

    fun today(instant: Instant = Instant.now()): LocalDate = now(instant).toLocalDate()

    fun nowStamp(instant: Instant = Instant.now()): String = now(instant).format(DISPLAY_DT)

    fun nowTimeStamp(instant: Instant = Instant.now()): String = now(instant).format(DISPLAY_TIME)

    /**
     * Approximate CSE weekday trading window (holidays not modeled).
     */
    fun isMarketOpen(nowSlt: ZonedDateTime = now()): Boolean {
        val weekday = nowSlt.dayOfWeek != DayOfWeek.SATURDAY && nowSlt.dayOfWeek != DayOfWeek.SUNDAY
        val mins = nowSlt.hour * 60 + nowSlt.minute
        return weekday && mins in SESSION_OPEN_MIN until SESSION_CLOSE_MIN
    }

    fun isCloseWindow(nowSlt: ZonedDateTime = now()): Boolean {
        val weekday = nowSlt.dayOfWeek != DayOfWeek.SATURDAY && nowSlt.dayOfWeek != DayOfWeek.SUNDAY
        val mins = nowSlt.hour * 60 + nowSlt.minute
        return weekday && mins in SESSION_CLOSE_MIN until (SESSION_CLOSE_MIN + 3)
    }

    fun quoteStatusLabel(
        nowSlt: ZonedDateTime,
        fetchedSlt: ZonedDateTime?,
        hasError: Boolean
    ): Pair<String, Long?> {
        val ageSec = fetchedSlt?.let {
            maxOf(0L, java.time.Duration.between(it, nowSlt).seconds)
        }
        val opened = isMarketOpen(nowSlt)
        val base = if (opened) {
            if (ageSec != null && ageSec <= 90L && !hasError) "LIVE SNAPSHOT" else "LIVE FEED DELAYED"
        } else {
            val weekday = nowSlt.dayOfWeek != DayOfWeek.SATURDAY && nowSlt.dayOfWeek != DayOfWeek.SUNDAY
            val mins = nowSlt.hour * 60 + nowSlt.minute
            val isAfterCloseToday = weekday &&
                mins >= SESSION_CLOSE_MIN &&
                fetchedSlt != null &&
                fetchedSlt.toLocalDate() == nowSlt.toLocalDate()
            if (isAfterCloseToday) "SESSION ENDED VALUE" else "LAST AVAILABLE SESSION VALUE"
        }
        val full = if (hasError) "$base · LAST SUCCESSFUL SNAPSHOT" else base
        return full to ageSec
    }

    fun parseExchangeDate(value: String): LocalDate? {
        val raw = value.trim()
        if (raw.isEmpty()) return null
        // Numeric epoch seconds or milliseconds
        raw.toDoubleOrNull()?.let { num ->
            if (num.isFinite() && num > 0) {
                val millis = if (num > 1e11) num.toLong() else (num * 1000.0).toLong()
                return Instant.ofEpochMilli(millis).atZone(ZONE).toLocalDate()
            }
        }
        if (raw.length == 10 && raw[4] == '-' && raw[7] == '-') {
            return runCatching { LocalDate.parse(raw) }.getOrNull()
        }
        parseExchangeDateTime(raw)?.let { return it.toLocalDate() }
        return if (raw.length >= 10) {
            runCatching { LocalDate.parse(raw.substring(0, 10)) }.getOrNull()
        } else null
    }

    fun parseExchangeDateTime(raw: String, fallbackDate: LocalDate = today()): ZonedDateTime? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        // Numeric timestamp
        s.toDoubleOrNull()?.let { num ->
            if (num.isFinite() && num > 0) {
                val millis = if (num > 1e11) num.toLong() else (num * 1000.0).toLong()
                return Instant.ofEpochMilli(millis).atZone(ZONE)
            }
        }
        // Time-only HH:mm or HH:mm:ss
        if (Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$").matches(s)) {
            val parts = s.split(":").mapNotNull { it.toIntOrNull() }
            if (parts.size >= 2) {
                return fallbackDate.atTime(parts[0].coerceIn(0, 23), parts[1].coerceIn(0, 59), parts.getOrElse(2) { 0 }.coerceIn(0, 59)).atZone(ZONE)
            }
        }
        // Offset / Z ISO-8601
        runCatching {
            return OffsetDateTime.parse(s.replace(" ", "T")).atZoneSameInstant(ZONE)
        }
        runCatching {
            return Instant.parse(s).atZone(ZONE)
        }
        // Local ISO-8601 assumed to be SLT
        runCatching {
            val normalized = s.replace(" ", "T").let { if (it.length > 19) it.substring(0, 19) else it }
            return LocalDateTime.parse(normalized).atZone(ZONE)
        }
        return null
    }

    fun parseEpochMillis(raw: Long): ZonedDateTime {
        val millis = if (raw > 100_000_000_000L) raw else raw * 1000L
        return Instant.ofEpochMilli(millis).atZone(ZONE)
    }

    fun formatQuoteTime(raw: String?, quoteStatus: String, updatedDisplay: String?): String {
        if (!raw.isNullOrBlank()) {
            val trimmed = raw.trim()
            if (Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$").matches(trimmed)) {
                return "last trade $trimmed"
            }
            parseExchangeDateTime(trimmed)?.let {
                return "last trade ${it.format(DISPLAY_TIME)}"
            }
            return "last trade $trimmed"
        }
        val fetchedNote = if (!updatedDisplay.isNullOrBlank()) " · fetched $updatedDisplay" else " · fetch time unavailable"
        return quoteStatus + fetchedNote
    }
}
