package com.cupons.sms.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import com.cupons.sms.R
import com.cupons.sms.data.repository.CouponRepositoryImpl
import com.cupons.sms.domain.model.Coupon
import com.cupons.sms.util.appStringResource

/*
 * הצגת ערכים שמורים בשפת הממשק (i18n — החלטה I3).
 * הערכים עצמם ב-DB ובגיבויים לא משתנים לעולם; רק התצוגה מתורגמת.
 * תוכן אמיתי של ההודעה (שם עסק, שולח, קוד) מוצג תמיד כפי שהתקבל.
 */

/**
 * כיוון טקסט לפי התוכן עצמו — לכל טקסט שמגיע מההודעה או מהמשתמש (טקסט ה-SMS, שם עסק / שולח,
 * הערות, מילות מפתח). בלי זה הודעה בעברית בממשק האנגלי (LTR) מוצגת בסדר מילים הפוך, ולהפך.
 * שימוש: `style = MaterialTheme.typography.x.merge(ContentDirection)`.
 */
val ContentDirection = TextStyle(textDirection = TextDirection.Content)

/** שם השולח לתצוגה — הסימון הקבוע של קופון ידני מוצג כ"ידני" / "Manual" */
@Composable
@ReadOnlyComposable
fun displaySender(sender: String): String =
    if (sender == Coupon.MANUAL_SENDER) appStringResource(R.string.sender_manual) else sender

/** שם הקופון לתצוגה: שם העסק, ואם אין — השולח */
@Composable
@ReadOnlyComposable
fun Coupon.displayName(): String = merchantName ?: displaySender(sender)

/** הערת רשומת שימוש — קידומת "תיקון יתרה" השמורה מוצגת בשפת הממשק, יתר ההערה כפי שהיא */
@Composable
@ReadOnlyComposable
fun displayUsageNote(note: String): String =
    if (note.startsWith(CouponRepositoryImpl.CORRECTION_PREFIX)) {
        appStringResource(R.string.detail_log_correction) + note.removePrefix(CouponRepositoryImpl.CORRECTION_PREFIX)
    } else note
