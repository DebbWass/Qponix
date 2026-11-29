package com.cupons.sms.ui.screens.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cupons.sms.R
import com.cupons.sms.data.db.dao.CouponDao
import com.cupons.sms.data.prefs.AppPreferences
import com.cupons.sms.data.sms.DateOrder
import com.cupons.sms.data.sms.SmsParser
import com.cupons.sms.util.AppLanguageController
import com.cupons.sms.util.AppLanguageOption
import com.cupons.sms.util.ExportManager
import com.cupons.sms.util.ExportResult
import com.cupons.sms.util.GrammaticalGender
import com.cupons.sms.util.ImportManager
import com.cupons.sms.util.ImportResult
import com.cupons.sms.util.SystemAccess
import com.cupons.sms.util.SystemStatus
import com.cupons.sms.util.UiText
import dagger.hilt.android.lifecycle.HiltViewModel
import com.cupons.sms.di.DefaultDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    /** תזכורות תפוגה */
    val notificationsEnabled  : Boolean         = true,
    /** התראות "קופון חדש" / "ממתין לאישור" */
    val newCouponNotificationsEnabled: Boolean  = true,
    val notificationDaysBefore: Int             = 3,
    val whatsappEnabled       : Boolean         = false,
    val lastBackupTimestamp   : Long            = 0L
)

