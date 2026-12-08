# Klaude

An Android home-screen widget for your real **Claude** usage limits, with **Clawd**, ClawdMoji's pixel-art crab, living in a little picture tile whose sky follows your whole day, from sunrise to night. Beside him, the 5-hour and weekly limits sit in iOS-style rows whose colour bars fill as you use them.

- **Header:** "Claude Usage" and Clawd's three hearts.
- **Session:** a large session percentage, with the window's real name and reset countdown. Claude's short window is its **5-hour session**, never called "daily".
- **Live Claude usage:** sign in to Claude in the app and the numbers refresh by themselves: every 15 minutes in the background and every minute while Klaude is open, straight from Anthropic with no server in between. Per-model weekly limits (such as Fable) and Claude service incidents are shown too.
- **Clawd follows your work:** while your session usage is not changing, Clawd sleeps. When it rises, Clawd wakes and roams the platform. Hearts last 1 hour of use each (a third every 20 minutes) and 4 hours while Clawd rests or during your sleep hours.
- **Reactions:** taps, hugs, music, rain, nearing the limit and quota resets play ClawdMoji animations: sunglasses, a heart, maracas, rain, fire, cake and more.
- **Stage:** Clawd on the session bar, in front of a quiet sky with the real sun, moon and weather when you choose a location.
- **Weekly:** the weekly percentage, meter and reset countdown.
- **States:** clearly marked **stale** (with its age) or **no data**. Klaude never shows example numbers.
- **Theme:** System, Light or Dark, chosen in Settings and never from the time of day.
- **Sizes:** square 2×2, wide 4×2 and large 4×4.

Tap Clawd on the widget to pet him. In the app he is animated and responds to taps, double taps, strokes and long presses, plus Pet, Play and Hug buttons. Below them, a scrolling row of "ClawdMoji moves" plays any of his 20 ClawdMoji animations (Mariachi, Surf, Deal with it, Detective and more). ClawdMoji has no coffee, can or laptop art, so there are no Coffee, Diet Coke or Focus buttons.

## Two builds

| | **Klaude** | **Klaude Lite** |
|---|---|---|
| Live Claude sign-in, widgets, Clawd, hearts, sky, file import | ✓ | ✓ |
| Automatic music detection (Clawd breaks out the maracas when music plays) | ✓, needs notification access | — (use the "I'm listening to music" switch) |
| Package | `com.klaude` | `com.klaude.lite` (can be installed next to Klaude) |
| Google Play Protect | May block a sideloaded install, because the app can ask for notification access | Not expected to be blocked for that reason |

Klaude only uses notification access to see whether something is playing; it never reads notifications or titles. If Play Protect blocks Klaude, install Klaude Lite. Build Lite with `./gradlew -Pklaude.lite=true :app:assembleDebug`. CI builds both (`klaude-debug-apk` and `klaude-lite-debug-apk`).

## Get your usage onto the widget

### Claude: sign in (recommended)

1. **Sign in with Claude.** Klaude opens claude.ai's own login page inside the app and you log in as usual (Google sign-in may not work in an embedded browser; use your email and the code Claude sends). Klaude then reads the same endpoint claude.ai's usage page uses.
2. **Or use an OAuth token.** Run `claude setup-token` on your computer and paste the token. Klaude reads Claude Code's usage endpoint with it.

The sign-in is kept only in the Android Keystore-encrypted vault, is sent only to Anthropic, and never appears in logs, the widget or exports. **Sign out** removes it; **Disconnect / Wipe Data** removes everything.

These endpoints are not a public API. Anthropic can change them, and Klaude would then show your last real numbers marked stale until it is updated. Using them is at your own discretion under Anthropic's terms.

### Claude without signing in: import a file

Set Claude Code's status line to `python /path/to/tools/export_usage.py /path/to/klaude-usage.json` ([status line docs](https://code.claude.com/docs/en/statusline)). If you already have a status line, add the exporter to it.
Copy the file to your phone privately, then use **Import Claude file** in Klaude. The files contain only percentages, window lengths, reset times and capture time. Numbers older than 30 minutes are shown as stale; expired windows disappear.

## Docs

- [Architecture](docs/architecture.md)
- [Behaviours](docs/behaviours.md): all 59 states and when each appears
- [Happiness](docs/happiness.md)
- [Environment](docs/environment.md): sun, moon, weather, location
- [Privacy and security](docs/privacy.md)
- [Test report](docs/test-report.md)
- [Known limitations](docs/limitations.md)
- [Screenshots](docs/screenshots/): before and after

## Credits

The live-usage sign-in and the endpoint parsing are adapted from [clawd-usage-android](https://github.com/david-x3d/clawd-usage-android) (MIT, © 2026 Venger Sergey and David). Its licence is shipped in `app/src/main/assets/licenses/clawd-usage-MIT.txt`. Klaude's design and widgets are its own.

All text in the app and widgets is set in [Inter](https://github.com/rsms/inter) (SIL Open Font License 1.1, © 2016 The Inter Project Authors), shipped in `app/src/main/assets/licenses/Inter-OFL.txt`. Apple's SF Pro is not used: its licence forbids embedding it in an app or using it outside Apple platforms.

Clawd's pixel art and animations come from [ClawdMoji](https://github.com/afspies/ClawdMoji) (MIT, © 2026 afspies and contributors: victor-bajanov, Nitjsefnie, aelliott-sol, martina-sol). `tools/clawd/make_sprites.py` turns a ClawdMoji checkout into the app's sprite strips; the everyday poses (idle, walk, sleep, hop, look, happy, wave) are drawn from ClawdMoji's grid and helpers. Its licence is shipped in `app/src/main/assets/licenses/clawdmoji-MIT.txt`.

Clawd is the Claude Code mascot. Klaude is an unofficial fan project and is not affiliated with or endorsed by Anthropic.

## Development

Build with JDK 17 and Android SDK 35: `./gradlew :app:assembleDebug`. No third-party libraries are used.

The Android CI workflow does the following on an API 35 emulator:
- builds debug and release APKs
- fails if the app requests any permission other than `INTERNET` and the optional `ACCESS_COARSE_LOCATION`
- runs the on-device tests in `VaultTestRunner`
- renders every widget size, theme and data state
- screenshots the app and records a screen video

The behaviour engine, sky and hearts come from the vendored library in `mochi/` (updated with `tools/sync_mochi.sh /path/to/mochi`); Clawd's sprites are rebuilt with `python3 tools/clawd/make_sprites.py /path/to/ClawdMoji`.

## Support

Settings lists PayPal, Ko-fi, the website, Instagram and GitHub. Klaude is free; no character or animation is paid.
