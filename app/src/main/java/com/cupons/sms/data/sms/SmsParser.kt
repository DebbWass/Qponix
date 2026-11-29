package com.cupons.sms.data.sms

import android.util.Log
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * SmsParser — מנוע חילוץ נתונים מהודעות SMS.
 *
 * לוגיקת סינון (לפי סדר):
 * 0. חסימה מיידית: מילות שחורה = פרסומת ודאית
 * 1. תנאי הכרחי: מילת מפתח חזקה וספציפית לקופון/גיפטקארד
 * 2. תנאי הכרחי: קוד קופון ממשי בגוף ההודעה
 * 3. חישוב confidence מהמאפיינים הנוספים
 */
@Singleton
class SmsParser @Inject constructor() {

    companion object {
        private const val TAG = "SmsParser"

        const val CONFIDENCE_AUTO_IMPORT = 0.6f
        const val CONFIDENCE_SUGGEST     = 0.4f

        // ─── 0. רשימה שחורה — פרסומות ודאיות ───
        // אם מילה מהרשימה קיימת → חסימה מיידית ללא בדיקה נוספת
        private val PROMO_BLACKLIST = listOf(
            // קריאה לפעולה שיווקית = לא קופון
            "הירשם עכשיו", "הצטרף עכשיו", "הורד את האפליקציה", "הורידו את האפליקציה",
            "להסרה מהרשימה", "להסרה מרשימת", "unsubscribe", "stop to opt", "reply stop",
            "opt out", "להפסקת קבלת",
            // אישורי עסקה (לא קופון)
            "ההזמנה שלך", "הזמנתך", "אישור הזמנה", "חשבונית", "קבלה על",
            "your order", "order confirmation", "invoice",
            // קוד OTP / אימות — לא קופון!
            "קוד אימות", "קוד אחד", "קוד זמני", "קוד סיסמה", "verification code",
            "otp", "one-time", "one time password", "קוד כניסה", "קוד חד פעמי",
            // אנגלית — חשבון / אבטחה / משלוחים (i18n שלב 2)
            "login code", "log-in code", "sign-in code", "sign in code", "security code",
            "2fa code", "two-factor", "password reset", "reset your password",
            "out for delivery", "has been shipped", "tracking number", "your parcel"
        )

        // ─── 1. מילות מפתח חזקות — תנאי הכרחי ───
        // המילים הספציפיות ביותר שמופיעות בהודעות קופון/גיפטקארד ישראליות
        private val STRONG_COUPON_KEYWORDS = listOf(
            // ─ עברית: קופון ─
            "קופון", "קוד קופון", "קוד הקופון", "קוד ההטבה", "קוד הנחה",
            "קוד מתנה", "קוד פרומו",
            // ─ עברית: גיפטקארד ─
            "גיפטקארד", "גיפט קארד", "כרטיס מתנה", "כרטיס גיפט",
            // ─ עברית: כרטיסי תו/מולטיפאס ─
            "מולטיפאס", "תו קניה", "תו קנייה",
            // ─ עברית: ביטויים שמעידים על קוד שניתן לשימוש ─
            "הקוד שלך", "הקוד שלך הוא", "הקוד הוא", "הקוד:", "השתמש בקוד",
            "לממש", "לפדות", "מימוש",
            // ─ אנגלית ─
            "coupon", "gift card", "giftcard", "gift-card",
            "voucher", "promo code", "discount code", "redemption code",
            "your code", "redeem", "use code", "enter code",
            "egift", "e-gift", "store credit",
            // ─ לינקים מיוחדים ─
            "matana4u",
            "buyme", "buyme.co.il", "buy me", "buy-me",
            "dcgift", "dcgift.co.il",
            "gogift", "gogift.co.il"
        )

        // ─── 2. Patterns לחילוץ קוד קופון ───
        // חשוב: הסדר קובע — הספציפיים קודמים.
        // explicitLabel = תווית קוד מפורשת (או לינק ספק מאומת) — ראיה אמינה לקוד גם בלי ספרות (D14).
        // urlBased = הקוד נלקח מתוך URL — רק patterns כאלה רשאים לחלץ קוד מתוך כתובת.
        private val COUPON_CODE_PATTERNS = listOf(

            // Pattern 1: "קוד קופון: ABC123" / "קוד ההטבה: ABC123" / "קוד: ABC123"
            CodePattern(Regex(
                """(?:קוד\s*(?:קופון|הקופון|ההטבה|הנחה|מתנה|פרומו|:))\s*[:\-]?\s*([A-Z0-9][A-Z0-9\-]{3,24})""",
                RegexOption.IGNORE_CASE
            ), explicitLabel = true),

            // Pattern 2: "הקוד שלך: ABC123" / "הקוד הוא ABC123"
            CodePattern(Regex(
                """(?:הקוד\s*(?:שלך|הוא|למימוש)?)\s*[:\-]?\s*([A-Z0-9][A-Z0-9\-]{3,24})""",
                RegexOption.IGNORE_CASE
            ), explicitLabel = true),

            // Pattern 3: "השתמש בקוד ABC123" / "use code ABC123"
            CodePattern(Regex(
                """(?:השתמש\s+בקוד|use\s+code|enter\s+code|apply\s+code)\s+([A-Z0-9][A-Z0-9\-]{3,24})""",
                RegexOption.IGNORE_CASE
            ), explicitLabel = true),

            // Pattern 4: "coupon: ABC123" / "code: ABC123"
            CodePattern(Regex(
                """(?:coupon|code|promo|voucher|giftcode)\s*[:\-]\s*([A-Z0-9][A-Z0-9\-]{3,24})""",
                RegexOption.IGNORE_CASE
            ), explicitLabel = true),

            // Pattern 4b: "your promo code is ABC123" / "discount code is: SAVE20" (i18n שלב 2)
            CodePattern(Regex(
                """(?:code|coupon|voucher)\s+is\s*[:\-]?\s*["'«“]?([A-Z0-9][A-Z0-9\-]{3,24})""",
                RegexOption.IGNORE_CASE
            ), explicitLabel = true),

            // Pattern 4d: "use promo code SUMMER20" / "your gift card code SECOND77" — סוג קוד + "code" + קוד
            CodePattern(Regex(
                """(?:promo|coupon|discount|gift\s*card|voucher|redemption|offer)\s+code\s*[:\-]?\s*["'«“]?([A-Z0-9][A-Z0-9\-]{3,24})""",
                RegexOption.IGNORE_CASE
            ), explicitLabel = true),

            // Pattern 4c: "Your eGift from Fashion Hub: GIFT7788" — חלש (הקוד צריך ספרה כדי להיות אמין)
            CodePattern(Regex(
                """e-?gift(?:\s*card)?\b[^:\n]{0,40}?[:\-]\s*(?!https?://)([A-Z0-9][A-Z0-9\-]{3,24})""",
                RegexOption.IGNORE_CASE
            ), explicitLabel = false),

            // Pattern 5a: "קופון: ABC123" / "גיפטקארד: ABC123" / "גיפטקארד שלך: ABC123"
            // [^\s:]+ — כל תו שאינו רווח/נקודתיים (כולל אותיות עברית; \w לא מתאים לעברית ב-JVM)
            CodePattern(Regex(
                """(?:קופון|גיפטקארד|גיפט\s*קארד|כרטיס\s*מתנה)\s*(?:[^\s:]+\s*)?[:\-]\s*(?!https?://)([A-Z0-9][A-Z0-9\-]{3,24})""",
                RegexOption.IGNORE_CASE
            ), explicitLabel = true),

            // Pattern 5b: "קוד קופון שלך: ABC123" — מילת מפתח + מילה אמצעית אופציונלית (עברית)
            CodePattern(Regex(
                """(?:קוד\s*(?:קופון|הקופון|ההטבה|הנחה|מתנה|פרומו))\s*(?:[^\s:]+\s*)?[:\-]\s*(?!https?://)([A-Z0-9][A-Z0-9\-]{3,24})""",
                RegexOption.IGNORE_CASE
            ), explicitLabel = true),

            // Pattern 5c: קוד בתוך גרשיים מיד אחרי מילת מפתח — "הקופון שלך הוא "ABC123""
            CodePattern(Regex(
                """(?:קופון|coupon|code|קוד)\s*[:\-]?\s*["«»„"'`]([A-Z0-9][A-Z0-9\-]{3,24})["»"'`]""",
                RegexOption.IGNORE_CASE
            ), explicitLabel = true),

            // Pattern 6: "#ABC123" — חלש (אין תווית קוד)
            CodePattern(Regex("""#([A-Z][A-Z0-9]{3,19})\b"""), explicitLabel = false),

            // Pattern 7: "gift card ABC123" — חלש (אין תווית קוד; "gift card worth" נפסל ע"י stopwords)
            CodePattern(Regex(
                """(?:gift\s*card|giftcard|voucher)\s*[:\-]?\s*([A-Z0-9][A-Z0-9\-]{3,24})""",
                RegexOption.IGNORE_CASE
            ), explicitLabel = false),

            // Pattern 7b: "גיפט קארד ABC123" / "קופון ABC123" — חלש (ללא מפריד)
            CodePattern(Regex(
                """(?:גיפט\s*קארד|גיפטקארד|כרטיס\s*מתנה|קופון)\s+([A-Z0-9][A-Z0-9\-]{3,24})""",
                RegexOption.IGNORE_CASE
            ), explicitLabel = false),

            // Pattern 8: קוד מתוך URL של matana4u — https://matana4u.co.il/redeem/ABC123
            CodePattern(Regex(
                """matana4u\.[a-z.]+/(?:[^/\s]+/)*([A-Z0-9][A-Z0-9\-]{3,24})""",
                RegexOption.IGNORE_CASE
            ), explicitLabel = true, urlBased = true),

            // Pattern 8b: קוד מתוך URL של buyme — https://buyme.co.il/link/ABC123
            CodePattern(Regex(
                """buyme\.co\.il/(?:[^/\s]+/)*([A-Z0-9][A-Z0-9\-]{3,24})""",
                RegexOption.IGNORE_CASE
            ), explicitLabel = true, urlBased = true),

            // Pattern 8c: קוד מתוך URL של dcgift — https://dcgift.co.il/redeem/ABC123
            CodePattern(Regex(
                """dcgift\.co\.il/(?:[^/\s]+/)*([A-Z0-9][A-Z0-9\-]{3,24})""",
                RegexOption.IGNORE_CASE
            ), explicitLabel = true, urlBased = true),

            // Pattern 8d: קוד מתוך URL של gogift — https://giftcard.gogift.co.il/redeem/GIFT7788
            // ה-lookahead דורש לפחות ספרה אחת, כדי לא לתפוס מילים בנתיב כמו "redeem".
            CodePattern(Regex(
                """gogift\.co\.il/(?:[^/\s?#]+/)*(?=[A-Za-z0-9\-]*[0-9])([A-Z0-9][A-Z0-9\-]{3,24})""",
                RegexOption.IGNORE_CASE
            ), explicitLabel = true, urlBased = true),

            // Pattern 9: קוד כפרמטר URL — ?code=ABC123 / &coupon=ABC123
            CodePattern(Regex(
                """[?&](?:code|coupon|voucher|gift)=([A-Z0-9][A-Z0-9\-]{3,24})""",
                RegexOption.IGNORE_CASE
            ), explicitLabel = true, urlBased = true),
        )

        /** מילים רגילות / תחיליות URL שלעולם אינן קוד (השוואה ללא רישיות) */
        private val CODE_STOPWORDS = setOf(
            "http", "https", "www", "ftp", "worth", "value", "valid", "until", "your", "code",
            "codes", "coupon", "gift", "card", "giftcard", "voucher", "promo", "link", "here",
            "click", "redeem", "this", "that", "with", "from", "only", "free", "more", "today",
            "expires", "expiry", "balance", "amount", "total", "the", "and", "for", "use", "enter",
            "apply", "shop", "store", "online", "order", "page", "details", "info", "worth:",
            // אחרי "code is …" (i18n שלב 2)
            "ready", "active", "available", "below", "attached", "inside", "sent", "expired",
            "waiting", "pending", "included", "unique", "personal", "now", "being", "still"
        )

        // ─── סכום + מטבע — מאותו token (D15) ───
        // מספר: "1,250" / "1,250.50" (פסיק + 3 ספרות = אלפים), "99.90" / "12,50" (1–2 ספרות = עשרוני)
        private const val NUM = """(\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?|\d+(?:[.,]\d{1,2})?)"""
        private const val NUM_END = """(?![\d]|[.,]\d)"""
        private val MONEY_CURRENCY_BEFORE = Regex(
            """(?<![\p{L}\d])(₪|NIS|USD|EUR|GBP|\$|€|£)\s*$NUM$NUM_END""", RegexOption.IGNORE_CASE
        )
        private val MONEY_CURRENCY_AFTER = Regex(
            // (?<![\p{L}...]) — ספרות שצמודות לאותיות הן חלק מקוד (AMB12345 ₪100), לא סכום
            """(?<![\p{L}\d.,])$NUM\s*(₪|ש["״'’]ח|שח|שקלים|שקל|NIS|USD|EUR|GBP|\$|€|£|דולר|יורו)(?!\p{L})""",
            RegexOption.IGNORE_CASE
        )
        /** סכום בלי סימן מטבע — רק אחרי מילת ערך מפורשת (ברירת מחדל ₪) */
        private val MONEY_CONTEXT_ONLY = Regex(
            """(?:בשווי|שווי|ערך|worth|value)\s*[:\-]?\s*$NUM$NUM_END""", RegexOption.IGNORE_CASE
        )
        /** הקשר ערך מיד לפני הסכום: "בשווי ₪50", "worth $25", "יתרה: 80 ₪" */
        private val VALUE_CONTEXT_BEFORE = Regex(
            """(?:בשווי|שווי|ערך|יתרה|יתרת|worth|value|balance)\s*[:\-]?\s*(?:של\s*)?$""",
            RegexOption.IGNORE_CASE
        )

        // ─── תאריכים ───
        // token מלא: ISO (2026-12-31) או DD/MM[/YY|YYYY] עם / . -
        private const val DATE = """(\d{4}-\d{1,2}-\d{1,2}|\d{1,2}[/.\-]\d{1,2}(?:[/.\-](?:\d{4}|\d{2}))?)"""
        private const val DATE_END = """(?![\d]|[/.\-]\d)"""

        // patterns עם הקשר תפוגה מפורש — קודמים לכל fallback
        private val EXPIRY_CONTEXT_PATTERNS = listOf(
            // "תוקף עד" / "בתוקף עד" / "valid until" / "expires" / "expiry date" + תאריך
            Regex(
                """(?:תוקף\s+עד|בתוקף\s+עד|valid\s+(?:until|till|through|thru)|expires?(?:\s+on)?|expiry(?:\s+date)?|עד\s+תאריך)\s*[:\-]?\s*$DATE$DATE_END""",
                RegexOption.IGNORE_CASE
            ),
            // "עד ה-4.4.26", "עד ה- 9.4", "עד ה 4/4"
            Regex("""עד\s+ה['־\-\s]*$DATE$DATE_END"""),
            // "בתוקף 24.2.26"
            Regex("""(?:בתוקף|תוקף)\s+$DATE$DATE_END""", RegexOption.IGNORE_CASE),
            // "עד 11.4", "עד 31/12/2025"
            Regex("""(?<!\p{L})עד\s+$DATE$DATE_END"""),
            // "until" / "by" / "before" + date
            Regex("""(?:until|till|by|before)\s+$DATE$DATE_END""", RegexOption.IGNORE_CASE),
        )

        /** fallback: תאריך מלא (עם שנה) בלי הקשר — רק אם לא קודם לו הקשר הנפקה/רכישה */
        private val FULL_DATE_TOKEN = Regex(
            """(?<![\d/.\-])(\d{4}-\d{1,2}-\d{1,2}|\d{1,2}[/.\-]\d{1,2}[/.\-](?:\d{4}|\d{2}))$DATE_END"""
        )
        private val ISSUE_CONTEXT_BEFORE = Regex(
            """(?:issued|issue\s+date|purchased|purchase\s+date|sent|ordered|dated|from|הונפק|הנפקה|נשלח|נרכש|נקנה|רכישה|מתאריך|החל\s+מ)[^\d]{0,15}$""",
            RegexOption.IGNORE_CASE
        )
        private val ISO_DATE = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})$""")

        // ─── i18n שלב 2: תאריכים באנגלית ───
        private const val MONTH_NAME =
            """jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?"""
        /** "Dec 31, 2026" / "December 31st 2026" / "Dec 31" */
        private val TEXT_DATE_MONTH_FIRST = Regex(
            """\b($MONTH_NAME)\.?\s+(\d{1,2})(?:st|nd|rd|th)?\b(?:,?\s+(\d{4})\b)?""", RegexOption.IGNORE_CASE
        )
        /** "31 Dec 2026" / "5th of November, 2026" / "20 Aug" / "31-Dec-2026" */
        private val TEXT_DATE_DAY_FIRST = Regex(
            """\b(\d{1,2})(?:st|nd|rd|th)?(?:\s+of\s+|\s+|-)($MONTH_NAME)\.?\b(?:,?[\s\-]+(\d{4})\b)?""", RegexOption.IGNORE_CASE
        )
        /** תאריך במילים בלי שנה מתקבל רק מיד אחרי הקשר תפוגה */
        private val TEXT_DATE_EXPIRY_CONTEXT = Regex(
            """(?:until|till|thru|through|by|before|expires?|expiry|exp|valid|ends?)\W{0,3}(?:on\s+|date\s*[:\-]?\s*)?$""",
            RegexOption.IGNORE_CASE
        )
        /** טלפון צפון-אמריקאי (+1 ועשר ספרות) — כלל 7 */
        private val NANP_SENDER = Regex("""^\+1\d{10}$""")
        private val HEBREW_LETTER = Regex("""[\u05D0-\u05EA]""")
        /** תפוגה סבירה: לא לפני הקבלה (מעבר לחלון חסד) ולא יותר מ-6 שנים אחריה — כלל 6 */
        private const val PLAUSIBLE_YEARS = 6L

        private val URL_PATTERN = Regex("""https?://[^\s<>"]+""")

        // סף אורך מינימלי לשם דומיין שייחשב שם עסק
        private const val MIN_DOMAIN_NAME_LENGTH = 4

        // חלון חסד לגלגול שנה בתאריכי DD.MM — יום אחד (מונע גלגול שגוי
        // כשהתפוגה זהה כמעט לתאריך הקבלה)
        private const val ROLLOVER_GRACE_MS = 24L * 60 * 60 * 1000

        // דומיינים של ספקי גיפטקארד ודאיים — מקבלים boost ביטחון (auto-import)
        private val CERTAIN_COUPON_DOMAINS = listOf("matana4u", "gogift.co.il")

        /** תקרת ביטחון כשחסרה ראיה אמינה — תמיד < CONFIDENCE_AUTO_IMPORT → ממתין לאישור */
        private const val REVIEW_CAP = CONFIDENCE_AUTO_IMPORT - 0.01f
    }

    // ─── פונקציה ראשית ───

    fun parse(
        body: String,
        sender: String,
        receivedAt: Long,
        customKeywords: List<String> = emptyList(),
        customBlacklist: List<String> = emptyList(),
        hints: DateHints = DateHints()
    ): ParsedSmsData? {
        // פרטיות: הלוגים מכילים קודי תוצאה ומספרים בלבד — לעולם לא טקסט הודעה,
        // שולח, מילת מפתח או קוד מימוש (גם ב-debug).

        val bodyLower = body.lowercase()

        // שלב 0: חסימת פרסומות/OTP ברורות (כולל רשימה שחורה מותאמת אישית)
        val blacklist = if (customBlacklist.isEmpty()) PROMO_BLACKLIST
                        else PROMO_BLACKLIST + customBlacklist
        if (blacklist.any { kw -> kw.isNotBlank() && bodyLower.contains(kw.lowercase()) }) {
            Log.d(TAG, "parse: skip=blacklisted")
            return null
        }

        // שלב 1: מילת מפתח חזקה — חובה (כולל מילות מפתח מותאמות)
        val allKeywords = if (customKeywords.isEmpty()) STRONG_COUPON_KEYWORDS
                         else STRONG_COUPON_KEYWORDS + customKeywords.map { it.lowercase() }
        val hasStrongKeyword = allKeywords.any { kw -> bodyLower.contains(kw.lowercase()) }
        if (!hasStrongKeyword) {
            Log.d(TAG, "parse: skip=no_keyword")
            return null
        }

        // שלב 2: קוד קופון ממשי — חובה (אותיות מקוריות נשמרות — D13)
        val code = extractCouponCode(body) ?: run {
            Log.d(TAG, "parse: skip=no_code")
            return null
        }

        // שלב 3: חישוב confidence
        var confidence = 0.5f
        val money     = extractMoney(body).also { if (it != null) confidence += 0.25f }
        val expiry    = resolveExpiry(body, sender, receivedAt, hints)
        val expiresAt = expiry.expiresAt.also { if (it != null) confidence += 0.15f }
        val url       = extractUrl(body).also {
            if (it != null) {
                confidence += 0.10f
                // לינקים של ספקי גיפטקארד ידועים הם קופונים ודאיים — boost נוסף
                if (CERTAIN_COUPON_DOMAINS.any { d -> it.contains(d, ignoreCase = true) }) {
                    confidence += 0.20f
                }
            }
        }

        // הצמדה לטווח [0,1] — ה-boost עלול לחרוג מ-1.0
        confidence = confidence.coerceIn(0f, 1f)

        // ראיה אמינה לייבוא אוטומטי: קוד אמין (D14) וסכום חד-משמעי (D15).
        // סכום / URL לא "מרימים" מעל הסף קוד חלש — במקרה כזה ממתין לאישור.
        val needsReview = !code.credible || money?.ambiguous == true
        if (needsReview) confidence = minOf(confidence, REVIEW_CAP)

        Log.d(
            TAG,
            "parse: ok confidence=$confidence hasAmount=${money != null} " +
                "hasExpiry=${expiresAt != null} hasUrl=${url != null} review=$needsReview"
        )

        return ParsedSmsData(
            couponCode               = code.value,
            originalAmount           = money?.amount,
            currency                 = money?.currency ?: "₪",
            merchantName             = extractMerchant(body, sender, url),
            websiteUrl               = url,
            expiresAt                = expiresAt,
            expiryAmbiguous          = expiry.ambiguous,
            confidence               = confidence,
            requiresUserConfirmation = confidence < CONFIDENCE_AUTO_IMPORT
        )
    }

    /**
     * חילוץ תאריך תפוגה בלבד — לשימוש בסריקה מחדש של קופונים קיימים ב-DB.
     * אותו מפענח תאריכים קפדני של [parse].
     * @param receivedAt חותמת זמן קבלת ה-SMS — לחישוב שנה נכונה כשהתאריך חסר שנה.
     */
    fun extractExpiryOnly(
        body: String,
        receivedAt: Long = System.currentTimeMillis(),
        sender: String = "",
        hints: DateHints = DateHints()
    ): Long? = resolveExpiry(body, sender, receivedAt, hints).expiresAt

    // ─── Helpers: קוד ───

    private fun extractCouponCode(body: String): CodeCandidate? {
        val urlRanges = URL_PATTERN.findAll(body).map { it.range }.toList()
        for (pattern in COUPON_CODE_PATTERNS) {
            for (match in pattern.regex.findAll(body)) {
                val group = match.groups[1] ?: continue
                val code = group.value.trim()
                if (code.length < 4) continue
                // "https" / "www" — תחילית כתובת, לא קוד
                if (body.startsWith("://", group.range.last + 1)) continue
                if (code.lowercase() in CODE_STOPWORDS) continue
                // קוד מתוך URL — רק מ-pattern של ספק / פרמטר מאומת
                if (!pattern.urlBased && urlRanges.any { group.range.first in it }) continue
                val credible = pattern.explicitLabel || code.any { it.isDigit() }
                return CodeCandidate(code, credible)
            }
        }
        return null
    }

    // ─── Helpers: סכום + מטבע ───

    private fun extractMoney(body: String): MoneyResult? {
        val byNumberStart = LinkedHashMap<Int, MoneyMention>()
        fun add(numberStart: Int, rawNumber: String, rawCurrency: String?, mentionStart: Int) {
            val amount = parseNumber(rawNumber) ?: return
            if (amount <= 0 || amount >= 100_000) return
            val currency = rawCurrency?.let { currencyOf(it) }
            val existing = byNumberStart[numberStart]
            // אותו מספר עם סימן מטבע עדיף על זיהוי לפי הקשר בלבד
            if (existing != null && (existing.currency != null || currency == null)) return
            val contextual = VALUE_CONTEXT_BEFORE.containsMatchIn(
                body.substring((mentionStart - 20).coerceAtLeast(0), mentionStart)
            )
            byNumberStart[numberStart] = MoneyMention(amount, currency, numberStart, contextual)
        }
        MONEY_CURRENCY_BEFORE.findAll(body).forEach { m ->
            add(m.groups[2]!!.range.first, m.groupValues[2], m.groupValues[1], m.range.first)
        }
        MONEY_CURRENCY_AFTER.findAll(body).forEach { m ->
            add(m.groups[1]!!.range.first, m.groupValues[1], m.groupValues[2], m.range.first)
        }
        MONEY_CONTEXT_ONLY.findAll(body).forEach { m ->
            val g = m.groups[1]!!
            add(g.range.first, g.value, null, g.range.first)
        }

        val mentions = byNumberStart.values.sortedBy { it.start }
        if (mentions.isEmpty()) return null
        val contextual = mentions.filter { it.contextual }
        val chosen = contextual.firstOrNull() ?: mentions.first()
        fun distinct(list: List<MoneyMention>) = list.map { it.amount to (it.currency ?: "₪") }.distinct().size
        val ambiguous = if (contextual.isNotEmpty()) distinct(contextual) > 1 else distinct(mentions) > 1
        return MoneyResult(chosen.amount, chosen.currency ?: "₪", ambiguous)
    }

    /** "1,250" → 1250; "1,250.50" → 1250.5; "12,50" → 12.5; "99.90" → 99.9 */
    private fun parseNumber(raw: String): Double? {
        val normalized = if (Regex("""^\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?$""").matches(raw)) {
            raw.replace(",", "")
        } else {
            raw.replace(',', '.')
        }
        return normalized.toDoubleOrNull()
    }

    private fun currencyOf(token: String): String = when (token.uppercase()) {
        "$", "USD", "דולר" -> "$"
        "€", "EUR", "יורו" -> "€"
        "£", "GBP" -> "£"
        else -> "₪"
    }

    private fun extractUrl(body: String): String? = URL_PATTERN.find(body)?.value

    // ─── Helpers: תאריך ───

    /**
     * חילוץ תאריך התפוגה (i18n שלב 2 — סולם ההחלטה ב-docs/I18N_ASSESSMENT.md §3.3).
     *
     * סדר הבחירה של ה-token לא השתנה: קודם הקשר תפוגה מפורש, ואז תאריך מלא שאינו תאריך הנפקה.
     * תאריכים במילים ("Dec 31, 2026") מומרים קודם ל-ISO ולכן חד-משמעיים.
     * לכל token מספרי A/B: אם רק קריאה אחת תקינה — היא נבחרת; אם שתיהן תקינות, הכללים לפי הסדר:
     * 3) תאריך אחר בהודעה שהוכרע · 4) יש עברית → יום/חודש · 5) סדר שנלמד לשולח ·
     * 6) רק קריאה אחת סבירה כתפוגה · 7) שולח +1 → חודש/יום · 8) ברירת המחדל (הגדרה), מסומן דו-משמעי.
     */
    fun resolveExpiry(
        body: String,
        sender: String,
        receivedAt: Long,
        hints: DateHints = DateHints()
    ): ExpiryResolution {
        val text = normalizeTextualDates(body, receivedAt)
        val ctx = LadderContext(
            messageOrder = decidedOrderInMessage(text),
            hebrew       = HEBREW_LETTER.containsMatchIn(body),
            senderOrder  = hints.senderOrders[sender],
            nanpSender   = NANP_SENDER.matches(sender.trim()),
            fallback     = hints.englishDefault
        )
        // 1. הקשר תפוגה מפורש
        for (pattern in EXPIRY_CONTEXT_PATTERNS) {
            for (match in pattern.findAll(text)) {
                resolveToken(match.groupValues[1], receivedAt, ctx)?.let { return it }
            }
        }
        // 2. fallback: תאריך מלא שאינו תאריך הנפקה/רכישה
        for (match in FULL_DATE_TOKEN.findAll(text)) {
            val before = text.substring((match.range.first - 30).coerceAtLeast(0), match.range.first)
            if (ISSUE_CONTEXT_BEFORE.containsMatchIn(before)) continue
            resolveToken(match.groupValues[1], receivedAt, ctx)?.let { return it }
        }
        return ExpiryResolution.NONE
    }

    private class LadderContext(
        val messageOrder: DateOrder?,
        val hebrew: Boolean,
        val senderOrder: DateOrder?,
        val nanpSender: Boolean,
        val fallback: DateOrder
    )

    /** token אחד → תוצאה, או null אם אף קריאה אינה תאריך תקין */
    private fun resolveToken(token: String, receivedAt: Long, ctx: LadderContext): ExpiryResolution? {
        val t = token.trim()
        if (ISO_DATE.matches(t)) return parseDate(t, receivedAt)?.let { ExpiryResolution(it) }
        val parts = t.split(Regex("[/.\\-]"))
        if (parts.size !in 2..3) return null
        val a = parts[0].toInt()
        val b = parts[1].toInt()
        val yearPart = parts.getOrNull(2)
        fun reading(order: DateOrder): Long? {
            val (day, month) = if (order == DateOrder.DMY) a to b else b to a
            return parseDate(listOfNotNull("$day", "$month", yearPart).joinToString("/"), receivedAt)
        }
        val dmy = reading(DateOrder.DMY)
        val mdy = if (a == b) dmy else reading(DateOrder.MDY)
        if (dmy == null && mdy == null) return null
        if (mdy == null || a == b) return ExpiryResolution(dmy)          // כמו קודם
        if (dmy == null) return ExpiryResolution(mdy)                     // כלל 2: רק חודש/יום תקין

        fun decided(order: DateOrder) = ExpiryResolution(if (order == DateOrder.DMY) dmy else mdy)
        ctx.messageOrder?.let { return decided(it) }                      // כלל 3
        if (ctx.hebrew) return decided(DateOrder.DMY)                     // כלל 4
        ctx.senderOrder?.let { return decided(it) }                       // כלל 5
        plausibleOrder(a, b, yearPart, receivedAt)?.let { return decided(it) } // כלל 6
        if (ctx.nanpSender) return decided(DateOrder.MDY)                 // כלל 7
        val chosen = ctx.fallback                                         // כלל 8
        return ExpiryResolution(
            expiresAt        = if (chosen == DateOrder.DMY) dmy else mdy,
            ambiguous        = true,
            alternative      = if (chosen == DateOrder.DMY) mdy else dmy,
            alternativeOrder = chosen.other
        )
    }

    /**
     * כלל 6: רק אחת הקריאות היא תפוגה סבירה (לא לפני הקבלה, לא יותר מ-6 שנים אחריה).
     * בלי שנה — בודקים את שתי הקריאות בשנת הקבלה (לפני גלגול לשנה הבאה).
     */
    private fun plausibleOrder(a: Int, b: Int, yearPart: String?, receivedAt: Long): DateOrder? {
        val zone = ZoneId.systemDefault()
        val year = yearPart?.toInt()?.let { if (it < 100) 2000 + it else it }
            ?: Instant.ofEpochMilli(receivedAt).atZone(zone).year
        val latest = Instant.ofEpochMilli(receivedAt).atZone(zone).plusYears(PLAUSIBLE_YEARS).toInstant().toEpochMilli()
        fun plausible(day: Int, month: Int): Boolean {
            val millis = safeDate(year, month, day)?.let { endOfDay(it, zone) } ?: return false
            return millis >= receivedAt - ROLLOVER_GRACE_MS && millis <= latest
        }
        val dmyOk = plausible(a, b)
        val mdyOk = plausible(b, a)
        return when {
            dmyOk && !mdyOk -> DateOrder.DMY
            mdyOk && !dmyOk -> DateOrder.MDY
            else -> null
        }
    }

    /** כלל 3: סדר שהוכרע ע"י token אחר בהודעה (יום > 12 באחד המקומות); סתירה → null */
    private fun decidedOrderInMessage(text: String): DateOrder? {
        var dmy = false
        var mdy = false
        for (m in Regex("""(?<![\d/.\-])$DATE$DATE_END""").findAll(text)) {
            val t = m.groupValues[1]
            if (ISO_DATE.matches(t)) continue
            val p = t.split(Regex("[/.\\-]"))
            val a = p[0].toIntOrNull() ?: continue
            val b = p.getOrNull(1)?.toIntOrNull() ?: continue
            if (a > 12 && b in 1..12) dmy = true
            if (b > 12 && a in 1..12) mdy = true
        }
        return when {
            dmy && !mdy -> DateOrder.DMY
            mdy && !dmy -> DateOrder.MDY
            else -> null
        }
    }

    /**
     * תאריכים באנגלית במילים → ISO (חד-משמעי). בלי שנה: המופע הבא, ורק אחרי הקשר תפוגה
     * (כמו תאריך מספרי בלי שנה — לא נלקח כ-fallback בלי הקשר). תאריך לא תקין נשאר כמו שהוא.
     */
    private fun normalizeTextualDates(body: String, receivedAt: Long): String {
        if (!body.any { it.isLetter() && it.code < 128 }) return body
        fun toIso(day: Int, monthName: String, yearText: String?, start: Int, text: String): String? {
            val month = monthNumber(monthName) ?: return null
            if (yearText != null) {
                val year = yearText.toInt()
                if (year !in 2000..2099 || safeDate(year, month, day) == null) return null
                return "%04d-%02d-%02d".format(Locale.ROOT, year, month, day)
            }
            val before = text.substring((start - 30).coerceAtLeast(0), start)
            if (!TEXT_DATE_EXPIRY_CONTEXT.containsMatchIn(before)) return null
            val millis = parseDate("$day/$month", receivedAt) ?: return null
            val d = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
            return "%04d-%02d-%02d".format(Locale.ROOT, d.year, d.monthValue, d.dayOfMonth)
        }
        var text = TEXT_DATE_MONTH_FIRST.replace(body) { m ->
            toIso(m.groupValues[2].toInt(), m.groupValues[1], m.groupValues[3].ifEmpty { null }, m.range.first, body)
                ?: m.value
        }
        val afterFirst = text
        text = TEXT_DATE_DAY_FIRST.replace(afterFirst) { m ->
            toIso(m.groupValues[1].toInt(), m.groupValues[2], m.groupValues[3].ifEmpty { null }, m.range.first, afterFirst)
                ?: m.value
        }
        return text
    }

    private fun monthNumber(name: String): Int? = when (name.lowercase().take(3)) {
        "jan" -> 1; "feb" -> 2; "mar" -> 3; "apr" -> 4; "may" -> 5; "jun" -> 6
        "jul" -> 7; "aug" -> 8; "sep" -> 9; "oct" -> 10; "nov" -> 11; "dec" -> 12
        else -> null
    }

    /**
     * פרסור token לתאריך בסוף היום (23:59:59.999, אזור זמן מקומי) עם אימות לוח-שנה קפדני
     * (31/04 או 29/02 בשנה לא מעוברת → null, לא "גלגול" ליום אחר).
     *
     * כללים: ISO YYYY-MM-DD; DD/MM/YYYY; DD/MM/YY → 20YY; שנה מחוץ ל-2000–2099 → null.
     * DD/MM בלי שנה → המופע הבא של התאריך: שנת הקבלה, ואם עבר (מעבר לחלון חסד של 24h)
     * או אינו קיים באותה שנה → השנה הבאה.
     */
    private fun parseDate(token: String, receivedAt: Long): Long? {
        val zone = ZoneId.systemDefault()
        val iso = ISO_DATE.matchEntire(token.trim())
        val (day, month, year) = if (iso != null) {
            Triple(iso.groupValues[3].toInt(), iso.groupValues[2].toInt(), iso.groupValues[1].toInt())
        } else {
            val parts = token.trim().split(Regex("[/.\\-]"))
            when (parts.size) {
                2 -> Triple(parts[0].toInt(), parts[1].toInt(), null)
                3 -> Triple(parts[0].toInt(), parts[1].toInt(), parts[2].toInt().let { if (it < 100) 2000 + it else it })
                else -> return null
            }
        }

        if (year != null) {
            if (year !in 2000..2099) return null
            return safeDate(year, month, day)?.let { endOfDay(it, zone) }
        }

        val receivedYear = Instant.ofEpochMilli(receivedAt).atZone(zone).year
        for (candidateYear in receivedYear..receivedYear + 1) {
            val date = safeDate(candidateYear, month, day) ?: continue
            val millis = endOfDay(date, zone)
            if (millis >= receivedAt - ROLLOVER_GRACE_MS) return millis
        }
        return null
    }

    private fun safeDate(year: Int, month: Int, day: Int): LocalDate? = try {
        LocalDate.of(year, month, day)
    } catch (e: DateTimeException) {
        null
    }

    private fun endOfDay(date: LocalDate, zone: ZoneId): Long =
        date.atTime(LocalTime.of(23, 59, 59, 999_000_000)).atZone(zone).toInstant().toEpochMilli()

    // ─── Helpers: שם עסק ───

    /**
     * שם בית העסק — לפי סדר עדיפויות:
     * 1. שם השולח (אם אינו מספר טלפון)
     * 2. דומיין ה-URL — רק אם ארוך ומשמעותי (לא shortcode כמו "lk5")
     */
    private fun extractMerchant(body: String, sender: String, url: String?): String? {
        // עדיפות 1: שם השולח — אם אינו מספר טלפון גולמי
        val isPhoneNumber = sender.matches(Regex("""^\+?[\d\s\-().]+$"""))
        if (!isPhoneNumber) return sender.trim()

        // עדיפות 2: דומיין URL — רק אם ארוך מספיק לשם עסק
        if (url != null) {
            val domain = extractMeaningfulDomain(url)
            if (domain != null) return domain
        }
        return null
    }

    /**
     * חילוץ שם דומיין — מחזיר null אם הדומיין קצר מדי (shortcode/URL מקוצר).
     * למשל: "lk5.co.il" → null (קצר מדי), "papajohns.co.il" → "Papajohns"
     */
    private fun extractMeaningfulDomain(url: String): String? = try {
        val host = java.net.URL(url).host.removePrefix("www.")
        val mainPart = host.split(".").firstOrNull() ?: return null
        // מסנן שמות קצרים — URL מקוצרים, shortcodes
        if (mainPart.length < MIN_DOMAIN_NAME_LENGTH) null
        else mainPart.replaceFirstChar { it.uppercase() }
    } catch (e: Exception) { null }
}

data class ParsedSmsData(
    val couponCode: String,
    val originalAmount: Double?,
    val currency: String,
    val merchantName: String?,
    val websiteUrl: String?,
    val expiresAt: Long?,
    val confidence: Float,
    val requiresUserConfirmation: Boolean,
    /** תאריך מספרי שאפשר לקרוא גם כחודש/יום ואף כלל לא הכריע (I5) — רק לידיעה; לא משפיע על confidence */
    val expiryAmbiguous: Boolean = false
)

/** pattern לחילוץ קוד + סוג הראיה שהוא מספק */
private class CodePattern(
    val regex: Regex,
    val explicitLabel: Boolean,
    val urlBased: Boolean = false
)

/** @param credible יש ראיה אמינה לקוד (ספרה, או תווית מפורשת / לינק ספק) — D14 */
private data class CodeCandidate(val value: String, val credible: Boolean)

private data class MoneyMention(val amount: Double, val currency: String?, val start: Int, val contextual: Boolean)

/** @param ambiguous כמה סכומים שונים ללא הקשר ערך מכריע → ממתין לאישור (D15) */
private data class MoneyResult(val amount: Double, val currency: String, val ambiguous: Boolean)
