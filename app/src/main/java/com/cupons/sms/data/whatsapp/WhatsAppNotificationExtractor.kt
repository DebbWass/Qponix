package com.cupons.sms.data.whatsapp

import android.app.Notification
import android.os.Parcelable
import android.view.accessibility.AccessibilityEvent

/**
 * ערכים immutable שחולצו מאירוע נגישות של WhatsApp — בטוחים לשימוש אחרי שה-callback חזר.
 *
 * @param sender    "WhatsApp" או "WhatsApp Business" — מקור קריא (לא שם חבילה) וגם מפתח dedup
 * @param texts     טקסטים מועמדים לפרסור (ייחודיים, לא ריקים)
 */
data class WhatsAppMessage(
    val packageName: String,
    val sender: String,
    val texts: List<String>,
    val postedAt: Long
)

/**
 * חילוץ סינכרוני של תוכן התראת WhatsApp.
 *
 * Android מבטיח גישה ל-AccessibilityEvent רק בזמן onAccessibilityEvent — האירוע עשוי
 * להיות ממוחזר אחרי החזרה. לכן כל הערכים נשלפים כאן, לפני dispatch לעבודה אסינכרונית
 * (באג קודם: event.parcelableData נקרא בתוך coroutine).
 */
object WhatsAppNotificationExtractor {

    /** חבילות נתמכות (מאושר: WhatsApp + WhatsApp Business) */
    val SUPPORTED_PACKAGES = mapOf(
        "com.whatsapp"     to "WhatsApp",
        "com.whatsapp.w4b" to "WhatsApp Business"
    )

    fun extract(event: AccessibilityEvent, now: Long): WhatsAppMessage? =
        extract(event.eventType, event.packageName, event.parcelableData, now)

    /** גרסה טהורה (ללא AccessibilityEvent) לבדיקות */
    fun extract(eventType: Int, packageName: CharSequence?, data: Parcelable?, now: Long): WhatsAppMessage? {
        if (eventType != AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) return null
        val pkg = packageName?.toString() ?: return null
        val sender = SUPPORTED_PACKAGES[pkg] ?: return null
        val notification = data as? Notification ?: return null
        val extras = notification.extras

        val candidates = buildList {
            // BIG_TEXT מכיל את ההודעה המלאה; TEXT עלול להיות מקוצר
            val primary = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras?.getCharSequence(Notification.EXTRA_TEXT)
            primary?.let { add(it.toString()) }
            // InboxStyle — כמה הודעות בהתראה אחת
            extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { add(it.toString()) }
            if (isEmpty()) notification.tickerText?.let { add(it.toString()) }
        }
        val texts = candidates.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (texts.isEmpty()) return null   // אין טקסט שמיש (למשל התראת סיכום ריקה)

        val postedAt = notification.`when`.takeIf { it > 0 } ?: now
        return WhatsAppMessage(pkg, sender, texts, postedAt)
    }

    /** מזהה מקור יציב לטקסט — אותה הודעה באותה התראה מקבלת אותו מזהה */
    fun sourceId(message: WhatsAppMessage, text: String): String =
        "${message.packageName}_wa_${message.postedAt}_${text.hashCode()}"
}
