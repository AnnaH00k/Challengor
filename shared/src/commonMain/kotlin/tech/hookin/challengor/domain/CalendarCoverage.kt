package tech.hookin.challengor.domain

// "Hit the note": how much of a planned event its task's tracked time covered. Pure.

/** The share of an event that counts as hit. */
const val HIT_SHARE = 0.8

/** A stretch of time from [start] to [end], in epoch milliseconds. */
data class TimeSpan(val start: Long, val end: Long)

/**
 * The parts of a planned event that tracked time covered: [spans] in time order, none overlapping,
 * all within the event; [share] is how much of the event they cover, from 0 to 1.
 */
data class Coverage(val spans: List<TimeSpan>, val share: Double) {
    /** Most of the event was spent on it. */
    val hit: Boolean get() = share >= HIT_SHARE

    /** "60 %", the share rounded down to whole percent. */
    val percent: Int get() = (share * 100).toInt()
}

/**
 * How much of an event from [eventStart] to [eventEnd] the [tracked] spans cover. Spans are clipped to
 * the event and merged, so time tracked twice (overlapping entries) counts once. An event of no
 * length is never covered.
 */
fun coverage(eventStart: Long, eventEnd: Long, tracked: List<TimeSpan>): Coverage {
    if (eventEnd <= eventStart) return Coverage(emptyList(), 0.0)
    val merged = mutableListOf<TimeSpan>()
    tracked
        .map { TimeSpan(maxOf(it.start, eventStart), minOf(it.end, eventEnd)) }
        .filter { it.end > it.start }
        .sortedBy { it.start }
        .forEach { span ->
            val last = merged.lastOrNull()
            if (last != null && span.start <= last.end) {
                merged[merged.lastIndex] = last.copy(end = maxOf(last.end, span.end))
            } else {
                merged += span
            }
        }
    val covered = merged.sumOf { it.end - it.start }
    return Coverage(merged, covered.toDouble() / (eventEnd - eventStart))
}
