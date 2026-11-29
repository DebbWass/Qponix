package com.cupons.sms.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.cupons.sms.ui.MainActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** מצב אפקטיבי של יכולת המערכת להציג התראות בערוץ מסוים */
enum class NotificationStatus {
    /** ההתראות יוצגו */
    ENABLED,
    /** Android 13+: לא ניתנה הרשאת POST_NOTIFICATIONS (או שנשללה) */
    PERMISSION_REQUIRED,
    /** ההתראות של האפליקציה כבויות בהגדרות המערכת */
    APP_DISABLED,
    /** הערוץ הספציפי כבוי בהגדרות המערכת */
    CHANNEL_DISABLED
}

/** סוג התראת קליטה — לפי מדיניות שאושרה (סקירה הנדסית, שלב 3) */
enum class NewCouponNotice { NEW, PENDING }

/**
 * מדיניות התראות קליטה — פונקציה טהורה:
 *  - המתג "קופון חדש" כבוי → אין התראה (SMS ו-WhatsApp כאחד).
 *  - קופון ממתין לאישור → התראת "ממתין לאישורך".
 *  - אחרת → "קופון חדש".
 * תזכורות תפוגה לא נשלחות לקופונים ממתינים (נאכף בשאילתה).
 */
object NewCouponNotificationPolicy {
    fun decide(newCouponNotificationsEnabled: Boolean, isPending: Boolean): NewCouponNotice? = when {
        !newCouponNotificationsEnabled -> null
        isPending -> NewCouponNotice.PENDING
        else -> NewCouponNotice.NEW
    }
}

@Singleton
class NotificationHelper @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        const val CHANNEL_EXPIRY   = "coupon_expiry"
        const val CHANNEL_NEW      = "new_coupon"
    }

    fun createChannels() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager

        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_EXPIRY,
                "פקיעת תוקף קופונים",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "התראה לפני שקופון עומד לפוג"
            }
        )

        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_NEW,
                "קופון חדש",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "קופון חדש או ממתין לאישור זוהה מהודעת SMS או WhatsApp"
            }
        )
    }

    /** מצב אפקטיבי: הרשאה (API 33+) → התראות האפליקציה → הערוץ */
    fun status(channelId: String): NotificationStatus {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return NotificationStatus.PERMISSION_REQUIRED
        val compat = NotificationManagerCompat.from(context)
        if (!compat.areNotificationsEnabled()) return NotificationStatus.APP_DISABLED
        val channel = compat.getNotificationChannel(channelId)
        if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) {
            return NotificationStatus.CHANNEL_DISABLED
        }
        return NotificationStatus.ENABLED
    }

    fun notifyExpiringSoon(couponCode: String, merchantName: String?, daysLeft: Int, notifId: Int) {
        val merchant = merchantName ?: "קופון"
        val title    = "קופון עומד לפוג"
        val text     = "$merchant — קוד: $couponCode יפוג בעוד $daysLeft ימים"

        val notification = NotificationCompat.Builder(context, CHANNEL_EXPIRY)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openAppIntent(notifId))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            // במסך נעול — בלי קוד המימוש
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(CHANNEL_EXPIRY, title, "קופון יפוג בעוד $daysLeft ימים"))
            .build()

        safeNotify(notifId, notification)
    }

    /**
     * התראת קליטה (קופון חדש / ממתין לאישור). במסך נעול מוצגת גרסה ציבורית ללא קוד המימוש.
     */
    fun notifyNewCoupon(couponCode: String, merchantName: String?, notice: NewCouponNotice, notifId: Int) {
        val merchant = merchantName ?: "שולח לא ידוע"
        val title = when (notice) {
            NewCouponNotice.NEW     -> "קופון חדש!"
            NewCouponNotice.PENDING -> "קופון ממתין לאישורך"
        }
        val text = when (notice) {
            NewCouponNotice.NEW     -> "$merchant — קוד: $couponCode"
            NewCouponNotice.PENDING -> "$merchant — קוד: $couponCode. יש לאשר או לדחות באפליקציה"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_NEW)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openAppIntent(notifId))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(CHANNEL_NEW, title, "פתח את Qponix לפרטים"))
            .build()

        safeNotify(notifId, notification)
    }

    private fun openAppIntent(requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun publicVersion(channel: String, title: String, text: String) =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .build()

    /**
     * בדיקת הרשאת POST_NOTIFICATIONS (נדרשת מ-API 33). לפני כן — תמיד מותר.
     */
    private fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * שליחת התראה בטוחה — בודק הרשאה, וגם עוטף ב-try/catch כי ההרשאה
     * עלולה להישלל בין הבדיקה לקריאה (וגם משתיק את אזהרת ה-lint).
     */
    private fun safeNotify(notifId: Int, notification: android.app.Notification) {
        if (!canPostNotifications()) return
        try {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        } catch (e: SecurityException) {
            // ההרשאה נשללה — מתעלמים בשקט
        }
    }
}
