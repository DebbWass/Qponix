package com.cupons.sms.util

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.cupons.sms.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * i18n שלב 0: [UiText] נפתר למחרוזות העברית שהיו קשיחות בקוד (ללא שינוי נראה),
 * וצורות הרבים בעברית נכונות (יום אחד / יומיים / 5 ימים).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "iw")
class UiTextTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `plain resource resolves to the former hard-coded Hebrew text`() {
        assertEquals("הייצוא בוטל — לא נשמר קובץ", UiText.res(R.string.backup_export_cancelled).resolve(ctx))
    }

    @Test
    fun `format arguments are applied`() {
        assertEquals("לא נמצאו קופונים לעדכון (7 נבדקו)", UiText.res(R.string.rescan_none, 7).resolve(ctx))
    }

    @Test
    fun `nested UiText arguments are resolved recursively`() {
        val text = UiText.res(R.string.scan_partial, UiText.plural(R.plurals.scan_found_new, 3))
        assertEquals("נמצאו 3 קופונים חדשים ✓ (חלק מההודעות לא נקראו)", text.resolve(ctx))
    }

    @Test
    fun `hebrew plural forms for days`() {
        fun days(n: Int) = UiText.plural(R.plurals.days_count, n).resolve(ctx)
        assertEquals("יום אחד", days(1))
        assertEquals("יומיים", days(2))
        assertEquals("5 ימים", days(5))
        assertEquals("14 ימים", days(14))
    }

    @Test
    fun `backup error composes the record number and a localized field name`() {
        val r = BackupCodec.decode("""{"version":3,"coupons":[{"id":1,"sender":"s","receivedAt":1}]}""")
        r as BackupCodec.DecodeResult.Failure
        assertEquals("קופון מס' 1 בקובץ אינו תקין (קוד)", r.message.resolve(ctx))
    }

    @Test
    fun `equality is by resource id and arguments - language independent`() {
        assertEquals(UiText.res(R.string.rescan_none, 2), UiText.res(R.string.rescan_none, 2))
        assertNotEquals(UiText.res(R.string.rescan_none, 2), UiText.res(R.string.rescan_none, 3))
    }
}
