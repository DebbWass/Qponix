# Changelog — Qponix (CuponsSMS)

All notable changes are documented here. Dates are absolute.

## [Unreleased]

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
