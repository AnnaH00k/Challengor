package tech.hookin.challengor.ui.components

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LogoSplashTest {
    @Test
    fun startsAsASpinnerWithoutLogo() {
        val frame = splashFrame(0f)
        assertEquals(90f, frame.sweep)
        assertEquals(0f, frame.logoAlpha)
        assertEquals(1f, frame.arcAlpha)
    }

    @Test
    fun endsAsAnOpenCWithTheLogoShown() {
        val frame = splashFrame(2000f)
        assertEquals(300f, frame.sweep)
        assertEquals(1f, frame.logoAlpha)
        assertEquals(1f, frame.logoScale)
        assertEquals(30f, frame.startAngle % 360f, "opening faces right like a C")
    }

    @Test
    fun noJumpWhenTheSpinnerSlowsDown() {
        val before = splashFrame(1199f).startAngle
        val after = splashFrame(1201f).startAngle
        assertTrue(abs(after - before) < 2f)
    }
}
