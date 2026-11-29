package com.cupons.sms.util

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.room.withTransaction
import com.cupons.sms.R
import com.cupons.sms.data.db.AppDatabase
import com.cupons.sms.data.db.dao.CouponDao
import com.cupons.sms.data.db.dao.UsageLogDao
import com.cupons.sms.data.db.entity.CouponEntity
import com.cupons.sms.data.repository.CouponRepositoryImpl
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class ImportResult(
    /** קופונים חדשים שנוספו */
    val imported      : Int = 0,
    /** קופונים שכבר קיימים במכשיר — דולגו (לא נדרסו) */
    val skipped       : Int = 0,
    /** רשומות היסטוריית שימוש שנוספו */
    val logsImported  : Int = 0,
    val error         : UiText? = null
)

/**
 * שחזור גיבוי ידני (v1 / v2 / v3).
 *
 * מדיניות (מאושרת — סקירה הנדסית, שלב 2):
 *  1. **אימות מלא לפני כתיבה** — [BackupCodec.decode] בודק את כל הקובץ; רשומה פגומה
 *     (גם האחרונה) → שגיאה וה-DB לא משתנה.
 *  2. **טרנזקציה אחת** — קופונים + יומן נכתבים יחד; כישלון באמצע מבטל הכול.
 *  3. **זהות רשומה**:
 *       - יש sms_id → אותו sms_id, או (קופון SMS) אותו קוד+שולח שכבר קיים (כמו dedup הקליטה);
 *       - אחרת (ידני / גיבוי ישן) → טביעת תוכן: קוד + שולח + created_at.
 *  4. **מיזוג** — רשומה שכבר קיימת במכשיר מדולגת ולא נדרסת, וגם היסטוריית השימוש שלה
 *     מהקובץ לא מתווספת (המכשיר הוא מקור האמת). לכן שחזור חוזר של אותו קובץ
 *     לא משנה ספירות, יתרות או סכומי שימוש.
 */
@Singleton
class ImportManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: AppDatabase,
    private val couponDao: CouponDao,
    private val usageLogDao: UsageLogDao
) {
    companion object {
        private const val TAG = "ImportManager"
        /** הגנה מקובץ ענק שנבחר בטעות (גיבוי טיפוסי: עשרות KB) */
        private const val MAX_BACKUP_BYTES = 20L * 1024 * 1024
    }

    suspend fun importFromUri(uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val content = try {
            readLimited(uri) ?: return@withContext ImportResult(error = UiText.res(R.string.restore_error_read_file))
        } catch (e: CancellationException) {
            throw e
        } catch (e: TooLargeException) {
            return@withContext ImportResult(error = UiText.res(R.string.restore_error_too_large))
        } catch (e: Exception) {
            Log.e(TAG, "import read failed: ${e.javaClass.simpleName}")
            return@withContext ImportResult(error = UiText.res(R.string.restore_error_read_file))
        }
        importFromJson(content)
    }

    private class TooLargeException : Exception()

    private fun readLimited(uri: Uri): String? {
        val input = context.contentResolver.openInputStream(uri) ?: return null
        return input.use { stream ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val n = stream.read(chunk)
                if (n < 0) break
                total += n
                if (total > MAX_BACKUP_BYTES) throw TooLargeException()
                buffer.write(chunk, 0, n)
            }
            buffer.toString(Charsets.UTF_8.name())
        }
    }

    /**
     * ליבת השחזור — מקבל מחרוזת JSON. מופרד לצורך בדיקות יחידה.
     * לעולם לא זורק על קלט פגום — מחזיר [ImportResult.error].
     */
    suspend fun importFromJson(content: String): ImportResult {
        val payload = when (val decoded = BackupCodec.decode(content)) {
            is BackupCodec.DecodeResult.Failure -> return ImportResult(error = decoded.message)
            is BackupCodec.DecodeResult.Success -> decoded.payload
        }

        return try {
            val result = db.withTransaction {
                var imported = 0
                var skipped = 0
                var logs = 0
                val backupIdToNewId = HashMap<Long, Long>()

                for (c in payload.coupons) {
                    if (existsAlready(c.entity)) {
                        skipped++
                        continue
                    }
                    val newId = couponDao.insert(c.entity)
                    if (newId > 0) {
                        imported++
                        if (c.backupId > 0) backupIdToNewId[c.backupId] = newId
                    } else {
                        skipped++
                    }
                }

                for (l in payload.logs) {
                    // יומן של קופון שדולג (קיים במכשיר) לא מתווסף — המכשיר הוא מקור האמת
                    val newCouponId = backupIdToNewId[l.backupCouponId] ?: continue
                    usageLogDao.insert(l.entity.copy(id = 0, couponId = newCouponId))
                    logs++
                }
                ImportResult(imported = imported, skipped = skipped, logsImported = logs)
            }
            Log.i(
                TAG,
                "import ok: v=${payload.version} imported=${result.imported} skipped=${result.skipped} " +
                    "logs=${result.logsImported} orphanLogs=${payload.orphanLogsSkipped}"
            )
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "import transaction failed: ${e.javaClass.simpleName}")
            ImportResult(error = UiText.res(R.string.restore_error_transaction))
        }
    }

    private suspend fun existsAlready(c: CouponEntity): Boolean {
        val smsId = c.smsId
        if (smsId != null) {
            if (couponDao.getBySmsId(smsId) != null) return true
            // כלל ה-dedup של הקליטה (קוד+שולח+±24h) חל רק על רשומה חיה מהגיבוי;
            // רשומה מחוקה מהגיבוי לא תידחה בגלל עותק פעיל שנקלט מחדש.
            if (!c.isDeleted &&
                CouponRepositoryImpl.isIntakeDuplicate(couponDao, c.couponCode, c.sender, c.receivedAt)
            ) return true
        }
        return couponDao.findIdByFingerprint(c.couponCode, c.sender, c.createdAt) != null
    }
}
