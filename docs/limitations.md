# Known limitations and remaining issues

This page lists what is not done, not verified or deliberately left out. The [test report](test-report.md) says which of these were checked and how.

## Character art
- **Clawd replaced Mochi.** The character is ClawdMoji's pixel-art Clawd. The engine's clips map onto 27 sprites (7 everyday poses plus 20 ClawdMoji variants), so several clips share one animation, and themed reactions (maracas for music, a sombrero, sushi) stand in for Mochi's literal props. Moonlight and Down Under are left out because their opaque square backgrounds can't stand in the tile. Clawd is Anthropic's mascot, and Klaude is an unofficial fan project.
- **"5-hour", not "daily".** The first row is Claude's 5-hour rolling limit. It is not a daily quota, so the widget never calls it one.
- **The look is iOS-inspired, not native.** Android widgets are RemoteViews; the tile and bars are drawn into bitmaps, the wide widget's tile is kept square only on Android 12+ (older launchers crop it), and launchers that ignore the system corner radius keep a 22 dp corner.
- **The widget shows one frame.** Home-screen widgets show one still pose per update; the animation plays in the app.
- **No production art pack.** `Mochi_Production_Pack.zip` was never available while this was built. Mochi is drawn by a procedural 2.5D rig in the Mochi library: layered body, face, accessories and shading, based on the Figma file. The exported sprites in `mochi/assets/mochi/` are rendered from that rig. A hand-drawn pack can replace them later.
- **No exact beat sync.** Dancing uses a fixed tempo. Klaude reads only the media session's playback state and never listens to audio, so it cannot detect beats.

## Usage data
- **Live Claude sync uses unofficial endpoints.** Signing in reads the endpoint behind claude.ai's usage page (web session) or Claude Code's OAuth usage endpoint (token). Neither is a public API: Anthropic can change or block them, and Klaude then keeps the last real numbers, marked stale, with an error in the app. Cloudflare may challenge requests; Klaude retries once through an off-screen WebView.
- **Live sync not tested against a real account.** CI cannot sign in to Claude. The parser is tested on the answer shapes known from clawd-usage-android, and the device test checks storage, display and sign-out with a recorded answer, not a live server.
- **Google sign-in may fail in the embedded page.** Use the email-code login, or a token.
- **One app, no music reactions.** Klaude Lite and music detection were removed; the engine's music clips are never triggered.
- **Material You needs Android 12+.** Dynamic wallpaper colours and launcher radii come from Android 12+; Android 8–11 shows Klaude's own Material 3 scheme. On Android 8–11 the launcher may open the appearance screen when a widget is placed (the configuration step is optional only on 12+). A fixed Light or Dark theme on Android 12+ still uses wallpaper colours. Bar and heart images pick up a new wallpaper at the next widget refresh; text, card and corners change at once.
- **Klaude's engine differs from Mochi 91e09db.** In the vendored copy, using Claude beats sleep (Clawd roams at night while the session meter rises) and roaming never pauses on a still pose. Re-running `tools/sync_mochi.sh` would undo this until the same change lands in Mochi.
- **Claude only.** Codex support was removed; an older build's Codex file is deleted on upgrade.
- **Refresh rate.** Background refresh runs at Android's shortest job period, 15 minutes, which Doze can delay. While the app is open it refreshes every minute. After a phone restart, background sync resumes when a placed widget updates or the app is opened (no boot permission is requested).
- **"Using Claude" is only as current as the last update.** Clawd roams while your session percentage rises between two updates, and sleeps otherwise. Signed in, updates come every 15 minutes or so; with file imports only, Clawd learns about usage as often as you import. Updates more than 3 hours apart count only 20 minutes of use.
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
