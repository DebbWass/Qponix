# Qponix — Multi-language Support Assessment

**29 November 2026 · Exploration only, nothing is implemented · Base: `main` @ 7051110**

> **תקציר בעברית:** התמיכה בריבוי שפות מתחלקת לשני נושאים נפרדים.
> (1) **שפת הממשק** — כ-250 מחרוזות עברית קשיחות ב-18 קבצים, RTL כפוי ב-`MainActivity`, והודעות ב-ViewModels.
> זו עבודה מכנית ברובה (כ-4–6 ימי עבודה לעברית + אנגלית כולל בורר שפה), והסיכון העיקרי הוא שינוי התנהגות
> למשתמשים קיימים שהטלפון שלהם באנגלית.
> (2) **זיהוי הודעות בשפות נוספות** — המפענח כבר מבין אנגלית חלקית; השלמת אנגלית קטנה יחסית,
> ערבית/רוסית דורשות דוגמאות הודעות אמיתיות ונרמול ספרות. מומלץ להתחיל בשלב 0 —
> חילוץ מחרוזות ללא שינוי נראה למשתמש.

---

## 1. What exists today

| Area | Current state |
| --- | --- |
| `res/values/strings.xml` | 8 strings. Only `app_name` and `accessibility_service_description` are referenced; the other 6 are unused leftovers (no `R.string` / `stringResource` anywhere in Kotlin). |
| Compose UI | All text hard-coded Hebrew literals inside composables. |
| ViewModel messages | Hebrew `String`s built in ViewModels and put into `UiState` (`importMessage`, `editError`, `backupMessage`, …), several with interpolated counts. |
| Enums | `CouponTab` carries its Hebrew label as a constructor value (`ACTIVE("בתוקף")`). |
| Layout direction | `AndroidManifest.xml` only sets `supportsRtl="true"`. RTL is **forced** in `MainActivity` via `CompositionLocalProvider(LocalLayoutDirection provides Rtl)`. Codes/amounts are already wrapped in local `Ltr` providers (`CouponCard`, `SplashScreen`). Back arrows already use `Icons.AutoMirrored`. |
| Dates | Fixed numeric patterns (`dd/MM/yyyy`, `dd/MM/yy HH:mm`) with a mix of `Locale("he","IL")` and `Locale.getDefault()`. |
| Money | `Money.format` uses `Locale.US` (ASCII digits, `.` decimal). Currency is **data**: stored per coupon (`currency` column, default `₪`), shown as `"$currency$amount"`. |
| Activity | `MainActivity : ComponentActivity` — no AppCompat dependency in the project. |
| Parser | Hebrew-first with partial English (see §3). |

### Hard-coded Hebrew string literals per file

Counted with a script (Hebrew-containing string literals outside comments; ±10%). This is the extraction scope.

| File | Literals | Notes |
| --- | ---: | --- |
| `ui/screens/settings/SettingsScreen.kt` | 51 | incl. `"${n} ימים"` (plural) |
| `ui/screens/detail/DetailScreen.kt` | 38 | |
| `ui/screens/home/HomeScreen.kt` | 27 | empty-state titles/subtitles per tab |
| `ui/screens/home/HomeViewModel.kt` | 15 | scan status messages with counts; `CouponTab` labels |
| `ui/screens/settings/KeywordsSettingsScreen.kt` | 14 | |
| `ui/screens/add/AddCouponScreen.kt` | 14 | |
| `ui/screens/statistics/StatisticsScreen.kt` | 12 | |
| `util/NotificationHelper.kt` | 10 | channel names/descriptions, titles, `"$daysLeft ימים"` |
| `ui/screens/detail/DetailViewModel.kt` | 10 | |
| `ui/screens/add/AddCouponViewModel.kt` | 7 | validation errors; `"ידני"` + `"₪"` are **data** |
| `ui/components/CouponCard.kt` | 6 | |
| `ui/screens/settings/SettingsViewModel.kt` | 5 | backup/rescan results with counts |
| `util/BackupCodec.kt` | 29 | restore error messages (field names composed into sentences) |
| `util/ImportManager.kt` / `ExportManager.kt` | 3 + 3 | error messages |
| `ui/components/DateInputField.kt` | 3 | |
| `ui/screens/splash/SplashScreen.kt` | 1 | |
| `data/repository/CouponRepositoryImpl.kt` | 1 | `CORRECTION_PREFIX = "תיקון יתרה"` — **persisted** into `usage_log.note` |
| **UI total** | **≈ 249** | |
| `data/sms/SmsParser.kt` | 40 | parser vocabulary — **not** UI, must not move to `strings.xml` |

Tests: ~110 Hebrew literals across 22 test files; most are parser inputs (stay as-is). About 25–30 assertions in ViewModel/Statistics/Keywords tests compare UI message text and would need to switch to resource IDs or `UiText` equality.

