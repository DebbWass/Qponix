package com.cupons.sms.data.ingest

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cupons.sms.data.db.AppDatabase
import com.cupons.sms.data.prefs.AppPreferences
import com.cupons.sms.data.repository.CouponRepositoryImpl
import com.cupons.sms.data.sms.SmsParser
import com.cupons.sms.util.NewCouponNotice
import com.cupons.sms.util.NewCouponNotificationPolicy
import com.cupons.sms.util.NotificationHelper
import com.cupons.sms.util.GrammaticalGender
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * מסלול הקליטה בזמן-אמת (SMS + WhatsApp) — סקירה הנדסית, שלב 3:
 * מדיניות התראות (מתג "קופון חדש", ממתינים), כפילויות, דחייה קודמת.
 * Room in-memory אמיתי + SmsParser אמיתי; NotificationHelper ב-MockK.
 */
@RunWith(RobolectricTestRunner::class)
class MessageIngestorTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: CouponRepositoryImpl
    private val prefs: AppPreferences = mockk(relaxed = true)
    private val notifier: NotificationHelper = mockk(relaxed = true)
    private val newCouponToggle = MutableStateFlow(true)
    private lateinit var ingestor: MessageIngestor

    // ציון גבוה: קוד + סכום + תאריך → אוטומטי
    private val autoBody = "קיבלת גיפט קארד בשווי 150 ₪ קוד: AUTO7788 בתוקף עד 31/12/2030"
    // ציון נמוך: קוד בלבד → ממתין לאישור
    private val pendingBody = "קופון במתנה! קוד: PEND5566"

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = CouponRepositoryImpl(db, db.couponDao(), db.usageLogDao())
        coEvery { prefs.getRejectedSmsIds() } returns emptySet()
        every { prefs.customKeywords } returns flowOf(emptySet())
        every { prefs.customBlacklist } returns flowOf(emptySet())
        every { prefs.newCouponNotificationsEnabled } returns newCouponToggle
        every { prefs.grammaticalGender } returns flowOf(GrammaticalGender.FEMALE)
        ingestor = MessageIngestor(SmsParser(), repo, prefs, notifier)
    }

    @After
    fun teardown() = db.close()

    @Test
    fun `confident coupon is saved and announced as new`() = runTest {
        val outcome = ingestor.ingest("s_1", "Store", autoBody, 1_000L)
        assertEquals(IngestOutcome.SAVED, outcome)
        verify(exactly = 1) { notifier.notifyNewCoupon("AUTO7788", any(), NewCouponNotice.NEW, any(), GrammaticalGender.FEMALE) }
    }

    @Test
    fun `pending coupon is saved as pending and announced as awaiting approval`() = runTest {
        val outcome = ingestor.ingest("s_2", "Store", pendingBody, 1_000L)
        assertEquals(IngestOutcome.SAVED_PENDING, outcome)
        assertEquals("PEND5566", repo.getPendingCoupons().first().single().couponCode)
        verify(exactly = 1) { notifier.notifyNewCoupon("PEND5566", any(), NewCouponNotice.PENDING, any(), GrammaticalGender.FEMALE) }
    }

    @Test
    fun `new-coupon toggle off suppresses notifications but still saves`() = runTest {
        newCouponToggle.value = false
        assertEquals(IngestOutcome.SAVED, ingestor.ingest("s_3", "Store", autoBody, 1_000L))
        assertEquals(IngestOutcome.SAVED_PENDING, ingestor.ingest("s_4", "Other", pendingBody, 1_000L))
        verify(exactly = 0) { notifier.notifyNewCoupon(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `same message via a second intake path is a duplicate and not announced twice`() = runTest {
        assertEquals(IngestOutcome.SAVED, ingestor.ingest("Store_1000", "Store", autoBody, 1_000L))
        // אותה הודעה מסריקת Inbox / עדכון התראה — מזהה מקור אחר, זמן קרוב
        assertEquals(IngestOutcome.DUPLICATE, ingestor.ingest("42", "Store", autoBody, 61_000L))
        verify(exactly = 1) { notifier.notifyNewCoupon(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `previously rejected source id is skipped`() = runTest {
        coEvery { prefs.getRejectedSmsIds() } returns setOf("s_rej")
        assertEquals(IngestOutcome.REJECTED_BEFORE, ingestor.ingest("s_rej", "Store", autoBody, 1_000L))
        assertEquals(0, repo.getNonArchivedCoupons().first().size)
    }

    @Test
    fun `non coupon or blank text is ignored`() = runTest {
        assertEquals(IngestOutcome.NOT_A_COUPON, ingestor.ingest("s_5", "Mom", "מה שלומך?", 1_000L))
        assertEquals(IngestOutcome.NOT_A_COUPON, ingestor.ingest("s_6", "Mom", "   ", 1_000L))
        verify(exactly = 0) { notifier.notifyNewCoupon(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `notification policy table`() {
        assertEquals(NewCouponNotice.NEW, NewCouponNotificationPolicy.decide(true, isPending = false))
        assertEquals(NewCouponNotice.PENDING, NewCouponNotificationPolicy.decide(true, isPending = true))
        assertNull(NewCouponNotificationPolicy.decide(false, isPending = false))
        assertNull(NewCouponNotificationPolicy.decide(false, isPending = true))
    }
}
