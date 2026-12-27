package com.example.export

import com.example.engine.BreakEvenReport
import com.example.engine.CmaFormTable
import com.example.engine.CmaRatioBenchmarks
import com.example.engine.DetailedCmaBuilder
import com.example.engine.DscrCashFlowCalculator
import com.example.engine.DscrCashFlowReport
import com.example.engine.FormatUtils
import com.example.engine.FullDetailedCmaBundle
import com.example.engine.RatioStatus
import com.example.engine.SensitivityAnalysisCalculator
import com.example.model.ConsultantProfile
import com.example.model.LoanType
import com.example.model.ProjectReportOutput
import java.io.OutputStream
import java.util.Locale

/**
 * Generates a dedicated Bank-Ready CMA Analysis & Dashboard Analytics PDF (Charts + CMA 1–6 + Ratios).
 */
object PdfCmaExporter {

    fun export(
        report: ProjectReportOutput,
        consultant: ConsultantProfile,
        outputStream: OutputStream,
        watermarkText: String? = null
    ): Int {
        val bizName = report.input.applicantBusinessName.ifBlank { "Proposed ${report.template.name} Enterprise" }
        val writer = PdfReportWriter(
            headerTitle = "Full-Form Detailed CMA Report (Forms I – VII)",
            applicantName = bizName,
            generatedDate = report.generatedDateLabel,
            watermarkText = watermarkText
        )

        val facilitySummary = when (report.input.loanType) {
            LoanType.TERM_LOAN -> "Proposed Term Loan: ${FormatUtils.formatInr(report.meansOfFinance.proposedTermLoan)} @ ${FormatUtils.formatPercent(report.effectiveTermLoanRate, 2)} p.a."
            LoanType.OD_CC -> "Proposed OD/CC Sanctioned Limit: ${FormatUtils.formatInr(report.meansOfFinance.proposedOdCcLimit)} (Assumed Utilized: ${FormatUtils.formatInr(report.meansOfFinance.assumedOdCcUtilized)}) @ ${FormatUtils.formatPercent(report.effectiveOdRate, 2)} p.a."
            LoanType.BOTH -> "Term Loan: ${FormatUtils.formatInr(report.meansOfFinance.proposedTermLoan)} + OD/CC Limit: ${FormatUtils.formatInr(report.meansOfFinance.proposedOdCcLimit)} (Total Exposure: ${FormatUtils.formatInr(report.meansOfFinance.totalBankExposure)})"
        }

        val health = CmaRatioBenchmarks.evaluate(report)
        val kpis = listOf(
            "Total Bank Exposure" to FormatUtils.formatInr(report.meansOfFinance.totalBankExposure),
            "Year 1 Projected Revenue" to FormatUtils.formatInr(report.pnlYears.first().grossSales),
            "CMA Bankability Score" to "${health.acceptableCount}/${health.totalApplicableCount} Acceptable (${health.healthScorePct}%)",
            "Average DSCR" to (report.averageDscr?.let { FormatUtils.formatRatio(it) } ?: "N/A (OD/CC)"),
            "Average Current Ratio" to FormatUtils.formatRatio(report.averageCurrentRatio),
            "Average TOL / TNW" to FormatUtils.formatRatio(report.averageTolTnw)
        )

        val submittedToText = listOf(report.input.submittedToBank, report.input.bankBranchName)
            .filter { it.isNotBlank() }
            .joinToString(" — ")
        writer.drawCoverPage(
            documentBadge = "Project Report Pro • Full-Form Detailed CMA Data (RBI Format)",
            mainTitle = "Full-Form Detailed CMA Report",
            businessName = bizName,
            industryName = report.template.name,
            facilitySummary = facilitySummary,
            kpis = kpis,
            consultant = consultant,
            submittedTo = submittedToText,
            loanScheme = report.input.loanSchemeName,
            location = report.input.projectLocation.ifBlank { report.input.businessAddress },
            proprietorName = report.input.proprietorName
        )

        writer.startNewPage(false)
        val cfDscr = DscrCashFlowCalculator.calculate(report)
        appendCmaDashboardAnalytics(writer, report, precomputedHealth = health, precomputedDscr = cfDscr)
        appendCmaTables(writer, report, includeFullOperatingAndBs = true, precomputedCfDscr = cfDscr)

        return writer.writeTo(outputStream)
    }

