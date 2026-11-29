package com.cupons.sms.ui.screens.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cupons.sms.util.NotificationHelper
import com.cupons.sms.util.NotificationStatus
import com.cupons.sms.ui.theme.*
import com.cupons.sms.util.ExportManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack      : () -> Unit,
    onNavigateToKeywords: () -> Unit,
    onNavigateToStats   : () -> Unit = {},
    viewModel           : SettingsViewModel = hiltViewModel()
) {
    val uiState     by viewModel.uiState.collectAsStateWithLifecycle()
    val backupState by viewModel.backupState.collectAsStateWithLifecycle()
    val systemStatus by viewModel.systemStatus.collectAsStateWithLifecycle()

    // מצב אפקטיבי מתרענן בכל חזרה למסך — משקף שלילה/ביטול מאוחרים בהגדרות המערכת
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshSystemStatus() }

    // Android 13+: בקשת POST_NOTIFICATIONS בעת הפעלת מתג התראות
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { viewModel.refreshSystemStatus() }
    val requestNotificationPermissionIfNeeded = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            systemStatus.newCouponNotifications == NotificationStatus.PERMISSION_REQUIRED
        ) notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { viewModel.refreshSystemStatus() }
    val context     = LocalContext.current
    val snackbarHost= remember { SnackbarHostState() }

    LaunchedEffect(backupState.backupMessage) {
        backupState.backupMessage?.let {
            snackbarHost.showSnackbar(it)
            viewModel.dismissBackupMessage()
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.restoreFromFile(it) } }

    // ─── ייצוא: דיאלוג גילוי תוכן → Document Picker (SAF, ללא הרשאת אחסון) ───
    var showExportDisclosure by rememberSaveable { mutableStateOf(false) }
    var includeRawSms        by rememberSaveable { mutableStateOf(true) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(ExportManager.MIME_JSON)
    ) { uri ->
        if (uri != null) viewModel.exportTo(uri, includeRawSms) else viewModel.onExportCancelled()
    }

    if (showExportDisclosure) {
        ExportDisclosureDialog(
            includeRawSms  = includeRawSms,
            onIncludeRawSmsChange = { includeRawSms = it },
            onContinue = {
                showExportDisclosure = false
                exportLauncher.launch(viewModel.suggestedBackupFileName())
            },
            onDismiss = { showExportDisclosure = false }
        )
    }

    Scaffold(
        containerColor = BgDeep,
        snackbarHost   = { SnackbarHost(snackbarHost) },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF150B35), BgDeep),
                            startY = 0f, endY = 300f
                        )
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "חזרה",
                            tint = Color.White
                        )
                    }
                    Text(
                        text       = "הגדרות",
                        fontSize   = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color      = Color.White,
                        modifier   = Modifier.padding(start = 4.dp)
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            // ─── סקשן התראות ───
            SettingsSection(title = "התראות", icon = Icons.Default.Notifications) {

                // ─── התראות קופון חדש / ממתין (SMS + WhatsApp) ───
                SettingsToggleRow(
                    label   = "התראות על קופון חדש",
                    subtitle= "כשמתקבל קופון ב-SMS או ב-WhatsApp, כולל קופונים שממתינים לאישורך",
                    checked = uiState.newCouponNotificationsEnabled,
                    onToggle= { enabled ->
                        viewModel.setNewCouponNotificationsEnabled(enabled)
                        if (enabled) requestNotificationPermissionIfNeeded()
                    }
                )
                if (uiState.newCouponNotificationsEnabled) {
                    NotificationStatusNotice(
                        status    = systemStatus.newCouponNotifications,
                        channelId = NotificationHelper.CHANNEL_NEW
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                // ─── תזכורות תפוגה ───
                SettingsToggleRow(
                    label   = "תזכורות פקיעת תוקף",
                    subtitle= "התראה כשקופון מאושר עומד לפוג",
                    checked = uiState.notificationsEnabled,
                    onToggle= { enabled ->
                        viewModel.setNotificationsEnabled(enabled)
                        if (enabled) requestNotificationPermissionIfNeeded()
                    }
                )
                if (uiState.notificationsEnabled) {
                    NotificationStatusNotice(
                        status    = systemStatus.expiryNotifications,
                        channelId = NotificationHelper.CHANNEL_EXPIRY
                    )
                }

                if (uiState.notificationsEnabled) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                    // Slider — כמה ימים מראש
                    Column(modifier = Modifier.padding(vertical = 8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text  = "ימים לפני פקיעה",
                                color = TextPrimary,
                                fontSize = 14.sp
                            )
                            Text(
                                text  = "${uiState.notificationDaysBefore} ימים",
                                color = PrimaryGreenLight,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                        Slider(
                            value         = uiState.notificationDaysBefore.toFloat(),
                            onValueChange = { viewModel.setNotificationDaysBefore(it.toInt()) },
                            valueRange    = 1f..14f,
                            steps         = 12,
                            colors        = SliderDefaults.colors(
                                thumbColor       = PrimaryGreen,
                                activeTrackColor = PrimaryGreen
                            )
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("1", color = TextSecondary, fontSize = 11.sp)
                            Text("14", color = TextSecondary, fontSize = 11.sp)
                        }
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                // ─── סריקה מחדש של תאריכי תפוגה ───
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    Text(
                        text     = "סרוק מחדש תאריכי תפוגה",
                        color    = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text     = "מעדכן קופונים שיובאו לפני שיפור זיהוי התאריכים",
                        color    = TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
                    )
                    OutlinedButton(
                        onClick  = { viewModel.rescanExpiryDates() },
                        enabled  = !backupState.isRescanning,
                        colors   = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryGreenLight),
                        border   = BorderStroke(1.dp, Brush.linearGradient(BrandGradient))
                    ) {
                        if (backupState.isRescanning) {
                            CircularProgressIndicator(
                                modifier    = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color       = PrimaryGreenLight
                            )
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null,
                                modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("סרוק מחדש", fontSize = 13.sp)
                    }
                }
            }

            // ─── סקשן גיבוי ───
            SettingsSection(title = "גיבוי ושחזור", icon = Icons.Default.Backup) {

                // תיאור מדויק של היכולת הקיימת — גיבוי ידני לקובץ בלבד, ללא ענן
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    Text(
                        text     = "גיבוי ידני לקובץ",
                        color    = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text     = "ייצוא לקובץ JSON במיקום שתבחר, ושחזור ממנו. הקובץ כולל את כל הקופונים " +
                            "(גם ממתינים ומחוקים) ואת היסטוריית השימוש; ההגדרות אינן נכללות. " +
                            "האפליקציה אינה מגבה לענן ואינה מגבה אוטומטית.",
                        color    = TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                if (uiState.lastBackupTimestamp > 0L) {
                    val dateStr = remember(uiState.lastBackupTimestamp) {
                        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
                            .format(Date(uiState.lastBackupTimestamp))
                    }
                    Text(
                        text     = "גיבוי אחרון: $dateStr",
                        color    = TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                // כפתורי גיבוי ידני
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick  = { showExportDisclosure = true },
                        enabled  = !backupState.isBackingUp,
                        modifier = Modifier.weight(1f),
                        colors   = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryGreenLight),
                        border   = BorderStroke(1.dp, Brush.linearGradient(BrandGradient))
                    ) {
                        if (backupState.isBackingUp) {
                            CircularProgressIndicator(
                                modifier    = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color       = PrimaryGreenLight
                            )
                        } else {
                            Icon(Icons.Default.FileUpload, contentDescription = null,
                                modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("ייצא לקובץ", fontSize = 13.sp)
                    }

                    OutlinedButton(
                        onClick  = {
                            // חלק ממנהלי הקבצים מסמנים .json כ-octet-stream / text
                            restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                        },
                        enabled  = !backupState.isBackingUp,
                        modifier = Modifier.weight(1f),
                        colors   = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary),
                        border   = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                    ) {
                        Icon(Icons.Default.FileDownload, contentDescription = null,
                            modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("שחזר מקובץ", fontSize = 13.sp)
                    }
                }
            }

            // ─── סקשן הרשאות SMS — מעקב נפרד לסריקה ולקליטה בזמן-אמת ───
            SettingsSection(title = "הרשאות SMS", icon = Icons.Default.Sms) {
                PermissionStatusRow(
                    label   = "סריקת הודעות קיימות",
                    granted = systemStatus.smsReadGranted
                )
                PermissionStatusRow(
                    label   = "קליטת הודעות חדשות בזמן אמת",
                    granted = systemStatus.smsReceiveGranted
                )
                if (!systemStatus.smsReadGranted || !systemStatus.smsReceiveGranted) {
                    Text(
                        text     = "אם הבקשה לא מופיעה — ההרשאה נחסמה. יש לאפשר אותה בהגדרות האפליקציה " +
                            "(בהתקנה מחוץ לחנות ב-Android 13+ ייתכן שצריך קודם לאשר «הגדרות מוגבלות»).",
                        color    = TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        OutlinedButton(onClick = {
                            smsPermissionLauncher.launch(
                                arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)
                            )
                        }) { Text("בקש הרשאות", fontSize = 13.sp) }
                        TextButton(onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                    .setData(Uri.fromParts("package", context.packageName, null))
                            )
                        }) { Text("הגדרות האפליקציה", fontSize = 13.sp) }
                    }
                }
            }

            // ─── סקשן מילות מפתח ───
            SettingsSection(title = "מילות מפתח", icon = Icons.Default.Tune) {
                SettingsActionRow(
                    label    = "ניהול מילות מפתח",
                    subtitle = "הוספה/הסרה של מילים לזיהוי קופונים",
                    onClick  = onNavigateToKeywords
                )
            }

            // ─── סקשן סטטיסטיקות ───
            SettingsSection(title = "סטטיסטיקות", icon = Icons.Default.BarChart) {
                SettingsActionRow(
                    label    = "צפייה בסטטיסטיקות",
                    subtitle = "חיסכון, קופונים שפגו, בתי עסק פופולריים",
                    onClick  = onNavigateToStats
                )
            }

            // ─── סקשן WhatsApp ───
            SettingsSection(title = "WhatsApp", icon = Icons.AutoMirrored.Filled.Chat) {
                SettingsToggleRow(
                    label    = "קריאת קופונים מ-WhatsApp",
                    subtitle = "יזהה קופונים בהתראות WhatsApp ו-WhatsApp Business אוטומטית",
                    checked  = uiState.whatsappEnabled,
                    onToggle = { enabled ->
                        viewModel.setWhatsappEnabled(enabled)
                        if (enabled && !systemStatus.accessibilityServiceEnabled) {
                            context.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                )
                // מצב אפקטיבי: המתג דלוק אבל שירות הנגישות כבוי → שום קופון לא ייקלט
                if (uiState.whatsappEnabled && !systemStatus.accessibilityServiceEnabled) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = SecondaryAmber,
                            modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "שירות הנגישות של Qponix כבוי — קופונים מ-WhatsApp לא ייקלטו",
                            color = SecondaryAmber, fontSize = 12.sp, modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }) { Text("הפעל", fontSize = 12.sp) }
                    }
                }
                if (uiState.whatsappEnabled && !systemStatus.accessibilityServiceEnabled) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    Column(modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)) {
                        Text(
                            text  = "כיצד להפעיל:",
                            color = PrimaryGreenLight,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        listOf(
                            "1. בחר «שירותי נגישות» (Accessibility services)",
                            "2. חפש «Qponix» ברשימה",
                            "3. הפעל את השירות ואשר «אישור»",
                            "4. חזור לאפליקציה — כל קופון שיגיע ב-WhatsApp יזוהה אוטומטית"
                        ).forEach { step ->
                            Row(modifier = Modifier.padding(vertical = 2.dp)) {
                                Text(step, color = TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

// ─── רכיבי עזר ───

/** שורת מצב התראות אפקטיבי — מוצגת רק כשהמתג דלוק אבל המערכת חוסמת */
@Composable
private fun NotificationStatusNotice(status: NotificationStatus, channelId: String) {
    if (status == NotificationStatus.ENABLED) return
    val context = LocalContext.current
    val text = when (status) {
        NotificationStatus.PERMISSION_REQUIRED -> "חסום: לא ניתנה הרשאה להצגת התראות"
        NotificationStatus.APP_DISABLED        -> "חסום: ההתראות של Qponix כבויות בהגדרות המכשיר"
        NotificationStatus.CHANNEL_DISABLED    -> "חסום: סוג ההתראה הזה כבוי בהגדרות המכשיר"
        NotificationStatus.ENABLED             -> return
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
    ) {
        Icon(Icons.Default.Warning, contentDescription = null, tint = SecondaryAmber,
            modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = SecondaryAmber, fontSize = 12.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = {
            val intent = if (status == NotificationStatus.CHANNEL_DISABLED) {
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
            } else {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            context.startActivity(intent)
        }) { Text("פתח הגדרות", fontSize = 12.sp) }
    }
}

@Composable
private fun PermissionStatusRow(label: String, granted: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Icon(
            if (granted) Icons.Default.CheckCircle else Icons.Default.Block,
            contentDescription = null,
            tint     = if (granted) PrimaryGreen else SecondaryAmber,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(label, color = TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(
            if (granted) "מאושר" else "לא מאושר",
            color    = if (granted) PrimaryGreenLight else SecondaryAmber,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun SettingsSection(
    title   : String,
    icon    : ImageVector,
    content : @Composable ColumnScope.() -> Unit
) {
    Card(
        shape  = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                Icon(icon, contentDescription = null,
                    tint = PrimaryGreenLight, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text       = title,
                    color      = PrimaryGreenLight,
                    fontWeight = FontWeight.SemiBold,
                    fontSize   = 13.sp,
                    letterSpacing = 0.5.sp
                )
            }
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    label   : String,
    subtitle: String,
    checked : Boolean,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier             = Modifier.fillMaxWidth(),
        horizontalArrangement= Arrangement.SpaceBetween,
        verticalAlignment    = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = TextSecondary, fontSize = 12.sp)
        }
        Switch(
            checked         = checked,
            onCheckedChange = onToggle,
            colors          = SwitchDefaults.colors(
                checkedThumbColor      = Color.White,
                checkedTrackColor      = PrimaryGreen,
                uncheckedTrackColor    = SurfaceLight
            )
        )
    }
}

@Composable
private fun SettingsActionRow(
    label   : String,
    subtitle: String,
    onClick : () -> Unit
) {
    Row(
        modifier             = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement= Arrangement.SpaceBetween,
        verticalAlignment    = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = TextSecondary, fontSize = 12.sp)
        }
        IconButton(onClick = onClick) {
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = "כניסה",
                tint = TextSecondary
            )
        }
    }
}

/**
 * דיאלוג גילוי תוכן — מוצג לפני בחירת יעד הייצוא (סקירה הנדסית, שלב 2).
 * מסביר מה ייכלל בקובץ ומאפשר להשמיט את טקסט ההודעות המקוריות.
 */
@Composable
private fun ExportDisclosureDialog(
    includeRawSms: Boolean,
    onIncludeRawSmsChange: (Boolean) -> Unit,
    onContinue: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("מה נשמר בקובץ הגיבוי?", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "• כל הקופונים — כולל קודי המימוש, יתרות ותאריכים (גם ממתינים ומחוקים)\n" +
                        "• היסטוריית השימוש\n" +
                        "• לא נכללות: הגדרות האפליקציה",
                    fontSize = 13.sp
                )
                Text(
                    "הקובץ אינו מוצפן. כל מי שיקבל אותו יוכל לראות את קודי הקופונים — " +
                        "שמור אותו במקום בטוח.",
                    fontSize = 12.sp,
                    color    = SecondaryAmber
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includeRawSms, onCheckedChange = onIncludeRawSmsChange)
                    Column {
                        Text("כלול את טקסט ההודעות המקוריות", fontSize = 13.sp)
                        Text(
                            "נדרש לסריקה מחדש של תאריכים אחרי שחזור",
                            fontSize = 11.sp,
                            color    = TextSecondary
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onContinue,
                colors  = ButtonDefaults.buttonColors(containerColor = PrimaryGreen)
            ) { Text("בחר מיקום לשמירה") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("ביטול") }
        }
    )
}
