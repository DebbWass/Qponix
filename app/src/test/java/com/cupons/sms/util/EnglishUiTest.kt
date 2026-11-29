package com.cupons.sms.util

import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.cupons.sms.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * i18n שלב 1: ממשק באנגלית — כל מחרוזת מתורגמת (אין נפילה לעברית), ללא תבניות מגדר,
 * כיוון LTR, צורות רבים באנגלית, והתראות באנגלית שמבודדות שם עסק בעברית.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class EnglishUiTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val hebrew = Regex("[֐-׿]")

    /** מחרוזות שבכוונה אינן מתורגמות: שם השפה העברית מוצג תמיד בעברית */
    private val allowedHebrew = setOf("language_name_hebrew")

    @Test
    fun `every string has an english translation without hebrew or gender templates`() {
        val leaks = R.string::class.java.fields
            .filter { it.name !in allowedHebrew }
            .map { it.name to ctx.getString(it.getInt(null)) }
            .filter { (_, v) -> hebrew.containsMatchIn(v) || v.contains("{gender") }
        assertTrue("untranslated in values-en: $leaks", leaks.isEmpty())
    }

    @Test
    fun `every plural has an english translation`() {
        val leaks = R.plurals::class.java.fields
            .flatMap { f -> listOf(1, 2, 5).map { n -> f.name to ctx.resources.getQuantityString(f.getInt(null), n, n) } }
            .filter { (_, v) -> hebrew.containsMatchIn(v) }
        assertTrue("untranslated plurals: $leaks", leaks.isEmpty())
    }

    @Test
    fun `english plural forms`() {
        assertEquals("1 day", UiText.plural(R.plurals.days_count, 1).resolve(ctx))
        assertEquals("2 days", UiText.plural(R.plurals.days_count, 2).resolve(ctx))
        assertEquals("Found 3 new coupons ✓ (some messages could not be read)",
            UiText.res(R.string.scan_partial, UiText.plural(R.plurals.scan_found_new, 3)).resolve(ctx))
    }

    @Test
    fun `english layout is left to right and has no gender picker`() {
        assertFalse(ctx.resources.getBoolean(R.bool.ui_is_rtl))
        assertFalse(ctx.resources.getBoolean(R.bool.gender_selectable))
    }

    @Test
    fun `english text ignores the selected hebrew gender`() {
        assertEquals("Save", UiText.res(R.string.action_save).resolve(ctx, GrammaticalGender.FEMALE))
    }

    @Test
    fun `new coupon notification is in english and isolates a hebrew business name`() {
        shadowOf(ctx as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        NotificationHelper(ctx).apply {
            createChannels()
            notifyNewCoupon("ABC123", "שופרסל", NewCouponNotice.NEW, 7, GrammaticalGender.FEMALE)
        }
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val n = shadowOf(nm).allNotifications.single()
        assertEquals("New coupon!", n.extras.getString(NotificationCompat.EXTRA_TITLE))
        val text = n.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString()
        assertTrue(text, text.contains("שופרסל") && text.contains("— code: ") && text.contains("ABC123"))
        // שם העסק בעברית עטוף בסימני כיווניות, כדי שהפיסוק במשפט האנגלי לא יתהפך
        assertTrue(text, text.indexOf("שופרסל") > 0)
        assertEquals("New coupon", nm.getNotificationChannel(NotificationHelper.CHANNEL_NEW).name)
    }
}
