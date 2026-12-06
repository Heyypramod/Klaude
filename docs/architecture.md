# Architecture

```
tools/export_usage.py (Claude Code status line) ─┐
tools/export_codex_usage.py (Codex CLI logs) ────┤  file → Import in app
                                                 ▼
QuotaImport / CodexImport ──► LocalVault (Keystore AES-GCM) ──► Usage.current() ──► ProviderUsage (fresh / stale / unavailable)
                                                                                        │
MusicListener (media sessions) ─► MusicState ─┐                                         │
EnvStore (location mode, Open-Meteo) ─────────┼─► PetHost ─► PetEngine.reduce ─► PetStore + RenderPlan
Prefs (settings) ─────────────────────────────┘                                         │
                                                                                        ▼
WidgetModel (text) + StageArt (sky + session bar + Mochi) + HeartsArt + weekly meter ─► UsageWidget (RemoteViews)
                                                                       MochiView (live, in the app)
```

- `mochi/` is vendored from the Mochi repository by `tools/sync_mochi.sh`. Its version is in `mochi/MOCHI_VERSION`. Vendoring means CI does not need access to a second private repository.
- **Widget updates are event-driven:**
  - a tap on Mochi (with a return to the baseline pose when the reaction ends)
  - an import
  - music starting or stopping
  - a settings change
  - an inexact alarm just after the next real quota reset
  - the system's 30-minute `updatePeriodMillis`
  - a 15-minute `JobScheduler` job, which only runs while a widget is placed

  Each update draws one still pose, because RemoteViews cannot animate cheaply.
- **Themes:** System, Light or Dark, from a setting. With System on Android 12+, both light and dark bitmaps and colours are attached (`setIcon` / `setColorInt` night variants) and the launcher picks one. On older versions the current mode is drawn.
- **Layouts:** square (2×2), wide (4×2) and large (4×4) share the same view ids, chosen from the widget's size.
