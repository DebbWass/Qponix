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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import com.cupons.sms.util.appPluralStringResource
import com.cupons.sms.util.LocalGrammaticalGender
import com.cupons.sms.util.appStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cupons.sms.R
import com.cupons.sms.util.NotificationHelper
import com.cupons.sms.util.NotificationStatus
import com.cupons.sms.ui.theme.*
import com.cupons.sms.data.sms.DateOrder
import com.cupons.sms.util.AppLanguageOption
import com.cupons.sms.util.ExportManager
import com.cupons.sms.util.GrammaticalGender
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
    val selectedGender by viewModel.grammaticalGender.collectAsStateWithLifecycle()
    val selectedLanguage by viewModel.language.collectAsStateWithLifecycle()
    val englishDateOrder by viewModel.englishDateOrder.collectAsStateWithLifecycle()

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
    val gender      = LocalGrammaticalGender.current
    val snackbarHost= remember { SnackbarHostState() }

    LaunchedEffect(backupState.backupMessage) {
        backupState.backupMessage?.let {
            snackbarHost.showSnackbar(it.resolve(context, gender))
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
                            contentDescription = appStringResource(R.string.action_back),
                            tint = Color.White
                        )
                    }
                    Text(
                        text       = appStringResource(R.string.settings_title),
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

            // ─── סקשן תצוגה: שפה + לשון הפנייה (הפנייה רק בממשק העברי) ───
            SettingsSection(title = appStringResource(R.string.settings_section_display), icon = Icons.Default.Language) {
                LanguageSelector(selected = selectedLanguage, onSelect = viewModel::setLanguage)
                if (context.resources.getBoolean(R.bool.gender_selectable)) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 8.dp))
                    GenderSelector(selected = selectedGender, onSelect = viewModel::setGrammaticalGender)
                }
            }

            // ─── סקשן התראות ───
            SettingsSection(title = appStringResource(R.string.settings_section_notifications), icon = Icons.Default.Notifications) {

                // ─── התראות קופון חדש / ממתין (SMS + WhatsApp) ───
                SettingsToggleRow(
                    label   = appStringResource(R.string.settings_new_coupon_notifications),
                    subtitle= appStringResource(R.string.settings_new_coupon_notifications_sub),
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
                    label   = appStringResource(R.string.settings_expiry_reminders),
                    subtitle= appStringResource(R.string.settings_expiry_reminders_sub),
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
                                text  = appStringResource(R.string.settings_days_before),
                                color = TextPrimary,
                                fontSize = 14.sp
                            )
                            Text(
                                text  = appPluralStringResource(
                                    R.plurals.days_count,
                                    uiState.notificationDaysBefore,
                                    uiState.notificationDaysBefore
                                ),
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
                        text     = appStringResource(R.string.settings_rescan_title),
                        color    = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text     = appStringResource(R.string.settings_rescan_sub),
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
                        Text(appStringResource(R.string.settings_rescan_button), fontSize = 13.sp)
                    }
                }
            }

            // ─── סקשן גיבוי ───
            SettingsSection(title = appStringResource(R.string.settings_section_backup), icon = Icons.Default.Backup) {

                // תיאור מדויק של היכולת הקיימת — גיבוי ידני לקובץ בלבד, ללא ענן
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    Text(
                        text     = appStringResource(R.string.settings_backup_manual),
                        color    = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text     = appStringResource(R.string.settings_backup_description),
                        color    = TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                if (uiState.lastBackupTimestamp > 0L) {
                    val dateStr = remember(uiState.lastBackupTimestamp) {
                        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ROOT)
                            .format(Date(uiState.lastBackupTimestamp))
                    }
                    Text(
                        text     = appStringResource(R.string.settings_last_backup, dateStr),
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
                        Text(appStringResource(R.string.settings_export_button), fontSize = 13.sp)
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
                        Text(appStringResource(R.string.settings_restore_button), fontSize = 13.sp)
                    }
                }
            }

            // ─── סקשן הרשאות SMS — מעקב נפרד לסריקה ולקליטה בזמן-אמת ───
            SettingsSection(title = appStringResource(R.string.settings_section_sms), icon = Icons.Default.Sms) {
                PermissionStatusRow(
                    label   = appStringResource(R.string.settings_sms_read),
                    granted = systemStatus.smsReadGranted
                )
                PermissionStatusRow(
                    label   = appStringResource(R.string.settings_sms_receive),
                    granted = systemStatus.smsReceiveGranted
                )
                if (!systemStatus.smsReadGranted || !systemStatus.smsReceiveGranted) {
                    Text(
                        text     = appStringResource(R.string.settings_sms_blocked_hint),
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
                        }) { Text(appStringResource(R.string.settings_request_permissions), fontSize = 13.sp) }
                        TextButton(onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                    .setData(Uri.fromParts("package", context.packageName, null))
                            )
                        }) { Text(appStringResource(R.string.settings_app_settings), fontSize = 13.sp) }
                    }
                }
            }

            // ─── סקשן מילות מפתח ───
            SettingsSection(title = appStringResource(R.string.settings_section_keywords), icon = Icons.Default.Tune) {
                SettingsActionRow(
                    label    = appStringResource(R.string.settings_manage_keywords),
                    subtitle = appStringResource(R.string.settings_manage_keywords_sub),
                    onClick  = onNavigateToKeywords
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f), modifier = Modifier.padding(vertical = 8.dp))
                EnglishDateOrderSelector(selected = englishDateOrder, onSelect = viewModel::setEnglishDateOrder)
            }

            // ─── סקשן סטטיסטיקות ───
            SettingsSection(title = appStringResource(R.string.settings_section_statistics), icon = Icons.Default.BarChart) {
                SettingsActionRow(
                    label    = appStringResource(R.string.settings_view_statistics),
                    subtitle = appStringResource(R.string.settings_view_statistics_sub),
                    onClick  = onNavigateToStats
                )
            }

            // ─── סקשן WhatsApp ───
            SettingsSection(title = appStringResource(R.string.settings_section_whatsapp), icon = Icons.AutoMirrored.Filled.Chat) {
                SettingsToggleRow(
                    label    = appStringResource(R.string.settings_whatsapp_toggle),
                    subtitle = appStringResource(R.string.settings_whatsapp_toggle_sub),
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
                            appStringResource(R.string.settings_whatsapp_service_off),
                            color = SecondaryAmber, fontSize = 12.sp, modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }) { Text(appStringResource(R.string.settings_whatsapp_enable), fontSize = 12.sp) }
                    }
                }
                if (uiState.whatsappEnabled && !systemStatus.accessibilityServiceEnabled) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    Column(modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)) {
                        Text(
                            text  = appStringResource(R.string.settings_whatsapp_howto),
                            color = PrimaryGreenLight,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        listOf(
                            appStringResource(R.string.settings_whatsapp_step1),
                            appStringResource(R.string.settings_whatsapp_step2),
                            appStringResource(R.string.settings_whatsapp_step3),
                            appStringResource(R.string.settings_whatsapp_step4)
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

/** סדר ברירת מחדל לתאריך דו-משמעי בהודעות באנגלית (05/06 = 5 ביוני או 6 במאי) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EnglishDateOrderSelector(selected: DateOrder, onSelect: (DateOrder) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(appStringResource(R.string.settings_english_dates_title), color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text(appStringResource(R.string.settings_english_dates_sub), color = TextSecondary, fontSize = 12.sp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp)
        ) {
            listOf(
                DateOrder.DMY to R.string.settings_english_dates_dmy,
                DateOrder.MDY to R.string.settings_english_dates_mdy
            ).forEach { (order, label) ->
                FilterChip(
                    selected = selected == order,
                    onClick  = { onSelect(order) },
                    label    = { Text(appStringResource(label)) },
                    colors   = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PrimaryGreen,
                        selectedLabelColor     = Color.White,
                        labelColor             = TextSecondary
                    )
                )
            }
        }
    }
}

/** בחירת שפת הממשק: לפי הטלפון / עברית / English (שמות השפות תמיד בשפתן) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanguageSelector(selected: AppLanguageOption, onSelect: (AppLanguageOption) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(appStringResource(R.string.settings_language_title), color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text(appStringResource(R.string.settings_language_sub), color = TextSecondary, fontSize = 12.sp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp)
        ) {
            listOf(
                AppLanguageOption.SYSTEM  to R.string.settings_language_system,
                AppLanguageOption.HEBREW  to R.string.language_name_hebrew,
                AppLanguageOption.ENGLISH to R.string.language_name_english
            ).forEach { (option, label) ->
                FilterChip(
                    selected = selected == option,
                    onClick  = { onSelect(option) },
                    label    = { Text(appStringResource(label)) },
                    colors   = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PrimaryGreen,
                        selectedLabelColor     = Color.White,
                        labelColor             = TextSecondary
                    )
                )
            }
        }
    }
}

/** בחירת לשון הפנייה: זכר / נקבה / אחר (ניטרלי) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenderSelector(selected: GrammaticalGender, onSelect: (GrammaticalGender) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(appStringResource(R.string.settings_gender_title), color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text(appStringResource(R.string.settings_gender_sub), color = TextSecondary, fontSize = 12.sp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp)
        ) {
            listOf(
                GrammaticalGender.MALE   to R.string.settings_gender_male,
                GrammaticalGender.FEMALE to R.string.settings_gender_female,
                GrammaticalGender.OTHER  to R.string.settings_gender_other
            ).forEach { (gender, label) ->
                FilterChip(
                    selected = selected == gender,
                    onClick  = { onSelect(gender) },
                    label    = { Text(appStringResource(label)) },
                    colors   = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PrimaryGreen,
                        selectedLabelColor     = Color.White,
                        labelColor             = TextSecondary
                    )
                )
            }
        }
    }
}

/** שורת מצב התראות אפקטיבי — מוצגת רק כשהמתג דלוק אבל המערכת חוסמת */
@Composable
private fun NotificationStatusNotice(status: NotificationStatus, channelId: String) {
    if (status == NotificationStatus.ENABLED) return
    val context = LocalContext.current
    val text = when (status) {
        NotificationStatus.PERMISSION_REQUIRED -> appStringResource(R.string.settings_notif_blocked_permission)
        NotificationStatus.APP_DISABLED        -> appStringResource(R.string.settings_notif_blocked_app)
        NotificationStatus.CHANNEL_DISABLED    -> appStringResource(R.string.settings_notif_blocked_channel)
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
        }) { Text(appStringResource(R.string.action_open_settings), fontSize = 12.sp) }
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
            appStringResource(if (granted) R.string.settings_permission_granted else R.string.settings_permission_denied),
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
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = appStringResource(R.string.action_enter),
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
        title = { Text(appStringResource(R.string.settings_export_dialog_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    appStringResource(R.string.settings_export_dialog_contents),
                    fontSize = 13.sp
                )
                Text(
                    appStringResource(R.string.settings_export_dialog_warning),
                    fontSize = 12.sp,
                    color    = SecondaryAmber
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includeRawSms, onCheckedChange = onIncludeRawSmsChange)
                    Column {
                        Text(appStringResource(R.string.settings_export_include_raw), fontSize = 13.sp)
                        Text(
                            appStringResource(R.string.settings_export_include_raw_sub),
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
            ) { Text(appStringResource(R.string.settings_export_choose_location)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(appStringResource(R.string.action_cancel)) }
        }
    )
}
