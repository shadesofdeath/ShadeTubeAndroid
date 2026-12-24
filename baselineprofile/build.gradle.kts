// Generates the app's Baseline Profile and measures startup with and without it. Needs a connected device or emulator
// (Android 9+, preferably 13+ and in English, since the journeys find buttons by their text):
//   gradlew :app:generateReleaseBaselineProfile      writes app/src/main/generated/baselineProfiles/
//   gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest   runs StartupBenchmark
plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "com.app.shadetube.baselineprofile"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        minSdk = 28
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    targetProjectPath = ":app"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

baselineProfile {
    useConnectedDevices = true
}

dependencies {
    implementation(libs.androidx.junit)
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.androidx.uiautomator)
}
