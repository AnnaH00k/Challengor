package tech.hookin.challengor.ui.screens.dashboard

import tech.hookin.challengor.ui.components.Snowfall
import tech.hookin.challengor.ui.components.SnowState
import tech.hookin.challengor.ui.components.LocalSnow
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CalendarBlank
import com.adamglin.phosphoricons.regular.CalendarCheck
import com.adamglin.phosphoricons.regular.Compass
import com.adamglin.phosphoricons.regular.FileArrowDown
import com.adamglin.phosphoricons.regular.GearSix
import com.adamglin.phosphoricons.regular.ShieldCheck
import com.adamglin.phosphoricons.regular.SquaresFour
import com.adamglin.phosphoricons.regular.Trophy
import com.adamglin.phosphoricons.regular.UserCircle
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.ChallengeImport
import tech.hookin.challengor.data.FileKind
import tech.hookin.challengor.model.UserProfile
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.components.DashboardTopBar
import tech.hookin.challengor.ui.components.RewardedPlacement
import tech.hookin.challengor.ui.components.gamification.BadgeCelebrationHost
import tech.hookin.challengor.ui.components.rememberAdGate
import tech.hookin.challengor.ui.navigation.AppLinks
import tech.hookin.challengor.ui.navigation.DemoLaunch
import tech.hookin.challengor.ui.navigation.ScreenshotRoute
import tech.hookin.challengor.ui.screens.calendar.CalendarModeSwitch
import tech.hookin.challengor.ui.components.TopBarSwitch
import tech.hookin.challengor.ui.screens.calendar.CalendarScreen
import tech.hookin.challengor.ui.screens.calendar.initialCalendarTabMode
import tech.hookin.challengor.ui.screens.explore.ExploreHub
import tech.hookin.challengor.ui.screens.explore.ExploreSegment
import tech.hookin.challengor.ui.screens.overview.HomeLayout
import tech.hookin.challengor.ui.screens.overview.OverviewScreen
import tech.hookin.challengor.ui.screens.overview.resolveHomeLayout
import tech.hookin.challengor.ui.screens.profile.ProfileScreen
import tech.hookin.challengor.ui.screens.profile.ProfileViewModel
import tech.hookin.challengor.ui.screens.today.DayNavigator
import tech.hookin.challengor.ui.screens.today.TodayScreen
import tech.hookin.challengor.ui.screens.today.TodayViewModel
import tech.hookin.challengor.ui.theme.bottomBarShadow
import tech.hookin.challengor.ui.utils.OpenedFile
import tech.hookin.challengor.ui.utils.WrongFileKindDialog
import tech.hookin.challengor.ui.utils.isDesktopOrWeb
import tech.hookin.challengor.ui.utils.isWideScreen
import tech.hookin.challengor.ui.utils.windowWidth
import tech.hookin.challengor.ui.utils.message
import tech.hookin.challengor.ui.utils.problem
import tech.hookin.challengor.ui.utils.rememberFileOpener

/** "New challenge" everywhere: a trophy, so it can't be mistaken for adding a task or an event. */
private val NewChallengeIcon: ImageVector get() = PhosphorIcons.Regular.Trophy

enum class DashboardSection(val label: String, val shortLabel: String, val icon: ImageVector) {
    TODAY("Today", "Today", PhosphorIcons.Regular.CalendarCheck),
    CALENDAR("Calendar", "Calendar", PhosphorIcons.Regular.CalendarBlank),
    EXPLORE("Explore", "Explore", PhosphorIcons.Regular.Compass),
    PROFILE("Profile", "Profile", PhosphorIcons.Regular.UserCircle),
}

/**
 * The logged-in home: every feature is one tap away. A bottom bar on phones,
 * a navigation rail on wide screens, and a "create" action everywhere.
 */
