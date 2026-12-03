package tech.hookin.challengor.data

/** Number of colours in the challenge palette (`ui/theme/ChallengePalette.kt`). */
const val CHALLENGE_COLOR_COUNT = 12

/**
 * The colour index of each challenge [userId] takes or took part in, the same in the time statistics,
 * the tracker and the calendar. A colour the user picked wins (from their latest participation with
 * one); the others get automatic colours in the order they were joined, skipping picked ones so they
 * stay apart.
 */
fun LocalState.challengeColorsOf(userId: String): Map<String, Int> {
    val mine = participations
        .filter { it.userId == userId && challenge(it.challengeId) != null }
        .sortedBy { it.joinedAt }
    val picked = mine
        .filter { it.colorIndex != null }
        .groupBy { it.challengeId }
        // A negative value is a custom colour (ARGB) and is kept as it is.
        .mapValues { (_, list) -> (list.maxBy { it.joinedAt }.colorIndex ?: 0).let { if (it < 0) it else it.mod(CHALLENGE_COLOR_COUNT) } }
    val colors = picked.toMutableMap()
    val used = picked.values.toMutableSet()
    var next = 0
    mine.map { it.challengeId }.distinct().forEach { id ->
        if (id in colors) return@forEach
        // The next colour nobody has yet; once all are taken, they simply repeat.
        val free = (0 until CHALLENGE_COLOR_COUNT).firstOrNull { (next + it).mod(CHALLENGE_COLOR_COUNT) !in used }
        val index = (next + (free ?: 0)).mod(CHALLENGE_COLOR_COUNT)
        colors[id] = index
        used += index
        next = index + 1
    }
    return colors
}
