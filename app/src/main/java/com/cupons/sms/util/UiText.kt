package com.cupons.sms.util

import android.content.Context
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/**
 * טקסט לממשק שעדיין לא תורגם למחרוזת — ViewModels ושכבות שאינן UI מחזירים [UiText]
 * (מזהה משאב + ארגומנטים), והמחרוזת נפתרת רק בתצוגה לפי שפת האפליקציה.
 *
 * כך אין `Context` ב-ViewModel, ובדיקות JVM משוות מזהי משאב ולא טקסט בשפה מסוימת.
 * ארגומנט שהוא בעצמו [UiText] נפתר רקורסיבית (למשל הודעה + סיומת).
 */
sealed interface UiText {

    /** מחרוזת מ-`strings.xml`, עם ארגומנטים לפורמט (`%1$s`, `%1$d`) */
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    /** מחרוזת כמותית מ-`<plurals>`; [count] בוחר את הצורה, [args] לפורמט (ברירת מחדל: [count]) */
    data class Plural(
        @PluralsRes val id: Int,
        val count: Int,
        val args: List<Any> = listOf(count)
    ) : UiText

    /** טקסט שאינו לתרגום (למשל הודעת שגיאה שכבר נפתרה) */
    data class Raw(val value: String) : UiText

    fun resolve(resources: Resources): String = when (this) {
        is Res    -> if (args.isEmpty()) resources.getString(id)
                     else resources.getString(id, *resolveArgs(args, resources))
        is Plural -> resources.getQuantityString(id, count, *resolveArgs(args, resources))
        is Raw    -> value
    }

    fun resolve(context: Context): String = resolve(context.resources)

    companion object {
        fun res(@StringRes id: Int, vararg args: Any): UiText = Res(id, args.toList())
        fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): UiText =
            Plural(id, count, if (args.isEmpty()) listOf(count) else args.toList())

        private fun resolveArgs(args: List<Any>, resources: Resources): Array<Any> =
            args.map { if (it is UiText) it.resolve(resources) else it }.toTypedArray()
    }
}

/** פתרון בתוך Composable — מתעדכן כשהקונפיגורציה (השפה) משתנה */
@Composable
@ReadOnlyComposable
fun UiText.asString(): String {
    LocalConfiguration.current
    return resolve(LocalContext.current.resources)
}
