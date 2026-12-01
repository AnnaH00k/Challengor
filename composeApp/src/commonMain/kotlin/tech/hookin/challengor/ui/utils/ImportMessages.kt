package tech.hookin.challengor.ui.utils

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import tech.hookin.challengor.data.BackupImport
import tech.hookin.challengor.data.ChallengeImport
import tech.hookin.challengor.data.FileKind
import tech.hookin.challengor.ui.utils.OpenedFile.TooLarge
import tech.hookin.challengor.ui.utils.OpenedFile.Unreadable

/** What to tell the user when a picked file couldn't be used at all. `null` for [OpenedFile.Text]. */
val OpenedFile.problem: String?
    get() = when (this) {
        TooLarge -> "This file is far too large to be a Challengor file."
        Unreadable -> "This file couldn't be read."
        is OpenedFile.Text, is OpenedFile.Bytes -> null
    }

private const val NEWER_VERSION = "This file was made by a newer version of Challengor. Update the app to import it."

private fun List<String>.details(): String = if (isEmpty()) "" else " " + joinToString(" ")

/** The message for a challenge import that didn't simply work. */
val ChallengeImport.message: String
    get() = when (this) {
        is ChallengeImport.Imported -> "Challenge imported."
        is ChallengeImport.AlreadyThere -> "You already have this challenge."
        is ChallengeImport.WrongKind -> "This is a ${detected.label}, not a challenge."
        is ChallengeImport.TooNew -> NEWER_VERSION
        is ChallengeImport.Invalid -> "This is not a valid Challengor challenge file." + reasons.details()
    }

/** The message after trying to restore a backup. */
val BackupImport.message: String
    get() = when (this) {
        is BackupImport.Restored ->
            if (skipped == 0) "Backup restored." else "Backup restored. $skipped broken entries were left out."
        is BackupImport.WrongKind -> "This is a ${detected.label}, not a backup."
        is BackupImport.TooNew -> NEWER_VERSION
        is BackupImport.Invalid -> "This is not a valid Challengor backup file." + reasons.details()
    }

private val FileKind.label: String
    get() = when (this) {
        FileKind.CHALLENGE -> "challenge file"
        FileKind.BACKUP -> "backup file"
        FileKind.UNKNOWN -> "different file"
    }

/**
 * Asks whether a file picked for one kind of import should be processed as what it really is.
 * For a backup, it warns that all data gets replaced.
 */
@Composable
fun WrongFileKindDialog(detected: FileKind, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val backup = detected == FileKind.BACKUP
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (backup) "This is a backup file" else "This is a challenge file") },
        text = {
            Text(
                if (backup) {
                    "You picked a full backup, not a single challenge. Restore it instead? " +
                        "Everything on this device is replaced by the backup. This can't be undone."
                } else {
                    "You picked a single challenge, not a backup. Import the challenge instead? Your data stays as it is."
                },
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                if (backup) Text("Restore backup", color = MaterialTheme.colorScheme.error) else Text("Import challenge")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
