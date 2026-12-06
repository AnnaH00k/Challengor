package tech.hookin.challengor

import tech.hookin.challengor.ui.screens.today.LocalFocusLauncher
import tech.hookin.challengor.ui.screens.focus.FocusViewModel
import tech.hookin.challengor.ui.screens.focus.FocusScreen
import tech.hookin.challengor.ui.navigation.focusRoute
import tech.hookin.challengor.ui.navigation.FocusRoute
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.DemoData
import tech.hookin.challengor.data.LocalStore
import tech.hookin.challengor.data.StartupTiming
import tech.hookin.challengor.ui.navigation.DemoLaunch
import tech.hookin.challengor.ui.navigation.ScreenshotRoute
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.navigation.AdminRoute
import tech.hookin.challengor.ui.navigation.ChallengeRoute
import tech.hookin.challengor.ui.navigation.CreateChallengeRoute
import tech.hookin.challengor.ui.navigation.DashboardRoute
import tech.hookin.challengor.ui.navigation.EditChallengeRoute
import tech.hookin.challengor.ui.navigation.ShareRoute
import tech.hookin.challengor.ui.navigation.shareRoute
import tech.hookin.challengor.ui.navigation.SupportRoute
import tech.hookin.challengor.ui.navigation.ContactRoute
import tech.hookin.challengor.ui.navigation.SettingsRoute
import tech.hookin.challengor.ui.screens.settings.ClockifyMergeOffer
import tech.hookin.challengor.ui.screens.settings.ProfileMergePrompt
import tech.hookin.challengor.ui.components.WhatsNewPrompt
import tech.hookin.challengor.ui.screens.settings.SettingsActions
import tech.hookin.challengor.ui.screens.settings.SettingsScreen
import tech.hookin.challengor.ui.screens.settings.SettingsSection
import tech.hookin.challengor.ui.screens.contact.ContactScreen
import tech.hookin.challengor.ui.navigation.TimeStatsRoute
import tech.hookin.challengor.ui.navigation.TimelapseRoute
import tech.hookin.challengor.ui.screens.timelapse.TimelapseEditorScreen
import tech.hookin.challengor.ui.screens.timelapse.TimelapseEditorViewModel
import tech.hookin.challengor.ui.navigation.UserRoute
import tech.hookin.challengor.ui.navigation.WelcomeRoute
import tech.hookin.challengor.ui.navigation.IntroRoute
import tech.hookin.challengor.ui.screens.intro.IntroScreen
import tech.hookin.challengor.ui.navigation.WorkLapseRoute
import tech.hookin.challengor.ui.components.worklapse.RecordingBubble
import tech.hookin.challengor.ui.components.worklapse.WorkLapseLeftovers
import tech.hookin.challengor.ui.screens.worklapse.WorkLapseScreen
import tech.hookin.challengor.ui.screens.worklapse.WorkLapseViewModel
import tech.hookin.challengor.ui.screens.WelcomeScreen
import tech.hookin.challengor.ui.screens.admin.AdminBoardScreen
import tech.hookin.challengor.ui.screens.admin.AdminViewModel
import tech.hookin.challengor.ui.screens.challenge.ChallengeDetailScreen
import tech.hookin.challengor.ui.screens.challenge.ChallengeDetailViewModel
import tech.hookin.challengor.ui.screens.create.CreateChallengeScreen
import tech.hookin.challengor.ui.screens.create.CreateChallengeViewModel
import tech.hookin.challengor.ui.screens.dashboard.DashboardScreen
import tech.hookin.challengor.ui.screens.profile.ProfileScreen
import tech.hookin.challengor.ui.screens.profile.ProfileViewModel
import tech.hookin.challengor.ui.screens.stats.TimeStatsScreen
import tech.hookin.challengor.ui.screens.support.SupportScreen
import tech.hookin.challengor.ui.screens.stats.TimeStatsViewModel
import tech.hookin.challengor.ui.share.ShareScope
import tech.hookin.challengor.ui.share.ShareScreen
import tech.hookin.challengor.ui.share.ShareViewModel
import tech.hookin.challengor.ui.components.AdsStartup
import tech.hookin.challengor.ui.components.BackTopBar
import tech.hookin.challengor.ui.theme.ChallengorTheme
import tech.hookin.challengor.ui.theme.PlatformThemeEffect
import tech.hookin.challengor.ui.theme.ThemeBackdrop
import tech.hookin.challengor.data.isLightPage
import tech.hookin.challengor.ui.utils.ClearFocusOnTapOutside