    /**
     * Renders the visual CMA Dashboard Analytics section:
     * - Overall Bankability Health Banner & Gathered Project Data Summary
     * - DSCR (or ICR for OD/CC) Bar Chart with Banking Benchmark Line
     * - Current Ratio Liquidity Chart with 1.33x MSME Norm Line
     * - Leverage Deleveraging Chart (Debt-Equity vs. TOL/TNW)
     * - Complete MSME Banking Benchmark Compliance Matrix Table
     */
    fun appendCmaDashboardAnalytics(
        writer: PdfReportWriter,
        report: ProjectReportOutput,
        precomputedBep: BreakEvenReport? = null,
        precomputedHealth: com.example.engine.CmaHealthSummary? = null,
        precomputedDscr: DscrCashFlowReport? = null
    ) {
        val health = precomputedHealth ?: CmaRatioBenchmarks.evaluate(report)
        val ratioAnalysis = CmaRatioBenchmarks.buildComprehensiveAnalysis(report, precomputedHealth = health)
        val evalById = health.evaluations.associateBy { it.id }
        val yrLabels = report.ratiosYears.map { "Yr ${it.year}" }
        val bizName = report.input.applicantBusinessName.ifBlank { "Proposed ${report.template.name} Enterprise" }

        writer.drawSectionHeading(null, "CMA Dashboard Analytics & Bank Appraisal Ratio Summary")

        val healthTitle = if (health.allAcceptable) {
            "BANKABLE CMA PROFILE — ALL ${health.acceptableCount}/${health.totalApplicableCount} RATIOS IN ACCEPTABLE RANGE (${health.healthScorePct}%)"
        } else {
            "CMA CREDIT HEALTH CHECK — ${health.acceptableCount}/${health.totalApplicableCount} RATIOS IN ACCEPTABLE RANGE"
        }
        val n = report.projectionYears
        val healthDetail = "Applicant: $bizName  |  Industry: ${report.template.name}  |  Loan: ${FormatUtils.formatInr(report.input.loanAmountRequired)} (${report.input.loanType.shortLabel}, ${n} Yrs)  |  Year 1 Projected Revenue: ${FormatUtils.formatInr(report.pnlYears.first().grossSales)}  |  Year $n Revenue: ${FormatUtils.formatInr(report.pnlYears.last().grossSales)}"
        writer.drawCalloutBox(
            title = healthTitle,
            message = healthDetail,
            isWarning = !health.allAcceptable
        )

        // Core Bank Appraisal Summary Strip: Current Ratio, Quick Ratio, Debt-Equity, Return on Investment (ROI)
        writer.drawMetricCardsRow(
            metrics = listOf(
                "Current Ratio (Avg)" to ratioAnalysis.currentRatio.formattedAverage,
                "Quick Ratio (Avg)" to ratioAnalysis.quickRatio.formattedAverage,
                "Debt-Equity (Avg)" to ratioAnalysis.debtEquityRatio.formattedAverage,
                "Avg Annual ROI" to ratioAnalysis.roiMetric.formattedAverage
            ),
            accentColor = PdfReportWriter.COLOR_NAVY
        )
        val paybackLabel = ratioAnalysis.paybackPeriodYears?.let { "${FormatUtils.formatDecimal(it)} Years" } ?: "N/A"
        writer.drawCalloutBox(
            title = "Bank Appraisal Ratio & Return on Investment (ROI) Summary",
            message = "${ratioAnalysis.appraisalSummary} Avg ROCE: ${FormatUtils.formatPercent(ratioAnalysis.averageRocePct, 1)}  •  Avg ROE (RONW): ${FormatUtils.formatPercent(ratioAnalysis.averageRoePct, 1)}  •  Est. Cash Payback: $paybackLabel.",
            isWarning = !health.allAcceptable
        )

        // Chart 1: DSCR (or ICR when OD/CC-only)
        val dscrEval = evalById["dscr"]
        val icrEval = evalById["icr"]
        if (dscrEval != null) {
            writer.drawCmaRatioBenchmarkChart(
                title = "Debt-Service Coverage Ratio (DSCR — ${n}-Year Projection)",
                subtitle = "${n}-Yr Average: ${dscrEval.formattedAverage}  |  Range: ${dscrEval.formattedRange}  |  Min 1.25x / Target 1.50x",
                labels = yrLabels,
                values = report.ratiosYears.map { it.dscr ?: 0.0 },
                benchmarkValue = CmaRatioBenchmarks.MIN_DSCR_IDEAL,
                benchmarkLabel = "Bank Target ≥ 1.50x",
                isAcceptable = dscrEval.status == RatioStatus.ACCEPTABLE,
                barColor = PdfReportWriter.COLOR_NAVY,
                floorValue = CmaRatioBenchmarks.MIN_DSCR_FLOOR,
                floorLabel = "Min Bank Floor 1.25x",
                colorCodeByThresholds = true
            )
        } else if (icrEval != null) {
            writer.drawCmaRatioBenchmarkChart(
                title = "Interest Coverage Ratio (ICR — OD/CC Facility)",
                subtitle = "${n}-Yr Average: ${icrEval.formattedAverage}  |  Range: ${icrEval.formattedRange}",
                labels = yrLabels,
                values = report.ratiosYears.map { it.interestCoverageRatio ?: 0.0 },
                benchmarkValue = CmaRatioBenchmarks.MIN_ICR,
                benchmarkLabel = "Bank Target ≥ 2.50x",
                isAcceptable = icrEval.status == RatioStatus.ACCEPTABLE,
                barColor = PdfReportWriter.COLOR_NAVY
            )
        }

        // Chart 2: Current Ratio (Liquidity Norm ≥ 1.33x)
        val crEval = evalById["current_ratio"]
        writer.drawCmaRatioBenchmarkChart(
            title = "Current Ratio (Short-Term Liquidity Profile)",
            subtitle = "${n}-Yr Average: ${crEval?.formattedAverage ?: FormatUtils.formatRatio(report.averageCurrentRatio)}  |  MSME Norm ≥ 1.33x",
            labels = yrLabels,
            values = report.ratiosYears.map { it.currentRatio },
            benchmarkValue = CmaRatioBenchmarks.MIN_CURRENT_RATIO,
            benchmarkLabel = "MSME Norm ≥ 1.33x",
            isAcceptable = (crEval?.status ?: RatioStatus.ACCEPTABLE) == RatioStatus.ACCEPTABLE,
            barColor = PdfReportWriter.COLOR_EMERALD
        )

        // Chart 3: Leverage Deleveraging (Debt-Equity vs TOL/TNW)
        writer.drawFinancialTrendChart(
            title = "Leverage Profile: Debt-Equity (≤ 2.00x) vs. TOL / TNW (≤ 3.00x)",
            labels = yrLabels,
            primarySeriesLabel = "Debt / Equity",
            primaryValues = report.ratiosYears.map { it.debtEquityRatio },
            secondarySeriesLabel = "TOL / TNW",
            secondaryValues = report.ratiosYears.map { it.tolToTnwRatio },
            formatCompact = { String.format(Locale.US, "%.2fx", it) }
        )

        // Compliance Scorecard Table
        val complianceRows = health.evaluations.map { eval ->
            listOf(
                eval.name,
                eval.formattedAverage,
                eval.formattedRange,
                eval.benchmarkLabel,
                if (eval.status == RatioStatus.ACCEPTABLE) "ACCEPTABLE" else "REVIEW"
            )
        }
        writer.drawTable(
            headers = listOf("CMA Ratio Parameter", "${n}-Yr Avg", "${n}-Yr Range", "Bank Benchmark", "Status"),
            rows = complianceRows,
            colWeights = listOf(0.32f, 0.13f, 0.19f, 0.22f, 0.14f),
            rightAlignCols = setOf(1, 2, 4)
        )

        // Cash-Flow DSCR Analysis & Credit Appraisal Interpretation
        val cfDscr = precomputedDscr ?: DscrCashFlowCalculator.calculate(report)
        writer.drawSectionHeading(null, "Cash-Flow Debt Service Coverage Ratio (CF-DSCR) Analysis")
        writer.drawMetricCardsRow(
            metrics = listOf(
                "Overall CF-DSCR" to (cfDscr.overallCashFlowDscr?.let { FormatUtils.formatRatio(it) } ?: "N/A"),
                "Weakest Year" to (cfDscr.minCashFlowDscr?.let { "${FormatUtils.formatRatio(it)} (Yr ${cfDscr.weakestYear ?: 1})" } ?: "N/A"),
                "Cumulative CFADS" to FormatUtils.formatInrCompact(cfDscr.cumulativeCfads),
                "Post-Debt Surplus" to FormatUtils.formatInrCompact(cfDscr.cumulativeSurplus)
            ),
            accentColor = if (cfDscr.interpretation.isAcceptable) PdfReportWriter.COLOR_EMERALD else PdfReportWriter.COLOR_GOLD
        )
        val yrPrefix = if (n > 6) "Yr " else "Year "
        val firstColW = when {
            n >= 9 -> 0.22f
            n >= 7 -> 0.25f
            else -> 0.30f
        }
        val yrColW = (1.0f - firstColW) / n.coerceAtLeast(1)
        val yrWeights = listOf(firstColW) + List(n) { yrColW }
        val yrRightCols = (1..n).toSet()
        val cfHeaders = listOf("Cash-Flow DSCR Line (₹)") + cfDscr.yearlyBreakdown.map { "$yrPrefix${it.year}" }
        val cfRows = listOf(
            listOf("Operating Cash Flow (CFO)") + cfDscr.yearlyBreakdown.map { FormatUtils.formatInr(it.operatingCashFlow, false) },
            listOf("Add: Interest Added Back") + cfDscr.yearlyBreakdown.map { FormatUtils.formatInr(it.interestAddedBack, false) },
            listOf("Cash Flow Avail. for Debt (CFADS)") + cfDscr.yearlyBreakdown.map { FormatUtils.formatInr(it.cashFlowAvailableForDebtService, false) },
            listOf("Scheduled Debt Service") + cfDscr.yearlyBreakdown.map { FormatUtils.formatInr(it.totalDebtService, false) },
            listOf("Net Surplus After Debt") + cfDscr.yearlyBreakdown.map { FormatUtils.formatInr(it.netSurplusAfterDebtService, false) },
            listOf("Cash-Flow DSCR (x)") + cfDscr.yearlyBreakdown.map { it.cashFlowDscr?.let { r -> FormatUtils.formatRatio(r) } ?: "N/A" }
        )
        writer.drawTable(cfHeaders, cfRows, yrWeights, yrRightCols, setOf(2, 4, 5))
        writer.drawCalloutBox(
            title = "Cash-Flow DSCR Verdict [${cfDscr.interpretation.badgeLabel}]: ${cfDscr.details.headline}",
            message = "${cfDscr.details.summary} ${cfDscr.details.bankPerspective} ${cfDscr.details.recommendation}",
            isWarning = !cfDscr.interpretation.isAcceptable
        )

        // Two-Factor Sensitivity Stress-Test (Sales Growth x Interest Rate -> DSCR & Net Profit)
        val sensitivity = SensitivityAnalysisCalculator.analyze(
            report = report,
            precomputedBep = precomputedBep,
            precomputedDscr = cfDscr
        )
        val twoWayMatrix = SensitivityAnalysisCalculator.buildTwoWayMatrix(
            report = report,
            baseReport = sensitivity
        )
        writer.drawSectionHeading(null, "Sensitivity Analysis: Sales Growth & Interest Rate Impact (DSCR & Net Profit)")
        writer.drawMetricCardsRow(
            metrics = listOf(
                "Base Sales Growth" to FormatUtils.formatPercent(sensitivity.baseAnnualGrowthPct, 1),
                "Safe Sales Drop" to "-${FormatUtils.formatPercent(sensitivity.downsideTolerancePct, 1)} p.a.",
                "Safe Rate Hike" to "+${FormatUtils.formatPercent(sensitivity.maxSafeRateHikePct, 2)}",
                "Base CF-DSCR" to (sensitivity.baseScenario.overallCashFlowDscr?.let { FormatUtils.formatRatio(it) } ?: "N/A")
            ),
            accentColor = PdfReportWriter.COLOR_NAVY
        )
        val baseIdx = sensitivity.standardScenarios.indexOfFirst { it.isBaseCase }.coerceAtLeast(0)
        if (!sensitivity.isOdCcOnly) {
            writer.drawSensitivityBarChart(
                title = "Cash-Flow DSCR Under Revenue Growth Shocks (-15% to +15% p.a.)",
                subtitle = "Base Case highlighted in Navy  |  Green ≥ 1.25x Bank Floor  |  Red < 1.25x Stress Zone",
                labels = sensitivity.standardScenarios.map {
                    if (it.isBaseCase) "Base" else "${if (it.growthDeltaPct > 0) "+" else ""}${it.growthDeltaPct.toInt()}%"
                },
                dscrValues = sensitivity.standardScenarios.map { it.overallCashFlowDscr ?: 0.0 },
                baseIndex = baseIdx,
                floorValue = SensitivityAnalysisCalculator.BANKABLE_DSCR_FLOOR
            )
        }
        val sensRows = sensitivity.standardScenarios.map { sc ->
            val shiftLbl = if (sc.isBaseCase) "Base (0%)" else "${if (sc.growthDeltaPct > 0) "+" else ""}${sc.growthDeltaPct.toInt()}% p.a."
            listOf(
                "${sc.label} ($shiftLbl)",
                FormatUtils.formatInrCompact(sc.totalNetProfit),
                FormatUtils.formatPercent(sc.averageBreakEvenPct, 1),
                sc.overallCashFlowDscr?.let { FormatUtils.formatRatio(it) } ?: "N/A",
                sc.statusBand.label.uppercase()
            )
        }
        writer.drawTable(
            headers = listOf("Sales Growth Scenario", "${n}Y Net Profit", "Avg BEP %", "CF-DSCR", "Verdict"),
            rows = sensRows,
            colWeights = listOf(0.34f, 0.19f, 0.14f, 0.14f, 0.19f),
            rightAlignCols = setOf(1, 2, 3, 4),
            boldRows = setOf(baseIdx)
        )

        // Two-Way Matrix: Sales Growth (-10%..+10%) x Interest Rate (-2%..+2%) -> DSCR / Net Profit
        val matrixHeaders = listOf("Sales \\ Interest Rate") + twoWayMatrix.rateDeltasPct.map { r ->
            if (kotlin.math.abs(r) < 0.01) "Base Rate" else "${if (r > 0) "+" else ""}${r.toInt()}%"
        }
        val matrixBaseRowIdx = twoWayMatrix.growthDeltasPct.indexOfFirst { kotlin.math.abs(it) < 0.01 }.coerceAtLeast(0)
        val matrixRows = twoWayMatrix.growthDeltasPct.mapIndexed { rowIdx, g ->
            val gLabel = if (kotlin.math.abs(g) < 0.01) "Base Sales (0%)" else "Sales ${if (g > 0) "+" else ""}${g.toInt()}% p.a."
            val cellStrings = twoWayMatrix.cells[rowIdx].map { cell ->
                val dscrPart = cell.overallCashFlowDscr?.let { FormatUtils.formatRatio(it) } ?: "N/A"
                val patPart = FormatUtils.formatInrCompact(cell.totalNetProfit)
                "$dscrPart | $patPart"
            }
            listOf(gLabel) + cellStrings
        }
        val rateColCount = twoWayMatrix.rateDeltasPct.size.coerceAtLeast(1)
        val matrixWeights = listOf(0.22f) + List(rateColCount) { 0.78f / rateColCount }
        writer.drawTable(
            headers = matrixHeaders,
            rows = matrixRows,
            colWeights = matrixWeights,
            rightAlignCols = (1..rateColCount).toSet(),
            boldRows = setOf(matrixBaseRowIdx)
        )
        writer.drawCalloutBox(
            title = "Sensitivity Stress Verdict: ${sensitivity.summaryHeadline}",
            message = sensitivity.bankerVerdict,
            isWarning = sensitivity.downsideTolerancePct < 5.0 || sensitivity.maxSafeRateHikePct < 2.0
        )
    }

