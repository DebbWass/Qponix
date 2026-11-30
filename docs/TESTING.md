# Testing — Qponix (CuponsSMS)

## סקירה

הפרויקט מכוסה ב-**319 בדיקות JVM** (ללא צורך במכשיר/אמולטור) ובנוסף חבילת בדיקות מכשירניות אחת.
כל בדיקות ה-JVM רצות דרך Robolectric / JUnit4 / MockK / Turbine.

## הרצה

```bash
# כל בדיקות ה-JVM (מהיר, ללא מכשיר)
./gradlew testDebugUnitTest

# בדיקות מכשירניות (דורש מכשיר/אמולטור מחובר)
./gradlew connectedDebugAndroidTest

# ניתוח סטטי + בנייה
./gradlew lint
./gradlew assembleDebug
```

> **הערה על Robolectric:** בהרצה הראשונה מורדים קובצי `android-all` (דורש רשת פעם אחת).  
> ה-SDK מקובע ל-34 ב-`app/src/test/resources/robolectric.properties`, וה-Application מוגדר ל-`android.app.Application` כדי לא לאתחל את אפליקציית ה-Hilt בבדיקות.

## חבילות בדיקה (JVM — `app/src/test/`)

| חבילה | סוג | מכסה |
|-------|-----|------|
| `data/sms/SmsParserRegressionTest` (25) | JUnit | סקירה שלב 4 (נכתבו לפני שינוי ה-patterns): `https`/`worth` אינם קוד, קוד מ-URL של ספק, אותיות-בלבד עם/בלי תווית, שמירת אותיות, ISO, תאריך הנפקה, 31/04, 29/02, גלגול שנה, token חלקי, `₪1,250`, עשרוני בשני מפרידים, מטבע מאותו token, בחירה לפי הקשר, ריבוי סכומים → ממתין, הודעה אנגלית מורכבת, סריקה מחדש |
| `data/sms/SmsParserEnglishTest` (19) | JUnit | i18n שלב 2 (נכתבו לפני המימוש): סולם ההחלטה לתאריך חודש/יום (כללים 2–8, כולל זיכרון שולח, +1, הגדרה), עברית תמיד יום/חודש, תאריכים במילים (עם/בלי שנה, "may" אינו חודש), תוויות "code is" / "promo code X", eGift, חסימת קודי התחברות/משלוחים, ליש"ט. ב-`SmsParserRegressionTest` נוספו 5 בדיקות "pin" שעברו על הקוד הישן |
| `data/sms/SmsParserTest` (36) | JUnit | זיהוי קוד, blacklist, סכומים, confidence, גלגול שנה, מילות מפתח/רשימה שחורה מותאמות, הצמדת confidence, `extractExpiryOnly` |
| `util/DateUtilsTest` (7) | JUnit | פרסור לסוף היום, שני פורמטים, קלט לא תקין, פרמוט |
| `domain/model/CouponTest` (14) | JUnit | `isExpired` (כולל ללא תאריך: בתוקף בשנה הראשונה, פג אחריה; תאריך מפורש גובר) / `displayBalance` / `hasAmount` / `formatAmount` (שומר אגורות) |
| `domain/model/ExpiryRulesTest` (5) | JUnit | כלל השנה לקופון ללא תאריך: שנה קלנדרית (כולל 29/02), גבול מדויק, עדיפות לתאריך מפורש, אין "פג בקרוב" ללא תאריך, `nextBoundary` כולל את התפוגה המשתמעת |
| `data/repository/CouponRepositoryImplTest` (12) | Robolectric + Room | dedup תוכן, טרנזקציית `editDetails`, `markAsUsed` + אידמפוטנטיות, מיפוי, מחיקה רכה |
| `data/repository/CouponEditTransactionTest` (18) | Robolectric + Room | סקירה שלב 1: יתרה+תוקף אטומיים, rollback בכישלון, שמירת אגורות, ללא רשומת ₪0, רשומת תיקון, עריכות חופפות/חוזרות, הסרת תוקף, מדיניות מצבים (ממומש/נמחק) בגבול הכתיבה |
| `domain/model/CouponStatePolicyTest` (7) | JUnit | מצבי קופון ופעולות מותרות, פורמט כסף (`Money`) |
| `util/InputParsingTest` (7) | JUnit | סכום/תאריך: ריק מול תקין מול לא-תקין, 31/04, 29/02, תוקף Remove/Unchanged/Set |
| `data/db/UsageLogDaoTest` (5) | Robolectric + Room | אגרגציות, FK CASCADE |
| `data/db/MigrationTest` (4) | Robolectric | סכימת v1 ידנית → מיגרציה 1→2→3 + שרידות נתונים |
| `data/db/RoomUpgradeTest` (4) | Robolectric + Room | קובצי DB אמיתיים v1 ו-v2 (קופונים + usage_log) נפתחים דרך Room עם המיגרציות ואימות הסכמה; נתיב מיגרציה חסר נכשל; `app/schemas/.../3.json` תואם את הישויות |
| `data/prefs/AppPreferencesTest` (11) | Robolectric + DataStore | הוספה/הסרה אטומית, ניקוי פסיקים, IDs שנדחו, ברירות מחדל |
| `util/BackupRoundTripTest` (19) | Robolectric + Room | round-trip v3 + מיפוי יומן, היקף snapshot (מחוקים/ממתינים), השמטת טקסט הודעות, תאימות v1/v2 (יומן יתום), אימות מלא לפני כתיבה (רשומה אחרונה פגומה / טיפוס שגוי), rollback + ניסיון חוזר, שחזור כפול אידמפוטנטי (כולל ידניים), כתיבה ל-URI של SAF והצלחה/כישלון של חותמת הגיבוי |
| `privacy/PrivacyTest` (6) | Robolectric + ShadowLog | אין קוד/שולח/טקסט הודעה בלוג (parser, ייבוא Inbox, שחזור פגום); `allowBackup=false`; data_extraction_rules מחריג הכול מענן ומהעברה בין מכשירים |
| `domain/usecase/ImportFromSmsUseCaseTest` (5) | MockK + Room | פיצול auto/pending, אידמפוטנטיות, שמירת pending, סטטוס סריקה (מלאה/חלקית/נכשלה/ללא הרשאה), ספירת כפילויות |
| `data/ingest/MessageIngestorTest` (7) | Robolectric + Room | קליטה בזמן-אמת: קופון חדש / ממתין ("ממתין לאישורך"), מתג "קופון חדש" כבוי, כפילות בין מסלולים, מזהה שנדחה, טבלת מדיניות התראות |
| `data/repository/IntakeDedupTest` (8) | Robolectric + Room | חלון ±24h, קוד ללא רגישות לאותיות, קוד חוזר אחרי החלון, שולחים שונים, מחוק לא חוזר, ידניים פטורים, קליטה מקבילה = שורה אחת, תזכורות לא כוללות ממתינים |
| `data/sms/SmsReaderTest` (2) | Robolectric | אין הרשאה ≠ תיבה ריקה; Provider ללא cursor = כישלון |
| `data/whatsapp/WhatsAppNotificationExtractorTest` (6) | Robolectric | חילוץ סינכרוני, WhatsApp + Business, BIG_TEXT/TEXT_LINES, ללא טקסט, חבילות/אירועים אחרים, מזהה מקור יציב |
| `ui/screens/home/ScanPermissionsTest` (4) | JUnit | הרשאות כפתור "סריקת SMS": התראות (Android 13+) מתבקשות יחד עם ה-SMS בבקשה הראשונה, לא לפני Android 13, ולא שוב כשה-SMS כבר מאושרות |
| `util/NotificationStatusTest` (4) | Robolectric (SDK 34) | ENABLED / PERMISSION_REQUIRED / APP_DISABLED / CHANNEL_DISABLED |
| `ui/screens/home/HomeViewModelTest` (11) | MockK + Turbine | פיצול active/expired (כולל ללא תאריך שעברה שנה), קופונים עם אותו קוד נשארים גלויים, "נמחקו" לפי זהות + חיפוש, מעבר ל"פג תוקף" / "פג בקרוב" עם הזמן (שעון וירטואלי), מצב בחירה מרובה, מניעת סריקות חופפות, רשימת ממתינים מ-Room בלבד, הודעות סטטוס סריקה, ביטול |
| `ui/screens/detail/DetailViewModelTest` (12) | MockK | טעינה / `notFound` / מחיקה, שמירה אטומית, חסימת לחיצה כפולה, כישלון משאיר דיאלוג פתוח, NOT_ALLOWED, שחזור |
| `ui/screens/add/AddCouponViewModelTest` (11) | MockK | כתובת לא תקינה = שגיאת שדה, השלמת https://; ולידציה (כולל סכום/תאריך לא תקינים), תפוגה סוף-יום, שמירת אגורות, כישלון שומר ערכים, איפוס `isSaved` |
| `ui/screens/settings/SettingsViewModelTest` (7) | MockK | הפרדת `isBackingUp` / `isRescanning`, ביטול בורר הייצוא, הצגת כישלון ייצוא, מצב מערכת (שלילה → אישור), מתגי התראות עצמאיים |
| `ui/screens/settings/KeywordsViewModelTest` (3) | MockK + Turbine | שיקוף מצב, האצלה לעדכונים אטומיים |
| `ui/screens/statistics/StatisticsViewModelTest` (4) | MockK | סכומים לפי מטבע, ספירות לפי כללי הטאבים (כולל כלל השנה; ממתינים/ממומשים לא נספרים), אפס-נתונים, `Money.formatTotals` |
| `data/db/StatisticsQueriesTest` (1) | Robolectric + Room | שימוש כולל וחודשי לפי מטבע, רשומות תיקון לא נספרות |
| `util/SafeUrlTest` (6) | Robolectric | http/https תקינים, השלמת https://, דחיית javascript:/intent:/file:/ריק, אין handler → false, פתיחה תקינה, `ExpiryRules` + המעבר הבא |
| `util/UiTextTest` (6) | Robolectric (`iw`) | i18n שלב 0: `UiText` נפתר למחרוזות העברית הקודמות, ארגומנטים ו-`UiText` מקונן, צורות רבים בעברית (יום אחד / יומיים / 5 ימים), שגיאת גיבוי עם שם שדה מתורגם, שוויון לפי מזהה משאב |
| `util/GenderedTest` (5) | Robolectric | i18n שלב 0b: בחירת ענף ICU `select` לזכר/נקבה/ניטרלי, טקסט ללא תבנית (כולל גרש) לא משתנה, מספרים מעוצבים נשמרים, מפתח לא מוכר → ניטרלי |
| `util/GenderedResourcesTest` (4) | Robolectric (`iw`) | כל ~47 המחרוזות המגדריות נפתרות נקי לשלוש הצורות ושונות זו מזו; דוגמאות (כפתור, משפט עם קידומת, ארגומנט מספרי, רווחים כפולים סביב •); מחרוזת לא מגדרית לא משתנה; סריקת קוד: אין `stringResource`/`pluralStringResource` ישירים בממשק |
| `util/EnglishUiTest` (6) | Robolectric (`en`) | i18n שלב 1: כל מחרוזת ורבים מתורגמים (אין עברית / תבנית מגדר ב-`values-en`), צורות רבים באנגלית, LTR וללא בורר פנייה, התעלמות ממגדר, התראה באנגלית עם שם עסק עברי מבודד + שם ערוץ |
| `util/AppLanguageTest` (5) | Robolectric (`iw`) | מיפוי תגיות שפה, שמירת בחירה, Context מתורגם להתראות ב-API < 33 (ובלי שינוי ב-33+), "לפי שפת הטלפון" שומר על העברית |
| `data/workers/ExpiryNotificationWorkerTest` (3) | Robolectric + work-testing | gating של העדפות, ID התראה יציב |

