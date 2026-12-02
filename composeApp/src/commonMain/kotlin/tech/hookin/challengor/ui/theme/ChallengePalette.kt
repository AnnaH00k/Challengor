package tech.hookin.challengor.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * The colours of challenges in the time statistics, the tracker and the calendar, picked to stay
 * apart from each other and readable on both the sage and the forest green theme.
 * A challenge's colour is an index into this list (see `challengeColorsOf`).
 */
val ChallengePalette: List<Color> = listOf(
    ChallengorColors.Rust,
    Color(0xFF3F6C9E), // ocean
    Color(0xFF2F7D6B), // teal
    Color(0xFFA67C00), // mustard
    Color(0xFF7A4E91), // plum
    Color(0xFFD9674E), // coral
    Color(0xFF5B9BD5), // sky
    Color(0xFF6B8E23), // moss
    Color(0xFFB0416B), // berry
    Color(0xFF5E6B78), // slate
    Color(0xFFD99A2B), // amber
    Color(0xFF8E7CC3), // lavender
)

/**
 * The colour at [index], wrapping around when there are more challenges than colours. A negative
 * [index] is a colour the user mixed themselves, stored as its ARGB value (see `ColorPicker.kt`).
 */
fun challengeColor(index: Int): Color =
    if (index < 0) Color(index) else ChallengePalette[index.mod(ChallengePalette.size)]

/** Time tracked without a challenge. */
val NoChallengeColor: Color
    @Composable get() = MaterialTheme.colorScheme.outline
