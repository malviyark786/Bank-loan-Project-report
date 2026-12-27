package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.billing.AddOnService
import com.example.billing.AuditAction
import com.example.billing.GatewayMode
import com.example.billing.GatewayProvider
import com.example.billing.PaymentAuditLogRecord
import com.example.billing.PaymentOrderRecord
import com.example.billing.PaymentStatus
import com.example.billing.PricingConfig
import com.example.billing.ReportPackageTier
import com.example.billing.SalesReportSummary
import com.example.engine.FormatUtils
import com.example.ui.components.AdminCacheTab
import com.example.ui.components.AdminLoyaltyTab
import com.example.ui.components.KpiMetricTile
import com.example.ui.components.NumericInputField
import com.example.ui.theme.LedgerNumberStyle
import com.example.viewmodel.LoanReportUiState
import com.example.viewmodel.LoanReportViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AdminTxnFilter(val label: String) {
    ALL("All"),
    PAID("Paid"),
    FAILED("Failed"),
    REFUNDED("Refunded"),
    PENDING("Pending")
}

@Composable
fun AdminPanelScreen(
    state: LoanReportUiState,
    viewModel: LoanReportViewModel,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Pricing & Add-Ons", "Gateway Config", "Transactions", "Sales & Audit", "Loyalty & Members", "Engine & Cache")

    Column(modifier = modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AdminPanelSettings,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Admin Console",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Pay-per-report pricing (₹), gateway mode, refunds & immutable audit trail",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (state.pricingConfig.gatewayMode == GatewayMode.TEST.code) Color(0xFFFEF3C7) else Color(0xFFDCFCE7)
                    ) {
                        Text(
                            text = state.pricingConfig.gatewayMode,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (state.pricingConfig.gatewayMode == GatewayMode.TEST.code) Color(0xFF92400E) else Color(0xFF166534),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
                    tabs.forEachIndexed { idx, label ->
                        Tab(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            text = { Text(label) },
                            modifier = Modifier.testTag("admin_tab_$idx")
                        )
                    }
                }
            }
        }

        when (selectedTab) {
            0 -> AdminPricingTab(pricing = state.pricingConfig, onSave = { cfg, reason ->
                viewModel.adminSavePricingConfig(cfg, reason)
            })
            1 -> AdminGatewayTab(pricing = state.pricingConfig, onSave = { cfg, reason ->
                viewModel.adminSavePricingConfig(cfg, reason)
            })
            2 -> AdminTransactionsTab(
                orders = state.adminAllOrders,
                onModifyOrder = { order, newStatus, action, reason ->
                    viewModel.adminUpdateOrderStatusWithAudit(order, newStatus, action, reason)
                }
            )
            3 -> AdminSalesAndAuditTab(
                orders = state.adminAllOrders,
                auditLogs = state.adminAuditLogs
            )
            4 -> AdminLoyaltyTab(
                settings = state.membershipSettings,
                memberships = state.adminAllMemberships,
                onSaveSettings = { cfg -> viewModel.adminSaveMembershipSettings(cfg) },
                onChangeStatus = { member, status, reason ->
                    viewModel.adminChangeMembershipStatus(member, status, reason)
                },
                onEvaluateRenewal = { member -> viewModel.adminEvaluateMembershipRenewal(member) }
            )
            5 -> AdminCacheTab(
                localStats = state.adminCacheStats,
                remoteStats = state.adminRemoteCacheStats,
                isClearing = state.isClearingCache,
                onRefresh = { viewModel.adminRefreshCacheStats() },
                onClearCache = { bumpVersion -> viewModel.adminClearCalculationCache(bumpVersion) }
            )
        }
    }
}

