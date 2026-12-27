package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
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
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.example.ui.components.ReportJobHistorySection
import com.example.ui.theme.LedgerNumberStyle
import com.example.viewmodel.AppTab
import com.example.viewmodel.LoanReportUiState
import com.example.viewmodel.LoanReportViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class SavedFacilityFilter(val label: String) {
    ALL("All"),
    PAID("Premium Paid"),
    DRAFTS("Standard / Drafts"),
    TERM_LOAN("Term Loan"),
    OD_CC("OD / CC"),
    BOTH("Both"),
    SUBSIDY("PMEGP / CMEGP")
}

@Composable
fun MyReportsScreen(
    state: LoanReportUiState,
    viewModel: LoanReportViewModel,
    onOpenReadyJob: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler { viewModel.selectTab(AppTab.HOME) }

    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var facilityFilter by rememberSaveable { mutableStateOf(SavedFacilityFilter.ALL) }

    // Pre-build a lightweight lowercase search index once per list update so typing in
    // Search never scans raw JSON keys or allocates megabytes of temporary strings.
    val searchIndexById = remember(state.myReports) {
        val schemeRegex = Regex("\"loanSchemeName\"\\s*:\\s*\"([^\"]*)\"")
        val bankRegex = Regex("\"submittedToBank\"\\s*:\\s*\"([^\"]*)\"")
        state.myReports.associate { record ->
            val scheme = schemeRegex.find(record.inputJson)?.groupValues?.getOrNull(1).orEmpty()
            val bank = bankRegex.find(record.inputJson)?.groupValues?.getOrNull(1).orEmpty()
            val isSubsidy = record.inputJson.contains("\"PMEGP\"") || record.inputJson.contains("\"CMEGP\"")
            val haystack = buildString {
                append(record.businessName)
                append(' ')
                append(record.proprietorName)
                append(' ')
                append(record.industryName)
                append(' ')
                append(record.loanType)
                append(' ')
                append(scheme)
                append(' ')
                append(bank)
            }.lowercase()
            record.reportId to Pair(haystack, isSubsidy)
        }
    }

    val filteredReports = remember(state.myReports, searchIndexById, searchQuery, facilityFilter) {
        val q = searchQuery.trim().lowercase()
        state.myReports.filter { record ->
            val entry = searchIndexById[record.reportId]
            val matchesQuery = q.isEmpty() || (entry?.first?.contains(q) == true)
            val matchesFilter = when (facilityFilter) {
                SavedFacilityFilter.ALL -> true
                SavedFacilityFilter.PAID -> record.paidUnlocked
                SavedFacilityFilter.DRAFTS -> !record.paidUnlocked
                SavedFacilityFilter.TERM_LOAN -> record.loanType.equals("TERM_LOAN", ignoreCase = true)
                SavedFacilityFilter.OD_CC -> record.loanType.equals("OD_CC", ignoreCase = true)
                SavedFacilityFilter.BOTH -> record.loanType.equals("BOTH", ignoreCase = true)
                SavedFacilityFilter.SUBSIDY -> entry?.second == true
            }
            matchesQuery && matchesFilter
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { viewModel.selectTab(AppTab.HOME) },
                        modifier = Modifier.testTag("my_reports_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Home",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Saved Reports (${state.myReports.size})",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Search, clone, edit or download any saved proposal",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.saveCurrentReport(markAsUnpaidReady = false) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("save_current_draft_button")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save", style = MaterialTheme.typography.labelMedium)
                        }
                        Button(
                            onClick = { viewModel.startNewReport() },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("start_new_report_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                if (state.myReports.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search client, firm, industry or scheme (Mudra, PMEGP...)") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search saved reports") },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("my_reports_search_input")
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SavedFacilityFilter.entries.forEach { filter ->
                                FilterChip(
                                    selected = facilityFilter == filter,
                                    onClick = { facilityFilter = filter },
                                    label = { Text(filter.label, style = MaterialTheme.typography.labelMedium) },
                                    modifier = Modifier.testTag("my_reports_filter_${filter.name.lowercase()}")
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        if (state.myReports.isEmpty()) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (state.reportJobs.isNotEmpty()) {
                    item(key = "empty_recent_report_jobs") {
                        ReportJobHistorySection(
                            jobs = state.reportJobs,
                            readyJobIds = state.readyJobDocuments.keys,
                            onOpenReadyJob = onOpenReadyJob,
                            onRetryJob = { jobId -> viewModel.retryReportJob(jobId) }
                        )
                    }
                }
                item(key = "empty_reports_card") {
                    EmptyStateCard(
                        title = "No saved reports yet",
                        subtitle = "Enter your loan details on Home or Customize, review your compact 12-section Project Report & CMA preview, and export clean PDF & Excel files.",
                        actionLabel = "Create Project Report",
                        onAction = { viewModel.selectTab(AppTab.HOME) }
                    )
                }
            }
        } else if (filteredReports.isEmpty()) {
            EmptyStateCard(
                title = "No matching reports",
                subtitle = "No saved reports match \"$searchQuery\" under ${facilityFilter.label}. Clear filters to see all ${state.myReports.size} reports.",
                actionLabel = "Clear Filters",
                onAction = {
                    searchQuery = ""
                    facilityFilter = SavedFacilityFilter.ALL
                },
                modifier = Modifier.padding(16.dp)
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (state.reportJobs.isNotEmpty()) {
                    item(key = "recent_report_jobs") {
                        ReportJobHistorySection(
                            jobs = state.reportJobs,
                            readyJobIds = state.readyJobDocuments.keys,
                            onOpenReadyJob = onOpenReadyJob,
                            onRetryJob = { jobId -> viewModel.retryReportJob(jobId) }
                        )
                    }
                }
                items(filteredReports, key = { it.reportId }) { record ->
                    SavedReportItemCard(
                        record = record,
                        isActive = record.reportId == state.activeReportId,
                        dateText = record.updatedAt?.toDate()?.let { dateFmt.format(it) } ?: "Just now",
                        onOpenEdit = { viewModel.openSavedReport(record, AppTab.INPUT) },
                        onOpenReport = { viewModel.openSavedReport(record, AppTab.REPORT) },
                        onClone = { viewModel.cloneSavedReport(record) },
                        onDeleteDraft = { viewModel.deleteDraftReport(record) }
                    )
                }
                item { Spacer(Modifier.height(16.dp)) }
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
    onOpenReport: () -> Unit,
    onClone: () -> Unit,
    onDeleteDraft: () -> Unit
) {
    val isPaid = record.paidUnlocked
    val isFreeMode = com.example.viewmodel.LoanReportUiState.FREE_FOR_ALL_MODE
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

                if (!isFreeMode) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isPaid) Color(0xFFDCFCE7) else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isPaid) Icons.Default.CheckCircle else Icons.Default.Description,
                                contentDescription = null,
                                tint = if (isPaid) Color(0xFF15803D) else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (isPaid) "Premium Unlocked" else "Standard Free",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isPaid) Color(0xFF14532D) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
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
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onClone,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("clone_report_${record.reportId}")
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Clone", style = MaterialTheme.typography.labelMedium)
                }
                Button(
                    onClick = onOpenReport,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1.1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Description,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("PDF", style = MaterialTheme.typography.labelMedium)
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
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isRecovering) "Checking..." else "Verify & Recover")
                        }
                    }
                    PaymentStatus.FAILED -> {
                        Button(
                            onClick = onRetry,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Retry Payment")
                        }
                    }
                    PaymentStatus.VERIFIED_PAID -> {
                        OutlinedButton(
                            onClick = onOpenReport,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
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
            Button(
                onClick = onAction,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(actionLabel)
            }
        }
    }
}
