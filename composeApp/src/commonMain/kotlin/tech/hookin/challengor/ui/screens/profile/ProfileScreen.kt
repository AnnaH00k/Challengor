package tech.hookin.challengor.ui.screens.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.DownloadSimple
import com.adamglin.phosphoricons.regular.PencilSimple
import com.adamglin.phosphoricons.regular.ShieldCheck
import com.adamglin.phosphoricons.regular.Trash
import com.adamglin.phosphoricons.regular.UploadSimple
import tech.hookin.challengor.data.AppTheme
import tech.hookin.challengor.data.BackupImport
import tech.hookin.challengor.data.FileKind
import tech.hookin.challengor.domain.BadgeStatus
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.components.Avatar
import tech.hookin.challengor.ui.components.ChallengeCard
import tech.hookin.challengor.ui.components.ContentList
import tech.hookin.challengor.ui.components.EmptyState
import tech.hookin.challengor.ui.components.MainTextInput
import tech.hookin.challengor.ui.components.RewardedPlacement
import tech.hookin.challengor.ui.components.AdPrivacyOptionsSetting
import tech.hookin.challengor.ui.components.AdsConsent
import tech.hookin.challengor.ui.components.SectionTitle
import tech.hookin.challengor.ui.components.gamification.BadgeMedallion
import tech.hookin.challengor.ui.components.gamification.BadgeShelf
import tech.hookin.challengor.ui.components.notifications.NotificationSettingsSection
import tech.hookin.challengor.ui.components.rememberAdGate
import tech.hookin.challengor.ui.screens.explore.ChallengeListItem
import tech.hookin.challengor.ui.screens.support.AdFreeSetting
import tech.hookin.challengor.ui.theme.OnCard
import tech.hookin.challengor.ui.theme.neumorphic
import tech.hookin.challengor.ui.utils.ClearFocusOnTapOutside
import tech.hookin.challengor.ui.utils.OpenedFile
import tech.hookin.challengor.ui.utils.WrongFileKindDialog
import tech.hookin.challengor.ui.utils.formatDate
import tech.hookin.challengor.ui.utils.long
import tech.hookin.challengor.ui.utils.message
import tech.hookin.challengor.ui.utils.problem
import tech.hookin.challengor.ui.utils.rememberFileOpener
import tech.hookin.challengor.ui.utils.rememberFileSender
import kotlin.random.Random

/**
 * A user's profile: who they are, their numbers and their challenges.
 * On the own profile it also offers renaming, deleting all data, settings (when [theme] is given)
 * and, for admins, the admin board. [onRename] returns `false` if the name can't be used.
 * [onExportBackup] returns all local data as file content; [onImportBackup] checks and restores a backup and
 * returns what happened.
 */
