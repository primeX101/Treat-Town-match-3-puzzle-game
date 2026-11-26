# Treat Town R8 rules.
#
# Compose, Hilt, kotlinx.serialization (progress, levels, navigation routes), WorkManager,
# Play Billing, Google Mobile Ads, UMP and Firebase all ship their own consumer rules, so the
# app needs no broad -keep rules. Verified in M9 by playing the minified release build
# (home, story, level, win/fail, shop, settings, reminders worker) without crashes.

# Readable Crashlytics stack traces (the mapping file de-obfuscates names).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Pre-level boosters travel through the navigation route as enum names
# (SpecialType.valueOf); keep enum entry names stable for that lookup.
-keepclassmembers enum com.adityamathur.treattown.core.match3.SpecialType {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
