package tech.hookin.challengor.ui.screens.overview

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.components.SearchField
import tech.hookin.challengor.ui.screens.calendar.CalendarView
import tech.hookin.challengor.ui.screens.explore.ChallengeListItem
import tech.hookin.challengor.ui.screens.explore.ExploreViewModel
import tech.hookin.challengor.ui.screens.stats.TimeStatsViewModel
import tech.hookin.challengor.ui.screens.stats.colorOf
import tech.hookin.challengor.ui.screens.today.DayNavigator
import tech.hookin.challengor.ui.screens.today.TodayScreen
import tech.hookin.challengor.ui.screens.today.TodayViewModel
import tech.hookin.challengor.ui.screens.today.tracker.TrackerScreen
import tech.hookin.challengor.ui.screens.today.tracker.TrackerViewModel
import tech.hookin.challengor.ui.theme.OnCard
import tech.hookin.challengor.ui.theme.PlainBackdrop
import tech.hookin.challengor.ui.theme.neumorphic
import tech.hookin.challengor.ui.utils.formatDuration
import tech.hookin.challengor.ui.utils.rememberCurrency

/** Space between the search bar and the columns, and between the columns. */
private val Gap = 16.dp

/** Room at the bottom of the right column, so the "New challenge" button doesn't cover the report. */
private val FabRoom = 72.dp

/** Search results shown under the bar at most. */
private const val MAX_SEARCH_RESULTS = 8

/** Today with its day arrows on top, as the dashboard's left column. */
@Composable
private fun TodayPanel(
    todayViewModel: TodayViewModel,
    onOpenChallenge: (String) -> Unit,
    onCreate: () -> Unit,
    onExplore: () -> Unit,
    onShareDay: (participationId: String, date: LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val todayState by todayViewModel.uiState.collectAsStateWithLifecycle()
    OverviewPanel(
        modifier = modifier,
        header = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                DayNavigator(state = todayState, onShiftDays = todayViewModel::shiftDays)
            }
        },
    ) {
        TodayScreen(
            viewModel = todayViewModel,
            onOpenChallenge = onOpenChallenge,
            onCreate = onCreate,
            onExplore = onExplore,
            onShareDay = onShareDay,
        )
    }
}

/**
 * The one-page dashboard for big windows on desktop and web ("Dashboard" in the app): a challenge search
 * across the top; below it Today (left), the calendar's week (middle, widest), and the tracker above a
 * small report of this week (right). Each part is the same screen as in its tab, so everything works as there.
 * [todayViewModel] is shared with the home shell.
 */
@Composable
fun OverviewScreen(
    userId: String,
    todayViewModel: TodayViewModel,
    onOpenChallenge: (String) -> Unit,
    onCreate: () -> Unit,
    onExplore: () -> Unit,
    onOpenTimeStats: () -> Unit,
    modifier: Modifier = Modifier,
    onShareDay: (participationId: String, date: LocalDate) -> Unit = { _, _ -> },
) {
    val container = LocalAppContainer.current
    // The busy calendar grid is part of the page, so the theme's pattern or photo stays away, like on the Calendar tab.
    PlainBackdrop()
    var searchHeight by remember { mutableIntStateOf(0) }
    val explore = viewModel(key = "overview-search-$userId") { ExploreViewModel(container, userId) }
    val search by explore.uiState.collectAsStateWithLifecycle()

    Box(modifier = modifier.fillMaxSize().padding(start = 8.dp, top = 12.dp, end = Gap, bottom = Gap)) {
        Column(verticalArrangement = Arrangement.spacedBy(Gap)) {
            SearchField(
                query = search.query,
                onQueryChange = explore::setQuery,
                placeholder = "Search challenges",
                modifier = Modifier.onSizeChanged { searchHeight = it.height },
            )
            Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                TodayPanel(
                    todayViewModel = todayViewModel,
                    onOpenChallenge = onOpenChallenge,
                    onCreate = onCreate,
                    onExplore = onExplore,
                    onShareDay = onShareDay,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                // Its own key, so the dashboard keeps its week while the Calendar tab keeps its view.
                OverviewPanel(modifier = Modifier.weight(1.5f).fillMaxHeight()) {
                    CalendarView(userId = userId, viewModelKey = "overview-calendar-$userId")
                }
                Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Gap)) {
                    OverviewPanel(modifier = Modifier.weight(1f).fillMaxWidth(), title = "Tracker") {
                        TrackerScreen(
                            viewModel = viewModel(key = "tracker-$userId") { TrackerViewModel(container, userId) },
                            onOpenTimeStats = onOpenTimeStats,
                        )
                    }
                    ReportCard(userId, onOpenTimeStats)
                    Spacer(Modifier.height(FabRoom - Gap))
                }
            }
        }
        if (search.query.isNotBlank()) {
            val top = with(LocalDensity.current) { searchHeight.toDp() } + 4.dp
            SearchResults(
                results = search.results,
                onOpen = { id ->
                    explore.setQuery("")
                    onOpenChallenge(id)
                },
                modifier = Modifier.padding(top = top).zIndex(1f),
            )
        }
    }
}

