package com.cupons.sms.data.prefs

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.cupons.sms.data.sms.DateOrder
import com.cupons.sms.util.GrammaticalGender
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests for AppPreferences custom keyword/blacklist storage (Robolectric + real DataStore).
 * מכסה: אטומיות ההוספה/הסרה, ניקוי פסיקים, ורשומות SMS שנדחו.
 */
@RunWith(RobolectricTestRunner::class)
class AppPreferencesTest {

    private lateinit var prefs: AppPreferences

    @Before
    fun setup() {
        prefs = AppPreferences(ApplicationProvider.getApplicationContext())
        // Robolectric משתף את קובץ ה-DataStore בין טסטים באותה מחלקה —
        // מאפסים מפורשות מצב כדי שכל טסט יתחיל נקי.
        runBlocking {
            prefs.setCustomKeywords(emptySet())
            prefs.setCustomBlacklist(emptySet())
        }
    }

    @Test
    fun `add and read custom keyword`() = runTest {
        prefs.addCustomKeyword("מבצע")
        assertTrue(prefs.customKeywords.first().contains("מבצע"))
    }

    @Test
    fun `remove custom keyword`() = runTest {
        prefs.addCustomKeyword("alpha")
        prefs.addCustomKeyword("beta")
        prefs.removeCustomKeyword("alpha")
        val kws = prefs.customKeywords.first()
        assertFalse(kws.contains("alpha"))
        assertTrue(kws.contains("beta"))
    }

    @Test
    fun `sequential adds accumulate without lost update`() = runTest {
        prefs.addCustomKeyword("one")
        prefs.addCustomKeyword("two")
        prefs.addCustomKeyword("three")
        assertEquals(setOf("one", "two", "three"), prefs.customKeywords.first())
    }

    @Test
    fun `comma is stripped from keyword to protect csv encoding`() = runTest {
        prefs.addCustomKeyword("a,b,c")
        assertEquals(setOf("abc"), prefs.customKeywords.first())
    }

    @Test
    fun `blank keyword is ignored`() = runTest {
        prefs.addCustomKeyword("   ")
        assertTrue(prefs.customKeywords.first().isEmpty())
    }

    @Test
    fun `blacklist add and remove`() = runTest {
        prefs.addBlacklistWord("ספאם")
        assertTrue(prefs.customBlacklist.first().contains("ספאם"))
        prefs.removeBlacklistWord("ספאם")
        assertFalse(prefs.customBlacklist.first().contains("ספאם"))
    }

    @Test
    fun `rejected sms ids round trip`() = runTest {
        prefs.addRejectedSmsId("Store_1000")
        prefs.addRejectedSmsId("Store_2000")
        val ids = prefs.getRejectedSmsIds()
        assertTrue(ids.contains("Store_1000"))
        assertTrue(ids.contains("Store_2000"))
    }

    @Test
    fun `notification prefs defaults and update`() = runTest {
        assertTrue(prefs.notificationsEnabled.first())
        assertEquals(3, prefs.notificationDaysBefore.first())
        prefs.setNotificationDaysBefore(7)
        assertEquals(7, prefs.notificationDaysBefore.first())
    }

    @Test
    fun `grammatical gender round-trips and can return to neutral`() = runTest {
        prefs.setGrammaticalGender(GrammaticalGender.FEMALE)
        assertEquals(GrammaticalGender.FEMALE, prefs.grammaticalGender.first())
        prefs.setGrammaticalGender(GrammaticalGender.MALE)
        assertEquals(GrammaticalGender.MALE, prefs.grammaticalGender.first())
        prefs.setGrammaticalGender(GrammaticalGender.OTHER)
        assertEquals(GrammaticalGender.OTHER, prefs.grammaticalGender.first())
    }

    @Test
    fun `sender date order is remembered per sender and replaced on change`() = runTest {
        prefs.setSenderDateOrder("Amazon", DateOrder.MDY)
        prefs.setSenderDateOrder("WhatsApp - Dana | shop", DateOrder.DMY)
        prefs.setSenderDateOrder("Amazon", DateOrder.DMY)
        val orders = prefs.senderDateOrders.first()
        assertEquals(DateOrder.DMY, orders["Amazon"])
        assertEquals(DateOrder.DMY, orders["WhatsApp - Dana | shop"])
        assertEquals(DateOrder.DMY, prefs.dateHints().senderOrders["Amazon"])
    }

    @Test
    fun `english date order setting round-trips`() = runTest {
        prefs.setEnglishDateOrder(DateOrder.MDY)
        assertEquals(DateOrder.MDY, prefs.englishDateOrder.first())
        assertEquals(DateOrder.MDY, prefs.dateHints().englishDefault)
        prefs.setEnglishDateOrder(DateOrder.DMY)
        assertEquals(DateOrder.DMY, prefs.englishDateOrder.first())
    }
}
