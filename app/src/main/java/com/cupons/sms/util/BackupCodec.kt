package com.cupons.sms.util

import com.cupons.sms.R
import com.cupons.sms.data.db.entity.CouponEntity
import com.cupons.sms.data.db.entity.UsageLogEntity
import androidx.annotation.StringRes
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * קידוד / פענוח קובץ הגיבוי הידני — פונקציות טהורות (ללא DB / Context), לבדיקות יחידה.
 *
 * גרסאות:
 *  - v1: קופונים בלבד.
 *  - v2: + usageLogs. ייצוא v2 כלל רק קופונים לא-מחוקים אך את כל היומן — לכן ביבוא v1/v2
 *        רשומות יומן "יתומות" (ללא קופון בקובץ) מדולגות ונספרות, ולא נחשבות שגיאה.
 *  - v3: + אובייקט scope; כולל את כל הקופונים (גם מחוקים וממתינים) ואת כל היומן.
 *        ב-v3 רשומת יומן יתומה היא שגיאת תקינות.
 *
 * [decode] מאמת את כל הקובץ (מבנה, טיפוסים, קשרים) לפני שמשהו נכתב ל-DB.
 * הודעות השגיאה לא מצטטות תוכן מהקובץ (קודים / טקסט הודעות).
 */
object BackupCodec {

    const val VERSION = 3
    private val SUPPORTED_VERSIONS = 1..VERSION

    /** רשומת קופון מפוענחת: ה-id המקורי בקובץ (לשיוך היומן) + ישות מוכנה להכנסה (id = 0). */
    data class BackupCoupon(val backupId: Long, val entity: CouponEntity)

    /** רשומת יומן מפוענחת: id הקופון בקובץ + ישות (couponId יוחלף בזמן הכנסה). */
    data class BackupLog(val backupCouponId: Long, val entity: UsageLogEntity)

    data class Payload(
        val version: Int,
        val coupons: List<BackupCoupon>,
        val logs: List<BackupLog>,
        /** רשומות יומן מ-v1/v2 שאין להן קופון בקובץ — דולגו */
        val orphanLogsSkipped: Int
    )

    sealed interface DecodeResult {
        data class Success(val payload: Payload) : DecodeResult
        data class Failure(val message: UiText) : DecodeResult
    }

    // ─── Encode ───

    fun encode(
        coupons: List<CouponEntity>,
        usageLogs: List<UsageLogEntity>,
        includeRawSms: Boolean,
        exportedAt: Long = System.currentTimeMillis()
    ): JSONObject {
        val root = JSONObject()
        root.put("version", VERSION)
        root.put("exportedAt", exportedAt)
        root.put("count", coupons.size)
        root.put("scope", JSONObject().apply {
            put("deletedIncluded", true)
            put("pendingIncluded", true)
            put("usageLogIncluded", true)
            put("rawSmsIncluded", includeRawSms)
            put("preferencesIncluded", false)
        })

        val couponsArray = JSONArray()
        coupons.forEach { c ->
            val obj = JSONObject()
            obj.put("id", c.id)
            obj.put("smsId", c.smsId ?: JSONObject.NULL)
            obj.put("sender", c.sender)
            obj.put("rawSmsBody", if (includeRawSms) c.rawSmsBody ?: JSONObject.NULL else JSONObject.NULL)
            obj.put("couponCode", c.couponCode)
            obj.put("originalAmount", c.originalAmount ?: JSONObject.NULL)
            obj.put("remainingBalance", c.remainingBalance ?: JSONObject.NULL)
            obj.put("currency", c.currency)
            obj.put("merchantName", c.merchantName ?: JSONObject.NULL)
            obj.put("websiteUrl", c.websiteUrl ?: JSONObject.NULL)
            obj.put("receivedAt", c.receivedAt)
            obj.put("expiresAt", c.expiresAt ?: JSONObject.NULL)
            obj.put("isUsed", c.isUsed)
            obj.put("isArchived", c.isArchived)
            obj.put("isDeleted", c.isDeleted)
            obj.put("notes", c.notes ?: JSONObject.NULL)
            obj.put("confidence", c.confidence.toDouble())
            obj.put("isPending", c.isPending)
            obj.put("createdAt", c.createdAt)
            obj.put("updatedAt", c.updatedAt)
            couponsArray.put(obj)
        }
        root.put("coupons", couponsArray)

        val logsArray = JSONArray()
        usageLogs.forEach { l ->
            val obj = JSONObject()
            obj.put("id", l.id)
            obj.put("couponId", l.couponId)
            obj.put("amountUsed", l.amountUsed)
            obj.put("balanceAfter", l.balanceAfter)
            obj.put("usedAt", l.usedAt)
            obj.put("note", l.note ?: JSONObject.NULL)
            logsArray.put(obj)
        }
        root.put("usageLogs", logsArray)
        return root
    }

