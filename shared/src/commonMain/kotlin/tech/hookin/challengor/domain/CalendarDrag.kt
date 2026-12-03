package tech.hookin.challengor.domain

import kotlin.math.roundToInt

// Dragging a block in the day and week grids: where it lands. Pure, so the grid only deals in pixels.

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
    val snapped = ((startMinute + movedMinutes) / DRAG_SNAP_MINUTES).roundToInt() * DRAG_SNAP_MINUTES
    val length = lengthMinutes.coerceIn(0, MINUTES_PER_DAY)
    val latestStart = (MINUTES_PER_DAY - length) / DRAG_SNAP_MINUTES * DRAG_SNAP_MINUTES
    val movedColumns = if (columnWidthPx > 0f) (dxPx / columnWidthPx).roundToInt() else 0
    val targetDay = (dayIndex + movedColumns).coerceIn(0, maxOf(dayCount - 1, 0))
    return DragTarget(dayOffset = targetDay - dayIndex, startMinute = snapped.coerceIn(0, latestStart))
}
