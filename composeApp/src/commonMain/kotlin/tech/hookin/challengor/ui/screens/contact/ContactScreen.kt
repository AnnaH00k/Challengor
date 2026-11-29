package tech.hookin.challengor.ui.screens.contact

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tech.hookin.challengor.ui.components.ContentList
import tech.hookin.challengor.ui.components.SectionTitle
import tech.hookin.challengor.ui.theme.OnCard
import tech.hookin.challengor.ui.theme.neumorphic

// Positions of the section titles in the list, for the table of contents.
private const val KONTAKT_INDEX = 1
private const val IMPRESSUM_INDEX = 3
private const val DATENSCHUTZ_INDEX = 5

/** Contact details, Impressum and Datenschutzerklärung on one scrollable page. Texts: [LegalTexts]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContactScreen() {
    val uriHandler = LocalUriHandler.current
    val open: (String) -> Unit = { url -> runCatching { uriHandler.openUri(url) } }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val jumpTo: (Int) -> Unit = { index -> scope.launch { listState.animateScrollToItem(index) } }

    ContentList(state = listState) {
        // 0: table of contents
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { jumpTo(KONTAKT_INDEX) }) { Text("Kontakt") }
                TextButton(onClick = { jumpTo(IMPRESSUM_INDEX) }) { Text("Impressum") }
                TextButton(onClick = { jumpTo(DATENSCHUTZ_INDEX) }) { Text("Datenschutzerklärung") }
            }
        }

        item { SectionTitle("Kontakt") }
        item {
            LegalCard {
                Text("Fragen, Feedback oder Probleme? Schreiben Sie mir gern.")
                TextButton(onClick = { open("mailto:${LegalTexts.CONTACT_EMAIL}") }) { Text(LegalTexts.CONTACT_EMAIL) }
                Button(onClick = { open(LegalTexts.SUPPORT_URL) }) { Text("Website & Kontakt") }
            }
        }

        item { SectionTitle("Impressum") }
        item {
            LegalCard {
                LegalTexts.impressum.forEach { LegalSectionText(it) }
            }
        }

        item { SectionTitle("Datenschutzerklärung") }
        LegalTexts.privacy.forEach { section ->
            item { LegalCard { LegalSectionText(section) } }
        }
        item {
            OutlinedButton(onClick = { jumpTo(0) }, modifier = Modifier.padding(top = 4.dp)) { Text("Nach oben") }
        }
    }
}

@Composable
private fun LegalSectionText(section: LegalSection) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(section.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        section.paragraphs.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun LegalCard(content: @Composable () -> Unit) {
    OnCard {
        Card(
            modifier = Modifier.fillMaxWidth().neumorphic(CardDefaults.shape),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                content()
            }
        }
    }
}
