package com.cupons.sms.util

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.cupons.sms.data.whatsapp.WhatsAppAccessibilityService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** מצב הגישות שהמערכת העניקה בפועל — מוצג במסך ההגדרות ומתרענן בכל חזרה למסך */
data class SystemStatus(
    val newCouponNotifications: NotificationStatus = NotificationStatus.ENABLED,
    val expiryNotifications: NotificationStatus = NotificationStatus.ENABLED,
    /** READ_SMS — סריקת Inbox */
    val smsReadGranted: Boolean = true,
    /** RECEIVE_SMS — קליטה בזמן-אמת */
    val smsReceiveGranted: Boolean = true,
    /** שירות הנגישות של WhatsApp מופעל בהגדרות המערכת */
    val accessibilityServiceEnabled: Boolean = false
)

/**
 * קריאת הרשאות ומצב מערכת אפקטיבי (הרשאות, ערוצי התראה, שירות נגישות).
 * מופרד ל-class מוזרק כדי שה-ViewModel יהיה בדיק בלי Context.
 */
@Singleton
class SystemAccess @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notificationHelper: NotificationHelper
) {
    fun current(): SystemStatus = SystemStatus(
        newCouponNotifications      = notificationHelper.status(NotificationHelper.CHANNEL_NEW),
        expiryNotifications         = notificationHelper.status(NotificationHelper.CHANNEL_EXPIRY),
        smsReadGranted              = granted(Manifest.permission.READ_SMS),
        smsReceiveGranted           = granted(Manifest.permission.RECEIVE_SMS),
        accessibilityServiceEnabled = isAccessibilityServiceEnabled()
    )

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun isAccessibilityServiceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val ours = ComponentName(context, WhatsAppAccessibilityService::class.java)
        return enabled.split(':').any { entry ->
            ComponentName.unflattenFromString(entry)?.let {
                it.packageName == ours.packageName && it.className == ours.className
            } ?: false
        }
    }
}
