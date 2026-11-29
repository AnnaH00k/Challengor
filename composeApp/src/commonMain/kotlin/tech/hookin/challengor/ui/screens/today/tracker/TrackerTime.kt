package tech.hookin.challengor.ui.screens.today.tracker

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import tech.hookin.challengor.model.MILLIS_PER_MINUTE
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

// Times of the tracker's entry sheet: wall-clock times typed as "9:05", lengths as "1:30".

private const val MINUTES_PER_HOUR = 60
private const val MAX_DURATION_HOURS = 99

/** The local date and time of a moment. */
@OptIn(ExperimentalTime::class)
fun localDateTimeOf(epochMillis: Long, timeZone: TimeZone = TimeZone.currentSystemDefault()): LocalDateTime =
    Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(timeZone)

@OptIn(ExperimentalTime::class)
fun epochMillisAt(date: LocalDate, time: LocalTime, timeZone: TimeZone = TimeZone.currentSystemDefault()): Long =
    LocalDateTime(date, time).toInstant(timeZone).toEpochMilliseconds()

/** Start and length of an entry from [start] to [end] on [day]; an end before the start is on the next day. */
fun entryTimes(
    day: LocalDate,
    start: LocalTime,
    end: LocalTime,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): Pair<Long, Long> {
    val startedAt = epochMillisAt(day, start, timeZone)
    val endDay = if (end < start) day.plus(1, DateTimeUnit.DAY) else day
    return startedAt to (epochMillisAt(endDay, end, timeZone) - startedAt)
}

/** "9:05", "09:05", "905" or "9" (full hour) as a time of day; `null` if it isn't one. */
fun parseClockTime(text: String): LocalTime? {
    val clean = text.trim()
    val (hours, minutes) = when {
        ':' in clean -> clean.split(':').takeIf { it.size == 2 }?.let { it[0] to it[1] } ?: return null
        clean.length <= 2 -> clean to "0"
        clean.length <= 4 -> clean.dropLast(2) to clean.takeLast(2)
        else -> return null
    }
    val h = hours.toIntOrNull()?.takeIf { hours.all(Char::isDigit) } ?: return null
    val m = minutes.toIntOrNull()?.takeIf { minutes.all(Char::isDigit) } ?: return null
    return if (h in 0..23 && m in 0..59) LocalTime(h, m) else null
}

/** "07:05" */
fun LocalTime.clockText(): String = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"

/** A length typed as "1:30" (hours and minutes) or "90" (minutes), in millis; `null` if it isn't one. */
fun parseDurationText(text: String): Long? {
    val clean = text.trim()
    val minutes = if (':' in clean) {
        val parts = clean.split(':').takeIf { it.size == 2 && it.all { p -> p.isNotEmpty() && p.all(Char::isDigit) } } ?: return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull()?.takeIf { it < MINUTES_PER_HOUR } ?: return null
        if (h > MAX_DURATION_HOURS) return null
        h * MINUTES_PER_HOUR + m
    } else {
        clean.takeIf { it.isNotEmpty() && it.all(Char::isDigit) && it.length <= 4 }?.toInt() ?: return null
    }
    return minutes * MILLIS_PER_MINUTE
}

/** "1:30" for 90 minutes; whole minutes, rounded down. */
fun durationText(millis: Long): String {
    val minutes = millis.coerceAtLeast(0) / MILLIS_PER_MINUTE
    return "${minutes / MINUTES_PER_HOUR}:${(minutes % MINUTES_PER_HOUR).toString().padStart(2, '0')}"
}

/** The tracker's stopwatch, always with hours: "00:04:12". */
fun formatHms(millis: Long): String {
    val seconds = millis.coerceAtLeast(0) / 1000
    fun two(n: Long) = n.toString().padStart(2, '0')
    return "${two(seconds / 3600)}:${two(seconds % 3600 / 60)}:${two(seconds % 60)}"
}
