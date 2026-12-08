# Happiness

Mochi has three hearts, shown with fractional fill and shown at the top right of the widget. The widget text reads "2.5 of 3 hearts".

| Reward | Hearts | Cooldown |
|---|---|---|
| Pet (stroke) | +¼ | 15 min |
| Play (double tap) | +½ | 15 min |
| Hug | +½ | 15 min |
| Coffee (the first tap of the morning) | +¼ | 4 h |
| Music playing | +¼ | 1 h |
| Coming back after 12 h or more | +½ | 12 h |

**Fading** follows what you and Mochi are doing:

| Mochi is… | One heart lasts | Steps |
|---|---|---|
| With you: your session usage is rising | 1 hour | a third every 20 minutes |
| Resting: usage not changing, or your sleep hours (default 23:00–07:00) | 4 hours | a third every 80 minutes |

- "Using Claude" is read from your imports. When a newer import shows a higher session percentage than the one before, the time between the two imports (if they are at most 3 hours apart) plus 20 minutes counts as use. Imports further apart count only the 20 minutes before the newer one.
- Your sleep hours always count as resting, even if the meter rises.
- Partly worn thirds carry over between use and rest, and a reward that fills the hearts starts a fresh third.
- Fading can be turned off in Settings ("Hearts fade: Off").
- Hearts never go below zero.

**What low hearts do:**
- Below 1.5 hearts Mochi looks as if he misses you; below 0.5 he looks a little sad.
- The app may add "Mochi would love a little time with you".
- That is all. There is no death, punishment, lost progress or guilt text.

**Storage:** the state lives in the private `mochi` preferences file (`PetStateCodec`, version 3, which also reads versions 1 and 2), so it survives app restarts and updates. "Clear Mochi's data" resets only the pet; "Disconnect / Wipe Data" resets everything.

**Tests:**
- JVM: `HappinessTest`, `CodecTest` and the usage tests in `PetEngineTest` in the Mochi repository.
- Device: `happinessPersistsAcrossRestart` in `VaultTestRunner`.
