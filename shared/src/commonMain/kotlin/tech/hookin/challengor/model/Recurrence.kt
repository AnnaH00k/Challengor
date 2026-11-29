package tech.hookin.challengor.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * How often a repeating task ([TaskTemplate.dayIndex] = `null`) is due. `null` on a task means every day.
 * Whether a task is due on a date is worked out in `tech.hookin.challengor.domain.isDueOn`.
 */
@Serializable
sealed interface Recurrence {
    /** Every day; the same as no recurrence. */
    @Serializable
    @SerialName("daily")
    data object Daily : Recurrence

    /** On the given weekdays only, e.g. Monday, Wednesday and Friday. */
    @Serializable
    @SerialName("weekdays")
    data class Weekdays(val days: Set<@Serializable(with = IsoDayOfWeekSerializer::class) DayOfWeek>) : Recurrence

    /** [n] times per week (Monday to Sunday), on whichever days the participant likes. */
    @Serializable
    @SerialName("times_per_week")
    data class TimesPerWeek(val n: Int) : Recurrence

    /** [n] times per calendar month, on whichever days the participant likes. */
    @Serializable
    @SerialName("times_per_month")
    data class TimesPerMonth(val n: Int) : Recurrence

    /** Every [n]th day counted from [anchor], in both directions: anchor, anchor + n, anchor - n, … */
    @Serializable
    @SerialName("every_n_days")
    data class EveryNDays(val n: Int, val anchor: LocalDate) : Recurrence
}

/** Stores a weekday as its ISO number, 1 = Monday … 7 = Sunday, like [ReminderSettings.weekdays]. */
object IsoDayOfWeekSerializer : KSerializer<DayOfWeek> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("tech.hookin.challengor.IsoDayOfWeek", PrimitiveKind.INT)

    override fun serialize(encoder: Encoder, value: DayOfWeek) = encoder.encodeInt(value.isoDayNumber)

    override fun deserialize(decoder: Decoder): DayOfWeek = DayOfWeek(decoder.decodeInt())
}