    /**
     * Renders the complete RBI / Banking Standard Full-Form Detailed CMA Format:
     * - CMA Form I: Particulars of Existing & Proposed Limits from the Banking System
     * - CMA Form II: Detailed Operating Statement (Projected P&L)
     * - CMA Form III: Detailed Analysis of Balance Sheet (Opening + All Projected Years)
     * - CMA Form IV: Comparative Current Assets & Current Liabilities with Holding Levels
     * - CMA Form V: Computation of MPBF (Nayak, Tandon I & II) & Drawing Power
     * - CMA Form VI: Funds Flow Statement (Long-Term vs. Working Capital Reconciliation)
     * - CMA Form VII: Key Financial Indicators & Banking Credit Appraisal Ratios
     */
    fun appendCmaTables(
        writer: PdfReportWriter,
        report: ProjectReportOutput,
        includeFullOperatingAndBs: Boolean = true,
        includeForm7Ratios: Boolean = true,
        precomputedBundle: FullDetailedCmaBundle? = null,
        precomputedCfDscr: DscrCashFlowReport? = null
    ) {
        val bundle = precomputedBundle ?: DetailedCmaBuilder.build(
            report = report,
            compactYearLabels = true,
            precomputedCfDscr = precomputedCfDscr
        )

        // Form I: Existing & Proposed Banking Arrangement
        drawCmaFormTable(
            writer = writer,
            table = bundle.form1BankingArrangement,
            colWeights = listOf(0.22f, 0.13f, 0.11f, 0.12f, 0.12f, 0.08f, 0.22f)
        )

        if (includeFullOperatingAndBs) {
            // Form II: Full-Form Operating Statement
            drawCmaFormTable(
                writer = writer,
                table = bundle.form2OperatingStatement,
                colWeights = computeTimeSeriesWeights(bundle.form2OperatingStatement.headers.size)
            )
            // Form III: Full-Form Analysis of Balance Sheet (Opening + Years 1..N)
            drawCmaFormTable(
                writer = writer,
                table = bundle.form3BalanceSheetAnalysis,
                colWeights = computeTimeSeriesWeights(bundle.form3BalanceSheetAnalysis.headers.size)
            )
        }

        // Form IV: Comparative Current Assets & Current Liabilities with Holding Levels
        drawCmaFormTable(
            writer = writer,
            table = bundle.form4CurrentAssetsLiabilities,
            colWeights = computeTimeSeriesWeights(bundle.form4CurrentAssetsLiabilities.headers.size)
        )

        // Form V: Computation of MPBF & Drawing Power
        drawCmaFormTable(
            writer = writer,
            table = bundle.form5MpbfAssessment,
            colWeights = computeTimeSeriesWeights(bundle.form5MpbfAssessment.headers.size)
        )

        // Form VI: Funds Flow Statement
        drawCmaFormTable(
            writer = writer,
            table = bundle.form6FundFlowStatement,
            colWeights = computeTimeSeriesWeights(bundle.form6FundFlowStatement.headers.size)
        )

        if (includeForm7Ratios) {
            // Form VII: Key Financial Indicators & Banking Appraisal Ratios
            drawCmaFormTable(
                writer = writer,
                table = bundle.form7FinancialIndicators,
                colWeights = computeTimeSeriesWeights(bundle.form7FinancialIndicators.headers.size)
            )
        }
    }

