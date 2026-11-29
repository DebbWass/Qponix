package com.cupons.sms.data.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * i18n שלב 2 — הודעות באנגלית ותאריכים בסגנון חודש/יום (docs/I18N_ASSESSMENT.md §3.2–3.3, החלטה I5).
 * נכתבו לפני המימוש. ההתנהגות הקיימת מקובעת ב-SmsParserRegressionTest ("pin - …").
 */
class SmsParserEnglishTest {

    private val parser = SmsParser()
    private val received = at(2026, 6, 15)

    private fun at(year: Int, month: Int, day: Int): Long = Calendar.getInstance().apply {
        set(year, month - 1, day, 12, 0, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun ymd(millis: Long?): Triple<Int, Int, Int>? = millis?.let {
        val c = Calendar.getInstance().apply { timeInMillis = it }
        Triple(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    private fun parse(body: String, sender: String = "Store", hints: DateHints = DateHints()) =
        parser.parse(body, sender, received, hints = hints)

    private fun resolve(body: String, sender: String = "Store", hints: DateHints = DateHints()) =
        parser.resolveExpiry(body, sender, received, hints)

    // ─── decision ladder (§3.3) ───

    @Test
    fun `rule 2 - a day above 12 in second place means month-first`() {
        val r = resolve("Your code: US1234 valid until 12/31/2026")
        assertEquals(Triple(2026, 12, 31), ymd(r.expiresAt))
        assertFalse(r.ambiguous)
        // ללא שנה — המופע הבא
        assertEquals(Triple(2026, 12, 31), ymd(resolve("Code: US5678 expires 12/31").expiresAt))
    }

    @Test
    fun `rule 3 - another unambiguous date in the message fixes the order`() {
        val r = resolve("Gift card code: ORD2026. Issued 06/20/2026, valid until 01/05/2027")
        assertEquals(Triple(2027, 1, 5), ymd(r.expiresAt))
        assertFalse(r.ambiguous)
    }

    @Test
    fun `rule 4 - hebrew text keeps day-first even if month-first would look plausible`() {
        // התקבל 15/06/2026: יום/חודש = 7 במרץ 2026 (עבר), חודש/יום = 3 ביולי — עברית ⇒ יום/חודש
        assertEquals(Triple(2026, 3, 7), ymd(resolve("קוד קופון: HEB55 בתוקף עד 07/03/2026").expiresAt))
    }

    @Test
    fun `rule 5 - remembered sender order wins`() {
        val hints = DateHints(senderOrders = mapOf("Amazon" to DateOrder.MDY))
        val r = resolve("Your Amazon gift card code: AMZ12345 valid until 05/06/2027", sender = "Amazon", hints = hints)
        assertEquals(Triple(2027, 5, 6), ymd(r.expiresAt))
        assertFalse(r.ambiguous)
    }

    @Test
    fun `rule 6 - only one reading is a plausible expiry`() {
        // יום/חודש = 7 במרץ 2026 — לפני הקבלה; חודש/יום = 3 ביולי 2026
        val r = resolve("Promo code: PLAUS123 valid until 07/03/2026")
        assertEquals(Triple(2026, 7, 3), ymd(r.expiresAt))
        assertFalse(r.ambiguous)
    }

    @Test
    fun `rule 7 - north american phone number means month-first`() {
        val r = resolve("Your code: NANP1234 valid until 05/06/2027", sender = "+12025550123")
        assertEquals(Triple(2027, 5, 6), ymd(r.expiresAt))
        assertFalse(r.ambiguous)
    }

    @Test
    fun `rule 8 - undecided stays day-first, flagged ambiguous with the month-first alternative`() {
        val r = resolve("Your code: AMBIG123 valid until 05/06/2027")
        assertEquals(Triple(2027, 6, 5), ymd(r.expiresAt))
        assertTrue(r.ambiguous)
        assertEquals(Triple(2027, 5, 6), ymd(r.alternative))
        assertEquals(DateOrder.MDY, r.alternativeOrder)
        assertTrue(parse("Your code: AMBIG123 valid until 05/06/2027")!!.expiryAmbiguous)
    }

    @Test
    fun `rule 8 - english default setting month-first`() {
        val r = resolve("Your code: SETMDY12 valid until 05/06/2027", hints = DateHints(englishDefault = DateOrder.MDY))
        assertEquals(Triple(2027, 5, 6), ymd(r.expiresAt))
        assertTrue(r.ambiguous)
        assertEquals(Triple(2027, 6, 5), ymd(r.alternative))
        assertEquals(DateOrder.DMY, r.alternativeOrder)
    }

    @Test
    fun `english default setting does not affect hebrew messages`() {
        val r = resolve("קוד קופון: HEB99 בתוקף עד 05/06/2027", hints = DateHints(englishDefault = DateOrder.MDY))
        assertEquals(Triple(2027, 6, 5), ymd(r.expiresAt))
        assertFalse(r.ambiguous)
    }

    @Test
    fun `rescan entry point uses the same ladder`() {
        assertEquals(Triple(2026, 12, 31), ymd(parser.extractExpiryOnly("valid until 12/31/2026", received)))
        val hints = DateHints(senderOrders = mapOf("Amazon" to DateOrder.MDY))
        assertEquals(Triple(2027, 5, 6), ymd(parser.extractExpiryOnly("valid until 05/06/2027", received, "Amazon", hints)))
    }

    // ─── textual english dates ───

    @Test
    fun `month name dates are unambiguous`() {
        assertEquals(Triple(2026, 12, 31), ymd(resolve("Code: TXT11111 valid until Dec 31, 2026").expiresAt))
        assertEquals(Triple(2026, 12, 31), ymd(resolve("Code: TXT22222 expires 31 December 2026").expiresAt))
        assertEquals(Triple(2026, 9, 1), ymd(resolve("Code: TXT33333 valid through September 1st 2026").expiresAt))
        assertEquals(Triple(2026, 11, 5), ymd(resolve("Code: TXT44444 expires on 5th Nov 2026").expiresAt))
        assertFalse(resolve("Code: TXT55555 valid until Dec 5, 2026").ambiguous)
    }

    @Test
    fun `month name date without a year takes the next occurrence`() {
        assertEquals(Triple(2027, 1, 5), ymd(resolve("Code: NOYEAR11 valid until Jan 5").expiresAt))
        assertEquals(Triple(2026, 8, 20), ymd(resolve("Code: NOYEAR22 expires 20 Aug").expiresAt))
    }

    @Test
    fun `the word may is not a month by itself`() {
        assertNull(resolve("Use code MAYBE123 — you may 2x your points").expiresAt)
        assertEquals(Triple(2027, 5, 10), ymd(resolve("Use code MAY12345 valid until May 10, 2027").expiresAt))
    }

    // ─── labels, keywords, blocklist, currency ───

    @Test
    fun `code is phrasing is an explicit label`() {
        val r = parse("Thanks! Your promo code is WELCOME for 10% off, valid until Dec 31, 2026")!!
        assertEquals("WELCOME", r.couponCode)
        assertFalse(r.requiresUserConfirmation)
        assertEquals("SAVE2026", parse("Your discount code is: SAVE2026")!!.couponCode)
    }

    @Test
    fun `code is followed by an ordinary word is not a code`() {
        assertNull(parse("Your coupon code is ready - open the app"))
    }

    @Test
    fun `e-gift messages are recognised`() {
        val r = parse("Your eGift from Fashion Hub: GIFT7788ZZ, value \$50")
        assertNotNull(r)
        assertEquals("GIFT7788ZZ", r!!.couponCode)
    }

    @Test
    fun `account and delivery messages are blocked`() {
        assertNull(parse("Your login code is 739201"))
        assertNull(parse("Security code: 664411 for your coupon account"))
        assertNull(parse("Your package with coupon code BOX12345 is out for delivery"))
        assertNull(parse("Your 2FA code for the voucher portal is 778812"))
    }

    @Test
    fun `pound sterling amounts`() {
        val r = parse("Gift card code: UK12345 worth £30")!!
        assertEquals(30.0, r.originalAmount!!, 0.0)
        assertEquals("£", r.currency)
    }

    @Test
    fun `promo code and gift card code without a colon`() {
        assertEquals("SECOND77", parse("Store reminder: your gift card code SECOND77 worth \$15, valid until 03/04/2027")!!.couponCode)
        val r = parse("Use promo code SUMMER20 at checkout, valid until Dec 31, 2026")!!
        assertEquals("SUMMER20", r.couponCode)
        assertFalse(r.requiresUserConfirmation)
    }
}
