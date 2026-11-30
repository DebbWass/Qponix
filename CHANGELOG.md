# Changelog — Qponix (CuponsSMS)

All notable changes are documented here. Dates are absolute.

## [Unreleased]

## [1.0.0] — 2026-11-30

First public release: signed APK on GitHub Releases (`v1.0.0`), outside Google Play.

### Changed — Ready for release outside Google Play (2026-11-29)
- Targets Android 16 (`targetSdk` 36, `compileSdk` 36.1).
- Release builds are signed from a local `keystore.properties` (never committed; see `keystore.properties.example`).
- APK file name: `Qponix-<version>-release.apk`.
- New-coupon notifications work from the start: the first "Scan SMS" tap asks for notification permission together
  with the SMS permissions (Android 13+). Previously it was asked only when turning on a switch in Settings, so new
  users got no notifications. 319 JVM tests.
- New `docs/RELEASE.md`: signing key, signed build, GitHub Releases, install instructions, other stores.

### Added — English coupon messages and US-style dates (2026-11-29)
- Month-first dates: `12/31/2026` is now read as 31 December (was rejected). An ambiguous date like `05/06/2027`
  is decided by other dates in the message, Hebrew text (always day/month), the sender's remembered order, which
  reading is a plausible expiry, or a +1 (US/Canada) sender; otherwise day/month as before.
- Detail screen: for an ambiguous date, "it may be month/day — expires on July 8, 2027" with "Use this date"; the
  choice is remembered for that sender, so its next messages are read correctly.
- Settings: "Dates in English messages" — day/month (default) or month/day.
- English dates in words ("Dec 31, 2026", "31st December 2026", "valid until Jan 5").
- More English phrasings: "your promo code is X", "promo code X", "gift card code X", eGift; login / security /
  2FA / delivery messages are ignored; £ amounts.
- Tests first: 5 regression "pins" + `SmsParserEnglishTest` (19). 315 JVM tests.

### Added — English UI and in-app language choice (2026-11-29)
- Full English translation (`values-en`). The app follows the phone language by default (English phone → English,
  any other language → Hebrew); Settings → "תצוגה / Display" → language: Phone language / עברית / English.
  On Android 13+ the system "App languages" screen works as well.
- Coupons and messages are never translated: a Hebrew SMS is shown as received, with correct right-to-left reading
  inside the English screen (and English content inside the Hebrew screen).
- Layout direction follows the app language (Hebrew RTL, English LTR); previously RTL was forced.
- Notifications and notification channel names follow the app language (also on Android 8–12).
- Stored labels "ידני" and "תיקון יתרה" are shown as "Manual" / "Balance correction" in English (data unchanged).
- App bundles keep both languages (no language split).
- Fixed: home tab labels broke mid-word in English on narrower phones (e.g. Galaxy S22: "Expirin/g") — the tabs now use minimal padding; found on a real device.
- New dependency: `androidx.appcompat` 1.7.0 (per-app language on Android 8–12). 286 JVM tests.

### Added — Selectable Hebrew addressing: male / female / neutral (2026-11-29)
- Settings → "תצוגה" → "פנייה בממשק": זכר / נקבה / אחר (ניטרלי). Default: neutral phrasing. Applies immediately to
  every screen, message and the new-coupon lock-screen notification text; stored in DataStore.
- 47 strings that address the user have three forms (ICU `select`); e.g. "שמור" / "שמרי" / "שמירה".
- Fixed: double spaces around "•" in the Detail screen were collapsed by Android resources.
- 274 JVM tests (new `GenderedTest`, `GenderedResourcesTest`; `AppPreferencesTest` +1).

### Changed — Multi-language groundwork, phase 0: UI strings in resources (2026-11-29)
- All Hebrew UI text moved from Kotlin into string resources (`res/values/strings*.xml`, Hebrew = default).
  No visible change except corrected Hebrew plurals ("יום אחד", "יומיים", "נמצא קופון חדש אחד", "פעם אחת").
- New `util/UiText`: ViewModels and backup/restore utilities return a resource ID + arguments instead of a
  Hebrew `String`; the UI resolves it. Tests now assert resource IDs (language independent).