data class BackupUiState(
    val isBackingUp  : Boolean = false,
    val isRescanning : Boolean = false,
    val backupMessage: UiText? = null
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val prefs        : AppPreferences,
    private val exportManager: ExportManager,
    private val importManager: ImportManager,
    private val dao          : CouponDao,
    private val smsParser    : SmsParser,
    private val systemAccess : SystemAccess,
    private val appLanguage  : AppLanguageController,
    @DefaultDispatcher private val computeDispatcher: CoroutineDispatcher
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = combine(
        prefs.notificationsEnabled,
        prefs.newCouponNotificationsEnabled,
        prefs.notificationDaysBefore,
        prefs.whatsappEnabled,
        prefs.lastBackupTimestamp
    ) { expiryEnabled, newEnabled, days, waEnabled, lastBackup ->
        SettingsUiState(
            notificationsEnabled          = expiryEnabled,
            newCouponNotificationsEnabled = newEnabled,
            notificationDaysBefore        = days,
            whatsappEnabled               = waEnabled,
            lastBackupTimestamp           = lastBackup
        )
    }.stateIn(
        scope        = viewModelScope,
        started      = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState()
    )

    /** לשון הפנייה בממשק העברי (זכר / נקבה / ניטרלי) */
    val grammaticalGender: StateFlow<GrammaticalGender> = prefs.grammaticalGender.stateIn(
        scope        = viewModelScope,
        started      = SharingStarted.WhileSubscribed(5_000),
        initialValue = GrammaticalGender.OTHER
    )

    /** שפת הממשק — לפי הטלפון / עברית / אנגלית. שינוי יוצר את המסך מחדש (AppCompat). */
    private val _language = MutableStateFlow(appLanguage.current())
    val language: StateFlow<AppLanguageOption> = _language.asStateFlow()

    fun setLanguage(option: AppLanguageOption) {
        if (option == _language.value) return
        _language.value = option
        appLanguage.set(option)
    }

    /** ברירת מחדל לתאריך דו-משמעי בהודעות באנגלית (יום/חודש או חודש/יום) — I5 */
    val englishDateOrder: StateFlow<DateOrder> = prefs.englishDateOrder.stateIn(
        scope        = viewModelScope,
        started      = SharingStarted.WhileSubscribed(5_000),
        initialValue = DateOrder.DMY
    )

    fun setEnglishDateOrder(order: DateOrder) {
        viewModelScope.launch { prefs.setEnglishDateOrder(order) }
    }

    fun setGrammaticalGender(gender: GrammaticalGender) {
        viewModelScope.launch { prefs.setGrammaticalGender(gender) }
    }

    private val _backupState = MutableStateFlow(BackupUiState())
    val backupState: StateFlow<BackupUiState> = _backupState.asStateFlow()

    // ─── מצב מערכת אפקטיבי (הרשאות / ערוצים / נגישות) ───
    private val _systemStatus = MutableStateFlow(SystemStatus())
    val systemStatus: StateFlow<SystemStatus> = _systemStatus.asStateFlow()

    /** נקרא בכל חזרה למסך (ON_RESUME) ואחרי תשובת בקשת הרשאה — משקף גם שלילה מאוחרת */
    fun refreshSystemStatus() {
        _systemStatus.value = systemAccess.current()
    }

    /** תזכורות תפוגה */
    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setNotificationsEnabled(enabled) }
    }

    /** התראות "קופון חדש" / "ממתין לאישור" (SMS + WhatsApp) */
    fun setNewCouponNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setNewCouponNotificationsEnabled(enabled) }
    }

    fun setNotificationDaysBefore(days: Int) {
        viewModelScope.launch { prefs.setNotificationDaysBefore(days) }
    }

    fun setWhatsappEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setWhatsappEnabled(enabled) }
    }

    /** שם קובץ מוצע ל-Document Picker */
    fun suggestedBackupFileName(): String = exportManager.suggestedFileName()

    /**
     * ייצוא ליעד שהמשתמש בחר (ACTION_CREATE_DOCUMENT).
     * @param includeRawSms האם לכלול את טקסט ההודעות המקוריות (נבחר בדיאלוג הגילוי)
     */
    fun exportTo(uri: Uri, includeRawSms: Boolean) {
        if (_backupState.value.isBackingUp) return
        _backupState.update { it.copy(isBackingUp = true, backupMessage = null) }
        viewModelScope.launch {
            val result = exportManager.exportToUri(uri, includeRawSms)
            _backupState.update {
                it.copy(
                    isBackingUp   = false,
                    backupMessage = when (result) {
                        is ExportResult.Success ->
                            UiText.res(
                                R.string.backup_saved,
                                UiText.plural(R.plurals.coupons_count, result.coupons),
                                UiText.plural(R.plurals.usage_logs_count, result.usageLogs)
                            )
                        is ExportResult.Failure -> result.message
                    }
                )
            }
        }
    }

    /** המשתמש סגר את בורר הקבצים בלי לבחור יעד */
    fun onExportCancelled() {
        _backupState.update { it.copy(backupMessage = UiText.res(R.string.backup_export_cancelled)) }
    }

    fun restoreFromFile(uri: Uri) {
        if (_backupState.value.isBackingUp) return
        _backupState.update { it.copy(isBackingUp = true, backupMessage = null) }
        viewModelScope.launch {
            val result = importManager.importFromUri(uri)
            _backupState.update {
                it.copy(
                    isBackingUp   = false,
                    backupMessage = result.error ?: restoreMessage(result)
                )
            }
        }
    }

    private fun restoreMessage(result: ImportResult): UiText {
        val coupons = UiText.plural(R.plurals.coupons_count, result.imported)
        val logs = UiText.plural(R.plurals.usage_logs_count, result.logsImported)
        return if (result.skipped > 0) UiText.res(R.string.restore_done_with_skipped, coupons, logs, result.skipped)
               else UiText.res(R.string.restore_done, coupons, logs)
    }

    fun dismissBackupMessage() {
        _backupState.update { it.copy(backupMessage = null) }
    }

    /**
     * סריקה מחדש של תאריכי תפוגה — מעדכן קופונים קיימים ב-DB שאין להם תאריך.
     * משתמש ב-EXPIRY_PATTERNS המעודכנים כדי לחלץ תאריך מגוף ה-SMS המקורי.
     */
    fun rescanExpiryDates() {
        if (_backupState.value.isRescanning) return
        _backupState.update { it.copy(isRescanning = true, backupMessage = null) }
        viewModelScope.launch {
            try {
                val coupons = dao.getCouponsWithNoExpiry()
                val hints = prefs.dateHints()
                // פרסור (CPU) מחוץ ל-Main thread
                val found = withContext(computeDispatcher) {
                    coupons.mapNotNull { entity ->
                        val body = entity.rawSmsBody ?: return@mapNotNull null
                        smsParser.extractExpiryOnly(body, entity.receivedAt, entity.sender, hints)?.let { entity.id to it }
                    }
                }
                found.forEach { (id, expiresAt) -> dao.updateExpiresAt(id, expiresAt) }
                val updated = found.size
                _backupState.update {
                    it.copy(
                        isRescanning  = false,
                        backupMessage = if (updated > 0)
                            UiText.plural(R.plurals.rescan_updated, updated)
                        else
                            UiText.res(R.string.rescan_none, coupons.size)
                    )
                }
            } catch (e: Exception) {
                _backupState.update {
                    it.copy(isRescanning = false, backupMessage = UiText.res(R.string.rescan_failed))
                }
            }
        }
    }
}