---

## 2. UI language — what it would take

### 2.1 String extraction (the bulk of the work)

1. Move every UI literal to `res/values/strings.xml` (Hebrew = default resources, so behaviour on Hebrew phones is unchanged).
2. Composables: `stringResource(R.string.x)` / `pluralStringResource(...)`.
3. **ViewModels must not resolve strings** (no `Context` in VMs; tests run on JVM). Introduce a small `UiText` type in `ui/`:
   `sealed interface UiText { data class Res(@StringRes id, args) ; data class Plural(@PluralsRes id, count, args) ; data class Raw(String) }`
   and change `UiState` message fields from `String?` to `UiText?`, resolved in the composable. This also makes VM tests language-independent (assert on IDs, not Hebrew text).
4. `CouponTab`: replace the Hebrew constructor label with `@StringRes val labelRes`.
5. `BackupCodec` / `ImportManager` / `ExportManager` (in `util/`, no UI access): return error **codes** (enum + optional index/field), mapped to strings in `SettingsViewModel` → `UiText`.
6. Plurals: Hebrew needs `one`/`two`/`other` (“יום אחד”, “יומיים”, “5 ימים”); English `one`/`other`. Today’s `"$daysLeft ימים"` is wrong for 1 and 2 anyway — a small UX win.
7. Notifications (`NotificationHelper`): use `context.getString`. Channel names are fixed when a channel is created — re-call `createNotificationChannel` with new names on locale change (it updates name/description in place, keeps user settings).
8. Hebrew grammatical gender: the current copy mixes feminine (“לחצי”) and masculine (“שתבחר”, “שמור”, “נסה שוב”). Decided: user-selectable — see §2.7.

**Data that looks like UI text but is not** (must stay stable across languages):

| Value | Where | Recommendation |
| --- | --- | --- |
| `"ידני"` | `AddCouponViewModel` → `coupon.sender` | Keep writing a stable value (or `null` + flag later); display a localized label when `sender == "ידני"`. Changing stored data needs a migration — avoid. |
| `"תיקון יתרה +₪X"` | `CouponRepositoryImpl.CORRECTION_PREFIX` → `usage_log.note`, also in backups | Keep the stored prefix; detect it at display time and render a localized label. |
| `"₪"` default | AddCoupon, parser, `BackupCodec` | Currency is per-coupon data, independent of UI language. Leave as-is; a "default currency" setting is a separate feature. |
| `"WhatsApp"` / `"WhatsApp - <name>"` sender | `WhatsAppNotificationExtractor` | Already language-neutral; part of dedup key — do not localize. |

### 2.2 RTL / LTR per locale

- Remove the forced `LayoutDirection.Rtl` in `MainActivity`; Compose then derives direction from the resolved locale (Hebrew/Arabic → RTL, English/Russian → LTR). With `supportsRtl="true"` already set, nothing else is required at the platform level.
- Keep the existing local `Ltr` wrappers for codes/amounts/URLs (correct in both directions).
- Audit spots that assumed RTL. The code is already mostly direction-relative: no `TextAlign.Right/Left`, only two `Alignment.Start/End` (`HomeScreen.kt:236`, `StatisticsScreen.kt:309`) to re-check, back arrows already `AutoMirrored`. One non-mirrored `Icons.Default.ChevronRight` in `SettingsScreen.kt:613` (→ an `Icons.AutoMirrored` variant).
- QA: screenshot pass of all 7 routes in both directions, including the `HorizontalPager` swipe direction in Detail (pager follows layout direction — expected, but must be checked).

### 2.3 Dates, numbers, currency

- **Recommendation: keep `dd/MM/yyyy` for every UI language** (the app targets Israeli coupons; English UI users in Israel use day-first too). Use `Locale.ROOT` for these fixed numeric patterns everywhere — `Locale.getDefault()` in `DateUtils`/`DateInputField`/`SettingsScreen` can yield non-ASCII digits under some locales (e.g. Arabic) and break `DateInputField` parsing.
- Month/weekday *names* (if Statistics ever shows them) should use the app locale.
- Amounts: keep `Money.format` on `Locale.US`; currency symbol stays as stored.

### 2.4 Per-app language + in-app picker

minSdk is 26, so the Android 13 framework API alone is not enough.

| Option | How | Pros | Cons |
| --- | --- | --- | --- |
| **A. AppCompat (recommended)** | Add `androidx.appcompat`; `MainActivity : AppCompatActivity`; theme parent → `Theme.AppCompat.DayNight.NoActionBar`; `AppCompatDelegate.setApplicationLocales(...)`; `AppLocalesMetadataHolderService` with `autoStoreLocales=true` in the manifest; `res/xml/locales_config.xml` (or `androidResources.generateLocaleConfig = true`). | One API for 26–35; on 33+ it delegates to `LocaleManager`, so the system "App languages" setting and the in-app picker stay in sync; AppCompat persists the choice itself. | One new (offline) dependency; activity/theme change needs a quick visual check. |
| B. Framework + manual | `LocaleManager` on 33+; for 26–32 store the choice in DataStore and wrap `attachBaseContext` / `createConfigurationContext`. | No new dependency. | More custom code on old APIs; easy to get wrong across process death and receivers. |

