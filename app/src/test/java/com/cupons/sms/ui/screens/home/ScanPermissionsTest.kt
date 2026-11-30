package com.cupons.sms.ui.screens.home

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Test

/** ההרשאות שהכפתור "סריקת SMS" מבקש — כולל התראות ב-Android 13+ בבקשה הראשונה בלבד. */
class ScanPermissionsTest {

    private val readSms = Manifest.permission.READ_SMS
    private val receiveSms = Manifest.permission.RECEIVE_SMS
    private val notifications = Manifest.permission.POST_NOTIFICATIONS

    private fun request(sdk: Int, vararg granted: String) =
        ScanPermissions.toRequest(sdk) { it in granted }

    @Test
    fun `first scan on Android 13+ asks for SMS and notifications together`() {
        assertEquals(listOf(readSms, receiveSms, notifications), request(33))
        assertEquals(listOf(readSms, receiveSms, notifications), request(36))
    }

    @Test
    fun `before Android 13 notifications need no permission`() {
        assertEquals(listOf(readSms, receiveSms), request(32))
        assertEquals(listOf(readSms, receiveSms), request(26))
    }

    @Test
    fun `granted SMS means no request, even if notifications were refused`() {
        assertEquals(emptyList<String>(), request(34, readSms, receiveSms))
        assertEquals(emptyList<String>(), request(34, readSms, receiveSms, notifications))
    }

    @Test
    fun `a missing SMS permission is asked again with notifications if still missing`() {
        assertEquals(listOf(receiveSms, notifications), request(34, readSms))
        assertEquals(listOf(receiveSms), request(34, readSms, notifications))
    }
}
