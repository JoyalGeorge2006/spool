pluginManagement {
    repositories {
        google()
        // Google's own mirror of Maven Central. Central rate-limits the shared
        // CI runners (HTTP 429 during configuration, which fails the build before
        // anything compiles), and this is the same artifacts from a host that
        // does not. The originals stay below it: anything the mirror does not
        // carry falls through to them.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Google's own mirror of Maven Central. Central rate-limits the shared
        // CI runners (HTTP 429 during configuration, which fails the build before
        // anything compiles), and this is the same artifacts from a host that
        // does not. The originals stay below it: anything the mirror does not
        // carry falls through to them.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        mavenCentral()
        // NewPipeExtractor is published via JitPack.
        maven("https://jitpack.io")
    }
}

rootProject.name = "BitChord"
include(":shared")
include(":sharedUi")

// The Android module only when there is an SDK to build it against. A machine
// set up for the desktop alone has none, and including it there fails at
// configuration time — before the desktop module it has nothing to do with can
// build at all.
// Read as a Properties file, not line by line: Android Studio writes the path
// escaped (`C\:\Users\...` on Windows), and only Properties undoes that.
val androidSdk: String? = file("local.properties")
    .takeIf { it.isFile }
    ?.let { f -> java.util.Properties().apply { f.inputStream().use(::load) } }
    ?.getProperty("sdk.dir")
    ?.trim()
    ?: System.getenv("ANDROID_HOME")
    ?: System.getenv("ANDROID_SDK_ROOT")

if (androidSdk != null && file(androidSdk).isDirectory) {
    include(":app")
    // The Baseline Profile recorder: a test-only module that drives the app on a
    // device and writes the profile the release compiles against. Android-only,
    // like the app it targets.
    include(":baselineprofile")
    // :tv and :wearos left out for this compile run on a 2 GB box.
} else {
    logger.lifecycle("No Android SDK found — building the desktop targets only.")
}
