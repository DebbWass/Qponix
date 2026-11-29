package com.cupons.sms.util

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.cupons.sms.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * i18n שלב 0b: כל מחרוזת מגדרית במשאבים תקינה לשלוש הצורות, והממשק לא עוקף את
 * פתרון המגדר (אחרת תוצג למשתמש תבנית `{gender, select, …}` גולמית).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "iw")
class GenderedResourcesTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()

    /** כל המחרוזות (ללא פורמט) שמכילות תבנית מגדרית */
    private fun genderedStrings(): Map<String, String> =
        R.string::class.java.fields.associate { it.name to ctx.getString(it.getInt(null)) }
            .filterValues { it.contains("{gender") }

    @Test
    fun `there are gendered strings and every one resolves cleanly for all genders`() {
        val strings = genderedStrings()
        assertTrue("expected the ~47 gendered strings", strings.size >= 40)
        for ((name, raw) in strings) {
            val variants = GrammaticalGender.entries.map { Gendered.apply(raw, it) }
            for (v in variants) {
                assertFalse("$name left a template: $v", v.contains("{") || v.contains("}"))
                assertTrue("$name resolved to blank", v.isNotBlank())
            }
            assertEquals("$name: male / female / neutral must differ", 3, variants.toSet().size)
        }
    }

    @Test
    fun `examples - action button, sentence with prefix, numeric argument`() {
        fun r(id: Int, g: GrammaticalGender, vararg a: Any) = UiText.Res(id, a.toList()).resolve(ctx, g)
        assertEquals("שמור", r(R.string.action_save, GrammaticalGender.MALE))
        assertEquals("שמרי", r(R.string.action_save, GrammaticalGender.FEMALE))
        assertEquals("שמירה", r(R.string.action_save, GrammaticalGender.OTHER))
        assertEquals("השמירה נכשלה — נסי שוב", r(R.string.add_error_save_failed, GrammaticalGender.FEMALE))
        assertEquals("השמירה נכשלה — אפשר לנסות שוב", r(R.string.add_error_save_failed, GrammaticalGender.OTHER))
        assertEquals("מחקי (3)", r(R.string.home_delete_selected, GrammaticalGender.FEMALE, 3))
        assertEquals(
            "קופון 2 מתוך 5  •  החלקה לניווט",
            r(R.string.detail_pager_position, GrammaticalGender.OTHER, 2, 5)
        )
    }

    @Test
    fun `non gendered strings are unaffected`() {
        assertEquals("הגדרות", UiText.res(R.string.settings_title).resolve(ctx, GrammaticalGender.FEMALE))
    }

    @Test
    fun `ui code never calls the raw compose string resource functions`() {
        // ספריית העבודה של בדיקות היחידה היא תיקיית המודול (app/)
        val root = File("src/main/java/com/cupons/sms")
        assertTrue("source root not found: ${root.absolutePath}", root.isDirectory)
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "Gendered.kt" }
            .filter { f ->
                val text = f.readText()
                text.contains("import androidx.compose.ui.res.stringResource") ||
                    text.contains("import androidx.compose.ui.res.pluralStringResource")
            }
            .map { it.name }
            .toList()
        assertTrue("use appStringResource / appPluralStringResource instead in: $offenders", offenders.isEmpty())
    }
}
