# Happiness

Mochi has three hearts, filled in quarter steps and shown at the top right of the widget. The widget text reads "2.5 of 3 hearts".

| Reward | Hearts | Cooldown |
|---|---|---|
| Pet (stroke) | +¼ | 15 min |
| Play (double tap) | +½ | 15 min |
| Hug | +½ | 15 min |
| Coffee | +¼ | 4 h |
| Diet Coke | +½ | 4 h |
| Music playing | +¼ | 1 h |
| Coming back after 12 h or more | +½ | 12 h |

**Decay:**
- Mochi loses half a heart for every 12 waking hours you are away.
- Hours inside your sleep hours (default 23:00–07:00, set in Settings) do not count.
- Decay can be turned off in Settings with "Hearts fade slowly".
- Hearts never go below zero.

**What low hearts do:**
- Below 1.5 hearts Mochi looks as if he misses you; below 0.5 he looks a little sad.
- The app may add "Mochi would love a little time with you".
- That is all. There is no death, punishment, lost progress or guilt text.

**Storage:** the state lives in the private `mochi` preferences file (`PetStateCodec`, version 2, which also reads version 1), so it survives app restarts and updates. "Clear Mochi's data" resets only the pet; "Disconnect / Wipe Data" resets everything.

**Tests:**
- JVM: `HappinessTest` (7 tests) and `CodecTest` in the Mochi repository.
- Device: `happinessPersistsAcrossRestart` in `VaultTestRunner`.
