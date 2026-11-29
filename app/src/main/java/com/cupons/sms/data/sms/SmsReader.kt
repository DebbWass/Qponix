package com.cupons.sms.data.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/**
 * תוצאת סריקת SMS — מבחינה בין "אין קופונים" לבין "הסריקה נכשלה".
 *
 * @param sourcesScanned   מספר התיקיות (Inbox / Sent) שנקראו בהצלחה
 * @param sourcesFailed    מספר התיקיות שהקריאה מהן נכשלה
 * @param permissionDenied אין הרשאת READ_SMS (לא נסרק דבר)
 */
data class SmsScanResult(
    val messages: List<RawSmsMessage>,
    val sourcesScanned: Int,
    val sourcesFailed: Int,
    val permissionDenied: Boolean = false
)

/**
 * SmsReader — קורא את כל הודעות ה-SMS מה-ContentProvider.
 *
 * אסטרטגיית כפילויות:
 * - סורק את כל ה-inbox בכל פעם (ללא LIMIT ללא timestamp)
 * - מדלג על IDs שכבר טופלו (יובאו / נדחו) — מועבר ב-idsToSkip
 * - כך אף קופון לא מפוספס, גם אם הגיע באיחור
 *
 * הקריאה והפרסור רצים על Dispatchers.IO ותומכים בביטול (בדיקה בכל שורה).
 */
@Singleton
class SmsReader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val parser: SmsParser
) {
    companion object {
        private const val TAG = "SmsReader"
    }

    /**
     * סורק את ה-Inbox וה-Sent ומחזיר הודעות שזוהו כקופונים.
     *
     * שני מקורות נסרקים כדי לתפוס גם הודעות ששלחת לעצמך (נשמרות ב-Sent).
     *
     * @param idsToSkip  מזהי SMS לדלג עליהם (כבר יובאו או נדחו בעבר)
     */
    suspend fun readAll(
        idsToSkip: Set<String>,
        customKeywords: List<String> = emptyList(),
        customBlacklist: List<String> = emptyList(),
        hints: DateHints = DateHints()
    ): SmsScanResult = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "READ_SMS not granted — scan skipped")
            return@withContext SmsScanResult(emptyList(), 0, 0, permissionDenied = true)
        }

        val results = mutableListOf<RawSmsMessage>()
        var scanned = 0
        var failed = 0
        var denied = false

        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE,
        )

        // נסרוק גם Inbox וגם Sent — הודעה ששלחת לעצמך תופיע ב-Sent
        val urisToScan = listOf(
            Telephony.Sms.Inbox.CONTENT_URI to "Inbox",
            Telephony.Sms.Sent.CONTENT_URI  to "Sent"
        )

        for ((uri, label) in urisToScan) {
            coroutineContext.ensureActive()
            try {
                val cursor = context.contentResolver.query(
                    uri,
                    projection,
                    null,
                    null,
                    "${Telephony.Sms.DATE} DESC"
                )
                if (cursor == null) {
                    // ה-Provider לא החזיר cursor — כישלון, לא "תיקייה ריקה"
                    failed++
                    Log.e(TAG, "[$label] provider returned no cursor")
                    continue
                }
                cursor.use {
                    val idCol   = it.getColumnIndexOrThrow(Telephony.Sms._ID)
                    val addrCol = it.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                    val bodyCol = it.getColumnIndexOrThrow(Telephony.Sms.BODY)
                    val dateCol = it.getColumnIndexOrThrow(Telephony.Sms.DATE)

                    Log.d(TAG, "[$label] Total SMS: ${it.count} | idsToSkip: ${idsToSkip.size}")

                    while (it.moveToNext()) {
                        coroutineContext.ensureActive()   // ביטול סריקה ארוכה
                        val smsId  = it.getString(idCol) ?: continue
                        // דלג על IDs שכבר טופלו — מניעת כפילויות
                        if (smsId in idsToSkip) continue

                        val sender = it.getString(addrCol) ?: ""
                        val body   = it.getString(bodyCol) ?: ""
                        val date   = it.getLong(dateCol)

                        val parsed = parser.parse(body, sender, date, customKeywords, customBlacklist, hints)
                            ?: continue

                        results.add(RawSmsMessage(smsId, sender, body, date, parsed))
                    }
                }
                scanned++
            } catch (e: SecurityException) {
                // ההרשאה נשללה/הוגבלה (למשל ע"י מדיניות התקנה) באמצע
                denied = true
                failed++
                Log.e(TAG, "[$label] READ_SMS denied by provider")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                failed++
                Log.e(TAG, "[$label] Error reading SMS: ${e.javaClass.simpleName}")
            }
        }

        Log.d(TAG, "scan done: candidates=${results.size} scanned=$scanned failed=$failed")
        SmsScanResult(results, scanned, failed, permissionDenied = denied && scanned == 0)
    }
}

data class RawSmsMessage(
    val smsId: String,
    val sender: String,
    val body: String,
    val receivedAt: Long,
    val parsed: ParsedSmsData
)
