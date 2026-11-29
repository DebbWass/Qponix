package com.cupons.sms.util

import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cupons.sms.data.db.AppDatabase
import com.cupons.sms.data.db.dao.UsageLogDao
import com.cupons.sms.data.db.entity.CouponEntity
import com.cupons.sms.data.db.entity.UsageLogEntity
import com.cupons.sms.data.prefs.AppPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * גיבוי ושחזור (סקירה הנדסית — שלב 2): round-trip v3, תאימות v1/v2, אימות מלא לפני כתיבה,
 * טרנזקציה אחת, שחזור חוזר אידמפוטנטי, היקף snapshot, וכתיבה ל-URI של SAF.
 * Robolectric + in-memory Room.
 */
@RunWith(RobolectricTestRunner::class)
class BackupRoundTripTest {

    private lateinit var ctx: android.content.Context
    private lateinit var sourceDb: AppDatabase
    private lateinit var targetDb: AppDatabase
    private lateinit var prefs: AppPreferences
    private lateinit var exportManager: ExportManager
    private lateinit var importManager: ImportManager

    @Before
    fun setup() {
        ctx = ApplicationProvider.getApplicationContext()
        sourceDb = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java)
            .allowMainThreadQueries().build()
        targetDb = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java)
            .allowMainThreadQueries().build()
        prefs = AppPreferences(ctx)
        exportManager = ExportManager(ctx, sourceDb, sourceDb.couponDao(), sourceDb.usageLogDao(), prefs)
        importManager = ImportManager(ctx, targetDb, targetDb.couponDao(), targetDb.usageLogDao())
    }

    @After
    fun teardown() {
        sourceDb.close()
        targetDb.close()
    }

    private suspend fun seedSource(): Long {
        val couponId = sourceDb.couponDao().insert(
            CouponEntity(smsId = "sms_1", sender = "Shop", couponCode = "CODE1", rawSmsBody = "body text",
                originalAmount = 100.0, remainingBalance = 40.0, merchantName = "Shop",
                receivedAt = 1L, createdAt = 11L, updatedAt = 11L)
        )
        sourceDb.usageLogDao().insert(
            UsageLogEntity(couponId = couponId, amountUsed = 60.0, balanceAfter = 40.0, usedAt = 5L, note = "n")
        )
        return couponId
    }

    private suspend fun targetCounts(): Triple<Int, Int, Double> {
        val coupons = targetDb.couponDao().getAllForBackup()
        val logs = targetDb.usageLogDao().getAll()
        return Triple(coupons.size, logs.size, logs.sumOf { it.amountUsed })
    }

    // ─── round trip ───

    @Test
    fun `v3 round trip preserves coupons and remaps usage logs`() = runTest {
        seedSource()
        val json = exportManager.buildSnapshot(includeRawSms = true)
        val result = importManager.importFromJson(json.toString())

        assertEquals(1, result.imported)
        assertEquals(1, result.logsImported)
        val imported = targetDb.couponDao().getAllActive()
        assertEquals(1, imported.size)
        assertEquals("CODE1", imported[0].couponCode)
        assertEquals(40.0, imported[0].remainingBalance!!, 0.0)
        assertEquals("body text", imported[0].rawSmsBody)

        val logs = targetDb.usageLogDao().getAll()
        assertEquals(1, logs.size)
        assertEquals(imported[0].id, logs[0].couponId)
        assertEquals(60.0, logs[0].amountUsed, 0.001)
    }

    @Test
    fun `v3 export declares version and scope`() = runTest {
        // עודכן מ-v2 → v3 (פורמט חדש בשלב 2)
        val json = exportManager.buildBackupJson(emptyList(), emptyList(), includeRawSms = false)
        assertEquals(3, json.getInt("version"))
        assertNotNull(json.getJSONArray("usageLogs"))
        val scope = json.getJSONObject("scope")
        assertTrue(scope.getBoolean("deletedIncluded"))
        assertTrue(scope.getBoolean("pendingIncluded"))
        assertFalse(scope.getBoolean("rawSmsIncluded"))
        assertFalse(scope.getBoolean("preferencesIncluded"))
    }

    @Test
    fun `snapshot includes deleted and pending coupons with matching logs`() = runTest {
        val dao = sourceDb.couponDao()
        val active = dao.insert(CouponEntity(sender = "S", couponCode = "A", receivedAt = 1L))
        val deleted = dao.insert(CouponEntity(sender = "S", couponCode = "D", receivedAt = 2L, isDeleted = true))
        dao.insert(CouponEntity(sender = "S", couponCode = "P", receivedAt = 3L, isPending = true))
        sourceDb.usageLogDao().insert(UsageLogEntity(couponId = deleted, amountUsed = 5.0, balanceAfter = 0.0))
        sourceDb.usageLogDao().insert(UsageLogEntity(couponId = active, amountUsed = 1.0, balanceAfter = 0.0))

        val json = exportManager.buildSnapshot(includeRawSms = true)
        val coupons = json.getJSONArray("coupons")
        assertEquals(3, coupons.length())
        val ids = (0 until coupons.length()).map { coupons.getJSONObject(it).getLong("id") }.toSet()
        val logs = json.getJSONArray("usageLogs")
        assertEquals(2, logs.length())
        (0 until logs.length()).forEach { assertTrue(logs.getJSONObject(it).getLong("couponId") in ids) }

        // שחזור משמר את המצבים
        importManager.importFromJson(json.toString())
        val restored = targetDb.couponDao().getAllForBackup().associateBy { it.couponCode }
        assertTrue(restored.getValue("D").isDeleted)
        assertTrue(restored.getValue("P").isPending)
        assertEquals(2, targetDb.usageLogDao().getAll().size)
    }

    @Test
    fun `raw message text can be excluded from export`() = runTest {
        seedSource()
        val json = exportManager.buildSnapshot(includeRawSms = false)
        val c = json.getJSONArray("coupons").getJSONObject(0)
        assertTrue(c.isNull("rawSmsBody"))
        assertFalse(json.toString().contains("body text"))
    }

    // ─── compatibility ───

    @Test
    fun `v1 format without usageLogs still imports coupons`() = runTest {
        val v1 = """
            {
              "version": 1,
              "count": 1,
              "coupons": [
                {"id": 5, "smsId": "old_1", "sender": "S", "couponCode": "OLD1",
                 "originalAmount": 50.0, "currency": "₪", "receivedAt": 10}
              ]
            }
        """.trimIndent()

        val result = importManager.importFromJson(v1)
        assertEquals(1, result.imported)
        assertEquals("OLD1", targetDb.couponDao().getAllActive()[0].couponCode)
        assertTrue(targetDb.usageLogDao().getAll().isEmpty())
    }

    @Test
    fun `v2 orphan usage logs are skipped not fatal`() = runTest {
        // ייצוא v2 כלל רק קופונים לא-מחוקים אך את כל היומן
        val v2 = """
            {"version": 2, "coupons": [
              {"id": 1, "smsId": null, "sender": "S", "couponCode": "LIVE", "receivedAt": 1, "createdAt": 1}
            ], "usageLogs": [
              {"id": 1, "couponId": 1, "amountUsed": 10.0, "balanceAfter": 0.0, "usedAt": 2},
              {"id": 2, "couponId": 99, "amountUsed": 5.0, "balanceAfter": 0.0, "usedAt": 3}
            ]}
        """.trimIndent()
        val result = importManager.importFromJson(v2)
        assertNull(result.error)
        assertEquals(1, result.imported)
        assertEquals(1, result.logsImported)
    }

    @Test
    fun `v3 orphan usage log is invalid and nothing is written`() = runTest {
        val v3 = """
            {"version": 3, "coupons": [
              {"id": 1, "sender": "S", "couponCode": "C1", "receivedAt": 1, "createdAt": 1}
            ], "usageLogs": [
              {"id": 1, "couponId": 42, "amountUsed": 1.0, "balanceAfter": 0.0, "usedAt": 2}
            ]}
        """.trimIndent()
        val result = importManager.importFromJson(v3)
        assertNotNull(result.error)
        assertEquals(Triple(0, 0, 0.0), targetCounts())
    }

    // ─── merge policy / idempotency ───

    @Test
    fun `duplicate smsId is skipped on import`() = runTest {
        targetDb.couponDao().insert(
            CouponEntity(smsId = "dup_1", sender = "S", couponCode = "EXISTS", receivedAt = 1L)
        )
        val json = """
            {"version": 2, "coupons": [
              {"id": 1, "smsId": "dup_1", "sender": "S", "couponCode": "EXISTS", "receivedAt": 1}
            ], "usageLogs": []}
        """.trimIndent()

        val result = importManager.importFromJson(json)
        assertEquals(0, result.imported)
        assertEquals(1, result.skipped)
        assertEquals(1, targetDb.couponDao().getAllActive().size)
    }

    @Test
    fun `usage log for skipped coupon is not imported`() = runTest {
        targetDb.couponDao().insert(
            CouponEntity(smsId = "keep_1", sender = "S", couponCode = "KEEP", receivedAt = 1L)
        )
        val json = """
            {"version": 2, "coupons": [
              {"id": 7, "smsId": "keep_1", "sender": "S", "couponCode": "KEEP", "receivedAt": 1}
            ], "usageLogs": [
              {"id": 1, "couponId": 7, "amountUsed": 10.0, "balanceAfter": 0.0, "usedAt": 1}
            ]}
        """.trimIndent()

        importManager.importFromJson(json)
        assertTrue(targetDb.usageLogDao().getAll().isEmpty())
    }

    @Test
    fun `importing the same backup twice preserves counts balances and usage totals`() = runTest {
        seedSource()
        // קופון ידני (ללא smsId) — בעבר היה משוכפל בכל שחזור
        val manual = sourceDb.couponDao().insert(
            CouponEntity(smsId = null, sender = "ידני", couponCode = "MAN1",
                originalAmount = 50.0, remainingBalance = 20.0, receivedAt = 7L, createdAt = 77L)
        )
        sourceDb.usageLogDao().insert(UsageLogEntity(couponId = manual, amountUsed = 30.0, balanceAfter = 20.0))
        val json = exportManager.buildSnapshot(includeRawSms = true).toString()

        val first = importManager.importFromJson(json)
        assertEquals(2, first.imported)
        val afterFirst = targetCounts()

        val second = importManager.importFromJson(json)
        assertEquals(0, second.imported)
        assertEquals(2, second.skipped)
        assertEquals(0, second.logsImported)
        assertEquals(afterFirst, targetCounts())
        assertEquals(Triple(2, 2, 90.0), afterFirst)
        val balances = targetDb.couponDao().getAllForBackup().associate { it.couponCode to it.remainingBalance }
        assertEquals(mapOf("CODE1" to 40.0, "MAN1" to 20.0), balances)
    }

    @Test
    fun `legacy v2 manual coupons are not duplicated on repeated restore`() = runTest {
        val v2 = """
            {"version": 2, "coupons": [
              {"id": 3, "smsId": null, "sender": "ידני", "couponCode": "SAME", "receivedAt": 5, "createdAt": 50},
              {"id": 4, "smsId": null, "sender": "ידני", "couponCode": "SAME", "receivedAt": 6, "createdAt": 60}
            ], "usageLogs": []}
        """.trimIndent()
        assertEquals(2, importManager.importFromJson(v2).imported) // שני ידניים מכוונים — נשמרים
        assertEquals(0, importManager.importFromJson(v2).imported)
        assertEquals(2, targetDb.couponDao().getAllForBackup().size)
    }

    // ─── validation before write / atomicity ───

    @Test
    fun `unsupported version returns error and inserts nothing`() = runTest {
        val result = importManager.importFromJson("""{"version": 99, "coupons": []}""")
        assertNotNull(result.error)
        assertTrue(targetDb.couponDao().getAllActive().isEmpty())
    }

    @Test
    fun `malformed json returns error and inserts nothing`() = runTest {
        // עודכן: importFromJson כבר לא זורק — מחזיר error (וההודעה לא מצטטת את התוכן)
        val result = importManager.importFromJson("{ this is not json SECRET123")
        assertNotNull(result.error)
        assertFalse(
            result.error!!.resolve(ApplicationProvider.getApplicationContext<android.content.Context>())
                .contains("SECRET123")
        )
        assertTrue(targetDb.couponDao().getAllActive().isEmpty())
    }

    @Test
    fun `malformed final record leaves the database unchanged`() = runTest {
        val json = """
            {"version": 3, "coupons": [
              {"id": 1, "sender": "S", "couponCode": "OK1", "receivedAt": 1, "createdAt": 1},
              {"id": 2, "sender": "S", "couponCode": "OK2", "receivedAt": 2, "createdAt": 2},
              {"id": 3, "sender": "S", "receivedAt": 3}
            ], "usageLogs": [
              {"id": 1, "couponId": 1, "amountUsed": 1.0, "balanceAfter": 0.0, "usedAt": 1}
            ]}
        """.trimIndent()
        val result = importManager.importFromJson(json)
        assertNotNull(result.error)
        assertEquals(Triple(0, 0, 0.0), targetCounts())
    }

    @Test
    fun `wrong field types are rejected`() = runTest {
        val json = """
            {"version": 3, "coupons": [
              {"id": 1, "sender": "S", "couponCode": "C", "receivedAt": 1, "remainingBalance": "lots"}
            ], "usageLogs": []}
        """.trimIndent()
        assertNotNull(importManager.importFromJson(json).error)
        assertEquals(Triple(0, 0, 0.0), targetCounts())
    }

    @Test
    fun `failure during restore transaction rolls back coupons and logs`() = runTest {
        seedSource()
        val json = exportManager.buildSnapshot(includeRawSms = true).toString()
        val failingLogDao = object : UsageLogDao by targetDb.usageLogDao() {
            override suspend fun insert(log: UsageLogEntity): Long = throw IllegalStateException("disk full")
        }
        val failingImport = ImportManager(ctx, targetDb, targetDb.couponDao(), failingLogDao)

        val result = failingImport.importFromJson(json)

        assertNotNull(result.error)
        assertEquals(Triple(0, 0, 0.0), targetCounts())
        // ניסיון חוזר תקין — משחזר הכול (כולל היומן), ללא דילוג על הקופון
        val retry = importManager.importFromJson(json)
        assertEquals(1, retry.imported)
        assertEquals(1, retry.logsImported)
    }

    // ─── SAF export ───

    @Test
    fun `export to document uri writes full json and records timestamp`() = runTest {
        seedSource()
        val uri = Uri.parse("content://test.docs/document/backup1")
        val sink = ByteArrayOutputStream()
        shadowOf(ctx.contentResolver).registerOutputStream(uri, sink)
        val before = prefs.lastBackupTimestamp.first()

        val result = exportManager.exportToUri(uri, includeRawSms = true)

        assertEquals(ExportResult.Success(coupons = 1, usageLogs = 1), result)
        val written = JSONObject(sink.toString(Charsets.UTF_8.name()))
        assertEquals(3, written.getInt("version"))
        assertTrue(prefs.lastBackupTimestamp.first() > before)
    }

    @Test
    fun `failed export write reports failure and keeps last backup timestamp`() = runTest {
        seedSource()
        val uri = Uri.parse("content://test.docs/document/backup2")
        val broken = object : OutputStream() {
            override fun write(b: Int) = throw IOException("no space")
            override fun write(b: ByteArray, off: Int, len: Int) = throw IOException("no space")
        }
        shadowOf(ctx.contentResolver).registerOutputStream(uri, broken)
        val before = prefs.lastBackupTimestamp.first()

        val result = exportManager.exportToUri(uri, includeRawSms = true)

        assertTrue(result is ExportResult.Failure)
        assertEquals(before, prefs.lastBackupTimestamp.first())
    }

    @Test
    fun `suggested file name is a json backup name`() {
        val name = exportManager.suggestedFileName(0L)
        assertTrue(name.startsWith("qponix_backup_"))
        assertTrue(name.endsWith(".json"))
    }
}