/**
 * Root of the app on every platform.
 * There is no login for now: on first start the user picks a name and gets a profile on this device.
 * [initialChallengeId] comes from a shared link (web) and opens that challenge once a profile exists.
 * [container] can be passed in when the platform shell needs it too (e.g. the desktop window icon).
 * Without it, the shared container is loaded in the background; until then the screen stays empty
 * (the platform's launch background shows), so a large amount of stored data never freezes the launch.
 */
@Composable
fun App(
    initialChallengeId: String? = null,
    container: AppContainer? = null,
) {
    val ready by produceState(container ?: AppContainer.loaded) {
        if (value == null) value = AppContainer.awaitShared()
    }
    ready?.let { AppContent(initialChallengeId, it) } ?: Box(Modifier.fillMaxSize())
}

@Composable
private fun AppContent(initialChallengeId: String?, container: AppContainer) {
    val theme by container.preferences.theme.collectAsStateWithLifecycle()
    val customTheme by container.preferences.customTheme.collectAsStateWithLifecycle()
    PlatformThemeEffect(isLightPage(theme, customTheme))
    LaunchedEffect(Unit) {
        withFrameNanos { }
        StartupTiming.firstFrame()
    }
    AdsStartup() // consent form where needed, then the ads SDK
    // Back in the app: look for changes made on the user's other devices.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { container.sync.onAppResumed() }

    CompositionLocalProvider(LocalAppContainer provides container) {
        ChallengorTheme(theme, customTheme) {
            val user by container.auth.currentUser.collectAsStateWithLifecycle(container.auth.currentUser())
            val navController = rememberNavController()
            var pendingChallengeId by remember { mutableStateOf(initialChallengeId) }
            var knownUserId by remember { mutableStateOf(user?.id) }
            // Fixed for this launch; later changes go through resetTo below.
            val startDestination = remember { startRoute(user != null, container.preferences.tutorialSeen.value) }

            // Creating a profile or deleting all data swaps the whole back stack.
            LaunchedEffect(user?.id) {
                if (user?.id != knownUserId) {
                    knownUserId = user?.id
                    navController.resetTo(startRoute(user != null, container.preferences.tutorialSeen.value))
                }
            }
            // A shared link opens its challenge as soon as someone is logged in.
            LaunchedEffect(user?.id, pendingChallengeId) {
                val challengeId = pendingChallengeId
                if (user != null && challengeId != null) {
                    pendingChallengeId = null
                    navController.navigate(ChallengeRoute(challengeId))
                }
            }

            // Debug builds: a screenshot route opens its screen right away (see DemoLaunch).
            LaunchedEffect(user?.id) {
                if (user == null) return@LaunchedEffect
                val destination = DemoLaunch.route?.let { demoDestination(it, container.clock.today()) } ?: return@LaunchedEffect
                DemoLaunch.scrollToJourney = DemoLaunch.route == ScreenshotRoute.CHALLENGE
                DemoLaunch.scrollToOffers = DemoLaunch.route == ScreenshotRoute.SUPPORT
                DemoLaunch.createDraftFrom = DemoData.PORTFOLIO_ID.takeIf { DemoLaunch.route == ScreenshotRoute.CREATE }
                DemoLaunch.customStatsRange = DemoLaunch.route == ScreenshotRoute.STATS
                DemoLaunch.route = null
                navController.navigate(destination)
            }

            // Tapping anywhere outside a text field closes the keyboard.
            // Timed tasks on any screen can open focus mode.
            val openFocus = remember(navController) {
                { pid: String, taskId: String, date: LocalDate -> navController.navigate(focusRoute(pid, taskId, date)) }
            }
            CompositionLocalProvider(LocalFocusLauncher provides openFocus) {
            ClearFocusOnTapOutside(Modifier.fillMaxSize()) {
                // The page colour, pattern or photo of the theme, behind every screen.
                ThemeBackdrop(Modifier.fillMaxSize())
                NavHost(
                    navController = navController,
                    startDestination = startDestination,
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                ) {
                    composable<IntroRoute> { entry ->
                        val replay = entry.toRoute<IntroRoute>().replay
                        IntroScreen(
                            onDone = {
                                container.preferences.markTutorialSeen()
                                if (replay && navController.previousBackStackEntry != null) {
                                    navController.popBackStack()
                                } else {
                                    navController.resetTo(startRoute(user != null, tutorialSeen = true))
                                }
                            },
                        )
                    }
                    composable<WelcomeRoute> {
                        WelcomeScreen(
                            isNameTaken = container.auth::isNameTaken,
                            onStart = { name -> container.auth.createLocalProfile(name) != null },
                            onRestoreBackup = container::importBackup,
                        )
                    }
    
                    composable<DashboardRoute> {
                        val me = user ?: return@composable
                        DashboardScreen(
                            user = me,
                            onOpenChallenge = { navController.navigate(ChallengeRoute(it)) },
                            onOpenUser = { navController.navigate(UserRoute(it)) },
                            onCreate = { navController.navigate(CreateChallengeRoute) },
                            onOpenAdmin = { navController.navigate(AdminRoute) },
                            onOpenTimeStats = { navController.navigate(TimeStatsRoute()) },
                            onOpenChallengeStats = { navController.navigate(TimeStatsRoute(it)) },
                            onOpenSupport = { navController.navigate(SupportRoute) },
                            onOpenSettings = { navController.navigate(SettingsRoute()) },
                            onShareDay = { pid, date -> navController.navigate(shareRoute(pid, date)) },
                        )
                    }
                    composable<ChallengeRoute> { entry ->
                        val me = user ?: return@composable
                        val route = entry.toRoute<ChallengeRoute>()
                        val id = route.id
                        ChallengeDetailScreen(
                            viewModel = viewModel { ChallengeDetailViewModel(container, id, me.id, route.chooseCounted) },
                            onBack = navController::goBack,
                            onOpenUser = { navController.navigate(UserRoute(it)) },
                            onEdit = { navController.navigate(EditChallengeRoute(id)) },
                            onOpenTimeStats = { navController.navigate(TimeStatsRoute(id)) },
                            onShareDay = { pid, date -> navController.navigate(shareRoute(pid, date)) },
                            onShareJourney = { pid -> navController.navigate(shareRoute(pid, container.clock.today(), journey = true)) },
                            onOpenTimelapse = { pid, timelapseId -> navController.navigate(TimelapseRoute(pid, timelapseId)) },
                            onOpenWorkLapse = { navController.navigate(WorkLapseRoute(it)) },
                        )
                    }
                    composable<TimelapseRoute> { entry ->
                        if (user == null) return@composable
                        val route = entry.toRoute<TimelapseRoute>()
                        TimelapseEditorScreen(
                            viewModel = viewModel { TimelapseEditorViewModel(container, route.participationId, route.timelapseId) },
                            onBack = navController::goBack,
                        )
                    }
                    composable<WorkLapseRoute> { entry ->
                        if (user == null) return@composable
                        val id = entry.toRoute<WorkLapseRoute>().id
                        WorkLapseScreen(
                            viewModel = viewModel { WorkLapseViewModel(container, id) },
                            onBack = navController::goBack,
                        )
                    }
                    composable<TimeStatsRoute> { entry ->
                        val me = user ?: return@composable
                        val challengeId = entry.toRoute<TimeStatsRoute>().challengeId
                        TimeStatsScreen(
                            viewModel = viewModel { TimeStatsViewModel(container, me.id, challengeId) },
                            onBack = navController::goBack,
                            onOpenChallengeStats = { navController.navigate(TimeStatsRoute(it)) },
                        )
                    }
                    composable<ShareRoute> { entry ->
                        if (user == null) return@composable
                        val route = entry.toRoute<ShareRoute>()
                        val date = runCatching { LocalDate.parse(route.date) }.getOrNull() ?: return@composable
                        ShareScreen(
                            viewModel = viewModel {
                                val scope = if (route.journey) ShareScope.JOURNEY else ShareScope.DAY
                                ShareViewModel(container, route.participationId, date, scope)
                            },
                            onBack = navController::goBack,
                        )
                    }
                    composable<EditChallengeRoute> { entry ->
                        val me = user ?: return@composable
                        val id = entry.toRoute<EditChallengeRoute>().id
                        CreateChallengeScreen(
                            viewModel = viewModel { CreateChallengeViewModel(container, me.id, editChallengeId = id) },
                            onBack = navController::goBack,
                            onCreated = { navController.goBack() },
                        )
                    }
                    composable<UserRoute> { entry ->
                        val me = user ?: return@composable
                        val id = entry.toRoute<UserRoute>().id
                        Scaffold(
                            topBar = { BackTopBar(title = "Profile", onBack = navController::goBack) },
                            containerColor = MaterialTheme.colorScheme.background,
                        ) { padding ->
                            Box(Modifier.padding(padding)) {
                                ProfileScreen(
                                    viewModel = viewModel { ProfileViewModel(container, id, me.id) },
                                    onOpenChallenge = { navController.navigate(ChallengeRoute(it)) },
                                )
                            }
                        }
                    }
                    composable<SupportRoute> {
                    Scaffold(
                        topBar = { BackTopBar(title = "Support Challengor", onBack = navController::goBack) },
                        containerColor = MaterialTheme.colorScheme.background,
                    ) { padding ->
                        Box(Modifier.padding(padding)) {
                            SupportScreen()
                        }
                    }
                }
                composable<ContactRoute> {
                    Scaffold(
                        topBar = { BackTopBar(title = "Kontakt & Rechtliches", onBack = navController::goBack) },
                        containerColor = MaterialTheme.colorScheme.background,
                    ) { padding ->
                        Box(Modifier.padding(padding)) {
                            ContactScreen()
                        }
                    }
                }
                composable<SettingsRoute> { entry ->
                    val me = user ?: return@composable
                    val scrollTo = entry.toRoute<SettingsRoute>().section
                        ?.let { name -> SettingsSection.entries.find { it.name == name } }
                    Scaffold(
                        topBar = { BackTopBar(title = "Settings", onBack = navController::goBack) },
                        containerColor = MaterialTheme.colorScheme.background,
                    ) { padding ->
                        Box(Modifier.padding(padding)) {
                            SettingsScreen(
                                viewModel = viewModel { ProfileViewModel(container, me.id, me.id) },
                                theme = theme,
                                customTheme = customTheme,
                                actions = SettingsActions(
                                    onRename = container.auth::rename,
                                    onThemeChange = container.preferences::setTheme,
                                    onCustomThemeChange = container.preferences::setCustomTheme,
                                    onExportBackup = container.transfer::exportBackup,
                                    onImportBackup = container::importBackup,
                                    onOpenSupport = { navController.navigate(SupportRoute) },
                                    onOpenContact = { navController.navigate(ContactRoute) },
                                    onOpenAdmin = { navController.navigate(AdminRoute) },
                                    onDeleteAllData = container::deleteAllData,
                                    onOpenIntro = { navController.navigate(IntroRoute(replay = true)) },
                                    onDisconnectSyncAndDeleteAllData = container::disconnectSyncAndDeleteAllData,
                                    onDeleteAllDataEverywhere = container::deleteAllDataEverywhere,
                                    onDisconnectSyncAndImportBackup = container::disconnectSyncAndImportBackup,
                                ),
                                scrollTo = scrollTo,
                            )
                        }
                    }
                }
                composable<CreateChallengeRoute> {
                        val me = user ?: return@composable
                        CreateChallengeScreen(
                            viewModel = viewModel { CreateChallengeViewModel(container, me.id) },
                            onBack = navController::goBack,
                            onCreated = { id ->
                                navController.navigate(ChallengeRoute(id, chooseCounted = true)) { popUpTo(DashboardRoute) }
                            },
                        )
                    }
                    composable<AdminRoute> {
                        val me = user ?: return@composable
                        if (!me.isAdmin) return@composable
                        AdminBoardScreen(
                            viewModel = viewModel { AdminViewModel(container) },
                            onBack = navController::goBack,
                        )
                    }
                    composable<FocusRoute> { entry ->
                        val me = user ?: return@composable
                        val route = entry.toRoute<FocusRoute>()
                        val date = runCatching { LocalDate.parse(route.date) }.getOrNull() ?: return@composable
                        FocusScreen(
                            viewModel = viewModel { FocusViewModel(container, me.id, route.participationId, route.taskId, date) },
                            onExit = navController::goBack,
                        )
                    }
                }
                // A running work timelapse floats above every screen, focus mode included.
                if (user != null) {
                    RecordingBubble(onStopped = { navController.navigate(WorkLapseRoute(it)) })
                    WorkLapseLeftovers(onFinished = { navController.navigate(WorkLapseRoute(it)) })
                    user?.let { ClockifyMergeOffer(it.id) }
                    ProfileMergePrompt()
                    WhatsNewPrompt(
                        onOpenSync = { navController.navigate(SettingsRoute(SettingsSection.SYNC.name)) },
                    )
                }
                CorruptDataNotice(container.store)
            }
            }
        }
    }
}

