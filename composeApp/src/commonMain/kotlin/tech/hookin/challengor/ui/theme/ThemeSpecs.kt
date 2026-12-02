package tech.hookin.challengor.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import tech.hookin.challengor.data.AppTheme
import tech.hookin.challengor.data.CustomThemeColors
import tech.hookin.challengor.data.isLightPage
import tech.hookin.challengor.ui.theme.ChallengorColors.ForestDeep
import tech.hookin.challengor.ui.theme.ChallengorColors.ForestGreen
import tech.hookin.challengor.ui.theme.ChallengorColors.ForestLight
import tech.hookin.challengor.ui.theme.ChallengorColors.ForestLighter
import tech.hookin.challengor.ui.theme.ChallengorColors.NearBlack
import tech.hookin.challengor.ui.theme.ChallengorColors.Rust
import tech.hookin.challengor.ui.theme.ChallengorColors.Sage
import tech.hookin.challengor.ui.theme.ChallengorColors.White

/** What is drawn behind the pages of a theme, see `ThemeBackdrop`. */
enum class Backdrop { NONE, RAINBOW, OCEAN, WINTER, FLOWER, WOOD, JUNGLE, LIBRARY_PHOTO, WHISKY_PHOTO, PAPER_PHOTO }

/** Shadow colours and strengths for the raised look of cards, see [neumorphic]. */
class NeumorphicColors(
    val rim: Color,
    val rimAlpha: Float,
    val highlight: Color,
    val highlightAlpha: Float,
    val shadow: Color,
    val shadowAlpha: Float,
    /** Above 1 the shadow falls further, like a real object lifted off the page. */
    val depth: Float = 1f,
)

/**
 * Everything a theme decides: colours of the page and of the cards on it ([OnCard]),
 * card shadows, whether the page is light (status bar icons, logo) and what is drawn behind it.
 * When there is a [backdrop], [page]'s `background` is see-through so the backdrop shows on every screen,
 * while `surface` stays solid for bars, sheets and dialogs.
 */
class ThemeSpec(
    val page: ColorScheme,
    val card: ColorScheme,
    val shadows: NeumorphicColors,
    val isLight: Boolean,
    val backdrop: Backdrop = Backdrop.NONE,
) {
    /** The solid page colour, also where the backdrop is drawn. */
    val pageColor: Color get() = page.surface
}

/** Name shown in the theme menu. */
val AppTheme.label: String
    get() = when (this) {
        AppTheme.DARK -> "Dark"
        AppTheme.LIGHT -> "Light"
        AppTheme.UNDERGROUND -> "Shadowy underground"
        AppTheme.MINIMAL_WHITE -> "Minimal white"
        AppTheme.BLACK -> "Black"
        AppTheme.PINK -> "Pink"
        AppTheme.RAINBOW -> "Rainbow fade"
        AppTheme.OCEAN -> "Ocean"
        AppTheme.WINTER -> "Winter"
        AppTheme.FLOWER -> "Flower"
        AppTheme.WOOD -> "Wood"
        AppTheme.JUNGLE -> "Jungle"
        AppTheme.DARK_ACADEMIA -> "Dark academia"
        AppTheme.WHISKY_ROOM -> "Whisky room"
        AppTheme.REALISM -> "Realism"
        AppTheme.CUSTOM -> "Individualised"
    }

fun AppTheme.spec(custom: CustomThemeColors = CustomThemeColors()): ThemeSpec = when (this) {
    AppTheme.DARK -> ThemeSpec(ForestColorScheme, SageColorScheme, DarkNeumorphic, isLight = false)
    AppTheme.LIGHT -> ThemeSpec(SageColorScheme, ForestColorScheme, LightNeumorphic, isLight = true)
    AppTheme.UNDERGROUND -> ThemeSpec(UndergroundColorScheme, ForestColorScheme, UndergroundNeumorphic, isLight = false)
    AppTheme.CUSTOM -> customSpec(custom)
    else -> presetSpecs.getValue(this)
}

/** Colours for one preset: the page, the cards on it, and the colour of buttons and highlights. */
private class Palette(
    val page: Color,
    val onPage: Color,
    val card: Color,
    val onCard: Color,
    val accent: Color,
    val backdrop: Backdrop = Backdrop.NONE,
    val depth: Float = 1f,
)

