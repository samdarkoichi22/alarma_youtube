# ProGuard / R8 rules for YTMAlarm

# --- App Entry Points & Android Components ---
-keep class com.ytmalarm.app.YtmAlarmApplication { *; }
-keep class com.ytmalarm.app.MainActivity { *; }
-keep class com.ytmalarm.app.ui.ringing.AlarmRingingActivity { *; }
-keep class com.ytmalarm.app.service.AlarmPlaybackService { *; }
-keep class com.ytmalarm.app.service.AlarmReceiver { *; }
-keep class com.ytmalarm.app.service.BootReceiver { *; }

# --- Room ---
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.ytmalarm.app.core.database.** { *; }
-dontwarn androidx.room.paging.**

# --- Hilt / Dagger ---
-keep @dagger.hilt.android.HiltAndroidApp class * { *; }
-keep @dagger.hilt.android.AndroidEntryPoint class * { *; }
-keep @dagger.hilt.android.lifecycle.HiltViewModel class * { *; }
-keep class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keepclassmembers class * {
    @javax.inject.Inject <init>(...);
    @javax.inject.Inject <fields>;
    @javax.inject.Inject <methods>;
}
-keep class **_HiltModules* { *; }
-keep class **_Factory { *; }
-keep class **_MembersInjector { *; }
-keep class dagger.hilt.** { *; }
-dontwarn dagger.hilt.**

# --- Kotlinx Serialization & Type-Safe Navigation ---
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.ytmalarm.app.ui.navigation.**$$serializer { *; }
-keepclassmembers class com.ytmalarm.app.ui.navigation.** {
    *** Companion;
}
-keepclasseswithmembers class com.ytmalarm.app.ui.navigation.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.ytmalarm.app.core.security.**$$serializer { *; }
-keepclassmembers class com.ytmalarm.app.core.security.** {
    *** Companion;
}

# --- Media3 / ExoPlayer ---
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# --- InnerTubeX + QuackJS + Ktor + OkHttp ---
-keep class com.metrolist.innertube.** { *; }
-dontwarn com.metrolist.innertube.**
-keep class com.whl.quickjs.** { *; }
-keepclasseswithmembers class com.whl.quickjs.** {
    native <methods>;
}
-dontwarn com.whl.quickjs.**
-keep class io.ktor.** { *; }
-dontwarn io.ktor.**
-dontwarn kotlinx.atomicfu.**
-dontwarn org.slf4j.**
-dontwarn okhttp3.**
-dontwarn okio.**

# --- Google Tink (Keystore AES-GCM) ---
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
