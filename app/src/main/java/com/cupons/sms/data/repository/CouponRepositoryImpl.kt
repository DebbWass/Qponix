package com.cupons.sms.data.repository

import androidx.room.withTransaction
import com.cupons.sms.data.db.AppDatabase
import com.cupons.sms.data.db.dao.CouponDao
import com.cupons.sms.data.db.dao.UsageLogDao
import com.cupons.sms.data.db.entity.UsageLogEntity
import com.cupons.sms.data.db.entity.toEntity
import com.cupons.sms.domain.model.Coupon
import com.cupons.sms.domain.model.DuplicateRules
import com.cupons.sms.domain.model.EditOutcome
import com.cupons.sms.domain.model.ExpiryEdit
import com.cupons.sms.domain.model.Money
import com.cupons.sms.domain.model.UsageLog
import com.cupons.sms.domain.repository.CouponRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * מימוש ה-Repository — מגשר בין שכבת ה-Domain לשכבת ה-DB.
 *
 * ממיר entities ל-domain models ולהיפך.
 * כל פעולה היא suspending / Flow — מאפשרת עבודה ב-coroutines.
 */
@Singleton
class CouponRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val couponDao: CouponDao,
    private val usageLogDao: UsageLogDao
) : CouponRepository {

    // ─── Queries ───

    override fun getNonArchivedCoupons(): Flow<List<Coupon>> =
        couponDao.observeNonArchivedCoupons().map { entities ->
            entities.map { it.toDomain() }
        }

    override fun getArchivedCoupons(): Flow<List<Coupon>> =
        couponDao.observeArchivedCoupons().map { entities ->
            entities.map { it.toDomain() }
        }

    override fun getDeletedCoupons(): Flow<List<Coupon>> =
        couponDao.observeDeletedCoupons().map { entities ->
            entities.map { it.toDomain() }
        }

    override fun getPendingCoupons(): Flow<List<Coupon>> =
        couponDao.observePendingCoupons().map { entities ->
            entities.map { it.toDomain() }
        }

    override suspend fun getCouponById(id: Long): Coupon? =
        couponDao.getById(id)?.toDomain()

    override suspend fun getCouponBySmsId(smsId: String): Coupon? =
        couponDao.getBySmsId(smsId)?.toDomain()

    override suspend fun getImportedSmsIds(): Set<String> =
        couponDao.getAllSmsIds().toSet()

    // ─── Mutations ───

    /**
     * הכנסת קופון. לקופון ממקור SMS/WhatsApp (smsId != null) — בדיקת כפילות והכנסה
     * באותה טרנזקציה (אטומי מול קליטה מקבילה של אותה הודעה מזמן-אמת ומסריקה).
     * כפילות = [isIntakeDuplicate]. קופונים ידניים (smsId == null) פטורים.
     * @return rowId חדש, או -1 לכפילות / sms_id קיים.
     */
    override suspend fun insertCoupon(coupon: Coupon): Long = db.withTransaction {
        if (coupon.smsId != null &&
            isIntakeDuplicate(couponDao, coupon.couponCode, coupon.sender, coupon.receivedAt, coupon.expiresAt)
        ) {
            return@withTransaction -1L
        }
        couponDao.insert(coupon.toEntity())
    }

    /**
     * עריכת יתרה + תוקף בטרנזקציה אחת.
     *
     * מדיניות היסטוריה (מאושרת):
     *  - ירידה ביתרה  → רשומת שימוש: amountUsed = ההפרש, balanceAfter = היתרה החדשה.
     *  - עלייה ביתרה  → "רשומת תיקון": amountUsed = 0 (לא נספרת כחיסכון), הערה אוטומטית
     *                    "תיקון יתרה +₪X" (+ הערת המשתמש אם יש).
     *  - ללא שינוי     → אין רשומה (גם לא ₪0).
     *  - יתרה לא ידועה קודם (null) → קביעת יתרה ראשונית, ללא רשומת היסטוריה.
     *
     * ההפרש מחושב מול השורה העדכנית שנקראת בתוך הטרנזקציה — כך עריכות חופפות
     * או לחיצות מהירות לא מחשבות "שימוש" מ-snapshot ישן.
     */
    override suspend fun editDetails(
        couponId: Long,
        newBalance: Double?,
        expiry: ExpiryEdit,
        note: String?
    ): EditOutcome = db.withTransaction {
        val entity = couponDao.getById(couponId) ?: return@withTransaction EditOutcome.NOT_FOUND
        val current = entity.toDomain()
        if (!current.canEdit) return@withTransaction EditOutcome.NOT_ALLOWED

        var changed = false

        // ─── תוקף ───
        val targetExpiry: Long? = when (expiry) {
            ExpiryEdit.Unchanged -> current.expiresAt
            ExpiryEdit.Remove    -> null
            is ExpiryEdit.Set    -> expiry.millis
        }
        if (targetExpiry != current.expiresAt) {
            couponDao.setExpiry(couponId, targetExpiry)
            changed = true
        }

        // ─── יתרה + היסטוריה ───
        if (newBalance != null) {
            require(newBalance >= 0.0 && !newBalance.isNaN() && !newBalance.isInfinite()) {
                "invalid balance"
            }
            val target = Money.round(newBalance)
            val before = current.remainingBalance ?: current.originalAmount
            if (before == null || !Money.same(before, target)) {
                couponDao.updateBalance(couponId, target)
                changed = true
                if (before != null) {
                    val delta = Money.round(before - target)
                    val userNote = note?.trim()?.ifBlank { null }
                    val log = if (delta > 0.0) {
                        UsageLogEntity(
                            couponId     = couponId,
                            amountUsed   = delta,
                            balanceAfter = target,
                            note         = userNote
                        )
                    } else {
                        val correction = "$CORRECTION_PREFIX +${current.currency}${Money.format(-delta)}"
                        UsageLogEntity(
                            couponId     = couponId,
                            amountUsed   = 0.0,
                            balanceAfter = target,
                            note         = if (userNote == null) correction else "$correction — $userNote"
                        )
                    }
                    usageLogDao.insert(log)
                }
            }
        }

        if (changed) EditOutcome.UPDATED else EditOutcome.NO_CHANGE
    }

    override suspend fun updateNotes(couponId: Long, notes: String?): EditOutcome =
        db.withTransaction {
            val entity = couponDao.getById(couponId) ?: return@withTransaction EditOutcome.NOT_FOUND
            if (!entity.toDomain().canEdit) return@withTransaction EditOutcome.NOT_ALLOWED
            val normalized = notes?.trim()?.ifBlank { null }
            if (normalized == entity.notes) return@withTransaction EditOutcome.NO_CHANGE
            couponDao.updateNotes(couponId, normalized)
            EditOutcome.UPDATED
        }

    /**
     * סימון קופון כממומש — מאפס יתרה ורושם רשומת usage_log על היתרה שנוצלה,
     * כדי שסטטיסטיקת ה"נחסך" לא תחסיר קופונים שנסגרו כאן.
     * מותר רק לקופון "חי": קופון ממומש/נמחק → NOT_ALLOWED וללא כתיבה,
     * כך שמימוש חוזר לא משנה יתרה או היסטוריה.
     */
    override suspend fun markAsUsed(couponId: Long): EditOutcome =
        db.withTransaction {
            val entity = couponDao.getById(couponId) ?: return@withTransaction EditOutcome.NOT_FOUND
            val coupon = entity.toDomain()
            if (!coupon.canMarkUsed) return@withTransaction EditOutcome.NOT_ALLOWED
            val remaining = coupon.remainingBalance
            if (remaining != null && remaining > 0.0) {
                usageLogDao.insert(
                    UsageLogEntity(
                        couponId     = couponId,
                        amountUsed   = Money.round(remaining),
                        balanceAfter = 0.0,
                        note         = null
                    )
                )
            }
            couponDao.markAsUsed(couponId)
            EditOutcome.UPDATED
        }

    /** מחיקה רכה — הקופון יעבור לטאב "נמחקו" */
    override suspend fun deleteCoupon(couponId: Long): EditOutcome =
        db.withTransaction {
            val entity = couponDao.getById(couponId) ?: return@withTransaction EditOutcome.NOT_FOUND
            if (!entity.toDomain().canDelete) return@withTransaction EditOutcome.NOT_ALLOWED
            couponDao.softDelete(couponId)
            EditOutcome.UPDATED
        }

    /** מחיקה רכה של מספר קופונים בפעולה אטומית אחת */
    override suspend fun deleteMultipleCoupons(ids: List<Long>) =
        couponDao.softDeleteMultiple(ids)

    /** שחזור קופון שנמחק — רק קופון שנמחק ניתן לשחזור */
    override suspend fun restoreCoupon(couponId: Long): EditOutcome =
        db.withTransaction {
            val entity = couponDao.getById(couponId) ?: return@withTransaction EditOutcome.NOT_FOUND
            if (!entity.toDomain().canRestore) return@withTransaction EditOutcome.NOT_ALLOWED
            couponDao.restoreCoupon(couponId)
            EditOutcome.UPDATED
        }

    /**
     * ניקוי כפילויות קיימות לפי [DuplicateRules.findRedundant] — מחיקה רכה (ניתן לשחזר מ"נמחקו"),
     * בטרנזקציה אחת. קופונים ידניים לא מוסרים.
     * @return מספר הקופונים שהועברו ל"נמחקו"
     */
    override suspend fun removeDuplicates(): Int = db.withTransaction {
        val coupons = couponDao.getAllForBackup().map { it.toDomain() }
        val withHistory = usageLogDao.getAll().mapTo(HashSet()) { it.couponId }
        val redundant = DuplicateRules.findRedundant(coupons, withHistory)
        if (redundant.isNotEmpty()) couponDao.softDeleteMultiple(redundant)
        redundant.size
    }

    /** אישור קופון ממתין */
    override suspend fun approvePendingCoupon(couponId: Long) =
        couponDao.approvePending(couponId)

    // ─── Usage Log ───

    companion object {
        /** קידומת הערה לרשומת "תיקון יתרה" (amountUsed = 0) */
        const val CORRECTION_PREFIX = "תיקון יתרה"

        /** חלון זמן לזיהוי אותה הודעה בין מסלולי קליטה (±24 שעות) — [DuplicateRules] */
        const val INTAKE_DEDUP_WINDOW_MS = DuplicateRules.SAME_MESSAGE_WINDOW_MS

        /**
         * כלל כפילויות הקליטה המשותף (קליטה + שחזור גיבוי):
         *  1. אותה הודעה — אותו שולח + אותו קוד + ±24 שעות; או
         *  2. אותו קופון — אותו קוד + אותו תאריך תפוגה מפורש (כל שולח, כל זמן); או
         *  3. קוד אישי ([DuplicateRules.isPersonalCode]) — אותו קוד תוך ±30 יום, מכל שולח.
         * קוד קצר שחוזר בלי תאריך תפוגה מחוץ לחלון — קופון נפרד (מבצעים חוזרים).
         */
        suspend fun isIntakeDuplicate(
            dao: CouponDao, code: String, sender: String, receivedAt: Long, expiresAt: Long?
        ): Boolean =
            dao.countIntakeDuplicates(
                code, sender,
                receivedAt - INTAKE_DEDUP_WINDOW_MS,
                receivedAt + INTAKE_DEDUP_WINDOW_MS
            ) > 0 ||
                (expiresAt != null && dao.countSameCodeAndExpiry(code, expiresAt) > 0) ||
                (DuplicateRules.isPersonalCode(code) && dao.countSameCodeBetween(
                    code,
                    receivedAt - DuplicateRules.PERSONAL_CODE_WINDOW_MS,
                    receivedAt + DuplicateRules.PERSONAL_CODE_WINDOW_MS
                ) > 0)
    }

    override fun getUsageLog(couponId: Long): Flow<List<UsageLog>> =
        usageLogDao.observeLogForCoupon(couponId).map { entities ->
            entities.map { it.toDomain() }
        }
}
