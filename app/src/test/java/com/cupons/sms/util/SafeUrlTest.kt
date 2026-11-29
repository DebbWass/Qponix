package com.cupons.sms.util

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.cupons.sms.domain.model.Coupon
import com.cupons.sms.domain.model.ExpiryRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * קישורים בטוחים + כללי תפוגה משותפים (סקירה הנדסית — שלב 5).
 */
@RunWith(RobolectricTestRunner::class)
class SafeUrlTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `valid http and https urls pass through`() {
        assertEquals("https://shop.co.il/x?a=1", SafeUrl.normalize("https://shop.co.il/x?a=1"))
        assertEquals("http://buyme.co.il/link/A1", SafeUrl.normalize(" http://buyme.co.il/link/A1 "))
    }

    @Test
    fun `missing scheme gets https`() {
        assertEquals("https://shop.co.il/redeem", SafeUrl.normalize("shop.co.il/redeem"))
    }

    @Test
    fun `invalid addresses and other schemes are rejected`() {
        assertNull(SafeUrl.normalize(""))
        assertNull(SafeUrl.normalize("not a url"))
        assertNull(SafeUrl.normalize("javascript:alert(1)"))
        assertNull(SafeUrl.normalize("intent://scan#Intent;end"))
        assertNull(SafeUrl.normalize("file:///sdcard/x"))
        assertNull(SafeUrl.normalize("https://"))
        assertNull(SafeUrl.normalize("localhost"))
    }

    @Test
    fun `no compatible handler is reported instead of crashing`() {
        shadowOf(app).checkActivities(true)   // אין Activity שמטפלת ב-VIEW → ActivityNotFoundException
        assertFalse(SafeUrl.open(app, "https://shop.co.il"))
        assertFalse(SafeUrl.open(app, "bad url"))
    }

    @Test
    fun `valid url is launched when a handler exists`() {
        shadowOf(app).checkActivities(false)
        assertTrue(SafeUrl.open(app, "shop.co.il"))
        assertEquals("https://shop.co.il", shadowOf(app).nextStartedActivity.dataString)
    }

    // ─── ExpiryRules ───

    @Test
    fun `expiry rules and next boundary`() {
        val now = 1_000_000_000L
        val day = 86_400_000L
        assertTrue(ExpiryRules.isExpired(now - 1, now))
        assertFalse(ExpiryRules.isExpired(now, now))
        assertFalse(ExpiryRules.isExpired(null, now))
        assertTrue(ExpiryRules.isExpiringSoon(now + 2 * day, now, 3))
        assertFalse(ExpiryRules.isExpiringSoon(now + 4 * day, now, 3))

        val c = Coupon(sender = "S", couponCode = "C", receivedAt = 0L, expiresAt = now + 10 * day)
        // הכניסה ל"פג בקרוב" (10−3 = 7 ימים) קודמת לתפוגה
        assertEquals(now + 7 * day, ExpiryRules.nextBoundary(listOf(c), now, 3))
        assertEquals(now + 10 * day + 1, ExpiryRules.nextBoundary(listOf(c), now + 8 * day, 3))
        assertNull(ExpiryRules.nextBoundary(listOf(c), now + 11 * day, 3))
    }
}
