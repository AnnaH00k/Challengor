package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlin.math.roundToLong

// Reads Clockify's "Detailed report" CSV export (Reports → Detailed → Export → Save as CSV).
// Pure parsing, no storage: see TransferRepository.importClockify for what happens with the rows.

/** One time entry from a Clockify export, names as written there (trimmed). */
data class ClockifyEntry(
    val project: String,
    /** Clockify's own task field; empty for most workspaces. */
    val task: String,
    val description: String,
    val date: LocalDate,
    val start: LocalTime,
    val durationMillis: Long,
)

/** What came out of the picked files: the usable entries and what couldn't be used. */
data class ClockifyParse(
    val entries: List<ClockifyEntry>,
    /** Rows that had no usable date, time or duration. */
    val badRows: Int,
    /** Files that aren't Clockify exports at all, with the reason. */
    val badFiles: List<String>,
)

private enum class DateOrder { DAY_FIRST, MONTH_FIRST }

/** Column names of Clockify's English and German exports, lower case. */
private object Columns {
    val project = listOf("project", "projekt")
    val task = listOf("task", "aufgabe")
    val description = listOf("description", "beschreibung")
    val startDate = listOf("start date", "startdatum")
    val startTime = listOf("start time", "startzeit")
    val endDate = listOf("end date", "enddatum")
    val endTime = listOf("end time", "endzeit")
    val durationHms = listOf("duration (h)", "dauer (h)")
    val durationDecimal = listOf("duration (decimal)", "dauer (dezimal)")
}

/**
 * Parses any number of Clockify CSV exports together. The date format (day or month first) is
 * worked out over all files at once, so a month that only has days up to the 12th is still read right.
 */
fun parseClockifyCsv(files: List<String>): ClockifyParse {
    val badFiles = mutableListOf<String>()
    val tables = files.mapIndexedNotNull { index, text ->
        val name = "File ${index + 1}"
        val rows = runCatching { readCsv(text) }.getOrNull()
        val table = rows?.let { ClockifyTable.of(it) }
        when {
            rows == null -> { badFiles += "$name couldn't be read as CSV."; null }
            table == null -> { badFiles += "$name is not a Clockify detailed report (CSV)."; null }
            else -> table
        }
    }
    val order = dateOrderOf(tables.flatMap { it.dateTexts() })
    var badRows = 0
    val entries = tables.flatMap { table ->
        table.rows.mapNotNull { row -> table.entry(row, order).also { if (it == null) badRows++ } }
    }
    return ClockifyParse(entries, badRows, badFiles)
}

private class ClockifyTable(val header: Map<String, Int>, val rows: List<List<String>>) {
    fun cell(row: List<String>, names: List<String>): String =
        names.firstNotNullOfOrNull { header[it] }?.let { row.getOrNull(it) }?.trim().orEmpty()

    fun dateTexts(): List<String> = rows.flatMap { listOf(cell(it, Columns.startDate), cell(it, Columns.endDate)) }

    fun entry(row: List<String>, order: DateOrder): ClockifyEntry? {
        val date = parseDate(cell(row, Columns.startDate), order) ?: return null
        val start = parseTime(cell(row, Columns.startTime)) ?: return null
        val duration = parseHms(cell(row, Columns.durationHms))
            ?: parseDecimalHours(cell(row, Columns.durationDecimal))
            ?: durationFromEnd(row, date, start, order)
            ?: return null
        if (duration < 0) return null
        return ClockifyEntry(
            project = cell(row, Columns.project),
            task = cell(row, Columns.task),
            description = cell(row, Columns.description),
            date = date,
            start = start,
            durationMillis = duration,
        )
    }

    private fun durationFromEnd(row: List<String>, date: LocalDate, start: LocalTime, order: DateOrder): Long? {
        val endDate = parseDate(cell(row, Columns.endDate), order) ?: date
        val end = parseTime(cell(row, Columns.endTime)) ?: return null
        val startSec = date.toEpochDays() * 86_400L + start.toSecondOfDay()
        val endSec = endDate.toEpochDays() * 86_400L + end.toSecondOfDay()
        return (endSec - startSec) * 1000
    }

    companion object {
        /** `null` if the first row isn't a Clockify detailed-report header. */
        fun of(rows: List<List<String>>): ClockifyTable? {
            val headerRow = rows.firstOrNull() ?: return null
            val header = headerRow.withIndex().associate { (i, name) -> name.trim().lowercase() to i }
            fun has(names: List<String>) = names.any { it in header }
            val hasDuration = has(Columns.durationHms) || has(Columns.durationDecimal) || has(Columns.endTime)
            if (!has(Columns.project) || !has(Columns.startDate) || !has(Columns.startTime) || !hasDuration) return null
            return ClockifyTable(header, rows.drop(1).filter { row -> row.any { it.isNotBlank() } })
        }
    }
}

