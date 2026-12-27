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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.engine.BreakEvenCalculator
import com.example.engine.BreakEvenReport
import com.example.engine.CmaFormTable
import com.example.engine.CmaRatioBenchmarks
import com.example.engine.DetailedCmaBuilder
import com.example.engine.DetailedPnLBuilder
import com.example.engine.DetailedPnLStatement
import com.example.engine.FinancialRatioAnalysisReport
import com.example.engine.FormatUtils
import com.example.engine.SensitivityAnalysisCalculator
import com.example.engine.SensitivityAnalysisReport
import com.example.model.MpbfMethod
import com.example.model.ProjectReportOutput
import com.example.ui.components.BankingLedgerTable
import com.example.ui.components.BreakEvenBreakdownCard
import com.example.ui.components.FinancialRatioAnalysisCard
import com.example.ui.components.KpiMetricTile
import com.example.ui.components.PendingPaymentRecoveryBanner
import com.example.ui.components.PreviewWatermarkOverlay
import com.example.ui.components.SensitivityAnalysisModuleCard
import com.example.viewmodel.ExportKind
import com.example.viewmodel.LoanReportUiState
import com.example.viewmodel.LoanReportViewModel

private val CmaForm1ColWidths = listOf(185.dp, 125.dp, 96.dp, 98.dp, 98.dp, 72.dp, 225.dp)

private sealed interface CmaScheduleTab {
    val label: String
    data class CmaForm(val formIndex: Int, val table: CmaFormTable) : CmaScheduleTab {
        override val label: String = table.shortTabLabel
    }
    data class DetailedPnL(val statement: DetailedPnLStatement) : CmaScheduleTab {
        override val label: String = "Detailed P&L"
    }
    data class BreakEven(val report: BreakEvenReport) : CmaScheduleTab {
        override val label: String = "Break-Even (BEP)"
    }
    data class RatioAnalysis(val analysis: FinancialRatioAnalysisReport) : CmaScheduleTab {
        override val label: String = "Ratio Analysis"
    }
    data class Sensitivity(val report: SensitivityAnalysisReport) : CmaScheduleTab {
        override val label: String = "Sensitivity"
    }
}

@Composable
fun CmaScreen(
    state: LoanReportUiState,
    viewModel: LoanReportViewModel,
    openSensitivitySignal: Int = 0,
    modifier: Modifier = Modifier
) {
    val report = state.report
    val cmaBundle = remember(report) { DetailedCmaBuilder.build(report) }
    val detailedPnl = remember(report) { DetailedPnLBuilder.build(report) }
    val breakEvenReport = remember(report) { BreakEvenCalculator.calculate(report) }
    val ratioAnalysis = remember(report) { CmaRatioBenchmarks.buildComprehensiveAnalysis(report) }
    val sensitivityReport = remember(report, breakEvenReport) {
        SensitivityAnalysisCalculator.analyze(report, precomputedBep = breakEvenReport)
    }
    val tabs = remember(cmaBundle, detailedPnl, breakEvenReport, ratioAnalysis, sensitivityReport) {
        buildList<CmaScheduleTab> {
            cmaBundle.allForms.forEachIndexed { idx, form ->
                add(CmaScheduleTab.CmaForm(formIndex = idx, table = form))
                // Place Detailed P&L, Ratio Analysis, Break-Even (BEP), and Sensitivity right beside Form II
                if (idx == 1) {
                    add(CmaScheduleTab.DetailedPnL(detailedPnl))
                    add(CmaScheduleTab.RatioAnalysis(ratioAnalysis))
                    add(CmaScheduleTab.BreakEven(breakEvenReport))
                    add(CmaScheduleTab.Sensitivity(sensitivityReport))
                }
            }
        }
    }
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val safeSelectedIdx = selectedTabIndex.coerceIn(0, tabs.lastIndex)
    val listState = rememberLazyListState()
    val isCmaUnlocked = state.canExportKind(ExportKind.CMA_PDF)

    LaunchedEffect(openSensitivitySignal) {
        if (openSensitivitySignal > 0) {
            val sensIdx = tabs.indexOfFirst { it is CmaScheduleTab.Sensitivity }
            if (sensIdx >= 0) selectedTabIndex = sensIdx
        }
    }

    LaunchedEffect(safeSelectedIdx) {
        listState.scrollToItem(0)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header + Full-Form Detailed CMA & Detailed P&L Selector Pills
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Assessment,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = "Full-Form CMA & P&L",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "${report.projectionYears}-Year CMA Forms I–VII, P&L, Ratios, BEP & Sensitivity",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        tabs.forEachIndexed { idx, tab ->
                            FilterChip(
                                selected = safeSelectedIdx == idx,
                                onClick = { selectedTabIndex = idx },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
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

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (!LoanReportUiState.FREE_FOR_ALL_MODE && state.pendingOrders.isNotEmpty()) {
                    item(key = "cma_pending_recovery") {
                        PendingPaymentRecoveryBanner(
                            pendingOrders = state.pendingOrders,
                            isRecovering = state.isRecoveringPayment,
                            onRecoverClick = { order -> viewModel.recoverPendingOrder(order) }
                        )
                    }
                }

                when (val activeTab = tabs[safeSelectedIdx]) {
                    is CmaScheduleTab.DetailedPnL -> {
                        item(key = "cma_detailed_pnl") {
                            DetailedPnLCard(
                                projectionYears = report.projectionYears,
                                statement = activeTab.statement
                            )
                        }
                    }
                    is CmaScheduleTab.RatioAnalysis -> {
                        item(key = "cma_ratio_analysis") {
                            FinancialRatioAnalysisCard(
                                report = report,
                                analysis = activeTab.analysis
                            )
                        }
                    }
                    is CmaScheduleTab.BreakEven -> {
                        item(key = "cma_break_even_bep") {
                            BreakEvenBreakdownCard(bepReport = activeTab.report)
                        }
                    }
                    is CmaScheduleTab.Sensitivity -> {
                        item(key = "cma_sensitivity_analysis") {
                            SensitivityAnalysisModuleCard(
                                report = report,
                                sensitivityReport = activeTab.report
                            )
                        }
                    }
                    is CmaScheduleTab.CmaForm -> {
                        if (activeTab.formIndex == 4) {
                            item(key = "cma_form_5_mpbf") {
                                Cma5MpbfDetailedSection(
                                    report = report,
                                    table = activeTab.table,
                                    onChangeMethod = { viewModel.updateMpbfMethod(it) }
                                )
                            }
                        } else {
                            item(key = "cma_form_${activeTab.formIndex}") {
                                DetailedCmaFormCard(
                                    table = activeTab.table,
                                    colWidths = if (activeTab.formIndex == 0) {
                                        CmaForm1ColWidths
                                    } else {
                                        timeSeriesColWidths(activeTab.table.headers.size)
                                    }
                                )
                            }
                        }
                    }
                }

                item(key = "cma_bottom_spacer") {
                    Spacer(Modifier.height(16.dp))
                }
            }
        }

        PreviewWatermarkOverlay(visible = !isCmaUnlocked)
    }
}

