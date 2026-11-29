# Qponix (CuponsSMS) — Technical Specification & Architecture
**Version:** 1.4  
**Updated:** 2026-11-29  
**Stack:** Kotlin · Jetpack Compose · Room · Hilt · MVVM · Coroutines/Flow

---

## Changelog

| גרסה | תאריך | שינויים |
|------|-------|---------|
| 1.0 | 2026-04-09 | גרסה ראשונה |
| 1.1 | 2026-04-09 | הוספת: settings, notifications, keywords, pending coupons, statistics, WhatsApp service |
| 1.2 | 2026-04-16 | ניווט Swipe — HorizontalPager + AssistedInject per-page ViewModels |
| 1.4 | 2026-11-29 | סקירה הנדסית — שלב 6: ייצוא סכמת Room (`app/schemas/.../3.json`), אימות שדרוג DB אמיתי v1/v2 דרך Room, תיעוד סופי. כל 6 השלבים הושלמו |
| 1.4-dev | 2026-11-29 | סקירה הנדסית — שלב 5: רשימות לפי זהות DB (ללא הסתרה לפי קוד), מעבר טאבים לפי זמן (ON_RESUME + טיימר למעבר הבא), סטטיסטיקה לפי מטבע וספירות לפי כללי הטאבים, אימות ופתיחה בטוחה של קישורים |
| 1.4-dev | 2026-11-29 | סקירה הנדסית — שלב 4: ראיה אמינה לקוד (stopwords, תחיליות URL, תווית מפורשת), שמירת אותיות מקורית, תאריכים קפדניים (ISO, הנפקה ≠ תפוגה, אימות לוח שנה), סכום+מטבע מאותו token, ריבוי סכומים → ממתין |
| 1.4-dev | 2026-11-26 | סקירה הנדסית — שלב 3: בקשת POST_NOTIFICATIONS + מצב אפקטיבי, שני מתגי התראות, מדיניות ממתינים, WhatsApp callback סינכרוני, MessageIngestor משותף, dedup אטומי ±24h, מצב READ/RECEIVE_SMS נפרד, סריקה על IO עם ביטול |
| 1.4-dev | 2026-11-26 | סקירה הנדסית — שלב 2: גיבוי v3 דרך Document Picker, שחזור אטומי ואידמפוטנטי, הסרת Drive, חסימת Auto Backup/העברה, ניקוי לוגים רגישים |
| 1.4-dev | 2026-11-26 | סקירה הנדסית (`docs/ENGINEERING_REVIEW.md`) — שלב 1: עריכת יתרה+תוקף בטרנזקציה אחת (`editDetails`), מדיניות מצבים, רשומת "תיקון יתרה", שמירת אגורות, אימות קלט לפי שדה |
| 1.3 | 2026-07-21 | סבב תיקונים ובדיקות: goAsync ב-SmsReceiver, dedup תוכן, טרנזקציות, גלגול שנה ב-parseDate, גיבוי v2 (MediaStore + usage_log), wiring של רשימה שחורה מותאמת, איחוד תאריכי תפוגה, KEEP ל-Worker, מיגרציה ל-version catalog, ו-111 בדיקות JVM |

---

## 1. Architecture Overview

האפליקציה בנויה על **Clean Architecture** עם ארכיטקטורת **MVVM**:

```
┌─────────────────────────────────────────────────────┐
│                      UI Layer                        │
│       (Jetpack Compose Screens + ViewModels)         │
└──────────────────────┬──────────────────────────────┘
                       │ StateFlow / collectAsStateWithLifecycle
┌──────────────────────▼──────────────────────────────┐
│                   Domain Layer                       │
│            (Use Cases + Domain Models)               │
└──────────────────────┬──────────────────────────────┘
                       │ Repository Interface
┌──────────────────────▼──────────────────────────────┐
│                   Data Layer                         │
│   ┌─────────────────┐    ┌──────────────────────┐   │
│   │  Room Database  │    │   SMS ContentProvider │   │
│   │  (local SQLite) │    │   + BroadcastReceiver │   │
│   └─────────────────┘    └──────────────────────┘   │
└─────────────────────────────────────────────────────┘
```

---

## 2. Project Structure (Actual)

