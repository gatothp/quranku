# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified in the AGP default file.

# Keep data model classes used with kotlinx.serialization / JSON parsing
-keep class com.quranku.app.data.** { *; }
-keep class com.quranku.app.domain.** { *; }

# Kotlin coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# Coil
-dontwarn okhttp3.**
-dontwarn okio.**
