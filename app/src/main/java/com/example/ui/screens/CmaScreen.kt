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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.billing.ReportPackageTier
import com.example.engine.FormatUtils
import com.example.model.MpbfMethod
import com.example.model.ProjectReportOutput
import com.example.ui.components.BankingLedgerTable
import com.example.ui.components.KpiMetricTile
import com.example.ui.components.PayAndDownloadBanner
import com.example.ui.components.PreviewWatermarkOverlay
import com.example.ui.components.ValidationAuditBanner
import com.example.viewmodel.AppTab
import com.example.viewmodel.ExportKind
import com.example.viewmodel.LoanReportUiState
import com.example.viewmodel.LoanReportViewModel

@Composable
fun CmaScreen(
    state: LoanReportUiState,
    viewModel: LoanReportViewModel,
    onExportCmaPdf: () -> Unit,
    modifier: Modifier = Modifier
) {
    val report = state.report
    var selectedTabIndex by remember { mutableIntStateOf(0) }

    val cmaTabs = listOf(
        "CMA 1",
        "CMA 2",
        "CMA 3",
        "CMA 4",
        "CMA 5 (MPBF)",
        "CMA 6",
        "Ratios"
    )

    val isCmaUnlocked = state.canExportKind(ExportKind.CMA_PDF)

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header + Schedule Selector Pills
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Assessment,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = if (isCmaUnlocked) "CMA Analysis (CMA 1 – 6)" else "CMA Preview (CMA 1 – 6)",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = if (isCmaUnlocked) "Unlocked • Linked to projected P&L, Balance Sheet & Cash Flow" else "PREVIEW – PAYMENT REQUIRED to export final CMA PDF",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Button(
                            onClick = {
                                if (isCmaUnlocked) {
                                    onExportCmaPdf()
                                } else {
                                    viewModel.openCheckoutForCurrentReport(ReportPackageTier.WITH_CMA)
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("cma_export_pdf_button")
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isCmaUnlocked) "CMA PDF" else "Pay & Unlock")
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        cmaTabs.forEachIndexed { idx, label ->
                            FilterChip(
                                selected = selectedTabIndex == idx,
                                onClick = { selectedTabIndex = idx },
                                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.testTag("cma_tab_$idx")
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                PayAndDownloadBanner(
                    activeReport = state.activeSavedReport,
                    pricing = state.pricingConfig,
                    onPayClick = { viewModel.openCheckoutForCurrentReport(ReportPackageTier.WITH_CMA) },
                    onDownloadClick = { viewModel.selectTab(AppTab.EXPORT) }
                )

                ValidationAuditBanner(findings = report.validationFindings)

                when (selectedTabIndex) {
                    0 -> Cma1Section(report)
                    1 -> Cma2Section(report)
                    2 -> Cma3Section(report)
                    3 -> Cma4Section(report)
                    4 -> Cma5Section(report, onChangeMethod = { viewModel.updateMpbfMethod(it) })
                    5 -> Cma6Section(report)
                    6 -> RatiosSection(report)
                }

                Spacer(Modifier.height(16.dp))
            }
        }

        PreviewWatermarkOverlay(visible = !isCmaUnlocked)
    }
}

