package tech.hookin.challengor.data

/** The desktop app records no work timelapses. */
actual fun provideWorkLapseStorage(): WorkLapseStorage = NoWorkLapseStorage