    // ─── Decode + validate ───

    private class Invalid(val text: UiText) : Exception()

    fun decode(content: String): DecodeResult {
        val root = try {
            JSONObject(content)
        } catch (e: JSONException) {
            return DecodeResult.Failure(UiText.res(R.string.restore_error_not_json))
        }
        return try {
            DecodeResult.Success(decodeRoot(root))
        } catch (e: Invalid) {
            DecodeResult.Failure(e.text)
        } catch (e: JSONException) {
            DecodeResult.Failure(UiText.res(R.string.restore_error_invalid))
        }
    }

    private fun decodeRoot(root: JSONObject): Payload {
        val version = root.optInt("version", 0)
        if (version !in SUPPORTED_VERSIONS) throw Invalid(UiText.res(R.string.restore_error_unsupported_version, version))

        val couponsJson = root.optJSONArray("coupons") ?: throw Invalid(UiText.res(R.string.restore_error_missing_coupons))
        val coupons = ArrayList<BackupCoupon>(couponsJson.length())
        val seenIds = HashSet<Long>()
        for (i in 0 until couponsJson.length()) {
            val obj = couponsJson.optJSONObject(i) ?: throw Invalid(couponError(i, R.string.restore_field_structure))
            val c = decodeCoupon(obj, i)
            if (c.backupId > 0 && !seenIds.add(c.backupId)) throw Invalid(couponError(i, R.string.restore_field_duplicate_id))
            coupons += c
        }

        val logs = ArrayList<BackupLog>()
        var orphans = 0
        if (version >= 2) {
            val logsJson = root.opt("usageLogs")
            if (logsJson != null && logsJson != JSONObject.NULL) {
                if (logsJson !is JSONArray) throw Invalid(UiText.res(R.string.restore_error_usage_list))
                for (i in 0 until logsJson.length()) {
                    val obj = logsJson.optJSONObject(i) ?: throw Invalid(logError(i, R.string.restore_field_structure))
                    val log = decodeLog(obj, i)
                    if (log.backupCouponId !in seenIds) {
                        if (version >= 3) throw Invalid(logError(i, R.string.restore_field_missing_coupon))
                        orphans++
                        continue
                    }
                    logs += log
                }
            }
        }
        return Payload(version, coupons, logs, orphans)
    }

