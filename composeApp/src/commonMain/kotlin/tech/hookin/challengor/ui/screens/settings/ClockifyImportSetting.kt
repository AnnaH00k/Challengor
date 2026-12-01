package tech.hookin.challengor.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.DownloadSimple
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.hookin.challengor.data.ClockifyImport
import tech.hookin.challengor.data.ClockifyPreview
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.components.RewardedPlacement
import tech.hookin.challengor.ui.components.rememberAdGate
import tech.hookin.challengor.ui.utils.OpenedFile
import tech.hookin.challengor.ui.utils.formatDuration
import tech.hookin.challengor.ui.utils.problem
import tech.hookin.challengor.ui.utils.rememberFilesOpener

/**
 * Imports Clockify's detailed CSV exports into the user's own challenges, one per Clockify project.
 * Several months can be picked at once or imported one after the other; nothing is replaced.
 */
@Composable
internal fun ClockifyImportSetting() {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<ClockifyPreview?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    val importGate = rememberAdGate(RewardedPlacement.FILE_IMPORT)
    val openFiles = rememberFilesOpener { files ->
        val userId = container.store.current.currentUserId ?: return@rememberFilesOpener
        val texts = files.filterIsInstance<OpenedFile.Bytes>().map { it.bytes }
        val unreadable = files.count { it !is OpenedFile.Bytes }
        message = files.firstNotNullOfOrNull { it.problem }?.let { "$unreadable file(s) skipped: $it" }
        if (texts.isEmpty()) return@rememberFilesOpener
        working = true
        scope.launch {
            val result = withContext(Dispatchers.Default) { container.clockify.preview(texts, userId) }
            working = false
            if (result.isUsable) preview = result else message = listOfNotNull(message, result.emptyMessage).joinToString(" ")
        }
    }

    preview?.let { ready ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text("Import from Clockify?") },
            text = { Text(ready.summary) },
            confirmButton = {
                TextButton(onClick = {
                    preview = null
                    val userId = container.store.current.currentUserId ?: return@TextButton
                    working = true
                    scope.launch {
                        val result = withContext(Dispatchers.Default) { container.clockify.import(ready, userId) }
                        working = false
                        message = result.message
                    }
                }) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("Cancel") } },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Coming from Clockify? In Clockify open Reports → Detailed, pick a month and export it as PDF or CSV. " +
                "Select all the files at once or import them month by month: each project becomes a challenge, " +
                "each description a task, and entries imported before are skipped.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(onClick = { importGate(openFiles) }, enabled = !working) {
            Icon(PhosphorIcons.Regular.DownloadSimple, contentDescription = null)
            Text(if (working) "Reading files…" else "Import from Clockify", modifier = Modifier.padding(start = 8.dp))
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

private val ClockifyPreview.summary: String
    get() = buildString {
        append("$newEntries entries (${formatDuration(totalMillis)}) from $projects Clockify ")
        append(if (projects == 1) "project" else "projects")
        append(" will be added to your challenges. Nothing is replaced.")
        if (duplicates > 0) append("\n\n$duplicates entries were imported before and are skipped.")
        if (parse.badRows > 0) append("\n\n${parse.badRows} rows couldn't be read and are left out.")
        if (parse.badFiles.isNotEmpty()) append("\n\n" + parse.badFiles.joinToString("\n"))
    }

private val ClockifyPreview.emptyMessage: String
    get() = when {
        parse.badFiles.isNotEmpty() && parse.entries.isEmpty() -> parse.badFiles.joinToString(" ")
        parse.entries.isEmpty() -> "These files have no time entries."
        else -> "All ${parse.entries.size} entries were imported before. Nothing new to add."
    }

private val ClockifyImport.message: String
    get() = when (this) {
        is ClockifyImport.Imported -> buildString {
            append("Imported $entries entries")
            if (newChallenges > 0) append(" into $newChallenges new challenge" + if (newChallenges == 1) "" else "s")
            if (updatedChallenges > 0) {
                append(if (newChallenges > 0) " and " else " into ")
                append("$updatedChallenges existing one" + if (updatedChallenges == 1) "" else "s")
            }
            append(".")
            if (duplicates > 0) append(" $duplicates were already there.")
            if (badRows > 0) append(" $badRows rows couldn't be read.")
            if (badFiles.isNotEmpty()) append(" " + badFiles.joinToString(" "))
        }
        is ClockifyImport.Nothing -> reasons.joinToString(" ")
    }