```
app/src/main/java/com/cupons/sms/
├── data/
│   ├── db/
│   │   ├── AppDatabase.kt              # Room DB instance (v3 — migrations 1→2→3)
│   │   ├── dao/
│   │   │   ├── CouponDao.kt            # CRUD + Flow queries
│   │   │   └── UsageLogDao.kt
│   │   └── entity/
│   │       ├── CouponEntity.kt         # 21-column table
│   │       └── UsageLogEntity.kt
│   ├── prefs/
│   │   └── AppPreferences.kt           # DataStore settings
│   ├── repository/
│   │   └── CouponRepositoryImpl.kt
│   ├── sms/
│   │   ├── SmsParser.kt                # 6-stage parsing pipeline
│   │   ├── SmsReader.kt                # One-time inbox scan
│   │   └── SmsReceiver.kt              # Real-time BroadcastReceiver
│   └── whatsapp/
│       └── WhatsAppAccessibilityService.kt
├── domain/
│   ├── model/
│   │   ├── Coupon.kt                   # Domain model + computed properties
│   │   └── UsageLog.kt
│   ├── repository/
│   │   └── CouponRepository.kt         # Interface
│   └── usecase/
│       └── ImportFromSmsUseCase.kt
├── ui/
│   ├── MainActivity.kt
│   ├── CuponsApplication.kt            # @HiltAndroidApp
│   ├── navigation/
│   │   └── AppNavigation.kt            # NavHost — all routes
│   ├── screens/
│   │   ├── home/
│   │   │   ├── HomeScreen.kt           # 5-tab coupon list
│   │   │   └── HomeViewModel.kt
│   │   ├── detail/
│   │   │   ├── DetailScreen.kt         # HorizontalPager swipe container
│   │   │   └── DetailViewModel.kt      # @AssistedInject per-page VM
│   │   ├── add/
│   │   │   ├── AddCouponScreen.kt
│   │   │   └── AddCouponViewModel.kt
│   │   ├── settings/
│   │   │   ├── SettingsScreen.kt
│   │   │   ├── KeywordsSettingsScreen.kt
│   │   │   └── *ViewModel.kt
│   │   ├── statistics/
│   │   │   ├── StatisticsScreen.kt
│   │   │   └── StatisticsViewModel.kt
│   │   └── splash/
│   │       └── SplashScreen.kt
│   ├── components/
│   │   ├── CouponCard.kt               # Reusable list card
│   │   └── DateInputField.kt
│   └── theme/
│       ├── Color.kt                    # Named color constants
│       └── Theme.kt                    # Material3 theme
├── di/
│   └── AppModule.kt                    # Hilt DI module
└── util/
    ├── ExportManager.kt                # JSON backup
    ├── ImportManager.kt
    └── NotificationHelper.kt
```

---

## 3. Database Schema

### Table: `coupons` (21 columns)

| Column | Type | Notes |
|--------|------|-------|
| `id` | INTEGER PK AUTOINCREMENT | |
| `sms_id` | TEXT UNIQUE NULLABLE | ID מ-ContentProvider, null אם נוסף ידנית |
| `sender` | TEXT NOT NULL | שם/מספר השולח |
| `raw_sms_body` | TEXT | גוף ה-SMS המלא |
| `coupon_code` | TEXT NOT NULL | קוד הקופון |
| `original_amount` | REAL NULLABLE | סכום מקורי |
| `remaining_balance` | REAL NULLABLE | יתרה נוכחית |
| `currency` | TEXT DEFAULT '₪' | מטבע |
| `merchant_name` | TEXT NULLABLE | שם בית העסק |
| `website_url` | TEXT NULLABLE | קישור לאתר מימוש |
| `received_at` | INTEGER NOT NULL | Unix timestamp ms |
| `expires_at` | INTEGER NULLABLE | Unix timestamp ms |
| `is_used` | INTEGER DEFAULT 0 | Boolean |
| `is_archived` | INTEGER DEFAULT 0 | Boolean |
| `is_deleted` | INTEGER DEFAULT 0 | Soft delete |
| `notes` | TEXT NULLABLE | הערה חופשית |
| `confidence` | REAL DEFAULT 0.5 | Parser confidence 0.0–1.0 (מוצמד לטווח) |
| `is_pending` | INTEGER DEFAULT 0 | ממתין לאישור משתמש |
| `created_at` | INTEGER NOT NULL | Unix timestamp ms |
| `updated_at` | INTEGER NOT NULL | Unix timestamp ms |

