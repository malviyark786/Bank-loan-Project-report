package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.engine.FormatUtils
import com.example.model.LoanType
import com.example.model.MachineryItem
import com.example.model.ProjectReportOutput
import com.example.model.ReportSection
import com.example.billing.ReportPackageTier
import com.example.ui.components.BankingLedgerTable
import com.example.ui.components.NumericInputField
import com.example.ui.components.PayAndDownloadBanner
import com.example.ui.components.PreviewWatermarkOverlay
import com.example.ui.components.ValidationAuditBanner
import com.example.ui.theme.LedgerNumberStyle
import com.example.viewmodel.ExportKind
import com.example.viewmodel.LoanReportUiState
import com.example.viewmodel.LoanReportViewModel
import kotlinx.coroutines.launch

@Composable
fun ReportScreen(
    state: LoanReportUiState,
    viewModel: LoanReportViewModel,
    onGoToCma: () -> Unit,
    onGoToExport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val report = state.report
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    var editingSection by remember { mutableStateOf<ReportSection?>(null) }
    var editingMachinery by remember { mutableStateOf(false) }
    var showMonthlySchedule by remember { mutableStateOf(false) }

    val quickJumps = listOf(
        "1. Cover" to 1,
        "3. Exec Summary" to 3,
        "8. Project Cost" to 8,
        "10. Machinery" to 10,
        "14. P&L" to 14,
        "15. Balance Sheet" to 15,
        "16. Cash Flow" to 16,
        "17. Repayment" to 17,
        "18. Ratios" to 18,
        "19. CMA" to 19,
        "22. Docs" to 22
    )

    val isReportUnlocked = state.canExportKind(ExportKind.PROJECT_REPORT_PDF)

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Quick-Jump Strip across the 22 sections
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isReportUnlocked) "22-Section Project Report" else "Project Report (Preview)",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (isReportUnlocked) "Paid & unlocked • Edit anytime before downloading" else "PREVIEW – PAYMENT REQUIRED to download final PDF",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = {
                                if (isReportUnlocked) {
                                    onGoToExport()
                                } else {
                                    viewModel.openCheckoutForCurrentReport(ReportPackageTier.WITH_CMA_EXCEL)
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("report_top_export_button")
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isReportUnlocked) "Download" else "Pay & Unlock",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickJumps.forEach { (label, sectionNum) ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    coroutineScope.launch {
                                        // Item 0 is Paywall Banner, Item 1 is Audit Banner, then sections 1..22
                                        listState.animateScrollToItem(sectionNum + 1)
                                    }
                                },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "paywall_banner") {
                    PayAndDownloadBanner(
                        activeReport = state.activeSavedReport,
                        pricing = state.pricingConfig,
                        onPayClick = { viewModel.openCheckoutForCurrentReport(ReportPackageTier.WITH_CMA_EXCEL) },
                        onDownloadClick = onGoToExport
                    )
                }

                item(key = "audit_banner") {
                    ValidationAuditBanner(findings = report.validationFindings)
                }

            items(report.defaultSections, key = { it.id }) { section ->
                val activeText = state.sectionOverrides[section.id] ?: section.narrative
                val isCustomized = state.sectionOverrides.containsKey(section.id)

                ReportSectionCard(
                    section = section,
                    narrativeText = activeText,
                    isCustomized = isCustomized,
                    onEditClick = { editingSection = section.copy(narrative = activeText) }
                ) {
                    // Render linked financial tables or interactive widgets for data sections
                    when (section.id) {
                        "project_cost" -> ProjectCostTable(report)
                        "means_of_finance" -> MeansOfFinanceTable(report)
                        "machinery" -> {
                            MachineryTable(report)
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = { editingMachinery = true },
                                modifier = Modifier.testTag("edit_machinery_button")
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Edit Machinery & Equipment Items")
                            }
                        }
                        "working_capital" -> WorkingCapitalSummaryTable(report)
                        "estimated_sales" -> SalesSummaryTable(report)
                        "estimated_expenses" -> ExpensesSummaryTable(report)
                        "projected_pnl" -> ProjectedPnlTable(report)
                        "projected_bs" -> ProjectedBalanceSheetTable(report)
                        "cash_flow" -> CashFlowTable(report)
                        "loan_repayment" -> {
                            LoanRepaymentTable(report)
                            if (report.monthlyTermLoanSchedule.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                TextButton(
                                    onClick = { showMonthlySchedule = !showMonthlySchedule },
                                    modifier = Modifier.testTag("toggle_monthly_schedule")
                                ) {
                                    Text(if (showMonthlySchedule) "Hide Monthly Term Loan Schedule" else "View Monthly Term Loan Schedule (${report.monthlyTermLoanSchedule.size} Months)")
                                }
                                if (showMonthlySchedule) {
                                    MonthlyRepaymentTable(report)
                                }
                            }
                        }
                        "financial_ratios" -> FinancialRatiosTable(report)
                        "cma_analysis" -> {
                            OutlinedButton(
                                onClick = onGoToCma,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("open_full_cma_button")
                            ) {
                                Text("Open Interactive CMA 1 – CMA 6 Schedules & MPBF")
                            }
                        }
                        "documents_checklist" -> {
                            val checkedCount = state.checklist.count { it.isChecked }
                            Text(
                                text = "$checkedCount of ${state.checklist.size} supporting documents marked attached",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(Modifier.height(6.dp))
                            state.checklist.forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = item.isChecked,
                                        onCheckedChange = { viewModel.toggleChecklistItem(item.id) },
                                        modifier = Modifier.testTag("doc_check_${item.id}")
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, style = MaterialTheme.typography.bodySmall)
                                        Text(item.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "disclaimer_footer") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "ESTIMATED PROJECTIONS NOTICE: All financial projections and CMA schedules are indicative estimates based on user inputs and industry modeling assumptions. No historical financial statements are fabricated. This report does not guarantee bank loan sanction or government subsidy approval.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
        }

        PreviewWatermarkOverlay(visible = !isReportUnlocked)
    }

    editingSection?.let { sec ->
        SectionEditorDialog(
            section = sec,
            onSave = { updatedText ->
                viewModel.updateSectionNarrative(sec.id, updatedText)
                editingSection = null
            },
            onReset = {
                viewModel.resetSectionNarrative(sec.id)
                editingSection = null
            },
            onDismiss = { editingSection = null }
        )
    }

    if (editingMachinery) {
        MachineryEditorDialog(
            items = report.machineryItems,
            onSave = { updated ->
                viewModel.updateMachineryItems(updated)
                editingMachinery = false
            },
            onDismiss = { editingMachinery = false }
        )
    }
}

