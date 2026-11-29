package com.cupons.sms.domain.usecase

import android.util.Log
import com.cupons.sms.data.prefs.AppPreferences
import com.cupons.sms.data.sms.SmsReader
import com.cupons.sms.domain.model.Coupon
import com.cupons.sms.domain.repository.CouponRepository
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import kotlin.coroutines.coroutineContext

/** מצב סריקת Inbox — מבחין בין "ריק" ל"נכשל" */
enum class ScanStatus {
    /** כל התיקיות נקראו */
    COMPLETE,
    /** חלק מהתיקיות לא נקראו — התוצאות חלקיות */
    PARTIAL,
    /** אף תיקייה לא נקראה */
    FAILED,
    /** אין הרשאת READ_SMS */
    PERMISSION_DENIED
}

/**
 * ImportFromSmsUseCase — ייבוא קופונים מ-SMS.
 *
 * כל סריקה: קורא את כל ה-inbox, מדלג על IDs שכבר טופלו.
 * IDs שטופלו = שכבר ב-DB + שנדחו על ידי המשתמשת.
 * כל הכנסה אטומית (dedup + insert בטרנזקציה) — גם מול קליטה בזמן-אמת מקבילה.
 */
class ImportFromSmsUseCase @Inject constructor(
    private val smsReader: SmsReader,
    private val repository: CouponRepository,
    private val prefs: AppPreferences
) {
    companion object {
        private const val TAG = "ImportFromSmsUseCase"
    }

    suspend operator fun invoke(): ImportResult {
        // IDs שיש לדלג עליהם — כבר יובאו לDB או נדחו על ידי המשתמשת
        val existingIds    = repository.getImportedSmsIds()
        val rejectedIds    = prefs.getRejectedSmsIds()
        val idsToSkip       = existingIds + rejectedIds
        val customKeywords  = prefs.customKeywords.first().toList()
        val customBlacklist = prefs.customBlacklist.first().toList()
        Log.d(TAG, "idsToSkip: ${idsToSkip.size} (existing=${existingIds.size}, rejected=${rejectedIds.size})")

        // סריקה — SmsReader מדלג אוטומטית על idsToSkip
        val scan = smsReader.readAll(idsToSkip, customKeywords, customBlacklist, prefs.dateHints())
        val status = when {
            scan.permissionDenied -> ScanStatus.PERMISSION_DENIED
            scan.sourcesScanned == 0 && scan.sourcesFailed > 0 -> ScanStatus.FAILED
            scan.sourcesFailed > 0 -> ScanStatus.PARTIAL
            else -> ScanStatus.COMPLETE
        }

        var imported = 0
        var duplicates = 0
        val pending  = mutableListOf<Coupon>()

        for (msg in scan.messages) {
            coroutineContext.ensureActive()
            val coupon = Coupon(
                smsId            = msg.smsId,
                sender           = msg.sender,
                rawSmsBody       = msg.body,
                couponCode       = msg.parsed.couponCode,
                originalAmount   = msg.parsed.originalAmount,
                remainingBalance = msg.parsed.originalAmount,
                currency         = msg.parsed.currency,
                merchantName     = msg.parsed.merchantName,
                websiteUrl       = msg.parsed.websiteUrl,
                receivedAt       = msg.receivedAt,
                expiresAt        = msg.parsed.expiresAt,
                confidence       = msg.parsed.confidence,
                isPending        = msg.parsed.requiresUserConfirmation
            )

            val id = repository.insertCoupon(coupon)
            when {
                id <= 0 -> duplicates++
                coupon.isPending -> pending.add(coupon.copy(id = id))
                else -> imported++
            }
        }

        Log.d(TAG, "Done: status=$status imported=$imported pending=${pending.size} duplicates=$duplicates")
        return ImportResult(
            imported            = imported,
            pendingConfirmation = pending,
            duplicates          = duplicates,
            status              = status
        )
    }
}

data class ImportResult(
    val imported: Int,
    val pendingConfirmation: List<Coupon>,
    val duplicates: Int = 0,
    val status: ScanStatus = ScanStatus.COMPLETE
)
