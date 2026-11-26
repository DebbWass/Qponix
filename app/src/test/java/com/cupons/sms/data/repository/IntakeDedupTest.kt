package com.cupons.sms.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cupons.sms.data.db.AppDatabase
import com.cupons.sms.data.db.entity.CouponEntity
import com.cupons.sms.domain.model.Coupon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * כלל כפילויות הקליטה (סקירה הנדסית, שלב 3 — מאושר): אותו שולח + אותו קוד
 * (ללא רגישות לאותיות) + זמן קבלה בחלון ±24 שעות; בדיקה והכנסה בטרנזקציה אחת.
 */
@RunWith(RobolectricTestRunner::class)
class IntakeDedupTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: CouponRepositoryImpl
    private val hour = 60L * 60 * 1000
    private val t0 = 1_700_000_000_000L

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = CouponRepositoryImpl(db, db.couponDao(), db.usageLogDao())
    }

    @After
    fun teardown() = db.close()

    private fun sms(code: String, sender: String, smsId: String, at: Long) =
        Coupon(smsId = smsId, sender = sender, couponCode = code, receivedAt = at)

    @Test
    fun `same message within 24h from another intake path is rejected`() = runTest {
        assertTrue(repo.insertCoupon(sms("ABC123", "Store", "Store_$t0", t0)) > 0)
        assertEquals(-1L, repo.insertCoupon(sms("ABC123", "Store", "77", t0 + 5 * 60_000)))
    }

    @Test
    fun `code match is case-insensitive`() = runTest {
        assertTrue(repo.insertCoupon(sms("aBcD1234", "Store", "a", t0)) > 0)
        assertEquals(-1L, repo.insertCoupon(sms("ABCD1234", "Store", "b", t0 + hour)))
    }

    @Test
    fun `same code re-sent after the window is a distinct coupon`() = runTest {
        assertTrue(repo.insertCoupon(sms("MONTHLY", "Store", "m1", t0)) > 0)
        assertTrue(repo.insertCoupon(sms("MONTHLY", "Store", "m2", t0 + 30 * 24 * hour)) > 0)
        assertEquals(2, db.couponDao().getAllForBackup().size)
    }

    @Test
    fun `same code from different senders are distinct coupons`() = runTest {
        assertTrue(repo.insertCoupon(sms("SHARED1", "StoreA", "a", t0)) > 0)
        assertTrue(repo.insertCoupon(sms("SHARED1", "StoreB", "b", t0)) > 0)
    }

    @Test
    fun `deleted coupon does not come back on rescan`() = runTest {
        val id = repo.insertCoupon(sms("GONE1", "Store", "rt_1", t0))
        repo.deleteCoupon(id)
        assertEquals(-1L, repo.insertCoupon(sms("GONE1", "Store", "inbox_9", t0 + 60_000)))
    }

    @Test
    fun `manual coupons stay exempt`() = runTest {
        val manual = Coupon(smsId = null, sender = "ידני", couponCode = "SAME", receivedAt = t0)
        assertTrue(repo.insertCoupon(manual) > 0)
        assertTrue(repo.insertCoupon(manual) > 0)
    }

    @Test
    fun `concurrent ingestion of the same message stores exactly one coupon`() {
        runBlocking {
            (1..8).map { i ->
                async(Dispatchers.IO) { repo.insertCoupon(sms("RACE77", "Store", "src_$i", t0 + i * 1000L)) }
            }.awaitAll()
        }
        val rows = runBlocking { db.couponDao().getAllForBackup() }
        assertEquals(1, rows.size)
    }

    @Test
    fun `expiry reminders exclude pending coupons`() = runTest {
        val dao = db.couponDao()
        dao.insert(CouponEntity(sender = "S", couponCode = "LIVE", receivedAt = 1, expiresAt = t0 + hour))
        dao.insert(CouponEntity(sender = "S", couponCode = "PEND", receivedAt = 1, expiresAt = t0 + hour, isPending = true))
        val expiring = dao.getCouponsExpiringBefore(t0, t0 + 24 * hour)
        assertEquals(listOf("LIVE"), expiring.map { it.couponCode })
    }
}
