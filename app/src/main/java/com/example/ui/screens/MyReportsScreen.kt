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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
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
import com.example.billing.PaymentOrderRecord
import com.example.billing.PaymentStatus
import com.example.billing.ReportPackageTier
import com.example.billing.ReportRecordStatus
import com.example.billing.SavedReportRecord
import com.example.engine.FormatUtils
import com.example.ui.components.PendingPaymentRecoveryBanner
import com.example.ui.theme.LedgerNumberStyle
import com.example.viewmodel.AppTab
import com.example.viewmodel.LoanReportUiState
import com.example.viewmodel.LoanReportViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ReportFilter(val label: String) {
    ALL("All"),
    DRAFTS("Drafts"),
    UNPAID("Unpaid"),
    PAID("Paid"),
    DOWNLOADABLE("Downloadable")
}

@Composable
fun MyReportsScreen(
    state: LoanReportUiState,
    viewModel: LoanReportViewModel,
    modifier: Modifier = Modifier
) {
    var topSectionTab by remember { mutableIntStateOf(0) } // 0 = Saved Reports, 1 = Payment History
    var selectedFilter by remember { mutableStateOf(ReportFilter.ALL) }
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    val filteredReports = remember(state.myReports, selectedFilter) {
        when (selectedFilter) {
            ReportFilter.ALL -> state.myReports
            ReportFilter.DRAFTS -> state.myReports.filter { it.statusEnum == ReportRecordStatus.DRAFT }
            ReportFilter.UNPAID -> state.myReports.filter { !it.paidUnlocked }
            ReportFilter.PAID -> state.myReports.filter { it.paidUnlocked }
            ReportFilter.DOWNLOADABLE -> state.myReports.filter { it.paidUnlocked }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "My Reports & Payments",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Re-download & revise paid reports anytime • Pay per new report only",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.saveCurrentReport(markAsUnpaidReady = false) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("save_current_draft_button")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save", style = MaterialTheme.typography.labelMedium)
                        }
                        Button(
                            onClick = { viewModel.startNewReport() },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("start_new_report_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                TabRow(selectedTabIndex = topSectionTab) {
                    Tab(
                        selected = topSectionTab == 0,
                        onClick = { topSectionTab = 0 },
                        text = { Text("Saved Reports (${state.myReports.size})") },
                        icon = { Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        modifier = Modifier.testTag("tab_saved_reports")
                    )
                    Tab(
                        selected = topSectionTab == 1,
                        onClick = { topSectionTab = 1 },
                        text = { Text("Payment History (${state.myOrders.size})") },
                        icon = { Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        modifier = Modifier.testTag("tab_payment_history")
                    )
                }
            }
        }

        if (state.pendingOrders.isNotEmpty()) {
            PendingPaymentRecoveryBanner(
                pendingOrders = state.pendingOrders,
                isRecovering = state.isRecoveringPayment,
                onRecoverClick = { viewModel.recoverPendingOrder(it) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }

        if (topSectionTab == 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReportFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("reports_filter_${filter.name.lowercase()}")
                    )
                }
            }

            if (filteredReports.isEmpty()) {
                EmptyStateCard(
                    title = "No ${selectedFilter.label.lowercase()} reports yet",
                    subtitle = "Fill in basic business details on the Input tab, preview the report for free, and save or pay per report when ready.",
                    actionLabel = "Create Project Report",
                    onAction = { viewModel.selectTab(AppTab.INPUT) },
                    modifier = Modifier.padding(16.dp)
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredReports, key = { it.reportId }) { record ->
                        SavedReportItemCard(
                            record = record,
                            isActive = record.reportId == state.activeReportId,
                            dateText = record.updatedAt?.toDate()?.let { dateFmt.format(it) } ?: "Just now",
                            onOpenEdit = { viewModel.openSavedReport(record, AppTab.INPUT) },
                            onOpenPreview = { viewModel.openSavedReport(record, AppTab.REPORT) },
                            onPayOrDownload = {
                                viewModel.openSavedReport(record, AppTab.EXPORT)
                                if (!record.paidUnlocked) {
                                    viewModel.openCheckoutForCurrentReport(ReportPackageTier.WITH_CMA_EXCEL)
                                }
                            },
                            onDeleteDraft = { viewModel.deleteDraftReport(record) }
                        )
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        } else {
            if (state.myOrders.isEmpty()) {
                EmptyStateCard(
                    title = "No payment transactions yet",
                    subtitle = "Each final report you purchase generates a unique Order ID, Transaction ID, and receipt stored here.",
                    actionLabel = "Preview & Purchase a Report",
                    onAction = { viewModel.selectTab(AppTab.REPORT) },
                    modifier = Modifier.padding(16.dp)
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.myOrders, key = { it.orderId }) { order ->
                        PaymentHistoryCard(
                            order = order,
                            dateText = if (order.purchaseDateMs > 0L) dateFmt.format(Date(order.purchaseDateMs)) else "—",
                            isRecovering = state.isRecoveringPayment,
                            onRecover = { viewModel.recoverPendingOrder(order) },
                            onRetry = {
                                val linked = state.myReports.firstOrNull { it.reportId == order.reportId }
                                if (linked != null) {
                                    viewModel.openSavedReport(linked, AppTab.EXPORT)
                                }
                                viewModel.openCheckoutForCurrentReport(order.tierEnum)
                            },
                            onOpenReport = {
                                val linked = state.myReports.firstOrNull { it.reportId == order.reportId }
                                if (linked != null) {
                                    viewModel.openSavedReport(linked, AppTab.EXPORT)
                                }
                            }
                        )
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
private fun SavedReportItemCard(
    record: SavedReportRecord,
    isActive: Boolean,
    dateText: String,
    onOpenEdit: () -> Unit,
    onOpenPreview: () -> Unit,
    onPayOrDownload: () -> Unit,
    onDeleteDraft: () -> Unit
) {
    val isPaid = record.paidUnlocked
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("saved_report_card_${record.reportId}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.businessName.ifBlank { "Untitled ${record.industryName} Project" },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${record.industryName} • Loan ${FormatUtils.formatInrCompact(record.loanAmount)} • ${record.loanType.replace("_", " ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Updated: $dateText",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isPaid) Color(0xFFE6F4EA) else Color(0xFFFFF4E5)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isPaid) Icons.Default.CheckCircle else Icons.Default.Lock,
                            contentDescription = null,
                            tint = if (isPaid) Color(0xFF1E7E34) else Color(0xFFB45309),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isPaid) record.tierEnum.shortLabel else record.statusEnum.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isPaid) Color(0xFF14532D) else Color(0xFF9A3412)
                        )
                    }
                }
            }

            if (isPaid) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Paid ${FormatUtils.formatInr(record.paidPriceInr)} • Order ${record.paidOrderId} • Downloads: ${record.downloadCount} (${record.downloadStatus})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onOpenEdit,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isPaid) "Revise" else "Edit", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onOpenPreview,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Preview", style = MaterialTheme.typography.labelMedium)
                }
                Button(
                    onClick = onPayOrDownload,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1.25f)
                ) {
                    Icon(
                        imageVector = if (isPaid) Icons.Default.Download else Icons.Default.Payment,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (isPaid) "Download" else "Pay & Unlock", style = MaterialTheme.typography.labelMedium)
                }
                if (!isPaid) {
                    IconButton(onClick = onDeleteDraft) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete draft", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentHistoryCard(
    order: PaymentOrderRecord,
    dateText: String,
    isRecovering: Boolean,
    onRecover: () -> Unit,
    onRetry: () -> Unit,
    onOpenReport: () -> Unit
) {
    val statusColor = when (order.statusEnum) {
        PaymentStatus.VERIFIED_PAID -> Color(0xFF1E7E34)
        PaymentStatus.PENDING -> Color(0xFFB45309)
        PaymentStatus.FAILED -> Color(0xFFB91C1C)
        PaymentStatus.REFUNDED -> Color(0xFF6B21A8)
    }
    val statusBg = statusColor.copy(alpha = 0.12f)

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("payment_history_card_${order.orderId}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = order.businessName.ifBlank { "Loan Project Report" },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${order.reportTypeLabel} • ${order.industryName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = FormatUtils.formatInr(order.priceInr),
                    style = LedgerNumberStyle,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(shape = RoundedCornerShape(6.dp), color = statusBg) {
                    Text(
                        text = order.statusEnum.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                    Text(
                        text = "${order.gatewayProvider} (${order.gatewayMode})",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
                if (order.paymentMethod != "PENDING") {
                    Text(order.paymentMethod, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            Text("Order ID: ${order.orderId}", style = LedgerNumberStyle)
            if (order.paymentTransactionId.isNotBlank()) {
                Text("Txn ID: ${order.paymentTransactionId}", style = LedgerNumberStyle)
            }
            Text(
                text = "Loan: ${FormatUtils.formatInrCompact(order.loanAmount)} • Date: $dateText • Download: ${order.downloadStatus}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (order.addOnSummary.isNotBlank()) {
                Text(
                    text = "Add-ons: ${order.addOnSummary}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            if (order.failureReason.isNotBlank()) {
                Text(
                    text = "Note: ${order.failureReason}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (order.statusEnum) {
                    PaymentStatus.PENDING -> {
                        Button(
                            onClick = onRecover,
                            enabled = !isRecovering,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isRecovering) "Checking..." else "Verify & Recover")
                        }
                    }
                    PaymentStatus.FAILED -> {
                        Button(
                            onClick = onRetry,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Retry Payment")
                        }
                    }
                    PaymentStatus.VERIFIED_PAID -> {
                        OutlinedButton(
                            onClick = onOpenReport,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Open & Download")
                        }
                    }
                    PaymentStatus.REFUNDED -> Unit
                }
            }
        }
    }
}

@Composable
private fun EmptyStateCard(
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}
