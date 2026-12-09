# Mochi's behaviours

Every state Mochi can show, generated from `mochi/core/.../engine/Clips.kt`. The right-hand column is what makes `PetEngine` choose each one. Reactions are combined by priority: user 100 > ritual 90 > quota 60 > music 50 > coding 45 > greeting 40 > weather 30 > idle activity 20 > baseline. Weekend only changes the choices; it is not a separate state.

> Klaude itself no longer reacts to music, so the engine's music states below are never triggered in the app.

**Awake or asleep is decided by your usage.** While your session percentage is not changing, Mochi sleeps, day or night. When a newer import shows it rising, Mochi wakes and roams the platform, picking a new spot and a way of getting there (walk, explore, hop, a curious look or a pause) every 8 seconds. That lasts for the time between the two imports plus 20 minutes, and then Mochi falls asleep where the walk ended. Mochi's position no longer follows the end of the usage fill. A tap wakes Mochi for 5 minutes. Night (22:00–06:00) is always sleep unless you tap.

The 16 moods (neutral, happy, loved, excited, curious, surprised, focused, chill, sleepy, asleep, concerned, grumpy, shy, missing, sad, celebrate) colour any of these. They come from the clip, the hearts and the time of day.

| Clip | Family | Kind | Duration | Shown when |
|---|---|---|---|---|
| `idle_breathe` (Idle breathing) | idle | loop | 2.4 s | Baseline when nothing else applies |
| `walk` (Walk along the platform) | idle | one-shot | 4.8 s | Roaming while usage rises; idle activity |
| `hop` (Hop) | idle | one-shot | 1.2 s | Roaming while usage rises; idle activity |
| `explore` (Explore the platform) | idle | one-shot | 3.6 s | Roaming while usage rises; idle activity |
| `curious_look` (Curious reaction) | interaction | one-shot | 2.2 s | First ever tap; usage crosses the notice threshold (70%) |
| `surprised` (Surprised reaction) | interaction | one-shot | 0.9 s | Tap while coding |
| `playful_annoyance` (Playful annoyance) | interaction | one-shot | 1.1 s | Burst of taps |
| `sad_to_happy` (Sad to happy) | idle | transition | 1.4 s | "Cheer up" when hearts < 1.5 |
| `relax` (Relax) | rest | loop | 3.0 s | Session capped at 100%; long inactivity |
| `breathe_slow` (Slow breathing) | rest | loop | 3.2 s | Night baseline before sleep |
| `milestone` (Milestone) | celebration | one-shot | 1.8 s | Idle activity / celebration pool |
| `missing_glance` (Missing the user) | idle | one-shot | 2.4 s | Returning after ≥ 8 h away (gentle, once) |
| `wake_up` (Wake up) | morning | transition | 2.2 s | First tap while asleep; sleep ends |
| `stretch` (Stretch) | morning | one-shot | 1.8 s | Idle activity (morning) |
| `coffee_sip` (Drink coffee) | morning | one-shot | 3.2 s | First tap of the morning (+¼ heart) |
| `yawn` (Yawn) | morning | one-shot | 1.8 s | Idle activity (evening/morning) |
| `brush_teeth` (Brush teeth) | morning | one-shot | 3.0 s | Idle activity (morning) |
| `breakfast` (Eat breakfast) | morning | one-shot | 3.0 s | Idle activity (morning) |
| `water_plants` (Water plants) | morning | one-shot | 3.2 s | Idle activity (morning) |
| `open_laptop` (Open laptop) | coding | transition | 0.9 s | Coding starts |
| `typing` (Type on laptop) | coding | loop | 1.2 s | Coding loop (variant every 40 s) |
| `reading_docs` (Read documentation) | coding | loop | 3.6 s | Coding loop variant |
| `thinking` (Think) | coding | loop | 3.0 s | Coding loop variant |
| `debugging` (Debug) | coding | loop | 2.4 s | Coding loop variant |
| `task_error` (React to a task error) | coding | one-shot | 1.4 s | Task error event while coding |
| `limit_warning` (Approaching usage limit) | coding | one-shot | 1.8 s | Usage crosses 90% |
| `quota_reset` (Celebrate usage reset) | celebration | one-shot | 1.8 s | Session window resets |
| `close_laptop` (Coding to rest) | coding | transition | 0.9 s | Coding ends |
| `tap_react` (Single-tap reaction) | interaction | one-shot | 0.9 s | Single tap (default) |
| `happy_bounce` (Happy bounce) | interaction | one-shot | 1.4 s | Double tap / Play (+½ heart); first tap after ≥ 8 h |
| `wave` (Wave) | interaction | one-shot | 1.6 s | "Cheer up" when hearts ≥ 1.5 |
| `hug` (Hug) | interaction | one-shot | 1.8 s | Hug button (+½ heart) |
| `peekaboo` (Peekaboo) | interaction | one-shot | 2.2 s | Long press |
| `tickled` (Ticklish reaction) | interaction | one-shot | 1.4 s | Stroke / Pet (+¼ heart) |
| `welcome_back` (Welcome back) | interaction | one-shot | 2.0 s | First tap after ≥ 24 h away |
| `headphones_on` (Put on headphones) | music | transition | 0.9 s | Music starts (media session or manual toggle) |
| `groove` (Groove) | music | loop | 1.6 s | Music loop (variant every 24 s; +¼ heart, hourly) |
| `head_bob` (Move head to the rhythm) | music | loop | 1.0 s | Music loop variant |
| `air_guitar` (Air guitar) | music | loop | 1.2 s | Music loop variant |
| `singing` (Sing along) | music | loop | 1.6 s | Music loop variant |
| `dance_spin` (Spin) | music | one-shot | 1.6 s | Idle activity while music plays |
| `chill_beats` (Relax to music) | music | loop | 2.4 s | Music loop variant (night) |
| `headphones_off` (Remove headphones) | music | transition | 0.9 s | Music stops |
| `night_sleep` (Sleep with a nightcap) | rest | loop | 3.2 s | Sleep hours |
| `blanket_nap` (Sleep under a blanket) | rest | loop | 3.6 s | Sleep after long inactivity |
| `power_nap` (Power nap) | rest | loop | 3.4 s | Morning and daytime sleep while usage is not changing |
| `late_coffee` (Late-night coffee) | rest | one-shot | 3.2 s | Coffee at night; coding starts at night |
| `stargazing` (Watch the stars) | rest | loop | 4.0 s | Idle activity (clear night) |
| `weekend_reading` (Weekend reading) | rest | loop | 4.2 s | Idle activity (weekend) |
| `umbrella_open` (Open umbrella) | weather | transition | 1.0 s | Rain starts |
| `umbrella_walk` (Walk with umbrella) | weather | loop | 2.4 s | Raining baseline |
| `puddle_jump` (Jump in puddles) | weather | one-shot | 1.4 s | Rain stops |
| `windy_scarf` (Wear a scarf) | weather | loop | 1.6 s | Windy baseline |
| `wind_react` (React to wind) | weather | one-shot | 1.2 s | Wind starts |
| `sunbathing` (Sunbathe) | weather | loop | 4.0 s | Idle activity (clear day) |
| `coke_sip` (Drink Diet Coke) | celebration | one-shot | 3.0 s | Not reachable in the app (no ClawdMoji art) |
| `coke_raise` (Raise the can) | celebration | one-shot | 1.6 s | Celebration pool |
| `happy_jump` (Happy jump) | celebration | one-shot | 1.2 s | "Good job" |
| `confetti` (Confetti celebration) | celebration | one-shot | 2.0 s | Weekly window resets |

Specific rules:
- **Tap**, checked in this order:
  1. after 24 h or more away: welcome back
  2. asleep at night: wake up
  3. the very first tap: curious look
  4. a burst of taps: playful annoyance
  5. after 8 h or more away: happy bounce
  6. the first tap of the morning: coffee
  7. asleep (daytime, no usage): wake up
  8. while coding: surprised
  9. otherwise: tap reaction
- **Quota:** a reaction plays only when usage crosses a band (70% notice, 90% warning, 100% capped), with 5 points of hysteresis. A reset is celebrated only on fresh data that shows a new window. Stale data never triggers a reaction.
- **Idle activities:** at most one per 75-second slot. Roughly half the slots stay calm. Each activity then waits 10 minutes before it can repeat.
- **Music and coding:** each has a transition in and out, with loop variants every 24 s (music) or 40 s (coding).
- **Weather:** the umbrella, puddle and wind states play only from real, fresh weather data. With no location or no data the weather is unknown, and Mochi behaves as on a calm day.
