package com.cupons.sms.util

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.room.withTransaction
import com.cupons.sms.R
import com.cupons.sms.data.db.AppDatabase
import com.cupons.sms.data.db.dao.CouponDao
import com.cupons.sms.data.db.dao.UsageLogDao
import com.cupons.sms.data.db.entity.CouponEntity
import com.cupons.sms.data.db.entity.UsageLogEntity
import com.cupons.sms.data.prefs.AppPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** תוצאת ייצוא גיבוי */
sealed interface ExportResult {
    data class Success(val coupons: Int, val usageLogs: Int) : ExportResult
    data class Failure(val message: UiText) : ExportResult
}

/**
 * ייצוא גיבוי ידני (v3) ליעד שהמשתמש בחר ב-Document Picker (Storage Access Framework).
 *
 * - אין כתיבה ישירה ל-Downloads ואין צורך בהרשאת אחסון (גם ב-API 26–28).
 * - snapshot עקבי: קופונים + יומן נקראים באותה טרנזקציה.
 * - כישלון כתיבה: מנסה למחוק את הקובץ החלקי (אם הספק מאפשר); חותמת "גיבוי אחרון"
 *   מתעדכנת רק אחרי כתיבה שהושלמה.
 * - כל ה-I/O רץ על Dispatchers.IO.
 */
@Singleton
class ExportManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: AppDatabase,
    private val couponDao: CouponDao,
    private val usageLogDao: UsageLogDao,
    private val prefs: AppPreferences
) {
    companion object {
        private const val TAG = "ExportManager"
        const val BACKUP_VERSION = BackupCodec.VERSION
        const val MIME_JSON = "application/json"
    }

    /** שם קובץ מוצע ל-Document Picker */
    fun suggestedFileName(now: Long = System.currentTimeMillis()): String =
        "qponix_backup_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(now))}.json"

    /** snapshot עקבי של כל הקופונים (כולל מחוקים/ממתינים) וכל היומן */
    suspend fun buildSnapshot(includeRawSms: Boolean): JSONObject {
        val (coupons, logs) = db.withTransaction {
            couponDao.getAllForBackup() to usageLogDao.getAll()
        }
        return buildBackupJson(coupons, logs, includeRawSms)
    }

    /** בונה את ה-JSON — פונקציה טהורה, ניתנת לבדיקה ביחידה. */
    fun buildBackupJson(
        coupons: List<CouponEntity>,
        usageLogs: List<UsageLogEntity>,
        includeRawSms: Boolean = true
    ): JSONObject = BackupCodec.encode(coupons, usageLogs, includeRawSms)

    /**
     * כותב גיבוי ל-[uri] שהתקבל מ-ACTION_CREATE_DOCUMENT.
     */
    suspend fun exportToUri(uri: Uri, includeRawSms: Boolean): ExportResult = withContext(Dispatchers.IO) {
        val json = try {
            buildSnapshot(includeRawSms)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "export snapshot failed: ${e.javaClass.simpleName}")
            return@withContext ExportResult.Failure(UiText.res(R.string.backup_error_read_data))
        }
        val bytes = json.toString(2).toByteArray(Charsets.UTF_8)
        val couponCount = json.getJSONArray("coupons").length()
        val logCount = json.getJSONArray("usageLogs").length()

        try {
            // "wt" — כתיבה עם קיצוץ, כדי שקובץ קיים שנבחר שוב לא יישאר עם זנב ישן
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: return@withContext failAndCleanup(uri, UiText.res(R.string.backup_error_open_for_write))
            stream.use { out ->
                out.write(bytes)
                out.flush()
            }
        } catch (e: CancellationException) {
            deletePartial(uri)
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "export write failed: ${e.javaClass.simpleName}")
            return@withContext failAndCleanup(uri, UiText.res(R.string.backup_error_write))
        }

        prefs.saveLastBackupTimestamp(System.currentTimeMillis())
        Log.i(TAG, "export ok: coupons=$couponCount logs=$logCount")
        ExportResult.Success(couponCount, logCount)
    }

    private fun failAndCleanup(uri: Uri, message: UiText): ExportResult {
        deletePartial(uri)
        return ExportResult.Failure(message)
    }

    /** ניקוי קובץ חלקי — רק אם הספק תומך במחיקה; כישלון מחיקה לא מסתיר את השגיאה המקורית. */
    private fun deletePartial(uri: Uri) {
        try {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        } catch (e: Exception) {
            Log.w(TAG, "partial export cleanup not possible: ${e.javaClass.simpleName}")
        }
    }
}
