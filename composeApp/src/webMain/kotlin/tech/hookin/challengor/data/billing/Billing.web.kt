package tech.hookin.challengor.data.billing

/** No app store on the web; the support page links to an external donation page instead. */
actual fun provideBillingClient(): BillingClient = NoBilling(allowsExternalDonations = true)
