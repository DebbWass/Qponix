package com.cupons.sms.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * כלל השנה: קופון ללא תאריך תפוגה נחשב פג תוקף כעבור שנה מקבלתו.
 */
class ExpiryRulesTest {

    private fun utc(y: Int, m: Int, d: Int): Long =
        LocalDateTime.of(y, m, d, 12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun coupon(received: Long, expires: Long? = null) =
        Coupon(sender = "S", couponCode = "C", receivedAt = received, expiresAt = expires)

    @Test
    fun `implicit expiry is one calendar year after receipt`() {
        assertEquals(utc(2026, 3, 15), ExpiryRules.implicitExpiry(utc(2025, 3, 15)))
        // 29 בפברואר → 28 בפברואר בשנה שאינה מעוברת
        assertEquals(utc(2025, 2, 28), ExpiryRules.implicitExpiry(utc(2024, 2, 29)))
    }

    @Test
    fun `coupon without expiry is valid until exactly one year after receipt`() {
        val received = utc(2025, 3, 15)
        val c = coupon(received)
        val boundary = utc(2026, 3, 15)
        assertFalse(ExpiryRules.isExpired(c, boundary - 1))
        assertFalse(ExpiryRules.isExpired(c, boundary))
        assertTrue(ExpiryRules.isExpired(c, boundary + 1))
        assertTrue(ExpiryRules.isImplicitlyExpired(c, boundary + 1))
    }

    @Test
    fun `explicit expiry always takes precedence`() {
        val received = utc(2024, 1, 1)
        val now = utc(2026, 6, 1)
        // תאריך מפורש עתידי — בתוקף למרות שעברו יותר משנתיים מהקבלה
        assertFalse(ExpiryRules.isExpired(coupon(received, expires = utc(2026, 12, 31)), now))
        // תאריך מפורש שעבר — פג, אך לא בגלל כלל השנה
        val past = coupon(received, expires = utc(2025, 1, 1))
        assertTrue(ExpiryRules.isExpired(past, now))
        assertFalse(ExpiryRules.isImplicitlyExpired(past, now))
    }

    @Test
    fun `coupon without expiry never counts as expiring soon`() {
        assertFalse(ExpiryRules.isExpiringSoon(null, utc(2026, 3, 14), 3))
    }

    @Test
    fun `next boundary includes the implicit one-year expiry`() {
        val received = utc(2025, 3, 15)
        val c = coupon(received)
        assertEquals(utc(2026, 3, 15) + 1, ExpiryRules.nextBoundary(listOf(c), utc(2025, 6, 1), 3))
        assertNull(ExpiryRules.nextBoundary(listOf(c), utc(2026, 4, 1), 3))
    }
}