private fun timeSeriesColWidths(totalCols: Int): List<Dp> {
    val dataCols = (totalCols - 1).coerceAtLeast(1)
    return listOf(205.dp) + List(dataCols) { 98.dp }
}

@Composable
private fun DetailedPnLCard(
    projectionYears: Int,
    statement: DetailedPnLStatement
) {
    val dataCols = (statement.headers.size - 1).coerceAtLeast(1)
    val colWidths = remember(dataCols) { listOf(215.dp) + List(dataCols) { 98.dp } }
    val rows = remember(statement) { statement.toStringRows() }
    val boldRows = remember(statement) { statement.boldRowIndices() }
    val sectionRows = remember(statement) { statement.sectionHeaderIndices() }
    val summary = statement.summary

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cma_detailed_pnl_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = "P&L",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = "Detailed Profit & Loss Statement",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = statement.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PnLSummaryTile(
                    label = "${projectionYears}-Yr Total Sales",
                    value = FormatUtils.formatInrCompact(summary.cumulativeSales),
                    highlighted = true,
                    modifier = Modifier.weight(1f)
                )
                PnLSummaryTile(
                    label = "${projectionYears}-Yr Net Profit (PAT)",
                    value = FormatUtils.formatInrCompact(summary.cumulativePat),
                    highlighted = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PnLSummaryTile(
                    label = "Avg EBITDA Margin",
                    value = FormatUtils.formatPercent(summary.averageEbitdaMarginPct, 1),
                    highlighted = false,
                    modifier = Modifier.weight(1f)
                )
                PnLSummaryTile(
                    label = "Avg Net Margin",
                    value = FormatUtils.formatPercent(summary.averageNetMarginPct, 1),
                    highlighted = false,
                    modifier = Modifier.weight(1f)
                )
            }

            BankingLedgerTable(
                headers = statement.headers,
                rows = rows,
                colWidths = colWidths,
                rightAlignCols = statement.rightAlignCols,
                boldRows = boldRows,
                sectionHeaderRows = sectionRows
            )
        }
    }
}

@Composable
private fun PnLSummaryTile(
    label: String,
    value: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        },
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (highlighted) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
        }
    }
}

@Composable
private fun DetailedCmaFormCard(
    table: CmaFormTable,
    colWidths: List<Dp>,
    headerExtra: (@Composable () -> Unit)? = null
) {
    val stringRows = remember(table) { table.toStringRows() }
    val boldRows = remember(table) { table.boldRowIndices() }
    val sectionRows = remember(table) { table.sectionHeaderIndices() }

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
                        text = table.formCode,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = table.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = table.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            headerExtra?.invoke()
            BankingLedgerTable(
                headers = table.headers,
                rows = stringRows,
                colWidths = colWidths,
                rightAlignCols = table.rightAlignCols,
                boldRows = boldRows,
                sectionHeaderRows = sectionRows
            )
        }
    }
}

@Composable
private fun Cma5MpbfDetailedSection(
    report: ProjectReportOutput,
    table: CmaFormTable,
    onChangeMethod: (MpbfMethod) -> Unit
) {
    val yr1 = report.cma.cma5MpbfAssessment.first()
    DetailedCmaFormCard(
        table = table,
        colWidths = timeSeriesColWidths(table.headers.size),
        headerExtra = {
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
        }
    )
}