- Notification channel names and texts come from resources.
- Numeric date formats use `Locale.ROOT`.
- Stored values stay unchanged (`Coupon.MANUAL_SENDER`, `CORRECTION_PREFIX`, currency) — they are data.
- Plan and decisions: `docs/I18N_ASSESSMENT.md`. 264 JVM tests (new `UiTextTest`).

### Changed — Coupons without an expiry date expire after one year (2026-11-29)
- A coupon with no known expiry date is now treated as **expired one calendar year after it was received**
  (`ExpiryRules.implicitExpiry` / `effectiveExpiry`). An explicit expiry date always takes precedence — adding a
  future date to such a coupon makes it valid again.
- Applies everywhere the shared rule is used: home tabs (moves to "פגי תוקף", also while the screen is open via the
  boundary timer), the "פג תוקף" card label, `Coupon.state`, and statistics (expired count + value lost).
- "Expiring soon" and expiry reminders still use explicit dates only (no date to show).
- Detail screen shows "תוקף: פג — עברה שנה מהקבלה" for such coupons.
- Tests: new `ExpiryRulesTest` (5); `CouponTest` +2. **Updated fixtures:** `CouponTest`, `HomeViewModelTest` and
  `StatisticsViewModelTest` used `receivedAt` ≈ 1970, which the new rule makes expired; they now use recent
  receipt times and also assert the one-year case. 258 JVM tests.

## [1.4] — 2026-11-29 — Engineering review remediation

All six stages of `docs/ENGINEERING_REVIEW.md` are implemented (251 JVM tests, lint 0 errors).
Device-level checks that cannot run in the JVM suite are listed in `PROJECT_HANDOFF.md` → "Manual QA".

### Added — Engineering review, stage 6: upgrade verification (2026-11-29)
- Room schema export configured (`app/schemas/com.cupons.sms.data.db.AppDatabase/3.json`, committed).
- `RoomUpgradeTest`: real version 1 and version 2 database files (coupons + usage logs) are opened through Room
  with the migrations and schema validation; data survives; a missing migration path fails loudly; the committed
  schema must match the entities.
- Final documentation pass (README, TECH_SPEC 1.4, TESTING, CLAUDE.md, review status).

### Fixed — Engineering review, stage 5: home, detail navigation & statistics (2026-11-29)
- **Lists show every record by database identity** — coupons that share a code (e.g. two merchants) are no longer
  hidden, in any tab including Deleted; the detail swipe follows the visible tab, search and sort.
- **Tabs follow the clock** — shared `ExpiryRules`; tabs are recomputed on resume and by a single timer at the next
  "expiring soon" / expiry boundary, so a coupon changes tab while the screen is open.
- **Statistics per currency** ("₪350 · $40", no conversion); active and expired counts use the home-tab rules
  (pending excluded, expired no longer counted as active); expired-value lost per currency. Removed the old
  currency-mixing queries.
- **Safe links** — only http/https URLs are shown and opened; manual entry validates the address (adds https://
  when missing); a missing browser shows a message instead of crashing.
- 14 new/updated tests (total 247). Updated old-behavior test: "duplicate codes are deduplicated" → coupons sharing a
  code stay visible.

### Fixed — Engineering review, stage 4: SMS parser accuracy (2026-11-29)
- **Credible code evidence:** URL schemes (`https`) and ordinary words (`worth`, `value`…) are never codes;
  codes inside a URL come only from validated provider/parameter patterns, so
  `coupon: https://buyme.co.il/link/MyCode9` → `MyCode9`. Letters-only codes auto-import only after an
  explicit label; otherwise the coupon is pending. An amount or a link can no longer lift a weak code over the
  auto-import threshold.
- **Original code casing preserved** end to end (parser and manual entry); duplicate matching stays case-insensitive.
- **Dates:** whole tokens only; ISO `YYYY-MM-DD`; issue/purchase dates are not taken as expiry; strict calendar
  validation (31/04, 29/02 on non-leap years are rejected instead of shifted); 2-digit years; year-less dates use the
  next occurrence. The settings rescan uses the same parser.
