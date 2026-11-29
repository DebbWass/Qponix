package com.cupons.sms.domain.model

import java.util.concurrent.TimeUnit

/**
 * כללי תפוגה משותפים — מקור אמת יחיד למסך הבית (טאבים), לסטטיסטיקה ול-[Coupon.isExpired]
 * (סקירה הנדסית, שלב 5).
 *
 *  - פג תוקף: expiresAt קיים ו-expiresAt < now
 *  - פג בקרוב: לא פג, ו-expiresAt ≤ now + daysBefore
 *  - "חי" לצורך ספירה: לא ממומש/בארכיון, לא נמחק, לא ממתין לאישור
 */
object ExpiryRules {

    fun isExpired(expiresAt: Long?, now: Long): Boolean = expiresAt != null && expiresAt < now

    fun isExpiringSoon(expiresAt: Long?, now: Long, daysBefore: Int): Boolean =
        expiresAt != null && expiresAt >= now && expiresAt <= now + TimeUnit.DAYS.toMillis(daysBefore.toLong())

    /** קופון שמשתתף בטאבים בתוקף / פג בקרוב / פגי תוקף ובספירות הסטטיסטיקה */
    fun isLiveForCounting(c: Coupon): Boolean = !c.isUsed && !c.isArchived && !c.isDeleted && !c.isPending

    /**
     * רגע המעבר הבא (אחרי [now]) שבו קופון כלשהו משנה טאב: כניסה ל"פג בקרוב"
     * (expiresAt − daysBefore) או תפוגה (expiresAt + 1ms). null אם אין מעבר עתידי.
     */
    fun nextBoundary(coupons: List<Coupon>, now: Long, daysBefore: Int): Long? {
        val window = TimeUnit.DAYS.toMillis(daysBefore.toLong())
        return coupons.asSequence()
            .mapNotNull { it.expiresAt }
            .flatMap { sequenceOf(it - window, it + 1) }
            .filter { it > now }
            .minOrNull()
    }
}
