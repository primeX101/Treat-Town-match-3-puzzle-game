import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Difficulty bot (implemented in M4). Run with: ./gradlew :tools:levelbot:run
plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

application {
    mainClass.set("com.adityamathur.treattown.levelbot.MainKt")
}

dependencies {
    implementation(project(":core:match3"))
}

tasks.named<JavaExec>("run") {
    workingDir = rootProject.projectDir
}
