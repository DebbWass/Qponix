package com.cupons.sms.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cupons.sms.data.prefs.AppPreferences
import com.cupons.sms.util.GrammaticalGender
import com.cupons.sms.util.LocalGrammaticalGender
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
class MainActivity : ComponentActivity() {

    @Inject lateinit var prefs: AppPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge() // תמיכה בתצוגה edge-to-edge
        setContent {
            // לשון הפנייה (זכר / נקבה / ניטרלי) לכל המחרוזות המגדריות בממשק
            val gender by prefs.grammaticalGender.collectAsStateWithLifecycle(GrammaticalGender.OTHER)
            CuponsSMSTheme {
                // כפה RTL על כל ממשק האפליקציה — כל Row/Column/Scaffold יתיישרו ימין לשמאל
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalGrammaticalGender provides gender
                ) {
                    AppNavigation()
                }
            }
        }
    }
}
