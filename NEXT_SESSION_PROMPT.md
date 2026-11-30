# NEXT_SESSION_PROMPT.md — paste this into a fresh Claude Code session

The Qponix Android app is being **prepared for release outside Google Play** (Play allows SMS permissions only
for the default SMS app, so the full app — automatic SMS + WhatsApp — ships via GitHub Releases first, later
F-Droid / Samsung Galaxy Store). Work in the git worktree
`D:\AI_Agents\CuponsSMS\.claude\worktrees\admiring-shamir-8df616`
(branch `claude/admiring-shamir-8df616`). **Talk to the user in Hebrew** (the user writes in feminine forms — reply in feminine Hebrew).

## Before doing anything

1. Read `PROJECT_HANDOFF.md` → "Current effort — Release outside Google Play" (decision R1, what changed,
   next step), then `docs/RELEASE.md`.
2. `git status` and `git log --oneline -10`.
3. Verify: `.\gradlew.bat testDebugUnitTest assembleDebug assembleRelease lint`
   Expected: **319/319** tests, both builds SUCCESS, lint **0 errors**.
   If the worktree has no `local.properties`, copy it from `D:\AI_Agents\CuponsSMS\local.properties`.
   If results differ, the repo wins — investigate and document in `PROJECT_HANDOFF.md`.

## Status

- Step 1 ✅ — `targetSdk` 36 / `compileSdk` 36 + `compileSdkMinor = 1` (platform `android-36.1`), release signing
  from git-ignored `keystore.properties` (template `keystore.properties.example`), APK name
  `Qponix-<version>-release.apk`, `docs/RELEASE.md`.
- Notification permission ✅ (2026-11-30): asked together with the SMS permissions on the first "Scan SMS" tap
  (`ui/screens/home/ScanPermissions`); emulator-verified with the signed APK.
- Signing key ✅ (2026-11-30): `D:\Keys\qponix-release.jks`, `keystore.properties` in the worktree root; signed APK verified.
- Real phone ✅ (2026-11-30): Play Protect blocks phone-side install (SMS permissions) — installed over USB
  (`adb install --user 0`); user QA passed.
- **Released `v1.0.0`** ✅ (2026-11-30) on GitHub Releases; PRs #5, #6 merged into `main`.
- Obtainium ✗ (2026-11-30): Play Protect blocked installing Obtainium itself on the S22 — not a workaround.
- **Next:** choose the main channel with the user — Galaxy Store first (store install), then maybe F-Droid;
  developer verification (`docs/RELEASE.md` §5). Next APK needs `versionCode` 2+ and the same key.
- Was: the **user** creates the signing key + `keystore.properties` (`docs/RELEASE.md` §1) — never
  create, read or print the user's key passwords. Then: signed `assembleRelease`, install on a real phone and check the
  R8 build (SMS scan, real-time SMS, WhatsApp, backup export/import, language switch), version + CHANGELOG,
  `gh release create` only on the user's explicit OK (the repo is public).

## Rules

- Never commit `keystore.properties`, `*.jks`, `local.properties` (CLAUDE.md, `.gitignore`).
- `versionCode` must grow with every published APK; updates need the same signing key.
- No new hard-coded UI text in Kotlin: `appStringResource` / `UiText`; every new string needs a `values-en` entry;
  gendered strings use ICU `select` (CLAUDE.md).
- One change at a time: implement → tests → `testDebugUnitTest` green → `assembleDebug` → lint 0 errors →
  update `PROJECT_HANDOFF.md`, this file, `CHANGELOG.md` → local commit.
- Never skip/disable failing tests. Ask the user before important decisions. No push/PR/release unless asked.
  No network calls in the app (CLAUDE.md).
- Robolectric SDK is pinned to 34 in `app/src/test/resources/robolectric.properties`.