**Caveat for both:** on API < 33 the chosen locale applies to *activities*, not to the application context. `SmsReceiver`, `ExpiryNotificationWorker`, `WhatsAppAccessibilityService` and `NotificationHelper` use the app context, so their notifications would appear in the *system* language. Fix: `NotificationHelper` resolves strings through `context.createConfigurationContext(config with AppCompatDelegate.getApplicationLocales())`. Needs a Robolectric test at SDK 30 and 33.

**Settings picker:** a new row "שפה / Language" in `SettingsScreen` with *System default / עברית / English*; `SettingsViewModel` calls a small `AppLanguage` wrapper (interface in `ui/` or `util/`, fake in tests). No DataStore key needed with option A.

**Behaviour-change risk for existing users:** many Israeli users run their phone in English. If `values/` = Hebrew and `values-en/` is added, those users would silently switch to an English UI after updating. Mitigation: on first launch after the update, if no app locale was ever set, call `setApplicationLocales("he")` once — existing users keep Hebrew and can opt into English in Settings. New installs follow the system language (or the same rule — product decision).

### 2.6 Coupon content stays in its original language (decision 3)

Typical case: a user living in Israel who prefers the English UI but receives Hebrew coupons. **Only the UI chrome is translated; message content is never translated or altered.**

| Stays as received / as typed | Localized at display time |
| --- | --- |
| Coupon code, merchant / sender name, original SMS/WhatsApp body, website URL, stored currency symbol, user notes, custom keywords & blacklist | Screen titles, buttons, tab names, status labels ("פג תוקף" / "Expired"), dates' surrounding text, notification titles, error messages, and system-generated markers (`"ידני"` sender, `"תיקון יתרה"` note prefix — stored unchanged, rendered as a localized label) |

The parser keeps recognising Hebrew and English messages regardless of the UI language (§3).

Technical consequences — **bidi handling of mixed content**:
- Hebrew content inside an English (LTR) layout: for content fields (merchant name, original message block in Detail, keyword chips, user notes) set `TextStyle(textDirection = TextDirection.Content)` so each text takes its direction from its own first strong character; `TextAlign.Start` then aligns Hebrew text to the right even in an LTR screen. The same rule fixes English content inside the Hebrew UI.
- UI sentences that embed content (`"%1$s — code: %2$s"`, `"עד %1$s"`, notification texts): wrap the inserted values with `androidx.core.text.BidiFormatter.unicodeWrap()` (FSI…PDI isolation), otherwise a Hebrew merchant inside an English sentence (or the reverse) can visually reorder punctuation and numbers. Applies to toasts/snackbars and notifications as well.
- QA matrix: {Hebrew UI, English UI} × {Hebrew coupon, English coupon, mixed coupon}.
- Effort: +0.5 day inside Phase 1.

### 2.7 Grammatical gender in the Hebrew UI (decision 4)

The user chooses how the Hebrew UI addresses them: **זכר / נקבה / אחר**; *אחר* uses neutral phrasing. English is unaffected.

**Scope:** about 30 of the ≈250 strings are gendered (imperatives and 2nd-person verbs: “שמור”, “מחק”, “הוסף”, “בחר”, “נסה שוב”, “לחצי על…”, “שתבחר”, “אשר/דחה”, “פתח”). “שלך” and nouns are already neutral in writing.

**Neutral style for *אחר*:** infinitive or noun for actions, impersonal phrasing for instructions:

| Male | Female | Neutral (אחר) |
| --- | --- | --- |
| שמור | שמרי | שמירה |
| נסה שוב | נסי שוב | אפשר לנסות שוב |
| לחץ על כפתור ה-SMS לסריקה | לחצי על כפתור ה-SMS לסריקה | לסריקה, יש ללחוץ על כפתור ה-SMS |
| במיקום שתבחר | במיקום שתבחרי | במיקום לבחירתך |
| בחר תאריך מתאריכון | בחרי תאריך מתאריכון | בחירת תאריך מתאריכון |

**Mechanism options** (minSdk 26):

