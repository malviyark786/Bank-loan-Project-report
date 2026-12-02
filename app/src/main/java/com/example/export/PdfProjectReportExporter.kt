package com.example.export

import com.example.engine.FormatUtils
import com.example.model.ChecklistItem
import com.example.model.ConsultantProfile
import com.example.model.LoanType
import com.example.model.ProjectReportOutput
import com.example.model.ValidationSeverity
import java.io.OutputStream

/**
 * Generates the complete 22-Section Bank Loan Project Report PDF.
 */
object PdfProjectReportExporter {

    fun export(
        report: ProjectReportOutput,
        sectionOverrides: Map<String, String>,
        checklist: List<ChecklistItem>,
        consultant: ConsultantProfile,
        outputStream: OutputStream
    ) {
        val bizName = report.input.applicantBusinessName.ifBlank { "Proposed ${report.template.name} Enterprise" }
        val writer = PdfReportWriter(
            headerTitle = "Bank Loan Project Report & CMA",
            applicantName = bizName,
            generatedDate = report.generatedDateLabel
        )

        fun sectionText(id: String): String {
            val defaultText = report.defaultSections.firstOrNull { it.id == id }?.narrative ?: ""
            return sectionOverrides[id]?.takeIf { it.isNotBlank() } ?: defaultText
        }

        val facilitySummary = when (report.input.loanType) {
            LoanType.TERM_LOAN -> "Term Loan: ${FormatUtils.formatInr(report.meansOfFinance.proposedTermLoan)} @ ${FormatUtils.formatPercent(report.effectiveTermLoanRate, 2)} p.a. (${report.input.loanTenureYears} Yrs, ${report.input.moratoriumMonths}M Moratorium)"
            LoanType.OD_CC -> "OD/CC Limit: ${FormatUtils.formatInr(report.meansOfFinance.proposedOdCcLimit)} @ ${FormatUtils.formatPercent(report.effectiveOdRate, 2)} p.a. (Assumed Utilization: ${FormatUtils.formatPercent(report.input.odUtilizationPct, 0)} = ${FormatUtils.formatInr(report.meansOfFinance.assumedOdCcUtilized)})"
            LoanType.BOTH -> "Term Loan: ${FormatUtils.formatInr(report.meansOfFinance.proposedTermLoan)} @ ${FormatUtils.formatPercent(report.effectiveTermLoanRate, 2)}%  +  OD/CC Limit: ${FormatUtils.formatInr(report.meansOfFinance.proposedOdCcLimit)} @ ${FormatUtils.formatPercent(report.effectiveOdRate, 2)}% (${FormatUtils.formatPercent(report.input.odUtilizationPct, 0)} Utilized)"
        }

        val kpis = listOf(
            "Total Project Cost" to FormatUtils.formatInr(report.projectCost.totalProjectCost),
            "Total Bank Loan" to FormatUtils.formatInr(report.meansOfFinance.totalBankExposure),
            "Promoter Margin" to "${FormatUtils.formatInr(report.meansOfFinance.promoterContribution)} (${FormatUtils.formatPercent(report.meansOfFinance.promoterContributionPct)})",
            "Year 1 Est. Sales" to FormatUtils.formatInr(report.pnlYears.first().grossSales),
            "Average DSCR" to (report.averageDscr?.let { FormatUtils.formatRatio(it) } ?: "N/A (OD/CC)"),
            "Avg Current Ratio" to FormatUtils.formatRatio(report.averageCurrentRatio)
        )

        // Section 1: Cover Page
        writer.drawCoverPage(
            documentBadge = "Bank Loan Project Report & CMA Data",
            mainTitle = "Detailed Project Report",
            businessName = bizName,
            industryName = "${report.template.name} (${report.template.category})",
            facilitySummary = facilitySummary,
            kpis = kpis,
            consultant = consultant
        )

        // Start Main Report Pages
        writer.startNewPage(false)

        // Audit Validation Summary Callout
        val auditSummary = report.validationFindings.joinToString("  |  ") { it.title }
        writer.drawCalloutBox(
            title = if (report.hasErrors || report.warningCount > 0) "Financial Audit & Reconciliation Check (${report.warningCount} Warning / ${report.errorCount} Error)" else "Financial Audit Check: All Statements Reconciled",
            message = auditSummary,
            isWarning = report.hasErrors || report.warningCount > 0
        )

        // Sections 2..7 (Narrative Profile)
        listOf("applicant" to 2, "executive_summary" to 3, "industry_profile" to 4, "business_overview" to 5, "products_services" to 6, "market_potential" to 7)
            .forEach { (id, num) ->
                val title = report.defaultSections.firstOrNull { it.id == id }?.title ?: id
                writer.drawSectionHeading(num, title)
                writer.drawParagraph(sectionText(id))
            }

        // Section 8: Project Cost
        writer.drawSectionHeading(8, "Project Cost")
        writer.drawParagraph(sectionText("project_cost"))
        val pc = report.projectCost
        val pcRows = listOf(
            listOf("Machinery & Operational Equipment", FormatUtils.formatInr(pc.machineryAndEquipment)),
            listOf("Furniture, Fixtures & Office Setup", FormatUtils.formatInr(pc.furnitureAndFixtures)),
            listOf("Civil Works, Shed & Interiors", FormatUtils.formatInr(pc.civilWorksAndInteriors)),
            listOf("Pre-operative & Preliminary Expenses", FormatUtils.formatInr(pc.preOperativeExpenses)),
            listOf("Sub-Total Fixed Assets & Pre-op", FormatUtils.formatInr(pc.totalFixedAssets)),
            listOf("Working Capital Requirement / Margin", FormatUtils.formatInr(if (report.input.loanType == LoanType.TERM_LOAN) pc.workingCapitalMargin else pc.estimatedTotalWorkingCapital)),
            listOf("Total Project Cost Outlay", FormatUtils.formatInr(pc.totalProjectCost))
        )
        writer.drawTable(
            headers = listOf("Project Cost Component", "Estimated Amount (₹)"),
            rows = pcRows,
            colWeights = listOf(0.68f, 0.32f),
            rightAlignCols = setOf(1),
            boldRows = setOf(4, 6)
        )

        // Section 9: Means of Finance
        writer.drawSectionHeading(9, "Means of Finance")
        writer.drawParagraph(sectionText("means_of_finance"))
        val mf = report.meansOfFinance
        val mfRows = mutableListOf(
            listOf("Promoter's Capital / Margin", FormatUtils.formatInr(mf.promoterContribution), FormatUtils.formatPercent(mf.promoterContributionPct))
        )
        if (mf.proposedTermLoan > 0) {
            mfRows.add(listOf("Proposed Term Loan (@ ${FormatUtils.formatPercent(report.effectiveTermLoanRate, 2)}%)", FormatUtils.formatInr(mf.proposedTermLoan), FormatUtils.formatPercent(mf.proposedTermLoanPct)))
        }
        if (mf.proposedOdCcLimit > 0) {
            val odPct = if (report.projectCost.totalProjectCost > 0) (mf.proposedOdCcLimit / report.projectCost.totalProjectCost) * 100.0 else 0.0
            mfRows.add(listOf("Proposed OD/CC Sanctioned Limit (@ ${FormatUtils.formatPercent(report.effectiveOdRate, 2)}%)", FormatUtils.formatInr(mf.proposedOdCcLimit), FormatUtils.formatPercent(odPct)))
            mfRows.add(listOf("  ↳ Assumed OD/CC Utilized (${FormatUtils.formatPercent(report.input.odUtilizationPct, 0)}% for interest)", FormatUtils.formatInr(mf.assumedOdCcUtilized), "—"))
        }
        mfRows.add(listOf("Total Means of Finance", FormatUtils.formatInr(mf.totalCapitalEmployed), "100.0%"))
        writer.drawTable(
            headers = listOf("Source of Funds", "Amount (₹)", "Share %"),
            rows = mfRows,
            colWeights = listOf(0.58f, 0.27f, 0.15f),
            rightAlignCols = setOf(1, 2),
            boldRows = setOf(mfRows.lastIndex)
        )

        // Section 10: Machinery and Equipment
        writer.drawSectionHeading(10, "Machinery and Equipment")
        writer.drawParagraph(sectionText("machinery"))
        val machRows = report.machineryItems.mapIndexed { idx, item ->
            listOf("${idx + 1}", item.name, item.quantity.toString(), FormatUtils.formatInr(item.unitCost), FormatUtils.formatInr(item.totalCost))
        } + listOf(listOf("", "Total Machinery & Equipment", "", "", FormatUtils.formatInr(report.machineryItems.sumOf { it.totalCost })))
        writer.drawTable(
            headers = listOf("#", "Machinery / Equipment Item", "Qty", "Unit Cost", "Total (₹)"),
            rows = machRows,
            colWeights = listOf(0.06f, 0.48f, 0.08f, 0.18f, 0.20f),
            rightAlignCols = setOf(2, 3, 4),
            boldRows = setOf(machRows.lastIndex)
        )

        // Section 11: Working Capital Requirement
        writer.drawSectionHeading(11, "Working Capital Requirement")
        writer.drawParagraph(sectionText("working_capital"))
        val yr1Bs = report.balanceSheetYears.first()
        val yr1Mpbf = report.cma.cma5MpbfAssessment.first()
        val wcRows = listOf(
            listOf("Inventory (${report.input.inventoryDays.toInt()} days)", FormatUtils.formatInr(yr1Bs.inventory)),
            listOf("Trade Receivables (${report.input.receivableDays.toInt()} days)", FormatUtils.formatInr(yr1Bs.receivables)),
            listOf("Cash & Bank + Other Current Assets", FormatUtils.formatInr(yr1Bs.cashAndBankBalance + yr1Bs.otherCurrentAssets)),
            listOf("Total Current Assets (Year 1)", FormatUtils.formatInr(yr1Bs.totalCurrentAssets)),
            listOf("Less: Creditors & Other Current Liabilities", FormatUtils.formatInr(yr1Bs.otherCurrentLiabilitiesExclBank)),
            listOf("Working Capital Gap (Year 1)", FormatUtils.formatInr(yr1Mpbf.workingCapitalGap)),
            listOf("Eligible MPBF (${report.input.mpbfMethod.displayName})", FormatUtils.formatInr(yr1Mpbf.selectedMethodMpbf)),
            listOf("Net Working Capital (Year 1)", FormatUtils.formatInr(yr1Mpbf.actualNetWorkingCapital))
        )
        writer.drawTable(
            headers = listOf("Working Capital Parameter (Year 1 Est.)", "Amount (₹)"),
            rows = wcRows,
            colWeights = listOf(0.68f, 0.32f),
            rightAlignCols = setOf(1),
            boldRows = setOf(3, 5, 7)
        )

        // Section 12 & 13: Estimated Sales & Expenses
        writer.drawSectionHeading(12, "Estimated Sales")
        writer.drawParagraph(sectionText("estimated_sales"))
        val yrHeaders = listOf("Particulars", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5")
        val yrWeights = listOf(0.30f, 0.14f, 0.14f, 0.14f, 0.14f, 0.14f)
        val salesRows = listOf(
            listOf("Capacity Utilization %") + report.pnlYears.map { FormatUtils.formatPercent(it.capacityUtilizationPct, 0) },
            listOf("Estimated Gross Sales (₹)") + report.pnlYears.map { FormatUtils.formatInr(it.grossSales, false) }
        )
        writer.drawTable(yrHeaders, salesRows, yrWeights, setOf(1, 2, 3, 4, 5), setOf(1))

        writer.drawSectionHeading(13, "Estimated Expenses")
        writer.drawParagraph(sectionText("estimated_expenses"))
        val expRows = listOf(
            listOf("Raw Material / Purchases") + report.pnlYears.map { FormatUtils.formatInr(it.rawMaterialCost, false) },
            listOf("Staff Salaries & Wages") + report.pnlYears.map { FormatUtils.formatInr(it.staffSalaries, false) },
            listOf("Power, Fuel & Utilities") + report.pnlYears.map { FormatUtils.formatInr(it.powerAndUtilities, false) },
            listOf("Rent, Repairs & Admin") + report.pnlYears.map { FormatUtils.formatInr(it.rentAndAdmin, false) },
            listOf("Selling & Misc Expenses") + report.pnlYears.map { FormatUtils.formatInr(it.sellingAndMisc, false) },
            listOf("Total Operating Expenses") + report.pnlYears.map { FormatUtils.formatInr(it.totalOperatingExpenses, false) }
        )
        writer.drawTable(yrHeaders, expRows, yrWeights, setOf(1, 2, 3, 4, 5), setOf(5))

        // Section 14: Projected Profit & Loss
        writer.drawSectionHeading(14, "Projected Profit and Loss (Estimated, ₹)")
        writer.drawParagraph(sectionText("projected_pnl"))
        val pnlRows = listOf(
            listOf("Gross Sales") + report.pnlYears.map { FormatUtils.formatInr(it.grossSales, false) },
            listOf("Total Operating Expenses") + report.pnlYears.map { FormatUtils.formatInr(it.totalOperatingExpenses, false) },
            listOf("Gross Profit") + report.pnlYears.map { FormatUtils.formatInr(it.grossProfit, false) },
            listOf("EBITDA (PBDIT)") + report.pnlYears.map { FormatUtils.formatInr(it.ebitda, false) },
            listOf("Less: Depreciation (WDV)") + report.pnlYears.map { FormatUtils.formatInr(it.depreciation, false) },
            listOf("EBIT (Operating Profit)") + report.pnlYears.map { FormatUtils.formatInr(it.ebit, false) },
            listOf("Less: Interest on Term Loan") + report.pnlYears.map { FormatUtils.formatInr(it.interestOnTermLoan, false) },
            listOf("Less: Interest on OD/CC") + report.pnlYears.map { FormatUtils.formatInr(it.interestOnOdCc, false) },
            listOf("Profit Before Tax (PBT)") + report.pnlYears.map { FormatUtils.formatInr(it.profitBeforeTax, false) },
            listOf("Less: Income Tax") + report.pnlYears.map { FormatUtils.formatInr(it.incomeTax, false) },
            listOf("Net Profit After Tax (PAT)") + report.pnlYears.map { FormatUtils.formatInr(it.profitAfterTax, false) },
            listOf("Cash Accrual (PAT + Dep)") + report.pnlYears.map { FormatUtils.formatInr(it.cashAccrual, false) }
        )
        writer.drawTable(yrHeaders, pnlRows, yrWeights, setOf(1, 2, 3, 4, 5), setOf(3, 8, 10, 11))

        // Section 15: Projected Balance Sheet
        writer.drawSectionHeading(15, "Projected Balance Sheet (Estimated, ₹)")
        writer.drawParagraph(sectionText("projected_bs"))
        val bsRows = listOf(
            listOf("Net Worth (Capital + Reserves)") + report.balanceSheetYears.map { FormatUtils.formatInr(it.netWorth, false) },
            listOf("Term Liabilities (TL)") + report.balanceSheetYears.map { FormatUtils.formatInr(it.totalTermLiabilities, false) },
            listOf("Short-Term Bank (OD/CC)") + report.balanceSheetYears.map { FormatUtils.formatInr(it.shortTermBankBorrowings, false) },
            listOf("Sundry Creditors & Other CL") + report.balanceSheetYears.map { FormatUtils.formatInr(it.otherCurrentLiabilitiesExclBank, false) },
            listOf("Total Liabilities & Equity") + report.balanceSheetYears.map { FormatUtils.formatInr(it.totalLiabilitiesAndEquity, false) },
            listOf("Net Fixed Assets") + report.balanceSheetYears.map { FormatUtils.formatInr(it.netFixedAssets, false) },
            listOf("Inventory") + report.balanceSheetYears.map { FormatUtils.formatInr(it.inventory, false) },
            listOf("Trade Receivables") + report.balanceSheetYears.map { FormatUtils.formatInr(it.receivables, false) },
            listOf("Cash & Bank Balance") + report.balanceSheetYears.map { FormatUtils.formatInr(it.cashAndBankBalance, false) },
            listOf("Other Current Assets") + report.balanceSheetYears.map { FormatUtils.formatInr(it.otherCurrentAssets, false) },
            listOf("Total Assets") + report.balanceSheetYears.map { FormatUtils.formatInr(it.totalAssets, false) }
        )
        writer.drawTable(yrHeaders, bsRows, yrWeights, setOf(1, 2, 3, 4, 5), setOf(4, 10))

        // Section 16: Cash Flow Statement
        writer.drawSectionHeading(16, "Cash Flow Statement (Estimated, ₹)")
        writer.drawParagraph(sectionText("cash_flow"))
        val cfRows = listOf(
            listOf("Opening Cash Balance") + report.cashFlowYears.map { FormatUtils.formatInr(it.openingCash, false) },
            listOf("Cash From Operations (CFO)") + report.cashFlowYears.map { FormatUtils.formatInr(it.cashFromOperations, false) },
            listOf("Cash From Investing (CFI)") + report.cashFlowYears.map { FormatUtils.formatInr(it.cashFromInvesting, false) },
            listOf("Cash From Financing (CFF)") + report.cashFlowYears.map { FormatUtils.formatInr(it.cashFromFinancing, false) },
            listOf("Net Cash Flow") + report.cashFlowYears.map { FormatUtils.formatInr(it.netCashFlow, false) },
            listOf("Closing Cash Balance") + report.cashFlowYears.map { FormatUtils.formatInr(it.closingCash, false) }
        )
        writer.drawTable(yrHeaders, cfRows, yrWeights, setOf(1, 2, 3, 4, 5), setOf(4, 5))

        // Section 17: Loan Repayment Schedule
        writer.drawSectionHeading(17, "Loan Repayment & Facility Schedule (₹)")
        writer.drawParagraph(sectionText("loan_repayment"))
        val loanRows = report.annualLoanSchedule.map { y ->
            listOf(
                "Year ${y.year}",
                FormatUtils.formatInr(y.openingTermLoan, false),
                FormatUtils.formatInr(y.totalTermLoanPrincipal, false),
                FormatUtils.formatInr(y.totalTermLoanInterest, false),
                FormatUtils.formatInr(y.totalClosingTermDebt, false),
                FormatUtils.formatInr(y.totalOdInterest, false)
            )
        }
        writer.drawTable(
            headers = listOf("Year", "Opening TL", "TL Principal", "TL Interest", "Closing TL", "OD Interest"),
            rows = loanRows,
            colWeights = listOf(0.14f, 0.18f, 0.17f, 0.17f, 0.18f, 0.16f),
            rightAlignCols = setOf(1, 2, 3, 4, 5)
        )

        // Section 18: Financial Ratios
        writer.drawSectionHeading(18, "Financial Ratios")
        writer.drawParagraph(sectionText("financial_ratios"))
        val ratioRows = listOf(
            listOf("Current Ratio") + report.ratiosYears.map { FormatUtils.formatRatio(it.currentRatio) },
            listOf("Debt-Equity Ratio") + report.ratiosYears.map { FormatUtils.formatRatio(it.debtEquityRatio) },
            listOf("TOL / TNW") + report.ratiosYears.map { FormatUtils.formatRatio(it.tolToTnwRatio) },
            listOf("DSCR") + report.ratiosYears.map { it.dscr?.let { d -> FormatUtils.formatRatio(d) } ?: "N/A" },
            listOf("Interest Coverage (ICR)") + report.ratiosYears.map { it.interestCoverageRatio?.let { i -> FormatUtils.formatRatio(i) } ?: "N/A" },
            listOf("Net Profit Margin %") + report.ratiosYears.map { FormatUtils.formatPercent(it.netProfitMarginPct) },
            listOf("Break-Even % of Sales") + report.ratiosYears.map { FormatUtils.formatPercent(it.breakEvenPct) }
        )
        writer.drawTable(yrHeaders, ratioRows, yrWeights, setOf(1, 2, 3, 4, 5), setOf(0, 3))

        // Section 19: CMA Analysis Summary (CMA 1, 4, 5, 6)
        writer.drawSectionHeading(19, "CMA Analysis (CMA 1 – CMA 6 Summary)")
        writer.drawParagraph(sectionText("cma_analysis"))
        PdfCmaExporter.appendCmaTables(writer, report)

        // Section 20 & 21: Business Viability & Conclusion
        writer.drawSectionHeading(20, "Business Viability")
        writer.drawParagraph(sectionText("business_viability"))

        writer.drawSectionHeading(21, "Conclusion & Disclaimer")
        writer.drawParagraph(sectionText("conclusion"))

        // Section 22: Supporting Documents Checklist
        writer.drawSectionHeading(22, "Supporting Documents Checklist")
        writer.drawParagraph(sectionText("documents_checklist"))
        val docRows = checklist.mapIndexed { idx, item ->
            listOf("${idx + 1}", item.category, item.title, if (item.isChecked) "Attached" else "Pending")
        }
        writer.drawTable(
            headers = listOf("#", "Category", "Document Description", "Status"),
            rows = docRows,
            colWeights = listOf(0.06f, 0.22f, 0.56f, 0.16f),
            rightAlignCols = setOf(3)
        )

        // Consultant Signature & Certification Block
        writer.drawConsultantSignatureBlock(consultant)

        writer.writeTo(outputStream)
    }
}
