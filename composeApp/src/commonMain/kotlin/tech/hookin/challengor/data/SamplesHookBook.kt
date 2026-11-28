package tech.hookin.challengor.data

import tech.hookin.challengor.data.SampleData.HOOKBOOK
import tech.hookin.challengor.data.SampleData.Sample

/** Reading and writing challenges by HookBook. */
internal fun hookBookSamples(): List<Sample> = listOf(
    Sample(
        "sample-read-366", HOOKBOOK,
        daily(
            "366 days of reading",
            "Read for just 10 minutes every day for a whole year. Small pages add up to many books.",
            "reading, books",
            366,
            timed("Read", 10),
        ),
    ),
    Sample(
        "sample-write-habit-100", HOOKBOOK,
        daily(
            "100 days of writing",
            "Build a writing habit: 20 minutes a day for 100 days. Journal, story, poem – it all counts.",
            "writing, habits",
            100,
            timed("Write", 20),
        ),
    ),
    Sample(
        "sample-book-100", HOOKBOOK,
        daily(
            "Write a book in 100 days",
            "1,000 words a day for 100 days makes a 100,000-word novel. Don't edit, just keep going.",
            "writing, books",
            100,
            measured("Write", 1000, "words"),
        ),
    ),
    Sample(
        "sample-worldbuilding-100", HOOKBOOK,
        plan(
            "Worldbuilding in 100 days",
            "One question a day about the world of your story. After 100 days you know it well enough to make it feel real.",
            "writing, worldbuilding",
            100,
            oneTaskPerDay(worldbuildingQuestions),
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
                if (day % 7 == 6) {
                    listOf(task("Read your current book"), task("Finish book ${day / 7 + 1} of 52"))
                } else {
                    listOf(task("Read your current book"))
                }
            },
        ),
    ),
)

private val worldbuildingQuestions = listOf(
    // Geography and nature
    "Draw a rough map of your world or the main region",
    "Where are the mountains, rivers and coasts – and why there?",
    "What is the climate like in the main setting?",
    "How do the seasons change daily life?",
    "Which plants grow here, and which are useful or dangerous?",
    "Which animals live here? Invent one that doesn't exist on Earth",
    "Where does drinking water come from?",
    "What natural disasters happen, and how do people prepare?",
    "Which places are hard or impossible to reach?",
    "What does the sky look like: moons, stars, weather?",
    // History
    "How did your world begin, according to its people?",
    "What is the oldest thing people still remember?",
    "Which war or conflict changed everything?",
    "Who are the heroes and villains of history?",
    "What was lost in the past and is still missed?",
    "Which historic event do people celebrate every year?",
    "What do people get wrong about their own history?",
    "Which ruins exist, and who built them?",
    "What happened one generation before your story starts?",
    "What will the history books say about your story?",
    // Politics and power
    "Who rules, and how did they get power?",
    "How are laws made and enforced?",
    "What happens to someone who breaks the law?",
    "Which groups fight for power behind the scenes?",
    "How do neighbouring countries see each other?",
    "Is there an army? Who serves in it?",
    "How do ordinary people take part in decisions, if at all?",
    "What is the biggest political tension right now?",
    "Who are the spies, rebels or outlaws?",
    "What would happen if the ruler died tomorrow?",
    // Economy and work
    "What do people trade, and what is valuable?",
    "What is money made of?",
    "What are the most common jobs?",
    "Who is rich, who is poor – and why?",
    "What does a market day look like?",
    "Which resource is running out?",
    "How are goods transported over long distances?",
    "What do people do when they can't pay their debts?",
    "Which job is respected, which is looked down on?",
    "Which crime is the most profitable?",
    // Society and daily life
    "What does a normal breakfast look like?",
    "What do houses look like, inside and out?",
    "How do families live together?",
    "How do people find a partner and get married?",
    "How are children raised and taught?",
    "What happens when someone gets old?",
    "What do people wear on a normal day and on a feast day?",
    "What do people do for fun?",
    "Which manners are polite, which are rude?",
    "What is taboo in this society?",
    // Culture and beliefs
    "What gods, spirits or beliefs exist?",
    "What happens after death, according to the main belief?",
    "Which rituals mark birth, adulthood and death?",
    "Who are the priests or holy people, and what can they do?",
    "Which festivals are celebrated, and how?",
    "What do people believe about luck and fate?",
    "Which songs, stories or myths does every child know?",
    "What kind of art is admired?",
    "Which superstition is very common?",
    "How do different beliefs get along – or not?",
    // Language and communication
    "Which languages are spoken, and by whom?",
    "How do people greet each other?",
    "Invent five common names and what they mean",
    "Invent three swear words or curses",
    "Who can read and write?",
    "How does news travel?",
    "How are messages sent over long distances?",
    "Which sayings or proverbs are common?",
    "How do people name places?",
    "What dialect or accent marks someone as an outsider?",
    // Magic, science and technology
    "Is there magic? What are its rules?",
    "What does magic cost the person who uses it?",
    "Who is allowed to use magic or advanced technology?",
    "What is the most advanced technology people have?",
    "How do people travel from town to town?",
    "How is light made at night?",
    "How are sick people healed?",
    "What weapons exist?",
    "Which invention would change this world completely?",
    "What do people fear about magic or technology?",
    // Peoples and places
    "Which peoples or species live in your world?",
    "Describe the capital city in five details",
    "Describe a small village and its problems",
    "Which place is the most beautiful, which the most dangerous?",
    "Where do outcasts and outsiders go?",
    "Which place has a dark secret?",
    "What does the border between two countries look like?",
    "Which building does everyone in the city know?",
    "What does your main character see when they look out of the window?",
    "Which place will be important in the final chapter?",
    // Characters in the world
    "Where was your main character born, and how did that shape them?",
    "What does your main character believe that is wrong?",
    "Which rule of the world does your main character break?",
    "How does your antagonist see the world?",
    "Which side character knows more about the world than they say?",
    "What does an ordinary person in your world fear most?",
    "What does an ordinary person in your world hope for?",
    "Which part of your world would a reader find most surprising?",
    "What is the one thing that makes your world unlike any other?",
    "Write one page describing your world to a new reader",
)
