package tech.hookin.challengor.data.billing

import tech.hookin.challengor.BuildConfig

/** From the Gradle property `revenuecat.android.key`; see composeApp/build.gradle.kts. */
internal actual val revenueCatApiKey: String get() = BuildConfig.REVENUECAT_ANDROID_KEY

internal actual val platformStore: BillingStore = BillingStore.GOOGLE_PLAY
