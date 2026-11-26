package com.cupons.sms.data.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.cupons.sms.data.ingest.MessageIngestor
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * SmsReceiver — מקבל הודעות SMS חדשות בזמן אמת.
 *
 * מוגדר ב-AndroidManifest עם action SMS_RECEIVED.
 * כל הודעה עוברת ל-[MessageIngestor] (פרסור → שמירה אטומית עם dedup → התראה לפי מדיניות).
 */
@AndroidEntryPoint
class SmsReceiver : BroadcastReceiver() {

    @Inject lateinit var ingestor: MessageIngestor

    // Scope ל-coroutines — SupervisorJob מבטיח שכישלון אחד לא יפיל אחרים
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        private const val TAG = "SmsReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        // חילוץ הודעות מה-Intent — ערכים immutable, לפני כל עבודה אסינכרונית
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        // מחבר הודעות רב-חלקיות לטקסט אחד
        val sender     = messages[0].originatingAddress ?: ""
        val body       = messages.joinToString("") { it.messageBody ?: "" }
        val receivedAt = messages[0].timestampMillis

        Log.d(TAG, "sms received")

        // goAsync — משאיר את התהליך חי עד finish(), אחרת המערכת עלולה
        // להרוג את התהליך לפני שהשמירה ב-DB מסתיימת (אובדן קופונים)
        val pendingResult = goAsync()

        scope.launch {
            try {
                // SMS חדש אין לו עדיין _ID של ה-Provider — מזהה סינתטי; כפילות מול סריקת
                // ה-Inbox נתפסת ע"י כלל קוד+שולח+24h בתוך הטרנזקציה של insertCoupon.
                val outcome = ingestor.ingest("${sender}_${receivedAt}", sender, body, receivedAt)
                Log.d(TAG, "sms ingest: $outcome")
            } catch (e: Exception) {
                Log.e(TAG, "sms ingest failed: ${e.javaClass.simpleName}")
            } finally {
                pendingResult.finish()
            }
        }
    }
}
