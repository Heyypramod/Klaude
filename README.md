# Klaude

An Android home-screen companion for the Claude 5h and 7d usage windows. Choose a 2 � 2, 4 � 2, or 4 � 4 widget. The wide layout also resizes to 5 � 2. Light and dark palettes follow the device.

## Get your usage onto the widget

Sign in using Anthropic�s official Claude Code client. Configure its status line to run `python /path/to/export_usage.py /path/to/klaude-usage.json`, using the included [exporter](tools/export_usage.py). Choose an existing private output directory. If you already use a status line, integrate the exporter with your existing script. After an API response, transfer the quota file privately to your Android device and select **Import quota file** in Klaude. Repeat to update usage. The file contains only percentages, reset times, and capture time. Expired windows disappear on refresh. [Claude Code status line documentation](https://code.claude.com/docs/en/statusline)

## Pet and sky

Tap the widget pet, or stroke it in the appearance preview. The pet�s energy changes across the day. Weekends add a cap, and Settings enables a portable speaker. The optional local sky uses ipapi.co for IP geolocation and [Open-Meteo](https://open-meteo.com/) for weather and sunrise/sunset. It requests no Android location permission. The lunar phase is approximate.

## Development

Build with JDK 17 and SDK 35 using `./gradlew :app:assembleDebug`. The Android CI workflow validates the Keystore vault, quota boundary and widget rendering on an API 35 emulator. The screenshots use illustrative quota exports. Disconnect / Wipe Data clears the local vault and pet settings.
## Release candidate gallery

These Android emulator captures show a quota import with illustrative values.

![Wide widget in light mode](https://github.com/Heyypramod/Klaude/releases/download/v0.2.0-rc1/wide-light.png)
![Wide widget in dark mode](https://github.com/Heyypramod/Klaude/releases/download/v0.2.0-rc1/wide-dark.png)

[Download the Android candidate and all eight images](https://github.com/Heyypramod/Klaude/releases/tag/v0.2.0-rc1). The 1080 × 1350 portrait is sized for social posts.
