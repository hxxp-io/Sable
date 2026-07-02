# Sable ProGuard / R8 rules (release).

# ── SQLCipher (net.zetetic:sqlcipher-android) ──────────────────────────────────
# The library uses JNI; keep its classes and native method bindings so R8 doesn't strip them.
-keep class net.zetetic.database.** { *; }
-keep class net.zetetic.database.sqlcipher.** { *; }
-dontwarn net.zetetic.database.**
-keepclasseswithmembernames class * {
    native <methods>;
}

# ── AndroidX SQLite support ────────────────────────────────────────────────────
-keep class androidx.sqlite.db.** { *; }
-dontwarn androidx.sqlite.**

# ── Room ───────────────────────────────────────────────────────────────────────
# Room's generated code is handled by R8 automatically; keep entity no-arg needs are covered by
# the generated implementations. No manual entity keeps required for a standard setup.

# ── App ──────────────────────────────────────────────────────────────────────
-keep class com.example.sable.SableApplication { *; }

# Kotlin metadata is preserved by the R8 default rules; nothing extra needed here.