- **Amounts:** amount and currency parsed together from one token; thousands and decimal separators (`₪1,250`,
  `12,50`, `$1,250.50`); digits glued to a code are not amounts; value context (בשווי / worth / יתרה) picks the
  amount, and several different amounts without context send the coupon to pending.
- 20 new regression tests written before the pattern changes (total 233). Updated old-behavior tests: parser and
  manual entry no longer uppercase codes.

### Fixed — Engineering review, stage 3: permissions, notifications & message intake (2026-11-26)
- **Notifications work on fresh Android 13+ installs** — enabling a notification switch requests
  `POST_NOTIFICATIONS`; settings show the effective state (permission / app / channel blocked) and refresh on resume.
- **Two notification switches:** "new coupon" (SMS + WhatsApp) and "expiry reminders". Pending coupons notify
  as "awaiting your approval" and get no expiry reminders. Lock-screen notifications hide the code.
- **WhatsApp:** notification values are extracted inside `onAccessibilityEvent` (the event is not valid after
  it returns); empty notifications ignored; WhatsApp Business gets its own readable sender. Settings warn when
  the accessibility service is off.
- **Shared real-time intake** (`MessageIngestor`) for SMS and WhatsApp.
- **Atomic, windowed duplicate detection:** same sender + code (case-insensitive) within ±24h, including deleted
  coupons, checked and inserted in one transaction. Codes re-sent later are kept as new coupons.
- **SMS permissions tracked separately** (inbox scan vs real-time); settings show both. Scans distinguish
  "nothing found" from "failed" / "partial" / "no permission".
- **Scans run off the main thread**, cannot overlap, and can be cancelled (tap the scan button again). The scan
  result no longer overwrites the Room-backed pending list (review §5 item, fixed here). Settings rescan parses
  off the main thread.
- 35 new/updated tests (total 213).

### Fixed — Engineering review, stage 2: backup, restore & privacy (2026-11-26)
- **Atomic, repeatable restore.** The whole backup is validated (structure, types, relationships) before
  anything is written, then coupons and usage logs are restored in one transaction. A malformed last record
  or a mid-restore failure leaves the database unchanged, and a retry restores everything.
- **Stable record identity:** `sms_id` when present, otherwise code + sender + `created_at`. Existing records
  are skipped, never overwritten. Restoring the same file twice no longer duplicates manual coupons or usage.
- **Backup format v3:** consistent snapshot (coupons + logs in one transaction) including deleted and pending
  coupons; `scope` metadata; v1/v2 still import (their orphan logs are skipped).
- **Export through the system document picker** (SAF) — no direct Downloads writes, `WRITE_EXTERNAL_STORAGE`
  removed. Cancellation and write failures are reported, partial files cleaned up where possible, and the
  "last backup" time only updates after a complete write. All backup I/O runs off the main thread.
- **Export disclosure dialog** lists what the file contains and lets the user leave out the original message text.
- **Removed the unsupported "automatic Google Drive backup" control**; settings now describe the manual
  file export/restore accurately.
- **System backup and device transfer disabled** (`allowBackup=false` + full-backup and data-extraction rules
  excluding every domain).
- **No sensitive data in logs** — message text, senders, keywords and redemption codes removed from all
  ingestion and backup logs (debug builds too).
- 20 new/updated tests (total 178).

### Fixed — Engineering review, stage 1: balance, usage history & editing (2026-11-26)
- **Balance + expiry edit is atomic.** The detail dialog previously wrote the balance (with a usage entry)
  and then re-wrote the whole coupon row from a stale snapshot, restoring the old balance. A new
  `CouponRepository.editDetails` reads the current row and writes expiry, balance and the history entry in a
  single Room transaction; a failure rolls back everything.
- **Usage delta from the database**, not the UI snapshot — rapid double-confirm or overlapping edits no longer
  invent usage. Unchanged saves add no entry; increases add a "balance correction" entry (`amount_used = 0`,
  excluded from savings and top-merchant statistics).
- **Fractional money preserved** — the edit dialog no longer truncates ₪99.95 to 99; display shows agorot.
- **State policy** — used/archived coupons are read-only (delete only); deleted coupons only allow restore
  (new Restore button on the detail screen). Enforced in the UI and at the repository write boundary;
  repeated "mark as used" no longer changes balance or history.
