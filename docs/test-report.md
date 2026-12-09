# Test report

Results use the spec's three values: **PASS** (the test was run and passed), **FAIL**, and **NOT TESTED** (with the reason). Nothing is marked PASS without a run.

## Where the evidence comes from

- **Claude logo, serif headline, Clawd roams while Claude is in use (run 48213974636, commit b5048cf):** 10 device tests, all PASS (`INSTRUMENTATION_CODE: -1`). `captureWidgetSizes` checks the headline per state (full line on the large widget and on a 420 dp wide one; no room phrase while stale or without data; nothing ellipsized at any size), that Clawd roams while usage rises whatever the hour, and that roaming stops pull a spread of ClawdMoji moves. Local JVM checks: `headline()` and `roamsWhileUsingEvenAtNight()` (02:00, 23:30, 14:00). Reviewed captures: `sheet-light`, `sheet-dark`, `*-roaming` (CI ran at night; Clawd was awake and roaming). Run 48210876346 had failed only because the old roaming check assumed daytime. NOT TESTED: the headline on a physical phone.
- **One app, Codex and music removed, Material You widget (run 48132206468, commit 5b46756):** 10 device tests, all PASS (`INSTRUMENTATION_CODE: -1`). One APK, `com.klaude`; CI confirmed the manifest declares no notification-listener service. `themeComesFromSettingNotClock` checks the Material 3 token colours in Light, Dark and System, and that on Android 12+ the scheme equals the system's dynamic palette (`system_accent1_600`, `system_neutral1_900`). `captureWidgetSizes` inflates the three picker previews (`previewLayout`) as RemoteViews and checks that they show no percentages. Reviewed captures: `sheet-light`, `sheet-dark`, `picker-*`, `home-screen-widget` (placed by the launcher), and `app-overview-move-mariachi` / `-love` (ClawdMoji move buttons). NOT TESTED: a real wallpaper change on a device, Android 8–11 launchers, and the long-press reconfigure flow (no launcher automation for it).
- **Mochi JVM tests:** 66 tests in the Mochi repository (`ArtTest` 18, `CodecTest` 3, `EnvTest` 10, `HappinessTest` 9, `PetEngineTest` 26). All passed locally (latest commit 91e09db). Mochi's GitHub CI result for each commit is shown on its Actions page.
- **Klaude on-device tests:** `VaultTestRunner`, 10 tests, on the CI Android 15 (API 35) emulator. Every run in this round passed all 10 (runs 47630140804, 47654626971, 47657735705, 47658420406, 47664824184, 47665798589, 47666809769 and 47667774522).
- **Live Claude sign-in (run 48049264682, commit 80fb4a5):** 11 device tests, all PASS, including the new `liveSignInEncryptedAndSignOutClears`:
  - the credential is ciphertext at rest and absent from every preferences file
  - it never appears in widget text or logcat
  - a recorded usage answer reaches the widget, including per-model limits and a window that hasn't started
  - sign-out removes the credential and the WebView cookie; wipe removes a token

  Parser JVM tests (both answer shapes, expired windows, junk answers, org and plan, status, cookie redaction) passed locally. The Settings capture `app-settings.jpg` shows the new Claude account section.

  **NOT TESTED:**
  - a real claude.ai or OAuth sign-in and a live fetch, because CI has no Claude account
  - the welcome screen with the new sign-in buttons, because the evidence phase seeds data first, so it opens on the overview
- **2.5D Clawd and iOS-style redesign (run 48090581556, commit 4aa1490):** 11 device tests, all PASS (`INSTRUMENTATION_CODE: -1`). `themeComesFromSettingNotClock` now checks the new palette (label and accent colours) rendered against the opposite system mode. JVM checks run locally: every pose × prop × facing and the widget stage, meters and hearts at many sizes and values draw nothing Android's gradient classes reject. Reviewed captures: every widget size in light and dark (`sheet-light.jpg`, `sheet-dark.jpg`, `*-roaming-hq.jpg`), the overview in light and dark, settings and the preview (`promo-*-hq.jpg`). Two earlier attempts on the same code failed in CI setup before any test ran (a corrupt emulator image download, then a plugin checksum mismatch on download that passed on the next run); one run crashed on the old theme assertion, which is fixed.

  **NOT TESTED:** frame rate and battery use of the live 2.5D animation on a physical phone; the spring and transition animations (CI disables animations on the emulator).
- **Captures:** widget renders made on the device by `captureWidgetSizes` at 420 dpi, and app screenshots taken over adb. They were reviewed from the job log, which holds compressed review copies (see `.github/run-vault-tests.sh`).
- **Not available:** a physical phone, other launchers, battery and memory profiling.

