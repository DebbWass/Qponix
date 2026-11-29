package com.cupons.sms.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cupons.sms.data.db.entity.CouponEntity
import com.cupons.sms.data.db.entity.UsageLogEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** שאילתות סטטיסטיקה לפי מטבע (סקירה הנדסית — שלב 5), על Room in-memory. */
@RunWith(RobolectricTestRunner::class)
class StatisticsQueriesTest {

    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After
    fun teardown() = db.close()

    @Test
    fun `usage totals and monthly usage are grouped by coupon currency`() = runTest {
        val ils = db.couponDao().insert(CouponEntity(sender = "S", couponCode = "ILS1", currency = "₪", receivedAt = 1))
        val usd = db.couponDao().insert(CouponEntity(sender = "S", couponCode = "USD1", currency = "$", receivedAt = 1))
        val jan = 1_767_300_000_000L   // ינואר 2026
        db.usageLogDao().insert(UsageLogEntity(couponId = ils, amountUsed = 100.0, balanceAfter = 0.0, usedAt = jan))
        db.usageLogDao().insert(UsageLogEntity(couponId = ils, amountUsed = 50.0, balanceAfter = 0.0, usedAt = jan))
        db.usageLogDao().insert(UsageLogEntity(couponId = usd, amountUsed = 20.0, balanceAfter = 0.0, usedAt = jan))
        // רשומת תיקון — אינה שימוש
        db.usageLogDao().insert(UsageLogEntity(couponId = usd, amountUsed = 0.0, balanceAfter = 30.0, usedAt = jan))

        val totals = db.usageLogDao().getTotalUsedByCurrency().associate { it.currency to it.total }
        assertEquals(mapOf("₪" to 150.0, "$" to 20.0), totals)

        val monthly = db.usageLogDao().getMonthlyUsageByCurrency()
        assertEquals(2, monthly.size)
        assertEquals(setOf("₪" to 150.0, "$" to 20.0), monthly.map { it.currency to it.total }.toSet())
        assertEquals(setOf("2026-01"), monthly.map { it.month }.toSet())
    }
}
