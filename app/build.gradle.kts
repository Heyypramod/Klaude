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
        versionCode = 6
        versionName = "0.4.2"
        testInstrumentationRunner = "com.klaude.security.VaultTestRunner"
        resValue("string", "app_name", "Klaude - The Usage Tracker")
    }
    sourceSets["main"].java.srcDir("../core/src/main/kotlin")
    // Mochi (character, behaviour, environment) is vendored from its own repository; see tools/sync_mochi.sh.
    sourceSets["main"].java.srcDir("../mochi/core/src/main/kotlin")
    sourceSets["main"].java.srcDir("../mochi/android/src/main/kotlin")
    sourceSets["main"].resources.srcDir("../mochi/assets/mochi/source")
    // Every release is signed with one permanent key, so a new version installs over the old one.
    // The key is committed encrypted (PKCS12, AES-256); CI unlocks it with the KLAUDE_SIGNING_PASSWORD
    // secret. Without the password (local builds, forks) the release APK is left unsigned.
    val signingPassword = System.getenv("KLAUDE_SIGNING_PASSWORD")?.takeIf { it.isNotBlank() }
    if (signingPassword != null) signingConfigs.create("klaude") {
        storeFile = rootProject.file("signing/klaude-release.p12")
        storeType = "pkcs12"
        storePassword = signingPassword
        keyAlias = "klaude"
        keyPassword = signingPassword
    }
    buildTypes {
        getByName("release") {
            if (signingPassword != null) signingConfig = signingConfigs.getByName("klaude")
        }
    }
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
