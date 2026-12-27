package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.core.graphics.withRotation
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.billing.GatewayMode
import com.example.billing.GatewayProvider
import com.example.billing.PaymentMethodOption
import com.example.billing.PaymentOrderRecord
import com.example.billing.PricingConfig
import com.example.billing.ReportPackageTier
import com.example.billing.SavedReportRecord
import com.example.billing.TestCheckoutOutcome
import com.example.engine.FormatUtils
import com.example.loyalty.LoyaltyPricingQuote
import com.example.loyalty.MembershipStatus
import com.example.ui.theme.LedgerNumberStyle
import com.example.viewmodel.CheckoutPhase
import com.example.viewmodel.LoanReportUiState
import com.example.viewmodel.CheckoutSessionState

/**
 * Repeating diagonal watermark drawn transparently over Report & CMA preview screens
 * whenever the active report is not yet unlocked for that view.
 */
@Composable
fun PreviewWatermarkOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    if (!visible) return
    val paint = remember {
        android.graphics.Paint().apply {
            color = android.graphics.Color.argb(42, 185, 28, 28) // Crisp crimson ledger preview watermark
            textSize = 36f
            isAntiAlias = true
            typeface = android.graphics.Typeface.create(
                android.graphics.Typeface.DEFAULT,
                android.graphics.Typeface.BOLD
            )
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        val text = "PREVIEW – PAYMENT REQUIRED"
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            nc.withRotation(-30f, size.width / 2f, size.height / 2f) {
                val stepY = 280f
                val stepX = 620f
                var y = -size.height * 0.35f
                while (y < size.height * 1.45f) {
                    var x = -size.width * 0.35f
                    while (x < size.width * 1.45f) {
                        drawText(text, x, y, paint)
                        x += stepX
                    }
                    y += stepY
                }
            }
        }
    }
}

/**
 * Prominent banner shown on unpaid preview screens with the exact required
 * "PREVIEW – PAYMENT REQUIRED" indicator and "Pay & Download Report" button.
 */