@Composable
private fun AdminPricingTab(
    pricing: PricingConfig,
    onSave: (PricingConfig, String) -> Unit
) {
    var basicText by remember(pricing.basicReportPriceInr) { mutableStateOf(pricing.basicReportPriceInr.toLong().toString()) }
    var cmaText by remember(pricing.reportWithCmaPriceInr) { mutableStateOf(pricing.reportWithCmaPriceInr.toLong().toString()) }
    var excelText by remember(pricing.reportWithCmaExcelPriceInr) { mutableStateOf(pricing.reportWithCmaExcelPriceInr.toLong().toString()) }
    var addOns by remember(pricing.addOnServicesJson) { mutableStateOf(pricing.parseAddOns()) }
    var changeNote by remember { mutableStateOf("Updated pay-per-report package prices") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Pay-Per-Report Package Prices (₹ INR)",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Users preview watermarked reports first and pay per report (minimum ₹1,000) to unlock downloads. Subscriptions are disabled.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                NumericInputField(
                    label = "Basic Project Report PDF Price (₹)",
                    valueText = basicText,
                    onValueChange = { basicText = it },
                    testTagName = "admin_price_basic"
                )
                NumericInputField(
                    label = "Project Report + CMA PDF Price (₹)",
                    valueText = cmaText,
                    onValueChange = { cmaText = it },
                    testTagName = "admin_price_cma"
                )
                NumericInputField(
                    label = "Project Report + CMA + Excel Price (₹)",
                    valueText = excelText,
                    onValueChange = { excelText = it },
                    testTagName = "admin_price_excel"
                )
            }
        }

        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Optional Additional Report Services",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    TextButton(onClick = {
                        addOns = addOns + AddOnService(
                            id = "svc_${System.currentTimeMillis()}",
                            name = "New Advisory Add-On",
                            description = "Custom bank documentation add-on",
                            priceInr = 199.0,
                            enabled = true
                        )
                    }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Add Service")
                    }
                }

                addOns.forEach { svc ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = svc.name,
                                    onValueChange = { v -> addOns = addOns.map { if (it.id == svc.id) it.copy(name = v) else it } },
                                    label = { Text("Service Name") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = svc.enabled,
                                    onCheckedChange = { checked ->
                                        addOns = addOns.map { if (it.id == svc.id) it.copy(enabled = checked) else it }
                                    },
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                                IconButton(onClick = { addOns = addOns.filterNot { it.id == svc.id } }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove add-on", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = svc.description,
                                    onValueChange = { v -> addOns = addOns.map { if (it.id == svc.id) it.copy(description = v) else it } },
                                    label = { Text("Description") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1.4f)
                                )
                                NumericInputField(
                                    label = "Price (₹)",
                                    valueText = svc.priceInr.toLong().toString(),
                                    onValueChange = { p ->
                                        val price = p.toDoubleOrNull()?.coerceAtLeast(0.0) ?: svc.priceInr
                                        addOns = addOns.map { if (it.id == svc.id) it.copy(priceInr = price) else it }
                                    },
                                    testTagName = "addon_price_${svc.id}",
                                    modifier = Modifier.weight(0.8f)
                                )
                            }
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = changeNote,
            onValueChange = { changeNote = it },
            label = { Text("Audit Log Reason (min 5 chars)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                val minFloor = PricingConfig.MINIMUM_PAYMENT_INR
                val basic = basicText.toDoubleOrNull()?.coerceIn(minFloor, 500_000.0)
                    ?: pricing.priceForPackage(ReportPackageTier.BASIC)
                val cma = cmaText.toDoubleOrNull()?.coerceIn(basic, 500_000.0)
                    ?: pricing.priceForPackage(ReportPackageTier.WITH_CMA)
                val excel = excelText.toDoubleOrNull()?.coerceIn(cma, 500_000.0)
                    ?: pricing.priceForPackage(ReportPackageTier.WITH_CMA_EXCEL)
                onSave(
                    pricing.copy(
                        basicReportPriceInr = basic,
                        reportWithCmaPriceInr = cma,
                        reportWithCmaExcelPriceInr = excel,
                        addOnServicesJson = PricingConfig.serializeAddOns(addOns)
                    ).sanitizedWithMinimumFloor(),
                    changeNote
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("admin_save_pricing_button")
        ) {
            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Save Pricing & Packages")
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun AdminGatewayTab(
    pricing: PricingConfig,
    onSave: (PricingConfig, String) -> Unit
) {
    var provider by remember(pricing.gatewayProvider) { mutableStateOf(GatewayProvider.fromCode(pricing.gatewayProvider)) }
    var mode by remember(pricing.gatewayMode) { mutableStateOf(GatewayMode.fromCode(pricing.gatewayMode)) }
    var publicKeyId by remember(pricing.gatewayPublicKeyId) { mutableStateOf(pricing.gatewayPublicKeyId) }
    var verificationUrl by remember(pricing.verificationApiBaseUrl) { mutableStateOf(pricing.verificationApiBaseUrl) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFFEFF6FF),
            border = BorderStroke(1.dp, Color(0xFF93C5FD)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(Icons.Default.GppGood, contentDescription = null, tint = Color(0xFF1D4ED8))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Zero-Secret Client Architecture",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color(0xFF1E3A8A)
                    )
                    Text(
                        text = "Never store Razorpay/PG Secret Keys or Webhook Secrets in the Android app. Only the public Key ID and your HTTPS server-side verification URL are configured here. Keep TEST mode enabled until your backend verification server is deployed and tested.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF1E40AF)
                    )
                }
            }
        }

        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Indian Payment Gateway Provider", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                GatewayProvider.entries.forEach { p ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        RadioButton(selected = provider == p, onClick = { provider = p })
                        Text(p.displayName, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("Environment Mode", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                GatewayMode.entries.forEach { m ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        RadioButton(selected = mode == m, onClick = { mode = m })
                        Column {
                            Text(m.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (m == GatewayMode.TEST) "Recommended until live PG & server verification are tested"
                                else "Requires valid HTTPS Verification API URL below",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = publicKeyId,
                    onValueChange = { publicKeyId = it },
                    label = { Text("Gateway Public Key ID (e.g. rzp_test_...)") },
                    supportingText = { Text("Public identifier only — NEVER paste secret key here") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_gateway_public_key_input")
                )

                OutlinedTextField(
                    value = verificationUrl,
                    onValueChange = { verificationUrl = it },
                    label = { Text("Server-Side Verification API Base URL (HTTPS)") },
                    placeholder = { Text("https://payments.yourdomain.in") },
                    supportingText = { Text("Endpoints used: POST /api/payments/create-order, POST /api/payments/verify, GET /api/payments/orders/{id}/status") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_verification_url_input")
                )

                Button(
                    onClick = {
                        onSave(
                            pricing.copy(
                                gatewayProvider = provider.code,
                                gatewayMode = mode.code,
                                gatewayPublicKeyId = publicKeyId.trim(),
                                verificationApiBaseUrl = verificationUrl.trim()
                            ),
                            "Updated gateway settings to ${provider.code} (${mode.code})"
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_save_gateway_button")
                ) {
                    Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save Payment Gateway Settings")
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun AdminTransactionsTab(
    orders: List<PaymentOrderRecord>,
    onModifyOrder: (PaymentOrderRecord, PaymentStatus, AuditAction, String) -> Unit
) {
    var filter by remember { mutableStateOf(AdminTxnFilter.ALL) }
    var dialogOrder by remember { mutableStateOf<PaymentOrderRecord?>(null) }
    var dialogTargetStatus by remember { mutableStateOf(PaymentStatus.REFUNDED) }
    var dialogAction by remember { mutableStateOf(AuditAction.MARK_REFUNDED) }
    val dateFmt = remember { SimpleDateFormat("dd MMM yy, hh:mm a", Locale.getDefault()) }

    val filtered = remember(orders, filter) {
        when (filter) {
            AdminTxnFilter.ALL -> orders
            AdminTxnFilter.PAID -> orders.filter { it.statusEnum == PaymentStatus.VERIFIED_PAID }
            AdminTxnFilter.FAILED -> orders.filter { it.statusEnum == PaymentStatus.FAILED }
            AdminTxnFilter.REFUNDED -> orders.filter { it.statusEnum == PaymentStatus.REFUNDED }
            AdminTxnFilter.PENDING -> orders.filter { it.statusEnum == PaymentStatus.PENDING }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AdminTxnFilter.entries.forEach { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = { Text(f.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                    )
                )
            }
        }

        if (filtered.isEmpty()) {
            BoxEmptyMessage("No ${filter.label.lowercase()} payment transactions recorded yet.")
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.orderId }) { order ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(order.businessName.ifBlank { "Untitled Report" }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                    Text("${order.userEmail} • ${order.industryName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(FormatUtils.formatInr(order.priceInr), style = LedgerNumberStyle, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = "${order.statusEnum.label} • ${order.reportTypeLabel} • ${order.gatewayProvider} (${order.gatewayMode})",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                            Text("Order: ${order.orderId} | Txn: ${order.paymentTransactionId.ifBlank { "—" }}", style = LedgerNumberStyle)
                            Text(
                                text = "Date: ${if (order.purchaseDateMs > 0L) dateFmt.format(Date(order.purchaseDateMs)) else "—"} • Download: ${order.downloadStatus}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (order.lastAuditId.isNotBlank()) {
                                Text("Last Audit Ref: ${order.lastAuditId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (order.statusEnum == PaymentStatus.VERIFIED_PAID) {
                                    OutlinedButton(
                                        onClick = {
                                            dialogOrder = order
                                            dialogTargetStatus = PaymentStatus.REFUNDED
                                            dialogAction = AuditAction.MARK_REFUNDED
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.testTag("admin_refund_${order.orderId}")
                                    ) {
                                        Text("Issue Refund (Audit)", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                if (order.statusEnum == PaymentStatus.PENDING || order.statusEnum == PaymentStatus.FAILED) {
                                    OutlinedButton(
                                        onClick = {
                                            dialogOrder = order
                                            dialogTargetStatus = PaymentStatus.VERIFIED_PAID
                                            dialogAction = AuditAction.MARK_VERIFIED_PAID
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("Reconcile Paid (Audit)", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                if (order.statusEnum == PaymentStatus.PENDING) {
                                    OutlinedButton(
                                        onClick = {
                                            dialogOrder = order
                                            dialogTargetStatus = PaymentStatus.FAILED
                                            dialogAction = AuditAction.MARK_FAILED
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text("Mark Failed", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }

    dialogOrder?.let { target ->
        AdminAuditActionDialog(
            order = target,
            action = dialogAction,
            targetStatus = dialogTargetStatus,
            onConfirm = { reason ->
                onModifyOrder(target, dialogTargetStatus, dialogAction, reason)
                dialogOrder = null
            },
            onDismiss = { dialogOrder = null }
        )
    }
}

@Composable
private fun AdminAuditActionDialog(
    order: PaymentOrderRecord,
    action: AuditAction,
    targetStatus: PaymentStatus,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${action.label} (Audit Trail Required)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Order ${order.orderId} (${FormatUtils.formatInr(order.priceInr)}) will change from ${order.paymentStatus} to ${targetStatus.code}.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Security policy requires a permanent, non-editable audit log entry for every payment modification.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Mandatory Audit Reason (min 5 chars)") },
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_audit_reason_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(reason.trim()) },
                enabled = reason.trim().length >= 5,
                modifier = Modifier.testTag("admin_confirm_audit_action_button")
            ) {
                Text("Confirm & Log")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AdminSalesAndAuditTab(
    orders: List<PaymentOrderRecord>,
    auditLogs: List<PaymentAuditLogRecord>
) {
    val summary = remember(orders) { SalesReportSummary.compute(orders) }
    val dateFmt = remember { SimpleDateFormat("dd MMM yy, hh:mm a", Locale.getDefault()) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.AutoMirrored.Filled.TrendingUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Pay-Per-Report Sales Summary", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiMetricTile(
                    label = "Net Revenue",
                    value = FormatUtils.formatInr(summary.netRevenueInr),
                    subtitle = "${summary.paidOrders} Verified Paid",
                    accentColor = Color(0xFF1E7E34),
                    modifier = Modifier.weight(1f)
                )
                KpiMetricTile(
                    label = "Refunded",
                    value = FormatUtils.formatInr(summary.refundedAmountInr),
                    subtitle = "${summary.refundedOrders} Refunds • ${summary.failedOrders} Failed",
                    accentColor = Color(0xFFB45309),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Sales Breakdown by Report Package", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    ReportPackageTier.purchasableTiers.forEach { tier ->
                        val count = summary.countByPackage[tier] ?: 0
                        val rev = summary.revenueByPackage[tier] ?: 0.0
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${tier.displayName} ($count)", style = MaterialTheme.typography.bodySmall)
                            Text(FormatUtils.formatInr(rev), style = LedgerNumberStyle, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (summary.topIndustries.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text("Top Industries by Revenue", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        summary.topIndustries.forEach { (industry, rev) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(industry, style = MaterialTheme.typography.bodySmall)
                                Text(FormatUtils.formatInr(rev), style = LedgerNumberStyle)
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Text("Immutable Admin Audit Trail (${auditLogs.size})", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
        }

        if (auditLogs.isEmpty()) {
            item {
                BoxEmptyMessage("No admin audit events logged yet. All pricing edits, refunds, and payment reconciliations appear here permanently.")
            }
        } else {
            items(auditLogs, key = { it.auditId }) { log ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(log.action, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text(
                                text = log.createdAt?.toDate()?.let { dateFmt.format(it) } ?: "Just now",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text("Target: ${log.targetOrderId} (${log.previousStatus} → ${log.newStatus})", style = LedgerNumberStyle)
                        Text("Reason: ${log.reason}", style = MaterialTheme.typography.bodySmall)
                        Text("Admin: ${log.adminEmail} • Audit ID: ${log.auditId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun BoxEmptyMessage(text: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp)
        )
    }
}
