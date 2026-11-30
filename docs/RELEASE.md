# RELEASE.md — הפצת Qponix מחוץ ל-Google Play

הגרסה המלאה (סריקת SMS אוטומטית + WhatsApp) מופצת **מחוץ ל-Google Play**: מדיניות ההרשאות של Play
מתירה `READ_SMS` / `RECEIVE_SMS` רק לאפליקציית ה-SMS הראשית, וניהול קופונים לא נכלל בחריגים.
ערוץ ראשון: **GitHub Releases** (קובץ APK חתום). בהמשך: F-Droid ו-Samsung Galaxy Store.

מצב הבנייה: `compileSdk` 36 (פלטפורמה `android-36.1`), `targetSdk` 36 (Android 16), `minSdk` 26.

---

## 1. מפתח חתימה — פעם אחת בלבד

המפתח מזהה אותך כמפתחת. **אם הוא אובד — אי אפשר יותר לעדכן את האפליקציה אצל משתמשים קיימים**
(הם יצטרכו להסיר ולהתקין מחדש, ולאבד את הנתונים). אם הוא דולף — מישהו אחר יכול להפיץ "עדכון" בשמך.

1. צרי תיקייה **מחוץ לפרויקט**, למשל `D:\Keys`.
2. הריצי (PowerShell) — הכלי ישאל סיסמה ופרטים (שם/ארגון/מדינה — אפשר מינימלי):

   ```powershell
   & "D:\Android\Android Studio\jbr\bin\keytool.exe" -genkeypair -v -keystore D:\Keys\qponix-release.jks -alias qponix -keyalg RSA -keysize 4096 -validity 10000
   ```

3. **גיבוי:** העתיקי את `qponix-release.jks` + הסיסמה לשני מקומות נפרדים (למשל מנהל סיסמאות + כונן חיצוני).
4. בשורש הפרויקט: העתיקי את `keystore.properties.example` ל-`keystore.properties` ומלאי סיסמה ונתיב.
   הקובץ ברשימת `.gitignore` — הוא לא יעלה לגיט.

## 2. בניית APK חתום

```powershell
.\gradlew.bat testDebugUnitTest lint assembleRelease
```

הפלט: `app\build\outputs\apk\release\Qponix-<גרסה>-release.apk`
(בלי `keystore.properties` נוצר `...-release-unsigned.apk`, שלא ניתן להתקנה).

בדיקת החתימה:

```powershell
& "D:\Android\sdk\build-tools\36.1.0\apksigner.bat" verify --print-certs app\build\outputs\apk\release\Qponix-1.0.0-release.apk
```

שמרי את טביעת האצבע (SHA-256) — נדרשת לרישום אצל Google (סעיף 5) ולמשתמשים שרוצים לאמת את הקובץ.

**לפני כל הפצה:** התקנה על מכשיר אמיתי מה-APK החתום (לא debug) — R8 פעיל ב-release, וזה המקום לתפוס
מחלקות שנמחקו בטעות (Room / Hilt / גיבוי JSON).

## 3. פרסום ב-GitHub Releases

1. ב-`app/build.gradle.kts` — העלאת `versionCode` (מספר שלם, תמיד גדל) ו-`versionName`.
2. עדכון `CHANGELOG.md` (העברת `[Unreleased]` לכותרת עם מספר הגרסה והתאריך).
3. בנייה (סעיף 2), commit, ואז:

   ```powershell
   gh release create v1.0.0 app\build\outputs\apk\release\Qponix-1.0.0-release.apk --title "Qponix 1.0.0" --notes-file release-notes.md
   ```

   הפרסום ציבורי (המאגר `DebbWass/Qponix` ציבורי).

## 4. הוראות התקנה למשתמשות (לצרף לדף ה-Release / README)

1. להוריד את קובץ ה-APK מהדף במכשיר.
2. לפתוח אותו → Android יבקש לאשר "התקנה ממקור לא ידוע" לדפדפן / למנהל הקבצים → לאשר.
3. בפתיחה הראשונה — לאשר הרשאת SMS והתראות.
4. עדכונים אוטומטיים: אפשר להוסיף את המאגר לאפליקציה **Obtainium**, שבודקת גרסאות חדשות ב-GitHub.

עדכון עובד רק אם הוא חתום **באותו מפתח** ובעל `versionCode` גבוה יותר.

**חסימת Play Protect (נבדק ב-30/11/2026, Galaxy S22, Android 16):** "הגנה מוגברת מפני הונאות" של Play Protect
חוסמת התקנה מדפדפן, מאפליקציית הודעות או ממנהל קבצים של אפליקציה שמבקשת `READ_SMS` / `RECEIVE_SMS` /
נגישות. ההודעה היא "האפליקציה יכולה לבקש גישה למידע רגיש", ואין בה אפשרות "להתקין בכל זאת". הכלל פעיל ב-185+
מדינות. דרכים לעקוף:
- **מחשב + כבל USB** (ניפוי באגים ב-USB): `adb install --user 0 Qponix-1.0.0-release.apk`. החסימה לא חלה על
  התקנה כזו. בטלפון עם "תיקייה מאובטחת" צריך `--user 0`.
- **כיבוי זמני** של "סריקת אפליקציות" ב-Play Protect, והפעלה מחדש אחרי ההתקנה. זו החלטה של המשתמשת.

לכן הורדה ישירה מ-GitHub לא תעבוד לרוב המשתמשות. גם **Obtainium** לא עוזרת: ב-30/11/2026 Play Protect חסם את
ההתקנה של Obtainium עצמה (היא לא נמצאת ב-Play). הכיוון הבא הוא **Samsung Galaxy Store** (סעיף 6). ההתקנה ממנה
היא התקנה מחנות, לא הורדה מהאינטרנט.

## 5. אימות מפתחים של Android (Android developer verification)

Google מחילה בהדרגה חובה שגם אפליקציות שמותקנות מחוץ ל-Play יגיעו ממפתח מאומת: נאכף מ-30/09/2026
בברזיל, אינדונזיה, סינגפור ותאילנד; הרחבה עולמית מתוכננת ל-2027. ישראל עדיין לא בשלב הראשון.
לפני האכיפה: לרשום את שם החבילה `com.cupons.sms` ואת טביעת האצבע של מפתח החתימה בחשבון המפתח
(Play Console / Android Developer Console) — בלי לפרסם ב-Play. בדקי את המצב העדכני לפני כל גרסה.

## 6. ערוצים נוספים (בהמשך)

- **F-Droid:** קוד פתוח (MIT), בלי ספריות קנייניות ובלי רשת — מתאים. F-Droid בונה מהקוד וחותם במפתח שלה,
  לכן מי שהתקין מ-GitHub לא יוכל להתעדכן מ-F-Droid ולהפך (אלא אם נגדיר reproducible builds).
- **Samsung Galaxy Store:** בדיקה ידנית לפי שיקול דעת סמסונג; אין התחייבות לאישור הרשאות SMS.
- **Google Play (אופציונלי):** רק גרסה מוגבלת בלי הרשאות SMS — עם שם חבילה נפרד (למשל `com.cupons.sms.lite`),
  כי שם החבילה `com.cupons.sms` שמור לגרסה המלאה.
