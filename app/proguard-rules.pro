# HycoHyco Proguard & R8 Rules

# 1. Kotlin Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
    @kotlinx.serialization.Serializable <fields>;
}
-keepclassmembers class * {
    *** Companion;
}
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,allowobfuscation,allowshrinking @kotlinx.serialization.Serializable class com.github.stm7128.hycohyco.** { *; }
-keep,allowobfuscation,allowshrinking class com.github.stm7128.hycohyco.data.api.** { *; }
-keep,allowobfuscation,allowshrinking class com.github.stm7128.hycohyco.data.model.** { *; }
-keep,allowobfuscation,allowshrinking class com.github.stm7128.hycohyco.data.backup.** { *; }

# 2. Ktor Client & OkHttp（公式 META-INF/proguard/ktor.pro を自動適用）
-keep class io.ktor.serialization.kotlinx.json.KotlinxSerializationJsonExtensionProvider { <init>(); }
-dontwarn io.ktor.**
-dontwarn okhttp3.**
-dontwarn okio.**

# 3. AndroidX Media3 / ExoPlayer（公式 AAR 内 proguard.txt を自動適用）
-dontwarn androidx.media3.**

# 4. AndroidX Room / WorkManager / Glance (R8 9.1 で <init>() が削除されるクラッシュを防止)
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
-keep public class * extends androidx.glance.appwidget.action.ActionCallback {
    <init>();
}

# 5. Shizuku / Shevery UserService（Class.forName による動的生成を保持）
-keep class com.github.stm7128.hycohyco.data.update.ShizukuInstallUserService { *; }
-keep class com.github.stm7128.hycohyco.data.update.IApkInstallUserService** { *; }
-dontwarn rikka.shizuku.**
-dontwarn com.hamondev.shevery.api.**
