# Release signing

Every Klaude release is signed with one permanent key, so a new version installs over the old one and keeps your data.

The key is **not** in this repository. CI reads it from two repository secrets:

| Secret | What it holds |
|---|---|
| `KLAUDE_KEYSTORE_B64` | The PKCS12 key file, base64-encoded |
| `KLAUDE_SIGNING_PASSWORD` | Its password |

Without them, CI builds an unsigned release APK and publishes only the test build.

Certificate SHA-256 (CI checks every release against it):
`33:53:8F:B1:71:85:F2:61:1A:A7:8A:1A:01:F6:6D:5B:E9:4A:E1:9C:1B:50:D9:76:39:AB:1F:C2:E6:3E:37:85`

Keep a private backup of the key file and password. If they are lost, future releases can't use this key, and everyone would have to uninstall once more.
