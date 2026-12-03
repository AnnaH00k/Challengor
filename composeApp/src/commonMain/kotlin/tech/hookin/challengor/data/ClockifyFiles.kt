package tech.hookin.challengor.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import tech.hookin.challengor.data.pdf.pdfTextItems
import kotlin.math.roundToLong

// Reads Clockify's "Detailed report" exports, as PDF or CSV (Reports → Detailed → Export).
// Pure parsing, no storage: see ClockifyImporter for what happens with the entries.

/** One time entry from a Clockify export, names as written there (trimmed). */
data class ClockifyEntry(
    val project: String,
    /** Clockify's own task; empty if the entry has none. In PDFs it follows the project after " - ". */
    val task: String,
    val description: String,
    val date: LocalDate,
    val start: LocalTime,
    val durationMillis: Long,
    /** Clockify's "Billable" yes/no; `null` if the export doesn't say (PDFs). */
    val billable: Boolean? = null,
    /** Clockify's hourly "Billable rate" in cents; `null` if the export doesn't have one. */
    val rateCents: Long? = null,
)

/** What came out of the picked files: the usable entries and what couldn't be used. */
data class ClockifyParse(
    val entries: List<ClockifyEntry>,
    /** Rows that had no usable date, time or duration. */
    val badRows: Int,
    /** Files that aren't Clockify exports at all, with the reason. */
    val badFiles: List<String>,
)

/** One entry as text, the same for both formats, before dates and times are read. */
internal data class ClockifyRawRow(
    val project: String,
    val task: String = "",
    val description: String,
    val startDate: String,
    val startTime: String,
    val endDate: String = "",
    val endTime: String = "",
    /** Days the entry ran past its start date ("+1" in the PDF), if known. */
    val endDayOffset: Int = 0,
    val durationHms: String = "",
    val durationDecimal: String = "",
    val billable: String = "",
    val rate: String = "",
)

private enum class DateOrder { DAY_FIRST, MONTH_FIRST }

/**
 * Parses any number of Clockify exports together; each file may be a PDF or a CSV. The date format
 * (day or month first) is worked out over all files at once, so a month that only has days up to the
 * 12th is still read right.
 */
fun parseClockifyFiles(files: List<ByteArray>): ClockifyParse {
    val badFiles = mutableListOf<String>()
    val rows = files.flatMapIndexed { index, bytes ->
        val name = "File ${index + 1}"
        val isPdf = bytes.size >= 5 && bytes.decodeToString(0, 5) == "%PDF-"
        val rows = if (isPdf) {
            runCatching { clockifyPdfRows(bytes) }.getOrElse { null }
        } else {
            runCatching { readCsv(bytes.decodeToString()) }.getOrNull()?.let { clockifyCsvRows(it) }
        }
        if (rows == null) badFiles += "$name is not a Clockify detailed report (PDF or CSV)."
        rows.orEmpty()
    }
    val order = dateOrderOf(rows.flatMap { listOf(it.startDate, it.endDate) })
    var badRows = 0
    val entries = rows.mapNotNull { row -> row.toEntry(order).also { if (it == null) badRows++ } }
    return ClockifyParse(entries, badRows, badFiles)
}

/** CSV exports only, as text. */
fun parseClockifyCsv(files: List<String>): ClockifyParse = parseClockifyFiles(files.map { it.encodeToByteArray() })

private fun ClockifyRawRow.toEntry(order: DateOrder): ClockifyEntry? {
    val date = parseDate(startDate, order) ?: return null
    val start = parseTime(startTime) ?: return null
    val duration = parseHms(durationHms)
        ?: parseDecimalHours(durationDecimal)
        ?: durationFromEnd(date, start, order)
        ?: return null
    if (duration < 0) return null
    return ClockifyEntry(
        project.trim(), task.trim(), description.trim(), date, start, duration,
        billable = parseYesNo(billable),
        rateCents = parseRateCents(rate),
    )
}

/** "Yes"/"No" in English or German exports; `null` if empty or anything else. */
private fun parseYesNo(text: String): Boolean? = when (text.trim().lowercase()) {
    "yes", "ja", "true" -> true
    "no", "nein", "false" -> false
    else -> null
}

/**
 * An hourly rate like "17.00", "17,00", "1,234.50" or "1.234,50" in cents; `null` if empty, zero or
 * unreadable. The last `.` or `,` followed by one or two digits is the decimal point.
 */