private val palettes = mapOf(
    AppTheme.MINIMAL_WHITE to Palette(
        page = Color(0xFFFFFFFF), onPage = Color(0xFF1C1C1E),
        card = Color(0xFFF2F2F4), onCard = Color(0xFF1C1C1E),
        accent = Color(0xFF1C1C1E),
    ),
    AppTheme.BLACK to Palette(
        page = Color(0xFF000000), onPage = Color(0xFFEDEDED),
        card = Color(0xFF1C1C1E), onCard = Color(0xFFEDEDED),
        accent = Color(0xFFFFFFFF),
    ),
    AppTheme.PINK to Palette(
        page = Color(0xFFFBE3EC), onPage = Color(0xFF5A1A33),
        card = Color(0xFFE8A3BD), onCard = Color(0xFF3D0F22),
        accent = Color(0xFFC2185B),
    ),
    AppTheme.RAINBOW to Palette(
        page = Color(0xFF14121F), onPage = Color(0xFFFFFFFF),
        card = Color(0xFF24213A), onCard = Color(0xFFF4F1FF),
        accent = Color(0xFFFFB3E6), backdrop = Backdrop.RAINBOW,
    ),
    AppTheme.OCEAN to Palette(
        page = Color(0xFF062A43), onPage = Color(0xFFD6F1FA),
        card = Color(0xFF0E5A6B), onCard = Color(0xFFE6FBFF),
        accent = Color(0xFF4FD1C5), backdrop = Backdrop.OCEAN,
    ),
    AppTheme.WINTER to Palette(
        page = Color(0xFFE6F1FA), onPage = Color(0xFF1B3550),
        card = Color(0xFFFFFFFF), onCard = Color(0xFF1B3550),
        accent = Color(0xFF2F6E96), backdrop = Backdrop.WINTER,
    ),
    AppTheme.FLOWER to Palette(
        page = Color(0xFFFBE9E7), onPage = Color(0xFF5B2333),
        card = Color(0xFFFFF8EE), onCard = Color(0xFF5B2333),
        accent = Color(0xFFC23B5F), backdrop = Backdrop.FLOWER,
    ),
    AppTheme.WOOD to Palette(
        page = Color(0xFF5C3B23), onPage = Color(0xFFF3E3CF),
        card = Color(0xFFD9B48A), onCard = Color(0xFF3B2413),
        accent = Color(0xFFF0B070), backdrop = Backdrop.WOOD,
    ),
    AppTheme.JUNGLE to Palette(
        page = Color(0xFF0F2A1A), onPage = Color(0xFFD8F3C9),
        card = Color(0xFFA8D672), onCard = Color(0xFF13300F),
        accent = Color(0xFFC6F36B), backdrop = Backdrop.JUNGLE,
    ),
    AppTheme.DARK_ACADEMIA to Palette(
        page = Color(0xFF2A1A14), onPage = Color(0xFFE9DCC3),
        card = Color(0xFFE9DCC3), onCard = Color(0xFF3A1F1A),
        accent = Color(0xFFC9A86A), backdrop = Backdrop.LIBRARY_PHOTO,
    ),
    AppTheme.WHISKY_ROOM to Palette(
        page = Color(0xFF1E1208), onPage = Color(0xFFF2DDB8),
        card = Color(0xFF5A3520), onCard = Color(0xFFF6E6C8),
        accent = Color(0xFFD9952B), backdrop = Backdrop.WHISKY_PHOTO,
    ),
    AppTheme.REALISM to Palette(
        page = Color(0xFFE7E2D9), onPage = Color(0xFF2B2824),
        card = Color(0xFFF7F4EE), onCard = Color(0xFF2B2824),
        accent = Color(0xFF4A5A62), backdrop = Backdrop.PAPER_PHOTO, depth = 1.8f,
    ),
)

private val presetSpecs: Map<AppTheme, ThemeSpec> = palettes.mapValues { (theme, p) ->
    ThemeSpec(
        page = schemeOf(p.page, p.onPage, p.accent, seeThrough = p.backdrop != Backdrop.NONE),
        card = schemeOf(p.card, p.onCard, p.accent),
        shadows = shadowsFor(p.page, p.depth),
        isLight = isLightPage(theme, CustomThemeColors()),
        backdrop = p.backdrop,
    )
}

