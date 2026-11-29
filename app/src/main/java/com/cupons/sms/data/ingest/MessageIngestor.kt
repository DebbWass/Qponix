package com.cupons.sms.data.ingest

import com.cupons.sms.data.prefs.AppPreferences
import com.cupons.sms.data.sms.SmsParser
import com.cupons.sms.domain.model.Coupon
import com.cupons.sms.domain.repository.CouponRepository
import com.cupons.sms.util.NewCouponNotificationPolicy
import com.cupons.sms.util.NotificationHelper
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** תוצאת קליטה של הודעה בודדת (זמן-אמת: SMS / WhatsApp) */
enum class IngestOutcome {
    /** ההודעה לא זוהתה כקופון */
    NOT_A_COUPON,
    /** המשתמש דחה בעבר את מזהה המקור הזה */
    REJECTED_BEFORE,
    /** אותה הודעה כבר נקלטה (sms_id קיים או כפילות קוד+שולח בחלון 24 שעות) */
    DUPLICATE,
    /** נשמר כקופון פעיל */
    SAVED,
    /** נשמר כקופון ממתין לאישור */
    SAVED_PENDING
}

/**
 * MessageIngestor — מסלול קליטה משותף לזמן-אמת (SmsReceiver + WhatsAppAccessibilityService):
 * פרסור (כולל מילות מפתח / רשימה שחורה מותאמות) → בניית קופון → הכנסה אטומית עם dedup
 * → התראה לפי [NewCouponNotificationPolicy] והמתג "קופון חדש".
 *
 * מאחד התנהגות שהייתה שונה בין SMS ל-WhatsApp (למשל: SMS ממתין שלח "קופון חדש!",
 * WhatsApp ממתין לא שלח כלום) — ומאפשר בדיקה ללא BroadcastReceiver / AccessibilityService.
 */
@Singleton
class MessageIngestor @Inject constructor(
    private val parser: SmsParser,
    private val repository: CouponRepository,
    private val prefs: AppPreferences,
    private val notificationHelper: NotificationHelper
) {
    companion object {
        // בסיס ל-ID של התראות "קופון חדש" — יציב לפי id הקופון,
        // ומופרד מטווח ההתראות של ExpiryNotificationWorker (100_000+)
        const val NEW_COUPON_NOTIF_BASE = 200_000L
    }

    suspend fun ingest(sourceId: String, sender: String, body: String, receivedAt: Long): IngestOutcome {
        if (body.isBlank()) return IngestOutcome.NOT_A_COUPON
        if (sourceId in prefs.getRejectedSmsIds()) return IngestOutcome.REJECTED_BEFORE

        val customKeywords  = prefs.customKeywords.first().toList()
        val customBlacklist = prefs.customBlacklist.first().toList()
        val parsed = parser.parse(body, sender, receivedAt, customKeywords, customBlacklist, prefs.dateHints())
            ?: return IngestOutcome.NOT_A_COUPON

        val pending = parsed.requiresUserConfirmation
        val coupon = Coupon(
            smsId            = sourceId,
            sender           = sender,
            rawSmsBody       = body,
            couponCode       = parsed.couponCode,
            originalAmount   = parsed.originalAmount,
            remainingBalance = parsed.originalAmount,
            currency         = parsed.currency,
            merchantName     = parsed.merchantName,
            websiteUrl       = parsed.websiteUrl,
            receivedAt       = receivedAt,
            expiresAt        = parsed.expiresAt,
            confidence       = parsed.confidence,
            isPending        = pending
        )

        val insertedId = repository.insertCoupon(coupon)
        if (insertedId <= 0) return IngestOutcome.DUPLICATE

        val notice = NewCouponNotificationPolicy.decide(
            newCouponNotificationsEnabled = prefs.newCouponNotificationsEnabled.first(),
            isPending = pending
        )
        if (notice != null) {
            notificationHelper.notifyNewCoupon(
                couponCode   = parsed.couponCode,
                merchantName = parsed.merchantName,
                notice       = notice,
                notifId      = (NEW_COUPON_NOTIF_BASE + insertedId % 100_000).toInt(),
                gender       = prefs.grammaticalGender.first()
            )
        }
        return if (pending) IngestOutcome.SAVED_PENDING else IngestOutcome.SAVED
    }
}