| Option | Notes |
| --- | --- |
| Android 14 Grammatical Inflection API (`-feminine/-masculine/-neuter` resource qualifiers) | API 34+ only, no AppCompat backport → cannot be the main mechanism. |
| **ICU `select` in the Hebrew string (recommended)** | One key per phrase: `{gender, select, male {שמור} female {שמרי} other {שמירה}}`, formatted with `android.icu.text.MessageFormat` (API 24+). English strings stay plain. A small helper (`genderedStringResource`, `UiText.Gendered`) is used only for the ~30 gendered keys. Caveat: in MessageFormat an apostrophe is an escape character — Hebrew geresh (`ש'ח`, `מס'`) must be written as `''` or `׳` (U+05F3); a unit test formats every gendered string × 3 genders to catch this. |
| Three keys per phrase (`x_m` / `x_f` / `x_n`) | No escaping issue, but 3× keys and `values-en` must define all three or English falls back to Hebrew. |

**Storage & picker:** a DataStore key (`ui_grammatical_gender`: MALE / FEMALE / OTHER), **default OTHER (neutral)** until the user chooses; a "פנייה בממשק" row in Settings (shown when the UI is Hebrew). `NotificationHelper` reads the same preference so notifications match. Optional later: ask once on first launch.

**Effort:** copy for 3 variants of ~30 strings (0.5 day) + helper, preference, picker, tests (0.5–1 day) → **1–1.5 days**, done right after Phase 0 so gendered keys are touched once.

### 2.8 Effort (UI)

| Work item | Effort |
| --- | --- |
| `UiText` + extraction of ≈250 strings to Hebrew `strings.xml`, plurals, enum/error-code refactor, update ~30 test assertions | 2–3 days |
| English translation (`values-en/strings.xml`) + copy review | 0.5–1 day |
| Remove forced RTL + directional audit + both-direction QA of 7 routes | 1 day |
| AppCompat per-app language, picker, notification-context fix, `locales_config`, first-launch Hebrew pin, tests | 1–1.5 days |
| Bidi handling of original-language content in both UIs (§2.6) | 0.5 day |
| Selectable grammatical gender in Hebrew (§2.7) | 1–1.5 days |
| Device QA (API 26–29, 33+, Hebrew/English system, notifications from receiver/worker) | 0.5–1 day |
| **Total Hebrew + English UI** | **≈ 6.5–9 days** |
| Each further UI language (Arabic/Russian): translation by a native speaker, plurals (Arabic has 6 forms, Russian 3–4), text-length QA | +1–2 days each, mostly non-code |

---

## 3. Message parsing in more languages

The parser language is **independent** of the UI language: a Hebrew-UI user may receive English coupons and vice versa. Parsing should always try *all* supported message languages; the UI language must not switch parser behaviour.

### 3.1 Current coverage in `SmsParser.kt`

| Stage | Hebrew | English | Arabic / Russian |
| --- | --- | --- | --- |
| 0 Blacklist (promo, orders, OTP) | ✔ | ✔ (`unsubscribe`, `your order`, `verification code`, `otp`…) | ✘ |
| 1 Strong keywords | ✔ | ✔ basic (`coupon`, `voucher`, `promo code`, `redeem`…) | ✘ (user can add custom keywords) |
| 2 Code labels | ✔ | ✔ (`code:`, `use code`, `coupon:`, `gift card X`) — missing e.g. `your code is`, `promo code is`, `code is` | ✘ |
| 2 Code charset | `[A-Z0-9-]` Latin only — fine, codes are Latin in practice | ✔ | Latin codes fine; Cyrillic look-alike letters (А/В/С/Е) would break a code |
| Stopwords | — | ✔ English | ✘ |
| 3 Confidence | language-neutral | | |
| 4 Amount/currency | `₪`, `ש"ח`, `שקלים`, `NIS`, `בשווי` | `$`, `USD`, `EUR`, `€`, `worth`, `value`, `balance` | ✘ `₽`, `руб`, `RUB`, `AED`, `د.إ`, `ر.س`, `SAR`; European `1.250,50` |
| 5 Expiry | `תוקף עד`, `עד ה-`, `בתוקף` | `valid until/thru`, `expires`, `by`, `before` — numeric dates only | ✘ |
| 5 Merchant | sender / URL domain — neutral | | |

### 3.2 What each language needs

**English (complete) — small, low risk**
- More labels: `your code is`, `code is`, `promo code is`, `gift code`, `PIN` (gift cards), `card number` (careful — conflicts with card-number filtering policy).
- Textual dates: `31 Dec 2026`, `Dec 31, 2026`, `December 31st` — a month-name table + strict `java.time` validation, same rules as today.
- **MM/DD vs DD/MM:** day-first stays the default (`valid until 05/06/2026` = 5 June). Month-first support follows the approved design in §3.3 (decision ladder + one-tap correction). Textual dates (`Dec 31, 2026`) are unambiguous and are parsed normally.
- More blacklist phrases (`your package`, `delivery`, `security code`, `login code`, `2FA`).

