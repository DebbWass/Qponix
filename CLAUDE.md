# CLAUDE.md — Qponix (CuponsSMS)

## Project Overview
Android app for managing digital coupons and gift cards received via SMS.
**App name:** Qponix | **Package:** `com.cupons.sms` | **Min SDK:** 26 (Android 8.0)

## Architecture
Clean Architecture + MVVM:
- **Data layer:** `data/` — Room DB, SMS parsing, repository impl
- **Domain layer:** `domain/` — models, repository interface, use cases
- **UI layer:** `ui/` — Jetpack Compose screens + ViewModels
- **DI:** Hilt (`di/AppModule.kt`)

## Key Tech Stack
- Kotlin + Jetpack Compose (Material 3)
- Room 2.6.1 (SQLite, KSP)
- Hilt 2.52 (DI, with AssistedInject for per-page ViewModels)
- Navigation Compose 2.8.3
- Coroutines + StateFlow
- DataStore (settings/preferences)
- WorkManager (background tasks)
- Hebrew RTL support throughout

## Screen Map
| Route | Screen | ViewModel |
|-------|---------|-----------|
| `splash` | SplashScreen | — |
| `home` | HomeScreen (5 tabs) | HomeViewModel |
| `detail/{id}?couponIds={ids}` | DetailScreen (HorizontalPager) | DetailViewModel (per page, AssistedInject) |
| `add` | AddCouponScreen | AddCouponViewModel |
| `settings` | SettingsScreen | SettingsViewModel |
| `settings/keywords` | KeywordsSettingsScreen | KeywordsViewModel |
| `statistics` | StatisticsScreen | StatisticsViewModel |

## Important Patterns

### Swipe Navigation (Detail Screen)
`DetailScreen` uses `HorizontalPager` — each page gets its own `DetailViewModel` via
`@HiltViewModel(assistedFactory = ...)` + `@AssistedInject`. The `couponIds` list is
passed as a comma-separated query parameter in the nav route and parsed in `AppNavigation`.

### HomeScreen → Detail Navigation
```kotlin
onCouponClick = { couponId: Long, couponIds: List<Long> -> ... }
```
`HomeScreen` passes **both** the clicked coupon ID and the full current-tab ID list.

### Pending Coupons
When a code is found the base confidence is 0.5, so scores are never below 0.5. Parses with
confidence in 0.5–0.59 (< 0.6) are stored with `is_pending = 1` and shown at the top of the
Active tab for user confirmation/rejection. Confidence is clamped to `[0,1]`.

### SMS Parser
6-stage pipeline in `SmsParser.kt`:
0. Blacklist check → 1. Keyword detection → 2. Code extraction →
3. Confidence scoring → 4. Amount → 5. Expiry/URL/Merchant
Codes keep their original casing. A weak code (letters-only without an explicit label) or several amounts
without value context cap confidence at 0.59 → pending. Dates are strictly validated (`java.time`).
Parser changes must start with regression tests in `SmsParserRegressionTest`.
Hebrew and English messages are parsed regardless of the UI language. Numeric dates: day-first by default; a
decision ladder (`SmsParser.resolveExpiry`, `DateHints` from `AppPreferences.dateHints()`) handles month-first
(US) dates — see `docs/I18N_ASSESSMENT.md` §3.3. Textual English dates ("Dec 31, 2026") are normalized to ISO.
Every parse entry point must pass the hints (`MessageIngestor`, `SmsReader`, Settings rescan, Detail).

## Database
Room v3 (migrations 1→2→3). Two tables: `coupons` (21 columns) and `usage_log` (6 columns).
Schemas are exported to `app/schemas/` and committed; any entity change needs a version bump, a migration,
the new schema JSON, and an extended `RoomUpgradeTest`.
Soft delete — coupons are never physically deleted; `is_deleted = 1` moves them to "Deleted" tab.
Cross-DAO writes (`editDetails`, `markAsUsed`, backup restore) run inside `db.withTransaction {}`.
Coupon actions follow the state policy in `Coupon.state` / `canEdit` / `canRestore` (enforced in the repository).
Content dedup: `insertCoupon` rejects an SMS/WhatsApp-sourced coupon (`smsId != null`) when a coupon
with the same `sender` + `coupon_code` (case-insensitive) was received within ±24h — including deleted
ones — checked and inserted in one transaction (real-time vs inbox scan vs WhatsApp re-posts). Manual
coupons are exempt; the same code re-sent outside the window is a distinct coupon.
Real-time intake (SMS + WhatsApp) goes through `data/ingest/MessageIngestor` (parse → atomic insert →
notification per `NewCouponNotificationPolicy`).

## Language & Locale
All UI text is in **Hebrew** and lives in string resources: `res/values/strings.xml` (shared) and
`res/values/strings_<area>.xml` (per screen). Never hard-code UI text in Kotlin — composables use
`appStringResource` / `appPluralStringResource` (`util/Gendered.kt` — never the raw Compose
`stringResource`, a test enforces it); ViewModels and `util/` return `UiText` (`util/UiText.kt`: resource ID +
args, resolved in the UI), never a resolved `String`. Coupon content (code, sender, message text, currency) and stored
markers (`Coupon.MANUAL_SENDER`, `CouponRepositoryImpl.CORRECTION_PREFIX`) are data — never translate them.
English UI lives in `res/values-en/` (every key must exist there — `EnglishUiTest` and lint `MissingTranslation`
enforce it). UI language: phone language by default, or the in-app picker (`util/AppLanguage`, AppCompat per-app
locales; `MainActivity` is an `AppCompatActivity`). Layout direction follows the *resolved* UI language
(`R.bool.ui_is_rtl`), not the system. Text that shows message/user content (SMS body, business/sender name, notes,
keywords) uses `style = ….merge(ContentDirection)` so Hebrew content reads correctly in the English UI and vice versa.
Date format: `dd/MM/yyyy` in both languages (numeric patterns use `Locale.ROOT`).
Currency default: `₪`. Multi-language plan and decisions: `docs/I18N_ASSESSMENT.md`.
Hebrew addressing is user-selectable (male / female / neutral, default neutral): a string that addresses the user
is written as ICU `{gender, select, male {…} female {…} other {…}}` (`other` = neutral phrasing); format args inside
gendered strings must be numbers only.

## Coding Conventions
- All UI in Jetpack Compose (no XML layouts)
- Theme colors defined in `ui/theme/Color.kt` — use named constants (e.g., `PrimaryGreen`, `BgDeep`, `CardBackground`)
- ViewModels expose `StateFlow<UiState>` — collected with `collectAsStateWithLifecycle()`
- Repository is injected via interface (`CouponRepository`), implemented in `CouponRepositoryImpl`
- Use `viewModelScope.launch` for all coroutines in ViewModels

## Do NOT
- Add network calls — this is fully offline/local-only
- Use XML layouts — Compose only
- Use `LiveData` — StateFlow only
- Commit `local.properties` or keystore files