/**
 * Told once when stored data couldn't be read and a copy of it was kept (see [LocalStore.corruptionNotice]).
 * The copies are only deleted when the user taps "Delete old copies".
 */
@Composable
private fun CorruptDataNotice(store: LocalStore) {
    val show by store.corruptionNotice.collectAsStateWithLifecycle()
    if (!show) return
    AlertDialog(
        onDismissRequest = store::dismissCorruptionNotice,
        title = { Text("Data couldn't be read") },
        text = { Text("Your data couldn't be read. A backup copy was kept.") },
        confirmButton = { TextButton(onClick = store::dismissCorruptionNotice) { Text("Not now") } },
        dismissButton = { TextButton(onClick = store::deleteCorruptCopies) { Text("Delete old copies") } },
    )
}

/** The screen a [ScreenshotRoute] opens on top of the dashboard; `null` for the ones on the dashboard itself. */
private fun demoDestination(route: ScreenshotRoute, today: LocalDate): Any? = when (route) {
    ScreenshotRoute.CHALLENGE -> ChallengeRoute(DemoData.JOURNEY_CHALLENGE_ID)
    ScreenshotRoute.FOCUS -> focusRoute(DemoData.PORTFOLIO_RUN_ID, DemoData.PORTFOLIO_TASK_ID, today)
    ScreenshotRoute.WORK_LAPSE -> WorkLapseRoute(DemoData.WORK_LAPSE_ID)
    ScreenshotRoute.SHARE -> shareRoute(DemoData.JOURNEY_RUN_ID, today, journey = true)
    ScreenshotRoute.SUPPORT -> SupportRoute
    ScreenshotRoute.CREATE -> CreateChallengeRoute
    ScreenshotRoute.STATS -> TimeStatsRoute()
    ScreenshotRoute.TODAY, ScreenshotRoute.STREAK, ScreenshotRoute.MOMENTS, ScreenshotRoute.CALENDAR,
    ScreenshotRoute.TRACKER, ScreenshotRoute.EXPLORE, ScreenshotRoute.DONE -> null
}

/**
 * The first screen: the dashboard for someone with a profile, otherwise the intro on a fresh
 * device and the name entry once the intro was seen.
 */
internal fun startRoute(hasUser: Boolean, tutorialSeen: Boolean): Any = when {
    hasUser -> DashboardRoute
    !tutorialSeen -> IntroRoute()
    else -> WelcomeRoute
}

/**
 * Goes back one screen, but never pops the last one: a double tap on "back" would
 * otherwise leave an empty screen.
 */
private fun NavHostController.goBack() {
    if (previousBackStackEntry != null) popBackStack()
}

/** Clears the back stack and shows [route] as the only screen. */
private fun NavHostController.resetTo(route: Any) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}
