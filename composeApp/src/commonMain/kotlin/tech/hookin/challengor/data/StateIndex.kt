package tech.hookin.challengor.data

import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.TaskCompletion
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.TimeEntry

/**
 * Lookups over one [LocalState], built on first use and kept with that state object (see
 * [LocalState.index]). A state never changes, so the maps stay right; every change makes a new state
 * and with it a new index. Saves the list scans that made screens slow with a long history.
 */
internal class StateIndex(private val state: LocalState) {
    /** Challenges that aren't deleted. */
    val challengesById: Map<String, Challenge> by lazy { state.challenges.filter { !it.deleted }.associateBy { it.id } }
    val participationsById: Map<String, Participation> by lazy { state.participations.associateBy { it.id } }
    val tasksById: Map<String, TaskTemplate> by lazy { state.tasks.associateBy { it.id } }

    /** Tasks that aren't deleted, per challenge, in stored order. */
    val tasksByChallenge: Map<String, List<TaskTemplate>> by lazy { state.tasks.filter { !it.deleted }.groupBy { it.challengeId } }
    val completionsByParticipation: Map<String, List<TaskCompletion>> by lazy { state.completions.groupBy { it.participationId } }

    /** Time entries that aren't deleted, per user, in stored order. */
    val entriesByUser: Map<String, List<TimeEntry>> by lazy { state.timeEntries.filter { !it.deleted }.groupBy { it.userId } }
}
