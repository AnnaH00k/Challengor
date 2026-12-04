package tech.hookin.challengor.data

import tech.hookin.challengor.data.SampleData.HOOKINTECH
import tech.hookin.challengor.data.SampleData.Sample
import tech.hookin.challengor.model.Timing

/** Coding challenges by HookInTech. */
internal fun hookInTechSamples(advent: Timing): List<Sample> = listOf(
    Sample(
        "sample-advent-code-24", HOOKINTECH,
        daily(
            "24 Days of Code",
            "24 minutes of code every day until Christmas. Small commits, one each day, all through advent.",
            "coding, advent",
            advent,
            timed("Code", 24, ownSources = true),
        ),
    ),
    Sample(
        "sample-100-days-code", HOOKINTECH,
        daily(
            "100 Days of Code",
            "Code for at least an hour every day for 100 days and share what you built. Consistency beats talent.",
            "coding, learning",
            100,
            timed("Code", 60, ownSources = true),
            task("Share what you built today"),
        ),
    ),
)
