import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.baselineprofile)
}

// Firebase (Analytics, Crashlytics, Remote Config) switches on when you add
// app/google-services.json (never committed). Without it the app runs on local defaults.
val hasFirebaseConfig = file("google-services.json").exists()
if (hasFirebaseConfig) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
}

// Secrets and production IDs: local.properties (or ~/.gradle/gradle.properties), never git.
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun secret(key: String): String? = localProps.getProperty(key) ?: providers.gradleProperty(key).orNull

// Google's public TEST ad IDs: always used in debug, and in release until real ones are set.
val testAdmobAppId = "ca-app-pub-3940256099942544~3347511713"
val testRewardedId = "ca-app-pub-3940256099942544/5224354917"
val testInterstitialId = "ca-app-pub-3940256099942544/1033173712"

val releaseSigned = secret("release.storeFile") != null

// A signed release is meant for Play: refuse to build it with Google's test ad IDs.
gradle.taskGraph.whenReady {
    val buildsRelease = allTasks.any { it.project == project && (it.name == "bundleRelease" || it.name == "assembleRelease") }
    val missing = listOf("admob.appId", "admob.rewardedId", "admob.interstitialId").filter { secret(it) == null }
    if (buildsRelease && releaseSigned && missing.isNotEmpty()) {
        throw GradleException("Signed release needs ${missing.joinToString()} in local.properties (see docs/PLAY_STORE_CHECKLIST.md).")
    }
}

android {
    namespace = "com.adityamathur.treattown"
    compileSdk = 36

    defaultConfig {
        // Play never allows changing this after the first upload.
        applicationId = "com.adityamathur.treattown"
        minSdk = 24
        targetSdk = 36
        // Raise versionCode by 1 for every upload to Play.
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Public (not secret) links for Settings, from gradle.properties.
        val privacyUrl = providers.gradleProperty("treattown.privacyPolicyUrl").getOrElse("https://example.com/treat-town/privacy")
        val supportEmail = providers.gradleProperty("treattown.supportEmail").getOrElse("support@example.com")
        buildConfigField("String", "PRIVACY_POLICY_URL", "\"$privacyUrl\"")
        buildConfigField("String", "SUPPORT_EMAIL", "\"$supportEmail\"")
        // Play Console > Monetize > Monetization setup > Licensing: verifies purchase signatures.
        buildConfigField("String", "PLAY_LICENSE_KEY", "\"${secret("play.licenseKey") ?: ""}\"")
        buildConfigField("boolean", "FIREBASE_CONFIGURED", hasFirebaseConfig.toString())
    }

    // Upload key from local.properties (never committed). Without it, release builds are
    // unsigned: fine for checking R8, not for Play. See docs/PLAY_STORE_CHECKLIST.md.
    signingConfigs {
        create("release") {
            secret("release.storeFile")?.let { path ->
                storeFile = rootProject.file(path)
                storePassword = secret("release.storePassword")
                keyAlias = secret("release.keyAlias")
                keyPassword = secret("release.keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            manifestPlaceholders["admobAppId"] = testAdmobAppId
            buildConfigField("String", "AD_REWARDED_ID", "\"$testRewardedId\"")
            buildConfigField("String", "AD_INTERSTITIAL_ID", "\"$testInterstitialId\"")
        }
        release {
            val appId = secret("admob.appId")
            if (appId == null) logger.warn("admob.appId is not set: this release build uses Google TEST ads (see docs/NOTES.md).")
            manifestPlaceholders["admobAppId"] = appId ?: testAdmobAppId
            buildConfigField("String", "AD_REWARDED_ID", "\"${secret("admob.rewardedId") ?: testRewardedId}\"")
            buildConfigField("String", "AD_INTERSTITIAL_ID", "\"${secret("admob.interstitialId") ?: testInterstitialId}\"")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (releaseSigned) signingConfig = signingConfigs.getByName("release")
            // Readable native crash stacks in Play Console (the two tiny AndroidX .so files).
            ndk { debugSymbolLevel = "SYMBOL_TABLE" }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    testOptions {
        unitTests.all { it.useJUnitPlatform() }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core:match3"))
    implementation(project(":core:data"))
    implementation(project(":feature:game"))
    implementation(project(":feature:meta"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.work.runtime)

    // M8: Firebase, ads with consent, billing, Play review and updates.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.config)
    implementation(libs.play.services.ads)
    implementation(libs.ump)
    implementation(libs.play.billing)
    implementation(libs.play.review)
    implementation(libs.play.app.update)
    implementation(libs.kotlinx.coroutines.play.services)

    // M9: Baseline Profile (generated by :baselineprofile) installed even outside Play.
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
