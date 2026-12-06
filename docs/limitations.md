# Known limitations and remaining issues

This page lists what is not done, not verified or deliberately left out. The [test report](test-report.md) says which of these were checked and how.

## Character art
- **No production art pack.** `Mochi_Production_Pack.zip` was never available while this was built. Mochi is drawn by a procedural 2.5D rig in the Mochi library: layered body, face, accessories and shading, based on the Figma file. The exported sprites in `mochi/assets/mochi/` are rendered from that rig. A hand-drawn pack can replace them later.
- **No exact beat sync.** Dancing uses a fixed tempo. Klaude reads only the media session's playback state and never listens to audio, so it cannot detect beats.

## Usage data
- **Imports only.** Klaude shows quota numbers you export and import yourself. It does not sign in to Claude or OpenAI, and it does not sync in the background.
- **Codex format not checked against real output.** `tools/export_codex_usage.py` reads `rate_limits` from Codex CLI session logs (`~/.codex/sessions/**/rollout-*.jsonl`). It has only been tested on a synthetic log in that shape. If a Codex CLI release changes the format, the script finds nothing and says so. It never writes made-up numbers.
- **"Using Claude" is only as current as your imports.** Mochi roams while your session percentage rises between two imports, and sleeps otherwise. The phone only learns about usage from files you import, so if you import once a day Mochi mostly sleeps, and the use-based heart rate applies only to the stretches the imports reveal. Imports more than 3 hours apart count only 20 minutes of use.
- **Stale after 30 minutes.** Numbers older than 30 minutes are marked stale with their age. A window whose reset time has passed is removed rather than guessed.

## Environment
- **No temperature.** Weather only changes the sky: clear, cloudy, rain, snow, fog or storm.
- **Location is opt-in.** With location off, the sky follows the time of day only, with no weather. Theme never depends on the time of day.
- **IP location depends on an outside service.** The approximate IP mode uses ipapi.co. If that service is unreachable, the sky falls back to the time of day.

## Android
- **Emulator only.** Everything was tested on the CI API 35 emulator, never on a physical phone. Battery use and memory were not measured.
- **Home-screen placement depends on the launcher.** The app asks Android to pin the widget. Whether it is placed automatically, and where, is up to the launcher.
- **Restart recovery not tested.** The widget reschedules itself in `onEnabled` and `onUpdate`, and Android restores widgets after a restart, but no reboot test was run.
- **Update frequency.** The widget updates on events: imports, taps, provider and theme changes, and resets. It also updates from a 15-minute periodic job, which Android may delay in Doze.
- **Narrow launcher cells.** On very small screens a launcher may give the widget a cell about 105 dp wide (seen on the 320×640 emulator), where the header ends with an ellipsis.
- **The recording was reviewed as frames.** CI records 40 seconds of the app. The video is uploaded as a CI artifact, but this environment could not download it, so it was reviewed as a contact sheet of one frame every 3 seconds.
- **Animation on the widget.** Home-screen widgets cannot run continuous animation efficiently, so the widget shows one key pose per update. Full animation is in the app.

## Project
- **No LICENSE file.** The code is public and free, with no paid characters or animation packs, but choosing a licence is up to the owner.
