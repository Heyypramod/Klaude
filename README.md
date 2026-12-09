# Klaude

**Your real Claude usage limits on your Android home screen, with Clawd keeping you company.**

Klaude is a free Android widget that shows your Claude **5-hour session** and **weekly** limits, and when each one resets. Beside them lives **Clawd**, ClawdMoji's pixel-art crab, in a little picture whose sky follows your day.

<p align="center">
  <img src="docs/images/widget-wide.png" width="420" alt="The wide Klaude widget on a home screen: Clawd's picture beside the 5-hour session and weekly limits">
</p>

<p align="center">
  <a href="https://github.com/heyypramod/klaude/releases/latest"><b>Download the latest APK</b></a>
  &nbsp;·&nbsp;
  <a href="#getting-your-usage-in">Set it up</a>
  &nbsp;·&nbsp;
  <a href="docs/privacy.md">Privacy</a>
</p>

> Klaude is an unofficial fan project. It is not affiliated with or endorsed by Anthropic.

---

## Screenshots

<p align="center">
  <img src="docs/images/app-overview-light.png" width="200" alt="Your usage screen, light">
  &nbsp;
  <img src="docs/images/app-clawdmoji-move.png" width="200" alt="Clawd doing a ClawdMoji move">
  &nbsp;
  <img src="docs/images/app-make-it-yours.png" width="200" alt="Choosing the widget's look">
</p>

<p align="center">
  <img src="docs/images/app-overview-dark.png" width="200" alt="Your usage screen, dark">
  &nbsp;
  <img src="docs/images/app-make-it-yours-dark.png" width="200" alt="Choosing the widget's look, dark">
  &nbsp;
  <img src="docs/images/app-settings.png" width="200" alt="Settings">
</p>

<p align="center"><sub>Screenshots from the Android 15 emulator in CI, with sample usage numbers.</sub></p>

---

## Features

- **Live Claude usage.** Sign in once and your limits refresh by themselves: about every 15 minutes in the background, and every minute while the app is open. Klaude talks to Anthropic directly, with no server in between. Per-model weekly limits and Claude service incidents show too.
- **Honest numbers.** The short window is called a **5-hour session**, never a daily limit. Numbers older than 30 minutes are marked **stale** with their age. With no data the widget says so, and it never shows example numbers.
- **Three Material You widgets**: wide 4×2, square 2×2 and large 4×4. On Android 12 and later they take your wallpaper's colours and your launcher's corner shape.
- **A headline next to the Claude logo**, such as *Late night, plenty left*, in Newsreader.
- **Clawd**, who sleeps while your usage is still and roams while you're using Claude.
- **Light, Dark or System theme**, set in Settings. The theme never changes by time of day.
- **Private by design.** Your sign-in is encrypted on your phone and only ever sent to Anthropic.

---

## The widgets

| Widget | Size | What it shows |
|---|---|---|
| **Wide** | 4×2 | Clawd's picture on the left; the headline and both limits on the right |
| **Square** | 2×2 | Clawd's picture with both percentages below |
| **Large** | 4×4 | A big picture on top; the headline and both limits with reset countdowns below |

<p align="center">
  <img src="docs/images/widget-square.png" width="300" alt="The square widget in light and dark">
  &nbsp;
  <img src="docs/images/widget-large.png" width="220" alt="The large widget">
</p>

<p align="center"><sub>Widgets drawn on the device by Klaude's widget code, with sample usage numbers.</sub></p>

### The headline

The headline greets you by the time of day and says how much room is left on whichever limit is fuller:

| Fuller limit | Phrase |
|---|---|
| Under 50% | plenty left |
| 50% or more | over halfway |
| 75% or more | running low |
| 90% or more | nearly out |
| 100% | limit reached |

The phrase disappears while numbers are stale or missing. On a narrow widget, any part that doesn't fit is left out rather than cut off.

Launchers can't load an app's own fonts, so Klaude draws the headline as an image to keep it in Newsreader. Screen readers still read the full line. The widget's other text uses your phone's own font.

### Material You

- On **Android 12 and later**, the widgets use your wallpaper's colours and your launcher's corner radii.
- On **Android 8 to 11**, they use Klaude's own coral Material 3 colours.
- To change a placed widget's look, long-press it and open its settings.

---

## Meet Clawd

- **His sky follows your day**, from sunrise to night. If you choose a location, it also shows real weather and the real positions of the sun and moon.
- **While your session usage is still**, he sleeps.
- **While you're using Claude**, he roams the platform, day or night. At about half of his stops he pulls a random ClawdMoji move: Mariachi, Surf, Deal with it and more.
- **On the widget**, tap him to pet him.
- **In the app** he's fully animated. He responds to taps, double taps, strokes and long presses. Use **Pet**, **Play** and **Hug**, or play any of his **20 ClawdMoji moves**.
- **Hearts:** he has three. Each lasts about an hour of use, or 4 hours while he rests or during your sleep hours.

---

## Getting your usage in

### Option 1: Sign in with Claude (recommended)

1. Open Klaude and go to **Settings → Sign in with Claude**.
2. Log in on claude.ai's own page, shown inside the app. Google sign-in may not work in an embedded page, so use your email and the code Claude sends you.
3. Your limits appear and keep refreshing by themselves.

