package tech.hookin.challengor.data

import tech.hookin.challengor.data.SampleData.HOOKBOOK
import tech.hookin.challengor.data.SampleData.Sample
import tech.hookin.challengor.model.Timing

/** Reading and writing challenges by HookBook. */
internal fun hookBookSamples(advent: Timing): List<Sample> = listOf(
    Sample(
        "sample-read-365", HOOKBOOK,
        daily(
            "365 days of reading",
            "Read for just 10 minutes every day for a whole year. Small pages add up to many books.",
            "reading, books",
            365,
            timed("Read your book", 10),
        ),
    ),
    Sample(
        "sample-book-100", HOOKBOOK,
        plan(
            "Write a book in 100 days",
            "1,000 words a day for 100 days makes a 100,000-word novel. Don't edit, just keep going.",
            "writing, books",
            100,
            (0 until 100).associateWith { day ->
                listOf(measured("Write chapter ${day / 5 + 1} of your book", 1000, "words"))
            },
        ),
    ),
    Sample(
        "sample-book-a-week", HOOKBOOK,
        plan(
            "A book a week",
            "52 books in one year. Read a little every day and finish one book each week.",
            "reading, books",
            364,
            (0 until 364).associateWith { day ->
                val book = day / 7 + 1
                if (day % 7 == 6) {
                    listOf(task("Read book $book"), task("Finish book $book of 52"))
                } else {
                    listOf(task("Read book $book"))
                }
            },
        ),
    ),
    Sample(
        "sample-advent-writing-24", HOOKBOOK,
        plan(
            "24 days of writing practice",
            "An advent calendar for writers: a new prompt behind every door and 24 minutes to write about it.",
            "writing, advent",
            advent,
            writingPrompts.withIndex().associate { (day, prompt) ->
                day to listOf(task("Prompt: $prompt"), timed("Write", 24))
            },
        ),
    ),
)

private val writingPrompts = listOf(
    "Describe the first snow of the year using all five senses",
    "Write a letter to someone you will never send it to",
    "A stranger knocks on your door on a stormy night",
    "Describe your childhood bedroom in detail",
    "Write a dialogue with only questions",
    "A character finds a key that opens nothing they know",
    "Rewrite a fairy tale from the villain's point of view",
    "Write about a smell that brings back a memory",
    "Describe a busy market without using adjectives",
    "Two people meet on the last train home",
    "Write a scene where the weather mirrors a feeling",
    "A list of things a character keeps in their pockets",
    "Write a poem about an ordinary object",
    "Something goes wrong at a family dinner",
    "Describe a place you have only seen in dreams",
    "Write a scene in exactly 100 words",
    "A character has to tell a lie to protect someone",
    "Write about a winter night from a cat's point of view",
    "An old photograph shows something that can't be true",
    "Write a monologue for someone who is very angry",
    "Describe a reunion after many years",
    "Write the opening line of ten different stories",
    "A gift arrives with no name on it",
    "Write about what you hope to write next year",
)