@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel,
    onOpenChallenge: (String) -> Unit,
    onOpenAdmin: (() -> Unit)? = null,
    onRename: ((String) -> Boolean)? = null,
    onDeleteAllData: (() -> Unit)? = null,
    theme: AppTheme? = null,
    onThemeChange: (AppTheme) -> Unit = {},
    onExportBackup: (() -> String)? = null,
    onImportBackup: ((String) -> BackupImport)? = null,
    onOpenSupport: (() -> Unit)? = null,
    onOpenContact: (() -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val profile = state.profile ?: run {
        ContentList { item { EmptyState("This user doesn't exist.") } }
        return
    }

    val adPrivacyOptions by AdsConsent.privacyOptionsRequired.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    // Moments show a random photo per challenge, new each time the profile comes on screen (not on scrolling).
    val mosaicSeed = remember { Random.nextInt() }
    if (renaming && onRename != null) {
        RenameDialog(
            current = profile.name,
            onRename = { name -> onRename(name).also { if (it) renaming = false } },
            onDismiss = { renaming = false },
        )
    }
    if (confirmDelete && onDeleteAllData != null) {
        DeleteDataDialog(
            onConfirm = {
                confirmDelete = false
                onDeleteAllData()
            },
            onDismiss = { confirmDelete = false },
        )
    }

    ContentList {
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (state.isMe && viewModel.canChangePicture) {
                    EditableAvatar(
                        name = profile.name,
                        picture = profile.avatar,
                        onPicked = viewModel::setPicture,
                        onRemove = viewModel::removePicture,
                    )
                } else {
                    Avatar(profile.name, size = 80.dp, picture = profile.avatar)
                }
                Text(profile.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                profile.email?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                Text("Member since ${formatDate(profile.createdAt)}", style = MaterialTheme.typography.labelMedium)
                if (profile.isAdmin) Text("Admin", style = MaterialTheme.typography.labelMedium)
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat("Day streak", state.streak?.current ?: 0, Modifier.weight(1f))
                Stat("Best streak", state.streak?.longest ?: 0, Modifier.weight(1f))
                Stat("100 % done", state.completedCount, Modifier.weight(1f))
            }
        }

        if (state.mosaic.isNotEmpty()) {
            item(key = "moments-title") { SectionTitle("Moments") }
            item(key = "moments") { MosaicGrid(state.mosaic, mosaicSeed, onOpenChallenge) }
        }

        if (state.badges.isNotEmpty()) {
            item(key = "badges-title") { SectionTitle("Badges · ${state.earnedBadges} of ${state.badges.size}") }
            item(key = "badges") {
                var selected by remember { mutableStateOf<BadgeStatus?>(null) }
                BadgeShelf(state.badges, onBadgeClick = { selected = it })
                selected?.let { BadgeInfoDialog(it) { selected = null } }
            }
        }

        if (state.isMe && (onOpenAdmin != null || onRename != null || onDeleteAllData != null)) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                ) {
                    if (profile.isAdmin && onOpenAdmin != null) {
                        OutlinedButton(onClick = onOpenAdmin) {
                            Icon(PhosphorIcons.Regular.ShieldCheck, contentDescription = null)
                            Text("Admin board", modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    if (onRename != null) {
                        OutlinedButton(onClick = { renaming = true }) {
                            Icon(PhosphorIcons.Regular.PencilSimple, contentDescription = null)
                            Text("Change name", modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    if (onDeleteAllData != null) {
                        OutlinedButton(onClick = { confirmDelete = true }) {
                            Icon(PhosphorIcons.Regular.Trash, contentDescription = null)
                            Text("Delete all my data", modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        }

        if (state.isMe && theme != null) {
            item { SectionTitle("Settings") }
            item { ThemeSetting(theme, onThemeChange) }
            item { NotificationSettingsSection() }
            if (adPrivacyOptions) item { AdPrivacyOptionsSetting() }
            if (onOpenSupport != null) item { AdFreeSetting(onOpenSupport) }
            if (onOpenContact != null) item { OutlinedButton(onClick = onOpenContact) { Text("Kontakt, Datenschutz & Impressum") } }
        }

        if (state.isMe && onExportBackup != null && onImportBackup != null) {
            item { SectionTitle("Backup") }
            item { BackupSetting(onExportBackup, onImportBackup) }
        }

        challengeSection("Taking part", state.challenges.active, onOpenChallenge)
        challengeSection("Finished", state.challenges.finished, onOpenChallenge)
        challengeSection("Created", state.challenges.created, onOpenChallenge)
    }
}

/** What a badge is for and how far along it is. */
@Composable
private fun BadgeInfoDialog(status: BadgeStatus, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { BadgeMedallion(status, size = 72.dp) },
        title = { Text(status.badge.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(status.badge.description)
                val earnedOn = status.earnedOn
                Text(
                    when {
                        earnedOn != null -> "Earned on ${earnedOn.long()}"
                        status.earned -> "Earned"
                        else -> "${status.count} of ${status.badge.threshold}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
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
private fun BackupSetting(onExport: () -> String, onImport: (String) -> BackupImport) {
    val sendFile = rememberFileSender()
    val container = LocalAppContainer.current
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

@Composable
private fun DeleteDataDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete all your data?") },
        text = {
            Text(
                "Your profile, your challenges and all your progress are removed from this device. " +
                    "This can't be undone.",
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun LazyListScope.challengeSection(
    title: String,
    items: List<ChallengeListItem>,
    onOpenChallenge: (String) -> Unit,
) {
    if (items.isEmpty()) return
    item(key = "title-$title") { SectionTitle(title) }
    items(items, key = { "$title-${it.challenge.id}" }) { item ->
        ChallengeCard(
            challenge = item.challenge,
            creatorName = item.creatorName,
            participantCount = item.participantCount,
            progress = item.progress,
            onClick = { onOpenChallenge(item.challenge.id) },
        )
    }
}

@Composable
private fun ThemeSetting(theme: AppTheme, onThemeChange: (AppTheme) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Theme", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        SingleChoiceSegmentedButtonRow {
            AppTheme.entries.forEachIndexed { index, entry ->
                SegmentedButton(
                    selected = theme == entry,
                    onClick = { onThemeChange(entry) },
                    shape = SegmentedButtonDefaults.itemShape(index, AppTheme.entries.size),
                    icon = {},
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = MaterialTheme.colorScheme.primary,
                        activeContentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text(if (entry == AppTheme.DARK) "Dark" else "Light")
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: Int, modifier: Modifier = Modifier) {
    OnCard {
        Card(
            modifier = modifier.neumorphic(CardDefaults.shape),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(value.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}
