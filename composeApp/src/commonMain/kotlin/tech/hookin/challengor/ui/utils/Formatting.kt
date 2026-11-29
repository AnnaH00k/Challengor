package tech.hookin.challengor.ui.utils

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import tech.hookin.challengor.domain.ProgressStatus
import tech.hookin.challengor.domain.TIME_UNIT
import tech.hookin.challengor.model.CatchUpMode
import tech.hookin.challengor.model.MILLIS_PER_MINUTE
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private const val MILLIS_PER_DAY = 86_400_000L

/** "Jan 5" */
fun LocalDate.short(): String = "${MONTHS[month.ordinal]} $day"

/** "Jan 5, 2026" */
fun LocalDate.long(): String = "${short()}, $year"

/** "Mon" */
fun LocalDate.weekdayShort(): String = WEEKDAYS[dayOfWeek.ordinal]

fun LocalDate.Companion.fromEpochMillis(millis: Long): LocalDate =
    fromEpochDays((millis / MILLIS_PER_DAY).toInt())

fun LocalDate.toEpochMillis(): Long = toEpochDays() * MILLIS_PER_DAY

fun formatDate(epochMillis: Long): String = LocalDate.fromEpochMillis(epochMillis).long()

fun Timing.describe(): String = when (this) {
    is Timing.Relative -> "$durationDays ${if (durationDays == 1) "day" else "days"} · starts when you join"
    is Timing.Fixed -> "${startDate.long()} – ${endDate.long()}"
    is Timing.Ongoing -> "Ongoing since ${startDate.long()}"
}

val ScheduleMode.label: String
    get() = when (this) {
        ScheduleMode.DAILY_REPEAT -> "Same tasks every day"
        ScheduleMode.DAY_PLAN -> "Own to-do list per day"
    }

val Visibility.label: String
    get() = when (this) {
        Visibility.PUBLIC -> "Public"
        Visibility.LINK_ONLY -> "Only with link"
    }

val CatchUpMode.label: String
    get() = when (this) {
        CatchUpMode.OFF -> "Off"
        CatchUpMode.NEXT_DAY -> "All on the next day"
        CatchUpMode.NEXT_WEEK -> "Spread over the next week"
        CatchUpMode.REST_OF_CHALLENGE -> "Spread over the rest of the challenge"
    }

val ProgressStatus.label: String
    get() = when (this) {
        ProgressStatus.UPCOMING -> "Upcoming"
        ProgressStatus.ACTIVE -> "In progress"
        ProgressStatus.COMPLETED_SUCCESS -> "Completed"
        ProgressStatus.COMPLETED_PARTIAL -> "Finished"
        ProgressStatus.ABANDONED -> "Left"
    }

fun plural(count: Int, singular: String, pluralForm: String = singular + "s"): String =
    "$count ${if (count == 1) singular else pluralForm}"

/** "100,000" */
fun formatAmount(value: Long): String {
    val digits = kotlin.math.abs(value).toString()
    val grouped = digits.reversed().chunked(3).joinToString(",").reversed()
    return if (value < 0) "-$grouped" else grouped
}

fun formatAmount(value: Int): String = formatAmount(value.toLong())

/** "1,000 words", or "7 h 30 min" for time amounts ([TIME_UNIT], counted in minutes). */
fun formatUnitAmount(value: Long, unit: String): String =
    if (unit == TIME_UNIT) formatDuration(value * MILLIS_PER_MINUTE) else "${formatAmount(value)} $unit"

fun formatUnitAmount(value: Int, unit: String): String = formatUnitAmount(value.toLong(), unit)

/** Minutes in small spaces: "45m", "7.5h". */
fun formatMinutesShort(minutes: Int): String =
    if (minutes < 60) "${minutes}m" else oneDecimal(minutes / 6) + "h"

/** Compact form for small spaces: "950", "1.2k", "15k", "1.5M". */
fun formatAmountShort(value: Int): String = when {
    value < 1_000 -> value.toString()
    value < 10_000 -> oneDecimal(value / 100) + "k"
    value < 1_000_000 -> "${value / 1_000}k"
    else -> oneDecimal(value / 100_000) + "M"
}

/** 12 -> "1.2", 10 -> "1" */
private fun oneDecimal(tenths: Int): String =
    if (tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"

/** "45 min", "1 h 05 min", "12 h" – whole minutes, rounded down. */
fun formatDuration(millis: Long): String {
    val minutes = (millis.coerceAtLeast(0) / 60_000).toInt()
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours == 0 -> "$rest min"
        rest == 0 -> "$hours h"
        else -> "$hours h ${rest.toString().padStart(2, '0')} min"
    }
}

/** A running stopwatch: "04:12", "1:04:12". */
fun formatElapsed(millis: Long): String {
    val seconds = millis.coerceAtLeast(0) / 1000
    val h = seconds / 3600
    val m = (seconds % 3600 / 60).toString().padStart(2, '0')
    val s = (seconds % 60).toString().padStart(2, '0')
    return if (h > 0) "$h:$m:$s" else "$m:$s"
}

/** Local wall-clock time of a moment: "07:05". */
@OptIn(ExperimentalTime::class)
fun formatClockTime(epochMillis: Long): String {
    val time = Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(TimeZone.currentSystemDefault())
    return "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"
}

/** "January" */
fun monthName(month: Int): String = MONTH_NAMES[month - 1]

/** "Jan" */
fun monthShort(month: Int): String = MONTHS[month - 1]

private val MONTH_NAMES = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)
