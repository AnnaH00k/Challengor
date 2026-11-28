package tech.hookin.challengor.ui.components

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import tech.hookin.challengor.data.Entitlements

/**
 * Keeps [AdsConfig.adFree] in step with the user's [entitlements] for as long as this scope lives.
 * Sets the current value right away, so a subscriber's first screen already has no ads.
 */
fun CoroutineScope.syncAdFree(entitlements: StateFlow<Entitlements>): Job {
    AdsConfig.setAdFree(entitlements.value.adFree)
    return launch { entitlements.collect { AdsConfig.setAdFree(it.adFree) } }
}
