package com.cupons.sms.ui.screens.settings

import com.cupons.sms.R
import com.cupons.sms.data.db.dao.CouponDao
import com.cupons.sms.data.prefs.AppPreferences
import com.cupons.sms.data.sms.SmsParser
import com.cupons.sms.testutil.MainDispatcherRule
import com.cupons.sms.util.AppLanguageController
import com.cupons.sms.util.AppLanguageOption
import com.cupons.sms.util.ExportManager
import com.cupons.sms.util.ExportResult
import com.cupons.sms.util.ImportManager
import com.cupons.sms.util.NotificationStatus
import com.cupons.sms.util.SystemAccess
import com.cupons.sms.util.SystemStatus
import com.cupons.sms.util.UiText
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val prefs: AppPreferences = mockk(relaxed = true)
    private val exportManager: ExportManager = mockk(relaxed = true)
    private val importManager: ImportManager = mockk(relaxed = true)
    private val dao: CouponDao = mockk(relaxed = true)
    private val smsParser: SmsParser = mockk(relaxed = true)
    private val systemAccess: SystemAccess = mockk()

    /** fake לשפת הממשק — רושם את הבחירות */
    private val language = object : AppLanguageController {
        var value = AppLanguageOption.SYSTEM
        val calls = mutableListOf<AppLanguageOption>()
        override fun current() = value
        override fun set(option: AppLanguageOption) { calls += option; value = option }
    }

    private fun buildVm(): SettingsViewModel {
        every { prefs.notificationsEnabled } returns flowOf(true)
        every { prefs.newCouponNotificationsEnabled } returns flowOf(true)
        every { prefs.notificationDaysBefore } returns flowOf(3)
        every { prefs.whatsappEnabled } returns flowOf(false)
        every { prefs.lastBackupTimestamp } returns flowOf(0L)
        return SettingsViewModel(prefs, exportManager, importManager, dao, smsParser, systemAccess, language, mainDispatcherRule.dispatcher)
    }

    @Test
    fun `backup sets isBackingUp but not isRescanning`() = runTest {
        // גיבוי חוסם עד שנשחרר את ה-Deferred — כדי לבדוק את הדגל בזמן הריצה
        val gate = CompletableDeferred<ExportResult>()
        val uri = mockk<android.net.Uri>()
        coEvery { exportManager.exportToUri(uri, true) } coAnswers { gate.await() }

        val vm = buildVm()
        vm.exportTo(uri, includeRawSms = true)
        advanceUntilIdle()

        assertTrue(vm.backupState.value.isBackingUp)
        assertFalse(vm.backupState.value.isRescanning)

        gate.complete(ExportResult.Success(1, 0))
        advanceUntilIdle()
        assertFalse(vm.backupState.value.isBackingUp)
    }

    @Test
    fun `rescan sets isRescanning but not isBackingUp`() = runTest {
        val gate = CompletableDeferred<List<com.cupons.sms.data.db.entity.CouponEntity>>()
        coEvery { dao.getCouponsWithNoExpiry() } coAnswers { gate.await() }

        val vm = buildVm()
        vm.rescanExpiryDates()
        advanceUntilIdle()

        assertTrue(vm.backupState.value.isRescanning)
        assertFalse(vm.backupState.value.isBackingUp)

        gate.complete(emptyList())
        advanceUntilIdle()
        assertFalse(vm.backupState.value.isRescanning)
    }

    @Test
    fun `cancelled export picker reports cancellation and writes nothing`() = runTest {
        val vm = buildVm()
        vm.onExportCancelled()
        assertEquals(UiText.res(R.string.backup_export_cancelled), vm.backupState.value.backupMessage)
        io.mockk.coVerify(exactly = 0) { exportManager.exportToUri(any(), any()) }
    }

    @Test
    fun `export failure message is surfaced`() = runTest {
        val uri = mockk<android.net.Uri>()
        coEvery { exportManager.exportToUri(uri, false) } returns ExportResult.Failure(UiText.res(R.string.backup_error_write))
        val vm = buildVm()
        vm.exportTo(uri, includeRawSms = false)
        advanceUntilIdle()
        assertEquals(UiText.res(R.string.backup_error_write), vm.backupState.value.backupMessage)
        assertFalse(vm.backupState.value.isBackingUp)
    }

    @Test
    fun `system status reflects denial and later grant`() = runTest {
        val vm = buildVm()
        every { systemAccess.current() } returns SystemStatus(
            newCouponNotifications = NotificationStatus.PERMISSION_REQUIRED,
            expiryNotifications = NotificationStatus.PERMISSION_REQUIRED,
            smsReadGranted = true, smsReceiveGranted = false
        )
        vm.refreshSystemStatus()
        assertEquals(NotificationStatus.PERMISSION_REQUIRED, vm.systemStatus.value.newCouponNotifications)
        assertFalse(vm.systemStatus.value.smsReceiveGranted)

        every { systemAccess.current() } returns SystemStatus()
        vm.refreshSystemStatus()   // ON_RESUME אחרי שהמשתמש אישר בהגדרות
        assertEquals(NotificationStatus.ENABLED, vm.systemStatus.value.newCouponNotifications)
    }

    @Test
    fun `notification toggles are independent`() = runTest {
        val vm = buildVm()
        vm.setNewCouponNotificationsEnabled(false)
        advanceUntilIdle()
        io.mockk.coVerify(exactly = 1) { prefs.setNewCouponNotificationsEnabled(false) }
        io.mockk.coVerify(exactly = 0) { prefs.setNotificationsEnabled(any()) }
    }

    @Test
    fun `language picker starts from the current language and delegates changes once`() = runTest {
        language.value = AppLanguageOption.ENGLISH
        val vm = buildVm()
        assertEquals(AppLanguageOption.ENGLISH, vm.language.value)

        vm.setLanguage(AppLanguageOption.ENGLISH)       // ללא שינוי — לא יוצר את המסך מחדש
        vm.setLanguage(AppLanguageOption.HEBREW)
        assertEquals(listOf(AppLanguageOption.HEBREW), language.calls)
        assertEquals(AppLanguageOption.HEBREW, vm.language.value)
    }
}
