# Qponix Engineering Review and Remediation Plan

**26 November 2026 · Android application · Proposed work**

## Remediation status

| Stage | Review section | Status | Date |
| --- | --- | --- | --- |
| 1 | Balance, usage history, and editing | ✅ Done — 158/158 JVM tests, lint 0 errors | 2026-11-26 |
| 2 | Backup, restore, and privacy | ✅ Done — 178/178 JVM tests, lint 0 errors | 2026-11-26 |
| 3 | Permissions, notifications, and message ingestion | ✅ Done — 213/213 JVM tests, lint 0 errors | 2026-11-26 |
| 4 | SMS parser accuracy | ✅ Done — 233/233 JVM tests, lint 0 errors | 2026-11-29 |
| 5 | Home, detail navigation, and statistics | ✅ Done — 247/247 JVM tests, lint 0 errors (pending-list item fixed in stage 3) | 2026-11-29 |
| 6 | Room schema export, upgrade verification, docs | ✅ Done — 251/251 JVM tests, lint 0 errors | 2026-11-29 |

All code changes from this review are implemented and covered by JVM tests. What remains is **device-level
verification** (delivery step 5), which cannot run in the JVM suite: API 28 and API 34+ export, API 33+
notification permission on a clean install, the real distribution route for SMS / accessibility permissions,
WhatsApp and WhatsApp Business on a real device, concurrent real-time + inbox intake, detail paging, Hebrew RTL
with mixed-direction codes, TalkBack, larger text, and rotation / process recreation. The checklist per stage is in
`PROJECT_HANDOFF.md` → "Manual QA still required".

## Executive summary

Qponix has defects that can change a coupon balance without a corresponding user action, leave an incomplete restore in the database, and prevent notifications on a fresh installation. The review also found that valid coupons can disappear from the list, ambiguous messages can be imported with incorrect redemption codes or expiry dates, and system backup defaults can include data intended to remain local.

Start with balance and usage history integrity, backup and restore, and removal of sensitive logging. Then address Android permissions and WhatsApp ingestion, SMS parsing and deduplication, and the remaining screen and reporting issues. Treat the recommendations below as proposed changes. The review was read-only. Findings come from source inspection, Android documentation, and in-memory checks of selected parser patterns. Gradle, the app, and device tests were outside the review.

Preserve local-only operation, support for Android API 26 and later, Hebrew RTL, existing Room data, soft deletion, and the ability to intentionally create distinct manual coupons.

## 1. Balance, usage history, and editing

| Priority | Finding | Required change and acceptance criteria |
| --- | --- | --- |
| High | Saving a new balance and expiry together can restore the old balance after the usage log has been written. | Replace the two writes with a repository operation that reads the current row and writes the changed balance, expiry, and usage entry in one Room transaction. Use field-specific updates for notes. Changing a balance from ₪100 to ₪70 while changing expiry must leave ₪70 and one ₪30 entry. A failed write must roll back both changes. |
| High | The edit dialog truncates fractional balances when it opens. Repeated or overlapping edits can compute usage from a stale snapshot. | Preserve fractional values when displaying and editing money. Compute the usage delta from the current database row inside the transaction. Define how balance corrections appear in history and suppress duplicate or zero-value usage entries. Saving an unchanged ₪99.95 balance must preserve it without adding a usage entry. Verify rapid confirmation and overlapping edits. |
| Medium | Used and soft-deleted coupons expose balance and redemption actions. A used coupon can acquire a positive balance and record another redemption. | Define the allowed actions for active, expired, pending, used, archived, and deleted records. Enforce them in the UI and at the write boundary. Repeated redemption must preserve the existing balance and history. A deleted record must be restored before any action that requires a live coupon. |
| Medium | The detail form treats a cleared or invalid expiry as the previous date. Manual creation silently discards an invalid date. | Distinguish an unchanged field, a valid replacement, an intentional removal, and invalid input. Show field-level errors for malformed dates and amounts, including invalid nonempty optional values. Preserve entered values if saving fails. Verify date removal, invalid input, and editing expiry on a coupon with no known balance. |

