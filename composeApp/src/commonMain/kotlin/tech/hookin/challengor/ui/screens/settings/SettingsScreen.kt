package tech.hookin.challengor.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.DownloadSimple
import com.adamglin.phosphoricons.regular.Heart
import com.adamglin.phosphoricons.regular.Info
import com.adamglin.phosphoricons.regular.PencilSimple
import com.adamglin.phosphoricons.regular.Question
import com.adamglin.phosphoricons.regular.ShieldCheck
import com.adamglin.phosphoricons.regular.Trash
import com.adamglin.phosphoricons.regular.UploadSimple
import tech.hookin.challengor.data.AppTheme
import tech.hookin.challengor.data.CustomThemeColors
import tech.hookin.challengor.data.BackupImport
import tech.hookin.challengor.data.FileKind
import tech.hookin.challengor.notifications.rememberNotificationPermission
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.components.AdPrivacyOptionsSetting
import tech.hookin.challengor.ui.components.adFreePurchaseAvailable
import tech.hookin.challengor.ui.components.AdsConsent
import tech.hookin.challengor.ui.components.Avatar
import tech.hookin.challengor.ui.components.ContentList
import tech.hookin.challengor.ui.components.EmptyState
import tech.hookin.challengor.ui.components.MainTextInput
import tech.hookin.challengor.ui.components.RewardedPlacement
import tech.hookin.challengor.ui.components.SectionTitle
import tech.hookin.challengor.ui.components.notifications.NotificationSettingsSection
import tech.hookin.challengor.ui.components.rememberAdGate
import tech.hookin.challengor.ui.screens.profile.EditableAvatar
import tech.hookin.challengor.ui.screens.profile.ProfileViewModel
import tech.hookin.challengor.ui.screens.support.AdFreeSetting
import tech.hookin.challengor.ui.utils.ClearFocusOnTapOutside
import tech.hookin.challengor.ui.utils.OpenedFile
import tech.hookin.challengor.ui.utils.WrongFileKindDialog
import tech.hookin.challengor.ui.utils.isDesktopOrWeb
import tech.hookin.challengor.ui.utils.message
import tech.hookin.challengor.ui.utils.problem
import tech.hookin.challengor.ui.utils.rememberFileOpener
import tech.hookin.challengor.ui.utils.rememberFileSender

private const val MAX_SCROLL_STEPS = 30

/** The parts of the Settings screen, top to bottom. */
enum class SettingsSection(val title: String) {
    ACCOUNT("Account"),
    HELP("Help"),
    APPEARANCE("Appearance"),
    NOTIFICATIONS("Reminders & notifications"),
    BILLING("Billing"),
    ADS("Ads & support"),
    SYNC("Sync"),
    BACKUP("Backup & import"),
    ABOUT("Kontakt & Rechtliches"),
    ADMIN("Admin"),
    DATA("Your data"),
}

/**
 * The sections the Settings screen shows: the admin board only for admins, reminders only where the
 * platform can notify (not the web); deleting all data always comes last.
 */
fun settingsSections(isAdmin: Boolean, notificationsSupported: Boolean = true): List<SettingsSection> =
    SettingsSection.entries.filter {
        (it != SettingsSection.ADMIN || isAdmin) && (it != SettingsSection.NOTIFICATIONS || notificationsSupported)
    }

/** What the Settings screen can do; the app wires these to the container and navigation. */
class SettingsActions(
    /** Returns `false` if the name can't be used. */
    val onRename: (String) -> Boolean,
    val onThemeChange: (AppTheme) -> Unit,
    val onCustomThemeChange: (CustomThemeColors) -> Unit,
    /** All local data as file content. */
    val onExportBackup: () -> String,
    /** Checks and restores a backup and says what happened. */
    val onImportBackup: (String) -> BackupImport,
    val onOpenSupport: () -> Unit,
    val onOpenContact: () -> Unit,
    val onOpenAdmin: () -> Unit,
    val onDeleteAllData: () -> Unit,
    /** Replays the first-run intro. */
    val onOpenIntro: () -> Unit = {},
    /** With sync on: stops syncing, then deletes all data on this device only. */
    val onDisconnectSyncAndDeleteAllData: suspend () -> Unit = {},
    /** With sync on: deletes the data on every synced device (profiles and samples stay). */
    val onDeleteAllDataEverywhere: () -> Unit = {},
    /** With sync on: stops syncing, then restores the backup. */
    val onDisconnectSyncAndImportBackup: suspend (String) -> BackupImport = { BackupImport.Invalid() },
)

