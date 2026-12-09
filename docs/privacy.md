# Privacy and security

| Data | Where it lives | Leaves the device? |
|---|---|---|
| Claude usage (percentages, reset times, capture time) | Encrypted vault: AES-GCM with an Android Keystore key, in `noBackupFilesDir` | No |
| Claude sign-in (claude.ai session cookies, or an OAuth token you pasted) | Same encrypted vault, entry `credential`. The sign-in page's cookies are removed from the WebView once captured | Sent only to Anthropic (claude.ai, api.anthropic.com) to read your usage |
| Plan name ("Pro", "Max 20x") | Private SharedPreferences | No |
| Nothing (public request) | — | status.claude.com is asked for the service status; no account data is sent |
| Nothing (public request) | — | api.github.com is asked for the latest Klaude release when you check for updates (by hand, or once a day if "Check automatically" is on). No account data is sent; GitHub sees your IP address. The APK is downloaded by your browser |
| Settings, pet state, cached rounded location and weather | Private SharedPreferences | No (backup is disabled) |
| Rounded location (0.1°) | — | Sent to Open-Meteo for weather. In IP mode, ipapi.co sees your IP address |

**Credentials:**
- Klaude never sees your Claude password: you log in on claude.ai's own page. Klaude keeps the session cookie it sets, or a token you paste, only in the encrypted vault, and sends it only to Anthropic.
- **Sign out** deletes the credential and the sign-in page's cookies and web storage. Wipe deletes it with everything else.
- Import files are parsed, and only the quota fields are kept. For example, a `sessionKey` or `access_token` that ends up in an import file by mistake is dropped before storage.
- All logging goes through `SafeLog`, which runs text through `Redact` (API keys, Bearer tokens, JWTs, `key=value` secrets including `sessionKey` and Cloudflare cookies, whole `Cookie:` header lines, long hex strings) and logs only the type of an exception, never its message.
- Error messages in the app never echo file contents.

**Permissions:**
- `INTERNET`.
- `ACCESS_COARSE_LOCATION`, optional and asked for only in Approximate mode.
- No microphone, no fine location. CI fails the build if any other permission appears.

**No notification access.** Klaude does not react to music and declares no notification-listener service; CI fails the build if one appears.

**Wipe:** "Disconnect / Wipe Data" deletes the vault and its key, settings, pet state, location and weather cache, the last update check (and music state left by an older build). It also cancels the background job.

**Tests:** device tests `liveSignInEncryptedAndSignOutClears`, `credentialsNeverReachWidgetOrLogs`, `widgetBoundaryAndPermissions` and `disconnectWipesLocalData`.
