package com.cupons.sms.ui.screens.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.cupons.sms.util.appStringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cupons.sms.R
import com.cupons.sms.data.sms.DateOrder
import com.cupons.sms.domain.model.Coupon
import com.cupons.sms.domain.model.CouponState
import com.cupons.sms.domain.model.ExpiryEdit
import com.cupons.sms.domain.model.Money
import com.cupons.sms.domain.model.UsageLog
import com.cupons.sms.ui.components.DateInputField
import com.cupons.sms.ui.components.ContentDirection
import com.cupons.sms.ui.components.displayName
import com.cupons.sms.ui.components.displaySender
import com.cupons.sms.ui.components.displayUsageNote
import com.cupons.sms.ui.components.millisToDateString
import com.cupons.sms.util.InputParsing
import com.cupons.sms.util.SafeUrl
import com.cupons.sms.util.LocalGrammaticalGender
import com.cupons.sms.util.UiText
import com.cupons.sms.util.asString
import com.cupons.sms.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * DetailScreen — מסך פרטי קופון עם ניווט Swipe.
 *
 * מאפשר החלקה ימינה/שמאלה למעבר בין קופונים ברשימה הנוכחית
 * ללא צורך בחזרה למסך הרשימה.
 *
 * @param couponIds    רשימת מזהי הקופונים בטאב הנוכחי (לניווט swipe)
 * @param initialIndex האינדקס הראשוני בתוך [couponIds]
 * @param onNavigateBack פעולה לחזרה למסך הרשימה
 */
@Composable
fun DetailScreen(
    couponIds: List<Long>,
    initialIndex: Int,
    onNavigateBack: () -> Unit
) {
    val pagerState = rememberPagerState(
        initialPage = initialIndex,
        pageCount   = { couponIds.size }
    )

    HorizontalPager(
        state                  = pagerState,
        modifier               = Modifier.fillMaxSize(),
        beyondViewportPageCount = 1   // טעינה מוקדמת של עמוד אחד משני הצדדים
    ) { page ->
        val couponId = couponIds[page]

        // כל עמוד מקבל ViewModel משלו באמצעות AssistedInject + key ייחודי
        val viewModel = hiltViewModel<DetailViewModel, DetailViewModel.Factory>(
            key             = "detail_$couponId",
            creationCallback = { factory -> factory.create(couponId) }
        )

        CouponDetailPage(
            viewModel      = viewModel,
            pageIndex      = page,
            totalPages     = couponIds.size,
            onNavigateBack = onNavigateBack
        )
    }
}

