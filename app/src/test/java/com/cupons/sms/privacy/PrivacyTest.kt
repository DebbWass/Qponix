package com.cupons.sms.privacy

import android.content.pm.ApplicationInfo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cupons.sms.R
import com.cupons.sms.data.db.AppDatabase
import com.cupons.sms.data.prefs.AppPreferences
import com.cupons.sms.data.repository.CouponRepositoryImpl
import com.cupons.sms.data.sms.RawSmsMessage
import com.cupons.sms.data.sms.SmsParser
import com.cupons.sms.data.sms.SmsReader
import com.cupons.sms.data.sms.SmsScanResult
import com.cupons.sms.domain.usecase.ImportFromSmsUseCase
import com.cupons.sms.util.ImportManager
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog
import org.xmlpull.v1.XmlPullParser

/**
 * פרטיות (סקירה הנדסית — שלב 2):
 *  - Logcat לא מכיל טקסט הודעה, שולח או קוד מימוש בסריקה / ייבוא / כישלון.
 *  - כללי הגיבוי של המערכת לא מוציאים נתונים מהמכשיר.
 */
@RunWith(RobolectricTestRunner::class)
class PrivacyTest {

    private val ctx: android.content.Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase

    // הודעה סינתטית עם ערכים ייחודיים שקל לחפש בלוג
    private val code = "ZQ7X9K2M"
    private val sender = "SenderPriv77"
    private val fragment = "מסר-פרטי-ייחודי"
    private val body = "קיבלת גיפט קארד בשווי 150 ₪ $fragment קוד: $code בתוקף עד 31/12/2030"

    @Before
    fun setup() {
        ShadowLog.clear()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun teardown() = db.close()

    private fun assertLogsClean() {
        val all = ShadowLog.getLogs().joinToString("\n") { "${it.tag}: ${it.msg} ${it.throwable ?: ""}" }
        assertFalse("log leaked code", all.contains(code))
        assertFalse("log leaked sender", all.contains(sender))
        assertFalse("log leaked message text", all.contains(fragment))
    }

    @Test
    fun `parser logs outcome only`() {
        val parsed = SmsParser().parse(body, sender, System.currentTimeMillis())
        assertNotNull(parsed)
        assertEquals(code, parsed!!.couponCode)
        assertTrue(ShadowLog.getLogs().isNotEmpty()) // יש לוג תוצאה — רק בלי תוכן
        assertLogsClean()
    }

    @Test
    fun `parser skip paths log no content`() {
        SmsParser().parse("שלום $fragment $code", sender, 0L)               // no keyword
        SmsParser().parse("קופון $fragment ללא קוד", sender, 0L)             // no code
        SmsParser().parse("קוד אימות $code $fragment", sender, 0L)          // blacklisted OTP
        assertLogsClean()
    }

    @Test
    fun `inbox import logs counts only`() = runTest {
        val reader: SmsReader = mockk()
        val prefs: AppPreferences = mockk(relaxed = true)
        coEvery { prefs.getRejectedSmsIds() } returns emptySet()
        every { prefs.customKeywords } returns flowOf(setOf("מילה-פרטית"))
        every { prefs.customBlacklist } returns flowOf(emptySet())
        val parsed = SmsParser().parse(body, sender, 1000L)!!
        coEvery { reader.readAll(any(), any(), any(), any()) } returns SmsScanResult(
            listOf(
                RawSmsMessage("1", sender, body, 1000L, parsed),
                RawSmsMessage("2", sender, body, 1000L, parsed.copy(requiresUserConfirmation = true))
            ),
            sourcesScanned = 2, sourcesFailed = 0
        )
        ImportFromSmsUseCase(reader, CouponRepositoryImpl(db, db.couponDao(), db.usageLogDao()), prefs)()
        assertLogsClean()
        assertFalse(ShadowLog.getLogs().any { it.msg.contains("מילה-פרטית") })
    }

    @Test
    fun `backup restore failures log no content`() = runTest {
        val manager = ImportManager(ctx, db, db.couponDao(), db.usageLogDao())
        val bad = """{"version":3,"coupons":[{"id":1,"sender":"$sender","couponCode":"$code","rawSmsBody":"$fragment"}]}"""
        val result = manager.importFromJson(bad)
        assertNotNull(result.error)
        assertFalse(result.error!!.resolve(ctx).contains(code))
        manager.importFromJson("{ broken $code $fragment")
        assertLogsClean()
    }

    // ─── system backup / device transfer ───

    @Test
    fun `android auto backup is disabled`() {
        assertEquals(0, ctx.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
    }

    @Test
    fun `data extraction rules exclude all domains from cloud backup and device transfer`() {
        val required = setOf("root", "file", "database", "sharedpref", "external")
        val excluded = mutableMapOf<String, MutableSet<String>>()
        var section: String? = null
        var sawInclude = false
        ctx.resources.getXml(R.xml.data_extraction_rules).use { xml ->
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType != XmlPullParser.START_TAG) continue
                when (xml.name) {
                    "cloud-backup", "device-transfer" -> section = xml.name
                    "include" -> sawInclude = true
                    "exclude" -> excluded.getOrPut(section!!) { mutableSetOf() } +=
                        xml.getAttributeValue(null, "domain")
                }
            }
        }
        assertFalse(sawInclude)
        assertTrue(excluded["cloud-backup"]!!.containsAll(required))
        assertTrue(excluded["device-transfer"]!!.containsAll(required))
    }
}
