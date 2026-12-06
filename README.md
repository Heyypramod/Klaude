# Klaude

An Android home-screen widget for your real **Claude** and **Codex** usage limits, with **Mochi**, a small 2.5D companion who stands on your session bar.

- **Header:** the provider (Claude or Codex) and Mochi's three hearts.
- **Session:** a large session percentage, with the window's real name and reset countdown. Claude's short window is its **5-hour session**, never called "daily".
- **Mochi follows your work:** while your session usage is not changing, Mochi sleeps. When an import shows it rising, Mochi wakes and roams the platform. Hearts last 1 hour of use each (a third every 20 minutes) and 4 hours while Mochi rests or during your sleep hours.
- **Stage:** Mochi on the session bar, in front of a quiet sky with the real sun, moon and weather when you choose a location.
- **Weekly:** the weekly percentage, meter and reset countdown.
- **States:** clearly marked **stale** (with its age) or **no data**. Klaude never shows example numbers.
- **Theme:** System, Light or Dark, chosen in Settings and never from the time of day.
- **Sizes:** square 2×2, wide 4×2 and large 4×4.

Tap Mochi on the widget to pet him. In the app he is animated and responds to taps, double taps, strokes and long presses, plus Pet, Play, Hug, Coffee, Diet Coke and Focus buttons.

## Get your usage onto the widget

Klaude reads files you export. It does not sign in anywhere and does not sync automatically.

- **Claude:** set Claude Code's status line to `python /path/to/tools/export_usage.py /path/to/klaude-usage.json` ([status line docs](https://code.claude.com/docs/en/statusline)). If you already have a status line, add the exporter to it.
- **Codex:** after a Codex CLI session, run `python3 tools/export_codex_usage.py ~/klaude-codex.json`. The script reads the newest rate-limit snapshot from `~/.codex/sessions` and writes only quota fields.

Copy the file to your phone privately, then use **Import Claude file** or **Import Codex file** in Klaude. The files contain only percentages, window lengths, reset times and capture time. Numbers older than 30 minutes are shown as stale; expired windows disappear.

## Docs

- [Architecture](docs/architecture.md)
- [Behaviours](docs/behaviours.md): all 59 states and when each appears
- [Happiness](docs/happiness.md)
- [Environment](docs/environment.md): sun, moon, weather, location
- [Privacy and security](docs/privacy.md)
- [Test report](docs/test-report.md)
- [Known limitations](docs/limitations.md)
- [Screenshots](docs/screenshots/): before and after

## Development

Build with JDK 17 and Android SDK 35: `./gradlew :app:assembleDebug`. No third-party libraries are used.

The Android CI workflow does the following on an API 35 emulator:
- builds debug and release APKs
- fails if the app requests any permission other than `INTERNET` and the optional `ACCESS_COARSE_LOCATION`
- runs the on-device tests in `VaultTestRunner`
- renders every widget size, theme and data state
- screenshots the app and records a screen video

The vendored character library in `mochi/` is updated with `tools/sync_mochi.sh /path/to/mochi`.

## Support

Settings lists PayPal, Ko-fi, the website, Instagram and GitHub. Klaude and Mochi are free; no character or animation is paid.
