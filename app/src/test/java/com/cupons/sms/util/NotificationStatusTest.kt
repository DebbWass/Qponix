package com.cupons.sms.util

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * מצב התראות אפקטיבי (סקירה הנדסית, שלב 3): הרשאה (API 33+), התראות האפליקציה, ערוץ.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotificationStatusTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val helper = NotificationHelper(app)
    private val manager get() = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Before
    fun setup() {
        helper.createChannels()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(manager).setNotificationsEnabled(true)
    }

    @Test
    fun `enabled when permission granted and channel on`() {
        assertEquals(NotificationStatus.ENABLED, helper.status(NotificationHelper.CHANNEL_NEW))
    }

    @Test
    fun `fresh install on Android 13+ without the permission reports it`() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertEquals(NotificationStatus.PERMISSION_REQUIRED, helper.status(NotificationHelper.CHANNEL_NEW))
        assertEquals(NotificationStatus.PERMISSION_REQUIRED, helper.status(NotificationHelper.CHANNEL_EXPIRY))
    }

    @Test
    fun `app-level block is reported`() {
        shadowOf(manager).setNotificationsEnabled(false)
        assertEquals(NotificationStatus.APP_DISABLED, helper.status(NotificationHelper.CHANNEL_NEW))
    }

    @Test
    fun `channel-level block is reported per channel`() {
        // מדמה משתמש שכיבה את הערוץ בהגדרות המערכת
        manager.deleteNotificationChannel(NotificationHelper.CHANNEL_EXPIRY)
        manager.createNotificationChannel(
            NotificationChannel(NotificationHelper.CHANNEL_EXPIRY, "x", NotificationManager.IMPORTANCE_NONE)
        )
        val status = helper.status(NotificationHelper.CHANNEL_EXPIRY)
        assertEquals(NotificationStatus.CHANNEL_DISABLED, status)
        assertEquals(NotificationStatus.ENABLED, helper.status(NotificationHelper.CHANNEL_NEW))
    }
}
