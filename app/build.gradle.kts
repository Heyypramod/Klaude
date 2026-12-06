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
        versionCode = 2
        versionName = "0.2.0-rc1"
        testInstrumentationRunner = "com.klaude.security.VaultTestRunner"
    }
    sourceSets["main"].java.srcDir("../core/src/main/kotlin")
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