internal fun parseRateCents(text: String): Long? {
    val clean = text.filter { it.isDigit() || it == '.' || it == ',' }
    if (clean.none { it.isDigit() }) return null
    val point = clean.indexOfLast { it == '.' || it == ',' }
    val decimals = if (point >= 0) clean.length - point - 1 else 0
    val (whole, fraction) = if (point >= 0 && decimals in 1..2) {
        clean.substring(0, point) to clean.substring(point + 1).padEnd(2, '0')
    } else {
        clean to "00"
    }
    val digits = whole.filter { it.isDigit() }.ifEmpty { "0" }
    if (digits.length > 9) return null
    return (digits.toLong() * 100 + fraction.toLong()).takeIf { it > 0 }
}

private fun ClockifyRawRow.durationFromEnd(date: LocalDate, start: LocalTime, order: DateOrder): Long? {
    val end = parseTime(endTime) ?: return null
    val endDay = parseDate(endDate, order) ?: date.plus(endDayOffset, DateTimeUnit.DAY)
    val startSec = date.toEpochDays() * 86_400L + start.toSecondOfDay()
    val endSec = endDay.toEpochDays() * 86_400L + end.toSecondOfDay()
    return (endSec - startSec) * 1000
}

// ---- CSV -----------------------------------------------------------------------------------------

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
    val billable = listOf("billable", "abrechenbar")
    /** The rate column carries the currency, e.g. "Billable Rate (EUR)", so it's found by how it starts. */
    val ratePrefixes = listOf("billable rate", "abrechenbarer stundensatz", "abrechenbarer satz", "stundensatz", "abrechnungssatz")
}

