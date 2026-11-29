package com.cupons.sms.data.whatsapp

import android.app.Notification
import android.app.Person
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.view.accessibility.AccessibilityEvent

/**
 * טקסט מועמד מתוך ההתראה + מי שלח אותו.
 *
 * @param author שם השולח בצ'אט (איש קשר / עסק; בקבוצה: "שולח (קבוצה)"), null אם לא ידוע
 */
data class WhatsAppText(val text: String, val author: String? = null)

/**
 * ערכים immutable שחולצו מאירוע נגישות של WhatsApp — בטוחים לשימוש אחרי שה-callback חזר.
 *
 * @param sender    "WhatsApp" או "WhatsApp Business" — מקור קריא (לא שם חבילה)
 * @param entries   טקסטים מועמדים לפרסור (ייחודיים, לא ריקים) עם שם השולח בצ'אט
 */
data class WhatsAppMessage(
    val packageName: String,
    val sender: String,
    val entries: List<WhatsAppText>,
    val postedAt: Long
) {
    val texts: List<String> get() = entries.map { it.text }

    /** השולח שנשמר בקופון: "WhatsApp - <שם>" או "WhatsApp" כשהשם לא ידוע */
    fun senderFor(entry: WhatsAppText): String =
        entry.author?.let { "$sender - $it" } ?: sender
}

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

        val title = cleanName(extras?.getCharSequence(Notification.EXTRA_TITLE))
        val conversationTitle = cleanName(extras?.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE))
        val isGroup = extras?.getBoolean(KEY_IS_GROUP_CONVERSATION) == true
        // התראת סיכום ("WhatsApp") — אין צ'אט אחד; השורות בפורמט "שם: הודעה"
        val genericTitle = title == null || title in SUPPORTED_PACKAGES.values
        val groupName = if (isGroup) conversationTitle ?: title?.substringBefore(": ")?.let(::cleanName) else null
        val chatName = if (!isGroup && !genericTitle) title else null

        fun author(who: String?): String? = when {
            groupName != null && who != null -> "$who ($groupName)"
            groupName != null                -> groupName
            else                             -> who ?: chatName
        }

        /** "שם: הודעה" → (הודעה, שם) — רק היכן ש-WhatsApp מוסיף קידומת שולח (קבוצה / שורות סיכום) */
        fun splitPrefixed(line: String): WhatsAppText {
            val m = PREFIXED_LINE.matchEntire(stripBidi(line).trim())
            val who = m?.let { cleanName(it.groupValues[1]) }
            return if (m != null && who != null) WhatsAppText(m.groupValues[2], author(who))
            else WhatsAppText(line, author(null))
        }

        val candidates = buildList {
            // MessagingStyle — כל הודעה עם השולח שלה (המקור האמין ביותר לשם)
            extras?.messageBundles()?.forEach { b ->
                val text = b.getCharSequence(KEY_TEXT)?.toString() ?: return@forEach
                add(WhatsAppText(text, author(cleanName(b.messageSender()))))
            }
            // BIG_TEXT מכיל את ההודעה המלאה; TEXT עלול להיות מקוצר
            val primary = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras?.getCharSequence(Notification.EXTRA_TEXT)
            primary?.let { add(if (isGroup) splitPrefixed(it.toString()) else WhatsAppText(it.toString(), author(null))) }
            // InboxStyle — כמה הודעות בהתראה אחת
            extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach {
                add(if (isGroup || genericTitle) splitPrefixed(it.toString()) else WhatsAppText(it.toString(), author(null)))
            }
            if (isEmpty()) notification.tickerText?.let { add(WhatsAppText(it.toString(), author(null))) }
        }
        // אותו טקסט ממקורות שונים — נשמר הראשון (MessagingStyle, עם שולח)
        val entries = candidates
            .map { it.copy(text = it.text.trim()) }
            .filter { it.text.isNotEmpty() }
            .distinctBy { it.text }
        if (entries.isEmpty()) return null   // אין טקסט שמיש (למשל התראת סיכום ריקה)

        val postedAt = notification.`when`.takeIf { it > 0 } ?: now
        return WhatsAppMessage(pkg, sender, entries, postedAt)
    }

    /** = Notification.EXTRA_IS_GROUP_CONVERSATION (API 28) — מפתח טקסט בלבד, קריא גם ב-API 26–27 */
    private const val KEY_IS_GROUP_CONVERSATION = "android.isGroupConversation"
    private const val KEY_TEXT = "text"
    private const val KEY_SENDER = "sender"
    private const val KEY_SENDER_PERSON = "sender_person"

    /** "שם: הודעה" — שם קצר בלי נקודתיים/שורה חדשה */
    private val PREFIXED_LINE = Regex("""^([^:\n]{1,60}):\s+(.+)$""", RegexOption.DOT_MATCHES_ALL)

    /** סימני כיווניות שוואטסאפ עוטף בהם שמות */
    private val BIDI = Regex("[\u200E\u200F\u202A-\u202E\u2066-\u2069]")

    /** מונה הודעות בסוף כותרת: "(2 messages)", "(3 הודעות)" */
    private val MESSAGE_COUNT_SUFFIX = Regex("""\s*\(\d+[^)]*\)\s*$""")

    private fun stripBidi(s: String): String = BIDI.replace(s, "")

    /** ניקוי שם לתצוגה: סימני כיווניות, "~" של מספר שאינו איש קשר, מונה הודעות */
    internal fun cleanName(raw: CharSequence?): String? {
        val s = stripBidi(raw?.toString() ?: return null).trim().removePrefix("~").trim()
        return MESSAGE_COUNT_SUFFIX.replace(s, "").trim().takeIf { it.isNotEmpty() }
    }

    private fun Bundle.messageBundles(): List<Bundle> =
        @Suppress("DEPRECATION")
        getParcelableArray(Notification.EXTRA_MESSAGES)?.filterIsInstance<Bundle>().orEmpty()

    private fun Bundle.messageSender(): CharSequence? {
        getCharSequence(KEY_SENDER)?.let { return it }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            (getParcelable<Parcelable>(KEY_SENDER_PERSON) as? Person)?.name?.let { return it }
        }
        return null
    }

    /** מזהה מקור יציב לטקסט — אותה הודעה באותה התראה מקבלת אותו מזהה */
    fun sourceId(message: WhatsAppMessage, text: String): String =
        "${message.packageName}_wa_${message.postedAt}_${text.hashCode()}"
}
