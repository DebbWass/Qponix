package com.cupons.sms.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cupons.sms.R
import com.cupons.sms.data.prefs.AppPreferences
import com.cupons.sms.util.GrammaticalGender
import com.cupons.sms.util.LocalGrammaticalGender
import com.cupons.sms.util.NotificationHelper
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import com.cupons.sms.ui.navigation.AppNavigation
import com.cupons.sms.ui.theme.CuponsSMSTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * MainActivity — נקודת הכניסה של האפליקציה.
 *
 * @AndroidEntryPoint מאפשר ל-Hilt להזריק dependencies ל-Activity זה
 * ולכל ה-composables/ViewModels שלו.
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var prefs: AppPreferences
    @Inject lateinit var notificationHelper: NotificationHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge() // תמיכה בתצוגה edge-to-edge
        // המסך נוצר מחדש אחרי החלפת שפה — מעדכנים את שמות ערוצי ההתראות לשפה החדשה
        notificationHelper.createChannels()
        setContent {
            // לשון הפנייה (זכר / נקבה / ניטרלי) לכל המחרוזות המגדריות בממשק
            val gender by prefs.grammaticalGender.collectAsStateWithLifecycle(GrammaticalGender.OTHER)
            CuponsSMSTheme {
                // כיוון לפי שפת הממשק בפועל (עברית → RTL, אנגלית → LTR) — ראה R.bool.ui_is_rtl
                val direction = if (resources.getBoolean(R.bool.ui_is_rtl)) LayoutDirection.Rtl else LayoutDirection.Ltr
                CompositionLocalProvider(
                    LocalLayoutDirection provides direction,
                    LocalGrammaticalGender provides gender
                ) {
                    AppNavigation()
                }
            }
        }
    }
}
