package tech.hookin.challengor.ui.screens.intro

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.jetbrains.compose.ui.tooling.preview.Preview
import tech.hookin.challengor.ui.components.H2
import tech.hookin.challengor.ui.components.LogoSplash
import tech.hookin.challengor.ui.components.MainButton
import tech.hookin.challengor.ui.theme.ChallengorTheme

/** A named option shown as its own row, e.g. one challenge type. */
internal data class IntroItem(val name: String, val description: String)

/**
 * One page of the intro: a headline, an optional lead line, optional [items] listed one under
 * the other, and a few short lines.
 */
internal data class IntroPage(
    val title: String,
    val bullets: List<String>,
    val lead: String? = null,
    val items: List<IntroItem> = emptyList(),
)

/** The tutorial pages, in order. Keep them true to what the app does. */
internal val introPages = listOf(
    IntroPage(
        title = "Create challenges",
        lead = "Tap “New challenge” and pick one of three types:",
        items = listOf(
            IntroItem("Daily repeat", "The same tasks every day, like 10 push-ups."),
            IntroItem("Day plan", "Different to-dos for each day."),
            IntroItem("Time tracking only", "Long projects with a timer, no daily checklist."),
        ),
        bullets = listOf(
            "A challenge starts when someone joins, on fixed dates, or runs ongoing.",
            "Tasks can be a checkbox, an amount (like km) or timed.",
        ),
    ),
    IntroPage(
        "Calendar & time",
        listOf(
            "The calendar shows your events with reminders. Drag an event to move it.",
            "The Tracker timer logs billable hours and builds time reports.",
            "Coming from Clockify? Settings → Clockify reads a CSV or PDF detailed report. " +
                "Each project becomes a tracking challenge.",
            "Add events to your phone calendar or save them as .ics.",
        ),
    ),
    IntroPage(
        "Save & share",
        listOf(
            "No account needed: your data stays on your phone.",
            "Back up and restore in Settings → Backup & import (after a short video ad).",
            "Send a challenge as a file or link so friends can join.",
            "Share cards of your day and of your whole journey.",
        ),
    ),
    IntroPage(
        "Support the future",
        listOf(
            "Challengor is free, with ads.",
            "Going ad-free or leaving a tip pays for future servers.",
            "Those servers will sync your data and connect you with friends.",
            "Find it in Settings → Support Challengor.",
        ),
    ),
)

/**
 * First start (and "How Challengor works" in Settings): the logo animation, then a short tutorial.
 * [onDone] runs on "Let's go" and on "Skip".
 */
@Composable
fun IntroScreen(onDone: () -> Unit, showSplash: Boolean = true) {
    var splashDone by rememberSaveable { mutableStateOf(!showSplash) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
    ) {
        AnimatedContent(
            targetState = splashDone,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "intro",
        ) { tutorial ->
            if (tutorial) {
                Tutorial(onDone)
            } else {
                LogoSplash(onFinished = { splashDone = true })
            }
        }
    }
}

@Composable
private fun Tutorial(onDone: () -> Unit) {
    val pager = rememberPagerState { introPages.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == introPages.lastIndex

    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDone) { Text("Skip") }
            }
            H2("Welcome to Challengor")
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) { index ->
                IntroPageContent(index, introPages[index])
            }
            PageDots(count = introPages.size, current = pager.currentPage)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // A mouse can't swipe the pager, so the web needs a way back.
                if (pager.currentPage > 0) {
                    TextButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }) {
                        Text("Back")
                    }
                }
                MainButton(
                    text = if (last) "Let's go" else "Next",
                    onClick = {
                        if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        if (maxWidth >= IntroCardBreakpoint) {
            // Wide windows (web, desktop, tablets): one card in the middle, like a phone screen.
            Surface(
                modifier = Modifier
                    .padding(24.dp)
                    .widthIn(max = IntroCardWidth)
                    .heightIn(max = IntroCardHeight)
                    .fillMaxSize(),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                shadowElevation = 4.dp,
            ) {
                content()
            }
        } else {
            content()
        }
    }
}

@Composable
private fun IntroPageContent(index: Int, page: IntroPage) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .heightIn(min = maxHeight)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
            when (index) {
                0 -> ChallengeIllustration()
                1 -> CalendarIllustration()
                2 -> ShareIllustration()
                else -> SupportIllustration()
            }
        }
        Text(
            page.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = colors.onBackground,
            textAlign = TextAlign.Center,
        )
        page.lead?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onBackground,
                textAlign = TextAlign.Center,
                modifier = TextBlock,
            )
        }
        if (page.items.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = TextBlock) {
                page.items.forEachIndexed { i, item -> IntroItemRow(i + 1, item) }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = TextBlock) {
            page.bullets.forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier
                            .padding(top = 7.dp)
                            .size(6.dp)
                            .background(colors.primary, CircleShape),
                    )
                    Text(line, style = MaterialTheme.typography.bodyLarge, color = colors.onBackground)
                }
            }
        }
    }
    }
}

/** One option: a number, the name in bold and a short description below. */
@Composable
private fun IntroItemRow(number: Int, item: IntroItem) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(28.dp).background(colors.primary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("$number", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = colors.onPrimary)
        }
        Column {
            Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.onSurface)
            Text(item.description, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
        }
    }
}

@Composable
private fun PageDots(count: Int, current: Int) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            val selected = i == current
            Box(
                Modifier
                    .size(if (selected) 10.dp else 8.dp)
                    .background(if (selected) colors.primary else colors.onBackground.copy(alpha = 0.3f), CircleShape),
            )
        }
    }
}

/** From this width on, the tutorial is a card in the middle of the window; phones use the full screen. */
private val IntroCardBreakpoint = 600.dp
private val IntroCardWidth = 480.dp
private val IntroCardHeight = 760.dp

/**
 * Lists stay narrow and centered under the title; each line is left-aligned.
 * The max comes first: after fillMaxWidth() it would be ignored.
 */
private val TextBlock = Modifier.widthIn(max = 400.dp).fillMaxWidth()

@Preview
@Composable
private fun IntroScreenPreview() {
    ChallengorTheme {
        IntroScreen(onDone = {}, showSplash = false)
    }
}