/**
 * CouponDetailPage — תוכן עמוד בודד ב-HorizontalPager.
 *
 * כולל את כל תוכן מסך הפרטים: כרטיס ראשי, כפתורי פעולה,
 * SMS מקורי, והיסטוריית שימושים.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CouponDetailPage(
    viewModel: DetailViewModel,
    pageIndex: Int,
    totalPages: Int,
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val gender  = LocalGrammaticalGender.current
    val clipboardManager = LocalClipboardManager.current

    // ניווט חזרה אחרי מחיקה/מימוש
    LaunchedEffect(uiState.isDeleted, uiState.isMarkedUsed) {
        if (uiState.isDeleted || uiState.isMarkedUsed) onNavigateBack()
    }

    val snackbarHost = remember { SnackbarHostState() }
    LaunchedEffect(uiState.successMessage) {
        uiState.successMessage?.let {
            snackbarHost.showSnackbar(it.resolve(context, gender))
            viewModel.dismissMessage()
        }
    }

    // Dialog: עדכון יתרה
    var showBalanceDialog by remember { mutableStateOf(false) }
    // Dialog: אישור מימוש
    var showUsedDialog by remember { mutableStateOf(false) }

    // הדיאלוג נסגר רק אחרי שמירה שהצליחה (בכישלון — נשאר פתוח עם הערכים שהוזנו)
    LaunchedEffect(uiState.editCompletedCount) {
        if (uiState.editCompletedCount > 0) showBalanceDialog = false
    }

    val editableCoupon = uiState.coupon?.takeIf { it.canEdit }
    if (showBalanceDialog && editableCoupon != null) {
        UpdateBalanceDialog(
            coupon    = editableCoupon,
            isSaving  = uiState.isSaving,
            saveError = uiState.editError,
            onConfirm = { newBalance, note, expiry ->
                viewModel.updateDetailsAndBalance(newBalance, note, expiry)
            },
            onDismiss = {
                viewModel.clearEditError()
                showBalanceDialog = false
            }
        )
    }

    if (showUsedDialog) {
        AlertDialog(
            onDismissRequest = { showUsedDialog = false },
            title = { Text(appStringResource(R.string.detail_mark_used_title)) },
            text = { Text(appStringResource(R.string.detail_mark_used_text)) },
            confirmButton = {
                Button(
                    onClick = { viewModel.markAsUsed(); showUsedDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen)
                ) { Text(appStringResource(R.string.detail_mark_used_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showUsedDialog = false }) { Text(appStringResource(R.string.action_cancel)) }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHost) },
        topBar = {
            Box(
                modifier = Modifier.background(
                    Brush.horizontalGradient(BrandGradient)
                )
            ) {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = uiState.coupon?.displayName()
                                    ?: appStringResource(R.string.detail_title),
                                style      = LocalTextStyle.current.merge(ContentDirection),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize   = 18.sp,
                                color      = Color.White
                            )
                            // כשיש מספר קופונים — מציג מיקום + רמז להחלקה
                            if (totalPages > 1) {
                                Text(
                                    text  = appStringResource(R.string.detail_pager_position, pageIndex + 1, totalPages),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.70f)
                                )
                            } else {
                                Text(
                                    text  = appStringResource(R.string.detail_title),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.75f)
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = appStringResource(R.string.action_back),
                                tint = Color.White
                            )
                        }
                    },
                    actions = {
                        if (uiState.coupon?.canDelete == true) {
                            IconButton(onClick = { viewModel.deleteCoupon() }) {
                                Icon(Icons.Default.Delete, contentDescription = appStringResource(R.string.action_delete), tint = Color.White)
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent
                    )
                )
            }
        },
        containerColor = BgDeep
    ) { padding ->
        if (uiState.notFound) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text      = appStringResource(R.string.detail_not_found),
                    color     = TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
            return@Scaffold
        }

        if (uiState.isLoading || uiState.coupon == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = PrimaryGreen)
            }
            return@Scaffold
        }

        val coupon = uiState.coupon!!

        LazyColumn(
            modifier       = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {

            // ─── כרטיס ראשי ───
            item { MainInfoCard(coupon, clipboardManager, context) }

            // ─── תאריך דו-משמעי: הצעה לקרוא אותו בסדר השני (I5) ───
            uiState.expirySuggestion?.let { suggestion ->
                item {
                    ExpirySuggestionCard(
                        suggestion = suggestion,
                        enabled    = !uiState.isSaving,
                        onApply    = viewModel::applyExpirySuggestion
                    )
                }
            }

            // ─── כפתורי פעולה ───
            item {
                ActionButtons(
                    coupon        = coupon,
                    onUpdateBalance = { showBalanceDialog = true },
                    onMarkUsed    = { showUsedDialog = true },
                    onRestore     = { viewModel.restoreCoupon() },
                    onOpenUrl     = { url ->
                        // אימות + טיפול בהיעדר אפליקציה מתאימה בגבול הפתיחה (שלב 5)
                        if (!SafeUrl.open(context, url)) {
                            android.widget.Toast.makeText(
                                context, context.getString(R.string.detail_cannot_open_link), android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )
            }

            // ─── גוף ה-SMS המקורי ───
            if (coupon.rawSmsBody != null) {
                item { OriginalSmsSection(coupon.rawSmsBody) }
            }

            // ─── היסטוריית שימושים ───
            if (uiState.usageLog.isNotEmpty()) {
                item {
                    Text(
                        text       = appStringResource(R.string.detail_usage_history),
                        fontWeight = FontWeight.Bold,
                        modifier   = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                items(uiState.usageLog) { log ->
                    UsageLogItem(log, coupon.currency)
                }
            }
        }
    }
}

@Composable
private fun MainInfoCard(
    coupon: Coupon,
    clipboardManager: androidx.compose.ui.platform.ClipboardManager,
    context: android.content.Context
) {
    val accentColor = if (coupon.isExpired) ErrorRed else PrimaryGreen
    val cardShape   = RoundedCornerShape(24.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .clip(cardShape)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(accentColor.copy(alpha = 0.5f), accentColor.copy(alpha = 0.05f))
                ),
                shape = cardShape
            )
            .background(CardBackground)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {

            // ─── קוד הקופון — Hero ───
            Text(text = appStringResource(R.string.detail_coupon_code), style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            Spacer(Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CodeBoxBg)
                    .border(1.dp, PrimaryGreen.copy(alpha = 0.2f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    Text(
                        text  = coupon.couponCode,
                        style = TextStyle(
                            brush         = Brush.horizontalGradient(BrandGradient),
                            fontWeight    = FontWeight.ExtraBold,
                            fontSize      = 22.sp,
                            letterSpacing = 3.sp
                        )
                    )
                    IconButton(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(coupon.couponCode))
                            android.widget.Toast.makeText(context, context.getString(R.string.coupon_code_copied), android.widget.Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = appStringResource(R.string.action_copy), tint = PrimaryGreen)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.07f))
            Spacer(Modifier.height(16.dp))

            // ─── סכום ויתרה ───
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                if (coupon.originalAmount != null) {
                    InfoChip(label = appStringResource(R.string.detail_original_amount), value = coupon.formatAmount(coupon.originalAmount))
                }
                if (coupon.remainingBalance != null) {
                    InfoChip(label = appStringResource(R.string.detail_balance), value = coupon.formatAmount(coupon.remainingBalance), isHighlighted = true)
                }
            }

            Spacer(Modifier.height(12.dp))

            // ─── פרטים ───
            InfoRow(icon = Icons.Default.Person,    label = appStringResource(R.string.detail_sender),  value = displaySender(coupon.sender))

            val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ROOT)
            InfoRow(icon = Icons.Default.DateRange, label = appStringResource(R.string.detail_received), value = sdf.format(Date(coupon.receivedAt)))

            if (coupon.expiresAt != null) {
                InfoRow(
                    icon       = Icons.Default.Timer,
                    label      = appStringResource(R.string.detail_valid_until),
                    value      = sdf.format(Date(coupon.expiresAt)),
                    valueColor = if (coupon.isExpired) ErrorRed else TextPrimary
                )
            } else if (coupon.isExpired) {
                // אין תאריך תפוגה — פג לפי כלל השנה מהקבלה (ExpiryRules)
                InfoRow(
                    icon       = Icons.Default.Timer,
                    label      = appStringResource(R.string.detail_validity),
                    value      = appStringResource(R.string.detail_expired_one_year),
                    valueColor = ErrorRed
                )
            }

            if (!coupon.notes.isNullOrBlank()) {
                InfoRow(icon = Icons.AutoMirrored.Filled.Notes, label = appStringResource(R.string.detail_notes), value = coupon.notes)
            }
        }
    }
}

@Composable
private fun InfoChip(label: String, value: String, isHighlighted: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Surface(
            shape  = RoundedCornerShape(20.dp),
            color  = if (isHighlighted) BalanceChipBg else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        ) {
            Text(
                text       = value,
                fontWeight = FontWeight.Bold,
                color      = if (isHighlighted) PrimaryGreen else TextPrimary,
                modifier   = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun InfoRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = TextPrimary
) {
    Row(
        modifier          = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text = "$label: ", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
        Text(text = value, color = valueColor, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium.merge(ContentDirection))
    }
}

@Composable
private fun ActionButtons(
    coupon: Coupon,
    onUpdateBalance: () -> Unit,
    onMarkUsed: () -> Unit,
    onRestore: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    // ─── מדיניות מצבים: ממומש / נמחק — קריאה בלבד ───
    when (coupon.state) {
        CouponState.USED -> ReadOnlyBanner(appStringResource(R.string.detail_banner_used))
        CouponState.DELETED -> {
            ReadOnlyBanner(appStringResource(R.string.detail_banner_deleted))
            Button(
                onClick  = onRestore,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .height(48.dp),
                shape  = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen)
            ) {
                Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                Spacer(Modifier.width(4.dp))
                Text(appStringResource(R.string.detail_restore_coupon), color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
        else -> Unit
    }

    if (coupon.canEdit || coupon.canMarkUsed) Row(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ─── עדכון יתרה ───
        if (coupon.canEdit) OutlinedButton(
            onClick  = onUpdateBalance,
            modifier = Modifier.weight(1f).height(48.dp),
            shape    = RoundedCornerShape(14.dp),
            border   = androidx.compose.foundation.BorderStroke(
                1.dp, PrimaryGreen.copy(alpha = 0.5f)
            )
        ) {
            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = PrimaryGreen)
            Spacer(Modifier.width(4.dp))
            Text(appStringResource(R.string.detail_update_balance), color = PrimaryGreen, fontWeight = FontWeight.SemiBold)
        }

        // ─── מימוש — gradient button ───
        if (coupon.canMarkUsed) Box(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.horizontalGradient(BrandGradient))
                .then(Modifier.padding(0.dp)),
            contentAlignment = Alignment.Center
        ) {
            Button(
                onClick  = onMarkUsed,
                modifier = Modifier.fillMaxSize(),
                shape    = RoundedCornerShape(14.dp),
                colors   = ButtonDefaults.buttonColors(containerColor = Color.Transparent)
            ) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                Spacer(Modifier.width(4.dp))
                Text(appStringResource(R.string.detail_mark_used_confirm), color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }

    // ─── פתיחת אתר — רק לכתובת http/https תקינה ───
    if (SafeUrl.normalize(coupon.websiteUrl) != null) {
        OutlinedButton(
            onClick  = { onOpenUrl(coupon.websiteUrl!!) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .height(48.dp),
            shape  = RoundedCornerShape(14.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, PrimaryGreen.copy(alpha = 0.4f))
        ) {
            Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp), tint = PrimaryGreen)
            Spacer(Modifier.width(4.dp))
            Text(appStringResource(R.string.detail_open_redeem_site), color = PrimaryGreen, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ReadOnlyBanner(text: String) {
    Surface(
        shape    = RoundedCornerShape(14.dp),
        color    = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(
            modifier          = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(text, color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/**
 * "התאריך בהודעה יכול להיקרא גם כ-6 במאי 2027" + כפתור. בחירה מעדכנת את התוקף וזוכרת את
 * סדר התאריכים של השולח, כך שהודעות הבאות ממנו יפוענחו נכון מראש.
 */
