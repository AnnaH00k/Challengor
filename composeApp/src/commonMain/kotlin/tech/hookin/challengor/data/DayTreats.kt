package tech.hookin.challengor.data

import kotlin.random.Random

/** Little rewards suggested when every task of a day is done. */
val DayTreats: List<String> = listOf(
    "Make yourself a hot chocolate.",
    "Brew a cup of your favourite tea.",
    "Take a long, hot bath.",
    "Roll around on the floor – just because.",
    "Go climb a tree.",
    "Lie in bed for the rest of the day.",
    "Treat yourself to your favourite meal.",
    "Take a walk without any destination.",
    "Watch an episode of your favourite show.",
    "Call a friend you haven't talked to in a while.",
    "Have a guilt-free nap.",
    "Dance around the kitchen to a loud song.",
    "Get lost in a good book.",
    "Have some ice cream. You earned it.",
    "Light a candle and do absolutely nothing.",
    "Bake something sweet.",
    "Sit in the sun and close your eyes.",
    "Build a blanket fort.",
    "Doodle something silly.",
    "Order your favourite takeaway.",
    "Put on your comfiest clothes and stay in them.",
    "Stretch out and listen to a whole album.",
    "Go stargazing tonight.",
    "Play your favourite game.",
    "Jump in a puddle – or a pool.",
    "Touch grass",

)

/** A random treat from [DayTreats], never [except], so asking for another idea always changes it. */
fun randomTreat(except: String? = null, random: Random = Random): String {
    val choices = if (except != null && DayTreats.size > 1) DayTreats - except else DayTreats
    return choices.random(random)
}
