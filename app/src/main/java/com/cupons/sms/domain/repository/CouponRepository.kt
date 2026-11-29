package com.cupons.sms.domain.repository

import com.cupons.sms.domain.model.Coupon
import com.cupons.sms.domain.model.EditOutcome
import com.cupons.sms.domain.model.ExpiryEdit
import com.cupons.sms.domain.model.UsageLog
import kotlinx.coroutines.flow.Flow

/**
 * ממשק ה-Repository — הגדרת החוזה בין שכבת Domain לשכבת Data.
 * הממשק מאפשר החלפת ה-implementation ללא שינוי ב-ViewModels.
 *
 * שלושה Flows ל-4 הטאבים:
 *  - getNonArchivedCoupons  → טאב "בתוקף" + "פגי תוקף" (מפוצל ב-ViewModel)
 *  - getArchivedCoupons     → טאב "ארכיון"
 *  - getDeletedCoupons      → טאב "נמחקו"
 */
interface CouponRepository {

    // ─── Coupon Queries ───

    /**
     * קופונים שאינם ממומשים, אינם בארכיון, ואינם נמחקו, ואינם ממתינים לאישור.
     * ה-ViewModel מפצל ל"בתוקף" ו"פגי תוקף" לפי expiresAt.
     */
    fun getNonArchivedCoupons(): Flow<List<Coupon>>

    /** קופונים הממתינים לאישור משתמש */
    fun getPendingCoupons(): Flow<List<Coupon>>

    /** קופונים ממומשים / בארכיון, שאינם נמחקו */
    fun getArchivedCoupons(): Flow<List<Coupon>>

    /** קופונים שנמחקו באופן רך */
    fun getDeletedCoupons(): Flow<List<Coupon>>

    /** מחזיר קופון יחיד לפי ID */
    suspend fun getCouponById(id: Long): Coupon?

    /** מחזיר קופון לפי SMS ID (למניעת כפילויות) */
    suspend fun getCouponBySmsId(smsId: String): Coupon?

    // ─── Coupon Mutations ───

    /** שמירת קופון חדש. מחזיר את ה-ID שנוצר. */
    suspend fun insertCoupon(coupon: Coupon): Long

    /**
     * עריכת יתרה ו/או תאריך תפוגה בטרנזקציה אחת (Room):
     * קורא את השורה העדכנית מה-DB, מחשב את ההפרש מולה (לא מול snapshot של ה-UI),
     * כותב יתרה + תוקף + רשומת היסטוריה — או ששום דבר לא נכתב.
     *
     * @param newBalance יתרה חדשה, או null = "לא שונתה"
     * @param expiry     שינוי התוקף המבוקש
     * @param note       הערת משתמש לרשומת ההיסטוריה (אופציונלי)
     * @return NOT_FOUND / NOT_ALLOWED (לפי [com.cupons.sms.domain.model.CouponState]) / NO_CHANGE / UPDATED
     */
    suspend fun editDetails(
        couponId: Long,
        newBalance: Double?,
        expiry: ExpiryEdit,
        note: String? = null
    ): EditOutcome

    /** עדכון הערות בלבד (field-specific) — רק לקופון "חי" */
    suspend fun updateNotes(couponId: Long, notes: String?): EditOutcome

    /** סימון קופון כממומש והעברתו לארכיון — רק לקופון "חי" (לא ממומש, לא נמחק) */
    suspend fun markAsUsed(couponId: Long): EditOutcome

    /** מחיקה רכה — מסמן is_deleted=1, הקופון יועבר לטאב "נמחקו" */
    suspend fun deleteCoupon(couponId: Long): EditOutcome

    /** מחיקה רכה של רשימת קופונים בפעולה אטומית אחת */
    suspend fun deleteMultipleCoupons(ids: List<Long>)

    /** שחזור קופון שנמחק — מבטל is_deleted (רק לקופון שנמחק) */
    suspend fun restoreCoupon(couponId: Long): EditOutcome

    /**
     * ניקוי כפילויות קיימות (אותו קוד + אותה הודעה / אותו תאריך תפוגה) — מחיקה רכה של העותקים.
     * @return מספר הקופונים שהועברו ל"נמחקו"
     */
    suspend fun removeDuplicates(): Int

    /** אישור קופון ממתין — מסמן is_pending=0 */
    suspend fun approvePendingCoupon(couponId: Long)

    // ─── Usage Log ───

    /** מחזיר Flow של היסטוריית שימושים לקופון מסוים */
    fun getUsageLog(couponId: Long): Flow<List<UsageLog>>

    // ─── SMS ───

    /** מחזיר IDs של כל ה-SMS שכבר יובאו (למניעת כפילויות) */
    suspend fun getImportedSmsIds(): Set<String>
}
