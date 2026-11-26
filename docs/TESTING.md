# Testing — Qponix (CuponsSMS)

## סקירה

הפרויקט מכוסה ב-**178 בדיקות JVM** (ללא צורך במכשיר/אמולטור) ובנוסף חבילת בדיקות מכשירניות אחת.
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
| `data/sms/SmsParserTest` (36) | JUnit | זיהוי קוד, blacklist, סכומים, confidence, גלגול שנה, מילות מפתח/רשימה שחורה מותאמות, הצמדת confidence, `extractExpiryOnly` |
| `util/DateUtilsTest` (7) | JUnit | פרסור לסוף היום, שני פורמטים, קלט לא תקין, פרמוט |
| `domain/model/CouponTest` (12) | JUnit | `isExpired` / `displayBalance` / `hasAmount` / `formatAmount` (שומר אגורות) |
| `data/repository/CouponRepositoryImplTest` (12) | Robolectric + Room | dedup תוכן, טרנזקציית `editDetails`, `markAsUsed` + אידמפוטנטיות, מיפוי, מחיקה רכה |
| `data/repository/CouponEditTransactionTest` (18) | Robolectric + Room | סקירה שלב 1: יתרה+תוקף אטומיים, rollback בכישלון, שמירת אגורות, ללא רשומת ₪0, רשומת תיקון, עריכות חופפות/חוזרות, הסרת תוקף, מדיניות מצבים (ממומש/נמחק) בגבול הכתיבה |
| `domain/model/CouponStatePolicyTest` (7) | JUnit | מצבי קופון ופעולות מותרות, פורמט כסף (`Money`) |
| `util/InputParsingTest` (7) | JUnit | סכום/תאריך: ריק מול תקין מול לא-תקין, 31/04, 29/02, תוקף Remove/Unchanged/Set |
| `data/db/UsageLogDaoTest` (5) | Robolectric + Room | אגרגציות, FK CASCADE |
| `data/db/MigrationTest` (4) | Robolectric | סכימת v1 ידנית → מיגרציה 1→2→3 + שרידות נתונים |
| `data/prefs/AppPreferencesTest` (8) | Robolectric + DataStore | הוספה/הסרה אטומית, ניקוי פסיקים, IDs שנדחו, ברירות מחדל |
| `util/BackupRoundTripTest` (19) | Robolectric + Room | round-trip v3 + מיפוי יומן, היקף snapshot (מחוקים/ממתינים), השמטת טקסט הודעות, תאימות v1/v2 (יומן יתום), אימות מלא לפני כתיבה (רשומה אחרונה פגומה / טיפוס שגוי), rollback + ניסיון חוזר, שחזור כפול אידמפוטנטי (כולל ידניים), כתיבה ל-URI של SAF והצלחה/כישלון של חותמת הגיבוי |
| `privacy/PrivacyTest` (6) | Robolectric + ShadowLog | אין קוד/שולח/טקסט הודעה בלוג (parser, ייבוא Inbox, שחזור פגום); `allowBackup=false`; data_extraction_rules מחריג הכול מענן ומהעברה בין מכשירים |
| `domain/usecase/ImportFromSmsUseCaseTest` (3) | MockK + Room | פיצול auto/pending, אידמפוטנטיות, שמירת pending |
| `ui/screens/home/HomeViewModelTest` (4) | MockK + Turbine | פיצול active/expired, dedup, מצב בחירה מרובה |
| `ui/screens/detail/DetailViewModelTest` (9) | MockK | טעינה / `notFound` / מחיקה, שמירה אטומית, חסימת לחיצה כפולה, כישלון משאיר דיאלוג פתוח, NOT_ALLOWED, שחזור |
| `ui/screens/add/AddCouponViewModelTest` (9) | MockK | ולידציה (כולל סכום/תאריך לא תקינים), תפוגה סוף-יום, שמירת אגורות, כישלון שומר ערכים, איפוס `isSaved` |
| `ui/screens/settings/SettingsViewModelTest` (4) | MockK | הפרדת `isBackingUp` / `isRescanning`, ביטול בורר הייצוא, הצגת כישלון ייצוא |
| `ui/screens/settings/KeywordsViewModelTest` (3) | MockK + Turbine | שיקוף מצב, האצלה לעדכונים אטומיים |
| `ui/screens/statistics/StatisticsViewModelTest` (2) | MockK | אגרגציה, בטיחות אפס-נתונים |
| `data/workers/ExpiryNotificationWorkerTest` (3) | Robolectric + work-testing | gating של העדפות, ID התראה יציב |

עזרים: `testutil/MainDispatcherRule` (מחליף `Dispatchers.Main` ל-`StandardTestDispatcher`).

## בדיקות מכשירניות (`app/src/androidTest/`)

| חבילה | מכסה |
|-------|------|
| `data/db/CouponDaoTest` | CRUD + Flow queries על in-memory Room (במכשיר) |

## הנחיות כתיבה

- כל בדיקה דטרמיניסטית וניתנת להרצה חוזרת; מסד ה-Room הוא in-memory ונסגר ב-`@After`.
- בדיקות DataStore מאפסות מצב ב-`@Before` (Robolectric משתף קובץ בין בדיקות באותה מחלקה).
- אין mock-ים מיותרים — בדיקות ה-DB/Repository משתמשות ב-Room אמיתי; MockK רק לגבולות (SmsReader, prefs, DAOs ב-ViewModels).