> **גרסת DB:** 3. מיגרציה 1→2 הוסיפה `is_deleted`; מיגרציה 2→3 הוסיפה `confidence` (DEFAULT 0.5) ו-`is_pending`. הסכמה מיוצאת ל-`app/schemas/com.cupons.sms.data.db.AppDatabase/3.json` (`ksp room.schemaLocation`) ונשמרת בגיט — **כל שינוי ישות מחייב העלאת גרסה, מיגרציה וקובץ סכמה חדש** (`RoomUpgradeTest` נכשל אם הקובץ לא עדכני). `MigrationTest` בודק את צעדי המיגרציה; `RoomUpgradeTest` פותח קובצי DB אמיתיים בגרסה 1 ו-2 (כולל `usage_log`) דרך Room עם אימות הסכמה, ומוודא שקופונים ויומן שימוש שורדים ושנתיב מיגרציה חסר נכשל בקול (אין destructive fallback).

> **מניעת כפילויות תוכן:** בנוסף לאינדקס הייחודי על `sms_id`, `insertCoupon` דוחה קופון ממקור SMS/WhatsApp (`sms_id != null`) אם כבר קיים קופון לא-מחוק עם אותו `coupon_code` + `sender` (`countByCodeAndSender`). זאת מכיוון שאותה הודעה מקבלת `sms_id` שונה בזמן-אמת (סינתטי) לעומת סריקת ה-Inbox (מזהה ה-Provider). קופונים ידניים (`sms_id == null`) פטורים.

### Table: `usage_log` (6 columns)

| Column | Type | Notes |
|--------|------|-------|
| `id` | INTEGER PK AUTOINCREMENT | |
| `coupon_id` | INTEGER FK → coupons.id | CASCADE DELETE |
| `amount_used` | REAL NOT NULL | סכום שנוצל |
| `balance_after` | REAL NOT NULL | יתרה אחרי השימוש |
| `used_at` | INTEGER NOT NULL | Unix timestamp ms |
| `note` | TEXT NULLABLE | הערה אופציונלית |

### 3.1 מדיניות מצבים ועריכת יתרה (סקירה — שלב 1)

**מצבים ופעולות מותרות** (`Coupon.state` / `canEdit` / `canMarkUsed` / `canDelete` / `canRestore`), נאכפים גם במסך הפרטים וגם ב-`CouponRepositoryImpl` (מחזיר `EditOutcome.NOT_ALLOWED` ללא כתיבה):

| מצב | עריכת יתרה/תוקף/הערות | מימוש | מחיקה | שחזור |
|-----|------|------|------|------|
| בתוקף / פג תוקף / ממתין | ✓ | ✓ | ✓ | — |
| ממומש / ארכיון | — | — | ✓ | — |
| נמחק | — | — | — | ✓ (חובה לפני כל פעולה אחרת) |

**עריכה (`editDetails`)** — טרנזקציית Room אחת: קריאת השורה העדכנית → כתיבת תוקף (`setExpiry`, field-specific) → כתיבת יתרה (`updateBalance`) → רשומת היסטוריה. כישלון בכל שלב מבטל הכול. ההפרש מחושב מול ה-DB ולא מול snapshot של ה-UI.

| שינוי יתרה | רשומת `usage_log` |
|-----------|------|
| ירידה (100→70) | `amount_used = 30`, `balance_after = 70`, הערת משתמש |
| עלייה (70→100) | "רשומת תיקון": `amount_used = 0`, הערה `תיקון יתרה +₪30` (+ הערת משתמש). לא נספרת בחיסכון ולא ב-Top merchants |
| ללא שינוי (ברמת אגורה) | אין רשומה |
| יתרה לא ידועה קודם (null) | קביעת יתרה ראשונית, ללא רשומה |

סכומים מעוגלים לאגורות (`domain/model/Money`); התצוגה שומרת שברים (₪99.95). שדה התוקף בדיאלוג: ריק = הסרה מכוונת, זהה = ללא שינוי, קלט לא תקין = שגיאת שדה (`util/InputParsing`).

> **נתונים קיימים:** רשומות ₪0 ישנות (נוצרו בעבר גם בשמירה ללא שינוי) יוצגו כ"תיקון יתרה". לא בוצע תיקון נתונים היסטורי.

---

## 4. SMS Parser Strategy

### 4.1 Parsing Pipeline (6 Stages)