/**
 * The own account's settings, opened with the gear on the Profile tab: name and picture, theme,
 * reminders, ads, sync, backup, contact and legal pages, the admin board (admins only) and deleting all data.
 * [viewModel] is the own profile's, for the name and picture.
 */
@Composable
fun SettingsScreen(
    viewModel: ProfileViewModel,
    theme: AppTheme,
    customTheme: CustomThemeColors,
    actions: SettingsActions,
    /** Opened from a pop-up that points to one part of Settings; the list starts there. */
    scrollTo: SettingsSection? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val profile = state.profile ?: run {
        ContentList { item { EmptyState("This user doesn't exist.") } }
        return
    }
    val adPrivacyOptions by AdsConsent.privacyOptionsRequired.collectAsStateWithLifecycle()
    val notificationsSupported = rememberNotificationPermission().supported
    // Ad-free can't be bought on the web, so there only the support link is left.
    val platformHasAds = adFreePurchaseAvailable
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val syncLink by LocalAppContainer.current.sync.link.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    if (renaming) {
        RenameDialog(
            current = profile.name,
            onRename = { name -> actions.onRename(name).also { if (it) renaming = false } },
            onDismiss = { renaming = false },
        )
    }
    if (confirmDelete) {
        DeleteDataDialog(
            syncOn = syncLink != null,
            onConfirm = { choice ->
                confirmDelete = false
                when (choice) {
                    DeleteChoice.THIS_DEVICE -> actions.onDeleteAllData()
                    DeleteChoice.DISCONNECT_FIRST -> scope.launch { actions.onDisconnectSyncAndDeleteAllData() }
                    DeleteChoice.EVERYWHERE -> actions.onDeleteAllDataEverywhere()
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }

    val sections = settingsSections(profile.isAdmin, notificationsSupported)
    val listState = rememberLazyListState()
    LaunchedEffect(scrollTo) {
        val key = "title-${scrollTo?.name ?: return@LaunchedEffect}"
        // Wait for the first layout, then page down until the section title is on screen.
        snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > 0 }
        repeat(MAX_SCROLL_STEPS) {
            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.let {
                listState.animateScrollToItem(it.index)
                return@LaunchedEffect
            }
            if (!listState.canScrollForward) return@LaunchedEffect
            listState.scrollBy(listState.layoutInfo.viewportSize.height * 0.8f)
        }
    }

    ContentList(state = listState) {
        sections.forEach { section ->
            val title = if (section == SettingsSection.ADS && !platformHasAds) "Support" else section.title
            item(key = "title-${section.name}") { SectionTitle(title) }
            when (section) {
                SettingsSection.ACCOUNT -> item(key = "account") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        if (viewModel.canChangePicture) {
                            EditableAvatar(
                                name = profile.name,
                                picture = profile.avatar,
                                onPicked = viewModel::setPicture,
                                onRemove = viewModel::removePicture,
                            )
                        } else {
                            Avatar(profile.name, size = 80.dp, picture = profile.avatar)
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(profile.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            if (viewModel.canChangePicture) {
                                Text("Tap the picture to change it.", style = MaterialTheme.typography.labelMedium)
                            }
                            OutlinedButton(onClick = { renaming = true }) {
                                Icon(PhosphorIcons.Regular.PencilSimple, contentDescription = null)
                                Text("Change name", modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }

                SettingsSection.APPEARANCE -> {
                    item(key = "theme") {
                        ThemeSetting(theme, customTheme, actions.onThemeChange, actions.onCustomThemeChange)
                    }
                    if (showsMainViewSetting(isDesktopOrWeb)) item(key = "main-view") { MainViewSetting() }
                }

                SettingsSection.NOTIFICATIONS -> item(key = "notifications") { NotificationSettingsSection() }

                SettingsSection.BILLING -> item(key = "currency") { CurrencySetting() }

                SettingsSection.ADS -> {
                    if (adPrivacyOptions) item(key = "ad-privacy") { AdPrivacyOptionsSetting() }
                    if (platformHasAds) {
                        item(key = "ad-free") { AdFreeSetting(actions.onOpenSupport) }
                    } else {
                        item(key = "support") {
                            OutlinedButton(onClick = actions.onOpenSupport) {
                                Icon(PhosphorIcons.Regular.Heart, contentDescription = null)
                                Text("Support Challengor", modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }

                SettingsSection.SYNC -> item(key = "sync") { SyncSetting() }

                SettingsSection.BACKUP -> {
                    item(key = "backup") {
                        BackupSetting(actions.onExportBackup, actions.onImportBackup, actions.onDisconnectSyncAndImportBackup)
                    }
                    item(key = "clockify") { ClockifyImportSetting() }
                }

                SettingsSection.HELP -> item(key = "intro") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Watch the short tour again: challenge types, calendar, saving and sharing.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        OutlinedButton(onClick = actions.onOpenIntro) {
                            Icon(PhosphorIcons.Regular.Question, contentDescription = null)
                            Text("How Challengor works", modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }

                SettingsSection.ABOUT -> {
                    item(key = "contact") {
                        OutlinedButton(onClick = actions.onOpenContact) {
                            Icon(PhosphorIcons.Regular.Info, contentDescription = null)
                            Text("Kontakt, Datenschutz & Impressum", modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }

                SettingsSection.ADMIN -> item(key = "admin") {
                    OutlinedButton(onClick = actions.onOpenAdmin) {
                        Icon(PhosphorIcons.Regular.ShieldCheck, contentDescription = null)
                        Text("Admin board", modifier = Modifier.padding(start = 8.dp))
                    }
                }

                SettingsSection.DATA -> item(key = "delete") {
                    val error = MaterialTheme.colorScheme.error
                    OutlinedButton(
                        onClick = { confirmDelete = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = error),
                    ) {
                        Icon(PhosphorIcons.Regular.Trash, contentDescription = null)
                        Text("Delete all my data", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun RenameDialog(current: String, onRename: (String) -> Boolean, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(current) }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change name") },
        text = {
            // The dialog is its own window, so it needs its own tap-outside handling.
            ClearFocusOnTapOutside {
                MainTextInput(
                    value = name,
                    onValueChange = {
                        name = it
                        failed = false
                    },
                    label = "Your name",
                    errorMessage = if (failed) "This name can't be used or is already taken" else null,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { failed = !onRename(name) }, enabled = name.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Moves all data to another device: export here, import there. Import replaces the data on this device. */
@Composable
private fun BackupSetting(
    onExport: () -> String,
    onImport: (String) -> BackupImport,
    onDisconnectSyncAndImport: suspend (String) -> BackupImport,
) {
    val sendFile = rememberFileSender()
    val container = LocalAppContainer.current
    val syncLink by container.sync.link.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val clock = container.clock
    var pendingBackup by remember { mutableStateOf<String?>(null) }
    // A single challenge picked here by mistake is offered as a challenge import instead.
    var challengePickedForBackup by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val exportGate = rememberAdGate(RewardedPlacement.FILE_EXPORT)
    val importGate = rememberAdGate(RewardedPlacement.FILE_IMPORT)
    val openFile = rememberFileOpener { file ->
        message = file.problem
        val text = (file as? OpenedFile.Text)?.text ?: return@rememberFileOpener
        if (container.transfer.detectKind(text) == FileKind.CHALLENGE) challengePickedForBackup = text else pendingBackup = text
    }

    challengePickedForBackup?.let { challenge ->
        WrongFileKindDialog(
            detected = FileKind.CHALLENGE,
            onConfirm = {
                challengePickedForBackup = null
                message = container.transfer.importChallenge(challenge).message
            },
            onDismiss = { challengePickedForBackup = null },
        )
    }

    pendingBackup?.let { backup ->
        if (syncLink == null) {
            AlertDialog(
                onDismissRequest = { pendingBackup = null },
                title = { Text("Replace all data?") },
                text = { Text("Everything on this device is replaced by the backup. This can't be undone.") },
                confirmButton = {
                    TextButton(onClick = {
                        pendingBackup = null
                        message = onImport(backup).message
                    }) { Text("Replace", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { pendingBackup = null }) { Text("Cancel") } },
            )
        } else {
            AlertDialog(
                onDismissRequest = { pendingBackup = null },
                title = { Text("Replace all data?") },
                text = {
                    Text(
                        "Everything on this device is replaced by the backup. This can't be undone.\n\n" +
                            "Sync is on. Other devices will send their data back. Disconnect sync first, or restore and sync?\n\n" +
                            "Restore and sync merges the backup with your other devices' data; the newer change of each entry wins.",
                    )
                },
                confirmButton = {
                    Column(horizontalAlignment = Alignment.End) {
                        TextButton(onClick = {
                            pendingBackup = null
                            scope.launch { message = onDisconnectSyncAndImport(backup).message }
                        }) { Text("Disconnect and restore", color = MaterialTheme.colorScheme.error) }
                        TextButton(onClick = {
                            pendingBackup = null
                            message = onImport(backup).message
                        }) { Text("Restore and sync", color = MaterialTheme.colorScheme.error) }
                        TextButton(onClick = { pendingBackup = null }) { Text("Cancel") }
                    }
                },
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Switching devices? Export all your data here and import the file on the new device. " +
                "Photos aren't included in the file yet.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { exportGate { sendFile("challengor-backup-${clock.today()}.json", onExport()) } }) {
                Icon(PhosphorIcons.Regular.UploadSimple, contentDescription = null)
                Text("Export all data", modifier = Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = { importGate(openFile) }) {
                Icon(PhosphorIcons.Regular.DownloadSimple, contentDescription = null)
                Text("Import backup", modifier = Modifier.padding(start = 8.dp))
            }
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

/** How "Delete all my data" treats the other devices when sync is on. */
private enum class DeleteChoice {
    /** Sync is off: delete on this device. */
    THIS_DEVICE,

    /** Stop syncing first, then delete on this device; the other devices keep their data. */
    DISCONNECT_FIRST,

    /** Delete on every synced device. */
    EVERYWHERE,
}

@Composable
private fun DeleteDataDialog(syncOn: Boolean, onConfirm: (DeleteChoice) -> Unit, onDismiss: () -> Unit) {
    val error = MaterialTheme.colorScheme.error
    val warning = "Your profile, your challenges and all your progress are removed from this device. " +
        "This can't be undone."
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete all your data?") },
        text = {
            Text(
                if (!syncOn) {
                    warning
                } else {
                    "$warning\n\nSync is on. Other devices will send their data back. " +
                        "Disconnect sync first, or delete the data everywhere?\n\n" +
                        "Delete everywhere removes your challenges, times and notes on all synced devices. Profiles stay."
                },
            )
        },
        confirmButton = {
            if (!syncOn) {
                TextButton(onClick = { onConfirm(DeleteChoice.THIS_DEVICE) }) { Text("Delete", color = error) }
            } else {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = { onConfirm(DeleteChoice.DISCONNECT_FIRST) }) {
                        Text("Disconnect and delete on this device", color = error)
                    }
                    TextButton(onClick = { onConfirm(DeleteChoice.EVERYWHERE) }) { Text("Delete everywhere", color = error) }
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                }
            }
        },
        dismissButton = if (syncOn) null else ({ TextButton(onClick = onDismiss) { Text("Cancel") } }),
    )
}