/**
 * A calm, rounded area of the dashboard, a little lighter or darker than the page, with an optional
 * [title] or custom [header]. Its content brings its own cards, so it isn't a card itself.
 */
@Composable
private fun OverviewPanel(
    modifier: Modifier = Modifier,
    title: String? = null,
    header: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .clip(PanelShape)
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.04f)),
    ) {
        when {
            header != null -> Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) { header() }
            title != null -> PanelTitle(title, Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp))
        }
        Box(modifier = Modifier.weight(1f, fill = true).fillMaxWidth()) {
            Column { content() }
        }
    }
}

private val PanelShape = RoundedCornerShape(24.dp)

@Composable
private fun PanelTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onBackground,
    )
}

/** This week's tracked time, the earnings if some of it is billable, the biggest challenges and a way to the full report. */
@Composable
private fun ReportCard(userId: String, onOpenTimeStats: () -> Unit) {
    val container = LocalAppContainer.current
    // All challenges, this week; the full report opens with the same view.
    val stats = viewModel(key = "overview-report-$userId") { TimeStatsViewModel(container, userId, null) }
    val state by stats.uiState.collectAsStateWithLifecycle()
    val summary = reportSummary(state)
    val currency = rememberCurrency()
    OnCard {
        Card(
            modifier = Modifier.fillMaxWidth().neumorphic(CardDefaults.shape),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("This week", style = MaterialTheme.typography.labelLarge)
                Text(formatDuration(summary.totalMillis), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                summary.earnedCents?.let { cents ->
                    Text(
                        "Earned ${currency.format(cents)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (summary.includesRunningTimer) {
                    Text("Includes the running timer", style = MaterialTheme.typography.labelSmall)
                }
                if (summary.hasTime) {
                    ShareBar(summary, Modifier.padding(top = 6.dp))
                    summary.topGroups.forEach { group ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(10.dp).background(colorOf(group), CircleShape))
                            Text(
                                group.title,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(formatDuration(group.millis), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                OutlinedButton(onClick = onOpenTimeStats, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Text("Open full report")
                }
            }
        }
    }
}

/** One thin bar split by challenge, each in its colour, like a flat donut. */
@Composable
private fun ShareBar(summary: ReportSummary, modifier: Modifier = Modifier) {
    val groups = summary.topGroups
    val rest = (summary.totalMillis - groups.sumOf { it.millis }).coerceAtLeast(0)
    Row(
        modifier = modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        groups.forEach { group ->
            Box(Modifier.weight(group.millis.toFloat()).fillMaxHeight().background(colorOf(group)))
        }
        if (rest > 0) {
            Box(Modifier.weight(rest.toFloat()).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
        }
    }
}

/** Matching challenges under the search bar; picking one opens it. */
@Composable
private fun SearchResults(results: List<ChallengeListItem>, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    OnCard {
        Card(
            modifier = modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(8.dp),
        ) {
            if (results.isEmpty()) {
                Text("No challenges match.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(results.take(MAX_SEARCH_RESULTS), key = { it.challenge.id }) { item ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpen(item.challenge.id) }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            Text(item.challenge.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(
                                    item.creatorName?.let { "by $it" },
                                    if (item.participantCount == 1) "1 participant" else "${item.participantCount} participants",
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
            }
        }
    }
}