    fun renderSingleCmaForm(
        writer: PdfReportWriter,
        table: CmaFormTable,
        showHeading: Boolean = false
    ) {
        if (showHeading) {
            writer.drawSectionHeading(null, "${table.formCode}: ${table.title}")
            writer.drawParagraph(table.subtitle)
        }
        writer.drawTable(
            headers = table.headers,
            rows = table.toStringRows(),
            colWeights = computeTimeSeriesWeights(table.headers.size),
            rightAlignCols = table.rightAlignCols,
            boldRows = table.boldRowIndices(),
            sectionHeaderRows = table.sectionHeaderIndices()
        )
    }

    private fun drawCmaFormTable(
        writer: PdfReportWriter,
        table: CmaFormTable,
        colWeights: List<Float>
    ) {
        writer.drawSectionHeading(null, "${table.formCode}: ${table.title}")
        writer.drawParagraph(table.subtitle)
        writer.drawTable(
            headers = table.headers,
            rows = table.toStringRows(),
            colWeights = colWeights,
            rightAlignCols = table.rightAlignCols,
            boldRows = table.boldRowIndices(),
            sectionHeaderRows = table.sectionHeaderIndices()
        )
    }

    private fun computeTimeSeriesWeights(totalCols: Int): List<Float> {
        val dataCols = (totalCols - 1).coerceAtLeast(1)
        val firstColW = when {
            dataCols >= 10 -> 0.24f
            dataCols >= 8 -> 0.26f
            dataCols >= 6 -> 0.28f
            else -> 0.34f
        }
        val eachDataW = (1.0f - firstColW) / dataCols
        return listOf(firstColW) + List(dataCols) { eachDataW }
    }
}