## 21.1 Visual

| Check | Result | Evidence |
|---|---|---|
| Character identity | PASS | the same Mochi in every pose, mood and size (`screenshots/after/sheet-poses.jpg`, widget sheets, app screens). Poses come from the Figma symbol data (`allFiftyTwoFigmaPosesLoadWithARiggableLayerStructure`). A side-by-side with the Figma frames was not repeated in this round |
| Character proportions | PASS | `ArtTest.mochiStaysTheSameSizeAndStandsOnTheSameGroundAcrossPoses`; captures |
| 2.5D shading | PASS | reviewed by eye: gradient body, upper-left highlight, shading and reflected light in `app-overview-*.jpg` and the widget sheets |
| Contact shadows | PASS | visible under Mochi in every capture; the shadow shrinks with height (`jumpFollowsAnticipationTakeoffApexLandingOvershoot`) |
| Facial readability | PASS | readable on the large and wide widgets and in the app; small but clear on the 2×2 square |
| Accessory placement | PASS | `sheet-poses.jpg`: headphones, laptop, umbrella, nightcap, cup and steam sit correctly |
| Widget typography | PASS | widget sheets at 420 dpi: no clipping at 2×2, 4×2 or 4×4. On the emulator's 320×640 screen the launcher made a 2×3 cell about 105 dp wide, where the header ends with an ellipsis (`home-screen-widget.jpg`) |
| Widget spacing | PASS | widget sheets |
| Progress-bar accuracy | PASS | device: `providerFreshnessStates` checks the fill fraction (0.62 for 62%); the captures show the bars at 62% and 38% |
| Reset-time readability | PASS | "Resets in 2h 14m" and "Resets in 3d 8h" are legible in every size |
| Light-theme appearance | PASS | `sheet-light.jpg` |
| Dark-theme appearance | PASS | `sheet-dark.jpg` |
| Actual widget-size appearance | PASS | the real widget placed on the emulator's home screen through Android's pin dialog (`pin-dialog.jpg`, `home-screen-widget.jpg`) |
| Mochi asleep while usage is still, roaming while it rises | PASS | widget: `*-fresh` asleep in a nightcap mid-platform and `*-roaming` awake at different spots. App: asleep after one import (`app-overview-asleep.jpg`, run 47664824184) and awake and roaming after a rising pair (`app-overview-roaming.jpg`, three screenshots 9 s apart, run 47667774522). The home-screen widget showed Mochi asleep in one run and roaming at the right of the platform in the other |

## 21.2 Animation

| Check | Result | Evidence |
|---|---|---|
| All clips have art and the right mood | PASS | `ArtTest.everyClipHasArtAndItsCataloguedMoodMatchesThePose`, `allFiftyTwoFigmaPosesLoadWithARiggableLayerStructure` (52 Figma poses, 59 clips) |
| Continuous loop boundaries | PASS | `ArtTest.loopsAreSeamless`: first and last frames match for every loop |
| One-shot completion | PASS | `ArtTest.oneShotsSettleAtRestAndKeepDeformationWithinFifteenPercent` |
| Body deformation (squash and stretch) | PASS | the same test (deformation stays within 15%), plus `jumpFollowsAnticipationTakeoffApexLandingOvershoot` |
| Eye movement (blinking, closed eyes) | PASS | `coffeeSipRaisesTheCupClosesEyesAndSteams`; blinking is a random 3–7 s schedule in `MochiView` (seen in the app, not unit tested) |
| Accessory movement | PASS | `coffeeSipRaisesTheCupClosesEyesAndSteams` (cup moves on its own), `typingKeepsTheLaptopStillAndMovesOnlyTheHands`, `waveSwingsTheArmWhileTheBodyBarelySways` |
| Shadow movement | PASS | `jumpFollowsAnticipationTakeoffApexLandingOvershoot` (the shadow shrinks with height) |
| Return to idle after a reaction | PASS | `PetEngineTest.tapWhileSleepingWakesGentlyThenBaselineRecomputes`, `verifiedResetCelebratesBrieflyButLosesToAHug` |
| State interruptions | PASS | `verifiedResetCelebratesBrieflyButLosesToAHug`, `fastTapsBecomeGrumpyAndMusicDoesNotQueueAnimations`, `clockJumpsDropFutureReactionsAndRecomputeContext` |
| Emotional colour transitions | PASS | `ArtTest.oklabMixIsClampedAndHitsEndpoints`, `recolouringFollowsTheShownPaletteAndIsIdentityOnTheNativeOne`, `everyMoodDrawsDifferently` |
| Reduced motion | PASS | `reducedMotionHoldsTheKeyMomentWithoutBounce`, `reduceMotionIsCarriedToRenderers` |
| Every clip renders at every phase | PASS | `everyClipRendersFiniteGeometryAtEveryPhase` |
| Usage-driven sleep and roaming | PASS | `PetEngineTest.unusedMochiSleepsAndRisingUsageMakesMochiRoam`, `aTouchWakesAnUnusedMochiForAFewMinutes`; on the device: `captureWidgetSizes` checks asleep after one import and roaming after a rising import |
| Live animation in the app | PASS (frames) | the 40-second CI screen recording, reviewed as one frame every 3 seconds (`recording-sheet.jpg`): tap, play, hug and coffee reactions return to the ongoing activity. The video itself is in the CI artifact `klaude-screenshots`, which I could not download here, so I did not watch it at full frame rate |