- **Field validation** — clearing the expiry removes it; an invalid date or amount shows a field error instead
  of silently keeping the old date / dropping the value (detail dialog and manual add). Entered values are
  kept if saving fails; the dialog closes only after a successful save.
- Removed the full-row `updateCoupon` / snapshot-based `updateBalance` from the repository interface;
  notes now use a field-specific `updateNotes`.
- 42 new/updated JVM tests (total 158).

### Added
- **GoGift gift-card support** — the parser now recognizes `gogift.co.il` links: `gogift` added as a
  keyword, a URL code-extraction pattern for `giftcard.gogift.co.il/.../CODE` (the code must contain a
  digit, so path words like `redeem` aren't mistaken for a code), and a confidence boost so these
  auto-import. Covered by 4 new tests (total 115).

## [1.3] — 2026-07-21 — Hardening, fixes & test suite

### Fixed — correctness & data integrity
- **SmsReceiver** now uses `goAsync()` + `pendingResult.finish()`, so the DB insert can no longer be
  killed with the process (previously coupons could be silently dropped).
- **Duplicate coupons** across real-time receipt vs inbox scan eliminated via content-based dedup in
  `insertCoupon` (`countByCodeAndSender`), on top of the existing unique `sms_id` index.
- **`updateBalance`** and **`markAsUsed`** now run inside `db.withTransaction {}`; `markAsUsed` also
  writes a `usage_log` row for the remaining balance (statistics no longer under-count), and is idempotent.
- **`SmsParser.parseDate`** rolls a year-less `DD.MM` date to the next year when it would otherwise land
  in the past (December→January case), validates day/month, and uses deterministic milliseconds.
- **Confidence** is clamped to `[0,1]` (matana4u path could previously reach 1.20).

### Fixed — features & consistency
- **Custom blacklist** is now actually consumed by the parser (was a dead setting); custom keywords and
  blacklist are threaded through all ingestion paths (inbox scan, real-time SMS, WhatsApp).
- **Expiry semantics** unified to end-of-day (23:59:59.999) via new `util/DateUtils.kt`; manually added
  coupons no longer expire ~24h early.
- **Keyword/blacklist edits** are atomic (single DataStore `edit {}`), fixing a lost-update race; commas
  are sanitized to protect the CSV encoding.
- **WhatsApp service** cancels its coroutine scope in `onDestroy` (leak fix) and no longer pollutes the
  merchant name with the package id.
- **Detail screen** shows a "coupon not found" state instead of an infinite spinner when a coupon is missing.
- **Statistics** guard against divide-by-zero in the merchant bar; load queries run in parallel and cancel
  a prior in-flight refresh. Empty-state typo corrected.
- **Settings** rescan and backup use independent busy flags (no longer disable each other).
- **Expiry worker** uses a stable per-coupon notification id and is scheduled with `KEEP` (was `REPLACE`,
  which reset the 24h timer on every launch).

### Changed — backup format
- **Backup v2**: writes via `MediaStore.Downloads` on API 29+ (works on Android 10+), legacy path with
  `WRITE_EXTERNAL_STORAGE (maxSdkVersion=28)` on API 26–28, and now includes the `usage_log`. The importer
  accepts both v1 and v2 and remaps usage-log coupon ids.

### Build & tests
- Migrated all dependencies to the Gradle **version catalog** (`libs.versions.toml`).
- Added **111 JVM tests** (Robolectric, MockK, Turbine) covering parser, DAOs, repository, migrations,
  backup round-trip, preferences, use case, all ViewModels, and the expiry worker.
- Lint errors reduced from 5 to **0** (POST_NOTIFICATIONS guard, WorkManager initializer removal,
  telephony `uses-feature`).

## [1.2] — 2026-04-16
- Swipe navigation between coupons (HorizontalPager + AssistedInject per-page ViewModels).

## [1.1] — 2026-04-09
- Settings, expiry notifications, custom keywords, pending coupons, statistics, WhatsApp service.

## [1.0] — 2026-04-09
- Initial release: SMS parsing, Room storage, coupon list/detail, manual add, Hebrew RTL.
