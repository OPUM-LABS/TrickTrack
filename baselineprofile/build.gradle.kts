// Generates the app's baseline profile and measures its start-up on a device or emulator. Not part of normal builds.
//   ./gradlew :app:generateBaselineProfile     writes app/src/main/generated/baselineProfiles (check it in)
//   ./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest     start-up with and without the profile
// Both install ch.opum.tricktrack.benchmark, never the owner's app.
plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.androidx.baselineprofile)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

android {
    namespace = "ch.opum.tricktrack.baselineprofile"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    defaultConfig {
        minSdk = 28
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Benchmarks on the emulator are only a rough guide; without this they refuse to run there.
        testInstrumentationRunnerArguments["androidx.benchmark.suppressErrors"] = "EMULATOR"
        // The package the app's benchmark build types run under (app/build.gradle.kts).
        testInstrumentationRunnerArguments["targetAppId"] = "ch.opum.tricktrack.benchmark"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    targetProjectPath = ":app"
}

baselineProfile {
    // The emulator that is running; no Gradle-managed device.
    useConnectedDevices = true
}

dependencies {
    implementation(libs.androidx.junit)
    implementation(libs.androidx.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}
