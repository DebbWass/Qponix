package com.cupons.sms.ui.screens.home

import app.cash.turbine.test
import com.cupons.sms.R
import com.cupons.sms.data.prefs.AppPreferences
import com.cupons.sms.domain.model.Coupon
import com.cupons.sms.domain.repository.CouponRepository
import com.cupons.sms.domain.usecase.ImportFromSmsUseCase
import com.cupons.sms.domain.usecase.ImportResult
import com.cupons.sms.domain.usecase.ScanStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import com.cupons.sms.testutil.MainDispatcherRule
import com.cupons.sms.util.AppClock
import com.cupons.sms.util.UiText
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repo: CouponRepository = mockk(relaxed = true)
    private val importUseCase: ImportFromSmsUseCase = mockk(relaxed = true)
    private val prefs: AppPreferences = mockk(relaxed = true)

    private val now = System.currentTimeMillis()
    // שעון שמתקדם עם הזמן הווירטואלי של ה-TestDispatcher (delay של טיימר המעבר)
    private val clock = object : AppClock {
        override fun now() = this@HomeViewModelTest.now + mainDispatcherRule.dispatcher.scheduler.currentTime
    }
    private val day = 86_400_000L

    private fun coupon(id: Long, code: String, expires: Long?, received: Long = now - day + id) = Coupon(
        id = id, sender = "S", couponCode = code, receivedAt = received, expiresAt = expires
    )

    private fun buildVm(nonArchived: List<Coupon>): HomeViewModel {
        every { repo.getNonArchivedCoupons() } returns flowOf(nonArchived)
        every { repo.getArchivedCoupons() } returns flowOf(emptyList())
        every { repo.getDeletedCoupons() } returns flowOf(emptyList())
        every { repo.getPendingCoupons() } returns flowOf(emptyList())
        every { prefs.notificationDaysBefore } returns flowOf(3)
        return HomeViewModel(repo, importUseCase, prefs, clock)
    }

    @Test
    fun `splits coupons into active and expired by expiry`() = runTest {
        val active  = coupon(1, "ACTIVE", now + 10_000_000)
        val expired = coupon(2, "EXPIRED", now - 10_000)
        val noExpiry = coupon(3, "NOEXP", null)
        // ללא תאריך תפוגה ועברה יותר משנה מהקבלה → פג תוקף
        val oldNoExpiry = coupon(4, "OLDNOEXP", null, received = now - 400 * day)

        val vm = buildVm(listOf(active, expired, noExpiry, oldNoExpiry))
        vm.uiState.test {
            // מדלגים על ה-emit הראשוני (isLoading=true) עד שהמצב מיושב
            var state = awaitItem()
            while (state.isLoading) state = awaitItem()

            assertEquals(setOf("ACTIVE", "NOEXP"), state.activeCoupons.map { it.couponCode }.toSet())
            assertEquals(setOf("EXPIRED", "OLDNOEXP"), state.expiredCoupons.map { it.couponCode }.toSet())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `coupons sharing a code stay individually visible`() = runTest {
        // עודכן (סקירה שלב 5): בעבר הרשימה הסתירה קופון שני עם אותו קוד
        val a = coupon(1, "DUP", now + 10_000_000).copy(merchantName = "StoreA")
        val b = coupon(2, "dup", now + 10_000_000).copy(merchantName = "StoreB")
        val vm = buildVm(listOf(a, b))
        vm.uiState.test {
            var state = awaitItem()
            while (state.isLoading) state = awaitItem()
            assertEquals(listOf(2L, 1L), state.activeCoupons.map { it.id })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `onTabChange updates tab and exits multi-select`() = runTest {
        val vm = buildVm(emptyList())
        vm.enterMultiSelectMode(5L)
        assertTrue(vm.uiState.value.isMultiSelectMode)

        vm.onTabChange(CouponTab.DELETED)
        assertEquals(CouponTab.DELETED, vm.uiState.value.selectedTab)
        assertFalse(vm.uiState.value.isMultiSelectMode)
        assertTrue(vm.uiState.value.selectedIds.isEmpty())
    }

    @Test
    fun `toggleSelection removing last id exits multi-select`() = runTest {
        val vm = buildVm(emptyList())
        vm.enterMultiSelectMode(1L)
        vm.toggleSelection(1L) // מסיר את האחרון
        assertFalse(vm.uiState.value.isMultiSelectMode)
    }

    // ─── stage 3: scans ───

    @Test
    fun `repeated taps do not start overlapping scans`() = runTest {
        val gate = CompletableDeferred<ImportResult>()
        coEvery { importUseCase.invoke() } coAnswers { gate.await() }
        val vm = buildVm(emptyList())

        vm.importFromSms()
        vm.importFromSms()
        advanceUntilIdle()
        gate.complete(ImportResult(0, emptyList()))
        advanceUntilIdle()

        coVerify(exactly = 1) { importUseCase.invoke() }
        assertFalse(vm.uiState.value.isImporting)
    }

    @Test
    fun `scan result does not overwrite room-backed pending list`() = runTest {
        val roomPending = listOf(coupon(9, "OLDPEND", null).copy(isPending = true))
        every { repo.getNonArchivedCoupons() } returns flowOf(emptyList())
        every { repo.getArchivedCoupons() } returns flowOf(emptyList())
        every { repo.getDeletedCoupons() } returns flowOf(emptyList())
        every { repo.getPendingCoupons() } returns flowOf(roomPending)
        every { prefs.notificationDaysBefore } returns flowOf(3)
        coEvery { importUseCase.invoke() } returns ImportResult(0, emptyList())
        val vm = HomeViewModel(repo, importUseCase, prefs, clock)
        advanceUntilIdle()

        vm.importFromSms()
        advanceUntilIdle()

        assertEquals(listOf("OLDPEND"), vm.uiState.value.pendingCoupons.map { it.couponCode })
    }

    @Test
    fun `failed and permission-denied scans are not reported as empty`() = runTest {
        val vm = buildVm(emptyList())
        coEvery { importUseCase.invoke() } returns ImportResult(0, emptyList(), status = ScanStatus.FAILED)
        vm.importFromSms(); advanceUntilIdle()
        assertEquals(UiText.res(R.string.scan_failed), vm.uiState.value.importMessage)

        coEvery { importUseCase.invoke() } returns ImportResult(0, emptyList(), status = ScanStatus.PERMISSION_DENIED)
        vm.importFromSms(); advanceUntilIdle()
        assertEquals(UiText.res(R.string.scan_permission_denied), vm.uiState.value.importMessage)

        coEvery { importUseCase.invoke() } returns ImportResult(2, emptyList(), status = ScanStatus.PARTIAL)
        vm.importFromSms(); advanceUntilIdle()
        assertEquals(
            UiText.res(R.string.scan_partial, UiText.plural(R.plurals.scan_found_new, 2)),
            vm.uiState.value.importMessage
        )

        coEvery { importUseCase.invoke() } returns ImportResult(0, emptyList(), status = ScanStatus.COMPLETE)
        vm.importFromSms(); advanceUntilIdle()
        assertEquals(UiText.res(R.string.scan_no_new_messages), vm.uiState.value.importMessage)
    }

    @Test
    fun `scan can be cancelled`() = runTest {
        val gate = CompletableDeferred<ImportResult>()
        coEvery { importUseCase.invoke() } coAnswers { gate.await() }
        val vm = buildVm(emptyList())
        vm.importFromSms()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isImporting)

        vm.cancelImport()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isImporting)
        assertEquals(UiText.res(R.string.scan_cancelled), vm.uiState.value.importMessage)
    }

    // ─── stage 5: identity, deleted tab, time transitions ───

    @Test
    fun `deleted tab shows every record and honours search`() = runTest {
        val d1 = coupon(1, "SAME", null).copy(isDeleted = true, sender = "A")
        val d2 = coupon(2, "SAME", null).copy(isDeleted = true, sender = "B")
        every { repo.getNonArchivedCoupons() } returns flowOf(emptyList())
        every { repo.getArchivedCoupons() } returns flowOf(emptyList())
        every { repo.getDeletedCoupons() } returns flowOf(listOf(d1, d2))
        every { repo.getPendingCoupons() } returns flowOf(emptyList())
        every { prefs.notificationDaysBefore } returns flowOf(3)
        val vm = HomeViewModel(repo, importUseCase, prefs, clock)
        runCurrent()
        assertEquals(2, vm.uiState.value.deletedCoupons.size)

        vm.onSearchQueryChange("B")
        runCurrent()
        assertEquals(listOf(2L), vm.uiState.value.deletedCoupons.map { it.id })
    }

    @Test
    fun `coupon moves to expired when time passes without interaction`() = runTest {
        val c = coupon(1, "SOON", now + 2 * day)
        val vm = buildVm(listOf(c))
        runCurrent()
        assertEquals(listOf(1L), vm.uiState.value.expiringSoonCoupons.map { it.id })
        assertTrue(vm.uiState.value.expiredCoupons.isEmpty())

        advanceTimeBy(2 * day + 10)
        runCurrent()

        assertEquals(listOf(1L), vm.uiState.value.expiredCoupons.map { it.id })
        assertTrue(vm.uiState.value.activeCoupons.isEmpty())
        assertTrue(vm.uiState.value.expiringSoonCoupons.isEmpty())
    }

    @Test
    fun `coupon enters expiring soon at the window boundary`() = runTest {
        val c = coupon(1, "LATER", now + 10 * day)
        val vm = buildVm(listOf(c))
        runCurrent()
        assertTrue(vm.uiState.value.expiringSoonCoupons.isEmpty())

        advanceTimeBy(7 * day + 10)   // חלון 3 ימים → כניסה אחרי 7 ימים
        runCurrent()

        assertEquals(listOf(1L), vm.uiState.value.expiringSoonCoupons.map { it.id })
        assertEquals(listOf(1L), vm.uiState.value.activeCoupons.map { it.id })
    }
}
