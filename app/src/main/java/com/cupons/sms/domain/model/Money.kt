package com.cupons.sms.domain.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * עזרי כסף — עיגול לאגורות ופורמט תצוגה/עריכה שלא מאבד שברים.
 *
 * לפני התיקון: דיאלוג העריכה הציג ₪99.95 כ-"99" (toLong) ושמירה ללא שינוי
 * הייתה מורידה 0.95 ורושמת "שימוש". כאן — תמיד 2 ספרות אחרי הנקודה לכל היותר.
 */
object Money {

    /** עיגול לאגורות (HALF_UP) — מונע רעש של floating point בהשוואות. */
    fun round(value: Double): Double =
        BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()

    /** האם שני סכומים שווים ברמת האגורה */
    fun same(a: Double, b: Double): Boolean = round(a) == round(b)

    /** פורמט תצוגה: "100" לסכום שלם, "99.95" / "99.50" לשבר. */
    fun format(value: Double): String {
        val rounded = round(value)
        return if (rounded % 1.0 == 0.0) {
            String.format(Locale.US, "%.0f", rounded)
        } else {
            String.format(Locale.US, "%.2f", rounded)
        }
    }

    /** ערך התחלתי לשדה עריכה: "99.95", "99.5", "100" — ללא אפסים מיותרים. */
    fun toInput(value: Double?): String {
        if (value == null) return ""
        return BigDecimal.valueOf(round(value)).stripTrailingZeros().toPlainString()
    }

    /**
     * סכומים לפי מטבע לתצוגה — "₪350 · $40" (₪ ראשון, ללא המרה). ריק → "₪0".
     */
    fun formatTotals(totals: Map<String, Double>): String {
        val nonZero = totals.filterValues { round(it) != 0.0 }
        if (nonZero.isEmpty()) return "₪0"
        return nonZero.entries
            .sortedWith(compareBy<Map.Entry<String, Double>> { if (it.key == "₪") 0 else 1 }.thenBy { it.key })
            .joinToString(" · ") { "${it.key}${format(it.value)}" }
    }
}
