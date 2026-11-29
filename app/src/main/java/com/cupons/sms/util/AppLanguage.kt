package com.cupons.sms.util

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit
import androidx.core.os.LocaleListCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * שפת ממשק האפליקציה (i18n — החלטות I1/I2): ברירת המחדל עוקבת אחרי שפת הטלפון;
 * המשתמש יכול לבחור עברית או אנגלית בהגדרות (וב-Android 13+ גם במסך "שפות האפליקציה" של המערכת).
 */
enum class AppLanguageOption(val tag: String) {
    /** לפי שפת הטלפון: אנגלית → אנגלית, כל שפה אחרת → עברית (משאבי ברירת המחדל) */
    SYSTEM(""),
    HEBREW("he"),
    ENGLISH("en");

    companion object {
        fun fromTags(tags: String): AppLanguageOption {
            val first = tags.substringBefore(',').lowercase()
            return when {
                first.startsWith("en") -> ENGLISH
                first.startsWith("he") || first.startsWith("iw") -> HEBREW
                else -> SYSTEM
            }
        }
    }
}

/** ממשק לבחירת שפה — מאפשר fake בבדיקות ViewModel */
interface AppLanguageController {
    fun current(): AppLanguageOption
    fun set(option: AppLanguageOption)
}

/**
 * מימוש מעל AppCompat per-app language (`AppCompatDelegate.setApplicationLocales`):
 * ב-API 33+ מאציל ל-`LocaleManager` של המערכת; ב-26–32 AppCompat שומר את הבחירה בעצמו
 * (`autoStoreLocales` במניפסט) ומחיל אותה על ה-Activities. שינוי שפה יוצר את המסך מחדש.
 *
 * ב-API < 33 ה-Application context **לא** מקבל את השפה שנבחרה, ולכן התראות מ-BroadcastReceiver /
 * Worker / שירות הנגישות היו יוצאות בשפת המערכת. [localizedContext] פותר זאת בעזרת עותק סינכרוני
 * קטן של הבחירה (SharedPreferences — לא DataStore, כי ההתראה נבנית מחוץ ל-coroutine ובתהליך
 * שייתכן שעוד לא יצר Activity). מקור האמת נשאר AppCompat.
 */
@Singleton
class AppLanguage @Inject constructor(
    @ApplicationContext private val context: Context
) : AppLanguageController {

    override fun current(): AppLanguageOption {
        val tags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        return AppLanguageOption.fromTags(tags.ifEmpty { mirroredTag(context) })
    }

    override fun set(option: AppLanguageOption) {
        context.getSharedPreferences(MIRROR_FILE, Context.MODE_PRIVATE)
            .edit { putString(MIRROR_KEY, option.tag) }
        AppCompatDelegate.setApplicationLocales(
            if (option.tag.isEmpty()) LocaleListCompat.getEmptyLocaleList()
            else LocaleListCompat.forLanguageTags(option.tag)
        )
    }

    companion object {
        private const val MIRROR_FILE = "app_language"
        private const val MIRROR_KEY  = "tag"

        private fun mirroredTag(context: Context): String =
            context.getSharedPreferences(MIRROR_FILE, Context.MODE_PRIVATE).getString(MIRROR_KEY, "") ?: ""

        /**
         * Context שהמשאבים שלו בשפת האפליקציה — להתראות ולערוצי התראות שנבנים מה-Application context.
         * ב-API 33+ המערכת כבר מחילה את שפת האפליקציה על כל התהליך, ולכן מוחזר [context] כמו שהוא.
         */
        fun localizedContext(context: Context, sdkInt: Int = Build.VERSION.SDK_INT): Context {
            if (sdkInt >= Build.VERSION_CODES.TIRAMISU) return context
            val tag = mirroredTag(context)
            if (tag.isEmpty()) return context
            val config = Configuration(context.resources.configuration)
            config.setLocale(Locale.forLanguageTag(tag))
            return context.createConfigurationContext(config)
        }
    }
}
