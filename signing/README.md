# Release signing key

`klaude-release.p12` is Klaude's permanent release key: every release is signed with it, so a new version installs over the old one. It is encrypted (PKCS12, AES-256, PBKDF2). CI unlocks it with the `KLAUDE_SIGNING_PASSWORD` repository secret; without the password it can't be used.

Certificate SHA-256: `33:53:8F:B1:71:85:F2:61:1A:A7:8A:1A:01:F6:6D:5B:E9:4A:E1:9C:1B:50:D9:76:39:AB:1F:C2:E6:3E:37:85`

Keep the password backed up somewhere safe. If it is lost, future releases can't be signed with this key, and everyone would have to uninstall once again.
