package com.cupons.sms.util

import com.cupons.sms.domain.model.ExpiryEdit
import com.cupons.sms.domain.model.Money

/**
 * פרסור ואימות קלט טפסים (סכום / תאריך) — מקור אמת אחד לדיאלוג העריכה ולמסך ההוספה.
 *
 * מבחין במפורש בין: שדה ריק, ערך תקין, וקלט לא-ריק שאינו תקין — כדי שקלט שגוי
 * לא יתפרש בשקט כ"ללא שינוי" (באג קודם: תאריך לא תקין הוחלף בתאריך הישן).
 */
object InputParsing {

    sealed interface MoneyInput {
        data object Empty : MoneyInput
        data class Valid(val value: Double) : MoneyInput
        data object Invalid : MoneyInput
    }

    sealed interface ExpiryInput {
        data class Valid(val edit: ExpiryEdit) : ExpiryInput
        data object Invalid : ExpiryInput
    }

    sealed interface OptionalDateInput {
        data object Empty : OptionalDateInput
        data class Valid(val millis: Long) : OptionalDateInput
        data object Invalid : OptionalDateInput
    }

    /** סכום: ספרות, נקודה או פסיק עשרוני אחד, עד 2 ספרות אחרי הנקודה, ≥ 0. */
    private val MONEY_REGEX = Regex("""^\d{1,9}([.,]\d{1,2})?$""")

    /** סינון תווים בזמן הקלדה — ספרות ומפריד עשרוני אחד. */
    fun filterMoneyTyping(raw: String): String {
        val out = StringBuilder()
        var sepSeen = false
        for (c in raw) {
            when {
                c.isDigit() -> out.append(c)
                (c == '.' || c == ',') && !sepSeen -> { out.append('.'); sepSeen = true }
            }
        }
        return out.toString()
    }

    fun parseMoney(text: String): MoneyInput {
        val t = text.trim()
        if (t.isEmpty()) return MoneyInput.Empty
        if (!MONEY_REGEX.matches(t)) return MoneyInput.Invalid
        val v = t.replace(',', '.').toDoubleOrNull() ?: return MoneyInput.Invalid
        return MoneyInput.Valid(Money.round(v))
    }

    /** תאריך אופציונלי (מסך הוספה): ריק / DD/MM/YYYY תקין (סוף היום) / לא תקין. */
    fun parseOptionalDate(text: String): OptionalDateInput {
        val t = text.trim()
        if (t.isEmpty()) return OptionalDateInput.Empty
        val millis = DateUtils.parseDateToEndOfDayMillis(t) ?: return OptionalDateInput.Invalid
        return OptionalDateInput.Valid(millis)
    }

    /**
     * שדה התוקף בדיאלוג העריכה, מול התוקף הנוכחי:
     *  - ריק + היה תוקף            → Remove (הסרה מכוונת)
     *  - ריק + לא היה תוקף          → Unchanged
     *  - זהה לתאריך המוצג הנוכחי     → Unchanged (לא מזיז את השעה המקורית)
     *  - תאריך תקין אחר              → Set(סוף היום)
     *  - קלט לא-ריק לא תקין           → Invalid (שגיאת שדה, לא "שמור ישן")
     */
    fun parseExpiryEdit(text: String, currentExpiry: Long?): ExpiryInput {
        val t = text.trim()
        if (t.isEmpty()) {
            return ExpiryInput.Valid(if (currentExpiry != null) ExpiryEdit.Remove else ExpiryEdit.Unchanged)
        }
        val millis = DateUtils.parseDateToEndOfDayMillis(t) ?: return ExpiryInput.Invalid
        if (currentExpiry != null && t == DateUtils.millisToDateString(currentExpiry)) {
            return ExpiryInput.Valid(ExpiryEdit.Unchanged)
        }
        return ExpiryInput.Valid(ExpiryEdit.Set(millis))
    }
}