/** Splits CSV text into rows of fields: quoted fields, doubled quotes, line breaks inside quotes, `,` or `;`. */
internal fun readCsv(text: String): List<List<String>> {
    val body = text.removePrefix("﻿")
    val delimiter = delimiterOf(body)
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var i = 0
    while (i < body.length) {
        val c = body[i]
        when {
            quoted && c == '"' && body.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
            c == '"' -> quoted = !quoted
            quoted -> field.append(c)
            c == delimiter -> { row += field.toString(); field.clear() }
            c == '\r' -> Unit
            c == '\n' -> { row += field.toString(); field.clear(); rows += row; row = mutableListOf() }
            else -> field.append(c)
        }
        i++
    }
    require(!quoted) { "Unclosed quote" }
    if (field.isNotEmpty() || row.isNotEmpty()) { row += field.toString(); rows += row }
    return rows
}

/** `;` if the header line has more semicolons than commas outside quotes (e.g. German Excel), else `,`. */
private fun delimiterOf(text: String): Char {
    var quoted = false
    var commas = 0
    var semicolons = 0
    for (c in text) {
        when {
            c == '"' -> quoted = !quoted
            quoted -> Unit
            c == '\n' -> break
            c == ',' -> commas++
            c == ';' -> semicolons++
        }
    }
    return if (semicolons > commas) ';' else ','
}

private val SLASH_DATE = Regex("""^(\d{1,2})/(\d{1,2})/(\d{4})$""")
private val DOT_DATE = Regex("""^(\d{1,2})\.(\d{1,2})\.(\d{4})$""")
private val ISO_DATE = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})$""")

/**
 * Day or month first for `a/b/yyyy` dates: decided by any part over 12. If no date tells, day first,
 * as Clockify writes it in most of the world outside the US.
 */
private fun dateOrderOf(dates: List<String>): DateOrder {
    for (text in dates) {
        val (a, b) = SLASH_DATE.matchEntire(text)?.destructured ?: continue
        if (a.toInt() > 12) return DateOrder.DAY_FIRST
        if (b.toInt() > 12) return DateOrder.MONTH_FIRST
    }
    return DateOrder.DAY_FIRST
}

private fun parseDate(text: String, order: DateOrder): LocalDate? = runCatching {
    SLASH_DATE.matchEntire(text)?.destructured?.let { (a, b, y) ->
        return@runCatching if (order == DateOrder.DAY_FIRST) LocalDate(y.toInt(), b.toInt(), a.toInt())
        else LocalDate(y.toInt(), a.toInt(), b.toInt())
    }
    DOT_DATE.matchEntire(text)?.destructured?.let { (d, m, y) -> return@runCatching LocalDate(y.toInt(), m.toInt(), d.toInt()) }
    ISO_DATE.matchEntire(text)?.destructured?.let { (y, m, d) -> return@runCatching LocalDate(y.toInt(), m.toInt(), d.toInt()) }
    null
}.getOrNull()

private val TIME = Regex("""^(\d{1,2}):(\d{2})(?::(\d{2}))?\s*([AaPp][Mm])?$""")

/** `13:05`, `13:05:09`, `1:05 PM`, `1:05:09 pm`. */
internal fun parseTime(text: String): LocalTime? {
    val match = TIME.matchEntire(text) ?: return null
    var hour = match.groupValues[1].toInt()
    val minute = match.groupValues[2].toInt()
    val second = match.groupValues[3].ifEmpty { "0" }.toInt()
    when (match.groupValues[4].lowercase()) {
        "am" -> if (hour == 12) hour = 0
        "pm" -> if (hour != 12) hour += 12
    }
    return runCatching { LocalTime(hour, minute, second) }.getOrNull()
}

private val HMS = Regex("""^(\d+):(\d{2}):(\d{2})$""")

/** `H:MM:SS` with any number of hours, in millis. */
private fun parseHms(text: String): Long? {
    val (h, m, s) = HMS.matchEntire(text)?.destructured ?: return null
    return ((h.toLong() * 60 + m.toLong()) * 60 + s.toLong()) * 1000
}

/** Decimal hours like `0.80` or `0,80`, in millis (Clockify rounds these, so only a fallback). */
private fun parseDecimalHours(text: String): Long? =
    text.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }?.let { (it * 3_600_000).roundToLong() }

/** The local start of [entry] as date and time, for converting with the device time zone. */
internal val ClockifyEntry.startDateTime: LocalDateTime get() = LocalDateTime(date, start)
