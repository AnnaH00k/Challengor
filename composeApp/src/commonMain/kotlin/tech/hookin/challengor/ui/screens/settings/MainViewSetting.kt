package tech.hookin.challengor.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tech.hookin.challengor.data.MainView
import tech.hookin.challengor.ui.LocalAppContainer

/** The main view can be picked only on desktop and web: phones are too narrow for the dashboard. */
fun showsMainViewSetting(isDesktopOrWeb: Boolean): Boolean = isDesktopOrWeb

private val MainView.label: String
    get() = when (this) {
        MainView.TABS -> "Tabs"
        MainView.DASHBOARD -> "Dashboard"
    }

/** Tabs or the one-page dashboard as the home screen; see [MainView]. */
@Composable
internal fun MainViewSetting() {
    val preferences = LocalAppContainer.current.preferences
    val current by preferences.mainView.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Main view", style = MaterialTheme.typography.labelLarge)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            MainView.entries.forEachIndexed { index, view ->
                SegmentedButton(
                    selected = view == current,
                    onClick = { preferences.setMainView(view) },
                    shape = SegmentedButtonDefaults.itemShape(index, MainView.entries.size),
                    icon = {},
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = colors.primary,
                        activeContentColor = colors.onPrimary,
                        inactiveContainerColor = colors.background,
                        inactiveContentColor = colors.onBackground,
                    ),
                ) { Text(view.label, maxLines = 1) }
            }
        }
        Text(
            "Dashboard shows Today, the calendar week, the tracker and a weekly report on one page " +
                "when the window is wide enough.",
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
