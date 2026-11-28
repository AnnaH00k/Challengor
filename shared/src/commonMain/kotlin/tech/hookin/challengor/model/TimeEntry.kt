package tech.hookin.challengor.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/**
 * A stretch of time spent on a timed task ([TaskTemplate.timed]), from the timer or added by hand.
 * It counts for [date] (the challenge day it was started for), even if it ran past midnight.
 * Deletion is soft so the change can sync later.
 */
@Serializable
data class TimeEntry(
    val id: String,
    val participationId: String,
    val taskTemplateId: String,
    val date: LocalDate,
    /** Epoch millis; for manual entries the moment they were added. */
    val startedAt: Long,
    val durationMillis: Long,
    /** Added by hand instead of with the timer. */
    val manual: Boolean = false,
    val updatedAt: Long,
    val deleted: Boolean = false,
)

/** A timer that is currently running for a timed task. Each user has at most one. */
@Serializable
data class RunningTimer(
    val participationId: String,
    val taskTemplateId: String,
    val date: LocalDate,
    val startedAt: Long,
)

const val MILLIS_PER_MINUTE = 60_000L
