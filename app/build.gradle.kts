plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.headsup.assistant"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.headsup.assistant"
        minSdk = 29
        targetSdk = 35
        versionCode = 15
        versionName = "1.1.3"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    androidResources { noCompress += "task" }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.isReturnDefaultValues = true // Lets plain tests write to the log.
    }
    buildTypes {
        release {
            // Signed with the key in ~/.android/debug.keystore. An update installs only if that file is the same, so keep a copy.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation("com.alphacephei:vosk-android:0.3.75") { exclude(group = "net.java.dev.jna") }
    implementation("net.java.dev.jna:jna:5.18.1@aar")
    implementation("com.google.mediapipe:tasks-vision:0.10.26.1") {
        // Google's usage reporting. The small stand-in CCTDestination.kt keeps the library happy without it.
        exclude(group = "com.google.android.datatransport", module = "transport-backend-cct")
    }
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    // Lets the tests run the real speech model on a computer.
    testImplementation("com.alphacephei:vosk:0.3.45")
    testImplementation("net.java.dev.jna:jna:5.18.1")
    testImplementation("org.json:json:20240303")
}
