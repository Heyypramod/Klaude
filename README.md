# Klaude

Your Claude usage limits on your Android home screen, with Clawd keeping you company.

<p align="center">
  <img src="docs/images/widget-wide.png" width="400" alt="The wide Klaude widget: Clawd beside the 5-hour session and weekly limits">
</p>

<p align="center">
  <img src="docs/images/app-overview-light.png" width="170" alt="Your usage">
  <img src="docs/images/app-clawdmoji-move.png" width="170" alt="Clawd doing a ClawdMoji move">
  <img src="docs/images/app-make-it-yours.png" width="170" alt="Widget appearance">
</p>

<p align="center"><a href="https://github.com/heyypramod/klaude/releases/latest"><b>Download the latest APK</b></a></p>

## What it does

- Shows your **5-hour session** and **weekly** limits, with reset countdowns.
- Three Material You widgets: wide, square and large.
- Clawd sleeps while your usage is still and roams while you use Claude.
- Checks for updates in the app.

## Setup

1. Install the APK (Android 8.0+).
2. Open Klaude and choose **Settings → Sign in with Claude**.
3. Add a Klaude widget from your home screen's widget list.

## Privacy

Your sign-in is encrypted on your phone and sent only to Anthropic. Details: [docs/privacy.md](docs/privacy.md).

## Build

```bash
./gradlew :app:assembleDebug
```

## Credits

Clawd's art and animations: [ClawdMoji](https://github.com/afspies/ClawdMoji) (MIT). Sign-in: adapted from [clawd-usage-android](https://github.com/david-x3d/clawd-usage-android) (MIT). Fonts: Inter and Newsreader (SIL OFL 1.1).

## Licence

[MIT](LICENSE). Bundled work keeps its own licence (ClawdMoji and clawd-usage-android: MIT; fonts: SIL OFL 1.1), listed in `app/src/main/assets/licenses/`. The licence doesn't cover the Claude name or logo.

Klaude is an unofficial fan project, not affiliated with or endorsed by Anthropic. "Claude" and its logo are Anthropic's trademarks.