/** The individualised theme: the user's three colours, with text colours picked to stay readable. */
private fun customSpec(custom: CustomThemeColors): ThemeSpec {
    val page = Color(custom.page)
    val card = Color(custom.card)
    val accent = Color(custom.accent)
    return ThemeSpec(
        page = schemeOf(page, readableOn(page), accent),
        card = schemeOf(card, readableOn(card), accent),
        shadows = shadowsFor(page),
        isLight = isLightPage(AppTheme.CUSTOM, custom),
    )
}

/** Contrast ratio between two colours (WCAG), 1 to 21. Text needs at least 4.5. */
fun contrast(a: Color, b: Color): Float {
    val la = a.luminance() + 0.05f
    val lb = b.luminance() + 0.05f
    return maxOf(la, lb) / minOf(la, lb)
}

/**
 * Near-black or near-white, whichever reads better on [background]. On mid-tones where neither
 * reaches 4.5:1, pure black or white (at least 4.58:1 on any colour).
 */
fun readableOn(background: Color): Color {
    val dark = Color(0xFF16161A)
    val light = Color(0xFFF7F7F7)
    val soft = if (contrast(dark, background) >= contrast(light, background)) dark else light
    if (contrast(soft, background) >= 4.5f) return soft
    return if (contrast(Color.Black, background) >= contrast(Color.White, background)) Color.Black else Color.White
}

/**
 * A full Material colour scheme from a surface, the text on it and an accent, laid out like [ForestColorScheme].
 * The accent becomes the colour of buttons and highlights, unless it is too close to the surface to see:
 * then the text colour is used for them instead.
 */
fun schemeOf(surface: Color, content: Color, accent: Color, seeThrough: Boolean = false): ColorScheme {
    val primary = if (contrast(accent, surface) >= 3f) accent else content
    val isDark = surface.luminance() < 0.4f
    val shade = if (isDark) Color.Black else Color.White
    val lift = if (isDark) Color.White else Color.Black
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = readableOn(primary),
        primaryContainer = lerp(surface, primary, 0.25f),
        onPrimaryContainer = content,
        secondary = primary,
        onSecondary = readableOn(primary),
        secondaryContainer = lerp(surface, content, 0.18f),
        onSecondaryContainer = content,
        tertiary = primary,
        onTertiary = readableOn(primary),
        background = if (seeThrough) Color.Transparent else surface,
        onBackground = content,
        surface = surface,
        onSurface = content,
        surfaceVariant = surface,
        onSurfaceVariant = content,
        surfaceTint = surface,
        surfaceDim = lerp(surface, shade, 0.2f),
        surfaceBright = lerp(surface, lift, 0.1f),
        surfaceContainerLowest = lerp(surface, shade, 0.15f),
        surfaceContainerLow = lerp(surface, shade, 0.08f),
        surfaceContainer = surface,
        surfaceContainerHigh = lerp(surface, lift, 0.05f),
        surfaceContainerHighest = lerp(surface, lift, 0.1f),
        inverseSurface = content,
        inverseOnSurface = surface,
        outline = lerp(surface, content, 0.7f),
        outlineVariant = lerp(surface, content, 0.3f),
        error = if (contrast(Rust, surface) >= 3f) Rust else if (isDark) Color(0xFFFF8A65) else Color(0xFFB3261E),
        onError = White,
        scrim = Color.Black,
    )
}

/** Card shadows that suit a page colour: deep dark ones on dark pages, soft ones on light pages. */
private fun shadowsFor(page: Color, depth: Float = 1f): NeumorphicColors =
    if (page.luminance() < 0.4f) {
        NeumorphicColors(
            rim = Color.Black, rimAlpha = 0.6f,
            highlight = lerp(page, Color.White, 0.25f), highlightAlpha = 0.35f,
            shadow = Color.Black, shadowAlpha = 0.8f,
            depth = depth,
        )
    } else {
        NeumorphicColors(
            rim = lerp(page, Color.Black, 0.6f), rimAlpha = 0.2f,
            highlight = Color.White, highlightAlpha = 0.8f,
            shadow = lerp(page, Color.Black, 0.7f), shadowAlpha = 0.3f,
            depth = depth,
        )
    }

