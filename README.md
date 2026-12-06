# Klaude - The Uses Tracker

Android app and 5 × 2 home-screen widget for Claude usage. The published v0.1.0 preview used sample quotas. Current development builds show usage as unavailable until a supported live source is connected.

Open the repository in Android Studio with JDK 17 and Android SDK 35. Sync Gradle, then run the `app` configuration on an Android device or emulator. To build from the command line, use `./gradlew :app:assembleDebug` or `gradlew.bat :app:assembleDebug` on Windows.

Development builds run offline. Debug builds offer synthetic quotas and frame playback under Choose widget appearance. The home-screen widget never sends preview quotas to the launcher. The vault tests use synthetic credentials and run on an Android emulator in CI. **Disconnect / Wipe Data** clears local usage and resets the widget to its disconnected state.
