package tech.hookin.challengor.data

/** The JVM has no built-in H.264 encoder; desktop users play timelapses in the app only. */
actual fun provideVideoEncoder(): VideoEncoder = NoVideoEncoder