    private fun decodeCoupon(o: JSONObject, i: Int): BackupCoupon {
        val code = reqString(o, "couponCode") { couponError(i, R.string.restore_field_code) }
        if (code.isBlank()) throw Invalid(couponError(i, R.string.restore_field_empty_code))
        val sender = reqString(o, "sender") { couponError(i, R.string.restore_field_sender) }
        val receivedAt = reqLong(o, "receivedAt") { couponError(i, R.string.restore_field_received_at) }
        val createdAt = optLong(o, "createdAt") { couponError(i, R.string.restore_field_created_at) } ?: receivedAt
        val updatedAt = optLong(o, "updatedAt") { couponError(i, R.string.restore_field_updated_at) } ?: createdAt
        val expiresAt = optLong(o, "expiresAt") { couponError(i, R.string.restore_field_expires_at) }?.takeIf { it > 0 }
        val original = optMoney(o, "originalAmount") { couponError(i, R.string.restore_field_amount) }
        val remaining = optMoney(o, "remainingBalance") { couponError(i, R.string.restore_field_balance) }
        val confidence = (optDouble(o, "confidence") { couponError(i, R.string.restore_field_confidence) } ?: 0.5)
            .coerceIn(0.0, 1.0).toFloat()

        val entity = CouponEntity(
            id               = 0,
            smsId            = optString(o, "smsId")?.takeIf { it.isNotBlank() },
            sender           = sender,
            rawSmsBody       = optString(o, "rawSmsBody"),
            couponCode       = code,
            originalAmount   = original,
            remainingBalance = remaining,
            currency         = optString(o, "currency")?.takeIf { it.isNotBlank() } ?: "₪",
            merchantName     = optString(o, "merchantName"),
            websiteUrl       = optString(o, "websiteUrl"),
            receivedAt       = receivedAt,
            expiresAt        = expiresAt,
            isUsed           = optBool(o, "isUsed") { couponError(i, R.string.restore_field_status) },
            isArchived       = optBool(o, "isArchived") { couponError(i, R.string.restore_field_status) },
            isDeleted        = optBool(o, "isDeleted") { couponError(i, R.string.restore_field_status) },
            notes            = optString(o, "notes"),
            confidence       = confidence,
            isPending        = optBool(o, "isPending") { couponError(i, R.string.restore_field_status) },
            createdAt        = createdAt,
            updatedAt        = updatedAt
        )
        val backupId = optLong(o, "id") { couponError(i, R.string.restore_field_id) } ?: 0L
        return BackupCoupon(backupId, entity)
    }

    private fun decodeLog(o: JSONObject, i: Int): BackupLog {
        val couponId = reqLong(o, "couponId") { logError(i, R.string.restore_field_coupon) }
        val amount = optMoney(o, "amountUsed") { logError(i, R.string.restore_field_amount) }
            ?: throw Invalid(logError(i, R.string.restore_field_amount))
        val after = optMoney(o, "balanceAfter") { logError(i, R.string.restore_field_balance) }
            ?: throw Invalid(logError(i, R.string.restore_field_balance))
        val usedAt = reqLong(o, "usedAt") { logError(i, R.string.restore_field_date) }
        return BackupLog(
            backupCouponId = couponId,
            entity = UsageLogEntity(
                id           = 0,
                couponId     = 0,
                amountUsed   = amount,
                balanceAfter = after,
                usedAt       = usedAt,
                note         = optString(o, "note")
            )
        )
    }

    // ─── typed field readers (null / missing are distinguished from wrong types) ───

    private fun couponError(i: Int, @StringRes field: Int): UiText =
        UiText.res(R.string.restore_error_coupon, i + 1, UiText.res(field))
    private fun logError(i: Int, @StringRes field: Int): UiText =
        UiText.res(R.string.restore_error_log, i + 1, UiText.res(field))

    private fun raw(o: JSONObject, key: String): Any? =
        if (!o.has(key) || o.isNull(key)) null else o.get(key)

    private fun optString(o: JSONObject, key: String): String? =
        when (val v = raw(o, key)) {
            null -> null
            is String -> v
            else -> v.toString()
        }

    private inline fun reqString(o: JSONObject, key: String, err: () -> UiText): String =
        raw(o, key) as? String ?: throw Invalid(err())

    private inline fun optLong(o: JSONObject, key: String, err: () -> UiText): Long? =
        when (val v = raw(o, key)) {
            null -> null
            is Int -> v.toLong()
            is Long -> v
            is Double -> if (v % 1.0 == 0.0) v.toLong() else throw Invalid(err())
            else -> throw Invalid(err())
        }

    private inline fun reqLong(o: JSONObject, key: String, err: () -> UiText): Long =
        optLong(o, key, err) ?: throw Invalid(err())

    private inline fun optDouble(o: JSONObject, key: String, err: () -> UiText): Double? =
        when (val v = raw(o, key)) {
            null -> null
            is Number -> v.toDouble().takeIf { !it.isNaN() && !it.isInfinite() } ?: throw Invalid(err())
            else -> throw Invalid(err())
        }

    private inline fun optMoney(o: JSONObject, key: String, err: () -> UiText): Double? =
        optDouble(o, key, err)?.also { if (it < 0.0) throw Invalid(err()) }

    private inline fun optBool(o: JSONObject, key: String, err: () -> UiText): Boolean =
        when (val v = raw(o, key)) {
            null -> false
            is Boolean -> v
            else -> throw Invalid(err())
        }
}
