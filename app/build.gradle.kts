plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.sumanpresi.photobackup"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.sumanpresi.photobackup"
        // Android 11+ is needed for MediaStore delete/trash requests.
        minSdk = 30
        targetSdk = 35
        // Every GitHub build gets a higher number, so a new APK always installs as an update.
        versionCode = 100 + (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0)
        versionName = "1.2.4"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Phones only: leaves out the x86 copies of native code (one-tap Eject's TLS library), saving about 6 MB.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    signingConfigs {
        // Test builds only: the standard public "android"/"android" debug key. It is NOT used
        // for the app you install day to day.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // The real app: your private key. It is never stored in this repository. GitHub Actions
        // writes it from the encrypted secret SIGNING_KEYSTORE_BASE64 into a temporary file and
        // passes its location and passwords in these environment variables.
        val releaseStore = System.getenv("SIGNING_STORE_FILE")
        if (!releaseStore.isNullOrBlank()) {
            create("release") {
                storeFile = file(releaseStore)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD") ?: System.getenv("SIGNING_STORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // Installs next to the real app as "photo-backup (test)" instead of replacing it.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-test"
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            // Shrinks the code and drops unused resources (mostly the thousands of unused icons in
            // material-icons-extended), which takes the APK from about 42 MB to a few MB.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            isDebuggable = false
            // Unsigned unless the private key is provided (see above); CI refuses to publish unsigned.
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.06.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material3:material3-window-size-class")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.work:work-runtime-ktx:2.11.2")
    implementation("androidx.exifinterface:exifinterface:1.4.2")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // Shizuku: when the user runs the free Shizuku app, the app ejects drives itself (data/eject).
    // One-tap Eject without Shizuku: the app's own ADB client (adb/ module) and its certificate builder.
    implementation(project(":adb"))
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.87")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.test:core:1.7.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Robolectric (used by a few unit tests) normally downloads a copy of Android while the tests run,
// outside Gradle, which fails whenever that download hiccups. Instead Gradle downloads it (and the
// CI cache keeps it), and Robolectric is told to use that file and never go online.
// Keep the version in step with the Robolectric version above and the sdk in robolectric.properties.
val robolectricAndroid: Configuration by configurations.creating
dependencies {
    robolectricAndroid("org.robolectric:android-all-instrumented:15-robolectric-13954326-i7")
}
tasks.withType<Test>().configureEach {
    val androidJars = robolectricAndroid
    inputs.files(androidJars)
    doFirst {
        systemProperty("robolectric.offline", "true")
        systemProperty("robolectric.dependency.dir", androidJars.singleFile.parentFile.absolutePath)
    }
}