## 21.3 Happiness

| Check | Result | Evidence |
|---|---|---|
| Fading while using Claude (1 heart per hour, thirds every 20 min) | PASS | `HappinessTest.whileUsingClaudeAHeartLastsAnHourInThirds`, `PetEngineTest.usageCostsHeartsAtTheActiveRateAndRestAtTheSlowOne` |
| Fading while resting (1 heart per 4 h) | PASS | `HappinessTest.restingAHeartLastsFourHoursInThirds`; device: `happinessPersistsAcrossRestart` (no change at 79 min, a third gone at 81 min) |
| Fractional heart rendering | PASS | `ArtTest.heartsDescribeThemselves`; captures `hearts-3.0`, `hearts-1.75`, `hearts-0.5` |
| Interaction rewards | PASS | `rewardsAddTheirAmountsCapAtThreeAndRespectCooldowns` |
| Cooldown periods | PASS | the same test |
| Maximum happiness (3) | PASS | the same test (capped at 3) |
| Minimum happiness (0) | PASS | `whileUsingClaudeAHeartLastsAnHourInThirds` (stays at 0), `engineShowsHeartsAndWistfulNeverPunishingMoods` |
| Sleep-hour protection (night counts as resting) | PASS | `HappinessTest.nightIsAlwaysRestingTime` |
| Disabled fading | PASS | `decayCanBeDisabled`; device: `happinessPersistsAcrossRestart` |
| Persistent storage | PASS | `CodecTest.roundTripsEveryField`, `loadsVersionOneDataAndDropsRetiredClips`; device: `happinessPersistsAcrossRestart` |
| Application restart recovery | PASS | device: `happinessPersistsAcrossRestart` reads the state through a new store, as after a process restart |
| Device restart recovery | NOT TESTED | the emulator was not rebooted. State is in app-private preferences, which survive a reboot, but no reboot test was run |

## 21.4 Environment

| Check | Result | Evidence |
|---|---|---|
| Morning, day, evening, night states | PASS | `PetEngineTest.dayPartsFollowLocalScheduleAndWeekend`; sky art reviewed by eye: `mochi/assets/mochi/environment/sky-dawn.png`, `sky-day.png`, `sky-sunset.png`, `sky-night-full-moon.png` |
| All eight lunar phases | PASS | `EnvTest.moonPhasesMatchUsnoDates`, `moonMaskAreaFollowsIllumination`; `moon-phases.png` reviewed by eye |
| Solar position | PASS | `sunriseAndSunsetMatchPublishedTables`, `sunPositionIsPlausible`, `polarDayAndNightHaveNoSunriseOrSunset` |
| Moon visibility | PASS | `moonAltitudeTracksRiseAndSet` |
| Weather changes | PASS | `weatherCodesMapAndFailuresFallBackToUnknown`, `PetEngineTest.weatherDrivesUmbrellaScarfAndPuddles`; capture `*-rain` |
| Cloud rendering | PASS | sky art reviewed by eye (`sky-cloudy.png`, `sky-rain.png`, `sky-storm.png`) |
| Theme independence | PASS | device: `themeComesFromSettingNotClock`; captures show night skies on the light theme and day skies on the dark theme |
| Location permission denial | PASS | `skyWithoutLocationMakesNoAstronomyClaims`; device: `widgetBoundaryAndPermissions` (location is optional, and the widget renders without it) |
| Offline fallback | PASS | `weatherCodesMapAndFailuresFallBackToUnknown` (a failed fetch becomes "unknown", and Mochi behaves as on a calm day) |
| Live weather from Open-Meteo on a device | NOT TESTED | no network weather fetch was checked on the emulator |

## 21.5 Providers

