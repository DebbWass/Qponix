package com.cupons.sms.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cupons.sms.data.db.AppDatabase
import com.cupons.sms.data.db.entity.CouponEntity
import com.cupons.sms.data.db.entity.UsageLogEntity
import com.cupons.sms.data.db.entity.toEntity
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

    private fun sms(code: String, sender: String, smsId: String, at: Long, expires: Long? = null) =
        Coupon(smsId = smsId, sender = sender, couponCode = code, receivedAt = at, expiresAt = expires)

    private val day = 24 * hour

    // ─── אותו קוד + אותו תאריך תפוגה = אותו קופון ───

    @Test
    fun `same promo from another sender days later is rejected (WhatsApp forward)`() = runTest {
        val expiry = t0 + 10 * day
        assertTrue(repo.insertCoupon(sms("BLACK25", "PAPA JOHNS", "1", t0, expiry)) > 0)
        assertEquals(-1L, repo.insertCoupon(sms("black25", "WhatsApp - מיכאל", "wa1", t0 + 3 * day, expiry)))
        // אותו מבצע שנשלח שוב באותו ערוץ, מחוץ לחלון 24 השעות
        assertEquals(-1L, repo.insertCoupon(sms("BLACK25", "PAPA JOHNS", "2", t0 + 4 * day, expiry)))
        assertEquals(1, db.couponDao().getAllForBackup().size)
    }

    @Test
    fun `same code with a different expiry date is a distinct coupon`() = runTest {
        assertTrue(repo.insertCoupon(sms("SALE25", "Store", "1", t0, t0 + 10 * day)) > 0)
        assertTrue(repo.insertCoupon(sms("SALE25", "Store", "2", t0 + 60 * day, t0 + 70 * day)) > 0)
    }

    // ─── קוד אישי (ארוך, עם ספרות) שנשלח שוב תוך 30 יום ───

    @Test
    fun `personal code re-sent within 30 days is the same coupon, from any sender`() = runTest {
        assertTrue(repo.insertCoupon(sms("2118-125185628", "0529999665", "p1", t0)) > 0)
        // "שעות אחרונות למבצע" — יומיים אחרי, בלי תאריך תפוגה
        assertEquals(-1L, repo.insertCoupon(sms("2118-125185628", "0529999665", "p2", t0 + 2 * day)))
        // העברה בוואטסאפ / שולח באותיות אחרות
        assertTrue(repo.insertCoupon(sms("bzs6if6abs5", "Papajohns", "p3", t0)) > 0)
        assertEquals(-1L, repo.insertCoupon(sms("BZS6IF6ABS5", "PapaJohns", "p4", t0 + 20 * day)))
        // מחוץ לחלון — קופון נפרד
        assertTrue(repo.insertCoupon(sms("2118-125185628", "0529999665", "p5", t0 + 40 * day)) > 0)
    }

    @Test
    fun `short promo codes are not treated as personal codes`() = runTest {
        assertTrue(repo.insertCoupon(sms("2596", "PAPA JOHNS", "s1", t0)) > 0)
        assertTrue(repo.insertCoupon(sms("2596", "PAPA JOHNS", "s2", t0 + 5 * day)) > 0)
        assertTrue(repo.insertCoupon(sms("SALE25NOW", "Store", "s3", t0)) > 0)          // 9 תווים
        assertTrue(repo.insertCoupon(sms("SALE25NOW", "Store", "s4", t0 + 5 * day)) > 0)
        assertTrue(repo.insertCoupon(sms("SUMMERSALEX", "Store", "s5", t0)) > 0)        // בלי ספרות
        assertTrue(repo.insertCoupon(sms("SUMMERSALEX", "Store", "s6", t0 + 5 * day)) > 0)
    }

    // ─── ניקוי כפילויות קיימות ───

    @Test
    fun `removeDuplicates soft-deletes stored copies and keeps the one with history`() = runTest {
        val dao = db.couponDao()
        val expiry = t0 + 10 * day
        // נשמרו לפני הכללים הנוכחיים (הכנסה ישירה, בלי בדיקת כפילות)
        val realtime  = dao.insert(sms("1588", "PAPA JOHNS", "PAPA JOHNS_$t0", t0).toEntity())
        val scanned   = dao.insert(sms("1588", "PAPA JOHNS", "15429", t0).toEntity())
        val sms1      = dao.insert(sms("BLACK25", "PAPA JOHNS", "17695", t0, expiry).toEntity())
        val sms2      = dao.insert(sms("BLACK25", "PAPA JOHNS", "17746", t0 + 3 * day, expiry).toEntity())
        val wa        = dao.insert(sms("BLACK25", "WhatsApp", "wa", t0 + 7 * day, expiry).toEntity())
        val manual    = dao.insert(Coupon(sender = "ידני", couponCode = "BLACK25", receivedAt = t0 + 8 * day,
                                          expiresAt = expiry).toEntity())
        val recurring = dao.insert(sms("2596", "PAPA JOHNS", "r2", t0 + 30 * day).toEntity())
        dao.insert(sms("2596", "PAPA JOHNS", "r1", t0).toEntity())
        // קוד אישי שנשלח שוב אחרי יומיים — נשאר הראשון
        val papaya1 = dao.insert(sms("2118-125185628", "0529999665", "pa1", t0).toEntity())
        val papaya2 = dao.insert(sms("2118-125185628", "0529999665", "pa2", t0 + 2 * day).toEntity())
        // לעותק השני של BLACK25 יש היסטוריית שימוש — הוא נשמר
        db.usageLogDao().insert(UsageLogEntity(
            couponId = sms2, amountUsed = 10.0, balanceAfter = 0.0, usedAt = t0 + 4 * day))

        assertEquals(4, repo.removeDuplicates())

        val deleted = dao.getAllForBackup().filter { it.isDeleted }.map { it.id }.toSet()
        assertEquals(setOf(scanned, sms1, wa, papaya2), deleted)
        assertTrue(realtime !in deleted && sms2 !in deleted && manual !in deleted && recurring !in deleted &&
            papaya1 !in deleted)
        // ריצה חוזרת — אין מה לנקות
        assertEquals(0, repo.removeDuplicates())
    }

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
