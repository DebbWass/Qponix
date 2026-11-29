package com.cupons.sms.util

import com.cupons.sms.domain.model.ExpiryEdit
import com.cupons.sms.util.InputParsing.ExpiryInput
import com.cupons.sms.util.InputParsing.MoneyInput
import com.cupons.sms.util.InputParsing.OptionalDateInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** אימות קלט טפסים — ריק / תקין / לא תקין (סקירה — שלב 1). */
class InputParsingTest {

    @Test
    fun `money parsing distinguishes empty valid and invalid`() {
        assertEquals(MoneyInput.Empty, InputParsing.parseMoney("  "))
        assertEquals(MoneyInput.Valid(99.95), InputParsing.parseMoney("99.95"))
        assertEquals(MoneyInput.Valid(99.95), InputParsing.parseMoney("99,95"))
        assertEquals(MoneyInput.Valid(0.0), InputParsing.parseMoney("0"))
        assertEquals(MoneyInput.Invalid, InputParsing.parseMoney("."))
        assertEquals(MoneyInput.Invalid, InputParsing.parseMoney("1.2.3"))
        assertEquals(MoneyInput.Invalid, InputParsing.parseMoney("10.999"))
        assertEquals(MoneyInput.Invalid, InputParsing.parseMoney("abc"))
    }

    @Test
    fun `money typing filter keeps one decimal separator`() {
        assertEquals("12.50", InputParsing.filterMoneyTyping("12.5.0"))
        assertEquals("12.5", InputParsing.filterMoneyTyping("₪12,5"))
    }

    @Test
    fun `optional date distinguishes empty valid and invalid`() {
        assertEquals(OptionalDateInput.Empty, InputParsing.parseOptionalDate(""))
        assertTrue(InputParsing.parseOptionalDate("31/12/2026") is OptionalDateInput.Valid)
        assertEquals(OptionalDateInput.Invalid, InputParsing.parseOptionalDate("31/04/2026"))
        assertEquals(OptionalDateInput.Invalid, InputParsing.parseOptionalDate("15/06/"))
        assertEquals(OptionalDateInput.Invalid, InputParsing.parseOptionalDate("30/02/2026"))
        assertTrue(InputParsing.parseOptionalDate("29/02/2028") is OptionalDateInput.Valid)
        assertEquals(OptionalDateInput.Invalid, InputParsing.parseOptionalDate("29/02/2027"))
    }

    @Test
    fun `expiry edit - clearing an existing date removes it`() {
        val current = DateUtils.parseDateToEndOfDayMillis("01/01/2027")
        assertEquals(ExpiryInput.Valid(ExpiryEdit.Remove), InputParsing.parseExpiryEdit("", current))
    }

    @Test
    fun `expiry edit - empty with no existing date is unchanged`() {
        assertEquals(ExpiryInput.Valid(ExpiryEdit.Unchanged), InputParsing.parseExpiryEdit("", null))
    }

    @Test
    fun `expiry edit - same displayed date is unchanged`() {
        val current = DateUtils.parseDateToEndOfDayMillis("01/01/2027")!! - 3_600_000L // שעה שונה, אותו יום
        assertEquals(ExpiryInput.Valid(ExpiryEdit.Unchanged), InputParsing.parseExpiryEdit("01/01/2027", current))
    }

    @Test
    fun `expiry edit - new valid date is set and invalid input is an error`() {
        val current = DateUtils.parseDateToEndOfDayMillis("01/01/2027")
        val set = InputParsing.parseExpiryEdit("02/01/2027", current)
        assertEquals(ExpiryInput.Valid(ExpiryEdit.Set(DateUtils.parseDateToEndOfDayMillis("02/01/2027")!!)), set)
        assertEquals(ExpiryInput.Invalid, InputParsing.parseExpiryEdit("02/01/", current))
        assertEquals(ExpiryInput.Invalid, InputParsing.parseExpiryEdit("31/04/2027", current))
    }
}