| Check | Result | Evidence |
|---|---|---|
| Claude usage updates (import) | PASS | device: `captureWidgetSizes` (62% and "5-hour session" on every size), `credentialsNeverReachWidgetOrLogs` |
| Codex usage updates (import) | PASS | device: `codexImportValidatesAndNormalises` (41.5% shown as 42%, reset kept, bad files rejected) |
| Session quota resets | PASS | `PetEngineTest.verifiedResetCelebratesBrieflyButLosesToAHug`, `resetPassingOfflineNeverCelebrates`; device: expired windows show "Reset time unavailable" (`providerFreshnessStates`) |
| Weekly quota resets | PASS | `bothMetersCrossingGiveOneDeduplicatedReaction`; `resetLabel` checked to "Resets in 3d 4h" |
| Connection errors | NOT TESTED | Klaude does not connect to the providers; it imports files. Invalid files are rejected (`codexImportValidatesAndNormalises`) |
| Unavailable quota information | PASS | device: `providerFreshnessStates` ("–" and "No data", nothing invented); capture `*-nodata` |
| Stale data | PASS | device: `providerFreshnessStates` ("Updated 45m ago"); capture `*-stale` |
| Offline behaviour | PASS | imports work without a network; the widget never fetches quota data |
| Account compatibility (free and paid) | NOT TESTED | no real accounts were used. The Codex exporter was tested only on a synthetic log |
| "5-hour session", never "daily" | PASS | device: `credentialsNeverReachWidgetOrLogs` and `captureWidgetSizes` |
| Credentials never shown, logged or stored | PASS | device: `credentialsNeverReachWidgetOrLogs` |

## 21.6 Music

| Check | Result | Evidence |
|---|---|---|
| Music start detection (engine) | PASS | `PetEngineTest.musicPutsHeadphonesOnVariesLoopsAndTakesThemOff` |
| Music stop detection (engine) | PASS | the same test |
| Headphone appearance | PASS | the same test (`headphones_on`, `headphones_off`); capture `pose-groove` |
| Dance selection | PASS | the same test (loop variants), `fastTapsBecomeGrumpyAndMusicDoesNotQueueAnimations` |
| Return to the previous activity | PASS | the same test |
| Real media session on a device | NOT TESTED | no music app was played on the emulator, so `MusicListener` was not seen reading a real player |
| Permission denial | NOT TESTED | the notification-access-off path (`MusicState.enabled` false, so no playback) is not covered by a device test |
| Rhythm behaviour | PASS (loops only) | rhythmic loops are used. There is no beat detection, and none is claimed |
| No microphone permission | PASS | CI "Check packaged permissions" step (only INTERNET and the optional ACCESS_COARSE_LOCATION) |

## 21.7 Android

| Check | Result | Evidence |
|---|---|---|
| Build (debug and release) | PASS | CI "Assemble Android APKs" in every run |
| Emulator | PASS | API 35 emulator, 10/10 device tests |
| Physical device | NOT TESTED | none available |
| Widget sizes (2×2, 4×2, 4×4) | PASS | device: `captureWidgetSizes`, all three sizes in light, dark and system themes |
| Different launchers | NOT TESTED | only the emulator's default launcher; the pin dialog result is in the capture notes below |
| Memory consumption | NOT TESTED | not profiled |
| Battery consumption | NOT TESTED | not profiled. By design: a 15-minute periodic job, no foreground service, a 24 fps software-drawn view only while the app is open |
| Application stability | PASS (emulator) | no crash in the scripted 2-minute sessions of runs 47664824184, 47665798589 and 47666809769. Earlier runs found that the hardware-accelerated live view brought down the software-rendered emulator. It now draws in software at 24 fps, and the crash has not recurred |
| Widget refresh behaviour | PASS | device: `widgetBoundaryAndPermissions`; refresh on import, tap and provider or theme change, a reset alarm, and a 15-minute job |
| Background services | PASS | the manifest has no foreground service; the music listener runs only if you enable notification access |
| Permission handling | PASS | CI permission check; device: `widgetBoundaryAndPermissions` |
| Device restart behaviour | NOT TESTED | no reboot test |

## Captures

Reviewed captures are in [`screenshots/`](screenshots/):
- `before/before-widgets-and-app.jpg`: the pre-redesign app and widgets, built from the `pre-spec-checkpoint` commit (bd67c37) and captured on the same emulator.
- `after/`: widget sheets (light and dark, across the fresh, roaming, stale, near-limit, rain and no-data states), the pose sheet, hearts, app screens in both themes, settings, the pin dialog, the real home-screen widget, and the recording contact sheet.

These are compressed review copies (at most 1200 px) taken from the CI job log. The full-size PNGs, the recording (`klaude-demo.mp4`) and the debug APK are uploaded by every CI run as artifacts.
