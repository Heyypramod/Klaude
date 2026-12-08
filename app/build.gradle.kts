plugins {
    id("com.android.application") version "8.8.2"
    id("org.jetbrains.kotlin.android") version "2.1.10"
}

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
        resValue("string", "app_name", "Klaude - The Usage Tracker")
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