@Composable
private fun ReportSectionCard(
    section: ReportSection,
    narrativeText: String,
    isCustomized: Boolean,
    onEditClick: () -> Unit,
    extraContent: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = section.number.toString().padStart(2, '0'),
                            style = LedgerNumberStyle,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                    Column {
                        Text(
                            text = section.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (isCustomized) {
                            Text(
                                text = "Edited by consultant",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
                if (section.isEditable) {
                    IconButton(
                        onClick = onEditClick,
                        modifier = Modifier.testTag("edit_section_${section.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit ${section.title}",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = narrativeText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(10.dp))
            extraContent()
        }
    }
}

@Composable
private fun ProjectCostTable(report: ProjectReportOutput) {
    val pc = report.projectCost
    val wcLabel = if (report.input.loanType == LoanType.TERM_LOAN) "Working Capital Margin" else "Total Working Capital Req."
    val wcVal = if (report.input.loanType == LoanType.TERM_LOAN) pc.workingCapitalMargin else pc.estimatedTotalWorkingCapital
    BankingLedgerTable(
        headers = listOf("Project Cost Component", "Amount (₹)"),
        rows = listOf(
            listOf("Machinery & Operational Equipment", FormatUtils.formatInr(pc.machineryAndEquipment)),
            listOf("Furniture, Fixtures & Office", FormatUtils.formatInr(pc.furnitureAndFixtures)),
            listOf("Civil Works, Shed & Interiors", FormatUtils.formatInr(pc.civilWorksAndInteriors)),
            listOf("Pre-operative Expenses", FormatUtils.formatInr(pc.preOperativeExpenses)),
            listOf("Sub-Total Fixed Assets", FormatUtils.formatInr(pc.totalFixedAssets)),
            listOf(wcLabel, FormatUtils.formatInr(wcVal)),
            listOf("Total Project Cost Outlay", FormatUtils.formatInr(pc.totalProjectCost))
        ),
        colWidths = listOf(210.dp, 120.dp),
        rightAlignCols = setOf(1),
        boldRows = setOf(4, 6)
    )
}

@Composable
private fun MeansOfFinanceTable(report: ProjectReportOutput) {
    val mf = report.meansOfFinance
    val rows = mutableListOf(
        listOf("Promoter's Contribution", FormatUtils.formatInr(mf.promoterContribution), FormatUtils.formatPercent(mf.promoterContributionPct))
    )
    if (mf.proposedTermLoan > 0) {
        rows.add(listOf("Proposed Term Loan (${FormatUtils.formatPercent(report.effectiveTermLoanRate, 2)}%)", FormatUtils.formatInr(mf.proposedTermLoan), FormatUtils.formatPercent(mf.proposedTermLoanPct)))
    }
    if (mf.proposedOdCcLimit > 0) {
        rows.add(listOf("Proposed OD/CC Sanctioned Limit (${FormatUtils.formatPercent(report.effectiveOdRate, 2)}%)", FormatUtils.formatInr(mf.proposedOdCcLimit), "Limit"))
        rows.add(listOf("Assumed OD/CC Utilized (${FormatUtils.formatPercent(report.input.odUtilizationPct, 0)}%)", FormatUtils.formatInr(mf.assumedOdCcUtilized), "Interest Base"))
    }
    rows.add(listOf("Total Bank Exposure", FormatUtils.formatInr(mf.totalBankExposure), "—"))
    BankingLedgerTable(
        headers = listOf("Source of Funds", "Amount (₹)", "Basis"),
        rows = rows,
        colWidths = listOf(190.dp, 115.dp, 85.dp),
        rightAlignCols = setOf(1, 2),
        boldRows = setOf(rows.lastIndex)
    )
}

@Composable
private fun MachineryTable(report: ProjectReportOutput) {
    val rows = report.machineryItems.mapIndexed { idx, m ->
        listOf("${idx + 1}. ${m.name}", m.quantity.toString(), FormatUtils.formatInr(m.unitCost), FormatUtils.formatInr(m.totalCost))
    } + listOf(
        listOf("Total Machinery & Equipment", "", "", FormatUtils.formatInr(report.machineryItems.sumOf { it.totalCost }))
    )
    BankingLedgerTable(
        headers = listOf("Equipment Item", "Qty", "Unit Cost", "Total (₹)"),
        rows = rows,
        colWidths = listOf(180.dp, 46.dp, 100.dp, 110.dp),
        rightAlignCols = setOf(1, 2, 3),
        boldRows = setOf(rows.lastIndex)
    )
}

@Composable
private fun WorkingCapitalSummaryTable(report: ProjectReportOutput) {
    val bs1 = report.balanceSheetYears.first()
    val mpbf1 = report.cma.cma5MpbfAssessment.first()
    BankingLedgerTable(
        headers = listOf("Working Capital Item (Yr 1 Est.)", "Amount (₹)"),
        rows = listOf(
            listOf("Inventory (${report.input.inventoryDays.toInt()} days)", FormatUtils.formatInr(bs1.inventory)),
            listOf("Trade Receivables (${report.input.receivableDays.toInt()} days)", FormatUtils.formatInr(bs1.receivables)),
            listOf("Cash & Other Current Assets", FormatUtils.formatInr(bs1.cashAndBankBalance + bs1.otherCurrentAssets)),
            listOf("Total Current Assets", FormatUtils.formatInr(bs1.totalCurrentAssets)),
            listOf("Less: Creditors & Other CL", FormatUtils.formatInr(bs1.otherCurrentLiabilitiesExclBank)),
            listOf("Working Capital Gap (WCG)", FormatUtils.formatInr(mpbf1.workingCapitalGap)),
            listOf("Eligible MPBF (${report.input.mpbfMethod.displayName})", FormatUtils.formatInr(mpbf1.selectedMethodMpbf)),
            listOf("Net Working Capital (NWC)", FormatUtils.formatInr(mpbf1.actualNetWorkingCapital))
        ),
        colWidths = listOf(220.dp, 120.dp),
        rightAlignCols = setOf(1),
        boldRows = setOf(3, 5, 7)
    )
}

@Composable
private fun SalesSummaryTable(report: ProjectReportOutput) {
    BankingLedgerTable(
        headers = listOf("Metric", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5"),
        rows = listOf(
            listOf("Capacity Util. %") + report.pnlYears.map { FormatUtils.formatPercent(it.capacityUtilizationPct, 0) },
            listOf("Estimated Sales") + report.pnlYears.map { FormatUtils.formatInr(it.grossSales, false) }
        ),
        colWidths = listOf(140.dp, 95.dp, 95.dp, 95.dp, 95.dp, 95.dp),
        rightAlignCols = setOf(1, 2, 3, 4, 5),
        boldRows = setOf(1)
    )
}

@Composable
private fun ExpensesSummaryTable(report: ProjectReportOutput) {
    BankingLedgerTable(
        headers = listOf("Expense Head (₹)", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5"),
        rows = listOf(
            listOf("Raw Material / COGS") + report.pnlYears.map { FormatUtils.formatInr(it.rawMaterialCost, false) },
            listOf("Staff Salaries") + report.pnlYears.map { FormatUtils.formatInr(it.staffSalaries, false) },
            listOf("Power & Utilities") + report.pnlYears.map { FormatUtils.formatInr(it.powerAndUtilities, false) },
            listOf("Rent & Admin") + report.pnlYears.map { FormatUtils.formatInr(it.rentAndAdmin, false) },
            listOf("Selling & Misc") + report.pnlYears.map { FormatUtils.formatInr(it.sellingAndMisc, false) },
            listOf("Total Operating Exp") + report.pnlYears.map { FormatUtils.formatInr(it.totalOperatingExpenses, false) }
        ),
        colWidths = listOf(155.dp, 95.dp, 95.dp, 95.dp, 95.dp, 95.dp),
        rightAlignCols = setOf(1, 2, 3, 4, 5),
        boldRows = setOf(5)
    )
}

@Composable
private fun ProjectedPnlTable(report: ProjectReportOutput) {
    BankingLedgerTable(
        headers = listOf("P&L Line Item (Est. ₹)", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5"),
        rows = listOf(
            listOf("Gross Sales") + report.pnlYears.map { FormatUtils.formatInr(it.grossSales, false) },
            listOf("Operating Expenses") + report.pnlYears.map { FormatUtils.formatInr(it.totalOperatingExpenses, false) },
            listOf("Gross Profit") + report.pnlYears.map { FormatUtils.formatInr(it.grossProfit, false) },
            listOf("EBITDA (PBDIT)") + report.pnlYears.map { FormatUtils.formatInr(it.ebitda, false) },
            listOf("Depreciation (WDV)") + report.pnlYears.map { FormatUtils.formatInr(it.depreciation, false) },
            listOf("EBIT") + report.pnlYears.map { FormatUtils.formatInr(it.ebit, false) },
            listOf("Interest - Term Loan") + report.pnlYears.map { FormatUtils.formatInr(it.interestOnTermLoan, false) },
            listOf("Interest - OD/CC") + report.pnlYears.map { FormatUtils.formatInr(it.interestOnOdCc, false) },
            listOf("Profit Before Tax") + report.pnlYears.map { FormatUtils.formatInr(it.profitBeforeTax, false) },
            listOf("Income Tax") + report.pnlYears.map { FormatUtils.formatInr(it.incomeTax, false) },
            listOf("Net Profit (PAT)") + report.pnlYears.map { FormatUtils.formatInr(it.profitAfterTax, false) },
            listOf("Cash Accrual") + report.pnlYears.map { FormatUtils.formatInr(it.cashAccrual, false) }
        ),
        colWidths = listOf(160.dp, 95.dp, 95.dp, 95.dp, 95.dp, 95.dp),
        rightAlignCols = setOf(1, 2, 3, 4, 5),
        boldRows = setOf(0, 3, 8, 10, 11)
    )
}

@Composable
private fun ProjectedBalanceSheetTable(report: ProjectReportOutput) {
    val allBs = listOf(report.openingBalanceSheet) + report.balanceSheetYears
    BankingLedgerTable(
        headers = listOf("Balance Sheet (₹)", "Opening", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5"),
        rows = listOf(
            listOf("Net Worth (TNW)") + allBs.map { FormatUtils.formatInr(it.netWorth, false) },
            listOf("Term Liabilities") + allBs.map { FormatUtils.formatInr(it.totalTermLiabilities, false) },
            listOf("OD/CC Borrowing") + allBs.map { FormatUtils.formatInr(it.shortTermBankBorrowings, false) },
            listOf("Creditors & Other CL") + allBs.map { FormatUtils.formatInr(it.otherCurrentLiabilitiesExclBank, false) },
            listOf("Total Liab & Equity") + allBs.map { FormatUtils.formatInr(it.totalLiabilitiesAndEquity, false) },
            listOf("Net Fixed Assets") + allBs.map { FormatUtils.formatInr(it.netFixedAssets, false) },
            listOf("Inventory") + allBs.map { FormatUtils.formatInr(it.inventory, false) },
            listOf("Receivables") + allBs.map { FormatUtils.formatInr(it.receivables, false) },
            listOf("Cash & Bank") + allBs.map { FormatUtils.formatInr(it.cashAndBankBalance, false) },
            listOf("Other Current Assets") + allBs.map { FormatUtils.formatInr(it.otherCurrentAssets, false) },
            listOf("Total Assets") + allBs.map { FormatUtils.formatInr(it.totalAssets, false) }
        ),
        colWidths = listOf(155.dp, 92.dp, 92.dp, 92.dp, 92.dp, 92.dp, 92.dp),
        rightAlignCols = setOf(1, 2, 3, 4, 5, 6),
        boldRows = setOf(4, 10)
    )
}

@Composable
private fun CashFlowTable(report: ProjectReportOutput) {
    BankingLedgerTable(
        headers = listOf("Cash Flow (₹)", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5"),
        rows = listOf(
            listOf("Opening Cash") + report.cashFlowYears.map { FormatUtils.formatInr(it.openingCash, false) },
            listOf("Cash from Operations") + report.cashFlowYears.map { FormatUtils.formatInr(it.cashFromOperations, false) },
            listOf("Cash from Investing") + report.cashFlowYears.map { FormatUtils.formatInr(it.cashFromInvesting, false) },
            listOf("Cash from Financing") + report.cashFlowYears.map { FormatUtils.formatInr(it.cashFromFinancing, false) },
            listOf("Net Cash Flow") + report.cashFlowYears.map { FormatUtils.formatInr(it.netCashFlow, false) },
            listOf("Closing Cash (== BS)") + report.cashFlowYears.map { FormatUtils.formatInr(it.closingCash, false) }
        ),
        colWidths = listOf(160.dp, 95.dp, 95.dp, 95.dp, 95.dp, 95.dp),
        rightAlignCols = setOf(1, 2, 3, 4, 5),
        boldRows = setOf(4, 5)
    )
}

@Composable
private fun LoanRepaymentTable(report: ProjectReportOutput) {
    val rows = report.annualLoanSchedule.map { y ->
        listOf(
            "Year ${y.year}",
            FormatUtils.formatInr(y.openingTermLoan, false),
            FormatUtils.formatInr(y.totalTermLoanPrincipal, false),
            FormatUtils.formatInr(y.totalTermLoanInterest, false),
            FormatUtils.formatInr(y.totalClosingTermDebt, false),
            FormatUtils.formatInr(y.odSanctionedLimit, false),
            FormatUtils.formatInr(y.totalOdInterest, false)
        )
    }
    BankingLedgerTable(
        headers = listOf("Year", "Open TL", "TL Prin.", "TL Int.", "Close TL", "OD Limit", "OD Int."),
        rows = rows,
        colWidths = listOf(72.dp, 90.dp, 90.dp, 90.dp, 90.dp, 90.dp, 90.dp),
        rightAlignCols = setOf(1, 2, 3, 4, 5, 6)
    )
}

@Composable
private fun MonthlyRepaymentTable(report: ProjectReportOutput) {
    val rows = report.monthlyTermLoanSchedule.take(60).map { m ->
        listOf(
            if (m.isMoratorium) "M${m.monthNumber} (Mor.)" else "M${m.monthNumber}",
            FormatUtils.formatInr(m.openingBalance, false),
            FormatUtils.formatInr(m.principalRepaid, false),
            FormatUtils.formatInr(m.interestCharged, false),
            FormatUtils.formatInr(m.totalInstallment, false),
            FormatUtils.formatInr(m.closingBalance, false)
        )
    }
    BankingLedgerTable(
        headers = listOf("Month", "Opening", "Principal", "Interest", "Installment", "Closing"),
        rows = rows,
        colWidths = listOf(82.dp, 90.dp, 88.dp, 88.dp, 92.dp, 90.dp),
        rightAlignCols = setOf(1, 2, 3, 4, 5)
    )
}

@Composable
private fun FinancialRatiosTable(report: ProjectReportOutput) {
    BankingLedgerTable(
        headers = listOf("Financial Ratio", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5"),
        rows = listOf(
            listOf("Current Ratio") + report.ratiosYears.map { FormatUtils.formatRatio(it.currentRatio) },
            listOf("Debt-Equity Ratio") + report.ratiosYears.map { FormatUtils.formatRatio(it.debtEquityRatio) },
            listOf("TOL / TNW") + report.ratiosYears.map { FormatUtils.formatRatio(it.tolToTnwRatio) },
            listOf("DSCR") + report.ratiosYears.map { it.dscr?.let { d -> FormatUtils.formatRatio(d) } ?: "N/A" },
            listOf("Interest Coverage") + report.ratiosYears.map { it.interestCoverageRatio?.let { i -> FormatUtils.formatRatio(i) } ?: "N/A" },
            listOf("Net Profit Margin") + report.ratiosYears.map { FormatUtils.formatPercent(it.netProfitMarginPct) },
            listOf("Break-Even %") + report.ratiosYears.map { FormatUtils.formatPercent(it.breakEvenPct) }
        ),
        colWidths = listOf(155.dp, 86.dp, 86.dp, 86.dp, 86.dp, 86.dp),
        rightAlignCols = setOf(1, 2, 3, 4, 5),
        boldRows = setOf(0, 3)
    )
}

@Composable
private fun SectionEditorDialog(
    section: ReportSection,
    onSave: (String) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(section.id) { mutableStateOf(section.narrative) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Edit Section ${section.number}: ${section.title}",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    minLines = 6,
                    maxLines = 12,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("section_editor_field")
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onReset) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                        Button(
                            onClick = { onSave(draft) },
                            modifier = Modifier.testTag("section_editor_save")
                        ) { Text("Save") }
                    }
                }
            }
        }
    }
}

@Composable
private fun MachineryEditorDialog(
    items: List<MachineryItem>,
    onSave: (List<MachineryItem>) -> Unit,
    onDismiss: () -> Unit
) {
    var list by remember { mutableStateOf(items) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Edit Machinery List", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    TextButton(onClick = {
                        list = list + MachineryItem(
                            id = "custom_${System.currentTimeMillis()}",
                            name = "Additional Equipment",
                            specification = "Commercial grade",
                            quantity = 1,
                            unitCost = 50_000.0
                        )
                    }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("Add")
                    }
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier.height(320.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(list, key = { it.id }) { item ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = item.name,
                                        onValueChange = { v ->
                                            list = list.map { if (it.id == item.id) it.copy(name = v) else it }
                                        },
                                        label = { Text("Item Name") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { list = list.filterNot { it.id == item.id } }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Remove item", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    NumericInputField(
                                        label = "Qty",
                                        valueText = item.quantity.toString(),
                                        onValueChange = { q ->
                                            val qty = q.toIntOrNull()?.coerceAtLeast(1) ?: 1
                                            list = list.map { if (it.id == item.id) it.copy(quantity = qty) else it }
                                        },
                                        testTagName = "mach_qty_${item.id}",
                                        modifier = Modifier.weight(0.6f)
                                    )
                                    NumericInputField(
                                        label = "Unit Cost (₹)",
                                        valueText = item.unitCost.toLong().toString(),
                                        onValueChange = { c ->
                                            val cost = c.toDoubleOrNull() ?: 0.0
                                            list = list.map { if (it.id == item.id) it.copy(unitCost = cost) else it }
                                        },
                                        testTagName = "mach_cost_${item.id}",
                                        modifier = Modifier.weight(1.4f)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Total: ${FormatUtils.formatInr(list.sumOf { it.totalCost })}",
                        style = LedgerNumberStyle,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                        Button(onClick = { onSave(list) }) { Text("Save") }
                    }
                }
            }
        }
    }
}