@Composable
private fun CmaScheduleCard(
    badge: String,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(color = MaterialTheme.colorScheme.secondary, shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}

@Composable
private fun Cma1Section(report: ProjectReportOutput) {
    CmaScheduleCard(
        badge = "CMA 1",
        title = "Existing & Proposed Bank Facilities",
        subtitle = "Summary of existing borrowings and proposed Term Loan / OD-CC credit limits with indicative modeling interest rates."
    ) {
        val rows = report.cma.cma1Facilities.map { row ->
            listOf(
                row.facilityName,
                row.institution,
                FormatUtils.formatInr(row.existingLimit, false),
                FormatUtils.formatInr(row.proposedLimit, false),
                FormatUtils.formatInr(row.totalLimit, false),
                FormatUtils.formatPercent(row.interestRatePct, 2),
                row.repaymentTerms
            )
        }
        BankingLedgerTable(
            headers = listOf("Facility", "Bank", "Existing", "Proposed", "Total (₹)", "Rate", "Terms / Utilization"),
            rows = rows,
            colWidths = listOf(165.dp, 120.dp, 92.dp, 96.dp, 96.dp, 68.dp, 195.dp),
            rightAlignCols = setOf(2, 3, 4, 5)
        )
    }
}

@Composable
private fun Cma2Section(report: ProjectReportOutput) {
    val ops = report.cma.cma2OperatingStatement
    CmaScheduleCard(
        badge = "CMA 2",
        title = "Operating Statement (Projected, ₹)",
        subtitle = "Linked directly to Projected P&L — Sales, Operating Costs, Gross Profit, EBITDA, Interest, Depreciation, Tax & Net Profit."
    ) {
        BankingLedgerTable(
            headers = listOf("Operating Statement (₹)", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5"),
            rows = listOf(
                listOf("Gross Sales") + ops.map { FormatUtils.formatInr(it.grossSales, false) },
                listOf("Raw Material / COGS") + ops.map { FormatUtils.formatInr(it.rawMaterialCost, false) },
                listOf("Direct Wages & Power") + ops.map { FormatUtils.formatInr(it.staffSalaries + it.powerAndUtilities, false) },
                listOf("Gross Profit") + ops.map { FormatUtils.formatInr(it.grossProfit, false) },
                listOf("Admin & Selling Exp.") + ops.map { FormatUtils.formatInr(it.rentAndAdmin + it.sellingAndMisc, false) },
                listOf("EBITDA (PBDIT)") + ops.map { FormatUtils.formatInr(it.ebitda, false) },
                listOf("Depreciation (WDV)") + ops.map { FormatUtils.formatInr(it.depreciation, false) },
                listOf("EBIT") + ops.map { FormatUtils.formatInr(it.ebit, false) },
                listOf("Interest - Term Loan") + ops.map { FormatUtils.formatInr(it.interestOnTermLoan, false) },
                listOf("Interest - OD/CC") + ops.map { FormatUtils.formatInr(it.interestOnOdCc, false) },
                listOf("Profit Before Tax") + ops.map { FormatUtils.formatInr(it.profitBeforeTax, false) },
                listOf("Income Tax") + ops.map { FormatUtils.formatInr(it.incomeTax, false) },
                listOf("Net Profit (PAT)") + ops.map { FormatUtils.formatInr(it.profitAfterTax, false) }
            ),
            colWidths = listOf(165.dp, 95.dp, 95.dp, 95.dp, 95.dp, 95.dp),
            rightAlignCols = setOf(1, 2, 3, 4, 5),
            boldRows = setOf(0, 3, 5, 10, 12)
        )
    }
}

@Composable
private fun Cma3Section(report: ProjectReportOutput) {
    val bs = report.cma.cma3BalanceSheetAnalysis
    CmaScheduleCard(
        badge = "CMA 3",
        title = "Analysis of Balance Sheet (₹)",
        subtitle = "Classification of Current Liabilities, Term Liabilities, Total Outside Liabilities (TOL), Tangible Net Worth (TNW), Fixed & Current Assets."
    ) {
        BankingLedgerTable(
            headers = listOf("Balance Sheet Analysis", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5"),
            rows = listOf(
                listOf("Short-Term Bank (OD/CC)") + bs.map { FormatUtils.formatInr(it.shortTermBankBorrowings, false) },
                listOf("Creditors & Other CL") + bs.map { FormatUtils.formatInr(it.otherCurrentLiabilitiesExclBank, false) },
                listOf("Total Current Liabilities") + bs.map { FormatUtils.formatInr(it.totalCurrentLiabilities, false) },
                listOf("Term Liabilities") + bs.map { FormatUtils.formatInr(it.totalTermLiabilities, false) },
                listOf("Total Outside Liab (TOL)") + bs.map { FormatUtils.formatInr(it.totalOutsideLiabilities, false) },
                listOf("Tangible Net Worth (TNW)") + bs.map { FormatUtils.formatInr(it.netWorth, false) },
                listOf("Total Liabilities") + bs.map { FormatUtils.formatInr(it.totalLiabilitiesAndEquity, false) },
                listOf("Total Current Assets") + bs.map { FormatUtils.formatInr(it.totalCurrentAssets, false) },
                listOf("Net Fixed Assets") + bs.map { FormatUtils.formatInr(it.netFixedAssets, false) },
                listOf("Total Assets") + bs.map { FormatUtils.formatInr(it.totalAssets, false) }
            ),
            colWidths = listOf(165.dp, 95.dp, 95.dp, 95.dp, 95.dp, 95.dp),
            rightAlignCols = setOf(1, 2, 3, 4, 5),
            boldRows = setOf(2, 4, 5, 6, 9)
        )
    }
}

@Composable
private fun Cma4Section(report: ProjectReportOutput) {
    val bs = report.cma.cma4CurrentAssetsLiabilities
    CmaScheduleCard(
        badge = "CMA 4",
        title = "Comparative Current Assets & Liabilities (₹)",
        subtitle = "Holding norms: Inventory ${report.input.inventoryDays.toInt()}d • Receivables ${report.input.receivableDays.toInt()}d • Payables ${report.input.payableDays.toInt()}d"
    ) {
        BankingLedgerTable(
            headers = listOf("Current Assets / Liab", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5"),
            rows = listOf(
                listOf("Inventory") + bs.map { FormatUtils.formatInr(it.inventory, false) },
                listOf("Trade Receivables") + bs.map { FormatUtils.formatInr(it.receivables, false) },
                listOf("Cash & Bank Balance") + bs.map { FormatUtils.formatInr(it.cashAndBankBalance, false) },
                listOf("Other Current Assets") + bs.map { FormatUtils.formatInr(it.otherCurrentAssets, false) },
                listOf("Total Current Assets") + bs.map { FormatUtils.formatInr(it.totalCurrentAssets, false) },
                listOf("Sundry Creditors") + bs.map { FormatUtils.formatInr(it.sundryCreditors, false) },
                listOf("Other Current Liab.") + bs.map { FormatUtils.formatInr(it.otherCurrentLiabilities, false) },
                listOf("OD/CC Bank Borrowings") + bs.map { FormatUtils.formatInr(it.shortTermBankBorrowings, false) },
                listOf("Total Current Liab.") + bs.map { FormatUtils.formatInr(it.totalCurrentLiabilities, false) }
            ),
            colWidths = listOf(165.dp, 95.dp, 95.dp, 95.dp, 95.dp, 95.dp),
            rightAlignCols = setOf(1, 2, 3, 4, 5),
            boldRows = setOf(4, 8)
        )
    }
}

@Composable
private fun Cma5Section(
    report: ProjectReportOutput,
    onChangeMethod: (MpbfMethod) -> Unit
) {
    val mpbf = report.cma.cma5MpbfAssessment
    val yr1 = mpbf.first()

    CmaScheduleCard(
        badge = "CMA 5",
        title = "MPBF & Working Capital Assessment",
        subtitle = "Switch between Nayak Committee Turnover Method and Tandon Committee Method I & II."
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MpbfMethod.entries.forEach { method ->
                FilterChip(
                    selected = report.input.mpbfMethod == method,
                    onClick = { onChangeMethod(method) },
                    label = { Text(method.displayName, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("mpbf_method_${method.name.lowercase()}")
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = report.input.mpbfMethod.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(10.dp)
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricTile(
                label = "Yr 1 MPBF Eligible",
                value = FormatUtils.formatInrCompact(yr1.selectedMethodMpbf),
                subtitle = "Proposed: ${FormatUtils.formatInrCompact(yr1.proposedBankFinance)}",
                accentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            KpiMetricTile(
                label = "Yr 1 Drawing Power",
                value = FormatUtils.formatInrCompact(yr1.totalDrawingPower),
                subtitle = "Effective: ${FormatUtils.formatInrCompact(yr1.effectiveDrawingLimit)}",
                accentColor = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.weight(1f)
            )
        }

        BankingLedgerTable(
            headers = listOf("MPBF Computation (₹)", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5"),
            rows = listOf(
                listOf("Projected Sales") + mpbf.map { FormatUtils.formatInr(it.projectedSales, false) },
                listOf("Total Current Assets") + mpbf.map { FormatUtils.formatInr(it.totalCurrentAssets, false) },
                listOf("Less: OCL (Excl. Bank)") + mpbf.map { FormatUtils.formatInr(it.otherCurrentLiabilities, false) },
                listOf("Working Capital Gap") + mpbf.map { FormatUtils.formatInr(it.workingCapitalGap, false) },
                listOf("Actual Net Working Cap.") + mpbf.map { FormatUtils.formatInr(it.actualNetWorkingCapital, false) },
                listOf("Turnover MPBF (20%)") + mpbf.map { FormatUtils.formatInr(it.turnoverEligibleBankFinance20Pct, false) },
                listOf("Tandon Method I MPBF") + mpbf.map { FormatUtils.formatInr(it.tandon1Mpbf, false) },
                listOf("Tandon Method II MPBF") + mpbf.map { FormatUtils.formatInr(it.tandon2Mpbf, false) },
                listOf("Selected Method MPBF") + mpbf.map { FormatUtils.formatInr(it.selectedMethodMpbf, false) },
                listOf("Proposed OD/CC Limit") + mpbf.map { FormatUtils.formatInr(it.proposedBankFinance, false) },
                listOf("Paid Stock (Inv - Cred)") + mpbf.map { FormatUtils.formatInr(it.paidStock, false) },
                listOf("DP on Stock (${(100 - report.input.stockMarginPct).toInt()}%)") + mpbf.map { FormatUtils.formatInr(it.dpOnStock, false) },
                listOf("DP on Debtors (${(100 - report.input.debtorMarginPct).toInt()}%)") + mpbf.map { FormatUtils.formatInr(it.dpOnReceivables, false) },
                listOf("Total Drawing Power") + mpbf.map { FormatUtils.formatInr(it.totalDrawingPower, false) }
            ),
            colWidths = listOf(175.dp, 95.dp, 95.dp, 95.dp, 95.dp, 95.dp),
            rightAlignCols = setOf(1, 2, 3, 4, 5),
            boldRows = setOf(3, 8, 13)
        )
    }
}

@Composable
private fun Cma6Section(report: ProjectReportOutput) {
    val ff = report.cma.cma6FundFlowStatement
    CmaScheduleCard(
        badge = "CMA 6",
        title = "Fund Flow Statement (₹)",
        subtitle = "Long-Term Sources vs. Long-Term Uses — Long-Term Surplus/Deficit reconciles identically with Net Change in Working Capital."
    ) {
        BankingLedgerTable(
            headers = listOf("Fund Flow Statement", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5"),
            rows = listOf(
                listOf("Net Profit After Tax") + ff.map { FormatUtils.formatInr(it.netProfitAfterTax, false) },
                listOf("Add: Depreciation") + ff.map { FormatUtils.formatInr(it.depreciation, false) },
                listOf("Total Long-Term Sources") + ff.map { FormatUtils.formatInr(it.totalLongTermSources, false) },
                listOf("Repayment of Term Loan") + ff.map { FormatUtils.formatInr(it.repaymentOfTermLoan, false) },
                listOf("Proprietor Drawings") + ff.map { FormatUtils.formatInr(it.proprietorDrawings, false) },
                listOf("Total Long-Term Uses") + ff.map { FormatUtils.formatInr(it.totalLongTermUses, false) },
                listOf("Long-Term Surplus/(Def.)") + ff.map { FormatUtils.formatInr(it.longTermSurplusDeficit, false) },
                listOf("Inc. in Current Assets") + ff.map { FormatUtils.formatInr(it.increaseInCurrentAssets, false) },
                listOf("Inc. in OCL (Excl. Bank)") + ff.map { FormatUtils.formatInr(it.increaseInCurrentLiabilitiesExclBank, false) },
                listOf("Inc. in Short-Term Bank") + ff.map { FormatUtils.formatInr(it.increaseInShortTermBankBorrowing, false) },
                listOf("Net Change in WC") + ff.map { FormatUtils.formatInr(it.netChangeInWorkingCapital, false) }
            ),
            colWidths = listOf(175.dp, 95.dp, 95.dp, 95.dp, 95.dp, 95.dp),
            rightAlignCols = setOf(1, 2, 3, 4, 5),
            boldRows = setOf(2, 5, 6, 10)
        )
    }
}

@Composable
private fun RatiosSection(report: ProjectReportOutput) {
    val yr1 = report.ratiosYears.first()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricTile(
                label = "Avg DSCR",
                value = report.averageDscr?.let { FormatUtils.formatRatio(it) } ?: "N/A",
                subtitle = "Debt Service Cover",
                accentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            KpiMetricTile(
                label = "Avg Current Ratio",
                value = FormatUtils.formatRatio(report.averageCurrentRatio),
                subtitle = "Liquidity Norm ≥ 1.33x",
                accentColor = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricTile(
                label = "Avg Debt-Equity",
                value = FormatUtils.formatRatio(report.averageDebtEquity),
                subtitle = "Term Debt / TNW",
                accentColor = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.weight(1f)
            )
            KpiMetricTile(
                label = "Avg TOL / TNW",
                value = FormatUtils.formatRatio(report.averageTolTnw),
                subtitle = "Leverage Norm ≤ 3.0x",
                accentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricTile(
                label = "Yr 1 Interest Cover",
                value = yr1.interestCoverageRatio?.let { FormatUtils.formatRatio(it) } ?: "N/A",
                subtitle = "EBIT / Total Interest",
                accentColor = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.weight(1f)
            )
            KpiMetricTile(
                label = "Yr 1 Break-Even",
                value = FormatUtils.formatPercent(yr1.breakEvenPct),
                subtitle = FormatUtils.formatInrCompact(yr1.breakEvenSales),
                accentColor = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.weight(1f)
            )
        }

        CmaScheduleCard(
            badge = "RATIOS",
            title = "5-Year Banking Appraisal Ratios",
            subtitle = "All ratios computed deterministically from projected P&L, Balance Sheet, and CMA schedules."
        ) {
            BankingLedgerTable(
                headers = listOf("Ratio / Indicator", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5"),
                rows = listOf(
                    listOf("Current Ratio") + report.ratiosYears.map { FormatUtils.formatRatio(it.currentRatio) },
                    listOf("Debt-Equity Ratio") + report.ratiosYears.map { FormatUtils.formatRatio(it.debtEquityRatio) },
                    listOf("TOL / TNW") + report.ratiosYears.map { FormatUtils.formatRatio(it.tolToTnwRatio) },
                    listOf("DSCR") + report.ratiosYears.map { it.dscr?.let { d -> FormatUtils.formatRatio(d) } ?: "N/A" },
                    listOf("Interest Coverage") + report.ratiosYears.map { it.interestCoverageRatio?.let { i -> FormatUtils.formatRatio(i) } ?: "N/A" },
                    listOf("Working Capital Gap (₹)") + report.ratiosYears.map { FormatUtils.formatInr(it.workingCapitalGap, false) },
                    listOf("Net Working Cap. (₹)") + report.ratiosYears.map { FormatUtils.formatInr(it.netWorkingCapital, false) },
                    listOf("Drawing Power (₹)") + report.ratiosYears.map { it.drawingPower?.let { dp -> FormatUtils.formatInr(dp, false) } ?: "N/A" },
                    listOf("Gross Profit Margin") + report.ratiosYears.map { FormatUtils.formatPercent(it.grossProfitMarginPct) },
                    listOf("EBITDA Margin") + report.ratiosYears.map { FormatUtils.formatPercent(it.ebitdaMarginPct) },
                    listOf("Net Profit Margin") + report.ratiosYears.map { FormatUtils.formatPercent(it.netProfitMarginPct) },
                    listOf("Break-Even %") + report.ratiosYears.map { FormatUtils.formatPercent(it.breakEvenPct) }
                ),
                colWidths = listOf(165.dp, 92.dp, 92.dp, 92.dp, 92.dp, 92.dp),
                rightAlignCols = setOf(1, 2, 3, 4, 5),
                boldRows = setOf(0, 3, 7)
            )
        }
    }
}
