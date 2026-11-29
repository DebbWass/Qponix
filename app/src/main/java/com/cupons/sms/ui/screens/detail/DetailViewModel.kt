package com.cupons.sms.ui.screens.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cupons.sms.R
import com.cupons.sms.domain.model.Coupon
import com.cupons.sms.domain.model.EditOutcome
import com.cupons.sms.domain.model.ExpiryEdit
import com.cupons.sms.domain.model.UsageLog
import com.cupons.sms.domain.repository.CouponRepository
import com.cupons.sms.util.UiText
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/**
 * DetailViewModel — מנהל את מסך פרטי קופון בודד.
 *
 * משתמש ב-AssistedInject כדי לאפשר יצירת ViewModel נפרד לכל עמוד ב-HorizontalPager.
 * ה-couponId מוזרק ישירות ולא דרך SavedStateHandle.
 *
 * כל הכתיבות עוברות דרך פעולות ממוקדות ב-Repository (טרנזקציה + אכיפת מדיניות מצבים);
 * ה-ViewModel לא כותב שורת קופון מלאה מ-snapshot.
 */
@HiltViewModel(assistedFactory = DetailViewModel.Factory::class)
class DetailViewModel @AssistedInject constructor(
    private val repository: CouponRepository,
    @Assisted val couponId: Long
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(couponId: Long): DetailViewModel
    }

    private val _uiState = MutableStateFlow(DetailUiState())
    val uiState: StateFlow<DetailUiState> = _uiState.asStateFlow()

    init {
        loadCoupon()
        observeUsageLog()
    }

    private fun loadCoupon() {
        viewModelScope.launch { reloadCoupon() }
    }

    private suspend fun reloadCoupon() {
        val coupon = repository.getCouponById(couponId)
        _uiState.update {
            it.copy(
                coupon    = coupon,
                isLoading = false,
                notFound  = coupon == null
            )
        }
    }

    private fun observeUsageLog() {
        repository.getUsageLog(couponId)
            .onEach { log ->
                _uiState.update { it.copy(usageLog = log) }
            }
            .launchIn(viewModelScope)
    }

    /**
     * עדכון יתרה + תאריך תפוגה בפעולה אטומית אחת.
     *
     * @param newBalance  היתרה החדשה, או null אם לא ידועה/לא שונתה
     * @param note        הערה אופציונלית (תישמר בלוג השימוש)
     * @param expiry      שינוי התוקף (Unchanged / Remove / Set)
     *
     * לחיצה חוזרת בזמן שמירה מתעלמת (isSaving). בכישלון — editError מוצג והדיאלוג
     * נשאר פתוח עם הערכים שהוזנו; בהצלחה — editCompletedCount עולה והמסך סוגר את הדיאלוג.
     */
    fun updateDetailsAndBalance(newBalance: Double?, note: String? = null, expiry: ExpiryEdit) {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true, editError = null) }
        viewModelScope.launch {
            val outcome = try {
                repository.editDetails(couponId, newBalance, expiry, note)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            reloadCoupon()
            val updated = _uiState.value.coupon
            _uiState.update {
                when (outcome) {
                    EditOutcome.UPDATED -> it.copy(
                        isSaving           = false,
                        editCompletedCount = it.editCompletedCount + 1,
                        successMessage     = buildSuccessMessage(updated)
                    )
                    EditOutcome.NO_CHANGE -> it.copy(
                        isSaving           = false,
                        editCompletedCount = it.editCompletedCount + 1,
                        successMessage     = UiText.res(R.string.detail_msg_no_change)
                    )
                    EditOutcome.NOT_ALLOWED -> it.copy(
                        isSaving  = false,
                        editError = UiText.res(R.string.detail_error_not_editable)
                    )
                    EditOutcome.NOT_FOUND -> it.copy(
                        isSaving  = false,
                        editError = UiText.res(R.string.detail_error_not_found)
                    )
                    null -> it.copy(
                        isSaving  = false,
                        editError = UiText.res(R.string.detail_error_save_failed)
                    )
                }
            }
        }
    }

    private fun buildSuccessMessage(coupon: Coupon?): UiText {
        val balance = coupon?.displayBalance
        return if (coupon != null && balance != null) {
            UiText.res(R.string.detail_msg_updated_balance, coupon.formatAmount(balance))
        } else {
            UiText.res(R.string.detail_msg_updated)
        }
    }

    fun markAsUsed() {
        viewModelScope.launch {
            when (runCatchingNonCancel { repository.markAsUsed(couponId) }) {
                EditOutcome.UPDATED -> _uiState.update { it.copy(isMarkedUsed = true) }
                EditOutcome.NOT_ALLOWED -> {
                    reloadCoupon()
                    _uiState.update { it.copy(successMessage = UiText.res(R.string.detail_msg_already_closed)) }
                }
                else -> _uiState.update { it.copy(successMessage = UiText.res(R.string.detail_msg_action_failed)) }
            }
        }
    }

    fun deleteCoupon() {
        viewModelScope.launch {
            when (runCatchingNonCancel { repository.deleteCoupon(couponId) }) {
                EditOutcome.UPDATED -> _uiState.update { it.copy(isDeleted = true) }
                EditOutcome.NOT_ALLOWED -> reloadCoupon()
                else -> _uiState.update { it.copy(successMessage = UiText.res(R.string.detail_msg_delete_failed)) }
            }
        }
    }

    /** שחזור קופון שנמחק — נשאר במסך ומציג את הקופון המשוחזר. */
    fun restoreCoupon() {
        viewModelScope.launch {
            when (runCatchingNonCancel { repository.restoreCoupon(couponId) }) {
                EditOutcome.UPDATED -> {
                    reloadCoupon()
                    _uiState.update { it.copy(successMessage = UiText.res(R.string.detail_msg_restored)) }
                }
                EditOutcome.NOT_ALLOWED -> reloadCoupon()
                else -> _uiState.update { it.copy(successMessage = UiText.res(R.string.detail_msg_restore_failed)) }
            }
        }
    }

    fun updateNotes(notes: String) {
        viewModelScope.launch {
            runCatchingNonCancel { repository.updateNotes(couponId, notes) }
            reloadCoupon()
        }
    }

    fun dismissMessage() {
        _uiState.update { it.copy(successMessage = null) }
    }

    fun clearEditError() {
        _uiState.update { it.copy(editError = null) }
    }

    private inline fun runCatchingNonCancel(block: () -> EditOutcome): EditOutcome? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
}

data class DetailUiState(
    val coupon: Coupon? = null,
    val usageLog: List<UsageLog> = emptyList(),
    val isLoading: Boolean = true,
    val notFound: Boolean = false,
    val isMarkedUsed: Boolean = false,
    val isDeleted: Boolean = false,
    val successMessage: UiText? = null,
    /** שמירת עריכה בתהליך — חוסם לחיצה כפולה */
    val isSaving: Boolean = false,
    /** שגיאת שמירה — הדיאלוג נשאר פתוח עם הערכים שהוזנו */
    val editError: UiText? = null,
    /** עולה בכל שמירה שהסתיימה בהצלחה — המסך סוגר את הדיאלוג כשהערך משתנה */
    val editCompletedCount: Int = 0
)
