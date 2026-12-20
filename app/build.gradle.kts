import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    // No kotlin-android plugin: AGP 9 has built-in Kotlin support.
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val robolectricRuntime: Configuration by configurations.creating
val robolectricDir = layout.buildDirectory.dir("robolectric-sdk")
val robolectricSdk = tasks.register<Copy>("robolectricSdk") {
    from(robolectricRuntime)
    into(robolectricDir)
}

android {
    namespace = "in.paadraksha.app"
    // Android 17 (API 37), minor release 1: required by the current Compose libraries.
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    sourceSets.getByName("test").kotlin.srcDir("src/sharedTest/kotlin")
    sourceSets.getByName("androidTest").kotlin.srcDir("src/sharedTest/kotlin")

    defaultConfig {
        applicationId = "in.paadraksha.app"
        // Device flow tests exercise automatic saving. Keep their database separate.
        if (providers.gradleProperty("isolatedScreeningTest").orNull == "true") {
            applicationIdSuffix = ".screeningqa"
        }
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Use native LiteRT on both phone and emulator. ARM translation can crash during JNI init.
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Hackathon build: signed with the local Android debug key (~/.android/debug.keystore),
            // so it installs side-by-side without a real release key. Not for store upload.
            signingConfig = signingConfigs.getByName("debug")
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

    androidResources {
        // .tflite models must not be compressed so they can be memory-mapped.
        noCompress += "tflite"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // Robolectric (Compose scenario tests + Roborazzi screenshots) needs merged resources.
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Roborazzi without its Gradle plugin: always record. Screens are copied to /screenshots.
            it.systemProperty("roborazzi.test.record", "true")
            it.systemProperty("paadraksha.root", rootDir.absolutePath)
            it.maxHeapSize = "3g"
            // Robolectric's own downloader times out here; Gradle resolves the SDK jar instead.
            it.dependsOn(robolectricSdk)
            it.systemProperty("robolectric.offline", "true")
            it.systemProperty("robolectric.dependency.dir", robolectricDir.get().asFile.absolutePath)
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)

    implementation(libs.coroutines.android)

    implementation(libs.litert)
    implementation(libs.litertlm)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation("androidx.test:runner:1.7.0")
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    robolectricRuntime("org.robolectric:android-all-instrumented:15-robolectric-14663667-2-i7") { isTransitive = false }
}
