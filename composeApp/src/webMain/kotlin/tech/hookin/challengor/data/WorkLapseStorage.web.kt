package tech.hookin.challengor.data

/** The web version records no work timelapses. */
actual fun provideWorkLapseStorage(): WorkLapseStorage = NoWorkLapseStorage
