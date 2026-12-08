# Privacy and security

| Data | Where it lives | Leaves the device? |
|---|---|---|
| Claude and Codex usage (percentages, reset times, capture time) | Encrypted vault: AES-GCM with an Android Keystore key, in `noBackupFilesDir` | No |
| Claude sign-in (claude.ai session cookies, or an OAuth token you pasted) | Same encrypted vault, entry `credential`. The sign-in page's cookies are removed from the WebView once captured | Sent only to Anthropic (claude.ai, api.anthropic.com) to read your usage |
| Plan name ("Pro", "Max 20x") | Private SharedPreferences | No |
| Nothing (public request) | — | status.claude.com is asked for the service status; no account data is sent |
| Settings, pet state, cached rounded location and weather, music on/off | Private SharedPreferences | No (backup is disabled) |
| Rounded location (0.1°) | — | Sent to Open-Meteo for weather. In IP mode, ipapi.co sees your IP address |

**Credentials:**
- Klaude never sees your Claude password: you log in on claude.ai's own page. Klaude keeps the session cookie it sets, or a token you paste, only in the encrypted vault, and sends it only to Anthropic.
- **Sign out** deletes the credential and the sign-in page's cookies and web storage. Wipe deletes it with everything else.
- Import files are parsed, and only the quota fields are kept. For example, a `sessionKey` or `access_token` that ends up in a Codex file by mistake is dropped before storage.
- All logging goes through `SafeLog`, which runs text through `Redact` (API keys, Bearer tokens, JWTs, `key=value` secrets including `sessionKey` and Cloudflare cookies, whole `Cookie:` header lines, long hex strings) and logs only the type of an exception, never its message.
- Error messages in the app never echo file contents.

**Permissions:**
- `INTERNET`.
- `ACCESS_COARSE_LOCATION`, optional and asked for only in Approximate mode.
- No microphone, no fine location. CI fails the build if any other permission appears.

**Music:**
- Android shares media-session playback state only with apps the user enables under Notification access, so that is the opt-in.
- Klaude reads only "playing" or "not playing". It does not read titles or notification contents.
- You can also turn on "I'm listening to music" by hand.

**Wipe:** "Disconnect / Wipe Data" deletes the vault and its key, settings, pet state, location and weather cache, and music state. It also cancels the background job.

**Tests:** device tests `liveSignInEncryptedAndSignOutClears`, `credentialsNeverReachWidgetOrLogs`, `codexImportValidatesAndNormalises`, `widgetBoundaryAndPermissions` and `disconnectWipesLocalData`.