/** Forest green surfaces with sage content: the dark page, and the cards of the light theme. */
private val ForestColorScheme = darkColorScheme(
    primary = Sage,
    onPrimary = ForestGreen,
    primaryContainer = NearBlack,
    onPrimaryContainer = Sage,
    secondary = Sage,
    onSecondary = ForestGreen,
    secondaryContainer = ForestLighter,
    onSecondaryContainer = Sage,
    tertiary = Sage,
    onTertiary = ForestGreen,
    background = ForestGreen,
    onBackground = Sage,
    surface = ForestGreen,
    onSurface = Sage,
    surfaceVariant = ForestGreen,
    onSurfaceVariant = Sage,
    surfaceTint = ForestGreen,
    surfaceDim = NearBlack,
    surfaceBright = ForestLight,
    surfaceContainerLowest = NearBlack,
    surfaceContainerLow = ForestDeep,
    surfaceContainer = ForestGreen,
    surfaceContainerHigh = ForestGreen,
    surfaceContainerHighest = ForestLight,
    inverseSurface = Sage,
    inverseOnSurface = ForestGreen,
    outline = Sage,
    outlineVariant = ForestLighter,
    error = Rust,
    onError = Sage,
    scrim = NearBlack,
)

/** Reversed palette, forest green content on sage: the light page, and the cards of the dark theme. */
private val SageColorScheme = ForestColorScheme.copy(
    primary = ForestGreen,
    onPrimary = Sage,
    primaryContainer = ForestGreen,
    onPrimaryContainer = Sage,
    secondary = ForestGreen,
    onSecondary = Sage,
    secondaryContainer = lerp(Sage, ForestGreen, 0.18f),
    onSecondaryContainer = ForestGreen,
    tertiary = ForestGreen,
    onTertiary = Sage,
    background = Sage,
    onBackground = ForestGreen,
    surface = Sage,
    onSurface = ForestGreen,
    surfaceVariant = Sage,
    onSurfaceVariant = ForestGreen,
    surfaceTint = Sage,
    surfaceDim = lerp(Sage, ForestGreen, 0.12f),
    surfaceBright = lerp(Sage, White, 0.3f),
    surfaceContainerLowest = Sage,
    surfaceContainerLow = Sage,
    surfaceContainer = Sage,
    surfaceContainerHigh = lerp(Sage, ForestGreen, 0.08f),
    surfaceContainerHighest = lerp(Sage, ForestGreen, 0.12f),
    inverseSurface = ForestGreen,
    inverseOnSurface = Sage,
    outline = ForestGreen,
    outlineVariant = lerp(Sage, ForestGreen, 0.3f),
)

/** "Shadowy underground" page: an even darker green than the forest cards that sit on it. */
private val UndergroundColorScheme = ForestColorScheme.copy(
    background = ForestDeep,
    surface = ForestDeep,
    surfaceVariant = ForestDeep,
    surfaceTint = ForestDeep,
    surfaceContainerLow = NearBlack,
    surfaceContainer = ForestDeep,
    surfaceContainerHigh = ForestDeep,
)

private val DarkNeumorphic = NeumorphicColors(
    rim = NearBlack, rimAlpha = 0.7f,
    highlight = ForestLighter, highlightAlpha = 0.6f,
    shadow = NearBlack, shadowAlpha = 0.85f,
)

private val LightNeumorphic = NeumorphicColors(
    rim = ForestGreen, rimAlpha = 0.25f,
    highlight = lerp(Sage, White, 0.6f), highlightAlpha = 0.8f,
    shadow = ForestGreen, shadowAlpha = 0.35f,
)

/** Like the dark one, but with a softer top-left glow so it doesn't shine on the darker page. */
private val UndergroundNeumorphic = NeumorphicColors(
    rim = NearBlack, rimAlpha = 0.7f,
    highlight = ForestLight, highlightAlpha = 0.3f,
    shadow = NearBlack, shadowAlpha = 0.85f,
)
