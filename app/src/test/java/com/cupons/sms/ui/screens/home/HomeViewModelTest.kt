package com.cupons.sms.ui.screens.home

import app.cash.turbine.test
import com.cupons.sms.data.prefs.AppPreferences
import com.cupons.sms.domain.model.Coupon
import com.cupons.sms.domain.repository.CouponRepository
import com.cupons.sms.domain.usecase.ImportFromSmsUseCase
import com.cupons.sms.domain.usecase.ImportResult
import com.cupons.sms.domain.usecase.ScanStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import com.cupons.sms.testutil.MainDispatcherRule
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

    private fun coupon(id: Long, code: String, expires: Long?) = Coupon(
        id = id, sender = "S", couponCode = code, receivedAt = id, expiresAt = expires
    )

    private fun buildVm(nonArchived: List<Coupon>): HomeViewModel {
        every { repo.getNonArchivedCoupons() } returns flowOf(nonArchived)
        every { repo.getArchivedCoupons() } returns flowOf(emptyList())
        every { repo.getDeletedCoupons() } returns flowOf(emptyList())
        every { repo.getPendingCoupons() } returns flowOf(emptyList())
        every { prefs.notificationDaysBefore } returns flowOf(3)
        return HomeViewModel(repo, importUseCase, prefs)
    }

    @Test
    fun `splits coupons into active and expired by expiry`() = runTest {
        val active  = coupon(1, "ACTIVE", now + 10_000_000)
        val expired = coupon(2, "EXPIRED", now - 10_000)
        val noExpiry = coupon(3, "NOEXP", null)

        val vm = buildVm(listOf(active, expired, noExpiry))
        vm.uiState.test {
            // מדלגים על ה-emit הראשוני (isLoading=true) עד שהמצב מיושב
            var state = awaitItem()
            while (state.isLoading) state = awaitItem()

            assertEquals(setOf("ACTIVE", "NOEXP"), state.activeCoupons.map { it.couponCode }.toSet())
            assertEquals(listOf("EXPIRED"), state.expiredCoupons.map { it.couponCode })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `duplicate codes are deduplicated`() = runTest {
        val a = coupon(1, "DUP", now + 10_000_000)
        val b = coupon(2, "dup", now + 10_000_000) // אותו קוד, אותיות שונות
        val vm = buildVm(listOf(a, b))
        vm.uiState.test {
            var state = awaitItem()
            while (state.isLoading) state = awaitItem()
            assertEquals(1, state.activeCoupons.size)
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
        val vm = HomeViewModel(repo, importUseCase, prefs)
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
        assertTrue(vm.uiState.value.importMessage!!.contains("נכשלה"))

        coEvery { importUseCase.invoke() } returns ImportResult(0, emptyList(), status = ScanStatus.PERMISSION_DENIED)
        vm.importFromSms(); advanceUntilIdle()
        assertTrue(vm.uiState.value.importMessage!!.contains("הרשאה"))

        coEvery { importUseCase.invoke() } returns ImportResult(2, emptyList(), status = ScanStatus.PARTIAL)
        vm.importFromSms(); advanceUntilIdle()
        assertTrue(vm.uiState.value.importMessage!!.contains("חלק"))

        coEvery { importUseCase.invoke() } returns ImportResult(0, emptyList(), status = ScanStatus.COMPLETE)
        vm.importFromSms(); advanceUntilIdle()
        assertEquals("אין הודעות SMS חדשות עם קופונים", vm.uiState.value.importMessage)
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
        assertTrue(vm.uiState.value.importMessage!!.contains("בוטלה"))
    }
}
