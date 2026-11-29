package com.cupons.sms.data.db.dao

import androidx.room.*
import com.cupons.sms.data.db.entity.UsageLogEntity
import kotlinx.coroutines.flow.Flow

data class MerchantUsage(val merchant: String, val usageCount: Int)
/** סה"כ שימוש לפי מטבע (סקירה שלב 5 — אין חיבור מטבעות שונים) */
data class CurrencyTotal(val currency: String, val total: Double)
/** שימוש חודשי לפי מטבע */
data class MonthlyCurrencyUsage(val month: String, val currency: String, val total: Double)

/**
 * DAO לטבלת `usage_log`.
 */
@Dao
interface UsageLogDao {

    /**
     * מחזיר Flow של היסטוריית שימושים לקופון, מהחדש לישן.
     */
    @Query("SELECT * FROM usage_log WHERE coupon_id = :couponId ORDER BY used_at DESC")
    fun observeLogForCoupon(couponId: Long): Flow<List<UsageLogEntity>>

    /**
     * הוספת רשומת שימוש חדשה.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: UsageLogEntity): Long

    /** כל רשומות השימוש — לגיבוי מלא (backup v2) */
    @Query("SELECT * FROM usage_log ORDER BY used_at ASC")
    suspend fun getAll(): List<UsageLogEntity>

    /** סה"כ סכום שנוצל בכל הזמנים — כל המטבעות יחד; לתצוגה יש להשתמש ב-[getTotalUsedByCurrency] */
    @Query("SELECT COALESCE(SUM(amount_used), 0) FROM usage_log")
    suspend fun getTotalAmountUsed(): Double

    /** סה"כ שנוצל לפי מטבע הקופון */
    @Query("""
        SELECT c.currency AS currency, COALESCE(SUM(ul.amount_used), 0) AS total
        FROM usage_log ul
        JOIN coupons c ON ul.coupon_id = c.id
        GROUP BY c.currency
        HAVING total > 0
    """)
    suspend fun getTotalUsedByCurrency(): List<CurrencyTotal>

    /** שימוש חודשי לפי מטבע — 12 החודשים האחרונים שיש בהם שימוש */
    @Query("""
        SELECT strftime('%Y-%m', ul.used_at / 1000, 'unixepoch') AS month,
               c.currency AS currency,
               SUM(ul.amount_used) AS total
        FROM usage_log ul
        JOIN coupons c ON ul.coupon_id = c.id
        WHERE ul.amount_used > 0
          AND strftime('%Y-%m', ul.used_at / 1000, 'unixepoch') IN (
              SELECT DISTINCT strftime('%Y-%m', used_at / 1000, 'unixepoch') AS m
              FROM usage_log WHERE amount_used > 0 ORDER BY m DESC LIMIT 12)
        GROUP BY month, c.currency
        ORDER BY month DESC, c.currency ASC
    """)
    suspend fun getMonthlyUsageByCurrency(): List<MonthlyCurrencyUsage>

    /**
     * מספר שימושים ייחודיים לפי merchant.
     * רשומות "תיקון יתרה" (amount_used = 0) אינן שימוש ולכן לא נספרות.
     */
    @Query("""
        SELECT c.merchant_name as merchant, COUNT(ul.id) as usageCount
        FROM usage_log ul
        JOIN coupons c ON ul.coupon_id = c.id
        WHERE c.merchant_name IS NOT NULL
          AND ul.amount_used > 0
        GROUP BY c.merchant_name
        ORDER BY usageCount DESC
        LIMIT 5
    """)
    suspend fun getTopMerchants(): List<MerchantUsage>
}
