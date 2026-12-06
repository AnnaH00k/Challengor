# R8 rules for the release build. Google Mobile Ads, UMP, RevenueCat, CameraX and kotlinx.serialization
# ship their own consumer rules; these only cover what our own code needs.

# kotlinx.serialization: keep the generated serializers of our @Serializable classes (stored state,
# backup files and the type-safe navigation routes are looked up through them).
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class tech.hookin.challengor.** {
    *** Companion;
    static ** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class tech.hookin.challengor.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class tech.hookin.challengor.**$$serializer { *; }

# Readable stack traces in Play Console (upload mapping.txt, which bundleRelease includes automatically).
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# Ktor client (cloud sync): optional JVM classes it looks for but Android doesn't have.
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean
-dontwarn org.slf4j.impl.StaticLoggerBinder
