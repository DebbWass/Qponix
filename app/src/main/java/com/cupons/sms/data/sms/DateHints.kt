package com.cupons.sms.data.sms

/**
 * סדר יום/חודש בתאריך מספרי (i18n — החלטה I5, docs/I18N_ASSESSMENT.md §3.3).
 * DMY = 31/12 (ישראל, ברירת מחדל), MDY = 12/31 (ארה"ב).
 */
enum class DateOrder { DMY, MDY;
    val other: DateOrder get() = if (this == DMY) MDY else DMY
}

/**
 * רמזים לפענוח תאריכים דו-משמעיים — נקראים מההעדפות ומועברים למפענח (שנשאר טהור).
 *
 * @param senderOrders   סדר שנלמד לשולח מסוים (המשתמש תיקן תאריך של הודעה ממנו) — כלל 5
 * @param englishDefault ברירת המחדל להודעות באנגלית כשאף כלל לא הכריע — כלל 8 (הגדרה)
 */
data class DateHints(
    val senderOrders: Map<String, DateOrder> = emptyMap(),
    val englishDefault: DateOrder = DateOrder.DMY
)

/**
 * תוצאת חילוץ תאריך התפוגה.
 *
 * @param ambiguous        שתי הקריאות (יום/חודש וחודש/יום) אפשריות ואף כלל לא הכריע — נבחרה ברירת המחדל
 * @param alternative      הקריאה השנייה (כשה-[ambiguous]) — מוצעת למשתמש במסך הפרטים
 * @param alternativeOrder הסדר של [alternative] — נשמר לשולח אם המשתמש בוחר בה
 */
data class ExpiryResolution(
    val expiresAt: Long?,
    val ambiguous: Boolean = false,
    val alternative: Long? = null,
    val alternativeOrder: DateOrder? = null
) {
    companion object {
        val NONE = ExpiryResolution(null)
    }
}
