package com.cupons.sms.util

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** i18n שלב 0b: בחירת ענף מגדרי בתחביר ICU `select` */
@RunWith(RobolectricTestRunner::class)
class GenderedTest {

    private val pattern = "{gender, select, male {שמור} female {שמרי} other {שמירה}}"

    @Test
    fun `selects the branch for each gender`() {
        assertEquals("שמור", Gendered.apply(pattern, GrammaticalGender.MALE))
        assertEquals("שמרי", Gendered.apply(pattern, GrammaticalGender.FEMALE))
        assertEquals("שמירה", Gendered.apply(pattern, GrammaticalGender.OTHER))
    }

    @Test
    fun `text without a gender select is returned unchanged - including apostrophes`() {
        val plain = "קופון מס' 3 {לא תבנית}"
        assertEquals(plain, Gendered.apply(plain, GrammaticalGender.FEMALE))
    }

    @Test
    fun `surrounding text and already formatted numbers are kept`() {
        val formatted = "מחיקה: {gender, select, male {מחק} female {מחקי} other {מחיקה}} (3)"
        assertEquals("מחיקה: מחקי (3)", Gendered.apply(formatted, GrammaticalGender.FEMALE))
    }

    @Test
    fun `hebrew geresh inside a branch survives`() {
        val p = "{gender, select, male {לחץ על מס' 1} female {לחצי על מס' 1} other {יש ללחוץ על מס' 1}}"
        assertEquals("לחצי על מס' 1", Gendered.apply(p, GrammaticalGender.FEMALE))
    }

    @Test
    fun `unknown stored key falls back to neutral`() {
        assertEquals(GrammaticalGender.OTHER, GrammaticalGender.fromKey(null))
        assertEquals(GrammaticalGender.OTHER, GrammaticalGender.fromKey("bogus"))
        assertEquals(GrammaticalGender.FEMALE, GrammaticalGender.fromKey("FEMALE"))
    }
}