/** The rows of a CSV export, or `null` if its first row isn't a Clockify detailed-report header. */
private fun clockifyCsvRows(rows: List<List<String>>): List<ClockifyRawRow>? {
    val headerRow = rows.firstOrNull() ?: return null
    val header = headerRow.withIndex().associate { (i, name) -> name.trim().lowercase() to i }
    fun has(names: List<String>) = names.any { it in header }
    val hasDuration = has(Columns.durationHms) || has(Columns.durationDecimal) || has(Columns.endTime)
    if (!has(Columns.project) || !has(Columns.startDate) || !has(Columns.startTime) || !hasDuration) return null
    val rateColumn = header.entries.firstOrNull { (name, _) -> Columns.ratePrefixes.any { name.startsWith(it) } }?.value
    return rows.drop(1).filter { row -> row.any { it.isNotBlank() } }.map { row ->
        fun cell(names: List<String>) = names.firstNotNullOfOrNull { header[it] }?.let { row.getOrNull(it) }?.trim().orEmpty()
        ClockifyRawRow(
            project = cell(Columns.project),
            task = cell(Columns.task),
            description = cell(Columns.description),
            startDate = cell(Columns.startDate),
            startTime = cell(Columns.startTime),
            endDate = cell(Columns.endDate),
            endTime = cell(Columns.endTime),
            durationHms = cell(Columns.durationHms),
            durationDecimal = cell(Columns.durationDecimal),
            billable = cell(Columns.billable),
            rate = rateColumn?.let { row.getOrNull(it) }?.trim().orEmpty(),
        )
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

// ---- PDF -----------------------------------------------------------------------------------------

private val PDF_DATE = Regex("""^\d{1,4}[./-]\d{1,2}[./-]\d{1,4}$""")
private val PDF_HMS = Regex("""^\d+:\d{2}:\d{2}$""")
private val PDF_DECIMAL = Regex("""^\d+[.,]\d+$""")
private val CLOCK = """\d{1,2}:\d{2}(?::\d{2})?(?:\s*[AaPp][Mm])?"""
private val PDF_TIME_RANGE = Regex("""^($CLOCK)\s*-\s*($CLOCK)(?:\s*\+(\d+))?$""")
private val PDF_DAYS_LATER = Regex("""^\+(\d+)$""")
private const val WITHOUT_DESCRIPTION = "(Without Description)"

/**
 * The entries of a Clockify detailed report PDF, `null` if the PDF isn't one.
 *
 * Each entry is a table row: the date in the first column; the description (possibly over several lines)
 * with "Project" or "Project - Task" on the last line in the second; duration with "start - end" (and "+1" when it ran
 * past midnight) in the third; the user in the last. Rows are told apart by their date, so a row that
 * continues on the next page stays whole.
 */
internal fun clockifyPdfRows(bytes: ByteArray): List<ClockifyRawRow>? {
    val items = pdfTextItems(bytes)
        .filterNot { "Created with Clockify" in it.text }
        .map { it.copy(text = it.text.trim()) }
        .filter { it.text.isNotEmpty() }
    // Reading order: page by page, top to bottom, left to right (items on one line may differ by a point).
    val sorted = items.groupBy { it.page }.entries.sortedBy { it.key }.flatMap { (_, page) ->
        page.sortedWith { a, b -> if (kotlin.math.abs(a.y - b.y) > 1.5) b.y.compareTo(a.y) else a.x.compareTo(b.x) }
    }
    val dateColumn = sorted.filter { PDF_DATE.matches(it.text) }.minOfOrNull { it.x }
    if (dateColumn == null) {
        // An empty month still is a Clockify report, just without entries.
        return if (items.any { it.text == "Detailed report" || it.text.startsWith("Total:") }) emptyList() else null
    }

    val groups = mutableListOf<MutableList<tech.hookin.challengor.data.pdf.PdfTextItem>>()
    for (item in sorted) {
        val isAnchor = item.x <= dateColumn + 5 && PDF_DATE.matches(item.text)
        if (isAnchor) groups += mutableListOf(item) else groups.lastOrNull()?.add(item)
    }
    return groups.map { group -> pdfRow(group) }
}

private fun pdfRow(group: List<tech.hookin.challengor.data.pdf.PdfTextItem>): ClockifyRawRow {
    val anchor = group.first()
    val rest = group.drop(1)
    val range = rest.firstOrNull { PDF_TIME_RANGE.matches(it.text) }
    // The duration column starts where the times are; without times the row can't be read anyway.
    val durationColumn = range?.x ?: Double.MAX_VALUE
    val right = rest.filter { it.x >= durationColumn - 1 }
    val middle = rest.filter { it.x > anchor.x + 5 && it.x < durationColumn - 1 }.map { it.text }
    val rangeMatch = range?.let { PDF_TIME_RANGE.matchEntire(it.text) }
    val daysLater = rangeMatch?.groupValues?.get(3)?.toIntOrNull()
        ?: right.firstNotNullOfOrNull { PDF_DAYS_LATER.matchEntire(it.text)?.groupValues?.get(1)?.toIntOrNull() }
        ?: 0
    val description = middle.dropLast(1).joinToString(" ").takeUnless { it == WITHOUT_DESCRIPTION }.orEmpty()
    val (project, task) = splitClockifyProject(middle.lastOrNull().orEmpty())
    return ClockifyRawRow(
        project = project,
        task = task,
        description = description,
        startDate = anchor.text,
        startTime = rangeMatch?.groupValues?.get(1).orEmpty(),
        endTime = rangeMatch?.groupValues?.get(2).orEmpty(),
        endDayOffset = daysLater,
        durationHms = right.firstOrNull { PDF_HMS.matches(it.text) }?.text.orEmpty(),
        durationDecimal = right.firstOrNull { PDF_DECIMAL.matches(it.text) }?.text.orEmpty(),
    )
}

/**
 * The project line of a PDF row as (project, task): Clockify writes "Project - Task" when the entry has
 * a task. Split at the first " - ", so a task name may contain one; without one there is no task.
 */
internal fun splitClockifyProject(line: String): Pair<String, String> {
    val at = line.indexOf(" - ")
    if (at < 0) return line.trim() to ""
    return line.substring(0, at).trim() to line.substring(at + 3).trim()
}

// ---- Dates, times, durations ---------------------------------------------------------------------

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
    val match = TIME.matchEntire(text.trim()) ?: return null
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
    val (h, m, s) = HMS.matchEntire(text.trim())?.destructured ?: return null
    return ((h.toLong() * 60 + m.toLong()) * 60 + s.toLong()) * 1000
}

/** Decimal hours like `0.80` or `0,80`, in millis (Clockify rounds these, so only a fallback). */
private fun parseDecimalHours(text: String): Long? =
    text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }?.let { (it * 3_600_000).roundToLong() }

/** The local start of [entry] as date and time, for converting with the device time zone. */
internal val ClockifyEntry.startDateTime: LocalDateTime get() = LocalDateTime(date, start)
