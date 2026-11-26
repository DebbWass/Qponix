package com.cupons.sms.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cupons.sms.data.db.AppDatabase
import com.cupons.sms.data.db.dao.UsageLogDao
import com.cupons.sms.data.db.entity.UsageLogEntity
import com.cupons.sms.domain.model.Coupon
import com.cupons.sms.domain.model.EditOutcome
import com.cupons.sms.domain.model.ExpiryEdit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * סקירה הנדסית — שלב 1: שלמות יתרה, היסטוריית שימוש ומדיניות מצבים,
 * על גבי Room in-memory אמיתי (Robolectric).
 */
@RunWith(RobolectricTestRunner::class)
class CouponEditTransactionTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: CouponRepositoryImpl

    private val oldExpiry = 2_000_000_000_000L
    private val newExpiry = 2_100_000_000_000L

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
        repo = CouponRepositoryImpl(db, db.couponDao(), db.usageLogDao())
    }

    @After
    fun teardown() {
        db.close()
    }

    private suspend fun insert(
        balance: Double? = 100.0,
        expiresAt: Long? = oldExpiry,
        code: String = "CODE1"
    ): Long = repo.insertCoupon(
        Coupon(
            smsId = null, sender = "Store", couponCode = code,
            originalAmount = balance, remainingBalance = balance,
            receivedAt = 1000L, expiresAt = expiresAt
        )
    )

    private suspend fun logs(id: Long) = repo.getUsageLog(id).first()

    // ─── balance + expiry together (High) ───

    @Test
    fun `balance and expiry change together keep new balance and one usage entry`() = runTest {
        val id = insert(balance = 100.0)

        val outcome = repo.editDetails(id, 70.0, ExpiryEdit.Set(newExpiry), note = null)

        assertEquals(EditOutcome.UPDATED, outcome)
        val c = repo.getCouponById(id)!!
        assertEquals(70.0, c.remainingBalance!!, 0.0)
        assertEquals(newExpiry, c.expiresAt)
        val log = logs(id)
        assertEquals(1, log.size)
        assertEquals(30.0, log[0].amountUsed, 0.0)
        assertEquals(70.0, log[0].balanceAfter, 0.0)
    }

    @Test
    fun `failed history write rolls back balance and expiry`() = runTest {
        val id = insert(balance = 100.0)
        val failingLogDao = object : UsageLogDao by db.usageLogDao() {
            override suspend fun insert(log: UsageLogEntity): Long = throw IllegalStateException("disk full")
        }
        val failingRepo = CouponRepositoryImpl(db, db.couponDao(), failingLogDao)

        try {
            failingRepo.editDetails(id, 70.0, ExpiryEdit.Set(newExpiry), null)
            fail("expected failure")
        } catch (expected: IllegalStateException) {
            // ok
        }

        val c = repo.getCouponById(id)!!
        assertEquals(100.0, c.remainingBalance!!, 0.0)
        assertEquals(oldExpiry, c.expiresAt)
        assertTrue(logs(id).isEmpty())
    }

    // ─── fractional money + no-op saves (High) ───

    @Test
    fun `saving unchanged fractional balance preserves it without usage entry`() = runTest {
        val id = insert(balance = 99.95)

        val outcome = repo.editDetails(id, 99.95, ExpiryEdit.Unchanged, null)

        assertEquals(EditOutcome.NO_CHANGE, outcome)
        assertEquals(99.95, repo.getCouponById(id)!!.remainingBalance!!, 0.0)
        assertTrue(logs(id).isEmpty())
    }

    @Test
    fun `fractional usage delta is recorded to the agora`() = runTest {
        val id = insert(balance = 99.95)
        repo.editDetails(id, 49.9, ExpiryEdit.Unchanged, null)
        assertEquals(50.05, logs(id).single().amountUsed, 0.0)
        assertEquals(49.9, repo.getCouponById(id)!!.remainingBalance!!, 0.0)
    }

    @Test
    fun `balance increase is recorded as correction that does not count as usage`() = runTest {
        val id = insert(balance = 70.0)

        repo.editDetails(id, 100.0, ExpiryEdit.Unchanged, note = "טעינה")

        val entry = logs(id).single()
        assertEquals(0.0, entry.amountUsed, 0.0)
        assertEquals(100.0, entry.balanceAfter, 0.0)
        assertTrue(entry.note!!.startsWith(CouponRepositoryImpl.CORRECTION_PREFIX))
        assertTrue(entry.note!!.contains("+₪30"))
        assertTrue(entry.note!!.contains("טעינה"))
        assertEquals(0.0, db.usageLogDao().getTotalAmountUsed(), 0.0)
    }

    @Test
    fun `corrections are excluded from top merchants`() = runTest {
        val id = repo.insertCoupon(
            Coupon(sender = "S", couponCode = "M1", merchantName = "Shop",
                originalAmount = 50.0, remainingBalance = 50.0, receivedAt = 1L)
        )
        repo.editDetails(id, 80.0, ExpiryEdit.Unchanged, null) // correction only
        assertTrue(db.usageLogDao().getTopMerchants().isEmpty())
        repo.editDetails(id, 60.0, ExpiryEdit.Unchanged, null) // real usage
        assertEquals(1, db.usageLogDao().getTopMerchants().single().usageCount)
    }

    // ─── stale snapshot / repeated / overlapping edits (High) ───

    @Test
    fun `repeated confirmation with the same target adds a single entry`() = runTest {
        val id = insert(balance = 100.0)
        repo.editDetails(id, 70.0, ExpiryEdit.Unchanged, null)
        // לחיצה שנייה עם אותו ערך (UI ישן) — ההפרש מחושב מול ה-DB → אין רשומה נוספת
        val second = repo.editDetails(id, 70.0, ExpiryEdit.Unchanged, null)
        assertEquals(EditOutcome.NO_CHANGE, second)
        assertEquals(1, logs(id).size)
    }

    @Test
    fun `sequential edits compute delta from the current row`() = runTest {
        val id = insert(balance = 100.0)
        repo.editDetails(id, 70.0, ExpiryEdit.Unchanged, null)
        repo.editDetails(id, 50.0, ExpiryEdit.Unchanged, null)
        val amounts = logs(id).map { it.amountUsed }.sorted()
        assertEquals(listOf(20.0, 30.0), amounts)
    }

    @Test
    fun `overlapping edits keep history consistent with final balance`() {
        val id = runBlocking { insert(balance = 100.0) }
        runBlocking {
            listOf(70.0, 50.0, 80.0).map { target ->
                async(Dispatchers.IO) { repo.editDetails(id, target, ExpiryEdit.Unchanged, null) }
            }.awaitAll()
        }
        runBlocking {
            val finalBalance = repo.getCouponById(id)!!.remainingBalance!!
            val history = logs(id).sortedBy { it.id }
            // כל רשומה משקפת מעבר בין שתי יתרות עוקבות: יתרה_קודמת − שימוש (או +תיקון) = balanceAfter
            var running = 100.0
            history.forEach { entry ->
                if (entry.amountUsed > 0) {
                    assertEquals(running - entry.amountUsed, entry.balanceAfter, 0.001)
                }
                running = entry.balanceAfter
            }
            assertEquals(finalBalance, running, 0.001)
        }
    }

    // ─── expiry edit semantics (Medium) ───

    @Test
    fun `expiry can be removed intentionally`() = runTest {
        val id = insert(expiresAt = oldExpiry)
        assertEquals(EditOutcome.UPDATED, repo.editDetails(id, null, ExpiryEdit.Remove, null))
        assertNull(repo.getCouponById(id)!!.expiresAt)
    }

    @Test
    fun `unchanged expiry is left alone`() = runTest {
        val id = insert(expiresAt = oldExpiry)
        repo.editDetails(id, 60.0, ExpiryEdit.Unchanged, null)
        assertEquals(oldExpiry, repo.getCouponById(id)!!.expiresAt)
    }

    @Test
    fun `expiry can be edited on a coupon with no known balance`() = runTest {
        val id = insert(balance = null, expiresAt = null)
        assertEquals(EditOutcome.UPDATED, repo.editDetails(id, null, ExpiryEdit.Set(newExpiry), null))
        val c = repo.getCouponById(id)!!
        assertEquals(newExpiry, c.expiresAt)
        assertNull(c.remainingBalance)
        assertTrue(logs(id).isEmpty())
    }

    @Test
    fun `setting a first balance on unknown-balance coupon adds no usage entry`() = runTest {
        val id = insert(balance = null)
        repo.editDetails(id, 40.0, ExpiryEdit.Unchanged, null)
        assertEquals(40.0, repo.getCouponById(id)!!.remainingBalance!!, 0.0)
        assertTrue(logs(id).isEmpty())
    }

    // ─── state policy at the write boundary (Medium) ───

    @Test
    fun `used coupon cannot be edited or redeemed again`() = runTest {
        val id = insert(balance = 100.0)
        assertEquals(EditOutcome.UPDATED, repo.markAsUsed(id))
        val historyAfterUse = logs(id)

        assertEquals(EditOutcome.NOT_ALLOWED, repo.editDetails(id, 50.0, ExpiryEdit.Unchanged, null))
        assertEquals(EditOutcome.NOT_ALLOWED, repo.markAsUsed(id))
        assertEquals(EditOutcome.NOT_ALLOWED, repo.updateNotes(id, "x"))

        val c = repo.getCouponById(id)!!
        assertEquals(0.0, c.remainingBalance!!, 0.0)
        assertEquals(historyAfterUse, logs(id))
    }

    @Test
    fun `deleted coupon must be restored before any live action`() = runTest {
        val id = insert(balance = 100.0)
        assertEquals(EditOutcome.UPDATED, repo.deleteCoupon(id))

        assertEquals(EditOutcome.NOT_ALLOWED, repo.editDetails(id, 10.0, ExpiryEdit.Unchanged, null))
        assertEquals(EditOutcome.NOT_ALLOWED, repo.markAsUsed(id))
        assertEquals(EditOutcome.NOT_ALLOWED, repo.deleteCoupon(id))
        assertEquals(100.0, repo.getCouponById(id)!!.remainingBalance!!, 0.0)
        assertTrue(logs(id).isEmpty())

        assertEquals(EditOutcome.UPDATED, repo.restoreCoupon(id))
        assertEquals(EditOutcome.UPDATED, repo.editDetails(id, 10.0, ExpiryEdit.Unchanged, null))
    }

    @Test
    fun `restore is only allowed for deleted coupons`() = runTest {
        val id = insert()
        assertEquals(EditOutcome.NOT_ALLOWED, repo.restoreCoupon(id))
    }

    @Test
    fun `operations on missing coupon report not found`() = runTest {
        assertEquals(EditOutcome.NOT_FOUND, repo.editDetails(999, 1.0, ExpiryEdit.Unchanged, null))
        assertEquals(EditOutcome.NOT_FOUND, repo.markAsUsed(999))
        assertEquals(EditOutcome.NOT_FOUND, repo.deleteCoupon(999))
    }

    @Test
    fun `updateNotes writes only notes`() = runTest {
        val id = insert(balance = 100.0)
        repo.editDetails(id, 70.0, ExpiryEdit.Unchanged, null)
        assertEquals(EditOutcome.UPDATED, repo.updateNotes(id, "  הערה  "))
        val c = repo.getCouponById(id)!!
        assertEquals("הערה", c.notes)
        assertEquals(70.0, c.remainingBalance!!, 0.0)
    }
}
