package tech.hookin.challengor.ui.screens.dashboard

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
import com.adamglin.phosphoricons.regular.CalendarCheck
import com.adamglin.phosphoricons.regular.Compass
import com.adamglin.phosphoricons.regular.FileArrowDown
import com.adamglin.phosphoricons.regular.Plus
import com.adamglin.phosphoricons.regular.ShieldCheck
import com.adamglin.phosphoricons.regular.Trophy
import com.adamglin.phosphoricons.regular.UserCircle
import com.adamglin.phosphoricons.regular.Users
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
import tech.hookin.challengor.ui.screens.explore.ExploreScreen
import tech.hookin.challengor.ui.screens.explore.ExploreViewModel
import tech.hookin.challengor.ui.screens.mychallenges.MyChallengesScreen
import tech.hookin.challengor.ui.screens.mychallenges.MyChallengesViewModel
import tech.hookin.challengor.ui.screens.people.PeopleScreen
import tech.hookin.challengor.ui.screens.people.PeopleViewModel
import tech.hookin.challengor.ui.screens.profile.ProfileScreen
import tech.hookin.challengor.ui.screens.profile.ProfileViewModel
import tech.hookin.challengor.ui.screens.today.DayNavigator
import tech.hookin.challengor.ui.screens.today.TodayScreen
import tech.hookin.challengor.ui.screens.today.TodayViewModel
import tech.hookin.challengor.ui.theme.LocalAppTheme
import tech.hookin.challengor.ui.theme.bottomBarShadow
import tech.hookin.challengor.ui.utils.OpenedFile
import tech.hookin.challengor.ui.utils.WrongFileKindDialog
import tech.hookin.challengor.ui.utils.isWideScreen
import tech.hookin.challengor.ui.utils.message
import tech.hookin.challengor.ui.utils.problem
import tech.hookin.challengor.ui.utils.rememberFileOpener

enum class DashboardSection(val label: String, val shortLabel: String, val icon: ImageVector) {
    TODAY("Today", "Today", PhosphorIcons.Regular.CalendarCheck),
    EXPLORE("Explore", "Explore", PhosphorIcons.Regular.Compass),
    MINE("My challenges", "Mine", PhosphorIcons.Regular.Trophy),
    PEOPLE("People", "People", PhosphorIcons.Regular.Users),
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
    onRename: (String) -> Boolean,
    onDeleteAllData: () -> Unit,
    onOpenSupport: () -> Unit,
    onOpenContact: () -> Unit = {},
    onOpenTimeStats: () -> Unit = {},
    onShareDay: (participationId: String, date: LocalDate) -> Unit = { _, _ -> },
) {
    BadgeCelebrationHost(user.id)
    // Debug screenshots of the moments start on the profile.
    var section by rememberSaveable {
        mutableStateOf(if (DemoLaunch.route == ScreenshotRoute.MOMENTS) DashboardSection.PROFILE else DashboardSection.TODAY)
    }
    val wide = isWideScreen()
    val container = LocalAppContainer.current
    // Shared by the top bar's day navigation and the Today tab.
    val todayViewModel = viewModel { TodayViewModel(container, user.id) }
    // A tapped notification brings the user to today's tasks.
    LaunchedEffect(Unit) {
        AppLinks.openToday.collect {
            section = DashboardSection.TODAY
            todayViewModel.goToToday()
        }
    }
    val appTheme = LocalAppTheme.current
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

    Scaffold(
        topBar = {
            val todayState by todayViewModel.uiState.collectAsStateWithLifecycle()
            val todayTab = section == DashboardSection.TODAY
            DashboardTopBar(
                title = section.label,
                onLogoClick = {
                    section = DashboardSection.TODAY
                    todayViewModel.goToToday()
                },
                centerContent = if (todayTab) {
                    { DayNavigator(state = todayState, onShiftDays = todayViewModel::shiftDays) }
                } else {
                    null
                },
            ) {
                if (user.isAdmin) {
                    IconButton(onClick = onOpenAdmin) { Icon(PhosphorIcons.Regular.ShieldCheck, contentDescription = "Admin board") }
                }
                IconButton(onClick = { choosingNew = true }) { Icon(PhosphorIcons.Regular.Plus, contentDescription = "New challenge") }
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
            if (section == DashboardSection.TODAY || section == DashboardSection.MINE) {
                ExtendedFloatingActionButton(
                    onClick = { choosingNew = true },
                    icon = { Icon(PhosphorIcons.Regular.Plus, contentDescription = null) },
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
                    DashboardSection.entries.forEach { entry ->
                        NavigationRailItem(
                            selected = entry == section,
                            onClick = { section = entry },
                            icon = { Icon(entry.icon, contentDescription = entry.label) },
                            label = { Text(entry.label) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                indicatorColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                val goTo = { target: DashboardSection -> section = target }
                when (section) {
                    DashboardSection.TODAY -> TodayScreen(
                        viewModel = todayViewModel,
                        onOpenChallenge = onOpenChallenge,
                        onCreate = onCreate,
                        onExplore = { goTo(DashboardSection.EXPLORE) },
                        onShareDay = onShareDay,
                    )

                    DashboardSection.EXPLORE -> ExploreScreen(
                        viewModel = viewModel { ExploreViewModel(container, user.id) },
                        onOpenChallenge = onOpenChallenge,
                        onCreate = onCreate,
                    )

                    DashboardSection.MINE -> MyChallengesScreen(
                        viewModel = viewModel { MyChallengesViewModel(container, user.id) },
                        onOpenChallenge = onOpenChallenge,
                        onCreate = onCreate,
                        onExplore = { goTo(DashboardSection.EXPLORE) },
                        onOpenTimeStats = onOpenTimeStats,
                    )

                    DashboardSection.PEOPLE -> PeopleScreen(
                        viewModel = viewModel { PeopleViewModel(container, user.id) },
                        onOpenUser = onOpenUser,
                        onOpenSupport = onOpenSupport,
                    )

                    DashboardSection.PROFILE -> ProfileScreen(
                        viewModel = viewModel(key = "profile-${user.id}") { ProfileViewModel(container, user.id, user.id) },
                        onOpenChallenge = onOpenChallenge,
                        onOpenAdmin = onOpenAdmin,
                        onRename = onRename,
                        onDeleteAllData = onDeleteAllData,
                        theme = appTheme,
                        onThemeChange = container.preferences::setTheme,
                        onExportBackup = container.transfer::exportBackup,
                        onImportBackup = container::importBackup,
                        onOpenSupport = onOpenSupport,
                        onOpenContact = onOpenContact,
                    )
                }
            }
        }
    }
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
                    Icon(PhosphorIcons.Regular.Plus, contentDescription = null)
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