**Arabic — medium, needs real samples**
- Keywords: `كوبون`, `قسيمة`, `رمز الخصم`, `كود الخصم`, `بطاقة هدية`, `صالح حتى`, `ينتهي`.
- **Digit normalization** before all stages: Arabic-Indic `٠–٩` and Persian `۰–۹` → ASCII (JVM `\d` is ASCII-only by default), plus `٫` decimal / `٬` grouping.
- Strip bidi control marks (U+200E/U+200F/U+061C) that commonly sit around codes and numbers in Arabic/Hebrew SMS — worth doing for Hebrew too.
- Currencies: `ر.س`, `د.إ`, `ج.م`, `SAR`, `AED`. In Israel, Arabic-language coupons from Israeli brands use `₪`/`شيكل` — target audience question.

**Russian — medium, needs real samples**
- Keywords: `купон`, `промокод`, `промо-код`, `подарочный сертификат`, `подарочная карта`, `код`, `действует до`, `до`, `скидка`.
- Labels: `Ваш промокод:`, `промокод`, `код:`. Cyrillic look-alike letters inside Latin codes → either reject or transliterate with care (risk of corrupting real codes; prefer pending).
- Currencies `₽`, `руб`, `р.`, `RUB`; decimal comma.
- Russian-speaking Israelis mostly receive Hebrew coupons; Russian keywords mainly help forwarded WhatsApp messages.

**Cross-cutting design change (recommended before adding Arabic/Russian):** move the vocabulary out of `SmsParser.companion` into per-language `ParserLexicon` objects (`HebrewLexicon`, `EnglishLexicon`, …) that the pipeline merges. Patterns stay in code (not `strings.xml` — they must not change with the UI locale). This keeps `SmsParser` readable as languages grow and makes "which language matched" loggable as a code (privacy rule: never log text).

### 3.3 Month-first dates (US style) — approved design (decision 5)

Support `MM/DD` dates without breaking Israeli `DD/MM`. Everything below is offline and local.

**What signals exist** (checked in code: `coupons.sender` holds the raw SMS `originatingAddress`, or `"WhatsApp - <name>"`; `coupons.raw_sms_body` keeps the full message):

