package com.cupons.sms.domain.model

import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit

/**
 * כללי תפוגה משותפים — מקור אמת יחיד למסך הבית (טאבים), לסטטיסטיקה ול-[Coupon.isExpired]
 * (סקירה הנדסית, שלב 5).
 *
 *  - תפוגה אפקטיבית: expiresAt אם קיים; אחרת — שנה קלנדרית מ-receivedAt ([NO_EXPIRY_VALIDITY_YEARS])
 *  - פג תוקף: התפוגה האפקטיבית < now
 *  - פג בקרוב: לפי expiresAt מפורש בלבד (לקופון ללא תאריך אין תאריך להציג), ולא פג
 *  - "חי" לצורך ספירה: לא ממומש/בארכיון, לא נמחק, לא ממתין לאישור
 */
object ExpiryRules {

    /** קופון ללא תאריך תפוגה נחשב פג תוקף כעבור שנה מקבלתו */
    const val NO_EXPIRY_VALIDITY_YEARS = 1L

    /** תפוגה משתמעת לקופון ללא תאריך: receivedAt + שנה קלנדרית (UTC — דטרמיניסטי) */
    fun implicitExpiry(receivedAt: Long): Long =
        Instant.ofEpochMilli(receivedAt).atOffset(ZoneOffset.UTC)
            .plusYears(NO_EXPIRY_VALIDITY_YEARS).toInstant().toEpochMilli()

    /** התפוגה בפועל: התאריך המפורש, או התפוגה המשתמעת אם אין תאריך */
    fun effectiveExpiry(c: Coupon): Long = c.expiresAt ?: implicitExpiry(c.receivedAt)

    /** תפוגה לפי תאריך מפורש בלבד */
    fun isExpired(expiresAt: Long?, now: Long): Boolean = expiresAt != null && expiresAt < now

    /** תפוגה לפי הכלל המלא — כולל קופון ללא תאריך שעברה שנה מקבלתו */
    fun isExpired(c: Coupon, now: Long): Boolean = effectiveExpiry(c) < now

    /** האם הקופון פג רק בגלל כלל השנה (אין לו תאריך תפוגה מפורש) */
    fun isImplicitlyExpired(c: Coupon, now: Long): Boolean = c.expiresAt == null && isExpired(c, now)

    fun isExpiringSoon(expiresAt: Long?, now: Long, daysBefore: Int): Boolean =
        expiresAt != null && expiresAt >= now && expiresAt <= now + TimeUnit.DAYS.toMillis(daysBefore.toLong())

    /** קופון שמשתתף בטאבים בתוקף / פג בקרוב / פגי תוקף ובספירות הסטטיסטיקה */
    fun isLiveForCounting(c: Coupon): Boolean = !c.isUsed && !c.isArchived && !c.isDeleted && !c.isPending

    /**
     * רגע המעבר הבא (אחרי [now]) שבו קופון כלשהו משנה טאב: כניסה ל"פג בקרוב"
     * (expiresAt − daysBefore), תפוגה (expiresAt + 1ms), או תפוגה משתמעת של קופון ללא תאריך
     * (receivedAt + שנה + 1ms). null אם אין מעבר עתידי.
     */
    fun nextBoundary(coupons: List<Coupon>, now: Long, daysBefore: Int): Long? {
        val window = TimeUnit.DAYS.toMillis(daysBefore.toLong())
        return coupons.asSequence()
            .flatMap { c ->
                val exp = c.expiresAt
                if (exp != null) sequenceOf(exp - window, exp + 1)
                else sequenceOf(implicitExpiry(c.receivedAt) + 1)
            }
            .filter { it > now }
            .minOrNull()
    }
}
