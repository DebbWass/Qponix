package com.cupons.sms.domain.model

/**
 * כללי כפילות — מקור אמת יחיד לקליטה (CouponRepositoryImpl.isIntakeDuplicate) ולניקוי החד-פעמי.
 *
 * שני קופונים הם "אותו קופון" אם יש להם אותו קוד (ללא הבחנה באותיות) ו-:
 *  1. אותה הודעה — אותו שולח וזמני קבלה בטווח ±24 שעות (זמן-אמת מול סריקה, עדכוני התראה); או
 *  2. אותו מבצע — אותו תאריך תפוגה מפורש (נשלח בכמה הודעות, הועבר בוואטסאפ); או
 *  3. קוד אישי ([isPersonalCode] — ארוך, עם ספרות) שהתקבל שוב תוך 30 יום, מכל שולח
 *     (תזכורת "שעות אחרונות למבצע", העברה בוואטסאפ).
 * קוד קצר שחוזר בלי תאריך תפוגה מחוץ לחלון — קופון נפרד (מבצעים חוזרים כמו "2596").
 */
object DuplicateRules {

    /** חלון זמן לזיהוי אותה הודעה בין מסלולי קליטה */
    const val SAME_MESSAGE_WINDOW_MS = 24L * 60 * 60 * 1000

    /** חלון זמן לקוד אישי שנשלח שוב (תזכורת / העברה) */
    const val PERSONAL_CODE_WINDOW_MS = 30L * 24 * 60 * 60 * 1000

    /** אורך מינימלי (אותיות + ספרות) לקוד אישי */
    const val PERSONAL_CODE_MIN_LENGTH = 10

    /**
     * קוד אישי/ייחודי — לפחות [PERSONAL_CODE_MIN_LENGTH] אותיות וספרות, ולפחות ספרה אחת
     * (למשל "2118-125185628", "BZS6IF6ABS5"). קודי מבצע כלליים קצרים ("2596", "SALE25") אינם.
     */
    fun isPersonalCode(code: String): Boolean =
        code.count { it.isLetterOrDigit() } >= PERSONAL_CODE_MIN_LENGTH && code.any { it.isDigit() }

    fun isSameCoupon(a: Coupon, b: Coupon): Boolean {
        if (!a.couponCode.equals(b.couponCode, ignoreCase = true)) return false
        val gap = kotlin.math.abs(a.receivedAt - b.receivedAt)
        val sameMessage = a.sender == b.sender && gap <= SAME_MESSAGE_WINDOW_MS
        val samePromo = a.expiresAt != null && a.expiresAt == b.expiresAt
        val samePersonalCode = isPersonalCode(a.couponCode) && gap <= PERSONAL_CODE_WINDOW_MS
        return sameMessage || samePromo || samePersonalCode
    }

    /**
     * עותקים מיותרים לניקוי: מקבצים קופונים שלא נמחקו לפי [isSameCoupon] (טרנזיטיבית), ומכל קבוצה
     * שומרים אחד — עדיפות לקופון עם היסטוריה (שימוש / הערות / ממומש / יתרה שונתה), אחר כך לקופון
     * שאושר (לא ממתין), אחר כך לראשון שהתקבל. קופונים ידניים (smsId == null) לעולם לא מוסרים.
     *
     * @param withHistory מזהי קופונים שיש להם רשומות ב-usage_log
     * @return מזהי הקופונים להעברה ל"נמחקו" (מחיקה רכה — ניתנים לשחזור)
     */
    fun findRedundant(coupons: List<Coupon>, withHistory: Set<Long>): List<Long> {
        val live = coupons.filter { !it.isDeleted }
        val redundant = mutableListOf<Long>()
        live.groupBy { it.couponCode.lowercase() }.values
            .filter { it.size > 1 }
            .forEach { sameCode ->
                for (group in connectedGroups(sameCode)) {
                    if (group.size < 2) continue
                    val keeper = group.minWith(keeperOrder(withHistory))
                    group.filter { it.id != keeper.id && it.smsId != null }.mapTo(redundant) { it.id }
                }
            }
        return redundant.sorted()
    }

    /** רכיבי קשירות לפי [isSameCoupon] (union-find על קבוצה קטנה של אותו קוד) */
    private fun connectedGroups(items: List<Coupon>): Collection<List<Coupon>> {
        val parent = IntArray(items.size) { it }
        fun find(i: Int): Int { var x = i; while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x] }; return x }
        for (i in items.indices) for (j in i + 1 until items.size) {
            if (isSameCoupon(items[i], items[j])) parent[find(i)] = find(j)
        }
        return items.indices.groupBy { find(it) }.values.map { idx -> idx.map { items[it] } }
    }

    private fun keeperOrder(withHistory: Set<Long>): Comparator<Coupon> =
        compareByDescending<Coupon> { hasHistory(it, withHistory) }
            .thenBy { it.smsId != null }          // ידני קודם
            .thenBy { it.isPending }              // מאושר קודם
            .thenBy { it.receivedAt }
            .thenBy { it.id }

    private fun hasHistory(c: Coupon, withHistory: Set<Long>): Boolean =
        c.id in withHistory || c.isUsed || c.isArchived || !c.notes.isNullOrBlank() ||
            (c.remainingBalance != null && c.remainingBalance != c.originalAmount)
}
