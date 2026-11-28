package tech.hookin.challengor.model

import kotlinx.serialization.Serializable

/** Whether, and how, missed work of earlier days comes back on later days. Chosen per participation. */
@Serializable
enum class CatchUpMode {
    /** Every day stands on its own; nothing is carried over. */
    OFF,

    /** Everything missed is due on the next day. */
    NEXT_DAY,

    /** Missed work is spread evenly over the following seven days. */
    NEXT_WEEK,

    /** Missed work is spread evenly over the rest of the challenge. */
    REST_OF_CHALLENGE,
}