```
Raw SMS Text
     │
     ▼
[0] Blacklist Check — OTP/2FA codes, unsubscribe, spam → REJECT
     │
     ▼
[1] Strong Keyword Detection — Hebrew/English coupon keywords → REQUIRED
     │
     ▼
[2] Coupon Code Extraction — ~16 regex patterns (order matters), each tagged explicitLabel / urlBased
     │
     ▼
[3] Confidence Scoring (0.0–1.0, מוצמד ב-coerceIn)
     │  בפועל: כשנמצא קוד, הבסיס הוא 0.50, ולכן ה-confidence לעולם אינו < 0.5.
     │  ≥ 0.6  → auto-import
     │  0.5–0.59 → is_pending=1 (user confirmation)
     │  (הסף CONFIDENCE_SUGGEST=0.4 ותחום ה-"<0.4 discard" אינם מגיעים בפועל —
     │   הקבוע נשמר לתאימות בדיקות אך אינו משפיע על ההתנהגות)
     ▼
[4] Amount + Currency — parsed together from one token (₪/ש"ח/NIS, $/USD, €/EUR)
     │
     ▼
[5] Expiry, URL, Merchant extraction
     │
     ▼
ParsedSmsData object
```

### 4.2 Confidence Score Breakdown

| גורם | תוספת |
|------|-------|
| קוד נמצא (בסיס) | +0.50 |
| סכום נמצא | +0.25 |
| תאריך תפוגה | +0.15 |
| URL נמצא | +0.10 |
| URL של matana4u | +0.20 (boost) |

> הסכום הכולל מוצמד ל-`[0,1]` ב-`coerceIn` (נתיב matana4u עלול להגיע ל-1.20 לפני הצמדה).

