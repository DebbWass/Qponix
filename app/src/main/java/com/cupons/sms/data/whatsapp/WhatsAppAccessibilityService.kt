package com.cupons.sms.data.whatsapp

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.cupons.sms.data.ingest.MessageIngestor
import com.cupons.sms.data.prefs.AppPreferences
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * WhatsAppAccessibilityService — מאזין להתראות WhatsApp / WhatsApp Business וסורק לקופונים.
 *
 * הערכים נשלפים מהאירוע **בתוך** onAccessibilityEvent ([WhatsAppNotificationExtractor]);
 * רק אחר כך עוברים לעבודה אסינכרונית ב-[MessageIngestor] (פרסור → שמירה אטומית עם dedup → התראה).
 * עדכון חוזר של אותה התראה (WhatsApp עושה זאת בכל הודעה חדשה) נתפס כ-DUPLICATE.
 *
 * כדי להפעיל: Settings → Accessibility → Qponix → הפעל
 */
@AndroidEntryPoint
class WhatsAppAccessibilityService : AccessibilityService() {

    @Inject lateinit var ingestor: MessageIngestor
    @Inject lateinit var prefs   : AppPreferences

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        private const val TAG = "WAAccessibility"
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        // חילוץ סינכרוני — האירוע אינו תקף אחרי החזרה מה-callback
        val message = WhatsAppNotificationExtractor.extract(event, System.currentTimeMillis()) ?: return

        scope.launch {
            try {
                if (!prefs.whatsappEnabled.first()) return@launch
                Log.d(TAG, "whatsapp notification received: texts=${message.texts.size}")
                for (entry in message.entries) {
                    val outcome = ingestor.ingest(
                        sourceId   = WhatsAppNotificationExtractor.sourceId(message, entry.text),
                        sender     = message.senderFor(entry),   // "WhatsApp - <שם השולח>"
                        body       = entry.text,
                        receivedAt = message.postedAt
                    )
                    Log.d(TAG, "whatsapp ingest: $outcome")
                }
            } catch (e: Exception) {
                Log.e(TAG, "whatsapp ingest failed: ${e.javaClass.simpleName}")
            }
        }
    }

    override fun onInterrupt() {
        Log.d(TAG, "Accessibility service interrupted")
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.d(TAG, "WhatsApp Accessibility Service connected")
    }

    override fun onDestroy() {
        // ביטול ה-scope כדי למנוע דליפת coroutines בעת ניתוק השירות
        scope.cancel()
        super.onDestroy()
    }
}
