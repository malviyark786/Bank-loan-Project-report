package com.example.export

import com.example.engine.FormatUtils
import com.example.model.ConsultantProfile
import com.example.model.LoanType
import com.example.model.ProjectReportOutput
import java.io.OutputStream

/**
 * Generates a dedicated Bank-Ready CMA Analysis Data Package PDF (CMA 1 through CMA 6 + Ratios).
 */
object PdfCmaExporter {

    fun export(
        report: ProjectReportOutput,
        consultant: ConsultantProfile,
        outputStream: OutputStream
    ) {
        val bizName = report.input.applicantBusinessName.ifBlank { "Proposed ${report.template.name} Enterprise" }
        val writer = PdfReportWriter(
            headerTitle = "CMA Data Package (CMA 1 – CMA 6)",
            applicantName = bizName,
            generatedDate = report.generatedDateLabel
        )

        val facilitySummary = when (report.input.loanType) {
            LoanType.TERM_LOAN -> "Proposed Term Loan: ${FormatUtils.formatInr(report.meansOfFinance.proposedTermLoan)} @ ${FormatUtils.formatPercent(report.effectiveTermLoanRate, 2)}% p.a."
            LoanType.OD_CC -> "Proposed OD/CC Sanctioned Limit: ${FormatUtils.formatInr(report.meansOfFinance.proposedOdCcLimit)} (Assumed Utilized: ${FormatUtils.formatInr(report.meansOfFinance.assumedOdCcUtilized)}) @ ${FormatUtils.formatPercent(report.effectiveOdRate, 2)}% p.a."
            LoanType.BOTH -> "Term Loan: ${FormatUtils.formatInr(report.meansOfFinance.proposedTermLoan)} + OD/CC Limit: ${FormatUtils.formatInr(report.meansOfFinance.proposedOdCcLimit)} (Total Exposure: ${FormatUtils.formatInr(report.meansOfFinance.totalBankExposure)})"
        }

        val kpis = listOf(
            "Total Bank Exposure" to FormatUtils.formatInr(report.meansOfFinance.totalBankExposure),
            "MPBF Method" to report.input.mpbfMethod.displayName,
            "Yr 1 MPBF Eligibility" to FormatUtils.formatInr(report.cma.cma5MpbfAssessment.first().selectedMethodMpbf),
            "Average DSCR" to (report.averageDscr?.let { FormatUtils.formatRatio(it) } ?: "N/A"),
            "Average Current Ratio" to FormatUtils.formatRatio(report.averageCurrentRatio),
            "Average TOL / TNW" to FormatUtils.formatRatio(report.averageTolTnw)
        )

        writer.drawCoverPage(
            documentBadge = "Credit Monitoring Arrangement (CMA) Data",
            mainTitle = "CMA Financial Analysis",
            businessName = bizName,
            industryName = report.template.name,
            facilitySummary = facilitySummary,
            kpis = kpis,
            consultant = consultant
        )

        writer.startNewPage(false)
        appendCmaTables(writer, report, includeFullOperatingAndBs = true)

        writer.drawSectionHeading(null, "Key Banking Credit Ratios")
        val yrHeaders = listOf("Ratio / Metric", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5")
        val yrWeights = listOf(0.30f, 0.14f, 0.14f, 0.14f, 0.14f, 0.14f)
        val ratioRows = listOf(
            listOf("Current Ratio") + report.ratiosYears.map { FormatUtils.formatRatio(it.currentRatio) },
            listOf("Debt-Equity Ratio") + report.ratiosYears.map { FormatUtils.formatRatio(it.debtEquityRatio) },
            listOf("TOL / TNW") + report.ratiosYears.map { FormatUtils.formatRatio(it.tolToTnwRatio) },
            listOf("DSCR") + report.ratiosYears.map { it.dscr?.let { d -> FormatUtils.formatRatio(d) } ?: "N/A" },
            listOf("Interest Coverage") + report.ratiosYears.map { it.interestCoverageRatio?.let { i -> FormatUtils.formatRatio(i) } ?: "N/A" },
            listOf("Working Capital Gap (₹)") + report.ratiosYears.map { FormatUtils.formatInr(it.workingCapitalGap, false) },
            listOf("Net Working Capital (₹)") + report.ratiosYears.map { FormatUtils.formatInr(it.netWorkingCapital, false) },
            listOf("Drawing Power (₹)") + report.ratiosYears.map { it.drawingPower?.let { dp -> FormatUtils.formatInr(dp, false) } ?: "N/A" }
        )
        writer.drawTable(yrHeaders, ratioRows, yrWeights, setOf(1, 2, 3, 4, 5), setOf(0, 3))

        writer.drawConsultantSignatureBlock(consultant)
        writer.writeTo(outputStream)
    }

    fun appendCmaTables(
        writer: PdfReportWriter,
        report: ProjectReportOutput,
        includeFullOperatingAndBs: Boolean = false
    ) {
        val yrHeaders = listOf("Particulars (Est. ₹)", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5")
        val yrWeights = listOf(0.30f, 0.14f, 0.14f, 0.14f, 0.14f, 0.14f)

        // CMA 1
        writer.drawSectionHeading(null, "CMA 1: Existing & Proposed Bank Facilities")
        val cma1Rows = report.cma.cma1Facilities.map { row ->
            listOf(
                row.facilityName,
                FormatUtils.formatInr(row.existingLimit, false),
                FormatUtils.formatInr(row.proposedLimit, false),
                FormatUtils.formatInr(row.totalLimit, false),
                FormatUtils.formatPercent(row.interestRatePct, 2),
                row.repaymentTerms
            )
        }
        writer.drawTable(
            headers = listOf("Facility", "Existing", "Proposed", "Total (₹)", "Rate", "Terms / Utilization"),
            rows = cma1Rows,
            colWeights = listOf(0.26f, 0.12f, 0.13f, 0.13f, 0.10f, 0.26f),
            rightAlignCols = setOf(1, 2, 3, 4)
        )

        if (includeFullOperatingAndBs) {
            // CMA 2
            writer.drawSectionHeading(null, "CMA 2: Operating Statement (Projected)")
            val cma2Rows = listOf(
                listOf("Gross Sales") + report.cma.cma2OperatingStatement.map { FormatUtils.formatInr(it.grossSales, false) },
                listOf("Raw Material / Direct Cost") + report.cma.cma2OperatingStatement.map { FormatUtils.formatInr(it.rawMaterialCost, false) },
                listOf("Other Operating Expenses") + report.cma.cma2OperatingStatement.map { FormatUtils.formatInr(it.totalOperatingExpenses - it.rawMaterialCost, false) },
                listOf("Gross Profit") + report.cma.cma2OperatingStatement.map { FormatUtils.formatInr(it.grossProfit, false) },
                listOf("EBITDA (PBDIT)") + report.cma.cma2OperatingStatement.map { FormatUtils.formatInr(it.ebitda, false) },
                listOf("Depreciation") + report.cma.cma2OperatingStatement.map { FormatUtils.formatInr(it.depreciation, false) },
                listOf("Total Interest") + report.cma.cma2OperatingStatement.map { FormatUtils.formatInr(it.totalInterest, false) },
                listOf("Profit Before Tax") + report.cma.cma2OperatingStatement.map { FormatUtils.formatInr(it.profitBeforeTax, false) },
                listOf("Tax") + report.cma.cma2OperatingStatement.map { FormatUtils.formatInr(it.incomeTax, false) },
                listOf("Net Profit (PAT)") + report.cma.cma2OperatingStatement.map { FormatUtils.formatInr(it.profitAfterTax, false) }
            )
            writer.drawTable(yrHeaders, cma2Rows, yrWeights, setOf(1, 2, 3, 4, 5), setOf(4, 7, 9))

            // CMA 3
            writer.drawSectionHeading(null, "CMA 3: Analysis of Balance Sheet")
            val cma3Rows = listOf(
                listOf("Current Liabilities (Total)") + report.cma.cma3BalanceSheetAnalysis.map { FormatUtils.formatInr(it.totalCurrentLiabilities, false) },
                listOf("Term Liabilities") + report.cma.cma3BalanceSheetAnalysis.map { FormatUtils.formatInr(it.totalTermLiabilities, false) },
                listOf("Total Outside Liab (TOL)") + report.cma.cma3BalanceSheetAnalysis.map { FormatUtils.formatInr(it.totalOutsideLiabilities, false) },
                listOf("Tangible Net Worth (TNW)") + report.cma.cma3BalanceSheetAnalysis.map { FormatUtils.formatInr(it.netWorth, false) },
                listOf("Total Liabilities") + report.cma.cma3BalanceSheetAnalysis.map { FormatUtils.formatInr(it.totalLiabilitiesAndEquity, false) },
                listOf("Current Assets (Total)") + report.cma.cma3BalanceSheetAnalysis.map { FormatUtils.formatInr(it.totalCurrentAssets, false) },
                listOf("Net Fixed Assets") + report.cma.cma3BalanceSheetAnalysis.map { FormatUtils.formatInr(it.netFixedAssets, false) },
                listOf("Total Assets") + report.cma.cma3BalanceSheetAnalysis.map { FormatUtils.formatInr(it.totalAssets, false) }
            )
            writer.drawTable(yrHeaders, cma3Rows, yrWeights, setOf(1, 2, 3, 4, 5), setOf(2, 3, 4, 7))
        }

        // CMA 4
        writer.drawSectionHeading(null, "CMA 4: Current Assets & Current Liabilities")
        val cma4Rows = listOf(
            listOf("Inventory") + report.cma.cma4CurrentAssetsLiabilities.map { FormatUtils.formatInr(it.inventory, false) },
            listOf("Receivables") + report.cma.cma4CurrentAssetsLiabilities.map { FormatUtils.formatInr(it.receivables, false) },
            listOf("Cash & Bank Balance") + report.cma.cma4CurrentAssetsLiabilities.map { FormatUtils.formatInr(it.cashAndBankBalance, false) },
            listOf("Other Current Assets") + report.cma.cma4CurrentAssetsLiabilities.map { FormatUtils.formatInr(it.otherCurrentAssets, false) },
            listOf("Total Current Assets") + report.cma.cma4CurrentAssetsLiabilities.map { FormatUtils.formatInr(it.totalCurrentAssets, false) },
            listOf("Sundry Creditors") + report.cma.cma4CurrentAssetsLiabilities.map { FormatUtils.formatInr(it.sundryCreditors, false) },
            listOf("Other Current Liabilities") + report.cma.cma4CurrentAssetsLiabilities.map { FormatUtils.formatInr(it.otherCurrentLiabilities, false) },
            listOf("Short-Term Bank (OD/CC)") + report.cma.cma4CurrentAssetsLiabilities.map { FormatUtils.formatInr(it.shortTermBankBorrowings, false) },
            listOf("Total Current Liabilities") + report.cma.cma4CurrentAssetsLiabilities.map { FormatUtils.formatInr(it.totalCurrentLiabilities, false) }
        )
        writer.drawTable(yrHeaders, cma4Rows, yrWeights, setOf(1, 2, 3, 4, 5), setOf(4, 8))

        // CMA 5
        writer.drawSectionHeading(null, "CMA 5: MPBF (${report.input.mpbfMethod.displayName}) & Drawing Power")
        val cma5Rows = listOf(
            listOf("Projected Annual Sales") + report.cma.cma5MpbfAssessment.map { FormatUtils.formatInr(it.projectedSales, false) },
            listOf("Total Current Assets (TCA)") + report.cma.cma5MpbfAssessment.map { FormatUtils.formatInr(it.totalCurrentAssets, false) },
            listOf("Less: OCL (Excl. Bank)") + report.cma.cma5MpbfAssessment.map { FormatUtils.formatInr(it.otherCurrentLiabilities, false) },
            listOf("Working Capital Gap (WCG)") + report.cma.cma5MpbfAssessment.map { FormatUtils.formatInr(it.workingCapitalGap, false) },
            listOf("Turnover MPBF (20% Sales)") + report.cma.cma5MpbfAssessment.map { FormatUtils.formatInr(it.turnoverEligibleBankFinance20Pct, false) },
            listOf("Tandon Method I MPBF") + report.cma.cma5MpbfAssessment.map { FormatUtils.formatInr(it.tandon1Mpbf, false) },
            listOf("Tandon Method II MPBF") + report.cma.cma5MpbfAssessment.map { FormatUtils.formatInr(it.tandon2Mpbf, false) },
            listOf("Selected Method MPBF") + report.cma.cma5MpbfAssessment.map { FormatUtils.formatInr(it.selectedMethodMpbf, false) },
            listOf("Proposed OD/CC Limit") + report.cma.cma5MpbfAssessment.map { FormatUtils.formatInr(it.proposedBankFinance, false) },
            listOf("Net Working Capital (NWC)") + report.cma.cma5MpbfAssessment.map { FormatUtils.formatInr(it.actualNetWorkingCapital, false) },
            listOf("Drawing Power (DP)") + report.cma.cma5MpbfAssessment.map { FormatUtils.formatInr(it.totalDrawingPower, false) }
        )
        writer.drawTable(yrHeaders, cma5Rows, yrWeights, setOf(1, 2, 3, 4, 5), setOf(3, 7, 10))

        // CMA 6
        writer.drawSectionHeading(null, "CMA 6: Fund Flow Statement")
        val cma6Rows = listOf(
            listOf("Net Profit After Tax") + report.cma.cma6FundFlowStatement.map { FormatUtils.formatInr(it.netProfitAfterTax, false) },
            listOf("Add: Depreciation") + report.cma.cma6FundFlowStatement.map { FormatUtils.formatInr(it.depreciation, false) },
            listOf("Total Long-Term Sources") + report.cma.cma6FundFlowStatement.map { FormatUtils.formatInr(it.totalLongTermSources, false) },
            listOf("Repayment of Term Loan") + report.cma.cma6FundFlowStatement.map { FormatUtils.formatInr(it.repaymentOfTermLoan, false) },
            listOf("Proprietor Drawings") + report.cma.cma6FundFlowStatement.map { FormatUtils.formatInr(it.proprietorDrawings, false) },
            listOf("Total Long-Term Uses") + report.cma.cma6FundFlowStatement.map { FormatUtils.formatInr(it.totalLongTermUses, false) },
            listOf("Long-Term Surplus / Deficit") + report.cma.cma6FundFlowStatement.map { FormatUtils.formatInr(it.longTermSurplusDeficit, false) },
            listOf("Net Change in Working Cap") + report.cma.cma6FundFlowStatement.map { FormatUtils.formatInr(it.netChangeInWorkingCapital, false) }
        )
        writer.drawTable(yrHeaders, cma6Rows, yrWeights, setOf(1, 2, 3, 4, 5), setOf(2, 5, 6, 7))
    }
}
