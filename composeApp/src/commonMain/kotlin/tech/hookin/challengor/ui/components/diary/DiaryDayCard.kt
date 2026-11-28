package tech.hookin.challengor.ui.components.diary

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.ui.theme.OnCard
import tech.hookin.challengor.ui.theme.neumorphic
import tech.hookin.challengor.ui.utils.long

/** One day of the diary timeline: "Day N · date", its photos, timelapses and the note. */
@Composable
fun DiaryDayCard(
    day: DiaryDay,
    modifier: Modifier = Modifier,
    onDeletePhoto: ((ProgressPhoto) -> Unit)? = null,
) {
    OnCard {
        Card(
            modifier = modifier.fillMaxWidth().neumorphic(CardDefaults.shape),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Day ${day.dayNumber} · ${day.date.long()}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                )
                if (day.photos.isNotEmpty()) {
                    PhotoStrip(
                        photos = day.photos,
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        size = 72.dp,
                        onDelete = onDeletePhoto?.takeIf { day.editable },
                    )
                }
                day.timelapses.forEach { TimelapseTile(it) }
                if (day.note.isNotBlank()) QuotedNote(day.note)
            }
        }
    }
}
