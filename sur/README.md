# ChatGPTBackup SUR uniform container (additive sur/**, web untouched)
Live-read 2026-12-21: marcusdhaynes/ChatGPTBackup HEAD 6e395b4, no sur/ on main.
Android applicationId `com.somniel.chatgptbackup.durable` (existing identity), desktop `com.somniel.chatgptbackup`.
Derived from CI-green Pheme shell + file chooser/media permissions. Bundle =
prepare.sh web build minus sw.js, schema-2, pin somniel-sur-2026-1, unsigned in CI.
Manifest PROPOSED https://marcusdhaynes.github.io/ChatGPTBackup/sur/stable.json (not live).
Icon is a PLACEHOLDER solid PNG - replace with app icon before release.
iOS/TV/console: not staged here (Pheme iOS health/canonical TODO; TV leanback off - no use case).
Desktop health/rollback TODO inherited from Pheme. Unsigned artifacts only;
existing keystore signing is a separate approved step. versionCode=commit count
(verify > installed, esp. Tauri-generated).
## Native loss / honesty
Plain WebView today (.durable package, NOT .preview - live-verified build.sh). Losses: blob: export download no bridge (SHIP GATE), huge-ZIP WebView memory untested. File chooser added. Archives never bundled.
## Ship gate
blob-download bridge; large ZIP device test; versionCode must exceed durable 1.0.<count>
