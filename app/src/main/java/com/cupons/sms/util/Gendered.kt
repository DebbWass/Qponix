package com.cupons.sms.util

import android.icu.text.MessageFormat
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import java.util.Locale

/**
 * לשון הפנייה למשתמש בממשק העברי (i18n — החלטה I4): זכר / נקבה / אחר (ניסוח ניטרלי).
 * ברירת המחדל עד שהמשתמש בוחר: [OTHER].
 */
enum class GrammaticalGender(val selectKey: String) {
    MALE("male"),
    FEMALE("female"),
    OTHER("other");

    companion object {
        fun fromKey(key: String?): GrammaticalGender = entries.firstOrNull { it.name == key } ?: OTHER
    }
}

/**
 * מחרוזת מגדרית נכתבת ב-strings.xml בתחביר ICU `select`:
 *
 * `{gender, select, male {שמור} female {שמרי} other {שמירה}}`
 *
 * אפשר לשלב טקסט רגיל וארגומנטים של Android (`%1$d`) מחוץ ל-/בתוך הענפים. הפורמט של Android
 * מופעל קודם, ואז נבחר הענף — לכן ארגומנטים במחרוזת מגדרית חייבים להיות מספרים בלבד
 * (טקסט חופשי עם `{`/`'` עלול לשבור את התבנית). מחרוזת בלי `{gender` מוחזרת כמו שהיא,
 * כך שמחרוזות באנגלית (ללא מגדר) לא מושפעות.
 */
object Gendered {

    private const val MARKER = "{gender"

    fun apply(text: String, gender: GrammaticalGender): String {
        if (!text.contains(MARKER)) return text
        return MessageFormat(text, Locale.ROOT).format(mapOf("gender" to gender.selectKey))
    }
}

/** לשון הפנייה הנוכחית — מסופקת ב-MainActivity מתוך ההעדפות */
val LocalGrammaticalGender = staticCompositionLocalOf { GrammaticalGender.OTHER }

/**
 * תחליף ל-`stringResource` בכל הממשק: פותר מחרוזת ומחיל את לשון הפנייה.
 * יש להשתמש בו תמיד (גם למחרוזות לא מגדריות) כדי שלא תוצג תבנית `select` גולמית.
 */
@Composable
@ReadOnlyComposable
fun appStringResource(@StringRes id: Int, vararg args: Any): String =
    Gendered.apply(
        if (args.isEmpty()) stringResource(id) else stringResource(id, *args),
        LocalGrammaticalGender.current
    )

/** תחליף ל-`pluralStringResource` — ראה [appStringResource] */
@Composable
@ReadOnlyComposable
fun appPluralStringResource(@PluralsRes id: Int, count: Int, vararg args: Any): String =
    Gendered.apply(pluralStringResource(id, count, *args), LocalGrammaticalGender.current)