עזרים: `testutil/MainDispatcherRule` (מחליף `Dispatchers.Main` ל-`StandardTestDispatcher`).

## בדיקות מכשירניות (`app/src/androidTest/`)

| חבילה | מכסה |
|-------|------|
| `data/db/CouponDaoTest` | CRUD + Flow queries על in-memory Room (במכשיר) |

## הנחיות כתיבה

- שינוי בישות Room: להעלות את `version`, להוסיף מיגרציה, לבנות (KSP יוצר `app/schemas/.../<N>.json`) ולשמור את הקובץ בגיט; להרחיב את `RoomUpgradeTest`.
- שינוי במפענח: להוסיף קודם בדיקת רגרסיה ל-`SmsParserRegressionTest`, לראות אותה נכשלת, ורק אז לשנות patterns.

- כל בדיקה דטרמיניסטית וניתנת להרצה חוזרת; מסד ה-Room הוא in-memory ונסגר ב-`@After`.
- בדיקות DataStore מאפסות מצב ב-`@Before` (Robolectric משתף קובץ בין בדיקות באותה מחלקה).
- אין mock-ים מיותרים — בדיקות ה-DB/Repository משתמשות ב-Room אמיתי; MockK רק לגבולות (SmsReader, prefs, DAOs ב-ViewModels).
