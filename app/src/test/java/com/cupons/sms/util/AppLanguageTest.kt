package com.cupons.sms.util

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.cupons.sms.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** i18n שלב 1: בחירת שפת הממשק וה-Context המתורגם להתראות ב-API < 33 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "iw")
class AppLanguageTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @After
    fun reset() = AppLanguage(ctx).set(AppLanguageOption.SYSTEM)

    @Test
    fun `language tags map to options`() {
        assertEquals(AppLanguageOption.SYSTEM, AppLanguageOption.fromTags(""))
        assertEquals(AppLanguageOption.ENGLISH, AppLanguageOption.fromTags("en-US"))
        assertEquals(AppLanguageOption.HEBREW, AppLanguageOption.fromTags("he"))
        assertEquals(AppLanguageOption.HEBREW, AppLanguageOption.fromTags("iw-IL,en"))
        assertEquals(AppLanguageOption.SYSTEM, AppLanguageOption.fromTags("fr"))
    }

    @Test
    fun `choice is remembered`() {
        val lang = AppLanguage(ctx)
        lang.set(AppLanguageOption.ENGLISH)
        assertEquals(AppLanguageOption.ENGLISH, lang.current())
        lang.set(AppLanguageOption.SYSTEM)
        assertEquals(AppLanguageOption.SYSTEM, lang.current())
    }

    @Test
    fun `below android 13 notifications use the chosen language`() {
        AppLanguage(ctx).set(AppLanguageOption.ENGLISH)
        val localized = AppLanguage.localizedContext(ctx, sdkInt = 30)
        assertEquals("New coupon!", localized.getString(R.string.notif_new_title))
        assertTrue(!localized.resources.getBoolean(R.bool.ui_is_rtl))
    }

    @Test
    fun `android 13 and up leave the context to the system`() {
        AppLanguage(ctx).set(AppLanguageOption.ENGLISH)
        assertSame(ctx, AppLanguage.localizedContext(ctx, sdkInt = 33))
    }

    @Test
    fun `phone language keeps the hebrew default resources`() {
        val localized = AppLanguage.localizedContext(ctx, sdkInt = 30)
        assertEquals("קופון חדש!", localized.getString(R.string.notif_new_title))
        assertTrue(localized.resources.getBoolean(R.bool.ui_is_rtl))
    }
}
