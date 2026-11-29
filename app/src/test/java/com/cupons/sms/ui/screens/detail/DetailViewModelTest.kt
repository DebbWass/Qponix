package com.cupons.sms.ui.screens.detail

import com.cupons.sms.data.prefs.AppPreferences
import com.cupons.sms.data.sms.DateHints
import com.cupons.sms.data.sms.DateOrder
import com.cupons.sms.data.sms.SmsParser
import com.cupons.sms.domain.model.Coupon
import com.cupons.sms.domain.model.EditOutcome
import com.cupons.sms.domain.model.ExpiryEdit
import com.cupons.sms.domain.repository.CouponRepository
import com.cupons.sms.testutil.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.Calendar

@OptIn(ExperimentalCoroutinesApi::class)
class DetailViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repo: CouponRepository = mockk(relaxed = true)
    private val prefs: AppPreferences = mockk(relaxed = true) {
        coEvery { dateHints() } returns DateHints()
    }

    private fun vmFor(couponId: Long): DetailViewModel {
        every { repo.getUsageLog(couponId) } returns flowOf(emptyList())
        return DetailViewModel(repo, SmsParser(), prefs, couponId)
    }

    private fun at(year: Int, month: Int, day: Int): Long = Calendar.getInstance().apply {
        set(year, month - 1, day, 12, 0, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** קופון ממסרון באנגלית עם תאריך דו-משמעי שנשמר בקריאת ברירת המחדל (יום/חודש) */
    private fun ambiguousCoupon(id: Long, expiresAt: Long? = null): Coupon {
        val body = "Your code: AMBIG123 valid until 05/06/2027"
        val received = at(2026, 6, 15)
        val stored = expiresAt ?: SmsParser().resolveExpiry(body, "Store", received).expiresAt
        return Coupon(id = id, smsId = "s$id", sender = "Store", couponCode = "AMBIG123", rawSmsBody = body,
            receivedAt = received, expiresAt = stored)
    }

    @Test
    fun `loads existing coupon`() = runTest {
        val coupon = Coupon(id = 1, sender = "S", couponCode = "C1", receivedAt = 0L)
        coEvery { repo.getCouponById(1) } returns coupon

        val vm = vmFor(1)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals("C1", state.coupon?.couponCode)
        assertFalse(state.isLoading)
        assertFalse(state.notFound)
    }

    @Test
    fun `missing coupon sets notFound instead of endless loading`() = runTest {
        coEvery { repo.getCouponById(99) } returns null

        val vm = vmFor(99)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertNull(state.coupon)
        assertFalse(state.isLoading)
        assertTrue(state.notFound)
    }

    @Test
    fun `deleteCoupon flips isDeleted`() = runTest {
        coEvery { repo.getCouponById(1) } returns Coupon(id = 1, sender = "S", couponCode = "C", receivedAt = 0L)
        coEvery { repo.deleteCoupon(1) } returns EditOutcome.UPDATED
        val vm = vmFor(1)
        advanceUntilIdle()

        vm.deleteCoupon()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isDeleted)
    }

    // ─── stage 1: save flow ───

    private val live = Coupon(id = 1, sender = "S", couponCode = "C", receivedAt = 0L,
        originalAmount = 100.0, remainingBalance = 100.0)

    @Test
    fun `successful edit delegates one atomic call and completes the dialog`() = runTest {
        coEvery { repo.getCouponById(1) } returns live
        coEvery { repo.editDetails(1, 70.0, ExpiryEdit.Remove, "n") } returns EditOutcome.UPDATED
        val vm = vmFor(1)
        advanceUntilIdle()

        vm.updateDetailsAndBalance(70.0, "n", ExpiryEdit.Remove)
        advanceUntilIdle()

        coVerify(exactly = 1) { repo.editDetails(1, 70.0, ExpiryEdit.Remove, "n") }
        val st = vm.uiState.value
        assertEquals(1, st.editCompletedCount)
        assertFalse(st.isSaving)
        assertNull(st.editError)
    }

    @Test
    fun `rapid double confirmation saves only once`() = runTest {
        coEvery { repo.getCouponById(1) } returns live
        coEvery { repo.editDetails(any(), any(), any(), any()) } returns EditOutcome.UPDATED
        val vm = vmFor(1)
        advanceUntilIdle()

        vm.updateDetailsAndBalance(70.0, null, ExpiryEdit.Unchanged)
        vm.updateDetailsAndBalance(70.0, null, ExpiryEdit.Unchanged)
        advanceUntilIdle()

        coVerify(exactly = 1) { repo.editDetails(any(), any(), any(), any()) }
    }

    @Test
    fun `failed save keeps dialog open with an error`() = runTest {
        coEvery { repo.getCouponById(1) } returns live
        coEvery { repo.editDetails(any(), any(), any(), any()) } throws IllegalStateException("db")
        val vm = vmFor(1)
        advanceUntilIdle()

        vm.updateDetailsAndBalance(70.0, null, ExpiryEdit.Unchanged)
        advanceUntilIdle()

        val st = vm.uiState.value
        assertEquals(0, st.editCompletedCount)
        assertFalse(st.isSaving)
        assertTrue(st.editError != null)
    }

    @Test
    fun `not allowed edit reports error and does not complete`() = runTest {
        coEvery { repo.getCouponById(1) } returns live.copy(isUsed = true)
        coEvery { repo.editDetails(any(), any(), any(), any()) } returns EditOutcome.NOT_ALLOWED
        val vm = vmFor(1)
        advanceUntilIdle()

        vm.updateDetailsAndBalance(70.0, null, ExpiryEdit.Unchanged)
        advanceUntilIdle()

        assertEquals(0, vm.uiState.value.editCompletedCount)
        assertTrue(vm.uiState.value.editError != null)
    }

    @Test
    fun `restore reloads coupon and stays on the page`() = runTest {
        coEvery { repo.getCouponById(1) } returnsMany listOf(live.copy(isDeleted = true), live)
        coEvery { repo.restoreCoupon(1) } returns EditOutcome.UPDATED
        val vm = vmFor(1)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.coupon!!.isDeleted)

        vm.restoreCoupon()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.coupon!!.isDeleted)
        assertFalse(vm.uiState.value.isDeleted)
    }

    @Test
    fun `mark used on already used coupon does not navigate away`() = runTest {
        coEvery { repo.getCouponById(1) } returns live.copy(isUsed = true)
        coEvery { repo.markAsUsed(1) } returns EditOutcome.NOT_ALLOWED
        val vm = vmFor(1)
        advanceUntilIdle()

        vm.markAsUsed()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isMarkedUsed)
    }

    // ─── i18n שלב 2: תאריך דו-משמעי (I5) ───

    @Test
    fun `ambiguous default date offers the month-first reading`() = runTest {
        coEvery { repo.getCouponById(7) } returns ambiguousCoupon(7)
        val vm = vmFor(7)
        advanceUntilIdle()
        val s = vm.uiState.value.expirySuggestion
        assertEquals(DateOrder.MDY, s?.order)
        val c = Calendar.getInstance().apply { timeInMillis = s!!.alternative }
        assertEquals(listOf(2027, 5, 6), listOf(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)))
    }

    @Test
    fun `a date the user edited is never second-guessed`() = runTest {
        coEvery { repo.getCouponById(8) } returns ambiguousCoupon(8, expiresAt = at(2027, 1, 1))
        val vm = vmFor(8)
        advanceUntilIdle()
        assertNull(vm.uiState.value.expirySuggestion)
    }

    @Test
    fun `applying the suggestion saves the date and remembers the sender order`() = runTest {
        coEvery { repo.getCouponById(9) } returns ambiguousCoupon(9)
        coEvery { repo.editDetails(9, null, any(), null) } returns EditOutcome.UPDATED
        val vm = vmFor(9)
        advanceUntilIdle()
        val alternative = vm.uiState.value.expirySuggestion!!.alternative

        vm.applyExpirySuggestion()
        advanceUntilIdle()

        coVerify { prefs.setSenderDateOrder("Store", DateOrder.MDY) }
        coVerify { repo.editDetails(9, null, ExpiryEdit.Set(alternative), null) }
    }
}
