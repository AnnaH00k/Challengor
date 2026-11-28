package tech.hookin.challengor.data.billing

import platform.Foundation.NSBundle

/**
 * From Info.plist key `RevenueCatApiKey`, which Xcode fills from the build setting `REVENUECAT_IOS_KEY`
 * (iosApp/Configuration/Config.xcconfig, or the git-ignored Secrets.xcconfig it includes).
 */
internal actual val revenueCatApiKey: String
    get() = (NSBundle.mainBundle.objectForInfoDictionaryKey("RevenueCatApiKey") as? String).orEmpty()

internal actual val platformStore: BillingStore = BillingStore.APP_STORE
