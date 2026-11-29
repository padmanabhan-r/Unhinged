import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// The Firebase config (app/google-services.json) is downloaded from the console and kept out of git. Without it the
// app still builds and runs fully, with no Firebase: the plugin is only applied when the file is there.
if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")

// The upload key and its password live outside the repo. Point UNHINGED_SIGNING at the properties file,
// or keep it at the default path below; without it, release builds are left unsigned.
val signingFile = file(System.getenv("UNHINGED_SIGNING") ?: "${System.getProperty("user.home")}/.config/hammerlimbo/keys/unhinged-upload.properties")
val signing = Properties().apply { if (signingFile.exists()) signingFile.inputStream().use { load(it) } }

// The shared test lines and the held-out lines, bundled for the reader check under Developer details.
abstract class TestLines : DefaultTask() {
    @get:InputFiles abstract val lines: ConfigurableFileCollection
    @get:OutputDirectory abstract val out: DirectoryProperty

    @TaskAction
    fun copy() {
        val dir = out.get().asFile
        dir.deleteRecursively()
        dir.mkdirs()
        lines.forEach { it.copyTo(File(dir, it.name), overwrite = true) }
    }
}
val testLines = tasks.register<TestLines>("testLines") {
    lines.from(rootProject.file("../shared/shorthand-cases.json"), rootProject.file("../shared/heldout-cases.json"))
}
androidComponents {
    onVariants { v -> v.sources.assets?.addGeneratedSourceDirectory(testLines, TestLines::out) }
}

android {
    namespace = "site.hammerlimbo.unhinged"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "site.hammerlimbo.unhinged"
        minSdk = 26
        targetSdk = 36
        versionCode = 36
        versionName = "0.4.13"
        // Builds made on a computer prove themselves to App Check with a debug token; the Play build uses Play Integrity.
        buildConfigField("boolean", "APP_CHECK_DEBUG", "true")
    }

    signingConfigs {
        if (signing.isNotEmpty()) {
            create("upload") {
                storeFile = file(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            if (signing.isNotEmpty()) signingConfig = signingConfigs.getByName("upload")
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
    implementation(libs.androidx.core.splashscreen)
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
    implementation(libs.firebase.perf)
    implementation(libs.firebase.config)
    // The cloud copy, off until the person turns it on, and the reports they send: anonymous sign-in and Firestore.
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    // On-device inference through Firebase AI Logic. Not in the Firebase BoM, so it carries its own version.
    implementation(libs.firebase.ai.ondevice)
    // Signing in with Google, offered and never required: Google's account sheet through Credential Manager.
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)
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