### Option 2: Use an OAuth token

1. On your computer, run `claude setup-token`.
2. In Klaude, choose **Settings → Use an OAuth token** and paste the token.

### Option 3: Import a file

1. Set Claude Code's status line to run the exporter: `python /path/to/tools/export_usage.py /path/to/klaude-usage.json`. If you already have a status line, add the exporter to it. See the [status line docs](https://code.claude.com/docs/en/statusline).
2. Copy the file to your phone privately.
3. In Klaude, choose **Import Claude file**.

The file contains only percentages, window lengths, reset times and the capture time.

> **About the sign-in endpoints.** Klaude reads the same numbers as claude.ai's usage page. Anthropic doesn't offer this as a public API, so it can change. If it does, Klaude keeps showing your last real numbers, marked stale, until it's updated. Use it at your own discretion under Anthropic's terms.

---

## Privacy and security

| Data | Where it lives | Leaves your phone? |
|---|---|---|
| Your Claude sign-in | Encrypted vault (AES-GCM, Android Keystore key) | Only to Anthropic, to read your usage |
| Usage numbers | Same encrypted vault | No |
| Settings and Clawd's state | Private app storage, backup disabled | No |
| Rounded location (0.1°), only if you turn it on | Private app storage | To Open-Meteo, for weather |

- Klaude **never sees your Claude password**. You log in on claude.ai's own page.
- Your sign-in **never appears** in logs, the widget, exports or error messages.
- **Sign out** deletes your sign-in. **Disconnect / Wipe Data** deletes everything, including the encryption key.
- **Permissions:** Internet, plus approximate location only if you choose automatic location for the weather. You can pick a place by hand instead, or leave weather off. No microphone, precise location or notification access.

Full details: [docs/privacy.md](docs/privacy.md).

---

## Install

1. Download **`Klaude-x.y.z.apk`** from the [latest release](https://github.com/heyypramod/klaude/releases/latest).
2. Open it on your phone. If Android asks, allow your browser or file app to install apps.
3. Open Klaude and sign in.
4. Long-press your home screen, choose **Widgets**, find **Klaude**, and drag a widget onto your screen.

New versions install over old ones and keep your sign-in, settings and hearts.

> Releases are **debug-signed**, so Google Play Protect may warn you before installing.

### Requirements

| | |
|---|---|
| Android | 8.0 (API 26) or later |
| Material You colours | Android 12 or later |
| Account | A Claude account, for live usage |

---

## Building from source

You need **JDK 17** and the **Android SDK 35**.

```bash
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`. Klaude uses no third-party libraries.

### Continuous integration

On every pull request and every push to `main`, the Android CI workflow does the following on an Android 15 emulator:

- builds the debug and release APKs
- fails if the app asks for any permission besides `INTERNET` and the optional `ACCESS_COARSE_LOCATION`
- runs the on-device tests in `VaultTestRunner`
- renders every widget size, theme and data state
- screenshots the app and records a short screen video
- takes phone-size screenshots, including the widget pinned on the emulator's launcher

### Project layout

| Path | What's there |
|---|---|
| `app/` | The Android app, widgets and on-device tests |
| `core/` | Usage parsing and widget logic, without Android dependencies |
| `mochi/` | The vendored behaviour engine, sky and hearts (`tools/sync_mochi.sh` updates it) |
| `tools/` | The usage exporter and the Clawd sprite builder (`tools/clawd/make_sprites.py`) |
| `docs/` | Architecture, behaviours, privacy, limitations, test report and release notes |

---

## Documentation

- [Architecture](docs/architecture.md)
- [Behaviours](docs/behaviours.md): every state Clawd can be in, and when
- [Happiness](docs/happiness.md): how hearts work
- [Environment](docs/environment.md): sun, moon, weather and location
- [Privacy and security](docs/privacy.md)
- [Known limitations](docs/limitations.md)
- [Test report](docs/test-report.md)
- [Release notes](docs/releases/)

---

## Credits

- **Clawd's pixel art and animations** come from [ClawdMoji](https://github.com/afspies/ClawdMoji) (MIT, © 2026 afspies and contributors: victor-bajanov, Nitjsefnie, aelliott-sol, martina-sol).
- **The live-usage sign-in and endpoint parsing** are adapted from [clawd-usage-android](https://github.com/david-x3d/clawd-usage-android) (MIT, © 2026 Venger Sergey and David).
- **Fonts:** [Inter](https://github.com/rsms/inter) for the app and [Newsreader](https://github.com/productiontype/Newsreader) for the headline, both under the SIL Open Font License 1.1.
- **The Claude symbol** uses icon data from [Simple Icons](https://simpleicons.org) (CC0). It appears only to say whose limits these are.

All licences ship inside the app, in `app/src/main/assets/licenses/`.

"Claude" and its logo are trademarks of Anthropic. Clawd is the Claude Code mascot. Klaude is an unofficial fan project and is not affiliated with or endorsed by Anthropic.

---

## Support

Klaude is free, and no character or animation is paid. If you'd like to support it, Settings lists PayPal, Ko-fi, the website, Instagram and GitHub.
