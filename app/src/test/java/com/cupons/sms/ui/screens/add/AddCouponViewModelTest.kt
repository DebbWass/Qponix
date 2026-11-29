package com.cupons.sms.ui.screens.add

import com.cupons.sms.domain.model.Coupon
import com.cupons.sms.domain.repository.CouponRepository
import com.cupons.sms.testutil.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.Calendar

@OptIn(ExperimentalCoroutinesApi::class)
class AddCouponViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repo: CouponRepository = mockk(relaxed = true)

    @Test
    fun `blank code sets error and does not save`() = runTest {
        val vm = AddCouponViewModel(repo)
        vm.save()
        advanceUntilIdle()
        assertNotNull(vm.couponCodeError)
        coVerify(exactly = 0) { repo.insertCoupon(any()) }
    }

    @Test
    fun `valid form saves coupon and flips isSaved`() = runTest {
        coEvery { repo.insertCoupon(any()) } returns 1L
        val vm = AddCouponViewModel(repo)
        vm.onCouponCodeChange("save50")
        vm.save()
        advanceUntilIdle()

        assertTrue(vm.isSaved)
        coVerify(exactly = 1) { repo.insertCoupon(any()) }
    }

    @Test
    fun `expiry is parsed to end of day`() = runTest {
        val captured = slot<Coupon>()
        coEvery { repo.insertCoupon(capture(captured)) } returns 1L

        val vm = AddCouponViewModel(repo)
        vm.onCouponCodeChange("CODE1")
        vm.onExpiryDateChange("15062025")
        vm.save()
        advanceUntilIdle()

        val expiry = captured.captured.expiresAt
        assertNotNull(expiry)
        val cal = Calendar.getInstance().apply { timeInMillis = expiry!! }
        assertEquals(23, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(59, cal.get(Calendar.MINUTE))
    }

    @Test
    fun `onSavedHandled resets flag`() = runTest {
        coEvery { repo.insertCoupon(any()) } returns 1L
        val vm = AddCouponViewModel(repo)
        vm.onCouponCodeChange("X123")
        vm.save()
        advanceUntilIdle()
        assertTrue(vm.isSaved)

        vm.onSavedHandled()
        assertFalse(vm.isSaved)
    }

    @Test
    fun `code input keeps original casing and is filtered`() = runTest {
        // עודכן (סקירה שלב 4, D13): בעבר הקוד הומר לאותיות גדולות
        val vm = AddCouponViewModel(repo)
        vm.onCouponCodeChange("ab-12!x")
        assertEquals("ab-12x", vm.couponCode)
    }

    // ─── stage 1: field validation + failure preserves input ───

    @Test
    fun `invalid nonempty amount shows field error and does not save`() = runTest {
        val vm = AddCouponViewModel(repo)
        vm.onCouponCodeChange("CODE1")
        vm.onAmountChange("12.345")
        vm.save()
        advanceUntilIdle()
        assertNotNull(vm.amountError)
        coVerify(exactly = 0) { repo.insertCoupon(any()) }
    }

    @Test
    fun `invalid nonempty expiry shows field error instead of being discarded`() = runTest {
        val vm = AddCouponViewModel(repo)
        vm.onCouponCodeChange("CODE1")
        vm.onExpiryDateChange("31042026") // 31/04 — לא קיים
        vm.save()
        advanceUntilIdle()
        assertNotNull(vm.expiryError)
        coVerify(exactly = 0) { repo.insertCoupon(any()) }
    }

    @Test
    fun `fractional amount is preserved`() = runTest {
        val captured = slot<Coupon>()
        coEvery { repo.insertCoupon(capture(captured)) } returns 1L
        val vm = AddCouponViewModel(repo)
        vm.onCouponCodeChange("CODE1")
        vm.onAmountChange("99.95")
        vm.save()
        advanceUntilIdle()
        assertEquals(99.95, captured.captured.originalAmount!!, 0.0)
        assertEquals(99.95, captured.captured.remainingBalance!!, 0.0)
    }

    @Test
    fun `failed save keeps entered values and shows error`() = runTest {
        coEvery { repo.insertCoupon(any()) } throws IllegalStateException("db")
        val vm = AddCouponViewModel(repo)
        vm.onCouponCodeChange("CODE1")
        vm.onAmountChange("50")
        vm.onNotesChange("note")
        vm.save()
        advanceUntilIdle()
        assertFalse(vm.isSaved)
        assertFalse(vm.isSaving)
        assertNotNull(vm.saveError)
        assertEquals("CODE1", vm.couponCode)
        assertEquals("50", vm.amount)
        assertEquals("note", vm.notes)
    }

    // ─── stage 5: website url ───

    @Test
    fun `invalid website url shows field error`() = runTest {
        val vm = AddCouponViewModel(repo)
        vm.onCouponCodeChange("CODE1")
        vm.onWebsiteUrlChange("not a url")
        vm.save()
        advanceUntilIdle()
        assertNotNull(vm.websiteUrlError)
        coVerify(exactly = 0) { repo.insertCoupon(any()) }
    }

    @Test
    fun `website url without scheme is saved as https`() = runTest {
        val captured = slot<Coupon>()
        coEvery { repo.insertCoupon(capture(captured)) } returns 1L
        val vm = AddCouponViewModel(repo)
        vm.onCouponCodeChange("CODE1")
        vm.onWebsiteUrlChange("shop.co.il/redeem")
        vm.save()
        advanceUntilIdle()
        assertEquals("https://shop.co.il/redeem", captured.captured.websiteUrl)
    }
}
