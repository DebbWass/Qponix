package com.cupons.sms.ui.screens.statistics

import com.cupons.sms.data.db.dao.CouponDao
import com.cupons.sms.data.db.dao.CurrencyTotal
import com.cupons.sms.data.db.dao.MerchantUsage
import com.cupons.sms.data.db.dao.MonthlyCurrencyUsage
import com.cupons.sms.data.db.dao.UsageLogDao
import com.cupons.sms.data.db.entity.CouponEntity
import com.cupons.sms.domain.model.Money
import com.cupons.sms.testutil.MainDispatcherRule
import com.cupons.sms.util.AppClock
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

/**
 * סטטיסטיקה (סקירה הנדסית — שלב 5): סכומים לפי מטבע, ספירות לפי כללי הטאבים.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StatisticsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val couponDao: CouponDao = mockk(relaxed = true)
    private val usageLogDao: UsageLogDao = mockk(relaxed = true)
    private val now = 1_700_000_000_000L
    private val clock = object : AppClock { override fun now() = now }
    private val day = 86_400_000L

    private fun entity(
        code: String, currency: String = "₪", balance: Double? = null, expires: Long? = null,
        used: Boolean = false, pending: Boolean = false, deleted: Boolean = false,
        received: Long = now - 30 * day
    ) = CouponEntity(
        sender = "S", couponCode = code, currency = currency, originalAmount = balance,
        remainingBalance = balance, receivedAt = received, expiresAt = expires,
        isUsed = used, isArchived = used, isPending = pending, isDeleted = deleted
    )

    @Test
    fun `totals are grouped by currency and never mixed`() = runTest {
        coEvery { usageLogDao.getTotalUsedByCurrency() } returns
            listOf(CurrencyTotal("₪", 350.0), CurrencyTotal("$", 40.0))
        coEvery { usageLogDao.getMonthlyUsageByCurrency() } returns listOf(
            MonthlyCurrencyUsage("2026-01", "$", 40.0), MonthlyCurrencyUsage("2026-01", "₪", 350.0)
        )
        coEvery { couponDao.getAllActive() } returns listOf(
            entity("E1", "₪", 100.0, expires = now - day),
            entity("E2", "$", 25.0, expires = now - day)
        )
        coEvery { usageLogDao.getTopMerchants() } returns listOf(MerchantUsage("Shop", 2))

        val vm = StatisticsViewModel(couponDao, usageLogDao, clock)
        advanceUntilIdle()

        val s = vm.uiState.value
        assertFalse(s.isLoading)
        assertEquals(mapOf("₪" to 350.0, "$" to 40.0), s.totalSaved)
        assertEquals("₪350 · $40", s.totalSavedText)
        assertEquals(mapOf("₪" to 100.0, "$" to 25.0), s.totalExpiredLost)
        assertEquals(2, s.monthlyUsage.size)
    }

    @Test
    fun `active and expired counts follow home tab rules`() = runTest {
        coEvery { couponDao.getAllActive() } returns listOf(
            entity("ACT1", expires = now + day),
            entity("ACT2", expires = null),
            entity("EXP1", balance = 10.0, expires = now - 1),
            entity("EXP2", balance = 5.0, expires = null, received = now - 400 * day), // כלל השנה
            entity("PEND", expires = now + day, pending = true),       // לא נספר
            entity("PENDX", expires = now - day, pending = true),      // לא נספר
            entity("USED", expires = now - day, used = true)           // ממומש, לא "פג"
        )
        val vm = StatisticsViewModel(couponDao, usageLogDao, clock)
        advanceUntilIdle()

        val s = vm.uiState.value
        assertEquals(2, s.activeCoupons)
        assertEquals(2, s.expiredCoupons)
        assertEquals(1, s.usedCoupons)
        assertEquals(mapOf("₪" to 15.0), s.totalExpiredLost)
    }

    @Test
    fun `zero data produces safe defaults`() = runTest {
        coEvery { couponDao.getAllActive() } returns emptyList()
        coEvery { usageLogDao.getTotalUsedByCurrency() } returns emptyList()
        coEvery { usageLogDao.getMonthlyUsageByCurrency() } returns emptyList()
        coEvery { usageLogDao.getTopMerchants() } returns emptyList()

        val vm = StatisticsViewModel(couponDao, usageLogDao, clock)
        advanceUntilIdle()

        val s = vm.uiState.value
        assertFalse(s.isLoading)
        assertEquals("₪0", s.totalSavedText)
        assertEquals("₪0", s.totalExpiredLostText)
        assertEquals(0, s.activeCoupons)
        assertEquals(0, s.topMerchants.size)
    }

    @Test
    fun `formatTotals orders shekel first and keeps agorot`() {
        assertEquals("₪12.50 · $3 · €7", Money.formatTotals(mapOf("€" to 7.0, "$" to 3.0, "₪" to 12.5)))
        assertEquals("₪0", Money.formatTotals(mapOf("$" to 0.0)))
    }
}
