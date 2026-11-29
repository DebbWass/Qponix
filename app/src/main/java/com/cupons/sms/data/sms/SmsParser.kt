package com.cupons.sms.data.sms

import android.util.Log
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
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
            "otp", "one-time", "one time password", "קוד כניסה", "קוד חד פעמי"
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
            "apply", "shop", "store", "online", "order", "page", "details", "info", "worth:"
        )

        // ─── סכום + מטבע — מאותו token (D15) ───
        // מספר: "1,250" / "1,250.50" (פסיק + 3 ספרות = אלפים), "99.90" / "12,50" (1–2 ספרות = עשרוני)
        private const val NUM = """(\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?|\d+(?:[.,]\d{1,2})?)"""
        private const val NUM_END = """(?![\d]|[.,]\d)"""
        private val MONEY_CURRENCY_BEFORE = Regex(
            """(?<![\p{L}\d])(₪|NIS|USD|EUR|\$|€)\s*$NUM$NUM_END""", RegexOption.IGNORE_CASE
        )
        private val MONEY_CURRENCY_AFTER = Regex(
            // (?<![\p{L}...]) — ספרות שצמודות לאותיות הן חלק מקוד (AMB12345 ₪100), לא סכום
            """(?<![\p{L}\d.,])$NUM\s*(₪|ש["״'’]ח|שח|שקלים|שקל|NIS|USD|EUR|\$|€|דולר|יורו)(?!\p{L})""",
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
        customBlacklist: List<String> = emptyList()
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
        val expiresAt = extractExpiry(body, receivedAt).also { if (it != null) confidence += 0.15f }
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
            confidence               = confidence,
            requiresUserConfirmation = confidence < CONFIDENCE_AUTO_IMPORT
        )
    }

    /**
     * חילוץ תאריך תפוגה בלבד — לשימוש בסריקה מחדש של קופונים קיימים ב-DB.
     * אותו מפענח תאריכים קפדני של [parse].
     * @param receivedAt חותמת זמן קבלת ה-SMS — לחישוב שנה נכונה כשהתאריך חסר שנה.
     */
    fun extractExpiryOnly(body: String, receivedAt: Long = System.currentTimeMillis()): Long? = extractExpiry(body, receivedAt)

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
        else -> "₪"
    }

    private fun extractUrl(body: String): String? = URL_PATTERN.find(body)?.value

    // ─── Helpers: תאריך ───

    private fun extractExpiry(body: String, receivedAt: Long): Long? {
        // 1. הקשר תפוגה מפורש
        for (pattern in EXPIRY_CONTEXT_PATTERNS) {
            for (match in pattern.findAll(body)) {
                parseDate(match.groupValues[1], receivedAt)?.let { return it }
            }
        }
        // 2. fallback: תאריך מלא שאינו תאריך הנפקה/רכישה
        for (match in FULL_DATE_TOKEN.findAll(body)) {
            val before = body.substring((match.range.first - 30).coerceAtLeast(0), match.range.first)
            if (ISSUE_CONTEXT_BEFORE.containsMatchIn(before)) continue
            parseDate(match.groupValues[1], receivedAt)?.let { return it }
        }
        return null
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
    val requiresUserConfirmation: Boolean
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
