plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// The Firebase config (app/google-services.json) is downloaded from the console and kept out of git. Without it the
// app still builds and runs fully, with no Firebase: the plugin is only applied when the file is there.
if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")

android {
    namespace = "site.hammerlimbo.unhinged"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "site.hammerlimbo.unhinged"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        // Builds made on a computer prove themselves to App Check with a debug token; the Play build uses Play Integrity.
        buildConfigField("boolean", "APP_CHECK_DEBUG", "true")
    }

    buildTypes {
        release {
            buildConfigField("boolean", "APP_CHECK_DEBUG", "false")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // The release build, signed with the debug key, for measuring speed on a phone before a release key exists.
        // A debug build of Compose is several times slower than what users get, so frame timing is read from this.
        create("perf") {
            initWith(getByName("release"))
            buildConfigField("boolean", "APP_CHECK_DEBUG", "true")
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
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

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // Screenshot tests write PNGs of each screen to build/shots, rendered on the JVM with no device.
                it.systemProperty("roborazzi.test.record", "true")
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                it.maxHeapSize = "3g"
            }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    // Installs the ahead-of-time compile profiles that Compose ships, so the first runs are not interpreted.
    implementation(libs.androidx.profileinstaller)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.appcheck.playintegrity)
    implementation(libs.firebase.ai)
    // On-device inference through Firebase AI Logic. Not in the Firebase BoM, so it carries its own version.
    implementation(libs.firebase.ai.ondevice)
    // The debug provider is in every build type but only installed when APP_CHECK_DEBUG is true.
    implementation(libs.firebase.appcheck.debug)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    debugImplementation(libs.compose.ui.test.manifest)
}