> **גלגול שנה בתאריכי DD.MM:** כאשר תאריך התפוגה חסר שנה, מחושבת שנת הקבלה; אם התוצאה יוצאת לפני הקבלה (חלון חסד של 24ש') או שאינה קיימת באותה שנה (29/02) — השנה הבאה. כך "עד 5.1" בהודעה מדצמבר יתפרש כ-5 בינואר בשנה העוקבת.

### 4.2b דיוק המפענח (סקירה — שלב 4)

**קוד (D14):** כל pattern מסומן `explicitLabel` (תווית קוד מפורשת: "קוד קופון:", "use code", "code:", לינק ספק מאומת, `?code=`) או חלש (`#ABC`, "gift card ABC", "גיפט קארד ABC"). מועמד נפסל אם: אחריו `://` (תחילית URL), הוא מילה רגילה (`CODE_STOPWORDS`: worth, value, https, www…), או שהוא בתוך URL ו-pattern אינו `urlBased`. קוד **אמין** = יש בו ספרה או שהגיע מתווית מפורשת. קוד לא-אמין → ה-confidence מוגבל ל-0.59 (ממתין), כך שסכום/URL לא "מרימים" אותו לייבוא אוטומטי. למשל `coupon: https://buyme.co.il/link/MyCode9` → `MyCode9`; `Your gift card worth $50.` → לא נקלט.

**אותיות (D13):** הקוד נשמר, מוצג, מועתק ומגובה בדיוק כפי שהתקבל (גם בהוספה ידנית). השוואת כפילויות — ללא רגישות (`COLLATE NOCASE`). קודים ישנים שכבר הומרו לאותיות גדולות נשארים כך.

**תאריכים:** token מלא בלבד (`DATE` + `DATE_END`, בלי חלקי מספרים); ISO `YYYY-MM-DD` נתמך; patterns עם הקשר תפוגה קודמים; fallback לתאריך מלא מדלג על תאריך שלפניו הקשר הנפקה/רכישה (issued, purchased, הונפק, נרכש, מתאריך…). אימות קפדני ב-`java.time.LocalDate` — 31/04 ו-29/02 בשנה לא מעוברת → אין תאריך (לא "גלגול" ליום אחר). שנה דו-ספרתית → 20YY; שנים מחוץ ל-2000–2099 נדחות. אותו מפענח משמש את הסריקה מחדש בהגדרות (`extractExpiryOnly`).

**סכום + מטבע (D15):** סכום ומטבע נקראים יחד מאותו token (`MONEY_CURRENCY_BEFORE/AFTER`, או מספר אחרי מילת ערך בלי סימן → ₪). מפרידים: פסיק + 3 ספרות = אלפים (`₪1,250`, `$1,250.50`), פסיק/נקודה + 1–2 ספרות = עשרוני (`12,50`, `99.90`). ספרות צמודות לאותיות (סוף קוד) אינן סכום. בחירה: סכום עם הקשר ערך (בשווי / שווי / ערך / יתרה / worth / value / balance) קודם; ללא הקשר וכמה סכומים שונים → הראשון נשמר והקופון ממתין לאישור. המטבע — מאותו סכום בלבד.

### 4.3 מילות מפתח / רשימה שחורה מותאמות אישית

`SmsParser.parse` מקבל `customKeywords` **וגם** `customBlacklist`. הרשימה השחורה המותאמת נבדקת בשלב 0 יחד עם `PROMO_BLACKLIST`. שני הערכים מוזרמים מ-DataStore בכל הנתיבים: סריקת Inbox (`ImportFromSmsUseCase` → `SmsReader`), קבלה בזמן-אמת (`SmsReceiver`), ו-WhatsApp (`WhatsAppAccessibilityService`).

---

## 4b. Backup / Restore (v3 — סקירה הנדסית, שלב 2)

**ייצוא** (`util/ExportManager` + `util/BackupCodec`):
- דיאלוג גילוי תוכן לפני בחירת יעד: מה בקובץ (קודים, יתרות, תאריכים, היסטוריה; ללא הגדרות), אזהרה שהקובץ לא מוצפן, ותיבת "כלול טקסט הודעות מקוריות" (ברירת מחדל: כן — נדרש לסריקה מחדש).
- יעד נבחר ב-Document Picker (`ACTION_CREATE_DOCUMENT`) — אין כתיבה ישירה ל-Downloads ואין הרשאת אחסון בשום API.
- snapshot עקבי: `getAllForBackup()` (כל הקופונים — גם מחוקים וממתינים) + `usage_log.getAll()` באותה טרנזקציה.
- I/O על `Dispatchers.IO`; כישלון כתיבה → ניסיון `DocumentsContract.deleteDocument` לקובץ החלקי; "גיבוי אחרון" מתעדכן רק אחרי כתיבה מלאה; ביטול הבורר מדווח.
- פורמט v3: `version`, `exportedAt`, `scope` (`deletedIncluded`, `pendingIncluded`, `usageLogIncluded`, `rawSmsIncluded`, `preferencesIncluded=false`), `coupons[]`, `usageLogs[]`.

**שחזור** (`util/ImportManager`): קורא v1/v2/v3 (עד 20MB, על IO).
1. **אימות מלא לפני כתיבה** — מבנה, טיפוסים, סכומים ≥ 0, מזהים כפולים, קשרי יומן→קופון. ב-v3 יומן יתום = שגיאה; ב-v1/v2 (שייצאו רק קופונים לא-מחוקים) יומן יתום מדולג. הודעות שגיאה לא מצטטות תוכן.
2. **טרנזקציה אחת** לכל הקופונים והיומן — כישלון באמצע מבטל הכול, וניסיון חוזר משחזר הכול.
3. **זהות רשומה:** `sms_id` אם קיים (ולקופון SMS חי גם קוד+שולח, כמו dedup הקליטה); אחרת טביעת תוכן קוד + שולח + `created_at` (`findIdByFingerprint`). `created_at` חסר בגיבוי ישן → `received_at` (דטרמיניסטי).
4. **מיזוג:** רשומה קיימת מדולגת ולא נדרסת, וגם היומן שלה מהקובץ לא נוסף — המכשיר מקור האמת. שחזור חוזר של אותו קובץ לא משנה ספירות, יתרות או סכומי שימוש. שני קופונים ידניים זהים בכוונה (created_at שונה) נשמרים.

**גיבוי מערכת:** `android:allowBackup="false"`, `fullBackupContent=@xml/backup_rules` (Android ≤ 11) ו-`dataExtractionRules=@xml/data_extraction_rules` (Android 12+) מחריגים את כל הדומיינים גם מ-cloud-backup וגם מ-device-transfer. מעבר מכשיר — דרך הקובץ הידני בלבד. שליטת "גיבוי אוטומטי ל-Google Drive" הוסרה (לא מומשה; האפליקציה offline).

**לוגים:** parser / SmsReceiver / SmsReader / WhatsApp / ImportFromSms / Import-Export כותבים קודי תוצאה ומספרים בלבד — ללא טקסט הודעה, שולח, מילת מפתח או קוד מימוש (גם ב-debug). חריגות נרשמות בשם המחלקה בלבד.

---

## 4c. הרשאות, התראות וקליטת הודעות (סקירה — שלב 3)

**התראות** — שני מתגים: "התראות על קופון חדש" (`new_coupon_notifications_enabled`, SMS + WhatsApp) ו"תזכורות פקיעת תוקף" (`notifications_enabled`, ExpiryNotificationWorker). הפעלת מתג ב-Android 13+ מבקשת `POST_NOTIFICATIONS`. מסך ההגדרות מציג מצב אפקטיבי (`NotificationHelper.status`: הרשאה → התראות האפליקציה → ערוץ) ומתרענן ב-ON_RESUME, כולל קישור להגדרות המערכת. מדיניות (`NewCouponNotificationPolicy`): קופון רגיל → "קופון חדש!"; ממתין → "קופון ממתין לאישורך"; מתג כבוי → אין התראה. תזכורות תפוגה לא כוללות ממתינים (`is_pending = 0`). במסך נעול — גרסה ציבורית ללא קוד.

**קליטה בזמן-אמת** — `data/ingest/MessageIngestor` משמש את SmsReceiver ואת WhatsAppAccessibilityService: פרסור → `insertCoupon` אטומי → התראה. WhatsApp: `WhatsAppNotificationExtractor` שולף את הטקסטים (BIG_TEXT / TEXT / TEXT_LINES / ticker), החבילה וזמן ההתראה **בתוך** `onAccessibilityEvent`; רק אז עבודה אסינכרונית. נתמכים `com.whatsapp` ("WhatsApp") ו-`com.whatsapp.w4b` ("WhatsApp Business"). השולח נשמר כ-"WhatsApp - <שם>": כותרת הצ'אט הפרטי, השולח של כל הודעה ב-MessagingStyle (`EXTRA_MESSAGES`), "שולח (קבוצה)" בקבוצות, או קידומת "שם: " בשורות התראת סיכום; סימני כיווניות, "~" ו-"(N messages)" מוסרים. מסך ההגדרות מזהיר כשהמתג דלוק אבל שירות הנגישות כבוי.

**כפילויות** (`domain/model/DuplicateRules`) — אותו קוד (`COLLATE NOCASE`) ו-(1) אותו שולח + `received_at` בחלון ±24h (`CouponDao.countIntakeDuplicates`), או (2) אותו `expires_at` מפורש, בלי תלות בשולח ובזמן (`countSameCodeAndExpiry` — מבצע שנשלח שוב, SMS שהועבר בוואטסאפ), או (3) קוד אישי (`isPersonalCode`: לפחות 10 אותיות/ספרות כולל ספרה) מכל שולח בחלון ±30 יום (`countSameCodeBetween`). כולל מחוקים; נבדק ומוכנס באותה טרנזקציה (`CouponRepositoryImpl.insertCoupon`). קוד קצר זהה בלי תאריך תפוגה מחוץ לחלון = קופון נפרד. ידניים פטורים. אותו כלל משמש בשחזור גיבוי לרשומות חיות, וב-`removeDuplicates()` — ניקוי חד-פעמי בהפעלה (דגל `duplicate_cleanup_v2_done`): מכל קבוצה נשמר הקופון עם היסטוריה, אחרת הראשון; השאר במחיקה רכה.

**סריקת Inbox** — `SmsReader.readAll` (suspend, IO, `ensureActive` לביטול) מחזיר `SmsScanResult` (נסרקו/נכשלו/אין הרשאה); `ImportFromSmsUseCase` → `ScanStatus` (COMPLETE / PARTIAL / FAILED / PERMISSION_DENIED). HomeViewModel: אין סריקות חופפות, לחיצה בזמן סריקה מבטלת, הודעה מדויקת לכל סטטוס, רשימת הממתינים מ-Room בלבד. מסך ההגדרות מציג READ_SMS ו-RECEIVE_SMS בנפרד (כולל הסבר על "הגדרות מוגבלות" בהתקנה מחוץ לחנות).

---

## 4d. מסך הבית, ניווט וסטטיסטיקה (סקירה — שלב 5)

- **זהות רשומה:** כל הטאבים (כולל "נמחקו") מציגים כל קופון לפי ה-id שלו — `distinctBy(code)` הוסר. שני עסקים עם אותו קוד נשארים גלויים, ניתנים לעריכה ולשחזור. כפילויות אמיתיות נחסמות בקליטה (§4c). החיפוש והמיון חלים גם על "נמחקו", ורשימת ה-swipe במסך הפרטים היא בדיוק הרשימה הגלויה בטאב.
- **מצב לפי זמן:** `domain/model/ExpiryRules` הוא מקור האמת (תפוגה אפקטיבית = `expiresAt`, ואם אין — `receivedAt` + שנה קלנדרית; פג = תפוגה אפקטיבית `< now`; פג בקרוב = לפי `expiresAt` מפורש בלבד, לא פג ו-`≤ now + daysBefore`). `HomeViewModel` מחזיק `_now` מ-`AppClock` מוזרק; מתעדכן ב-ON_RESUME ובטיימר יחיד שמתעורר במעבר הבא (`ExpiryRules.nextBoundary`) — בלי polling. `Coupon.isExpired` משתמש באותו כלל.
- **סטטיסטיקה:** סכומים לפי מטבע (`getTotalUsedByCurrency`, `getMonthlyUsageByCurrency`), מוצגים כ-"₪350 · $40" (`Money.formatTotals`) — ללא המרה. ספירות: פעילים / פגי תוקף לפי `ExpiryRules` על קופונים "חיים" (לא ממומשים, לא נמחקו, לא ממתינים); "ערך שנאבד" לפי מטבע מאותם קופונים פגי תוקף. השאילתות הישנות שחיברו מטבעות הוסרו.
- **קישורים:** `util/SafeUrl` — רק http/https עם host; כתובת ידנית בלי scheme מקבלת `https://`; קלט לא תקין בהוספה ידנית = שגיאת שדה. הפתיחה (`SafeUrl.open`) בודקת שוב, מוסיפה `CATEGORY_BROWSABLE`, ומחזירה false (Toast) כשאין אפליקציה מתאימה — גם לכתובות ששוחזרו מגיבוי.

---

## 5. Swipe Navigation Architecture (v1.2)

### 5.1 Flow

```
HomeScreen (LazyColumn)
    │  onClick(couponId, couponIds: List<Long>)
    ▼
AppNavigation.kt
    │  navigate("detail/{couponId}?couponIds=1,2,3,4,5")
    ▼
DetailScreen.kt
    │  HorizontalPager(pageCount = couponIds.size, initialPage = initialIndex)
    ▼
CouponDetailPage (per page)
    │  hiltViewModel<DetailViewModel, Factory>(key="detail_$couponId") { factory -> factory.create(couponId) }
    ▼
DetailViewModel (@AssistedInject, couponId: Long)
```

### 5.2 Key Implementation Details

- **`DetailViewModel`** uses `@HiltViewModel(assistedFactory = ...)` + `@AssistedInject` (Hilt 2.49+)
- **`hiltViewModel(key, creationCallback)`** creates isolated VM per page, scoped to NavBackStackEntry
- **`beyondViewportPageCount = 1`** preloads adjacent pages for smooth swiping
- Each page's state (dialogs, errors, loading) is fully independent
- Delete/MarkUsed still navigates back to list (consistent UX)
- `couponIds` passed as comma-separated query param (e.g., `?couponIds=3,7,12,5`)

---

## 6. Key Dependencies

```kotlin
// Compose BOM
implementation(platform("androidx.compose:compose-bom:2024.09.00"))
implementation("androidx.compose.ui:ui")
implementation("androidx.compose.material3:material3")
implementation("androidx.compose.material:material-icons-extended")

// Navigation + Pager
implementation("androidx.navigation:navigation-compose:2.8.3")
// HorizontalPager is in foundation (Compose 1.4+ stable, included via BOM)

// Room
implementation("androidx.room:room-runtime:2.6.1")
implementation("androidx.room:room-ktx:2.6.1")
ksp("androidx.room:room-compiler:2.6.1")

// Hilt (with AssistedInject support, 2.49+)
implementation("com.google.dagger:hilt-android:2.52")
ksp("com.google.dagger:hilt-android-compiler:2.52")
implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

// Lifecycle
implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

// Coroutines
implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

// DataStore
implementation("androidx.datastore:datastore-preferences:1.1.1")

// WorkManager
implementation("androidx.work:work-runtime-ktx:2.9.1")
```

---

## 7. Navigation Routes

| Route | Arguments | Screen |
|-------|-----------|--------|
| `splash` | — | SplashScreen |
| `home` | — | HomeScreen |
| `add` | — | AddCouponScreen |
| `settings` | — | SettingsScreen |
| `settings/keywords` | — | KeywordsSettingsScreen |
| `statistics` | — | StatisticsScreen |
| `detail/{couponId}?couponIds={ids}` | `couponId: Long`, `couponIds: String` | DetailScreen |

---

## 8. Security Considerations

1. **Local-only storage** — אין שרת, אין סנכרון ענן. כל הנתונים ב-SQLite מקומי.
2. **SMS Permission Justification** — טקסט מובנה ל-Google Play לתיאור השימוש.
3. **No sensitive logging** — אין טקסט הודעה, שולח, מילת מפתח או קוד מימוש ב-Logcat, גם ב-debug (`PrivacyTest`).
6. **No system backup** — `allowBackup=false` + `backup_rules` / `data_extraction_rules` מחריגים הכול מענן ומהעברה בין מכשירים; התראות במסך נעול ללא קוד.
4. **ProGuard** — כיסוי מלא ב-release build עם `isMinifyEnabled = true`.
5. **Keystore never committed** — `.jks` ו-`keystore.properties` ב-.gitignore.

---

## 9. Development Phases

### Phase 1 — MVP (v1.0) ✅ Complete
- [x] DB schema + Room setup
- [x] SMS reading (one-time scan + real-time receiver)
- [x] Parser with confidence scoring
- [x] Home screen (list with tabs)
- [x] Detail screen (edit balance, mark used)
- [x] Manual add screen
- [x] Multi-select & delete
- [x] Hebrew localization (RTL)

### Phase 2 — Enhanced (v1.1) ✅ Complete
- [x] Settings screen
- [x] Expiry notifications (WorkManager)
- [x] Custom SMS keywords
- [x] Pending coupons (confidence < 0.6)
- [x] UI animations
- [x] JSON backup/export
- [x] Statistics screen
- [x] Unit tests (SmsParser, CouponDao)
- [x] WhatsApp Accessibility Service

### Phase 3 — UX Polish (v1.2) ✅ Complete
- [x] Swipe navigation between coupons (HorizontalPager)
- [x] Per-page ViewModel isolation (AssistedInject)
- [x] Page position indicator "X מתוך Y"

### Phase 4 — Hardening & Tests (v1.3) ✅ Complete
- [x] תיקוני אמינות: `goAsync` ב-SmsReceiver, טרנזקציות ב-updateBalance/markAsUsed
- [x] מניעת כפילויות תוכן ב-insert
- [x] גלגול שנה + ולידציה ב-parseDate; הצמדת confidence
- [x] גיבוי v2 (MediaStore + usage_log)
- [x] מיגרציה ל-Gradle version catalog
- [x] מערך בדיקות JVM מקיף (111 בדיקות; Robolectric + MockK + Turbine)

### Phase 5 — Engineering review remediation (v1.4) ✅ Complete
- [x] שלב 1: עריכת יתרה+תוקף אטומית, מדיניות מצבים, שמירת אגורות, אימות קלט (§3.1)
- [x] שלב 2: גיבוי v3 + שחזור אטומי ואידמפוטנטי, SAF, חסימת Auto Backup, ניקוי לוגים (§4b)
- [x] שלב 3: הרשאת התראות ומצב אפקטיבי, מדיניות ממתינים, WhatsApp callback, dedup אטומי ±24h (§4c)
- [x] שלב 4: דיוק המפענח — קוד אמין, אותיות, תאריכים, סכום+מטבע (§4.2b)
- [x] שלב 5: רשימות לפי זהות, טאבים לפי זמן, סטטיסטיקה לפי מטבע, קישורים בטוחים (§4d)
- [x] שלב 6: ייצוא סכמת Room ואימות שדרוג v1/v2 (§3)
- [x] 251 בדיקות JVM

### Phase 6 — Future
- [ ] Home screen widget (balance reminder)
- [ ] CSV export
- [ ] Barcode / QR code display
- (גיבוי אוטומטי ל-Google Drive בוטל — האפליקציה מקומית בלבד)

---

## 10. פריטים שנדחו במכוון (Deferred)

הפריטים הבאים זוהו בסקירה אך **לא** שונו, מסיבות מוסברות:

| פריט | סיבה |
|------|------|
| שמות ב-`Color.kt` (למשל `PrimaryGreen` שהוא סגול) | שינוי נוגע בכל המסכים; קוסמטי בלבד, סיכון/רעש גבוה |
| חילוץ מחרוזות עברית ל-`strings.xml` (i18n מלא) | האפליקציה עברית-בלבד בכוונה; רפקטור ענק ללא תועלת מיידית |
| ארגומנט הניווט `couponIds` (רשימה מופרדת בפסיקים) | עובד לגדלים ריאליים; שקילת מעבר ל-SavedStateHandle/VM משותף בעתיד |
| `AddCouponViewModel` על `mutableStateOf` במקום StateFlow | עובד נכון; רק תוקנו ה-util של התאריך ואיפוס `isSaved` |
| תצורת חתימה ל-release (signing config) | אין keystore; להוסיף לפני שחרור ל-Play |