@Composable
fun PayAndDownloadBanner(
    activeReport: SavedReportRecord?,
    pricing: PricingConfig,
    onPayClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onPreviewPdfClick: (() -> Unit)? = null,
    previewButtonLabel: String = "Watch Watermarked PDF (View Only)",
    showDownloadButton: Boolean = true,
    modifier: Modifier = Modifier
) {
    val isFreeMode = LoanReportUiState.FREE_FOR_ALL_MODE
    val isPaid = isFreeMode || activeReport?.paidUnlocked == true
    val tier = if (isFreeMode) ReportPackageTier.WITH_CMA_EXCEL else (activeReport?.tierEnum ?: ReportPackageTier.NONE)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isPaid) Color(0xFFE6F4EA) else Color(0xFFFFF4E5),
        border = BorderStroke(
            width = 1.dp,
            color = if (isPaid) Color(0xFF1E7E34) else Color(0xFFD97706)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isPaid) Icons.Default.LockOpen else Icons.Default.Lock,
                    contentDescription = null,
                    tint = if (isPaid) Color(0xFF1E7E34) else Color(0xFFB45309),
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isFreeMode -> "FREE ACCESS ENABLED • All Reports Unlocked"
                            isPaid -> "PAID & UNLOCKED • ${tier.displayName}"
                            else -> "PREVIEW – PAYMENT REQUIRED"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (isPaid) Color(0xFF14532D) else Color(0xFF9A3412)
                    )
                    Text(
                        text = when {
                            isFreeMode -> "Download clean PDFs, CMA 1–6 Analytics, Excel workbooks & CSV schedules for free."
                            isPaid -> "Download or revise this report anytime without paying again."
                            else -> "Watch full watermarked PDF before paying • Screenshots & downloads locked until min. ${FormatUtils.formatInr(pricing.priceForPackage(ReportPackageTier.BASIC), false)} payment"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isFreeMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onPreviewPdfClick != null) {
                        OutlinedButton(
                            onClick = onPreviewPdfClick,
                            border = BorderStroke(1.dp, Color(0xFF1E7E34)),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("banner_preview_watermarked_pdf_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Visibility,
                                contentDescription = null,
                                tint = Color(0xFF1E7E34),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Preview PDF",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color(0xFF14532D)
                            )
                        }
                    }
                    if (showDownloadButton) {
                        Button(
                            onClick = onDownloadClick,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF1E7E34),
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("banner_go_to_downloads_button")
                        ) {
                            Text("Download Files", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            } else {
                if (!isPaid && onPreviewPdfClick != null) {
                    OutlinedButton(
                        onClick = onPreviewPdfClick,
                        border = BorderStroke(1.dp, Color(0xFFD97706)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("banner_preview_watermarked_pdf_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Visibility,
                            contentDescription = null,
                            tint = Color(0xFFB45309),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = previewButtonLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = Color(0xFF9A3412)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!isPaid || tier != ReportPackageTier.WITH_CMA_EXCEL) {
                        Button(
                            onClick = onPayClick,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pay_and_download_report_button")
                        ) {
                            Icon(Icons.Default.Payment, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isPaid) "Upgrade Package" else "Pay & Download Report",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                    if (isPaid && showDownloadButton) {
                        OutlinedButton(
                            onClick = onDownloadClick,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("banner_go_to_downloads_button")
                        ) {
                            Text("Download Files")
                        }
                    }
                }
            }
        }
    }
}

/**
 * Pending payment recovery banner shown if the user has an interrupted PENDING order.
 */
@Composable
fun PendingPaymentRecoveryBanner(
    pendingOrders: List<PaymentOrderRecord>,
    isRecovering: Boolean,
    onRecoverClick: (PaymentOrderRecord) -> Unit,
    modifier: Modifier = Modifier
) {
    if (pendingOrders.isEmpty()) return
    val latest = pendingOrders.first()
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Default.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Pending Payment Detected (${latest.businessName})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = "Order ${latest.orderId} • ${FormatUtils.formatInr(latest.priceInr)}. Verify status to unlock without paying again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
            Button(
                onClick = { onRecoverClick(latest) },
                enabled = !isRecovering,
                modifier = Modifier.testTag("recover_pending_payment_button")
            ) {
                Text(if (isRecovering) "Checking..." else "Recover")
            }
        }
    }
}

/**
 * Complete Pay-Per-Report Checkout & Payment Gateway Verification Dialog.
 */
@Composable
fun PayPerReportCheckoutDialog(
    checkout: CheckoutSessionState,
    pricing: PricingConfig,
    alreadyUnlockedTier: ReportPackageTier,
    alreadyPaidCreditInr: Double,
    businessName: String,
    loanAmount: Double,
    onSelectTier: (ReportPackageTier) -> Unit,
    onToggleAddOn: (String) -> Unit,
    onSelectMethod: (PaymentMethodOption) -> Unit,
    onCouponCodeChange: (String) -> Unit = {},
    onCreateOrder: () -> Unit,
    onExecutePayment: (TestCheckoutOutcome) -> Unit,
    onRetryFailedPayment: () -> Unit,
    onDismiss: () -> Unit
) {
    val gatewayMode = GatewayMode.fromCode(pricing.gatewayMode)
    val gatewayProvider = GatewayProvider.fromCode(pricing.gatewayProvider)
    val enabledAddOns = remember(pricing.addOnServicesJson) {
        pricing.parseAddOns().filter { it.enabled }
    }
    val loyaltyQuote: LoyaltyPricingQuote? = checkout.loyaltyQuote
    val basePayableAmount = pricing.calculatePayableInr(
        tier = checkout.selectedTier,
        selectedAddOnIds = checkout.selectedAddOnIds,
        alreadyPaidCreditInr = alreadyPaidCreditInr
    )
    val payableAmount = loyaltyQuote?.finalPayableInr ?: basePayableAmount

    var showOptionalAddOns by remember { mutableStateOf(checkout.selectedAddOnIds.isNotEmpty()) }

    Dialog(
        onDismissRequest = { if (!checkout.isBusy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 680.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFFEF3C7),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.WorkspacePremium,
                                    contentDescription = null,
                                    tint = Color(0xFFB45309),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Unlock Premium Report",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${businessName.ifBlank { "New Business Project" }} • ${FormatUtils.formatInrCompact(loanAmount)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (gatewayMode == GatewayMode.TEST) Color(0xFFFEF3C7) else Color(0xFFDCFCE7)
                    ) {
                        Text(
                            text = if (gatewayMode == GatewayMode.TEST) "TEST MODE" else "LIVE PG",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (gatewayMode == GatewayMode.TEST) Color(0xFF92400E) else Color(0xFF166534),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                // Clean 2-Step Checkout Progress Bar
                val isStep2 = checkout.phase == CheckoutPhase.GATEWAY_PAYMENT || checkout.phase == CheckoutPhase.SUCCESS
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("checkout_step_indicator"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CheckoutStepPill(
                        stepNumber = "1",
                        label = "Select Plan",
                        isActive = checkout.phase == CheckoutPhase.SELECT_PACKAGE,
                        isCompleted = isStep2,
                        modifier = Modifier.weight(1f)
                    )
                    HorizontalDivider(
                        modifier = Modifier.width(18.dp),
                        color = if (isStep2) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    )
                    CheckoutStepPill(
                        stepNumber = "2",
                        label = "Pay & Unlock",
                        isActive = checkout.phase == CheckoutPhase.GATEWAY_PAYMENT,
                        isCompleted = checkout.phase == CheckoutPhase.SUCCESS,
                        modifier = Modifier.weight(1f)
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                when (checkout.phase) {
                    CheckoutPhase.SELECT_PACKAGE -> {
                        Text(
                            text = "One-Time Per Report • Instant PDF Unlock",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        ReportPackageTier.checkoutTiers.forEach { tier ->
                            val alreadyOwned = alreadyUnlockedTier.rank >= tier.rank
                            val selected = checkout.selectedTier == tier
                            val price = pricing.priceForPackage(tier)
                            val isPrimaryPremium = tier == ReportPackageTier.WITH_CMA

                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    }
                                ),
                                border = BorderStroke(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !alreadyOwned) { onSelectTier(tier) }
                                    .testTag("package_option_${tier.code.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    RadioButton(
                                        selected = selected,
                                        enabled = !alreadyOwned,
                                        onClick = { onSelectTier(tier) }
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = tier.displayName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (isPrimaryPremium && !alreadyOwned) {
                                                Surface(
                                                    shape = RoundedCornerShape(5.dp),
                                                    color = Color(0xFFFEF3C7)
                                                ) {
                                                    Text(
                                                        text = "POPULAR",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color(0xFF92400E),
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = if (alreadyOwned) "Already unlocked for this report" else tier.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = FormatUtils.formatInr(price, false),
                                        style = LedgerNumberStyle,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        // Collapsible Optional Add-On Services (collapsed by default for clean checkout)
                        if (enabledAddOns.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable { showOptionalAddOns = !showOptionalAddOns }
                                    .testTag("checkout_toggle_addons")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (checkout.selectedAddOnIds.isEmpty()) {
                                            "Optional Add-On Services (${enabledAddOns.size} available)"
                                        } else {
                                            "Optional Add-On Services (${checkout.selectedAddOnIds.size} selected)"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Icon(
                                        imageVector = if (showOptionalAddOns) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = if (showOptionalAddOns) "Hide optional add-ons" else "Show optional add-ons",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            AnimatedVisibility(visible = showOptionalAddOns) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    enabledAddOns.forEach { addOn ->
                                        val checked = addOn.id in checkout.selectedAddOnIds
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .clickable { onToggleAddOn(addOn.id) }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(
                                                    checked = checked,
                                                    onCheckedChange = { onToggleAddOn(addOn.id) },
                                                    modifier = Modifier.testTag("addon_check_${addOn.id}")
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(addOn.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                    if (addOn.description.isNotBlank()) {
                                                        Text(addOn.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                                Text(
                                                    text = "+${FormatUtils.formatInr(addOn.priceInr, false)}",
                                                    style = LedgerNumberStyle,
                                                    color = MaterialTheme.colorScheme.secondary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Optional coupon input with automatic loyalty incompatibility check
                        OutlinedTextField(
                            value = checkout.couponCodeInput,
                            onValueChange = { onCouponCodeChange(it.uppercase().take(24)) },
                            label = { Text("Promo Coupon Code (Optional)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("checkout_coupon_input")
                        )

                        if (loyaltyQuote != null && loyaltyQuote.couponBlockedReason.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFFFEF3C7),
                                border = BorderStroke(1.dp, Color(0xFFFCD34D)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = loyaltyQuote.couponBlockedReason,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF92400E),
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        // Itemized Payable & Loyalty Discount Summary Card
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("checkout_pricing_breakdown_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (loyaltyQuote != null && loyaltyQuote.discountPct > 0) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color(0xFFECFDF5),
                                        border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Loyalty Member (${loyaltyQuote.membershipId})",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF065F46)
                                            )
                                            Text(
                                                text = "${loyaltyQuote.discountPct}% OFF APPLIED",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF0E7A53)
                                            )
                                        }
                                    }
                                } else if (loyaltyQuote != null && (loyaltyQuote.membershipStatus == MembershipStatus.SUSPENDED || loyaltyQuote.membershipStatus == MembershipStatus.REVOKED)) {
                                    Text(
                                        text = "Loyalty Membership is ${loyaltyQuote.membershipStatus.label} — discount not applicable.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Original Report Charge", style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        text = FormatUtils.formatInr(loyaltyQuote?.eligibleReportChargeInr ?: pricing.priceForPackage(checkout.selectedTier), false),
                                        style = LedgerNumberStyle
                                    )
                                }
                                if ((loyaltyQuote?.addOnChargeInr ?: 0.0) > 0.0) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Optional Add-Ons (Not Discounted)", style = MaterialTheme.typography.bodySmall)
                                        Text(FormatUtils.formatInr(loyaltyQuote?.addOnChargeInr ?: 0.0, false), style = LedgerNumberStyle)
                                    }
                                }
                                if (alreadyPaidCreditInr > 0.0) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Previous Payment Credit", style = MaterialTheme.typography.bodySmall)
                                        Text("-${FormatUtils.formatInr(alreadyPaidCreditInr, false)}", style = LedgerNumberStyle)
                                    }
                                }
                                if (loyaltyQuote != null && loyaltyQuote.discountAmountInr > 0.0) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Loyalty Discount (${loyaltyQuote.discountPct}%)",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFF0E7A53)
                                        )
                                        Text(
                                            text = "-${FormatUtils.formatInr(loyaltyQuote.discountAmountInr)}",
                                            style = LedgerNumberStyle,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF0E7A53)
                                        )
                                    }
                                }
                                if (loyaltyQuote != null && loyaltyQuote.taxRatePct > 0.0) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Applicable GST (${FormatUtils.formatDecimal(loyaltyQuote.taxRatePct)}%)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(FormatUtils.formatInr(loyaltyQuote.taxAmountInr), style = LedgerNumberStyle)
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Final Payable Amount",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = FormatUtils.formatInr(payableAmount),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    text = "Instant unlock via ${gatewayProvider.displayName} • Discount verified server-side",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (!checkout.errorMessage.isNullOrBlank()) {
                            ErrorBanner(checkout.errorMessage)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                enabled = !checkout.isBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("Cancel")
                            }
                            Button(
                                onClick = onCreateOrder,
                                enabled = !checkout.isBusy && alreadyUnlockedTier.rank < checkout.selectedTier.rank,
                                modifier = Modifier
                                    .weight(1.45f)
                                    .heightIn(min = 48.dp)
                                    .testTag("proceed_to_payment_gateway_button")
                            ) {
                                if (checkout.isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("Creating Order...")
                                } else {
                                    Text("Continue • ${FormatUtils.formatInr(payableAmount, false)}")
                                }
                            }
                        }
                    }

                    CheckoutPhase.GATEWAY_PAYMENT -> {
                        val order = checkout.activeOrder
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "${gatewayProvider.displayName} Checkout",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text("Order ID: ${order?.orderId.orEmpty()}", style = LedgerNumberStyle)
                                Text("Gateway Order: ${order?.gatewayOrderId.orEmpty()}", style = LedgerNumberStyle)
                                Text(
                                    text = "Amount: ${FormatUtils.formatInr(order?.priceInr ?: payableAmount)} (${order?.reportTypeLabel.orEmpty()})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                if (pricing.gatewayPublicKeyId.isNotBlank()) {
                                    Text(
                                        text = "Public Key ID: ${pricing.gatewayPublicKeyId} (Secret key never stored in app)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Text(
                            text = "2. Select Payment Method",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )

                        PaymentMethodOption.entries.forEach { method ->
                            val selected = checkout.selectedMethod == method
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                else MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectMethod(method) }
                                    .testTag("pay_method_${method.code.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(selected = selected, onClick = { onSelectMethod(method) })
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(method.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                        Text(method.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFEFF6FF),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Security, contentDescription = null, tint = Color(0xFF1D4ED8), modifier = Modifier.size(18.dp))
                                Text(
                                    text = if (gatewayMode == GatewayMode.TEST) {
                                        "TEST MODE: Payment is verified via Sandbox Verifier before unlocking. Configure your HTTPS server endpoint in Admin Panel before enabling LIVE mode."
                                    } else {
                                        "LIVE MODE: Report unlocks only after server-side payment verification succeeds."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF1E3A8A)
                                )
                            }
                        }

                        if (!checkout.errorMessage.isNullOrBlank()) {
                            ErrorBanner(checkout.errorMessage)
                        }

                        Button(
                            onClick = { onExecutePayment(TestCheckoutOutcome.SUCCESS) },
                            enabled = !checkout.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("confirm_and_verify_payment_button")
                        ) {
                            if (checkout.isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Verifying Payment with Server...")
                            } else {
                                Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Pay ${FormatUtils.formatInr(order?.priceInr ?: payableAmount)} via ${checkout.selectedMethod.code}")
                            }
                        }

                        if (gatewayMode == GatewayMode.TEST) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onExecutePayment(TestCheckoutOutcome.PAYMENT_FAILED) },
                                    enabled = !checkout.isBusy,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("test_simulate_failure_button")
                                ) {
                                    Text("Test Failure", style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(
                                    onClick = { onExecutePayment(TestCheckoutOutcome.APP_CLOSED_MID_PAYMENT) },
                                    enabled = !checkout.isBusy,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("test_simulate_interrupt_button")
                                ) {
                                    Text("Test App Close", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        TextButton(
                            onClick = onDismiss,
                            enabled = !checkout.isBusy,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Cancel & Keep Draft Saved")
                        }
                    }

                    CheckoutPhase.FAILED -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                    Text(
                                        text = "Payment Not Completed",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                Text(
                                    text = checkout.errorMessage ?: "Payment failed or was declined. Your report remains locked and your draft is safely saved.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = "No duplicate charge will be created when you retry.",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Keep Draft")
                            }
                            Button(
                                onClick = onRetryFailedPayment,
                                modifier = Modifier
                                    .weight(1.3f)
                                    .testTag("retry_payment_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Retry Payment")
                            }
                        }
                    }

                    CheckoutPhase.SUCCESS -> {
                        val order = checkout.activeOrder
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFFE6F4EA),
                            border = BorderStroke(1.dp, Color(0xFF1E7E34)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF1E7E34))
                                    Text(
                                        text = "Payment Verified & Report Unlocked!",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color(0xFF14532D)
                                    )
                                }
                                Text("Order ID: ${order?.orderId.orEmpty()}", style = LedgerNumberStyle)
                                Text("Transaction ID: ${checkout.verifiedTransactionId}", style = LedgerNumberStyle)
                                Text(
                                    text = "Package: ${order?.reportTypeLabel.orEmpty()} • Paid: ${FormatUtils.formatInr(order?.priceInr ?: 0.0)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF14532D)
                                )
                                Text(
                                    text = "Your watermark has been removed. You can now download or share your final files anytime from Export or My Reports.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF166534)
                                )
                            }
                        }

                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("checkout_done_download_button")
                        ) {
                            Text("Go to Downloads")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckoutStepPill(
    stepNumber: String,
    label: String,
    isActive: Boolean,
    isCompleted: Boolean,
    modifier: Modifier = Modifier
) {
    val activeBg = when {
        isCompleted -> Color(0xFFDCFCE7)
        isActive -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    }
    val circleColor = when {
        isCompleted -> Color(0xFF15803D)
        isActive -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outline
    }
    val labelColor = when {
        isCompleted -> Color(0xFF166534)
        isActive -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = activeBg,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(20.dp)
                    .background(circleColor, CircleShape)
            ) {
                Text(
                    text = if (isCompleted) "✓" else stepNumber,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isActive || isCompleted) FontWeight.Bold else FontWeight.Medium,
                color = labelColor
            )
        }
    }
}

@Composable
private fun ErrorBanner(message: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(10.dp)
        )
    }
}

@Composable
fun MaterialChangeWarningDialog(
    businessName: String,
    onStartNewReport: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text("New Business or Material Loan Change") },
        text = {
            Text(
                "This purchased report is licensed for the original business and loan scope. " +
                    "Reasonable edits and regenerations are free, but changing to a different business ($businessName) " +
                    "or changing the loan amount by more than 25% is treated as a new report requiring a separate pay-per-report purchase."
            )
        },
        confirmButton = {
            Button(
                onClick = onStartNewReport,
                modifier = Modifier.testTag("create_new_report_from_change_button")
            ) {
                Text("Save as New Report")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Keep Editing")
            }
        }
    )
}
