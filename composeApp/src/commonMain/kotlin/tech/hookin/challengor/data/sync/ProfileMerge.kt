package tech.hookin.challengor.data.sync

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import tech.hookin.challengor.data.AppClock
import tech.hookin.challengor.data.LocalAccount
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.LocalStore
import tech.hookin.challengor.data.withAccountMerged

/** One side of a [ProfileMergeOffer]. [items] counts what the profile holds, to help pick which stays. */
data class ProfileSide(val id: String, val name: String, val items: Int, val createdAt: Long)

/**
 * "Is <remote name> you?": another device in the sync folder uses a different profile than this device.
 * Every device makes its own profile on first start, so the same person often has two after connecting.
 */
data class ProfileMergeOffer(
    /** This device's current profile. */
    val local: ProfileSide,
    /** The profile in use on [deviceName]. */
    val remote: ProfileSide,
    val deviceName: String,
    /** The profile that stays by default: the one with data, else the one with more data or the older one. */
    val suggestedTargetId: String,
    /** Both profiles hold data, so the user picks which one stays. */
    val askTarget: Boolean,
)

/**
 * The profile merge to offer, if any: the first other device (newest file first) whose profile isn't this
 * device's, isn't a sample or imported creator, isn't merged and isn't in [dismissed]. `null` if this device
 * has no real current profile. Pure.
 */
fun LocalState.profileMergeOffer(devices: List<SyncDeviceInfo>, dismissed: Set<String>): ProfileMergeOffer? {
    val accountsById = accounts.associateBy { it.id }
    val me = currentUserId?.let(accountsById::get)?.takeIf { it.canMerge() } ?: return null
    for (device in devices) {
        if (device.isThisDevice || device.tooNew) continue
        val other = device.userId?.let(accountsById::get) ?: continue
        if (other.id == me.id || other.id in dismissed || !other.canMerge()) continue
        val local = side(me)
        val remote = side(other)
        val bothHaveData = local.items > 0 && remote.items > 0
        val remoteStays = when {
            local.items == 0 && remote.items > 0 -> true
            remote.items == 0 && local.items > 0 -> false
            remote.items != local.items -> remote.items > local.items
            else -> remote.createdAt < local.createdAt || (remote.createdAt == local.createdAt && remote.id < local.id)
        }
        return ProfileMergeOffer(
            local = local,
            remote = remote,
            deviceName = device.name,
            suggestedTargetId = if (remoteStays) remote.id else local.id,
            askTarget = bothHaveData,
        )
    }
    return null
}

private fun LocalAccount.canMerge() = mergedInto == null && !imported && !id.startsWith("sample-")

/** What the user made with [account]: challenges they joined or created, time entries and events. */
private fun LocalState.side(account: LocalAccount): ProfileSide {
    val id = account.id
    val items = participations.count { it.userId == id && !it.left } +
        challenges.count { it.creatorId == id && !it.deleted } +
        timeEntries.count { it.userId == id && !it.deleted } +
        calendarEvents.count { it.ownerId == id && !it.deleted }
    return ProfileSide(id, account.name, items, account.createdAt)
}

/**
 * Offers to merge this device's profile with another device's one (see [profileMergeOffer]) and carries out
 * the answer. Never merges on its own: "Merge into one profile" is the user's choice. "Keep separate" is
 * remembered in Settings per remote profile; "Not now" only until the app starts again.
 */
class ProfileMergeRepository(
    private val store: LocalStore,
    private val settings: Settings,
    private val sync: SyncEngine,
    private val clock: AppClock,
) {
    private val notNow = MutableStateFlow<Set<String>>(emptySet())
    private val keptSeparate = MutableStateFlow(readKeptSeparate())

    /** The open question, `null` = nothing to ask. Only while sync is connected. */
    val offer: Flow<ProfileMergeOffer?> =
        combine(store.state, sync.devices, sync.link, notNow, keptSeparate) { state, devices, link, notNow, kept ->
            if (link == null) null else state.profileMergeOffer(devices, notNow + kept)
        }.distinctUntilChanged()

    /** The offer as of now, for tests and first frames. */
    fun currentOffer(): ProfileMergeOffer? =
        if (sync.link.value == null) null
        else store.current.profileMergeOffer(sync.devices.value, notNow.value + keptSeparate.value)

    /**
     * "Merge into one profile": moves everything of the other profile of [offer] into [targetId] (one of
     * its two profiles). Returns `false` if [targetId] isn't one of them.
     */
    fun merge(offer: ProfileMergeOffer, targetId: String): Boolean {
        val fromId = when (targetId) {
            offer.remote.id -> offer.local.id
            offer.local.id -> offer.remote.id
            else -> return false
        }
        store.update { it.withAccountMerged(fromId, targetId, clock.nowMillis()) }
        return true
    }

    /** "Keep separate": never asks about [remoteId] again on this device. */
    fun keepSeparate(remoteId: String) {
        val ids = keptSeparate.value + remoteId
        settings.putString(KEY_KEEP_SEPARATE, ids.sorted().joinToString(","))
        keptSeparate.value = ids
    }

    /** "Not now": asks about [remoteId] again after the next app start. */
    fun notNow(remoteId: String) = notNow.update { it + remoteId }

    private fun readKeptSeparate(): Set<String> =
        settings.getStringOrNull(KEY_KEEP_SEPARATE)?.split(',')?.filterTo(HashSet()) { it.isNotEmpty() }.orEmpty()

    companion object {
        /** Comma-separated profile ids; ids never contain commas (see `isSafeId`). */
        const val KEY_KEEP_SEPARATE = "sync_keep_separate"
    }
}
