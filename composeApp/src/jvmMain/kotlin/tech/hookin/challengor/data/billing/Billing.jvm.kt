package tech.hookin.challengor.data.billing

/** The desktop app isn't sold through a store. */
actual fun provideBillingClient(): BillingClient = NoBilling()
