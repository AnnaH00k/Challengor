package tech.hookin.challengor.ui.screens.overview

import tech.hookin.challengor.data.MainView

/** How the logged-in home is laid out. */
enum class HomeLayout {
    /** Today, Calendar, Explore and Profile as tabs (phones, narrow windows, or by choice). */
    TABS,

    /** The one-page dashboard next to Explore and Profile. */
    OVERVIEW,
}

/** The narrowest window, in dp, that still fits the dashboard's three columns. */
const val OVERVIEW_MIN_WIDTH_DP = 1000f

/**
 * The dashboard shows only when the user picked it, on desktop or web, and in a window at least
 * [OVERVIEW_MIN_WIDTH_DP] wide; otherwise the usual tabs.
 */
fun resolveHomeLayout(mainView: MainView, isDesktopOrWeb: Boolean, widthDp: Float): HomeLayout =
    if (mainView == MainView.DASHBOARD && isDesktopOrWeb && widthDp >= OVERVIEW_MIN_WIDTH_DP) HomeLayout.OVERVIEW
    else HomeLayout.TABS
