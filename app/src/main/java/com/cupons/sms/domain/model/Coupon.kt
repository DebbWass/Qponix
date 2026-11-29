package com.cupons.sms.domain.model

/**
 * מודל ה-Domain של קופון/גיפטקארד.
 *
 * מייצג קופון שחולץ מ-SMS או נוסף ידנית.
 * שכבת ה-Domain אינה תלויה ב-Room או ב-Android API.
 */
data class Coupon(
    val id: Long = 0,

    /** ID ייחודי מ-ContentProvider של SMS. null אם נוסף ידנית. */
    val smsId: String? = null,

    /** שם השולח או מספר הטלפון */
    val sender: String,

    /** גוף ה-SMS המקורי המלא */
    val rawSmsBody: String? = null,

    /** קוד הקופון עצמו */
    val couponCode: String,

    /** הסכום המקורי של הגיפטקארד (null אם לא זוהה) */
    val originalAmount: Double? = null,

    /** יתרה נוכחית — מתעדכנת אחרי כל שימוש חלקי */
    val remainingBalance: Double? = null,

    /** מטבע: ₪, $, € וכו' */
    val currency: String = "₪",

    /** שם בית העסק (מחולץ מהטקסט או מה-URL) */
    val merchantName: String? = null,

    /** קישור לאתר המימוש */
    val websiteUrl: String? = null,

    /** מתי התקבל הקופון (Unix timestamp ms) */
    val receivedAt: Long,

    /** תאריך תפוגה (Unix timestamp ms), null אם לא ידוע */
    val expiresAt: Long? = null,

    /** האם הקופון ממומש לחלוטין */
    val isUsed: Boolean = false,

    /** האם הועבר לארכיון */
    val isArchived: Boolean = false,

    /** מחיקה רכה — הקופון נמחק אך נשמר לצפייה */
    val isDeleted: Boolean = false,

    /** הערה חופשית של המשתמשת */
    val notes: String? = null,

    /** ציון בטחון של ה-parser (0.0–1.0) */
    val confidence: Float = 0.5f,

    /** ממתין לאישור ידני */
    val isPending: Boolean = false,

    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    /** יתרה לתצוגה: מחזיר remainingBalance אם קיים, אחרת originalAmount */
    val displayBalance: Double?
        get() = remainingBalance ?: originalAmount

    /** האם יש סכום כלשהו מוגדר */
    val hasAmount: Boolean
        get() = originalAmount != null || remainingBalance != null

    /** האם הקופון פג תוקף — כולל קופון ללא תאריך שעברה שנה מקבלתו (כלל משותף — [ExpiryRules]) */
    val isExpired: Boolean
        get() = ExpiryRules.isExpired(this, System.currentTimeMillis())

    /** פורמט תצוגה של הסכום — שומר אגורות (₪99.95), שלם ללא נקודה (₪100) */
    fun formatAmount(amount: Double?): String =
        if (amount == null) "" else "$currency${Money.format(amount)}"

    /**
     * מצב הקופון לצורך מדיניות פעולות. סדר העדיפות: נמחק > ממומש/ארכיון > ממתין > פג תוקף > בתוקף.
     */
    val state: CouponState
        get() = when {
            isDeleted               -> CouponState.DELETED
            isUsed || isArchived    -> CouponState.USED
            isPending               -> CouponState.PENDING
            isExpired               -> CouponState.EXPIRED
            else                    -> CouponState.ACTIVE
        }

    /** עריכת יתרה/תוקף/הערות — רק לקופון "חי" (בתוקף, פג תוקף או ממתין). */
    val canEdit: Boolean
        get() = state in LIVE_STATES

    /** סימון כממומש — רק לקופון "חי"; קופון ממומש לא ימומש שוב. */
    val canMarkUsed: Boolean
        get() = state in LIVE_STATES

    /** מחיקה רכה — כל קופון שעוד לא נמחק. */
    val canDelete: Boolean
        get() = state != CouponState.DELETED

    /** שחזור — רק לקופון שנמחק. */
    val canRestore: Boolean
        get() = state == CouponState.DELETED

    companion object {
        private val LIVE_STATES = setOf(CouponState.ACTIVE, CouponState.EXPIRED, CouponState.PENDING)

        /**
         * ערך `sender` שנשמר לקופון ידני בלי שם עסק. זהו **נתון** (נשמר ב-DB ובגיבויים) ולא טקסט
         * ממשק — אסור לתרגם או לשנות אותו; בתצוגה בשפה אחרת יש להמיר לתווית מקומית.
         */
        const val MANUAL_SENDER = "ידני"
    }
}

/**
 * מצבי קופון ומדיניות הפעולות המותרות (מאושרת — סקירה הנדסית, שלב 1):
 *
 * | מצב      | עריכה | מימוש | מחיקה | שחזור |
 * |----------|-------|-------|-------|-------|
 * | ACTIVE   |  ✓    |  ✓    |  ✓    |       |
 * | EXPIRED  |  ✓    |  ✓    |  ✓    |       |
 * | PENDING  |  ✓    |  ✓    |  ✓    |       |
 * | USED     |       |       |  ✓    |       |   (ממומש או בארכיון — קריאה בלבד)
 * | DELETED  |       |       |       |  ✓    |   (חובה לשחזר לפני כל פעולה אחרת)
 *
 * נאכף גם בממשק (DetailScreen) וגם בגבול הכתיבה (CouponRepositoryImpl).
 */
enum class CouponState { ACTIVE, EXPIRED, PENDING, USED, DELETED }

/** שינוי תאריך תפוגה מבוקש — מבחין בין "לא שונה", "הוסר" ו"הוחלף". */
sealed interface ExpiryEdit {
    data object Unchanged : ExpiryEdit
    data object Remove : ExpiryEdit
    data class Set(val millis: Long) : ExpiryEdit
}

/** תוצאת פעולת כתיבה על קופון בודד. */
enum class EditOutcome {
    /** בוצע שינוי */
    UPDATED,
    /** הבקשה לא שינתה דבר (למשל שמירת אותה יתרה) */
    NO_CHANGE,
    /** הפעולה אסורה במצב הנוכחי של הקופון */
    NOT_ALLOWED,
    /** הקופון לא קיים */
    NOT_FOUND
}
