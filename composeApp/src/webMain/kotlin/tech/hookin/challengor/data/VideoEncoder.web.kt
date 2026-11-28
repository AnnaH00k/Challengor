package tech.hookin.challengor.data

/** The web version keeps no photos, so there is nothing to encode. */
actual fun provideVideoEncoder(): VideoEncoder = NoVideoEncoder
