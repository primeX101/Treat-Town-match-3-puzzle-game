# Treat Town R8 rules. Library rules (Compose, Hilt, kotlinx.serialization) ship with the
# libraries themselves. App-specific keep rules are added in M9 (release hardening).

# Keep line numbers for readable Crashlytics stack traces (Crashlytics arrives in M8).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
