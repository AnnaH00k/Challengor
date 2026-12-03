package tech.hookin.challengor.ui.screens.intro

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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

/** One page of the intro: a headline and a few short lines. */
internal data class IntroPage(val title: String, val bullets: List<String>)

/** The tutorial pages, in order. Keep them true to what the app does. */
internal val introPages = listOf(
    IntroPage(
        "Create challenges",
        listOf(
            "Tap “New challenge” and pick a type.",
            "Daily repeat: the same tasks every day, like 10 push-ups. Day plan: different to-dos per day. " +
                "Time tracking only: long projects, no checklist.",
            "A challenge starts when someone joins, on fixed dates, or runs ongoing.",
            "Tasks can be a checkbox, an amount (like km) or timed.",
            "Keep streaks with up to 2 freezes, and catch up on missed days.",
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

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().widthIn(max = IntroMaxWidth).weight(1f),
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
            MainButton(
                text = if (last) "Let's go" else "Next",
                onClick = {
                    if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                },
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun IntroPageContent(index: Int, page: IntroPage) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) {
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
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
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

/** Phones use the full width; wide screens keep the text readable. */
private val IntroMaxWidth = 640.dp

@Preview
@Composable
private fun IntroScreenPreview() {
    ChallengorTheme {
        IntroScreen(onDone = {}, showSplash = false)
    }
}
