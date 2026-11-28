package tech.hookin.challengor.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorkLapseFramesTest {

    /** Simulates a recording of [seconds]: the recorded time of each kept frame, in seconds. */
    private fun record(seconds: Int): Pair<WorkLapseProgress, List<Long>> {
        var progress = WorkLapseProgress()
        var times = listOf<Long>()
        for (ms in 0L..seconds * 1000L step 250) {
            if (!WorkLapseFrames.isFrameDue(progress, ms)) continue
            times = times + ms / 1000
            progress = WorkLapseFrames.afterFrame(progress)
            if (progress.needsHalving) {
                times = WorkLapseFrames.keptWhenHalving(times.size).map { times[it] }
                progress = WorkLapseFrames.halved(progress)
            }
        }
        return progress to times
    }

    @Test
    fun aFrameEverySecondAtFirst() {
        val (progress, times) = record(59)
        assertEquals(60, progress.frameCount)
        assertEquals(1_000, progress.intervalMs)
        assertEquals((0L..59L).toList(), times)
    }

    @Test
    fun reachingThirtySecondsOfVideoHalvesTheFramesAndDoublesTheInterval() {
        val before = WorkLapseProgress(frameCount = WORK_LAPSE_MAX_FRAMES - 1)
        assertFalse(before.needsHalving)
        val full = WorkLapseFrames.afterFrame(before)
        assertTrue(full.needsHalving)
        assertEquals(WorkLapseProgress(frameCount = 450, intervalMs = 2_000), WorkLapseFrames.halved(full))
        assertEquals((0 until 900 step 2).toList(), WorkLapseFrames.keptWhenHalving(900))
    }

    @Test
    fun framesStayEvenlySpacedOverLongSessions() {
        // 90 minutes: halved three times (1 s → 8 s).
        val (progress, times) = record(90 * 60)
        assertEquals(8_000, progress.intervalMs)
        assertTrue(progress.frameCount in 450..WORK_LAPSE_MAX_FRAMES, "${progress.frameCount}")
        assertEquals(times.indices.map { it * 8L }, times)
    }

    @Test
    fun theVideoNeverGetsLongerThanThirtySeconds() {
        for (minutes in listOf(1, 5, 14, 15, 16, 30, 60, 240, 600)) {
            val (progress, _) = record(minutes * 60)
            val seconds = WorkLapseFrames.videoSeconds(progress.frameCount)
            assertTrue(seconds <= 30f, "$minutes min gives $seconds s")
            // From 10 s of frames on, it lasts at least 10 s.
            if (minutes >= 5) assertTrue(seconds >= 10f, "$minutes min gives $seconds s")
        }
    }

    @Test
    fun fewFramesPlaySlowerButNotBelowTenFps() {
        assertEquals(WORK_LAPSE_FPS, WorkLapseFrames.fps(900))
        assertEquals(WORK_LAPSE_FPS, WorkLapseFrames.fps(300))
        assertEquals(20f, WorkLapseFrames.fps(200)) // still 10 s
        assertEquals(10f, WorkLapseFrames.fps(100))
        assertEquals(WORK_LAPSE_MIN_FPS, WorkLapseFrames.fps(30)) // a 3 s clip instead of a slideshow
        assertEquals(3f, WorkLapseFrames.videoSeconds(30))
        assertEquals(0f, WorkLapseFrames.videoSeconds(0))
    }

    @Test
    fun pausesDontCount() {
        // Frame i is due at i * interval of recorded time, whatever the wall clock says.
        val progress = WorkLapseProgress(frameCount = 10, intervalMs = 2_000)
        assertFalse(WorkLapseFrames.isFrameDue(progress, 19_999))
        assertTrue(WorkLapseFrames.isFrameDue(progress, 20_000))
    }

    @Test
    fun frameNamesSortInOrderAndOnlyOwnNamesAreRead() {
        assertEquals("00042.jpg", workLapseFrameName(42))
        assertEquals(42, workLapseFrameIndex("00042.jpg"))
        assertEquals(null, workLapseFrameIndex("../00042.jpg"))
        assertEquals(null, workLapseFrameIndex("0004a.jpg"))
        assertEquals(null, workLapseFrameIndex("00042.mp4"))
    }
}
