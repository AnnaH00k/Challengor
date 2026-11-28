package tech.hookin.challengor.data

/** Browsers may clear their storage at any time, so photos are kept to the apps. */
actual fun providePhotoStorage(): PhotoStorage = NoPhotoStorage
