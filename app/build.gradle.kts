plugins {
    id("com.android.application") version "8.8.2"
    id("org.jetbrains.kotlin.android") version "2.1.10"
}
// Two editions from the same sources: the full app, and Lite (-Pklaude.lite=true) without the
// notification-access service used for music detection. A property, not product flavours, so the
// locked dependency configurations stay the same.
val lite = providers.gradleProperty("klaude.lite").map { it == "true" }.getOrElse(false)

android {
    namespace = "com.klaude"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.klaude"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "0.3.0"
        testInstrumentationRunner = "com.klaude.security.VaultTestRunner"
        if (lite) {
            applicationIdSuffix = ".lite"
            resValue("string", "app_name", "Klaude Lite - The Usage Tracker")
            resValue("string", "edition", "lite")
        } else {
            resValue("string", "app_name", "Klaude - The Usage Tracker")
            resValue("string", "edition", "full")
        }
    }
    if (lite) {
        // Build-type manifests win over main: this one removes the music listener service.
        sourceSets["debug"].manifest.srcFile("src/lite/AndroidManifest.xml")
        sourceSets["release"].manifest.srcFile("src/lite/AndroidManifest.xml")
    }
    sourceSets["main"].java.srcDir("../core/src/main/kotlin")
    // Mochi (character, behaviour, environment) is vendored from its own repository; see tools/sync_mochi.sh.
    sourceSets["main"].java.srcDir("../mochi/core/src/main/kotlin")
    sourceSets["main"].java.srcDir("../mochi/android/src/main/kotlin")
    sourceSets["main"].resources.srcDir("../mochi/assets/mochi/source")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencyLocking {
    lockAllConfigurations()
    lockMode.set(LockMode.STRICT)
}
kotlin {
    jvmToolchain(17)
}