Implementation references — [DetailViewModel.kt](../app/src/main/java/com/cupons/sms/ui/screens/detail/DetailViewModel.kt), [DetailScreen.kt](../app/src/main/java/com/cupons/sms/ui/screens/detail/DetailScreen.kt), [AddCouponViewModel.kt](../app/src/main/java/com/cupons/sms/ui/screens/add/AddCouponViewModel.kt), [CouponRepositoryImpl.kt](../app/src/main/java/com/cupons/sms/data/repository/CouponRepositoryImpl.kt).

## 2. Backup, restore, and privacy

| Priority | Finding | Required change and acceptance criteria |
| --- | --- | --- |
| High | Restore writes coupons before usage logs in separate operations. A late failure can leave a partial restore, and a retry can skip the coupon and its missing history. Manual coupons have no SMS ID, so restoring the same backup twice can duplicate them and their usage entries. | Validate the complete payload and relationships before writing. Restore in a single transaction. Use a stable record identity and define merge behavior for existing coupons, including older backup formats with no stable identity for manual records. A malformed final record must leave the database unchanged. Importing the same supported backup twice must preserve record counts, balances, and usage totals according to the documented merge policy. |
| High | Settings expose an automatic Google Drive backup frequency without an implementation that performs the backup. | Remove the unsupported control and accurately describe the available manual export and restore. Verify that the settings screen makes no unsupported backup claim. |
| High | Manual export writes directly to public Downloads on API 26–28 without requesting the required runtime storage permission. An interrupted export can leave an incomplete file. | Use the Android document picker to let the user choose the destination. Handle cancellation and write failures explicitly, close streams, clean up incomplete output where the provider permits it, and update the last successful backup timestamp only after a completed write. Verify on API 28 and a recent Android version. |
| Medium | Export reads coupons and usage logs separately, and its coupon query excludes soft-deleted rows while the usage query includes all rows. | Export a consistent snapshot with matching coupon and usage records. Define whether the backup includes soft-deleted coupons, pending state, and relevant preferences. State the scope in the UI. Verify restoration of the agreed scope while other activity is writing to the database. |
| High | Android Auto Backup is enabled without explicit exclusions. Manual JSON includes raw message text and redemption codes. | Align system cloud backup and device-transfer rules with the local-only requirement. Show what the manual export contains before the user selects a destination. Verify the effective rules for Android 11 and earlier and Android 12 and later. |
| High | The parser and SMS and WhatsApp ingestion paths log message fragments, sender data, or redemption codes. | Remove those values from logs, including debug builds. Retain operational counts and outcome codes. Use synthetic messages to verify that Logcat contains no raw message fragments or redemption codes during scans, imports, or failures. |

