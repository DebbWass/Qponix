package com.cupons.sms.ui.screens.statistics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cupons.sms.data.db.dao.CouponDao
import com.cupons.sms.data.db.dao.MerchantUsage
import com.cupons.sms.data.db.dao.MonthlyCurrencyUsage
import com.cupons.sms.data.db.dao.UsageLogDao
import com.cupons.sms.domain.model.ExpiryRules
import com.cupons.sms.domain.model.Money
import com.cupons.sms.util.AppClock
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * סכומים לפי מטבע — אין חיבור ₪ עם $ (אין שערי המרה; האפליקציה מקומית בלבד).
 * הספירות זהות לכללי הטאבים במסך הבית ([ExpiryRules]): פעילים = חיים ולא פגי תוקף,
 * פגי תוקף = חיים שפג תוקפם; ממתינים לאישור ומחוקים אינם נספרים.
 */
data class StatisticsUiState(
    val isLoading       : Boolean                    = true,
    /** מטבע → סכום שנוצל */
    val totalSaved      : Map<String, Double>        = emptyMap(),
    /** מטבע → יתרה שנאבדה בקופונים שפג תוקפם */
    val totalExpiredLost: Map<String, Double>        = emptyMap(),
    val activeCoupons   : Int                        = 0,
    val expiredCoupons  : Int                        = 0,
    val usedCoupons     : Int                        = 0,
    val monthlyUsage    : List<MonthlyCurrencyUsage> = emptyList(),
    val topMerchants    : List<MerchantUsage>        = emptyList()
) {
    val totalSavedText: String get() = Money.formatTotals(totalSaved)
    val totalExpiredLostText: String get() = Money.formatTotals(totalExpiredLost)
}

@HiltViewModel
class StatisticsViewModel @Inject constructor(
    private val couponDao  : CouponDao,
    private val usageLogDao: UsageLogDao,
    private val clock      : AppClock
) : ViewModel() {

    private val _uiState = MutableStateFlow(StatisticsUiState())
    val uiState: StateFlow<StatisticsUiState> = _uiState.asStateFlow()

    // מזהה טעינה נוכחי — ריצת רענון חדשה מבטלת קודמת (מונע חפיפה/last-write-wins)
    private var loadJob: Job? = null

    init {
        loadStatistics()
    }

    fun loadStatistics() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                coroutineScope {
                    val coupons      = async { couponDao.getAllActive().map { it.toDomain() } }
                    val savedByCur   = async { usageLogDao.getTotalUsedByCurrency() }
                    val monthly      = async { usageLogDao.getMonthlyUsageByCurrency() }
                    val topMerchants = async { usageLogDao.getTopMerchants() }

                    val now  = clock.now()
                    val live = coupons.await().filter { ExpiryRules.isLiveForCounting(it) }
                    val (expired, active) = live.partition { ExpiryRules.isExpired(it.expiresAt, now) }
                    val used = coupons.await().count { (it.isUsed || it.isArchived) && !it.isDeleted }
                    val lost = expired
                        .mapNotNull { c -> c.displayBalance?.takeIf { it > 0 }?.let { c.currency to it } }
                        .groupBy({ it.first }, { it.second })
                        .mapValues { (_, v) -> Money.round(v.sum()) }

                    _uiState.update {
                        it.copy(
                            isLoading        = false,
                            totalSaved       = savedByCur.await().associate { t -> t.currency to Money.round(t.total) },
                            totalExpiredLost = lost,
                            activeCoupons    = active.size,
                            expiredCoupons   = expired.size,
                            usedCoupons      = used,
                            monthlyUsage     = monthly.await(),
                            topMerchants     = topMerchants.await()
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }
}
