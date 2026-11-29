package com.cupons.sms.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** מדיניות המצבים והפעולות המותרות + פורמט כסף (סקירה — שלב 1). */
class CouponStatePolicyTest {

    private val future = System.currentTimeMillis() + 86_400_000L
    private val past = System.currentTimeMillis() - 86_400_000L
    private fun c(
        used: Boolean = false, archived: Boolean = false, deleted: Boolean = false,
        pending: Boolean = false, expiresAt: Long? = future
    ) = Coupon(
        sender = "S", couponCode = "C", receivedAt = 0L, expiresAt = expiresAt,
        isUsed = used, isArchived = archived, isDeleted = deleted, isPending = pending
    )

    @Test
    fun `state precedence`() {
        assertEquals(CouponState.ACTIVE, c().state)
        assertEquals(CouponState.EXPIRED, c(expiresAt = past).state)
        assertEquals(CouponState.PENDING, c(pending = true, expiresAt = past).state)
        assertEquals(CouponState.USED, c(used = true, pending = true).state)
        assertEquals(CouponState.USED, c(archived = true).state)
        assertEquals(CouponState.DELETED, c(deleted = true, used = true).state)
    }

    @Test
    fun `live states allow edit, redeem and delete but not restore`() {
        listOf(c(), c(expiresAt = past), c(pending = true)).forEach {
            assertTrue(it.canEdit); assertTrue(it.canMarkUsed); assertTrue(it.canDelete); assertFalse(it.canRestore)
        }
    }

    @Test
    fun `used coupon is read-only except delete`() {
        val u = c(used = true, archived = true)
        assertFalse(u.canEdit); assertFalse(u.canMarkUsed); assertTrue(u.canDelete); assertFalse(u.canRestore)
    }

    @Test
    fun `deleted coupon only allows restore`() {
        val d = c(deleted = true)
        assertFalse(d.canEdit); assertFalse(d.canMarkUsed); assertFalse(d.canDelete); assertTrue(d.canRestore)
    }

    @Test
    fun `money format keeps agorot`() {
        assertEquals("100", Money.format(100.0))
        assertEquals("99.95", Money.format(99.95))
        assertEquals("99.50", Money.format(99.5))
        assertEquals("0", Money.format(0.0))
        assertEquals("₪99.95", c().formatAmount(99.95))
    }

    @Test
    fun `money input value never truncates`() {
        assertEquals("99.95", Money.toInput(99.95))
        assertEquals("99.5", Money.toInput(99.5))
        assertEquals("100", Money.toInput(100.0))
        assertEquals("", Money.toInput(null))
    }

    @Test
    fun `money rounding removes floating point noise`() {
        assertEquals(0.3, Money.round(0.1 + 0.2), 0.0)
        assertTrue(Money.same(100.0 - 99.95, 0.05))
    }
}