| Signal | Strength | Notes |
| --- | --- | --- |
| One reading is impossible (`12/31/2026`: 31 can't be a month) | Certain | Today such dates are rejected; they can safely be read month-first. |
| Another date in the same message is unambiguous (`issued 12/20/2026 … valid until 01/05/2027`) | Strong | A message uses one format throughout. |
| Message contains Hebrew text | Strong → day-first | Israeli senders. |
| Only one reading is a plausible expiry (not before receipt; received 15/06/2026, `until 07/03/2026` → 3 July) | Strong | Decides most dates with no year or with the current year. |
| Remembered format for this sender (learned from the user's correction, below) | Strong | Per sender, stored locally. |
| Sender phone number starts with `+1` (USA/Canada) | Weak–medium | Honest limit: most international brands send from alphanumeric sender IDs (e.g. "Amazon"), and WhatsApp gives no number at all — so the sender country is rarely available. Useful when present. |
| `$`/`USD` amount in an English-only message | Weak | Israeli senders also quote dollars; only a tie-breaker, never decisive alone. |

**Decision ladder** for each numeric date token `A/B[/Y]` (first rule that decides wins):

1. ISO `YYYY-MM-DD` or a month name (`Dec 31`) → unambiguous.
2. `A > 12` → day-first; `B > 12` → **month-first** (new).
3. Another date in the same message decided by rule 2 → same format for this one.
4. Message contains Hebrew letters → day-first.
5. Sender has a remembered format → use it.
6. Exactly one reading is a plausible expiry (≥ received − 24h grace, ≤ received + 6 years) → that one.
7. Sender number `+1…` → month-first.
8. Otherwise → **day-first (today's behaviour)**, and the coupon is marked *date ambiguous*.

**User side — one-tap correction that teaches the app:**
- When the stored expiry came from rule 8 (both readings possible), the Detail screen shows a small hint under the date: *"תאריך התפוגה הוא 5 ביוני 2027 — או 6 במאי 2027?"* with a swap button. The alternative is recomputed from `raw_sms_body`, so no DB column is needed.
- Tapping swap updates the expiry (normal `editDetails` path) and remembers "this sender writes month-first" (DataStore map `sender → MDY/DMY`, like the existing `rejected_sms_ids`). Rule 5 then handles every future message from that sender, and the Settings "rescan expiry dates" action can apply it to older coupons from the same sender.
- Optional setting for heavy US-coupon users: *"תאריכים בהודעות באנגלית: יום/חודש (ברירת מחדל) · חודש/יום"* — feeds rule 8 for English-only messages.

**What does not change:** Hebrew messages, ISO and textual dates, and every case that is decided today keep their current result — the new logic only acts where today's parser rejects the date (rule 2) or silently guesses day-first (rule 8). No pending cap is added, so auto-import behaviour is unchanged.

**Code impact:** `SmsParser.parseDate` returns both readings + which rule decided; `parse()` / `extractExpiryOnly()` gain the sender (already passed to `parse`) and the remembered-format lookup; `ParsedSmsData` gets `expiryAmbiguous`. DetailScreen/DetailViewModel get the hint + swap; `AppPreferences` gets the sender-format map. No Room schema change.

**Tests first:** pin current outcomes (Hebrew dates, day-first English, ISO, invalid tokens) in `SmsParserRegressionTest`; then one red test per ladder rule; plausibility edge cases around year end (received 28/12, `until 01/02`); a ViewModel test for swap + learning.

**Effort:** parser ladder + tests 1–1.5 days; Detail hint, swap, per-sender memory, optional setting 1 day → **2–2.5 days**, as part of Phase 2.

### 3.4 Regression-test strategy (CLAUDE.md: tests first)

1. **Before any parser change:** add `SmsParserRegressionTest` cases that pin today's Hebrew + English behaviour on the cases most likely to move (code labels, day-first numeric dates in English text, multiple amounts, OTP blacklist). They must pass unchanged on `main`.
2. Collect **real anonymised messages** per new language (≥ 15–20 each: coupon, gift card, promo-without-code, OTP, order confirmation). Without real samples Arabic/Russian support is guesswork — this is the main dependency and is on the user.
3. Per language, a test class (`SmsParserEnglishTest`, `SmsParserArabicTest`, …) with the expected `couponCode / amount / currency / expiry / pending` for each sample, written red first.
4. Negative tests per language: OTP, delivery, bank notices must return `null`.
5. Cross-language guard: a mixed Hebrew/English message and a Hebrew message containing an English stopword must keep current results.
6. Digit/bidi normalization gets its own pure unit tests.

### 3.5 Effort (parsing)

| Work item | Effort |
| --- | --- |
| Pin current behaviour with regression tests | 0.5 day |
| English completion (labels, textual dates, blacklist) | 1 day |
| Month-first dates: decision ladder, Detail swap hint, per-sender memory (§3.3) | 2–2.5 days |
| Lexicon refactor (no behaviour change, guarded by tests) | 0.5–1 day |
| Digit + bidi-mark normalization | 0.5 day |
| Arabic or Russian (each), given real samples | 1–2 days |

---

## 4. Risks

| Risk | Impact | Mitigation |
| --- | --- | --- |
| English-system users flip to English UI after update | Accepted (decision 2: follow phone language) | Clear Settings picker; mention in release notes |
| Notifications in wrong language on API < 33 | Medium | Localized context in `NotificationHelper`; Robolectric tests at SDK 30/33 |
| Persisted Hebrew values (`ידני`, `תיקון יתרה`) | Medium (statistics/backup compatibility) | Keep stored values, localize only at display |
| US-style month-first dates read day-first | Medium — wrong/missing expiry for US senders | §3.3 ladder decides most cases; remaining ones get a one-tap swap that teaches the sender's format |
| Month-first logic changes an Israeli date | High if it happened | Ladder only acts where today's result is a rejection or a blind guess; Hebrew messages always day-first; regression pins first |
| Large mechanical diff touches every screen | Medium (merge conflicts with parallel work) | Do extraction alone, file-by-file commits, no behaviour change, at a quiet point |
| RTL assumptions hidden in layouts | Low–Medium | Both-direction screenshot QA of all routes |
| Translation quality / length overflow | Low | Native review; long-text QA on small screens |

---

## 5. Phased plan

**Status (29/11/2026): Phases 0 ✅, 0b ✅, 1 ✅ and 2 ✅ done** — see "what was done" below. Hebrew + English scope (decision 1) complete.

| Phase | Scope | User-visible change | Effort |
| --- | --- | --- | --- |
| **0 — Foundation** | `UiText`, extract all UI strings to Hebrew `strings.xml`, plurals, error codes in backup utils, localized display of persisted markers, `Locale.ROOT` for numeric dates, tests on resource IDs | None (plus correct "יום אחד / יומיים") | 2–3 days |
| **0b — Hebrew gender** | ICU `select` for ~30 gendered strings, gender preference (default neutral), Settings row, notifications follow it | זכר / נקבה / אחר in Hebrew | 1–1.5 days |
| **1 — English UI** | `values-en`, remove forced RTL, directional audit, AppCompat per-app language, Settings picker, notification locale fix (no upgrade pin — decision 2), bidi isolation of original-language content (decision 3) | English available | 3–4 days |
| **2 — English messages** | Regression pins, textual dates, more labels/blacklist; month-first ladder + swap hint + sender memory (§3.3) | Better English coupon detection, US dates | 3.5–4 days |
| **3 — Parser lexicons + normalization** | Lexicon split, digit/bidi normalization | None (robustness) | 1–1.5 days |
| **4 — Arabic / Russian** | Per language: real samples → tests → lexicon → (optional) UI translation | New language | 1–2 days parsing + 1–2 days UI, each |

Phases 0–1 (UI) and 2–3 (parser) are independent and can be done in either order or in parallel; they touch different files.

### Phase 0 — what was done

- `util/UiText.kt` (`Res` / `Plural` / `Raw`, nested args, `resolve(context)`, `@Composable asString()`).
- All UI literals moved to `res/values/strings.xml` + `strings_{home,detail,add,settings,keywords_stats,notifications,backup}.xml`
  (`tools:locale="iw"`); 6 unused legacy strings removed. Remaining Hebrew literals in Kotlin are data only
  (`₪`, `Coupon.MANUAL_SENDER = "ידני"`, `CORRECTION_PREFIX`) and the parser vocabulary.
- ViewModels (`Home`, `Detail`, `AddCoupon`, `Settings`) expose `UiText` instead of `String`; `CouponTab` uses
  `@StringRes labelRes`; `BackupCodec` / `ImportManager` / `ExportManager` return `UiText` errors (field names
  are their own resources).
- `NotificationHelper` uses resources (channel names, titles, texts).
- Plurals fixed: days (יום אחד / יומיים / N ימים), coupon and usage-log counts, scan results, pending title,
  merchant usage (פעם אחת / פעמיים / N פעמים).
- Numeric date patterns use `Locale.ROOT` (`DateUtils`, `DateInputField`, Detail, Card, Settings).
- Not yet: forced RTL is still in `MainActivity` (Phase 1); localized display of the stored markers is only needed
  once English exists (Phase 1).
- Tests: 264/264 (new `UiTextTest`, 6); ViewModel tests now assert resource IDs instead of Hebrew text.

### Phase 0b — what was done

- `util/Gendered.kt`: `GrammaticalGender` (MALE / FEMALE / OTHER), `Gendered.apply` (ICU `android.icu.text.MessageFormat`
  `select`; strings without `{gender` are returned untouched), `LocalGrammaticalGender`, and `appStringResource` /
  `appPluralStringResource`, which replace the Compose `stringResource` everywhere in the UI.
- 47 strings rewritten as `{gender, select, male {…} female {…} other {…}}`; neutral = noun / infinitive / impersonal
  ("שמירה", "אפשר לנסות שוב", "לסריקה, יש ללחוץ…", "במיקום לבחירתך"). Two strings that were feminine and one plural
  imperative ("ממשו") now follow the choice.
- Preference `ui_grammatical_gender` in `AppPreferences` (default neutral); `MainActivity` provides it to the UI;
  `UiText.resolve(…, gender)` for ViewModel messages (snackbars); `MessageIngestor` passes it to the new-coupon
  notification (lock-screen text).
- Settings: new "תצוגה → פנייה בממשק" section with זכר / נקבה / אחר (ניטרלי), shown when `R.bool.gender_selectable`
  is true (to be false in `values-en`).
- Fixed in passing: Android collapsed the double spaces around "•" in two Detail strings → escaped ` `.
- Verified on an emulator (API 35): live switching, persistence after restart, Home / Settings / Add texts in all three
  forms. Known limitation: Hebrew plural forms ("יומיים") follow the *system* language's plural rules, so on a
  non-Hebrew system they show "2 ימים" (correct on Hebrew phones; English phones will get English UI in Phase 1).
- Tests: 274/274 (`GenderedTest` 5, `GenderedResourcesTest` 4 incl. a source scan, `AppPreferencesTest` +1).

### Phase 1 — what was done (English UI)

- `res/values-en/` mirrors every Hebrew file (no gender selects); `bools.xml`: `gender_selectable` and `ui_is_rtl`
  false in English. Language names are endonyms (`עברית` / `English`, untranslatable).
- Per-app language: AppCompat 1.7.0 (`MainActivity : AppCompatActivity`, theme `Theme.AppCompat.Light.NoActionBar`),
  `AppLocalesMetadataHolderService` with `autoStoreLocales`, `res/xml/locales_config.xml` (he, en) —
  the Android 13+ "App languages" screen works too. `util/AppLanguage` (+ `AppLanguageController` for tests).
- Settings → "תצוגה / Display": language chips (Phone language / עברית / English) above the gender chips.
- Layout direction: forced RTL removed; `MainActivity` uses `R.bool.ui_is_rtl` of the resolved UI language, so a
  phone in a third language (Hebrew fallback UI) is still RTL.
- Notifications: `AppLanguage.localizedContext` (SharedPreferences mirror of the choice, API < 33 only);
  channel names re-registered on every `MainActivity` start; business name and code wrapped with `BidiFormatter`.
- Content direction (§2.6): `ContentDirection` (`TextDirection.Content`) on SMS body, business/sender names, notes,
  usage notes, keywords, statistics merchants. Found on the emulator: without it the Hebrew SMS was scrambled in
  the English screen.
- Stored markers shown in the UI language: `displaySender` ("ידני" → "Manual"), `displayUsageNote`
  ("תיקון יתרה" prefix → "Balance correction"). Stored values unchanged.
- `bundle { language { enableSplit = false } }` — otherwise Play would strip English from Hebrew devices.
- Settings "enter" chevron is now auto-mirrored (it pointed the wrong way in RTL).
- Verified on the emulator (API 35, English system): phone language → English LTR; Hebrew SMS detected and shown
  correctly in the English UI; in-app switch to Hebrew is immediate (RTL, gender section, "יומיים"); English
  notification + English channel names.
- Tests: 286/286 (`EnglishUiTest` 6, `AppLanguageTest` 5, `SettingsViewModelTest` +1).

### Phase 2 — what was done (English messages + month-first dates)

- Tests first: 5 "pin" tests in `SmsParserRegressionTest` (passed on the old code), then `SmsParserEnglishTest` (19).
- `data/sms/DateHints.kt`: `DateOrder`, `DateHints`, `ExpiryResolution`. `SmsParser.resolveExpiry` implements the
  §3.3 ladder; `parse(…, hints)` and `extractExpiryOnly(…, sender, hints)`; `ParsedSmsData.expiryAmbiguous`.
- Textual dates ("Dec 31, 2026", "31st December 2026", "Jan 5" after an expiry word) → ISO before the ladder.
- English labels: "… code is X", "promo / gift card / coupon code X" (no colon), eGift; blocklist for login /
  security / 2FA / password-reset / delivery messages; `£`/GBP.
- `AppPreferences`: `sender_date_orders` (per-sender memory), `english_date_order` (setting), `dateHints()`; passed
  by `MessageIngestor`, `ImportFromSmsUseCase`→`SmsReader`, Settings rescan, `DetailViewModel`.
- Detail: amber card "the date may be month/day — then it expires on July 8, 2027" + "Use this date" → saves via
  `editDetails` and remembers the sender's order. Shown only when the stored date is still the ladder's default.
- Settings → Keywords section: "Dates in English messages" — day/month (default) / month/day.
- Verified on the emulator: `12/31/2026` read as 31 Dec; ambiguous `05/06/2027` saved as 5 June + suggestion;
  "Use this date" → 6 May; a later message from the same sender was read month-first automatically.
- Not done (possible follow-ups): the Settings rescan only fills coupons *without* a date, so it does not re-read
  older dated coupons of a sender after its order is learned; business name is still not taken from the message
  body when the sender is a phone number ("Unknown sender").
- Tests: 315/315.

## 6. Recommendation and first step

- **Recommended first step: Phase 0 only** — extract strings to Hebrew resources with `UiText`, no visible change. It is pure refactoring guarded by the existing 258 tests, removes the main blocker for any future language, and fixes the 1/2-day plural wording along the way.
- In parallel or right after, **Phase 2 (English messages)** gives the best value for the current Israeli audience, because English-language coupon SMS (international brands, gift cards) are common regardless of UI language.
- Defer Arabic/Russian until there are real sample messages and a concrete user need.

**Decisions taken:**
1. ✅ **Languages (29/11/2026): Hebrew and English only**, for both UI and message parsing. Phase 4 (Arabic/Russian) is out of scope for now; the lexicon split in Phase 3 stays optional and is done only if it simplifies the English work.

2. ✅ **Default language (29/11/2026): follow the phone language** — for new and existing users alike; no one-time Hebrew pin. English-system phones get the English UI after the update; every other system language (including Hebrew) gets Hebrew, because `values/` (default resources) is Hebrew. Users can override in the Settings picker (and on Android 13+ in the system "App languages" screen). Release notes should mention the change.

3. ✅ **Content language (29/11/2026): only the UI is translated.** Coupons and received messages stay in their original language (typical user: lives in Israel, prefers English UI, receives Hebrew coupons) — §2.6.
4. ✅ **Hebrew gender (29/11/2026): user-selectable — זכר / נקבה / אחר**, where *אחר* uses neutral phrasing — §2.7. Default until chosen: neutral (proposed).

5. ✅ **Numeric dates in messages (29/11/2026): day-first by default, plus month-first (US) support as proposed in §3.3 — approved and implemented (Phase 2)**, including the Detail swap hint, per-sender memory and the optional Settings choice for English messages.

**Decisions still needed from the user before implementation:**
6. Can the user provide ~15–20 real (anonymised) English coupon messages for the parser tests?
