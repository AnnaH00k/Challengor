package tech.hookin.challengor.ui.screens

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import org.jetbrains.compose.ui.tooling.preview.Preview
import tech.hookin.challengor.ui.components.CenteredRow
import tech.hookin.challengor.ui.components.ChallengorHeadline
import tech.hookin.challengor.ui.components.H2
import tech.hookin.challengor.ui.components.MainButton
import tech.hookin.challengor.ui.components.MainPage
import tech.hookin.challengor.ui.components.MainTextInput
import tech.hookin.challengor.ui.components.RewardedPlacement
import tech.hookin.challengor.ui.components.rememberAdGate
import tech.hookin.challengor.ui.theme.ChallengorTheme
import tech.hookin.challengor.ui.utils.rememberFileOpener

/**
 * First start without an account: asks only for a name, which creates a profile on this device.
 * [onStart] returns `false` if the name can't be used.
 * [onRestoreBackup] brings back the data of another device and returns `false` for a wrong file.
 */
@Composable
fun WelcomeScreen(
    isNameTaken: (String) -> Boolean,
    onStart: (name: String) -> Boolean,
    onRestoreBackup: (backup: String) -> Boolean = { false },
) {
    var name by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val taken = name.isNotBlank() && isNameTaken(name)
    val canStart = name.isNotBlank() && !taken
    var restoreFailed by remember { mutableStateOf(false) }
    val importGate = rememberAdGate(RewardedPlacement.FILE_IMPORT)
    val openBackup = rememberFileOpener { text -> restoreFailed = text == null || !onRestoreBackup(text) }

    fun submit() {
        if (!canStart) return
        focusManager.clearFocus()
        onStart(name)
    }

    MainPage {
        ChallengorHeadline()
        H2("What should we call you?")
        MainTextInput(
            value = name,
            onValueChange = { name = it },
            label = "Your name",
            errorMessage = if (taken) "This name is already taken" else null,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
        )
        CenteredRow {
            MainButton(text = "Let's go", onClick = ::submit, enabled = canStart)
        }
        CenteredRow {
            TextButton(onClick = { importGate(openBackup) }) { Text("Coming from another device? Restore a backup") }
        }
        if (restoreFailed) {
            CenteredRow {
                Text("This is not a Challengor backup file.", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Preview
@Composable
private fun WelcomeScreenPreview() {
    ChallengorTheme {
        WelcomeScreen(isNameTaken = { false }, onStart = { true })
    }
}
