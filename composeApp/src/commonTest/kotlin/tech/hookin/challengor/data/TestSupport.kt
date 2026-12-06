package tech.hookin.challengor.data

import com.russhwolf.settings.MapSettings
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import tech.hookin.challengor.data.sync.SyncProvider

/** A clock that tests can move forward. */
class FakeClock(var date: LocalDate = LocalDate(2026, 1, 1)) : AppClock {
    private var tick = 0L
    private var offsetMillis = 0L
    override fun nowMillis(): Long = date.toEpochDays() * 86_400_000L + offsetMillis + tick++
    override fun today(): LocalDate = date
    fun advanceDays(days: Int) {
        date = date.plus(days, DateTimeUnit.DAY)
    }

    /** Moves the time of day forward without changing [today]. */
    fun advanceMillis(millis: Long) {
        offsetMillis += millis
    }
}

/** [syncProviders] is empty unless a test passes a fake, so no test touches a real folder. */
fun testContainer(
    settings: MapSettings = MapSettings(),
    clock: FakeClock = FakeClock(),
    syncProviders: List<SyncProvider> = emptyList(),
) = AppContainer(settings, clock, seedSamples = false, syncProviders = syncProviders)
