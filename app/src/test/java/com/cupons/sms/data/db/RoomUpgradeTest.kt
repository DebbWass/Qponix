package com.cupons.sms.data.db

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * אימות שדרוג אמיתי (סקירה הנדסית — שלב 6):
 * קובצי DB בגרסה 1 ו-2 (DDL כפי ש-Room יצר אז — v3 המיוצא פחות העמודות שנוספו),
 * עם קופונים **ויומן שימוש**, נפתחים דרך Room עצמו עם המיגרציות. Room מאמת את הסכימה
 * אחרי המיגרציה מול הישויות (onValidateSchema) — חוסר התאמה היה זורק חריגה.
 * בנוסף: קובץ הסכימה המיוצא (app/schemas/.../3.json) תואם את הישויות הנוכחיות.
 */
@RunWith(RobolectricTestRunner::class)
class RoomUpgradeTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val dbName = "upgrade_test.db"
    private var room: AppDatabase? = null

    @After
    fun teardown() {
        room?.close()
        ctx.deleteDatabase(dbName)
    }

    // ─── DDL היסטורי ───

    private fun couponsDdl(version: Int): String {
        // התקנה נקייה של v2: Room יצר is_deleted בלי DEFAULT (המקרה הקפדני יותר)
        val deleted = if (version >= 2) "`is_deleted` INTEGER NOT NULL, " else ""
        return "CREATE TABLE IF NOT EXISTS `coupons` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`sms_id` TEXT, `sender` TEXT NOT NULL, `raw_sms_body` TEXT, `coupon_code` TEXT NOT NULL, " +
            "`original_amount` REAL, `remaining_balance` REAL, `currency` TEXT NOT NULL, " +
            "`merchant_name` TEXT, `website_url` TEXT, `received_at` INTEGER NOT NULL, `expires_at` INTEGER, " +
            "`is_used` INTEGER NOT NULL, `is_archived` INTEGER NOT NULL, $deleted`notes` TEXT, " +
            "`created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL)"
    }

    private val usageLogDdl =
        "CREATE TABLE IF NOT EXISTS `usage_log` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`coupon_id` INTEGER NOT NULL, `amount_used` REAL NOT NULL, `balance_after` REAL NOT NULL, " +
            "`used_at` INTEGER NOT NULL, `note` TEXT, FOREIGN KEY(`coupon_id`) REFERENCES `coupons`(`id`) " +
            "ON UPDATE NO ACTION ON DELETE CASCADE )"

    /** יוצר קובץ DB בגרסה הנתונה, כמו ש-Room של אותה גרסה היה משאיר אותו, עם נתונים מייצגים */
    private fun createLegacyDatabase(version: Int) {
        val config = SupportSQLiteOpenHelper.Configuration.builder(ctx)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(couponsDdl(version))
                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_coupons_sms_id` ON `coupons` (`sms_id`)")
                    db.execSQL(usageLogDdl)
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_usage_log_coupon_id` ON `usage_log` (`coupon_id`)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                    db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'legacy-v$version')")
                    seed(db, version)
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        helper.writableDatabase   // יוצר את הקובץ
        helper.close()
    }

    private fun seed(db: SupportSQLiteDatabase, version: Int) {
        val deletedCol = if (version >= 2) ", is_deleted" else ""
        val deletedVal = if (version >= 2) ", 1" else ""
        db.execSQL(
            "INSERT INTO coupons (id, sms_id, sender, raw_sms_body, coupon_code, original_amount, remaining_balance, " +
                "currency, merchant_name, received_at, expires_at, is_used, is_archived, notes, created_at, updated_at$deletedCol) " +
                "VALUES (1, 'sms_1', 'Shop', 'גוף הודעה', 'aBcD1234', 100.0, 60.0, '₪', 'Shop', 1000, 2000000000000, 0, 0, 'n', 11, 12${if (version >= 2) ", 0" else ""})"
        )
        db.execSQL(
            "INSERT INTO coupons (id, sms_id, sender, coupon_code, original_amount, remaining_balance, currency, " +
                "received_at, is_used, is_archived, created_at, updated_at$deletedCol) " +
                "VALUES (2, NULL, 'ידני', 'USD50', 50.0, 0.0, '$', 2000, 1, 1, 21, 22$deletedVal)"
        )
        db.execSQL("INSERT INTO usage_log (coupon_id, amount_used, balance_after, used_at, note) VALUES (1, 40.0, 60.0, 5000, 'קניה')")
        db.execSQL("INSERT INTO usage_log (coupon_id, amount_used, balance_after, used_at, note) VALUES (2, 50.0, 0.0, 6000, NULL)")
    }

    private fun openWithRoom(): AppDatabase =
        Room.databaseBuilder(ctx, AppDatabase::class.java, dbName)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
            .also { room = it }

    private suspend fun assertDataSurvived(db: AppDatabase, expectDeletedSecond: Boolean) {
        val all = db.couponDao().getAllForBackup()
        assertEquals(2, all.size)
        val first = all.first { it.id == 1L }
        assertEquals("aBcD1234", first.couponCode)
        assertEquals(60.0, first.remainingBalance!!, 0.0)
        assertEquals("גוף הודעה", first.rawSmsBody)
        assertEquals(2_000_000_000_000L, first.expiresAt)
        assertEquals(false, first.isDeleted)          // ברירת מחדל של המיגרציה
        assertEquals(0.5f, first.confidence, 0.0001f) // ברירת מחדל של המיגרציה
        assertEquals(false, first.isPending)
        val second = all.first { it.id == 2L }
        assertEquals("$", second.currency)
        assertTrue(second.isUsed)
        assertEquals(expectDeletedSecond, second.isDeleted)
        assertNull(second.smsId)

        val logs = db.usageLogDao().getAll()
        assertEquals(2, logs.size)
        assertEquals(90.0, logs.sumOf { it.amountUsed }, 0.0)
        assertEquals("קניה", db.usageLogDao().observeLogForCoupon(1).first().single().note)

        // ה-DB המשודרג שמיש לכתיבה רגילה
        db.couponDao().insert(
            com.cupons.sms.data.db.entity.CouponEntity(sender = "S", couponCode = "NEW1", receivedAt = 3000)
        )
        assertEquals(3, db.couponDao().getAllForBackup().size)
    }

    @Test
    fun `version 1 database upgrades through room with coupons and usage logs intact`() = runTest {
        createLegacyDatabase(1)
        assertDataSurvived(openWithRoom(), expectDeletedSecond = false)
    }

    @Test
    fun `version 2 database upgrades through room with coupons and usage logs intact`() = runTest {
        createLegacyDatabase(2)
        assertDataSurvived(openWithRoom(), expectDeletedSecond = true)
    }

    @Test
    fun `missing migration path fails loudly instead of wiping data`() {
        createLegacyDatabase(1)
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, dbName)
            .addMigrations(AppDatabase.MIGRATION_1_2) // חסר 2→3
            .allowMainThreadQueries()
            .build()
            .also { room = it }
        try {
            db.openHelper.writableDatabase
            fail("expected missing-migration failure")
        } catch (expected: IllegalStateException) {
            // אין fallbackToDestructiveMigration — הנתונים לא נמחקים בשקט
        }
    }

    @Test
    fun `exported schema file matches the current entities`() {
        val schema = File("schemas/com.cupons.sms.data.db.AppDatabase/3.json")
        assertTrue("schema file must be committed: ${schema.absolutePath}", schema.exists())
        val json = JSONObject(schema.readText()).getJSONObject("database")
        assertEquals(3, json.getInt("version"))

        // ה-hash ש-Room כותב ל-DB חדש = ה-hash של הישויות שנבנו עכשיו
        val fresh = Room.databaseBuilder(ctx, AppDatabase::class.java, dbName).allowMainThreadQueries().build()
            .also { room = it }
        val hash = fresh.openHelper.writableDatabase
            .query("SELECT identity_hash FROM room_master_table WHERE id = 42").use { c ->
                c.moveToFirst(); c.getString(0)
            }
        assertEquals("app/schemas/.../3.json is stale — rebuild and commit it", json.getString("identityHash"), hash)
    }
}
