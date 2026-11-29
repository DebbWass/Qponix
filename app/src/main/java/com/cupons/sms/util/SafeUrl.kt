package com.cupons.sms.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URI

/**
 * אימות ופתיחה בטוחה של קישורי מימוש (סקירה הנדסית, שלב 5).
 * רק http / https עם host; כתובת בלי scheme ("shop.co.il/x") מקבלת https://.
 * נאכף בגבול הפתיחה — כך גם כתובות משחזור גיבוי או הזנה ידנית ישנה מוגנות.
 */
object SafeUrl {

    /** @return כתובת מנורמלת, או null אם אינה כתובת http/https תקינה */
    fun normalize(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.any { it.isWhitespace() }) return null
        val withScheme = if (Regex("""^[a-zA-Z][a-zA-Z0-9+.\-]*://""").containsMatchIn(trimmed)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        return try {
            val uri = URI(withScheme)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host
            if ((scheme == "http" || scheme == "https") && !host.isNullOrBlank() && host.contains('.')) {
                withScheme
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * פותח את הכתובת בדפדפן. @return false אם הכתובת לא תקינה או שאין אפליקציה שיכולה לפתוח אותה.
     */
    fun open(context: Context, raw: String?): Boolean {
        val url = normalize(raw) ?: return false
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        // מחוץ ל-Activity (Context של אפליקציה) המערכת דורשת NEW_TASK
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }
}
