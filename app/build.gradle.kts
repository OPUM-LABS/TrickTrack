plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    id("com.google.devtools.ksp")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
        freeCompilerArgs.addAll("-opt-in=androidx.compose.material3.ExperimentalMaterial3Api")
    }
}

android {
    namespace = "ch.opum.tricktrack"
    // 37.2: Compose 1.13 (BOM 2026.12) needs at least 37.1 to compile against; targetSdk stays 37
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    ndkVersion = "29.0.14206865"
    defaultConfig {
        applicationId = "ch.opum.tricktrack"
        minSdk = 26
        targetSdk = 37
        versionCode = 35
        versionName = "2.7.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // The debug build under its own package for instrumented UI tests: they clear the app's data and
        // uninstall it afterwards, so they must never run on the owner's app. `./gradlew :app:connectedUitestAndroidTest`
        create("uitest") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".uitest"
            versionNameSuffix = "-uitest"
            matchingFallbacks += "debug"
        }
        // The release build (R8, shrunk resources) signed with the debug key under its own package, so it installs
        // next to the owner's app for manual checks and test drives without touching its trips. `./gradlew :app:installQa`
        create("qa") {
            initWith(getByName("release"))
            applicationIdSuffix = ".qa"
            versionNameSuffix = "-qa"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    // Instrumented tests build against the uitest package, never the owner's debug app.
    testBuildType = "uitest"
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    @Suppress("UnstableApiUsage")
    bundle {
        language {
            enableSplit = false
        }
    }
}

// testBuildType "uitest" (above) also moves the JVM unit tests there; keep them on debug (testDebugUnitTest).
androidComponents {
    beforeVariants(selector().withBuildType("debug")) { variant ->
        variant.hostTests[com.android.build.api.variant.HostTestBuilder.UNIT_TEST_TYPE]?.enable = true
    }
}

// Every release build's R8 mapping is kept in release-mappings/ (a clean deletes app/build).
apply(from = "release-mapping.gradle")

// Export Room database schemas so each version is recorded in git and migrations can be tested.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

androidComponents.onVariants { variant ->
    variant.outputs.forEach { output ->
        val outputImpl = output as com.android.build.api.variant.impl.VariantOutputImpl
        outputImpl.outputFileName.set("TrickTrack-v${android.defaultConfig.versionName}.apk")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.androidx.fragment.ktx)

    // Room
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.room.ktx)

    // DataStore
    implementation(libs.androidx.datastore.preferences)

    // Location
    implementation(libs.google.play.services.location)
    implementation(libs.kotlinx.coroutines.play.services)

    // Gson
    implementation(libs.google.code.gson)

    // WorkManager
    implementation(libs.androidx.work.runtime.ktx)
    androidTestImplementation(libs.androidx.work.testing)

    // DocumentFile
    implementation(libs.androidx.documentfile)

    // OkHttp
    implementation(libs.okhttp)

    // osmdroid (OpenStreetMap)
    implementation(libs.osmdroid.android)


    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

tasks.register<Copy>("syncPrivacyPolicy") {
    description = "Copies the root PRIVACY.md file into the app assets directory"
    group = "build"
    from("${rootDir}/PRIVACY.md")
    into("${projectDir}/src/main/assets")
}

tasks.named("preBuild") {
    dependsOn("syncPrivacyPolicy")
}