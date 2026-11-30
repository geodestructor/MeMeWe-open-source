# ── Optimización ─────────────────────────────────────────────────────────────
-optimizationpasses 5
-dontusemixedcaseclassnames
-dontskipnonpubliclibraryclasses
-verbose
-repackageclasses 'x'

# ── Solo mantener lo mínimo necesario para Android ───────────────────────────
# Solo los nombres de Activities/Fragments que el sistema necesita resolver
-keep public class com.destructor_0_0.memewe.MainActivity { public <init>(); }
-keep public class com.destructor_0_0.memewe.LoadingActivity { public <init>(); }
-keep public class com.destructor_0_0.memewe.DownloadActivity { public <init>(); }
-keep public class com.destructor_0_0.memewe.NotificationReceiver { *; }
-keep public class com.destructor_0_0.memewe.NotificationHelper { *; }
-keep class com.destructor_0_0.memewe.SWEGenerator { *; }

# Fragments necesitan constructor vacío
-keep public class * extends androidx.fragment.app.Fragment {
    public <init>();
}

# ── NO exponer lógica interna ─────────────────────────────────────────────────
# Elimina la regla que exponía static members de todos los generators

# ── Eliminar logs en release ──────────────────────────────────────────────────
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
}

# ── Ofuscación de strings ─────────────────────────────────────────────────────
-adaptclassstrings
#-adaptresourcefilenames

# ── Ocultar source en stack traces ────────────────────────────────────────────
-renamesourcefileattribute SourceFile
-keepattributes SourceFile,LineNumberTable

# ── Kotlin mínimo necesario ───────────────────────────────────────────────────
-keep class kotlin.Metadata { *; }
-dontwarn kotlin.**
-keepclassmembers class **$WhenMappings { <fields>; }

# ── Coroutines ────────────────────────────────────────────────────────────────
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.**

# ── JSON ──────────────────────────────────────────────────────────────────────
-keep class org.json.** { *; }

# ── AndroidX mínimo ───────────────────────────────────────────────────────────
-dontwarn androidx.**
-keep class androidx.core.app.** { *; }
-keep class androidx.appcompat.app.** { *; }

# ── AdMob ────────────────────────────────────────────────────────────────────
-keep class com.google.android.gms.ads.** { *; }
-dontwarn com.google.android.gms.ads.**
-keep class com.destructor_0_0.memewe.BuildConfig { *; }

# ── Diccionario de ofuscación custom ─────────────────────────────────────────
-obfuscationdictionary ../proguard-dict.txt
-classobfuscationdictionary ../proguard-dict.txt
-packageobfuscationdictionary ../proguard-dict.txt