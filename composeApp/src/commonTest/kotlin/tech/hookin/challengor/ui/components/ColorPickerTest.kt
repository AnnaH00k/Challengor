package tech.hookin.challengor.ui.components

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ColorPickerTest {
    @Test
    fun readsAndWritesHexCodes() {
        assertEquals(0xFF3F6C9E.toInt(), parseHexColor("#3f6c9e"))
        assertEquals(0xFF3F6C9E.toInt(), parseHexColor(" 3F6C9E "))
        assertEquals("#3F6C9E", formatHexColor(0xFF3F6C9E.toInt()))
        assertEquals("#000000", formatHexColor(0xFF000000.toInt()))
        assertNull(parseHexColor("#3F6C9"))
        assertNull(parseHexColor("#3G6C9E"))
        assertTrue(parseHexColor("#FFFFFF")!! < 0, "an opaque colour is negative, so it can't be mistaken for a palette index")
    }

    @Test
    fun turnsColoursIntoHueSaturationAndLightness() {
        assertEquals(Triple(0f, 1f, 0.5f), hslOf(0xFFFF0000.toInt()))
        assertEquals(Triple(0f, 0f, 1f), hslOf(0xFFFFFFFF.toInt()))
        val (h, s, l) = hslOf(0xFF3F6C9E.toInt())
        assertTrue(abs(h - 211.6f) < 0.5f, "hue $h")
        assertTrue(abs(s - 0.43f) < 0.01f, "saturation $s")
        assertTrue(abs(l - 0.43f) < 0.01f, "lightness $l")
    }
}