Implementation references — [ImportManager.kt](../app/src/main/java/com/cupons/sms/util/ImportManager.kt), [ExportManager.kt](../app/src/main/java/com/cupons/sms/util/ExportManager.kt), [SettingsScreen.kt](../app/src/main/java/com/cupons/sms/ui/screens/settings/SettingsScreen.kt), [AndroidManifest.xml](../app/src/main/AndroidManifest.xml), [Android Auto Backup](https://developer.android.com/identity/data/autobackup), [Android shared storage](https://developer.android.com/training/data-storage/shared/media#storage-permission).

## 3. Permissions, notifications, and message ingestion

| Priority | Finding | Required change and acceptance criteria |
| --- | --- | --- |
| High | The app declares `POST_NOTIFICATIONS` and checks it before sending, but never requests it. On fresh installs on Android 13 and later, the in-app setting can appear enabled while delivery is blocked. | Request the permission when the user enables notifications. Reflect the effective permission and channel status in settings, including denial and revocation. Verify grant, denial, and re-enable on a clean install. |
| Medium | The notification setting controls expiry reminders while new SMS ingestion still requests a notification. The expiry query can also include pending coupons. | Define whether the setting controls all notifications or provide separate controls for new coupons and expiry reminders. Enforce the agreed behavior for SMS, WhatsApp, and background work. Verify that unapproved coupons follow the defined notification policy. |
| High | The WhatsApp accessibility service reads the Android event after dispatching asynchronous work. Android only guarantees access during the callback. | Extract the needed immutable values before returning from the callback. Handle cases with no usable notification text. Verify receipt, duplicate notification updates, and disabled accessibility access on real devices with WhatsApp and WhatsApp Business if both remain supported. |
| Medium | SMS scanning checks `READ_SMS` and can leave `RECEIVE_SMS` missing without telling the user. Provider errors can be reported as an empty scan. | Track inbox access and real-time reception separately. Handle denied, restricted, and revoked permissions, and distinguish an empty scan from a failed one. Verify the actual installer or distribution route because these permissions can depend on installer allowlisting. |
| Medium | The content duplicate check and insert are separate. Real-time reception and inbox scanning can insert the same message with different source IDs. | Make duplicate detection and insertion atomic. Use stable source identity where available, and define how to match the same underlying message across intake paths without conflating distinct coupons that reuse a code. Preserve intentional manual duplicates. Verify concurrent ingestion and reprocessing. |
| Medium | Synchronous ContentResolver queries, parsing, and backup file I/O can occupy the UI thread. | Move blocking I/O to an appropriate dispatcher and keep expensive parsing off the main thread. Prevent overlapping scans from repeated taps, surface partial or failed results accurately, and support cancellation. Test a large Inbox and Sent folder and a large backup file. |

Implementation references — [NotificationHelper.kt](../app/src/main/java/com/cupons/sms/util/NotificationHelper.kt), [ExpiryNotificationWorker.kt](../app/src/main/java/com/cupons/sms/data/workers/ExpiryNotificationWorker.kt), [CouponDao.kt](../app/src/main/java/com/cupons/sms/data/db/dao/CouponDao.kt), [SmsReceiver.kt](../app/src/main/java/com/cupons/sms/data/sms/SmsReceiver.kt), [SmsReader.kt](../app/src/main/java/com/cupons/sms/data/sms/SmsReader.kt), [ImportFromSmsUseCase.kt](../app/src/main/java/com/cupons/sms/domain/usecase/ImportFromSmsUseCase.kt), [WhatsAppAccessibilityService.kt](../app/src/main/java/com/cupons/sms/data/whatsapp/WhatsAppAccessibilityService.kt), [Android notification permission](https://developer.android.com/develop/ui/compose/notifications/notification-permission), [Android accessibility event lifetime](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#onAccessibilityEvent(android.view.accessibility.AccessibilityEvent)), [Android SMS permissions](https://developer.android.com/reference/android/Manifest.permission#READ_SMS).

## 4. SMS parser accuracy

| Priority | Finding | Required change and acceptance criteria |
| --- | --- | --- |
| High | Generic code patterns can capture `https` before reaching the provider URL pattern, or capture `worth` in a gift-card message with no code. A URL or amount can raise these results above the auto-import threshold. | Prefer explicit code labels and validated provider URL patterns. Require credible code evidence for automatic import. Treat ordinary words and URL schemes as invalid codes. Verify that `coupon: https://buyme.co.il/link/MyCode9` resolves to `MyCode9` and that `Your gift card worth $50.` creates no automatically accepted coupon. |
| Medium | The parser and manual entry uppercase redemption codes. This can break codes whose issuers distinguish case. | Preserve original casing end to end, including display, clipboard, backup, and restore. Use separate normalization for matching where appropriate. Verify that `aBcD1234` round-trips exactly. |
| Medium | Date fallback can turn an ISO date into the wrong year, treat an issue date as expiry, or normalize an impossible date to a different day. | Match complete tokens and prefer explicit expiry context. Support ISO and local date formats with strict calendar validation and clear rules for missing years. Verify `2026-12-31`, `Issued 15/10/2026`, `31/04/2026`, leap days, and year rollover. Include the settings rescan in regression coverage because it uses the same expiry parser. |
| Medium | Amount parsing can accept part of a number such as `₪1,250`, miss some currency formats, or determine currency from a different part of the message than the amount. | Parse amount and currency together from a complete token. Handle supported decimal and thousands separators explicitly. Use the pending flow for ambiguous matches where applicable. Verify Hebrew and English messages containing multiple amounts, dates, and links. |

Implementation references — [SmsParser.kt](../app/src/main/java/com/cupons/sms/data/sms/SmsParser.kt), [AddCouponViewModel.kt](../app/src/main/java/com/cupons/sms/ui/screens/add/AddCouponViewModel.kt), [SettingsViewModel.kt](../app/src/main/java/com/cupons/sms/ui/screens/settings/SettingsViewModel.kt), [SmsParserTest.kt](../app/src/test/java/com/cupons/sms/data/sms/SmsParserTest.kt).

## 5. Home, detail navigation, and statistics

| Priority | Finding | Required change and acceptance criteria |
| --- | --- | --- |
| Medium | Deduplicating the visible lists by code hides distinct coupons, including records in the Deleted tab. Hidden records are also omitted from detail swipe navigation. | Display records by database identity. Handle true duplicates during ingestion. Verify that two merchants using the same code remain individually visible, editable, and restorable, and that detail swipes follow the current tab and filters. |
| Medium | The result of a scan can overwrite the Room-backed pending list with an empty or partial result. | Use Room as the sole source of pending records and the scan result for progress and summary messages. Confirm that existing pending records remain visible after a scan with no new matches. Verify approval and rejection across both real-time and inbox ingestion paths. |
| Medium | The active and expiring-soon tabs recompute on data or input changes. Time passing alone can leave a coupon in the wrong tab. | Derive status from shared expiry rules. Re-evaluate when returning to the foreground and at relevant time boundaries while the screen is open. Verify transitions under a controlled clock with no user interaction. |
| Medium | Statistics aggregate different currencies as shekels, and the active count includes expired coupons. | Group financial totals by currency and align active and expired counts with the home screen's eligibility and expiry rules. Verify mixed-currency usage and an expired coupon in the same dataset. |
| Medium | Manual and restored URLs can reach the external intent without validation or graceful handling if no app can open them. | Validate supported HTTP and HTTPS addresses and handle failure at the launch boundary. Test an invalid address, a missing scheme, and the absence of a compatible handler. |

Implementation references — [HomeViewModel.kt](../app/src/main/java/com/cupons/sms/ui/screens/home/HomeViewModel.kt), [HomeScreen.kt](../app/src/main/java/com/cupons/sms/ui/screens/home/HomeScreen.kt), [AppNavigation.kt](../app/src/main/java/com/cupons/sms/ui/navigation/AppNavigation.kt), [DetailScreen.kt](../app/src/main/java/com/cupons/sms/ui/screens/detail/DetailScreen.kt), [CouponDao.kt](../app/src/main/java/com/cupons/sms/data/db/dao/CouponDao.kt), [UsageLogDao.kt](../app/src/main/java/com/cupons/sms/data/db/dao/UsageLogDao.kt), [StatisticsScreen.kt](../app/src/main/java/com/cupons/sms/ui/screens/statistics/StatisticsScreen.kt).

## Delivery and verification

1. **Protect existing data.** Implement the balance transaction and state guards. Make restore atomic and repeatable, preserve backup compatibility, and remove the unsupported automatic backup control and sensitive logging.
2. **Restore dependable device behavior.** Fix notification and SMS permission flows, the WhatsApp callback, and legacy Android export. Apply the agreed system backup and device-transfer rules.
3. **Improve intake and reporting.** Add parser regressions before changing pattern precedence. Then update duplicate handling, pending state, time-based status, navigation, validation, and statistics.
4. **Verify upgrades and user journeys.** Configure and version Room schema exports. The existing migration tests exercise the migration steps against a constructed schema. Also open representative version 1 and version 2 databases through Room and verify that coupons and usage logs survive. Build and run the existing JVM suite when authorized, then run focused tests for the regressions above.
5. **Verify on supported Android versions.** Use API 28 for legacy export and API 33 or later for notification permissions. Include the actual distribution route for SMS permissions, a real device for WhatsApp, and checks for denied permissions, restore retries, interrupted or failed writes, and concurrent ingestion. Verify detail paging, Hebrew RTL with mixed-direction redemption codes, TalkBack, larger text, and state restoration after rotation and process recreation.

The balance and backup fixes need explicit decisions on how to handle existing discrepancies. Preserve current records and usage history during the upgrade. Use representative data to determine whether historical fixes can be applied safely before proposing any data repair.

Verification references — [AppDatabase.kt](../app/src/main/java/com/cupons/sms/data/db/AppDatabase.kt), [MigrationTest.kt](../app/src/test/java/com/cupons/sms/data/db/MigrationTest.kt), [BackupRoundTripTest.kt](../app/src/test/java/com/cupons/sms/util/BackupRoundTripTest.kt), [DetailViewModelTest.kt](../app/src/test/java/com/cupons/sms/ui/screens/detail/DetailViewModelTest.kt), [existing testing guide](TESTING.md).
