package com.cupons.sms.ui.screens.add

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cupons.sms.R
import com.cupons.sms.domain.model.Coupon
import com.cupons.sms.domain.repository.CouponRepository
import com.cupons.sms.util.DateUtils
import com.cupons.sms.util.InputParsing
import com.cupons.sms.util.UiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * AddCouponViewModel — מנהל את טופס הוספת קופון ידנית.
 *
 * שדות:
 * - couponCode  (חובה)
 * - merchantName, amount, expiryDate, websiteUrl, notes (אופציונלי)
 *
 * לאחר שמירה מוצלחת, [isSaved] מועבר ל-true → הניווט חוזר אחורה.
 */
@HiltViewModel
class AddCouponViewModel @Inject constructor(
    private val repository: CouponRepository
) : ViewModel() {

    // ─── Form Fields ───
    var couponCode    by mutableStateOf("")   ; private set
    var merchantName  by mutableStateOf("")   ; private set
    var amount        by mutableStateOf("")   ; private set
    var expiryDate    by mutableStateOf("")   ; private set  // dd/MM/yyyy
    var websiteUrl    by mutableStateOf("")   ; private set
    var notes         by mutableStateOf("")   ; private set

    // ─── Validation & Status ───
    var couponCodeError by mutableStateOf<UiText?>(null) ; private set
    var amountError     by mutableStateOf<UiText?>(null) ; private set
    var expiryError     by mutableStateOf<UiText?>(null) ; private set
    var websiteUrlError by mutableStateOf<UiText?>(null) ; private set
    var saveError       by mutableStateOf<UiText?>(null) ; private set
    var isSaving        by mutableStateOf(false)          ; private set
    var isSaved         by mutableStateOf(false)          ; private set

    // ─── Field Setters ───
    // אותיות מקוריות נשמרות (D13) — יש מנפיקים שמבחינים בין גדולות לקטנות
    fun onCouponCodeChange(v: String)   { couponCode    = v.filter { it.isLetterOrDigit() || it == '-' }; couponCodeError = null }
    fun onMerchantNameChange(v: String) { merchantName  = v }
    fun onAmountChange(v: String)       { amount        = InputParsing.filterMoneyTyping(v); amountError = null }
    fun onExpiryDateChange(v: String)   { expiryDate    = DateUtils.formatDateInput(v); expiryError = null }
    fun onWebsiteUrlChange(v: String)   { websiteUrl    = v; websiteUrlError = null }
    fun onNotesChange(v: String)        { notes         = v }

    // ─── Save ───
    fun save() {
        if (isSaving) return
        saveError = null

        // אימות לפי שדה — קלט אופציונלי לא-ריק ולא תקין הוא שגיאה (לא נבלע בשקט)
        if (couponCode.isBlank()) couponCodeError = UiText.res(R.string.add_error_code_required)
        val amountDouble: Double? = when (val a = InputParsing.parseMoney(amount)) {
            InputParsing.MoneyInput.Empty    -> null
            is InputParsing.MoneyInput.Valid -> a.value
            InputParsing.MoneyInput.Invalid  -> { amountError = UiText.res(R.string.error_invalid_amount); null }
        }
        val expiry: Long? = when (val d = InputParsing.parseOptionalDate(expiryDate)) {
            InputParsing.OptionalDateInput.Empty    -> null
            is InputParsing.OptionalDateInput.Valid -> d.millis
            InputParsing.OptionalDateInput.Invalid  -> { expiryError = UiText.res(R.string.error_invalid_date); null }
        }
        // כתובת אופציונלית: ריקה מותרת; אחרת רק http/https (בלי scheme → https://)
        val normalizedUrl: String? = if (websiteUrl.isBlank()) null else
            com.cupons.sms.util.SafeUrl.normalize(websiteUrl)
                ?: run { websiteUrlError = UiText.res(R.string.add_error_invalid_url); null }
        if (couponCodeError != null || amountError != null || expiryError != null || websiteUrlError != null) return

        val coupon = Coupon(
            id               = 0,
            smsId            = null,
            sender           = merchantName.ifBlank { Coupon.MANUAL_SENDER },
            rawSmsBody       = null,
            couponCode       = couponCode.trim(),
            originalAmount   = amountDouble,
            remainingBalance = amountDouble,
            currency         = "₪",
            merchantName     = merchantName.trim().ifBlank { null },
            websiteUrl       = normalizedUrl,
            receivedAt       = System.currentTimeMillis(),
            expiresAt        = expiry,
            isUsed           = false,
            isArchived       = false,
            isDeleted        = false,
            notes            = notes.trim().ifBlank { null }
        )

        isSaving = true
        viewModelScope.launch {
            try {
                val id = repository.insertCoupon(coupon)
                if (id > 0) {
                    isSaved = true
                } else {
                    saveError = UiText.res(R.string.add_error_save_failed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // הערכים שהוזנו נשארים בטופס
                saveError = UiText.res(R.string.add_error_save_failed)
            } finally {
                isSaving = false
            }
        }
    }

    /** איפוס דגל השמירה — נקרא לאחר שהניווט חזרה טופל, למניעת re-fire. */
    fun onSavedHandled() {
        isSaved = false
    }
}
