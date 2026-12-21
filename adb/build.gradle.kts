// ADB client used by the built-in eject (app/.../data/eject/AdbEject.kt).
// Sources copied unchanged from two open-source projects, see adb/README.md and adb/licenses/.
plugins {
    id("com.android.library")
}

android {
    namespace = "io.github.muntashirakon.adb"
    compileSdk = 36
    defaultConfig {
        minSdk = 30
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.annotation:annotation:1.9.1")
    api("org.bouncycastle:bcprov-jdk15to18:1.87")
    // TLS 1.3 and the key export that Android's Wireless debugging pairing needs, without hidden APIs.
    api("org.conscrypt:conscrypt-android:2.10.0")
}
