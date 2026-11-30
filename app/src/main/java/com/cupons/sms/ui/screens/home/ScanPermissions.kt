package com.cupons.sms.ui.screens.home

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build

/**
 * ההרשאות שמבקשים בלחיצה על "סריקת SMS".
 *
 * הרשאת ההתראות (Android 13+) מתבקשת **יחד** עם הרשאות ה-SMS — כלומר בהיכרות הראשונה עם האפליקציה —
 * כדי שמשתמשת חדשה תקבל התראות "קופון חדש" בלי להיכנס להגדרות. כשהרשאות ה-SMS כבר ניתנו, הסריקה לא
 * שואלת שוב על התראות (אחרי סירוב — המתגים במסך ההגדרות מבקשים אותה מחדש).
 */
object ScanPermissions {

    val SMS = listOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)

    @SuppressLint("InlinedApi") // POST_NOTIFICATIONS נכלל רק כש-sdkInt >= 33
    fun toRequest(sdkInt: Int, isGranted: (String) -> Boolean): List<String> {
        val missingSms = SMS.filterNot(isGranted)
        if (missingSms.isEmpty()) return emptyList()
        val needsNotifications = sdkInt >= Build.VERSION_CODES.TIRAMISU &&
            !isGranted(Manifest.permission.POST_NOTIFICATIONS)
        return if (needsNotifications) missingSms + Manifest.permission.POST_NOTIFICATIONS else missingSms
    }
}