@Composable
fun DashboardScreen(
    user: UserProfile,
    onOpenChallenge: (String) -> Unit,
    onOpenUser: (String) -> Unit,
    onCreate: () -> Unit,
    onOpenAdmin: () -> Unit,
    onOpenSupport: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenTimeStats: () -> Unit = {},
    onOpenChallengeStats: (String) -> Unit = {},
    onShareDay: (participationId: String, date: LocalDate) -> Unit = { _, _ -> },
) {
    BadgeCelebrationHost(user.id)
    // Debug screenshots of the moments start on the profile, those of the calendar, tracker and Explore there.
    var section by rememberSaveable {
        mutableStateOf(
            when (DemoLaunch.route) {
                ScreenshotRoute.MOMENTS -> DashboardSection.PROFILE
                ScreenshotRoute.CALENDAR, ScreenshotRoute.TRACKER -> DashboardSection.CALENDAR
                ScreenshotRoute.EXPLORE -> DashboardSection.EXPLORE
                else -> DashboardSection.TODAY
            },
        )
    }
    // Calendar, tracker or reports on the Calendar tab, switched in the top bar.
    var calendarMode by rememberSaveable { mutableStateOf(initialCalendarTabMode(DemoLaunch.route)) }
    // The part of the Explore hub that shows; set it together with [section] to open a specific one.
    var exploreSegment by rememberSaveable { mutableStateOf(ExploreSegment.Default) }
    val wide = isWideScreen()
    val container = LocalAppContainer.current
    // On desktop and web, a wide window can show the one-page dashboard instead of the Today and Calendar tabs.
    val mainView by container.preferences.mainView.collectAsStateWithLifecycle()
    val overviewLayout = resolveHomeLayout(mainView, isDesktopOrWeb, windowWidth().value) == HomeLayout.OVERVIEW
    val onOverview = overviewLayout && (section == DashboardSection.TODAY || section == DashboardSection.CALENDAR)
    // Shared by the top bar's day navigation and the Today tab.
    val todayViewModel = viewModel { TodayViewModel(container, user.id) }
    // A tapped notification brings the user to today's tasks.
    LaunchedEffect(Unit) {
        AppLinks.openToday.collect {
            section = DashboardSection.TODAY
            todayViewModel.goToToday()
        }
    }
    val importGate = rememberAdGate(RewardedPlacement.FILE_IMPORT)
    val snackbar = remember { SnackbarHostState() }
    var choosingNew by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Challenges sent as a file by someone else (see "Send as file" on a challenge).
    // A backup picked here by mistake is offered as a restore instead.
    var backupPickedForChallenge by remember { mutableStateOf<String?>(null) }
    val importChallenge = rememberFileOpener { file ->
        val text = (file as? OpenedFile.Text)?.text
        if (text == null) {
            scope.launch { snackbar.showSnackbar(file.problem.orEmpty()) }
            return@rememberFileOpener
        }
        when (val result = container.transfer.importChallenge(text)) {
            is ChallengeImport.Imported -> onOpenChallenge(result.challengeId)
            // Nothing was saved; say so instead of silently opening it.
            is ChallengeImport.AlreadyThere -> scope.launch {
                val choice = snackbar.showSnackbar(result.message, actionLabel = "Open")
                if (choice == SnackbarResult.ActionPerformed) onOpenChallenge(result.challengeId)
            }
            is ChallengeImport.WrongKind ->
                if (result.detected == FileKind.BACKUP) backupPickedForChallenge = text
                else scope.launch { snackbar.showSnackbar(result.message) }
            is ChallengeImport.TooNew, is ChallengeImport.Invalid -> scope.launch { snackbar.showSnackbar(result.message) }
        }
    }
    backupPickedForChallenge?.let { backup ->
        WrongFileKindDialog(
            detected = FileKind.BACKUP,
            onConfirm = {
                backupPickedForChallenge = null
                val result = container.importBackup(backup)
                scope.launch { snackbar.showSnackbar(result.message) }
            },
            onDismiss = { backupPickedForChallenge = null },
        )
    }

    if (choosingNew) {
        NewChallengeDialog(
            onCreate = {
                choosingNew = false
                onCreate()
            },
            onImport = {
                choosingNew = false
                importGate(importChallenge)
            },
            onDismiss = { choosingNew = false },
        )
    }

    val snow = remember { SnowState() }
    val snowAlpha by animateFloatAsState(if (snow.active) 1f else 0f, tween(if (snow.active) 900 else 600), label = "snow")
    CompositionLocalProvider(LocalSnow provides snow) { Box(Modifier.fillMaxSize()) {
    Scaffold(
        topBar = {
            val todayState by todayViewModel.uiState.collectAsStateWithLifecycle()
            // On the dashboard the day navigation sits above Today's column instead.
            val todayTab = section == DashboardSection.TODAY && !onOverview
            val calendarTab = section == DashboardSection.CALENDAR && !onOverview
            val exploreTab = section == DashboardSection.EXPLORE
            DashboardTopBar(
                title = if (onOverview) OVERVIEW_LABEL else section.label,
                onLogoClick = {
                    section = DashboardSection.TODAY
                    todayViewModel.goToToday()
                },
                centerContent = when {
                    todayTab -> {
                        { DayNavigator(state = todayState, onShiftDays = todayViewModel::shiftDays) }
                    }
                    // A small switch here instead of a row above the calendar, so the grid gets the room.
                    calendarTab -> {
                        { CalendarModeSwitch(selected = calendarMode, onSelect = { calendarMode = it }) }
                    }
                    exploreTab -> {
                        { TopBarSwitch(ExploreSegment.entries, exploreSegment, { it.label }, { exploreSegment = it }) }
                    }
                    else -> null
                },
            ) {
                if (user.isAdmin) {
                    IconButton(onClick = onOpenAdmin) { Icon(PhosphorIcons.Regular.ShieldCheck, contentDescription = "Admin board") }
                }
                // The Profile tab is the user's public profile; its gear leads to the own settings.
                if (section == DashboardSection.PROFILE) {
                    IconButton(onClick = onOpenSettings) { Icon(PhosphorIcons.Regular.GearSix, contentDescription = "Settings") }
                } else {
                    IconButton(onClick = { choosingNew = true }) { Icon(NewChallengeIcon, contentDescription = "New challenge") }
                }
            }
        },
        bottomBar = {
            if (!wide) {
                NavigationBar(
                    modifier = Modifier.bottomBarShadow(),
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                ) {
                    DashboardSection.entries.forEach { entry ->
                        NavigationBarItem(
                            selected = entry == section,
                            onClick = { section = entry },
                            icon = { Icon(entry.icon, contentDescription = entry.label) },
                            label = { Text(entry.shortLabel, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                indicatorColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            val onMyChallenges = section == DashboardSection.EXPLORE && exploreSegment == ExploreSegment.MINE
            if (section == DashboardSection.TODAY || onOverview || onMyChallenges) {
                ExtendedFloatingActionButton(
                    onClick = { choosingNew = true },
                    icon = { Icon(NewChallengeIcon, contentDescription = null) },
                    text = { Text("New challenge") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Row(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (wide) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.background) {
                    if (overviewLayout) {
                        // Today and Calendar are both on the dashboard.
                        RailItem(OVERVIEW_LABEL, PhosphorIcons.Regular.SquaresFour, selected = onOverview) {
                            section = DashboardSection.TODAY
                        }
                        listOf(DashboardSection.EXPLORE, DashboardSection.PROFILE).forEach { entry ->
                            RailItem(entry.label, entry.icon, selected = entry == section) { section = entry }
                        }
                    } else {
                        DashboardSection.entries.forEach { entry ->
                            RailItem(entry.label, entry.icon, selected = entry == section) { section = entry }
                        }
                    }
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                val openExplore = { target: ExploreSegment ->
                    exploreSegment = target
                    section = DashboardSection.EXPLORE
                }
                if (onOverview) {
                    OverviewScreen(
                        userId = user.id,
                        todayViewModel = todayViewModel,
                        onOpenChallenge = onOpenChallenge,
                        onCreate = onCreate,
                        onExplore = { openExplore(ExploreSegment.CHALLENGES) },
                        onOpenTimeStats = onOpenTimeStats,
                        onShareDay = onShareDay,
                    )
                } else when (section) {
                    DashboardSection.TODAY -> TodayScreen(
                        viewModel = todayViewModel,
                        onOpenChallenge = onOpenChallenge,
                        onCreate = onCreate,
                        onExplore = { openExplore(ExploreSegment.CHALLENGES) },
                        onShareDay = onShareDay,
                    )

                    DashboardSection.CALENDAR -> CalendarScreen(
                        userId = user.id,
                        mode = calendarMode,
                        onOpenChallengeStats = onOpenChallengeStats,
                    )

                    DashboardSection.EXPLORE -> ExploreHub(
                        userId = user.id,
                        segment = exploreSegment,
                        onSegmentChange = { exploreSegment = it },
                        onOpenChallenge = onOpenChallenge,
                        onOpenUser = onOpenUser,
                        onCreate = onCreate,
                        onOpenSupport = onOpenSupport,
                    )

                    DashboardSection.PROFILE -> ProfileScreen(
                        viewModel = viewModel(key = "profile-${user.id}") { ProfileViewModel(container, user.id, user.id) },
                        onOpenChallenge = onOpenChallenge,
                    )
                }
            }
        }
    }
    // Over everything, from the very top of the screen; draw-only, so taps go through.
    if (snowAlpha > 0f) Snowfall(snow, Modifier.fillMaxSize().alpha(snowAlpha))
    } }
}

/** The one-page dashboard's name in the rail and the top bar (`OverviewScreen` in code). */
private const val OVERVIEW_LABEL = "Dashboard"

@Composable
private fun RailItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    NavigationRailItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = label) },
        label = { Text(label) },
        colors = NavigationRailItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.onPrimary,
            indicatorColor = MaterialTheme.colorScheme.primary,
        ),
    )
}

/** "New challenge": build one yourself or import one that someone sent as a file. */
@Composable
private fun NewChallengeDialog(onCreate: () -> Unit, onImport: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New challenge") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(onClick = onCreate, modifier = Modifier.fillMaxWidth()) {
                    Icon(NewChallengeIcon, contentDescription = null)
                    Text("Create a new challenge", modifier = Modifier.padding(start = 8.dp))
                }
                OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) {
                    Icon(PhosphorIcons.Regular.FileArrowDown, contentDescription = null)
                    Text("Import from a file", modifier = Modifier.padding(start = 8.dp))
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
