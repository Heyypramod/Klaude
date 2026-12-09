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
    // Every release is signed with one permanent key, so a new version installs over the old one. The key
    // is never in the repository: CI writes it from the KLAUDE_KEYSTORE_B64 secret to a temporary file
    // (KLAUDE_KEYSTORE_FILE) and unlocks it with KLAUDE_SIGNING_PASSWORD. Without them the release APK is unsigned.
    val keystoreFile = System.getenv("KLAUDE_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }?.let { file(it) }?.takeIf { it.isFile }
    val signingPassword = System.getenv("KLAUDE_SIGNING_PASSWORD")?.takeIf { it.isNotBlank() }?.takeIf { keystoreFile != null }
    if (signingPassword != null) signingConfigs.create("klaude") {
        storeFile = keystoreFile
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
