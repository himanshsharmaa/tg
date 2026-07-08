# ProGuard rules for UNCLE App

# ==================== Kotlin ====================
-keepattributes *Annotation*
-keepattributes Signature
-keepattributes InnerClasses
-keepattributes EnclosingMethod

# ==================== Hilt ====================
-keepnames @dagger.hilt.android.lifecycle.HiltViewModel class * extends androidx.lifecycle.ViewModel

# ==================== Room ====================
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# ==================== Retrofit ====================
-keepattributes Exceptions
-keepclasseswithmembers class * {
    @retrofit2.http.* <methods>;
}
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response

# ==================== OkHttp ====================
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**

# ==================== Gson ====================
-keepattributes Signature
-keepattributes *Annotation*
-dontwarn sun.misc.**
-keep class com.google.gson.** { *; }
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer
-keepclassmembers,allowobfuscation class * {
  @com.google.gson.annotations.SerializedName <fields>;
}

# ==================== Domain models (keep for JSON) ====================
-keep class com.astr.uncle.domain.models.** { *; }
-keep class com.astr.uncle.data.remote.dto.** { *; }

# ==================== SQLCipher ====================
-keep class net.sqlcipher.** { *; }
-keep class net.sqlcipher.database.** { *; }

# ==================== OSMDroid ====================
-keep class org.osmdroid.** { *; }

# ==================== CameraX ====================
-keep class androidx.camera.** { *; }

# ==================== WorkManager ====================
-keep class * extends androidx.work.Worker
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# ==================== Coroutines ====================
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembernames class kotlinx.** {
    volatile <fields>;
}

# ==================== Timber ====================
-assumenosideeffects class timber.log.Timber {
    public static *** v(...);
    public static *** d(...);
    public static *** i(...);
}

# ==================== Security ====================
-keep class androidx.security.crypto.** { *; }

# ==================== Compose ====================
-keep class androidx.compose.** { *; }

# ==================== Coil ====================
-keep class coil3.** { *; }

# ==================== Suppress warnings ====================
-dontwarn java.lang.invoke.**
-dontwarn **$$serializer