@Composable
private fun ExpirySuggestionCard(suggestion: ExpirySuggestion, enabled: Boolean, onApply: () -> Unit) {
    // החודש במילים ("6 במאי 2027" / "May 6, 2027") — כדי שלא יתבלבל עם התאריך המספרי שמעליו
    val locale = LocalConfiguration.current.locales[0]
    val date = remember(suggestion.alternative, locale) {
        java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, locale).format(Date(suggestion.alternative))
    }
    Surface(
        shape    = RoundedCornerShape(14.dp),
        color    = SecondaryAmber.copy(alpha = 0.12f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Info, contentDescription = null, tint = SecondaryAmber, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    appStringResource(
                        if (suggestion.order == DateOrder.MDY) R.string.detail_expiry_maybe_mdy
                        else R.string.detail_expiry_maybe_dmy,
                        date
                    ),
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            TextButton(onClick = onApply, enabled = enabled, modifier = Modifier.align(Alignment.End)) {
                Text(appStringResource(R.string.detail_expiry_use_alternative), color = SecondaryAmber, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun OriginalSmsSection(body: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
            .background(CardBackground)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(PrimaryGreen)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text       = appStringResource(R.string.detail_original_sms),
                    fontWeight = FontWeight.SemiBold,
                    color      = PrimaryGreenLight,
                    fontSize   = 13.sp
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(text = body, style = MaterialTheme.typography.bodyMedium.merge(ContentDirection), color = TextSecondary)
        }
    }
}

@Composable
private fun UsageLogItem(log: UsageLog, currency: String) {
    val sdf = SimpleDateFormat("dd/MM/yy HH:mm", Locale.ROOT)
    // רשומה עם amountUsed = 0 היא "תיקון יתרה" (הגדלה/תיקון — לא נספרת כחיסכון)
    val isCorrection = log.amountUsed == 0.0
    ListItem(
        headlineContent   = {
            Text(
                text       = if (isCorrection) appStringResource(R.string.detail_log_correction)
                             else appStringResource(R.string.detail_log_used, "$currency${Money.format(log.amountUsed)}"),
                fontWeight = FontWeight.SemiBold,
                color      = TextPrimary
            )
        },
        supportingContent = {
            Column {
                Text(
                    text  = appStringResource(
                        R.string.detail_log_balance_after,
                        "$currency${Money.format(log.balanceAfter)}",
                        sdf.format(Date(log.usedAt))
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                if (!log.note.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(PrimaryGreenLight.copy(alpha = 0.7f))
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text  = displayUsageNote(log.note),
                            style = MaterialTheme.typography.bodySmall.merge(ContentDirection),
                            color = PrimaryGreenLight
                        )
                    }
                }
            }
        },
        leadingContent = {
            Icon(
                if (isCorrection) Icons.Default.Tune else Icons.Default.ShoppingCart,
                contentDescription = null,
                tint = SecondaryAmber
            )
        },
        colors = ListItemDefaults.colors(containerColor = CardBackground)
    )
}

/**
 * Dialog לעדכון יתרה + תאריך תפוגה.
 *
 * אימות לפי שדה: סכום לא תקין / תאריך לא תקין מציגים שגיאה בשדה עצמו.
 * שדה תוקף ריק = הסרת התוקף (אם היה), תאריך זהה = ללא שינוי.
 * שדה יתרה ריק מותר רק כשלקופון אין יתרה ידועה (= ללא שינוי).
 *
 * @param onConfirm (newBalance או null = ללא שינוי, note, expiry edit)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpdateBalanceDialog(
    coupon: Coupon,
    isSaving: Boolean,
    saveError: UiText?,
    onConfirm: (Double?, String?, ExpiryEdit) -> Unit,
    onDismiss: () -> Unit
) {
    // ערכים התחלתיים לפי הקופון — שומר אגורות (99.95 ולא 99).
    // rememberSaveable — הערכים שהוזנו שורדים סיבוב מסך.
    var balanceText by rememberSaveable(coupon.id) {
        mutableStateOf(Money.toInput(coupon.remainingBalance ?: coupon.originalAmount))
    }
    var expiryText by rememberSaveable(coupon.id) {
        mutableStateOf(millisToDateString(coupon.expiresAt))
    }
    var note by rememberSaveable(coupon.id) { mutableStateOf("") }
    var balanceError by remember { mutableStateOf<Int?>(null) }
    var expiryError  by remember { mutableStateOf<Int?>(null) }
    val hadBalance = (coupon.remainingBalance ?: coupon.originalAmount) != null

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Text(
                text       = appStringResource(R.string.detail_edit_title),
                fontWeight = FontWeight.ExtraBold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {

                // ─── יתרה ───
                OutlinedTextField(
                    value           = balanceText,
                    onValueChange   = { balanceText = InputParsing.filterMoneyTyping(it); balanceError = null },
                    label           = { Text(appStringResource(R.string.detail_edit_new_balance, coupon.currency)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError         = balanceError != null,
                    supportingText  = { balanceError?.let { Text(appStringResource(it), color = ErrorRed) } },
                    modifier        = Modifier.fillMaxWidth(),
                    singleLine      = true,
                    enabled         = !isSaving,
                    leadingIcon     = {
                        Icon(Icons.Default.AttachMoney, contentDescription = null, tint = PrimaryGreen)
                    }
                )

                // ─── תאריך תפוגה עם תאריכון ───
                DateInputField(
                    value          = expiryText,
                    onValueChange  = { expiryText = it; expiryError = null },
                    label          = appStringResource(R.string.detail_edit_expiry),
                    modifier       = Modifier.fillMaxWidth(),
                    errorText      = expiryError?.let { appStringResource(it) }
                )

                // ─── הערה ───
                OutlinedTextField(
                    value         = note,
                    onValueChange = { note = it },
                    label         = { Text(appStringResource(R.string.detail_edit_note)) },
                    modifier      = Modifier.fillMaxWidth(),
                    maxLines      = 3,
                    enabled       = !isSaving,
                    leadingIcon   = {
                        Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = null, tint = PrimaryGreen)
                    }
                )

                // ─── שגיאת שמירה (הערכים נשמרים בשדות) ───
                if (saveError != null) {
                    Text(saveError.asString(), color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                onClick = click@{
                    val balanceInput = InputParsing.parseMoney(balanceText)
                    val newBalance: Double? = when (balanceInput) {
                        is InputParsing.MoneyInput.Valid -> balanceInput.value
                        InputParsing.MoneyInput.Empty ->
                            if (hadBalance) { balanceError = R.string.detail_edit_balance_required; return@click } else null
                        InputParsing.MoneyInput.Invalid -> {
                            balanceError = R.string.error_invalid_amount; return@click
                        }
                    }
                    val expiry = when (val e = InputParsing.parseExpiryEdit(expiryText, coupon.expiresAt)) {
                        is InputParsing.ExpiryInput.Valid -> e.edit
                        InputParsing.ExpiryInput.Invalid -> {
                            expiryError = R.string.error_invalid_date; return@click
                        }
                    }
                    onConfirm(newBalance, note.ifBlank { null }, expiry)
                },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Text(appStringResource(R.string.action_save), color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) { Text(appStringResource(R.string.action_cancel), color = TextSecondary) }
        }
    )
}
