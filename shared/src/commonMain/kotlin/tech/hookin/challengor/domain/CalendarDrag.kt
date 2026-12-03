package tech.hookin.challengor.domain

import kotlin.math.roundToInt

// Dragging a block in the day and week grids, or one of its edges: where it lands. Pure, so the grid only deals in pixels.

/** Blocks land on quarter hours, like in most calendar apps. */
const val DRAG_SNAP_MINUTES = 15

private const val MINUTES_PER_DAY = 24 * 60

/**
 * Where a dragged block lands: [dayOffset] columns right (negative = left) of where it was, starting
 * [startMinute] minutes after that day's midnight.
 */
data class DragTarget(val dayOffset: Int, val startMinute: Int)

/**
 * Where a block that starts [startMinute] minutes into the day in column [dayIndex] (of [dayCount]) and
 * lasts [lengthMinutes] lands after being dragged by [dxPx], [dyPx] pixels.
 *
 * The start snaps to [DRAG_SNAP_MINUTES]; the block stays within its day (it can't be pushed past
 * midnight either way) and within the visible columns.
 */
fun dragTarget(
    startMinute: Int,
    lengthMinutes: Int,
    dayIndex: Int,
    dayCount: Int,
    dxPx: Float,
    dyPx: Float,
    hourHeightPx: Float,
    columnWidthPx: Float,
): DragTarget {
    val movedMinutes = if (hourHeightPx > 0f) dyPx / hourHeightPx * 60f else 0f
    val snapped = snap(startMinute + movedMinutes)
    val length = lengthMinutes.coerceIn(0, MINUTES_PER_DAY)
    val latestStart = (MINUTES_PER_DAY - length) / DRAG_SNAP_MINUTES * DRAG_SNAP_MINUTES
    val movedColumns = if (columnWidthPx > 0f) (dxPx / columnWidthPx).roundToInt() else 0
    val targetDay = (dayIndex + movedColumns).coerceIn(0, maxOf(dayCount - 1, 0))
    return DragTarget(dayOffset = targetDay - dayIndex, startMinute = snapped.coerceIn(0, latestStart))
}

/** A block's shortest length after resizing it, a quarter hour. */
const val MIN_RESIZE_MINUTES = DRAG_SNAP_MINUTES

/** The top (start) or bottom (end) edge of a block, dragged to resize it. */
enum class Edge { TOP, BOTTOM }

/** Where a block sits in its day, from [startMinute] to [endMinute] after midnight. */
data class MinuteSpan(val startMinute: Int, val endMinute: Int) {
    val lengthMinutes: Int get() = endMinute - startMinute
}

/**
 * A block from [startMinute] to [endMinute] after its [edge] was dragged by [dyPx] pixels: that edge
 * moves and snaps to [DRAG_SNAP_MINUTES], the other stays. The block keeps at least
 * [MIN_RESIZE_MINUTES] and stays within its day.
 */
fun resizeTarget(startMinute: Int, endMinute: Int, edge: Edge, dyPx: Float, hourHeightPx: Float): MinuteSpan {
    val movedMinutes = if (hourHeightPx > 0f) dyPx / hourHeightPx * 60f else 0f
    return when (edge) {
        Edge.TOP -> {
            val latestStart = maxOf(0, floorToSnap(endMinute - MIN_RESIZE_MINUTES))
            MinuteSpan(snap(startMinute + movedMinutes).coerceIn(0, latestStart), endMinute)
        }
        Edge.BOTTOM -> {
            val earliestEnd = minOf(ceilToSnap(startMinute + MIN_RESIZE_MINUTES), MINUTES_PER_DAY)
            MinuteSpan(startMinute, snap(endMinute + movedMinutes).coerceIn(earliestEnd, MINUTES_PER_DAY))
        }
    }
}

private fun snap(minute: Float): Int = (minute / DRAG_SNAP_MINUTES).roundToInt() * DRAG_SNAP_MINUTES

private fun floorToSnap(minute: Int): Int = minute.floorDiv(DRAG_SNAP_MINUTES) * DRAG_SNAP_MINUTES

private fun ceilToSnap(minute: Int): Int = -floorToSnap(-minute)
