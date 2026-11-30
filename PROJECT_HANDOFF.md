# PROJECT_HANDOFF.md — Qponix (CuponsSMS)

> Single source of truth for the current project status. Updated after every completed fix-group.
> If this file contradicts the actual repository state, **the repository wins** — resolve, document, regenerate.

## Project overview

Android app (Hebrew, RTL, fully offline) for managing digital coupons / gift cards received via SMS and WhatsApp.
Kotlin + Jetpack Compose (Material 3), Clean Architecture + MVVM, Room 2.6.1, Hilt 2.52, DataStore, WorkManager.
Package `com.cupons.sms`, minSdk 26, targetSdk 36 (compileSdk 36.1), AGP 8.13.2, Gradle wrapper 9.0.0, JDK 17.
Layers: `data/` (Room, SMS parsing, repo impl), `domain/` (models, repo interface, use case), `ui/` (Compose + ViewModels), `di/` (Hilt).

## Current effort — Release outside Google Play (2026-11-29) 🔄 IN PROGRESS

Requested by the user: publish the app. Google Play allows `READ_SMS` / `RECEIVE_SMS` only for the default SMS
app, and coupon management is not a permitted exception, so automatic SMS scanning cannot ship on Play.
Branch `claude/admiring-shamir-8df616` (git worktree `.claude/worktrees/admiring-shamir-8df616`), based on
`origin/main` @ 404d869 (after PR #4). Local commits only; no push/PR until the user asks.

**Status:** `testDebugUnitTest` **319/319** · `assembleDebug` + `assembleRelease` SUCCESS · lint 0 errors.

### Decisions (user, 2026-11-29)
- **R1 — Channel:** the full app (automatic SMS + WhatsApp) is distributed outside Play — GitHub Releases first,
  F-Droid / Samsung Galaxy Store later. A limited Play version (no SMS permissions) is optional, later, and would
  use a separate package name (e.g. `com.cupons.sms.lite`); `com.cupons.sms` stays with the full app.

### Step 1 — what changed (build ready for release)
- `compileSdk` 36 + `compileSdkMinor = 1` (installed platform is `android-36.1`), `targetSdk` 36 (Android 16).
  API 36 review: edge-to-edge already on (`enableEdgeToEdge`), no `onBackPressed`, no orientation lock — no code
  changes needed. Robolectric stays pinned to SDK 34.
- Release signing from `keystore.properties` at the project root (git-ignored; template
  `keystore.properties.example`). Without it `assembleRelease` produces an unsigned APK.
- Output file name `Qponix-<versionName>-<buildType>.apk` (`base.archivesName`).
- `docs/RELEASE.md`: creating/backing up the key, signed build, `apksigner verify`, GitHub Release, install
  instructions, Android developer verification (2027 global), other stores.

### Exact next step
1. ✅ (2026-11-30) User created `D:\Keys\qponix-release.jks` + `keystore.properties` (worktree root, git-ignored).
   Signed `Qponix-1.0.0-release.apk` built and verified (APK Signature Scheme v2, targetSdk 36).
   Signing certificate SHA-256: `ed14ed2124d0c34730b7388f1acfa2b5bb3a011657643cebc866719c9d690af5`.
   Installing over a debug build fails (different signature): export a backup, uninstall, install, import.
   Emulator (API 35) with the signed R8 APK, 2026-11-30 — no crash, no R8 issue: SMS permission + inbox scan (6),
   real-time SMS (Hebrew + English), new-coupon notification, Detail + swipe, mark as used → Archive, switch to
   Hebrew (RTL), backup export (8 coupons + 1 usage log, JSON keys intact) and restore (8 duplicates skipped).
   Not covered: WhatsApp (no WhatsApp on the emulator), expiry reminders, Android 8–12.
   Finding (existing behavior, not a release regression): on Android 13+ `POST_NOTIFICATIONS` is requested only
   when the user turns on a notification switch in Settings, so a new user gets no new-coupon notifications until
   then (Settings shows "Blocked: notification permission was not granted").
   **Fixed (2026-11-30, user's OK):** the first "Scan SMS" tap now asks for notifications together with the SMS
   permissions (`ui/screens/home/ScanPermissions`, `ScanPermissionsTest` 4). Once SMS is granted the scan never asks
   again — after a refusal, the Settings switches still request it. Emulator (signed APK, permissions revoked): two
   dialogs on the first tap, Settings shows both notification switches on, no dialog on the next scan.
2. Real phone (Samsung Galaxy S22, Android 16), 2026-11-30: installing the APK from the phone (file manager)
   was **blocked by Play Protect enhanced fraud protection** — "This app can request access to sensitive data",
   no "install anyway". It blocks sideloads from browsers / messaging apps / file managers when the app requests
   `READ_SMS` / `RECEIVE_SMS` / accessibility (185+ markets since 2025). Installed via USB instead
   (`adb install --user 0 …` — not an internet-sideloading source); launches OK. Phone has a second user (150,
   Secure Folder): `pm`/`am` commands need `--user 0`. **Distribution impact:** users downloading the APK from
   GitHub hit the same block (only workaround: turn off Play Protect app scanning). Before `gh release create`,
   check whether installs via F-Droid / Galaxy Store / Obtainium are treated as store installs (likely not blocked)
   and decide the primary channel with the user (`docs/RELEASE.md` §4).
   ✅ User QA on the phone (2026-11-30): "everything seems to work" (checklist: scan + permission dialogs,
   real-time SMS notification, WhatsApp, language switch, backup export/import). Not covered: Android 8–12.
3. ✅ (2026-11-30, user's OK) **Released `v1.0.0`** on GitHub Releases (tag on `main` f56445f — same code as the
   tested APK; PRs #5 and #6 merged): https://github.com/DebbWass/Qponix/releases/tag/v1.0.0 — asset
   `Qponix-1.0.0-release.apk`, file SHA-256 `b20f5545d9e09f164812dd2a861bfcf1e1a0c23aec48abcddc9d7c4c22b0ea83`.
   Release notes (Hebrew + English) explain the Play Protect block and both workarounds. `CHANGELOG.md` has `[1.0.0]`.
4. ✗ Obtainium (2026-11-30): the user could not even install Obtainium itself from its GitHub page on the S22 —
   Play Protect blocked it (Obtainium is not on Play). So Obtainium is no way around the block for ordinary users.
   **Next:** decide the main channel with the user — Samsung Galaxy Store first (preinstalled on Samsung phones, a
   store install, not internet sideloading; SMS permissions at Samsung's discretion), then possibly F-Droid (its
   client is itself sideloaded — may hit the same block).
   Developer verification registration (`docs/RELEASE.md` §5) before global enforcement in 2027.
   Next APK: `versionCode` 2+, same signing key.

---

## Previous effort — Multi-language support (Hebrew + English) (2026-11-29) ✅ ALL PHASES (0, 0b, 1, 2) COMPLETE (merged as PR #4)

Requested by the user: explore multi-language support, then implement. Branch `claude/gallant-ramanujan-41f486`
(git worktree `.claude/worktrees/gallant-ramanujan-41f486`), based on `main` @ 7051110 (after PR #3).
Local commits only; no push/PR until the user asks. Full plan, options and risks: `docs/I18N_ASSESSMENT.md`.

**Status:** `testDebugUnitTest` **315/315** · `assembleDebug` SUCCESS · lint 0 errors (42 warnings).

### Decisions (user, 2026-11-29)
- **I1 — Languages:** Hebrew and English only (UI and message parsing). Arabic/Russian out of scope for now.
- **I2 — Default UI language:** follow the phone language, for new and existing users (no one-time Hebrew pin).
  English phones → English UI; any other language → Hebrew (`values/` is Hebrew). Override in Settings.
- **I3 — Only the UI is translated:** coupon content (code, sender, message text, notes, currency) stays in its
  original language; parsing is independent of the UI language.
- **I4 — Hebrew gender:** user-selectable זכר / נקבה / אחר; *אחר* = neutral phrasing. Proposed default: neutral.
- **I5 — Message dates:** numeric dates day-first by default, plus month-first (US) support via the approved
  decision ladder + one-tap swap + per-sender memory + optional setting (`docs/I18N_ASSESSMENT.md` §3.3).

### Phase 0 — what changed
- `util/UiText.kt` (resource ID + args, plural, nested args; `resolve(context)`, `@Composable asString()`).
- All UI literals → `res/values/strings.xml` + `strings_{home,detail,add,settings,keywords_stats,notifications,backup}.xml`.
- `Home/Detail/AddCoupon/SettingsViewModel` expose `UiText`; `CouponTab.labelRes`; `BackupCodec`, `ImportManager`,
  `ExportManager` return `UiText` errors; `NotificationHelper` uses resources.
- Stored markers named as data: `Coupon.MANUAL_SENDER`, `CouponRepositoryImpl.CORRECTION_PREFIX` (unchanged values).
- Hebrew plurals fixed (יום אחד / יומיים, counts). Numeric date patterns use `Locale.ROOT`.
- Tests: new `UiTextTest` (6). **Updated assertions (not behavior regressions):** `HomeViewModelTest`,
  `SettingsViewModelTest` compare `UiText` resource IDs instead of Hebrew text; `PrivacyTest`,
  `BackupRoundTripTest` resolve the `UiText` error before checking it does not quote file content.
- Docs: I18N_ASSESSMENT (status), CHANGELOG, CLAUDE.md (language rules), TECH_SPEC §10, TESTING, README.

### Phase 0b — what changed (selectable Hebrew addressing)
- `util/Gendered.kt`: `GrammaticalGender`, `Gendered.apply` (ICU `select`), `LocalGrammaticalGender`,
  `appStringResource` / `appPluralStringResource` — used everywhere instead of Compose `stringResource`.
- 47 strings in `{gender, select, male {…} female {…} other {…}}` form (other = neutral). Default: neutral.
- `AppPreferences.grammaticalGender` (`ui_grammatical_gender`); `MainActivity` provides it; `UiText.resolve(…, gender)`;
  `NotificationHelper.notifyNewCoupon(…, gender)` from `MessageIngestor`.
- Settings → "תצוגה" → "פנייה בממשק" (FilterChips), gated by `R.bool.gender_selectable`.
- Fix: double spaces around "•" in two Detail strings were collapsed by aapt → escaped.
- Tests: `GenderedTest` (5), `GenderedResourcesTest` (4, incl. source scan), `AppPreferencesTest` +1.
  **Updated:** `MessageIngestorTest` verifies the new `gender` argument (stubbed FEMALE).
- Emulator check (API 35, English system): live switching, persistence across restart, Home/Settings/Add in all
  three forms. Limitation: Hebrew plural forms follow the system language's plural rules ("2 ימים" on a
  non-Hebrew system; "יומיים" on Hebrew phones — covered by an `iw` unit test).

### Phase 1 — what changed (English UI)
- `res/values-en/*` (complete), `bools.xml` (`gender_selectable`, `ui_is_rtl`), `res/xml/locales_config.xml`.
- AppCompat 1.7.0: `MainActivity : AppCompatActivity`, AppCompat theme, `AppLocalesMetadataHolderService`
  (autoStoreLocales), `android:localeConfig`. `util/AppLanguage` + `AppLanguageController` (Hilt @Binds).
- Settings: language chips; `SettingsViewModel.language` / `setLanguage`.
- Direction from `R.bool.ui_is_rtl` (forced RTL removed). `ContentDirection` on all content texts.
- `NotificationHelper`: localized context (API < 33 mirror), BidiFormatter isolation; channels re-created in
  `MainActivity.onCreate`. `ui/components/CouponText.kt`: `displaySender`, `displayName`, `displayUsageNote`.
- `bundle.language.enableSplit = false`. Auto-mirrored chevron in Settings.
- Tests: `EnglishUiTest` (6), `AppLanguageTest` (5), `SettingsViewModelTest` +1 (fake `AppLanguageController`).
- Emulator (API 35, English system): English LTR by default; Hebrew SMS shown correctly in English UI (bug found
  and fixed: needed `ContentDirection`); switch to Hebrew immediate; English notification + channel names.
- Not verified: a device on Android 8–12 (the `localizedContext` path is unit-tested only).

### Phase 2 — what changed (English messages + month-first dates)
- Tests first: `SmsParserRegressionTest` +5 pins (green on old code), `SmsParserEnglishTest` (19, red → green).
- `data/sms/DateHints.kt` (`DateOrder`, `DateHints`, `ExpiryResolution`); `SmsParser.resolveExpiry` ladder,
  textual-date normalization, new code patterns 4b/4c/4d, blocklist + stopwords, £.
- `AppPreferences`: `senderDateOrders` / `setSenderDateOrder`, `englishDateOrder`, `dateHints()`; hints passed by
  `MessageIngestor`, `SmsReader.readAll(…, hints)`, `ImportFromSmsUseCase`, Settings rescan.
- `DetailViewModel(repository, parser, prefs, couponId)`: `expirySuggestion` + `applyExpirySuggestion()`;
  Detail amber card. Settings: English-date order chips (Keywords section).
- **Updated tests:** `DetailViewModelTest` (new constructor, +3), `ImportFromSmsUseCaseTest` / `PrivacyTest`
  (`readAll` stubs take the 4th `hints` argument), `AppPreferencesTest` +2.
- Emulator: 12/31/2026 → 31 Dec; ambiguous date + suggestion; swap → 6 May; sender memory applied to the next SMS.

### Manual QA (phases 0 + 0b + 1 + 2)
- Android 8–12 device: pick English in-app → screens and a new-coupon notification are in English.
- On a device in Hebrew: every screen, dialog, snackbar, toast and notification reads as before (except the
  corrected plurals). Settings slider: "יום אחד" / "יומיים" / "5 ימים".

### Exact next step
The Hebrew + English plan is complete. User's choice next: push the branch / open a PR to `main`; device QA
(Android 8–12); optional follow-ups in `docs/I18N_ASSESSMENT.md` (Phase 2 "Not done"); real English sample
messages from the user would still help tune the parser.

---

## Previous effort — One-year expiry for coupons without a date (2026-11-29) ✅ COMPLETE (merged as PR #3)

Requested by the user: a coupon that has no expiry date and was received more than a year ago is treated as
expired. Branch `claude/coupons-no-expiry-date-4bd751` (git worktree
`.claude/worktrees/coupons-no-expiry-date-4bd751`), based on `main` after PR #2 (engineering review) was merged.
Local commits only; no push/PR until the user asks.

**Status:** `testDebugUnitTest` **258/258** · `assembleDebug` SUCCESS · lint 0 errors.

### Decisions
- **D19 — Implicit expiry:** effective expiry = `expiresAt`, else `receivedAt` + **1 calendar year** (computed
  in UTC so it is deterministic; 29/02 → 28/02). An explicit date always wins. Applies to `Coupon.isExpired` /
  `state`, home tabs, statistics and the tab-boundary timer.
- **D20 — No "expiring soon" without a date:** "פג בקרוב" and expiry reminders keep using explicit dates only
  (the card has no date to show). Implementation choice, reported to the user — easy to extend if wanted.

### What changed
- `domain/model/ExpiryRules`: `NO_EXPIRY_VALIDITY_YEARS`, `implicitExpiry(receivedAt)`, `effectiveExpiry(c)`,
  `isExpired(c, now)`, `isImplicitlyExpired(c, now)`; `nextBoundary` also schedules the implicit expiry moment.
  `isExpired(expiresAt, now)` (explicit only) is kept.
- `Coupon.isExpired`, `HomeViewModel` tab split and `StatisticsViewModel` counts use `ExpiryRules.isExpired(c, now)`.
- `DetailScreen`: row "תוקף: פג — עברה שנה מהקבלה" when there is no date and the coupon is expired.
- No DB/schema change; `ExpiryNotificationWorker` unchanged.
- Tests: new `ExpiryRulesTest` (5), `CouponTest` +2. **Updated fixtures (not behavior regressions):** `CouponTest`
  ("isExpired false when no expiry" → received within the last year), `HomeViewModelTest` and
  `StatisticsViewModelTest` used `receivedAt` ≈ 1970, which is now expired by D19; they now use recent receipt times
  and each asserts an old dateless coupon as expired.
- Docs: CHANGELOG `[Unreleased]`, TECH_SPEC (time-based status), TESTING (258), README (258).

### Manual QA
- On a device: a dateless coupon received > 1 year ago appears under "פגי תוקף" with the "פג תוקף" label and the
  detail row; adding a future expiry date moves it back to "בתוקף"; statistics count it as expired.

### Exact next step
Nothing is in a broken state. User's choice: push the branch / open a PR to `main`, and run the Manual QA above.

---

## Previous effort — Engineering review remediation (2026-11-26 → 2026-11-29, COMPLETE, merged to `main` as PR #2)

Source: `docs/ENGINEERING_REVIEW.md` (status table at its top). Work happened on branch
`claude/cuponssms-code-review-10b684` (git worktree `.claude/worktrees/cuponssms-code-review-10b684`).
One local commit per completed stage.

**Gating rule (unchanged):** a stage is complete only when `testDebugUnitTest` is fully green,
`assembleDebug` succeeds, and lint has 0 errors. Never skip/disable failing tests. Tests that asserted the
*old buggy behavior* may be updated to the new required behavior — always called out explicitly.

### Baseline (2026-11-26)
`assembleDebug` SUCCESS · `testDebugUnitTest` **116/116** (docs said 115; the multi-delete commit added one) ·
lint **0 errors, 47 warnings**.

### Stages
| # | Review section | Status |
|---|---|---|
| 1 | Balance, usage history, editing | ✅ COMPLETE (2026-11-26) — 158/158, lint 0/47, APK builds |
| 2 | Backup, restore, privacy | ✅ COMPLETE (2026-11-26) — 178/178, lint 0/47, APK builds |
| 3 | Permissions, notifications, ingestion | ✅ COMPLETE (2026-11-26) — 213/213, lint 0/47, APK builds |
| 4 | SMS parser accuracy | ✅ COMPLETE (2026-11-29) — 233/233, lint 0/47, APK builds |
| 5 | Home, detail navigation, statistics | ✅ COMPLETE (2026-11-29) — 247/247, lint 0/47, APK builds |
| 6 | Room schema export + upgrade verification + final docs | ✅ COMPLETE (2026-11-29) — 251/251, lint 0/47, APK builds |

### Decisions (approved by user, 2026-11-26)
- **D1 — Balance increase** → "correction entry": `usage_log` row with `amount_used = 0`,
  `balance_after = new`, auto note `תיקון יתרה +₪X` (+ user note). No schema change. Excluded from
  savings totals and Top merchants.
- **D2 — State policy (strict):** active / expired / pending → edit, mark used, delete.
  used / archived → read-only + delete. deleted → read-only + Restore only. Enforced in UI + repository.
- **D3 — Git:** local commit per stage, no push/PR until asked.
- **D4 — Communication:** talk to the user in Hebrew.
- **D5 — Restore identity:** `sms_id` if present, else content fingerprint code + sender + `created_at`.
  Existing records are skipped (never overwritten); their history from the file is not added.
- **D6 — Export scope:** all coupons (incl. deleted + pending) + all usage logs; preferences excluded.
- **D7 — System backup:** block everything — `allowBackup=false` + rules excluding all domains from cloud
  backup and device transfer. Device migration only via the manual file.
- **D8 — Export disclosure:** dialog explaining contents + checkbox "include original message text" (default on).
- **D9 — Notification controls:** two switches — "new coupon" (SMS + WhatsApp) and "expiry reminders".
- **D10 — Pending coupons:** notify "awaiting your approval"; no expiry reminders until approved.
- **D11 — Duplicates:** same sender + code (case-insensitive) within ±24h = same message; atomic check+insert.
  (Implementation choice, reported to user: deleted coupons also count, so a deleted coupon does not reappear.)
- **D12 — WhatsApp:** support both WhatsApp and WhatsApp Business.
- **D13 — Code casing (2026-11-29):** preserve original casing end to end; dedup stays case-insensitive;
  already-uppercased stored codes stay as they are.
- **D14 — Letters-only codes:** auto-import only after an explicit label (e.g. "קוד קופון:", "use code");
  otherwise pending. URL schemes / ordinary words are never codes.
- **D15 — Amounts:** value context wins; several different amounts without context → first one + pending;
  currency taken from the same amount token.
- **D16 — Lists:** every coupon by DB identity in all tabs (no hiding by code); swipe follows visible list.
- **D17 — Statistics:** totals per currency, no conversion; counts follow the home-tab rules, pending excluded.
- **D18 — Time-based status:** recompute on resume + one timer at the next boundary (no polling).

### Stage 1 — Balance, usage history, editing ✅ (2026-11-26)
- `CouponRepository.editDetails(couponId, newBalance?, ExpiryEdit, note)` — one `db.withTransaction`:
  reads current row, enforces `canEdit`, writes `setExpiry` (field-specific, nullable) + `updateBalance`
  + history entry. Returns `EditOutcome` (UPDATED / NO_CHANGE / NOT_ALLOWED / NOT_FOUND).
  Delta is computed from the DB row (rounded to agorot via `domain/model/Money`).
- Removed snapshot-based `updateCoupon` and `updateBalance(…, amountUsed, …)` from the interface;
  added field-specific `updateNotes`; `markAsUsed` / `deleteCoupon` / `restoreCoupon` are guarded and
  return `EditOutcome`.
- `domain/model/Coupon.kt`: `CouponState`, `canEdit/canMarkUsed/canDelete/canRestore`, `ExpiryEdit`,
  `EditOutcome`; `formatAmount` keeps agorot.
- `util/InputParsing.kt`: Empty / Valid / Invalid for money and dates; expiry edit → Remove / Unchanged / Set.
  `DateUtils.parseDateToEndOfDayMillis` now requires a full `DD/MM/YYYY` match and year 2000–2099.
- `DetailViewModel`: `isSaving` guard (no double save), `editError` keeps the dialog open with the entered
  values, `editCompletedCount` closes it on success, `restoreCoupon()`.
- `DetailScreen`: actions follow the state policy (read-only banner, Restore button, delete icon hidden when
  deleted); dialog keeps fractional values, field errors for amount/date, `rememberSaveable` inputs;
  history shows "תיקון יתרה" for `amount_used = 0`. `DateInputField` gained `errorText`.
- `AddCouponViewModel/Screen`: field errors for invalid amount/date, values kept + error on failed save.
- `UsageLogDao.getTopMerchants` ignores `amount_used = 0`.
- Tests: new `CouponEditTransactionTest` (18), `CouponStatePolicyTest` (7), `InputParsingTest` (7);
  `DetailViewModelTest` 3→9, `AddCouponViewModelTest` 5→9; `CouponRepositoryImplTest` moved to
  `editDetails`. **Updated old-behavior test:** `CouponTest.formatAmount…` asserted ₪499.6 → "₪500";
  now asserts "₪499.60" (the rounding was the reported defect).
- Existing data: legacy ₪0 history rows now render as "תיקון יתרה". No historical data repair performed.

### Stage 2 — Backup, restore, privacy ✅ (2026-11-26)
- New `util/BackupCodec.kt` (pure encode/decode + full validation). Format **v3** with `scope` metadata;
  v1/v2 still accepted (orphan logs skipped there; fatal in v3). Errors never quote file content.
- `ImportManager(ctx, db, couponDao, usageLogDao)`: read ≤ 20MB on IO → decode/validate → one
  `db.withTransaction` for coupons + logs. Identity per D5 (`CouponDao.findIdByFingerprint`).
  `ImportResult` gained `logsImported`. Never throws on bad input.
- `ExportManager(ctx, db, couponDao, usageLogDao, prefs)`: `buildSnapshot()` reads
  `CouponDao.getAllForBackup()` + logs in one transaction; `exportToUri(uri, includeRawSms)` writes via
  SAF (`"wt"`), cleans partial output, sets last-backup time only on success → `ExportResult`.
- Settings: Drive frequency UI + `BackupFrequency`/`driveBackupEnabled` prefs removed; accurate manual
  backup description; export disclosure dialog (D8) → `CreateDocument`; restore uses `OpenDocument`
  (json / text / octet-stream). Busy guard against double taps.
- Manifest: `allowBackup=false`, `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml`;
  `WRITE_EXTERNAL_STORAGE` removed.
- Logging scrubbed (SmsParser, SmsReceiver, SmsReader, WhatsApp service, ImportFromSmsUseCase,
  Import/Export): outcome codes + counts only; exceptions by class name.
- Tests: `BackupRoundTripTest` 7→19, new `privacy/PrivacyTest` (6), `SettingsViewModelTest` 2→4.
  **Updated old-behavior tests:** "v2 export declares version 2" → v3; "malformed json throws" → now
  returns an error (importer must never throw on bad input).

### Stage 3 — Permissions, notifications, ingestion ✅ (2026-11-26)
- `util/NotificationHelper`: `NotificationStatus` + `status(channel)`; `NewCouponNotificationPolicy`;
  `notifyNewCoupon(…, NewCouponNotice, …)`; lock-screen public versions without the code.
- `AppPreferences.newCouponNotificationsEnabled` (new key); `notifications_enabled` keeps meaning "expiry".
- `CouponDao.getCouponsExpiringBefore` excludes pending. `CouponDao.countIntakeDuplicates` (±24h, NOCASE,
  incl. deleted) replaces `countByCodeAndSender`; `CouponRepositoryImpl.insertCoupon` runs check+insert in
  one transaction; `isIntakeDuplicate` shared with `ImportManager`.
- New `data/ingest/MessageIngestor` (+ `IngestOutcome`) used by `SmsReceiver` and
  `WhatsAppAccessibilityService`. New `data/whatsapp/WhatsAppNotificationExtractor` (sync extraction).
- `SmsReader.readAll` is `suspend` (IO, cancellable) → `SmsScanResult`; `ImportFromSmsUseCase` →
  `ScanStatus` + duplicates count. `HomeViewModel`: no overlapping scans, `cancelImport()`,
  permission-denied callbacks, status messages, pending list from Room only. `HomeScreen`: separate
  READ/RECEIVE handling, tap-to-cancel.
- Settings: two notification switches + `POST_NOTIFICATIONS` request + status notices; "הרשאות SMS" section;
  WhatsApp accessibility-off warning; `SystemAccess` (injectable) + `refreshSystemStatus()` on ON_RESUME.
  Rescan parsing on an injected `@DefaultDispatcher` (new `di/DispatchersModule`).
- Tests: new `MessageIngestorTest` (7), `IntakeDedupTest` (8), `SmsReaderTest` (2),
  `WhatsAppNotificationExtractorTest` (6), `NotificationStatusTest` (4); `ImportFromSmsUseCaseTest` 3→5,
  `HomeViewModelTest` 4→8, `SettingsViewModelTest` 4→6, `PrivacyTest` updated.

### Stage 4 — SMS parser accuracy ✅ (2026-11-29)
- Regression suite `SmsParserRegressionTest` (20) written first — 15/20 failed on the old parser, confirming
  the review findings; all green after the changes.
- `SmsParser`: `CodePattern(explicitLabel, urlBased)` + candidate validation (`://` follows, `CODE_STOPWORDS`,
  inside-URL from non-URL pattern) → `CodeCandidate(credible)`; new weak Hebrew pattern 7b
  ("גיפט קארד ABC"); no uppercasing. Money: `MONEY_CURRENCY_BEFORE/AFTER`, `MONEY_CONTEXT_ONLY`,
  `VALUE_CONTEXT_BEFORE`, `parseNumber` (thousands vs decimal), mentions deduped per number, ambiguity flag;
  `extractCurrency` removed (currency from the chosen token). Dates: `DATE`/`DATE_END` whole tokens, ISO,
  `EXPIRY_CONTEXT_PATTERNS` then `FULL_DATE_TOKEN` fallback skipping `ISSUE_CONTEXT_BEFORE`; `parseDate` via
  `java.time.LocalDate` (strict), year-less → next occurrence. Review gate: weak code or ambiguous amount →
  confidence capped at 0.59 (pending).
- `AddCouponViewModel`: no uppercasing. Bug caught by the new tests and fixed: digits at the end of a code
  followed by ₪ (`AMB12345 ₪100`) were read as the amount.
- **Updated old-behavior tests:** `SmsParserTest` "coupon code is uppercase" → keeps casing;
  `AddCouponViewModelTest` "code input is uppercased" → keeps casing.

### Stage 5 — Home, detail navigation, statistics ✅ (2026-11-29)
- New `domain/model/ExpiryRules` (isExpired / isExpiringSoon / isLiveForCounting / nextBoundary);
  `Coupon.isExpired` delegates to it. New `util/AppClock` (+ `SystemAppClock`, bound in `di/DispatchersModule`'s
  `ClockModule`).
- `HomeViewModel(repo, importUseCase, prefs, clock)`: no `distinctBy(code)`; Deleted tab filtered + sorted;
  `_now` + `scheduleNextBoundary` timer + `refreshTime()` (HomeScreen ON_RESUME).
- Statistics: `UsageLogDao.getTotalUsedByCurrency` / `getMonthlyUsageByCurrency` (+ `CurrencyTotal`,
  `MonthlyCurrencyUsage`); `StatisticsViewModel(couponDao, usageLogDao, clock)` computes counts with
  `ExpiryRules`; screen shows `Money.formatTotals`, an "expired" card, per-currency monthly bars.
  Removed `CouponDao.getTotalExpiredValue/getActiveCouponsCount/getUsedCouponsCount` and
  `UsageLogDao.getMonthlyUsage` (`MonthlyUsage`).
- `util/SafeUrl` (normalize + open with BROWSABLE, NEW_TASK outside an Activity, ActivityNotFound → false);
  DetailScreen shows the link button only for valid URLs and toasts on failure; AddCoupon validates the URL.
- Tests: new `StatisticsQueriesTest` (1), `SafeUrlTest` (6); `StatisticsViewModelTest` rewritten (4),
  `HomeViewModelTest` 8→11, `AddCouponViewModelTest` 9→11. **Updated old-behavior test:**
  "duplicate codes are deduplicated" → "coupons sharing a code stay individually visible".

### Stage 6 — Upgrade verification + final docs ✅ (2026-11-29)
- `app/build.gradle.kts`: `ksp { arg("room.schemaLocation", "$projectDir/schemas") }`; committed
  `app/schemas/com.cupons.sms.data.db.AppDatabase/3.json` (identity hash 6b30c39c…).
- New `RoomUpgradeTest` (4): real v1 and fresh-install v2 DB files (DDL = exported v3 minus later columns,
  incl. `usage_log` + FK + indices + `room_master_table`) opened via `Room.databaseBuilder` + migrations;
  Room's schema validation passes; coupons (casing, balance, raw body, currency, used/deleted flags) and
  usage logs survive; DB writable afterwards; missing 2→3 migration throws; schema JSON hash == entities.
- Clean verification: `clean testDebugUnitTest assembleDebug lint compileDebugAndroidTestKotlin` →
  251/251, APK built, lint 0 errors / 47 warnings.
- Final docs: README (features, permissions, privacy, 251 tests), TECH_SPEC 1.4 (DB schema policy, security,
  phases), TESTING (+ RoomUpgradeTest, schema/parser rules), CHANGELOG `[1.4]`, CLAUDE.md, review status table.

### Manual QA still required (cannot run in JVM suite)
- Stage 1: on a device — edit balance + expiry together, rapid double-tap on Save, rotate while the dialog
  is open, Restore from the detail screen, TalkBack labels on the new banner/Restore button.
- Stage 2: export on **API 28** and **API 34+** (Downloads + a cloud provider like Drive app as SAF target),
  cancel the picker, restore a v2 file from the old app version, restore the same file twice,
  `adb shell bmgr backupnow com.cupons.sms` should report the app as not eligible / no data.
- Stage 3: clean install on **API 33+** → enable each switch → grant / deny / "don't ask again" → revoke in
  system settings and return (status must update). SMS: grant only READ, only RECEIVE, none; verify the
  **actual distribution route** (sideload vs store — SMS and accessibility can be "restricted settings").
  WhatsApp + WhatsApp Business on a real device: coupon message, a second message in the same chat
  (notification update → no duplicate), accessibility disabled. Real-time SMS + immediate inbox scan →
  one coupon. Lock screen shows no code.
- Stage 4: scan a real inbox with Hebrew and English coupon SMS (BuyMe / GoGift / matana4u, ISO dates,
  "₪1,250", multi-amount promos); confirm mixed-direction codes (e.g. `aBcD-12`) display and copy exactly in RTL.
- Stage 5: two coupons with the same code from different senders are both visible/editable/restorable; swipe in
  detail follows a searched/sorted tab; leave the app open across an expiry moment (tab changes without input);
  statistics with ₪ and $ coupons; tap "open site" with an invalid stored URL / with no browser installed.

### Exact next step (at the end of the review — superseded)
**All six review stages are complete.** Nothing is left in a broken state. Remaining work (user's choice):
1. Run the **Manual QA** checklist above on real devices (API 28, API 33+/34+, WhatsApp + Business).
2. Decide on pushing branch `claude/cuponssms-code-review-10b684` and opening a PR to `main` (not done — the
   user asked for local commits only). An untracked `AGENTS.md` in the worktree was not created by this effort
   and is intentionally left uncommitted.
3. Optional, not part of the review: CI workflow, release signing, the deferred items in TECH_SPEC §10.

---

## Previous effort — v1.3 hardening (2026-07-21, COMPLETE)

A project-wide expert review + improvement + automated-testing effort is underway, following the approved plan at
`C:\Users\Dorit\.claude\plans\project-wide-expert-review-improvement-drifting-stroustrup.md` (a copy of the audit + phases is summarized below).

### Phases
- **Phase 0 — Baseline** ✅ COMPLETE
- **Phase 1 — Critical fixes 1.1–1.7** ✅ COMPLETE
- **Phase 2 — Wiring/lifecycle 2.1–2.6 + lint errors** ✅ COMPLETE (lint now 0 errors)
- **Phase 3 — UI/ViewModel fixes 3.1–3.6** ✅ COMPLETE
- **Phase 4 — Version catalog + full JVM test suite (111 tests)** ✅ COMPLETE
- **Phase 5 — Full verification (clean)** ✅ COMPLETE (clean run: 111/111 tests, 0 lint errors, APK builds)
- **Phase 6 — Docs + final report** ✅ COMPLETE

## ALL PHASES COMPLETE ✅

### Follow-up (2026-07-21): GoGift gift-card support
User reported gogift.co.il coupons not detected. Root cause: custom keywords only pass the keyword gate
(stage 1), not code extraction (stage 2); `giftcard.gogift.co.il` was an unknown domain so no code pattern
matched. Fix in `SmsParser.kt`: added `gogift`/`gogift.co.il` keywords, a `gogift.co.il/.../CODE` URL pattern
(Pattern 8d, requires a digit in the code so path words like "redeem" aren't captured), and a certain-domain
confidence boost (`CERTAIN_COUPON_DOMAINS`). 4 new tests → **115 total, all green**; `assembleDebug` SUCCESS.
NOTE: the exact gogift URL structure was assumed (code = last path segment); awaiting a real example from the
user to confirm/adjust. Also flagged the rejectedIds caveat (rejected pending coupons are skipped forever).

Final state (clean run 2026-07-21): `assembleDebug` SUCCESS · `testDebugUnitTest` 115/115 · lint 0 errors, 47 warnings.
Docs updated: TECH_SPEC v1.3, README, CLAUDE.md, SETUP_GUIDE; created TESTING.md, CHANGELOG.md, LICENSE.
Nothing is left in a broken state. Remaining optional work (not started, low priority): CI workflow,
release signing config, the deferred cosmetic items (Color.kt names, i18n, nav-arg redesign) — all documented
in TECH_SPEC §10.
- **Phase 3 — UI/ViewModel fixes 3.1–3.6**
- **Phase 4 — Version catalog + full JVM test suite (~110–140 tests, Robolectric/MockK/Turbine)**
- **Phase 5 — Full verification (test/lint/build)**
- **Phase 6 — Docs (TECH_SPEC, README, TESTING.md, CHANGELOG.md) + final report**

**Gating rule:** a phase is complete only when `testDebugUnitTest` is fully green, build passes, and no new lint errors vs baseline. Never skip/disable failing tests.

## Completed so far

### Phase 4 — Version catalog + test suite (2026-07-21) ✅
`assembleDebug` SUCCESS; `testDebugUnitTest` **111/111 pass** across 16 suites; **lint 0 errors, 47 warnings** (down from 72 — catalog migration cleared UseTomlInstead).
- **4.1** `gradle/libs.versions.toml` `[libraries]` fully populated; `app/build.gradle.kts` migrated to `libs.*` refs. Added test deps: Robolectric 4.14.1, MockK 1.13.13, Turbine (now used), room-testing, work-testing, androidx.test core-ktx/junit(-ktx). `testOptions.unitTests.isIncludeAndroidResources = true`. `src/test/resources/robolectric.properties` pins `sdk=34`, `application=android.app.Application` (avoids booting Hilt app in tests).
- **4.2** New JVM test suites (all `src/test/`): SmsParserTest (32, extended), DateUtilsTest (7), CouponTest (12), CouponDao... covered via CouponRepositoryImplTest (11, Robolectric+Room: dedup matrix, updateBalance txn, markAsUsed idempotency, mapping, soft-delete), UsageLogDaoTest (5, aggregates + FK CASCADE), MigrationTest (4, hand-rolled v1 DDL → 1→2→3, data survival), AppPreferencesTest (8, atomic + comma sanitize + rejected ids), BackupRoundTripTest (7, v2 round-trip + usage-log remap + v1 compat + malformed + skip), ImportFromSmsUseCaseTest (3, auto/pending split + idempotency), HomeViewModelTest (4, tab split + dedup + multiselect), DetailViewModelTest (3, loaded/notFound), AddCouponViewModelTest (5, validation + EOD expiry + save), SettingsViewModelTest (2, flag independence), KeywordsViewModelTest (3), StatisticsViewModelTest (2, aggregation + zero-safety), ExpiryNotificationWorkerTest (3, prefs gating + stable id). Shared `testutil/MainDispatcherRule`.
- Instrumented `androidTest/CouponDaoTest` left untouched (device-only).

### Phase 3 — UI/ViewModel fixes (2026-07-21) ✅
`assembleDebug` SUCCESS; `testDebugUnitTest` 32/32; lint 0 errors.
- **3.1** `DetailUiState.notFound` flag; `DetailScreen` shows "הקופון לא נמצא (ייתכן שנמחק)" instead of eternal spinner.
- **3.2** `remember(coupon)` key on UpdateBalanceDialog balance/expiry initial values.
- **3.3** `BackupUiState.isRescanning` separated from `isBackingUp`; rescan button in SettingsScreen binds to `isRescanning`.
- **3.4** `StatisticsScreen` topMerchants `maxCount.coerceAtLeast(1f)` (no NaN); typo "מש/מים"→"ממשו".
- **3.5** `StatisticsViewModel` — 6 DAO calls run in parallel via `async`/`awaitAll`; `loadJob` cancelled before each refresh.
- **3.6** `HomeViewModel.observeDeleted` now `distinctBy` code (consistent); doc comments corrected to 5 tabs; `CouponDao` header updated.

### Phase 2 — Wiring/lifecycle + lint (2026-07-21) ✅
`assembleDebug` SUCCESS; `testDebugUnitTest` 32/32; **lint 0 errors** (was 5), 72 warnings.
- **2.1** customBlacklist threaded through `SmsReader.readAll` + `ImportFromSmsUseCase` (parser param from 1.1).
- **2.2** `WhatsAppAccessibilityService`: `onDestroy` cancels scope; passes `"WhatsApp"` as sender (readable merchant fallback, not package id); reads customKeywords/blacklist; stable notif id (`200000 + id%100000`).
- **2.3** New `util/DateUtils.kt` — `parseDateToEndOfDayMillis` (23:59:59.999 strict), `millisToDateString`, `formatDateInput`. `AddCouponViewModel` + `DateInputField` now both use it (fixes midnight-vs-EOD split). DetailScreen keeps its import path via thin delegating wrappers.
- **2.4** `AppPreferences` atomic `addCustomKeyword/removeCustomKeyword/addBlacklistWord/removeBlacklistWord` (single `edit{}`, comma+blank sanitize); `KeywordsViewModel` switched. Also added `onSavedHandled()` reset in AddCouponViewModel + AddCouponScreen.
- **2.5** `CuponsApplication` periodic worker `REPLACE`→`KEEP`.
- **2.6** `ExpiryNotificationWorker` stable notif id `100000 + coupon.id%100000` (was `1000+index`).
- **Lint errors fixed:** `NotificationHelper.safeNotify()` (POST_NOTIFICATIONS check + SecurityException catch); manifest `tools:node="remove"` on WorkManagerInitializer; `<uses-feature telephony required=false>`.

### Phase 1 — Critical fixes (2026-07-21) ✅
All 7 fixes implemented; `assembleDebug` SUCCESS; `testDebugUnitTest` **32/32 pass** (23 original + 9 new parser tests).
- **1.1** `SmsReceiver.kt` — `goAsync()` + `pendingResult.finish()` in finally; parse moved into coroutine; injected `AppPreferences`, passes customKeywords + customBlacklist; stable notif id (`NEW_COUPON_NOTIF_BASE=200000 + id%100000`).
- **1.2** `CouponDao.countByCodeAndSender()` + `CouponRepositoryImpl.insertCoupon` returns -1L for content-duplicate when `smsId != null` (manual adds exempt).
- **1.3** `CouponRepositoryImpl` injects `AppDatabase`, `updateBalance` wrapped in `db.withTransaction {}`.
- **1.4** `markAsUsed` now writes a usage_log row (amountUsed = remaining balance, balanceAfter = 0) inside a transaction; idempotent (balance 0 → no row).
- **1.5** `SmsParser.parseDate` — 2-part dates roll to next year when result < receivedAt − 24h grace; strict day 1..31 / month 1..12 validation; MILLISECOND=999 (deterministic).
- **1.6** `SmsParser.parse` — `confidence = confidence.coerceIn(0f,1f)`.
- **1.7** Backup v2: `ExportManager` split into pure `buildBackupJson(coupons, usageLogs)` + `writeToDownloads` (MediaStore API 29+, legacy + `WRITE_EXTERNAL_STORAGE maxSdkVersion=28` for 26–28); `BACKUP_VERSION=2` adds usageLogs; `exportToJson` now returns `String?` (filename). `ImportManager` accepts v1 AND v2, splits into `importFromJson(content)` (testable), remaps usage-log couponIds via oldId→newId map. `UsageLogDao.getAll()` added. SettingsViewModel updated to `$fileName`.
- New parser tests: year rollover ×4, invalid-date, confidence clamp, custom keyword, custom blacklist, extractExpiryOnly rollover.
- **DEFERRED to Phase 4 (need Robolectric):** repository dedup/transaction/markAsUsed tests, backup round-trip test, migration test. Code is written; JVM Room/JSON tests require Robolectric which is added in Phase 4.

### Phase 0 — Baseline (2026-07-21)
- `gradlew assembleDebug` → **BUILD SUCCESSFUL** (AGP 8.13.2 + Gradle 9.0.0 pairing works; no wrapper change needed).
- `gradlew testDebugUnitTest` → **23/23 pass** (SmsParserTest only test suite; note: audit docs said 25, actual count is 23).
- `gradlew lint` → **FAILS with 5 errors, 72 warnings** (pre-existing — this is the baseline):
  1. `NotificationHelper.kt:73` MissingPermission (notify without POST_NOTIFICATIONS check)
  2. `NotificationHelper.kt:98` MissingPermission
  3. `AndroidManifest.xml:68` RemoveWorkManagerInitializer (on-demand init + default initializer conflict)
  4. `AndroidManifest.xml:7` PermissionImpliesUnsupportedChromeOsHardware (RECEIVE_SMS, missing telephony uses-feature)
  5. `AndroidManifest.xml:9` same (READ_SMS)
  These 5 errors will be fixed in Phase 2 (they match audit findings). Lint task exits 1 until then — acceptance for later phases is "no NEW errors"; final target is 0 errors.
- Deleted `java_pid13868.hprof` (746 MB gitignored heap dump).
- `.gitignore`: now ignores `.claude/` (keeps `.claude/settings.json`).
- Created this file + `NEXT_SESSION_PROMPT.md`.

## Audit findings (to be fixed)

**CRITICAL:** C1 SmsReceiver no goAsync (drops coupons); C2 smsId scheme mismatch → duplicate coupons; C3 updateBalance not transactional; C4 parseDate year-naive (Dec→Jan bug) + lenient dates; C5 backup broken on Android 10+ (no MediaStore) + omits usage_log; C6 markAsUsed writes no usage_log.
**HIGH:** H1 customBlacklist never consumed by parser (dead setting); H2 customKeywords not passed in SmsReceiver/WhatsApp paths; H3 expiry midnight-vs-23:59:59 inconsistency; H4 KeywordsViewModel lost-update race; H5 Detail permanent spinner on missing coupon; H6 confidence unclamped (>1.0); H7 WhatsApp service scope leak + package-name sender; H8 periodic worker REPLACE-on-every-launch.
**MEDIUM:** M1 stats NaN divide + Hebrew typo; M2 shared isBackingUp flag; M3 sequential stats loads; M4 unstable notification IDs; M5 remember-without-key dialog; M6 CSV comma corruption in prefs; M7 inconsistent distinctBy; M8 empty version-catalog [libraries]; M9 doc drift (DB v2 vs v3 etc.); M10 (done in Phase 0).
**DEFERRED (do not fix, document only):** Color.kt misleading names; full i18n string extraction; couponIds nav-arg redesign; AddCouponViewModel StateFlow refactor; release signing.

## Key technical decisions

- **Dedup (C2):** keep synthetic smsId in receiver; add content-based dedup `countByCodeAndSender` in `insertCoupon` for SMS-sourced coupons (`smsId != null`); manual adds exempt. Rationale: querying SMS provider from onReceive is racy for a non-default SMS app.
- **Transactions (C3/C6):** inject `AppDatabase` into `CouponRepositoryImpl`, use `db.withTransaction {}` (room-ktx).
- **Backup (C5):** BACKUP_VERSION 2 — MediaStore.Downloads for API 29+, legacy path + WRITE_EXTERNAL_STORAGE (maxSdk 28) for API 26–28; adds usageLogs array; importer accepts v1 AND v2 with oldId→newId remap.
- **Tests:** JVM-only (no emulator): Robolectric 4.14.1, MockK 1.13.13, Turbine (already declared), work-testing. Instrumented CouponDaoTest left untouched.
- **Test count baseline:** 23 (not 25 as older docs claim).

## Known issues / blockers
- None blocking. Lint exits 1 (5 pre-existing errors) until Phase 2.

## (v1.3) Next-step notes — superseded by the current effort above

All planned phases are complete. If continuing, the remaining **optional** items (in priority order) are:
1. Add `.github/workflows/android-ci.yml` running `testDebugUnitTest` + `lint` + `assembleDebug`.
2. Add a release signing config (needs a keystore — user action).
3. ~~Optionally implement the automatic-backup Worker~~ (superseded: the review requires removing the unsupported Drive control; network calls are forbidden) that consumes `backupFrequency`/`driveBackupEnabled`
   (currently inert prefs).
4. Deferred cosmetic items in TECH_SPEC §10 (Color.kt names, i18n) — only if the team decides to.

Verify current state first with `.\gradlew.bat testDebugUnitTest lint assembleDebug` before any new work.
