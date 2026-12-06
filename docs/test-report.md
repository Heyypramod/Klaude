# Test report

Results use the spec's three values: **PASS** (the test was run and passed), **FAIL**, and **NOT TESTED** (with the reason). Nothing is marked PASS without a run.

## Where the evidence comes from

- **Mochi JVM tests:** 66 tests in the Mochi repository (`ArtTest` 18, `CodecTest` 3, `EnvTest` 10, `HappinessTest` 9, `PetEngineTest` 26). All passed locally at commit f094ad8. Mochi's GitHub CI was green for ac9844a and earlier; the newest commit's CI is listed in the final report.
- **Klaude on-device tests:** `VaultTestRunner`, 10 tests, on the CI Android 15 (API 35) emulator. Every run in this round passed all 10 (runs 47630140804, 47654626971, 47657735705, 47658420406 and VISUAL_RUN).
- **Captures:** widget renders made on the device by `captureWidgetSizes` at 420 dpi, and app screenshots taken over adb. They were reviewed from the job log, which holds compressed review copies (see `.github/run-vault-tests.sh`).
- **Not available:** a physical phone, other launchers, battery and memory profiling.

## 21.1 Visual

| Check | Result | Evidence |
|---|---|---|
VISUAL_ROWS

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
| Live animation in the app, watched on screen | APP_ANIM | APP_ANIM_EVIDENCE |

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
| Application stability | STABILITY | STABILITY_EVIDENCE |
| Widget refresh behaviour | PASS | device: `widgetBoundaryAndPermissions`; refresh on import, tap and provider or theme change, a reset alarm, and a 15-minute job |
| Background services | PASS | the manifest has no foreground service; the music listener runs only if you enable notification access |
| Permission handling | PASS | CI permission check; device: `widgetBoundaryAndPermissions` |
| Device restart behaviour | NOT TESTED | no reboot test |

## Captures

CAPTURE_NOTES
