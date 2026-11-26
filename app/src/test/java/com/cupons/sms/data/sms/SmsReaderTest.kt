package com.cupons.sms.data.sms

import android.Manifest
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * SmsReader (סקירה הנדסית, שלב 3): אין הרשאה ≠ תיבה ריקה; כישלון Provider ≠ "אין קופונים".
 */
@RunWith(RobolectricTestRunner::class)
class SmsReaderTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val reader = SmsReader(app, SmsParser())

    @Test
    fun `missing READ_SMS is reported as permission denied`() = runTest {
        shadowOf(app).denyPermissions(Manifest.permission.READ_SMS)
        val result = reader.readAll(emptySet())
        assertTrue(result.permissionDenied)
        assertTrue(result.messages.isEmpty())
    }

    @Test
    fun `provider that returns no cursor is a failure not an empty inbox`() = runTest {
        // ב-Robolectric אין SMS provider רשום — query מחזיר null
        shadowOf(app).grantPermissions(Manifest.permission.READ_SMS)
        val result = reader.readAll(emptySet())
        assertEquals(0, result.sourcesScanned)
        assertEquals(2, result.sourcesFailed)
    }
}
