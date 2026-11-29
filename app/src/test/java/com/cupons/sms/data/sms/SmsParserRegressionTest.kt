package com.cupons.sms.data.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * רגרסיות מפענח (סקירה הנדסית — שלב 4). נכתבו לפני שינוי סדר/תוכן ה-patterns.
 * מדיניות מאושרת: D13 שמירת אותיות מקורית; D14 קוד של אותיות בלבד → אוטומטי רק אחרי
 * תווית מפורשת; D15 סכום לפי הקשר ערך, ריבוי סכומים ללא הקשר → ממתין, מטבע מאותו סכום.
 */
class SmsParserRegressionTest {

    private val parser = SmsParser()
    private val received = at(2026, 6, 15)

    private fun at(year: Int, month: Int, day: Int): Long = Calendar.getInstance().apply {
        set(year, month - 1, day, 12, 0, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun ymd(millis: Long?): Triple<Int, Int, Int>? = millis?.let {
        val c = Calendar.getInstance().apply { timeInMillis = it }
        Triple(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    private fun parse(body: String, sender: String = "Store") = parser.parse(body, sender, received)

    // ─── code extraction ───

    @Test
    fun `url scheme after a label is not a code - provider url code wins`() {
        val r = parse("Your coupon: https://buyme.co.il/link/MyCode9")
        assertNotNull(r)
        assertEquals("MyCode9", r!!.couponCode)
    }

    @Test
    fun `gift card worth amount without a code is not auto accepted`() {
        val r = parse("Your gift card worth \$50.")
        assertTrue(r == null || r.requiresUserConfirmation)
    }

    @Test
    fun `ordinary words are never codes`() {
        assertNull(parse("Your gift card value is great"))
        assertNull(parse("קופון: https://example.co.il/page"))
    }

    @Test
    fun `letters-only code after an explicit label auto-imports`() {
        val r = parse("קוד קופון: WELCOME בשווי 100 ₪ בתוקף עד 31/12/2026")!!
        assertEquals("WELCOME", r.couponCode)
        assertFalse(r.requiresUserConfirmation)
        val r2 = parse("use code SUMMER for \$20 off, valid until 31/12/2026")!!
        assertEquals("SUMMER", r2.couponCode)
        assertFalse(r2.requiresUserConfirmation)
    }

    @Test
    fun `letters-only code without an explicit label goes to pending`() {
        val r = parse("גיפט קארד SUPERGIFT בשווי 200 ₪ בתוקף עד 31/12/2026")!!
        assertEquals("SUPERGIFT", r.couponCode)
        assertTrue(r.requiresUserConfirmation)
    }

    // ─── casing (D13) ───

    @Test
    fun `original casing is preserved`() {
        assertEquals("aBcD1234", parse("קוד קופון: aBcD1234")!!.couponCode)
        assertEquals("aBcD1234", parse("https://buyme.co.il/link/aBcD1234 gift card")!!.couponCode)
    }

    // ─── dates ───

    @Test
    fun `iso date is read with the right year`() {
        val r = parse("Promo code: ISO2026A valid until 2026-12-31")!!
        assertEquals(Triple(2026, 12, 31), ymd(r.expiresAt))
    }

    @Test
    fun `issue date is not taken as expiry`() {
        val r = parse("Gift card code: ISSUED77. Issued 15/10/2026")!!
        assertNull(r.expiresAt)
        val r2 = parse("גיפט קארד קוד: HNF12345 הונפק בתאריך 15/10/2026")!!
        assertNull(r2.expiresAt)
    }

    @Test
    fun `issue date and explicit expiry - expiry wins`() {
        val r = parse("Gift card code: BOTH1234. Issued 15/10/2026, valid until 31/12/2026")!!
        assertEquals(Triple(2026, 12, 31), ymd(r.expiresAt))
    }

    @Test
    fun `impossible dates are rejected instead of shifted`() {
        assertNull(parse("קוד קופון: APR31XX בתוקף עד 31/04/2026")!!.expiresAt)
        assertNull(parse("קוד קופון: FEB30XX בתוקף עד 30/02/2026")!!.expiresAt)
        assertNull(parser.extractExpiryOnly("בתוקף עד 31/04/2026", received))
    }

    @Test
    fun `leap days are validated`() {
        assertEquals(Triple(2028, 2, 29), ymd(parser.extractExpiryOnly("בתוקף עד 29/02/2028", received)))
        assertNull(parser.extractExpiryOnly("בתוקף עד 29/02/2027", received))
    }

    @Test
    fun `year-less date rolls over to the next occurrence`() {
        val dec = at(2026, 12, 20)
        assertEquals(Triple(2027, 1, 10), ymd(parser.extractExpiryOnly("בתוקף עד 10.1", dec)))
        assertEquals(Triple(2026, 12, 31), ymd(parser.extractExpiryOnly("בתוקף עד 31.12", dec)))
    }

    @Test
    fun `two digit year and partial tokens`() {
        assertEquals(Triple(2026, 4, 4), ymd(parser.extractExpiryOnly("עד ה-4.4.26", received)))
        // חלק ממספר ארוך אינו תאריך
        assertNull(parser.extractExpiryOnly("הזמנה 123.45.678", received))
    }

    // ─── amounts (D15) ───

    @Test
    fun `thousands separator is read as one amount`() {
        val r = parse("גיפט קארד בשווי ₪1,250 קוד: K1250ABC")!!
        assertEquals(1250.0, r.originalAmount!!, 0.0)
        assertEquals("₪", r.currency)
    }

    @Test
    fun `decimal amounts in both separators`() {
        assertEquals(99.9, parse("קוד קופון: DEC99X בשווי 99.90 ₪")!!.originalAmount!!, 0.0)
        assertEquals(12.5, parse("קוד קופון: DEC12X בשווי 12,50 ₪")!!.originalAmount!!, 0.0)
        assertEquals(1250.5, parse("Gift card code: BIG1250 worth \$1,250.50")!!.originalAmount!!, 0.0)
    }

    @Test
    fun `currency comes from the amount token not elsewhere in the message`() {
        // הדולר מופיע בטקסט אבל הסכום עצמו בשקלים
        val r = parse("קופון: CUR12345 בשווי 100 ₪ (USD rates apply)")!!
        assertEquals(100.0, r.originalAmount!!, 0.0)
        assertEquals("₪", r.currency)
        val r2 = parse("Gift card code: EUR55AA worth €40")!!
        assertEquals("€", r2.currency)
    }

    @Test
    fun `value context picks the right amount among several`() {
        val r = parse("קנית ב-₪500 וקיבלת גיפט קארד בשווי ₪50 קוד: CTX50ABC בתוקף עד 31/12/2026")!!
        assertEquals(50.0, r.originalAmount!!, 0.0)
        assertFalse(r.requiresUserConfirmation)
    }

    @Test
    fun `several amounts without value context go to pending`() {
        val r = parse("קוד קופון: AMB12345 ₪100 או ₪200 בתוקף עד 31/12/2026 https://shop.co.il")!!
        assertEquals(100.0, r.originalAmount!!, 0.0)
        assertTrue(r.requiresUserConfirmation)
    }

    @Test
    fun `english message with multiple amounts dates and links`() {
        val r = parse(
            "Spent \$80 on 01/06/2026? Your gift card worth \$25 code: EN25GIFT " +
                "valid until 30/09/2026 https://shop.example.com/redeem"
        )!!
        assertEquals("EN25GIFT", r.couponCode)
        assertEquals(25.0, r.originalAmount!!, 0.0)
        assertEquals("$", r.currency)
        assertEquals(Triple(2026, 9, 30), ymd(r.expiresAt))
    }

    @Test
    fun `settings rescan uses the same strict expiry parser`() {
        assertEquals(Triple(2026, 12, 31), ymd(parser.extractExpiryOnly("valid until 2026-12-31", received)))
        assertNull(parser.extractExpiryOnly("Issued 15/10/2026", received))
    }

    // ─── i18n שלב 2 — קיבוע התנהגות קיימת לפני תמיכה בתאריכי חודש/יום ובאנגלית מלאה ───
    // (נכתבו ועברו על הקוד הקיים; אסור שישתנו אחרי השינוי)

    @Test
    fun `pin - hebrew numeric dates stay day-first even when both readings are valid`() {
        assertEquals(Triple(2027, 6, 5), ymd(parse("קוד קופון: HEB5566 בתוקף עד 05/06/2027")!!.expiresAt))
        assertEquals(Triple(2026, 3, 7), ymd(parse("קוד קופון: HEB7788 בתוקף עד 7.3.26")!!.expiresAt))
    }

    @Test
    fun `pin - hebrew year-less date keeps day-first rollover`() {
        // התקבל 15/06/2026; "7.3" = 7 במרץ → כבר עבר → השנה הבאה
        assertEquals(Triple(2027, 3, 7), ymd(parse("קוד קופון: HEBNOY12 בתוקף עד 7.3")!!.expiresAt))
    }

    @Test
    fun `pin - english ambiguous date with both readings in the future defaults to day-first`() {
        assertEquals(Triple(2027, 6, 5), ymd(parse("Your code: ENG12345 valid until 05/06/2027")!!.expiresAt))
    }

    @Test
    fun `pin - unambiguous day-first english date`() {
        assertEquals(Triple(2026, 12, 25), ymd(parse("Use code XMAS2026 valid until 25/12/2026")!!.expiresAt))
    }

    @Test
    fun `pin - english one-time codes are never coupons`() {
        assertNull(parse("Your verification code is 482913. Do not share it"))
        assertNull(parse("Your OTP for the coupon site is 551234"))
    }
}
