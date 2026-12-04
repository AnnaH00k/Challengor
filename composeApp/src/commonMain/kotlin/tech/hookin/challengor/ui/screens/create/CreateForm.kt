package tech.hookin.challengor.ui.screens.create

import tech.hookin.challengor.domain.DateWindow
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.domain.normalizeTopic
import tech.hookin.challengor.domain.parseTopics
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.ui.utils.short
import tech.hookin.challengor.ui.utils.weekdayShort

/** What a task asks for each day: a tick, an amount (e.g. words) or time. One choice in the form. */
enum class TaskKind { CHECK, AMOUNT, TIME }

val TaskDraft.kind: TaskKind
    get() = when {
        isTimed -> TaskKind.TIME
        measured -> TaskKind.AMOUNT
        else -> TaskKind.CHECK
    }

/** The task as [kind]; what was typed for targets is kept, so switching back and forth loses nothing. */
fun TaskDraft.withKind(kind: TaskKind): TaskDraft = when (kind) {
    TaskKind.CHECK -> copy(measured = false, timed = false)
    TaskKind.AMOUNT -> copy(measured = true, timed = false)
    TaskKind.TIME -> copy(measured = true, timed = true)
}

/** Most suggested topics shown at once. */
const val MAX_TOPIC_SUGGESTIONS = 8

/** The part after the last comma: the topic being typed right now. */
fun typedTopic(input: String): String = normalizeTopic(input.substringAfterLast(','))

/**
 * Known topics ([all], most used first) worth offering for [input]: not chosen yet and, while a topic
 * is being typed, containing it.
 */
fun suggestedTopics(all: List<String>, input: String): List<String> {
    val chosen = parseTopics(input).toSet()
    val typed = typedTopic(input)
    return all.asSequence()
        .filter { it !in chosen && (typed.isEmpty() || typed in it) }
        .take(MAX_TOPIC_SUGGESTIONS)
        .toList()
}

/**
 * [input] with [topic] added: it replaces the topic being typed, if any, else it is appended. Ends with
 * ", " so the next topic typed starts fresh instead of counting as part of this one.
 */
fun withTopic(input: String, topic: String): String {
    val typed = typedTopic(input)
    val kept = parseTopics(input).let { if (typed.isNotEmpty()) it.dropLast(1) else it }
    return asInput((kept + normalizeTopic(topic)).distinct())
}

/** [input] without [topic]. */
fun withoutTopic(input: String, topic: String): String =
    asInput(parseTopics(input).filter { it != normalizeTopic(topic) })

private fun asInput(topics: List<String>): String = if (topics.isEmpty()) "" else topics.joinToString(", ", postfix = ", ")

/** One line about the time window, e.g. "24 days · Tue Dec 1 – Thu Dec 24"; `null` while it is invalid. */
fun timingSummary(timing: Timing, valid: Boolean): String? {
    if (!valid) return null
    return when (timing) {
        is Timing.Relative -> "${days(timing.durationDays)} from the day someone joins"
        is Timing.Fixed -> {
            val count = DateWindow(timing.startDate, timing.endDate).dayCount
            "${days(count)} · ${timing.startDate.weekdayShort()} ${timing.startDate.short()} – " +
                "${timing.endDate.weekdayShort()} ${timing.endDate.short()}"
        }
        is Timing.Ongoing -> "From ${timing.startDate.weekdayShort()} ${timing.startDate.short()}, no end"
    }
}

private fun days(n: Int) = if (n == 1) "1 day" else "$n days"
