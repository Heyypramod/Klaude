# Klaude - The Uses Tracker

Android app and 5 × 2 home-screen widget for Claude usage. The first build uses sample 5h and 7d quotas.

Open the repository in Android Studio with JDK 17 and Android SDK 35. Sync Gradle, then run the `app` configuration on an Android device or emulator. To build from the command line, use `./gradlew :app:assembleDebug` or `gradlew.bat :app:assembleDebug` on Windows.

Demo mode runs offline. The vault tests use synthetic credentials and run on an Android emulator in CI. **Disconnect / Wipe Data** clears local usage and resets the widget to its disconnected state.
