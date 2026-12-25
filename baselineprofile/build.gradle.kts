/*
 * The Baseline Profile recorder.
 *
 * A test-only module, never shipped: it installs the app's `prodBenchmark` build
 * on a device, drives three journeys the way a listener does, and writes down
 * which methods ran. The release then compiles exactly those ahead of time
 * instead of the wildcard over our own packages that `app/src/main/baseline-prof.txt`
 * used to carry — that wildcard cannot tell the compiler which methods sit on the
 * scroll path, so it optimised everything a little instead of the hot path a lot.
 *
 * Run it with: ./gradlew :app:generateProdBaselineProfile
 * It needs a device or emulator on API 28 or newer; CI boots one for it.
 */
plugins {
    id("com.android.test")
    id("org.jetbrains.kotlin.android")
    // The wrapper plugin picks its side from the module type: consumer on an
    // application module, producer on a test module. This one is the producer,
    // which is what turns the recorder into a task :app can call.
    id("androidx.baselineprofile")
}

android {
    namespace = "com.music.bitchord.baselineprofile"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    targetProjectPath = ":app"
    // The recorder instruments itself and drives the app as a separate process,
    // which is what lets it measure the release build rather than debug it.
    experimentalProperties["android.experimental.self-instrumenting"] = true

    // The app is flavoured (dev/prod); a test module has to answer the same
    // dimension to be built against one of them.
    flavorDimensions += "env"
    productFlavors {
        create("prod") { dimension = "env" }
    }

    buildTypes {
        create("benchmark") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    // Only the phone app is measured here.
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.test.ext:junit:1.2.1")
    implementation("androidx.test.espresso:espresso-core:3.6.1")
    implementation("androidx.test.uiautomator:uiautomator:2.3.0")
    implementation("androidx.benchmark:benchmark-macro-junit4:1.5.0")
}

// Where the recorded profile lands is the consumer's setting, so it sits on :app
// beside the plugin that owns it. A producer module has no such switch: applying
// `baselineProfile` here only wires the recorder, and the DSL does not exist in
// this module (the first run proved that - "Unresolved reference: baselineProfile").
