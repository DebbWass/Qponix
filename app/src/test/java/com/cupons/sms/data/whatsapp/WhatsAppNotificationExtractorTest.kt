package com.cupons.sms.data.whatsapp

import android.app.Notification
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * חילוץ סינכרוני של התראת WhatsApp (סקירה הנדסית, שלב 3):
 * הערכים נשלפים בתוך ה-callback; מקרים ללא טקסט שמיש; WhatsApp + Business.
 */
@RunWith(RobolectricTestRunner::class)
class WhatsAppNotificationExtractorTest {

    private val type = AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED

    private fun notification(
        text: String? = null,
        bigText: String? = null,
        lines: Array<CharSequence>? = null,
        ticker: String? = null,
        `when`: Long = 5_000L
    ): Notification = Notification.Builder(ApplicationProvider.getApplicationContext(), "c")
        .setWhen(`when`)
        .build().apply {
            extras = Bundle().apply {
                text?.let { putCharSequence(Notification.EXTRA_TEXT, it) }
                bigText?.let { putCharSequence(Notification.EXTRA_BIG_TEXT, it) }
                lines?.let { putCharSequenceArray(Notification.EXTRA_TEXT_LINES, it) }
            }
            tickerText = ticker
        }

    @Test
    fun `extracts immutable values for WhatsApp`() {
        val msg = WhatsAppNotificationExtractor.extract(type, "com.whatsapp", notification(text = "קוד: AB12CD34"), 1L)
        assertNotNull(msg)
        assertEquals("WhatsApp", msg!!.sender)
        assertEquals(listOf("קוד: AB12CD34"), msg.texts)
        assertEquals(5_000L, msg.postedAt)
    }

    @Test
    fun `WhatsApp Business is supported with a readable sender`() {
        val msg = WhatsAppNotificationExtractor.extract(type, "com.whatsapp.w4b", notification(text = "x"), 1L)
        assertEquals("WhatsApp Business", msg!!.sender)
    }

    @Test
    fun `big text is preferred and inbox lines are included`() {
        val msg = WhatsAppNotificationExtractor.extract(
            type, "com.whatsapp",
            notification(text = "קצר…", bigText = "הודעה מלאה עם קוד", lines = arrayOf("שורה 1", "שורה 1", "שורה 2")),
            1L
        )!!
        assertEquals(listOf("הודעה מלאה עם קוד", "שורה 1", "שורה 2"), msg.texts)
    }

    @Test
    fun `no usable text yields null`() {
        assertNull(WhatsAppNotificationExtractor.extract(type, "com.whatsapp", notification(text = "   "), 1L))
        assertNull(WhatsAppNotificationExtractor.extract(type, "com.whatsapp", notification(), 1L))
    }

    @Test
    fun `other packages, event types and payloads are ignored`() {
        assertNull(WhatsAppNotificationExtractor.extract(type, "org.telegram", notification(text = "x"), 1L))
        assertNull(WhatsAppNotificationExtractor.extract(AccessibilityEvent.TYPE_VIEW_CLICKED, "com.whatsapp", notification(text = "x"), 1L))
        assertNull(WhatsAppNotificationExtractor.extract(type, "com.whatsapp", null, 1L))
        assertNull(WhatsAppNotificationExtractor.extract(type, null, notification(text = "x"), 1L))
    }

    @Test
    fun `source id is stable for the same text and differs between texts`() {
        val msg = WhatsAppNotificationExtractor.extract(type, "com.whatsapp", notification(text = "a"), 1L)!!
        assertEquals(
            WhatsAppNotificationExtractor.sourceId(msg, "a"),
            WhatsAppNotificationExtractor.sourceId(msg.copy(), "a")
        )
        assertNotEquals(
            WhatsAppNotificationExtractor.sourceId(msg, "a"),
            WhatsAppNotificationExtractor.sourceId(msg, "b")
        )
    }
}
