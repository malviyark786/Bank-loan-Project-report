package com.example.export

import com.example.engine.DetailedCmaBuilder
import com.example.engine.FormatUtils
import com.example.engine.ProjectDetailsBuilder
import com.example.model.ConsultantProfile
import com.example.model.LoanType
import com.example.model.ProjectReportOutput
import java.io.OutputStream

/**
 * Report Type 1 — Standard Bank Loan Project Report PDF (FREE, Direct Download & Share).
 *
 * A complete, bank-ready single loan application report containing:
 * 1. Cover Page & Executive Project Overview
 * 2. Customer / Applicant Profile, Why Applying for Loan & Loan Scheme Details
 * 3. Industry Review & 2-Page Project Background Details
 * 4. Project Cost, Means of Finance & Fixed Assets / Machinery
 * 5. Projected Profit & Loss Account (up to 5 years or full loan term) + Trend Chart
 * 6. Projected Balance Sheet (Opening & Years 1–N)
 * 7. Loan Repayment Schedule & Declaration
 *
 * Intentionally excludes CMA Forms I–VII, Ratio Analysis, CMA Balance Sheet Analysis,
 * Break-Even CVP, CF-DSCR Analytics, and Sensitivity Stress Testing (reserved for the
 * Premium ₹1,000 Report + CMA package).
 */
object PdfStandardLoanReportExporter {

    fun export(
        report: ProjectReportOutput,
        sectionOverrides: Map<String, String>,
        consultant: ConsultantProfile,
        outputStream: OutputStream,
        watermarkText: String? = null
    ): Int {
        val inp = report.input
        val n = report.pnlYears.size.coerceAtLeast(1)
        val bizName = inp.applicantBusinessName.ifBlank { "Proposed ${report.template.name} Enterprise" }
        val promoterName = inp.proprietorName.ifBlank { "Applicant Promoter" }
        val subsidy = report.subsidyBreakdown
        val pc = report.projectCost
        val mf = report.meansOfFinance
        val yr1Pnl = report.pnlYears.first()
        val lastPnl = report.pnlYears.last()

        val writer = PdfReportWriter(
            headerTitle = "Standard Bank Loan Project Report",
            applicantName = bizName,
            generatedDate = report.generatedDateLabel,
            watermarkText = watermarkText
        )

        val facilitySummary = when (inp.loanType) {
            LoanType.TERM_LOAN -> "Term Loan: ${FormatUtils.formatInr(mf.proposedTermLoan)} @ ${FormatUtils.formatPercent(report.effectiveTermLoanRate, 2)} p.a. (${inp.loanTenureYears} Yrs${if (inp.moratoriumMonths > 0) ", ${inp.moratoriumMonths}M Moratorium" else ""})"
            LoanType.OD_CC -> "OD/CC Limit: ${FormatUtils.formatInr(mf.proposedOdCcLimit)} @ ${FormatUtils.formatPercent(report.effectiveOdRate, 2)} p.a. (${FormatUtils.formatPercent(inp.odUtilizationPct, 0)} Utilized = ${FormatUtils.formatInr(mf.assumedOdCcUtilized)})"
            LoanType.BOTH -> "Term Loan: ${FormatUtils.formatInr(mf.proposedTermLoan)} @ ${FormatUtils.formatPercent(report.effectiveTermLoanRate, 2)}%  +  OD/CC: ${FormatUtils.formatInr(mf.proposedOdCcLimit)} @ ${FormatUtils.formatPercent(report.effectiveOdRate, 2)}%"
        }

        val kpis = buildList {
            add("Total Project Cost" to FormatUtils.formatInr(pc.totalProjectCost))
            add("Bank Loan Required" to FormatUtils.formatInr(mf.totalBankExposure))
            if (subsidy != null) {
                add("${subsidy.scheme.displayName} Subsidy (${subsidy.subsidyPct.toInt()}%)" to FormatUtils.formatInr(subsidy.subsidyAmount))
            } else {
                add("Promoter Margin" to "${FormatUtils.formatInr(mf.promoterContribution)} (${FormatUtils.formatPercent(mf.promoterContributionPct)})")
            }
            add("Year 1 Est. Sales" to FormatUtils.formatInr(yr1Pnl.grossSales))
            add("Year 1 Est. Net Profit" to FormatUtils.formatInr(yr1Pnl.profitAfterTax))
            add("Projection Term" to "$n Years (${inp.loanTenureYears}Y Loan)")
        }

        val submittedToText = listOf(inp.submittedToBank, inp.bankBranchName)
            .filter { it.isNotBlank() }
            .joinToString(" — ")
        val schemeLabel = subsidy?.let { "${it.scheme.displayName} (${it.category.shortLabel})" }
            ?: inp.loanSchemeName.ifBlank { "MSME / Bank Business Loan" }

        // Cover Page
        writer.drawCoverPage(
            documentBadge = "Standard Bank Loan Project Report • Complete Loan Application Dossier",
            mainTitle = inp.reportTitle.ifBlank { "Bank Loan Project Report" },
            businessName = bizName,
            industryName = "${report.template.name} (${report.template.category})",
            facilitySummary = facilitySummary,
            kpis = kpis,
            consultant = consultant,
            submittedTo = submittedToText,
            loanScheme = schemeLabel,
            location = inp.projectLocation.ifBlank { inp.businessAddress },
            proprietorName = inp.proprietorName,
            loanAmount = mf.totalBankExposure
        )

        // Page 2: Index + Section 1 (Customer Profile, Purpose of Loan & Loan Scheme Details)
        writer.startNewPage(false)

        writer.drawTableOfContents(
            title = "Standard Loan Report Contents ($n-Year Financial Horizon)",
            entries = listOf(
                "1. Customer Profile, Purpose of Loan & Loan Scheme Details" to "KYC & Facility",
                "2. Industry Review & Project Background Details" to "Market & Scope",
                "3. Project Cost, Means of Finance & Fixed Assets" to "Capital Outlay",
                "4. Projected Profit & Loss Account (Years 1–$n)" to "Income & Profit",
                "5. Projected Balance Sheet (Opening & Years 1–$n)" to "Assets & Equity",
                "6. Detailed Loan Amortization Schedule (Principal & Interest)" to "Amortization"
            )
        )

        // Section 1: Customer Profile, Why Applying for Loan & Loan Scheme Details
        writer.drawSectionHeading(1, "Customer Profile, Purpose of Loan & Loan Scheme Details")

        val applicantRows = buildList {
            add(listOf("Enterprise / Firm Name", bizName))
            add(listOf("Promoter / Applicant", "$promoterName (${inp.constitution})"))
            add(listOf("Business Stage & Sector", "${inp.businessStage.ifBlank { "New Enterprise" }}  •  ${report.template.name} (${report.template.category})"))
            add(listOf("Submitted To Bank / Branch", submittedToText.ifBlank { "Proposed Lending Bank / Financial Institution" }))
            val locationStr = listOf(inp.businessAddress, inp.projectLocation).filter { it.isNotBlank() }.joinToString(", ")
            add(listOf("Unit Address & Location", locationStr.ifBlank { "As per Applicant KYC Documents" }))
            val contactStr = listOf(inp.mobileNumber, inp.emailAddress).filter { it.isNotBlank() }.joinToString("  |  ")
            add(listOf("Contact Details", contactStr.ifBlank { "As per Loan Application" }))
            val regStr = listOfNotNull(
                inp.panNumber.takeIf { it.isNotBlank() }?.let { "PAN: ${it.uppercase()}" },
                inp.gstNumber.takeIf { it.isNotBlank() }?.let { "GSTIN: ${it.uppercase()}" },
                inp.udyamNumber.takeIf { it.isNotBlank() }?.let { "Udyam: ${it.uppercase()}" }
            ).joinToString("  |  ")
            if (regStr.isNotBlank()) add(listOf("Statutory Registrations", regStr))
            add(listOf("Employment Generation", "${report.template.employment.totalEmployees} Personnel (${report.template.employment.skilledCount} Skilled, ${report.template.employment.semiSkilledCount} Semi-Skilled, ${report.template.employment.unskilledCount} Unskilled)"))
        }
        writer.drawTable(
            headers = listOf("Applicant / Customer Detail", "Particulars"),
            rows = applicantRows,
            colWeights = listOf(0.34f, 0.66f),
            boldRows = setOf(0)
        )

        val loanPurposeNarrative = buildLoanPurposeNarrative(report, bizName, promoterName, schemeLabel)
        writer.drawCalloutBox(
            title = "Why the Applicant Is Applying for This Loan",
            message = loanPurposeNarrative,
            isWarning = false
        )

        val schemeRows = buildList {
            add(listOf("Loan Scheme / Programme", schemeLabel))
            add(listOf("Credit Facility Requested", inp.loanType.displayName))
            if (mf.proposedTermLoan > 0.0) {
                add(listOf("Proposed Term Loan", "${FormatUtils.formatInr(mf.proposedTermLoan)} @ ${FormatUtils.formatPercent(report.effectiveTermLoanRate, 2)}% p.a."))
            }
            if (mf.proposedOdCcLimit > 0.0) {
                add(listOf("Proposed Working Capital (OD/CC)", "${FormatUtils.formatInr(mf.proposedOdCcLimit)} @ ${FormatUtils.formatPercent(report.effectiveOdRate, 2)}% p.a. (${FormatUtils.formatPercent(inp.odUtilizationPct, 0)} Est. Utilization)"))
            }
            add(listOf("Repayment Tenure & Moratorium", "${inp.loanTenureYears} Years${if (inp.moratoriumMonths > 0) " (including ${inp.moratoriumMonths} Months Moratorium)" else " (Immediate EMI Start)"}"))
            add(listOf("Promoter Contribution / Margin", "${FormatUtils.formatInr(mf.promoterContribution)} (${FormatUtils.formatPercent(mf.promoterContributionPct, 1)} of Project Cost)"))
            if (subsidy != null) {
                add(listOf("Government Subsidy Benefit", "${subsidy.scheme.displayName} — ${subsidy.category.displayName}: ${subsidy.subsidyPct.toInt()}% (${FormatUtils.formatInr(subsidy.subsidyAmount)}) with ${subsidy.lockInYears}-Year TDR Lock-In"))
            }
            add(listOf("Total Project Outlay Funded", FormatUtils.formatInr(pc.totalProjectCost)))
        }
        writer.drawTable(
            headers = listOf("Loan Scheme & Facility Parameter", "Proposed Terms"),
            rows = schemeRows,
            colWeights = listOf(0.38f, 0.62f),
            boldRows = setOf(0, schemeRows.lastIndex)
        )

        sectionOverrides["applicant"]?.takeIf { it.isNotBlank() }?.let { writer.drawParagraph(it) }

        // Section 2: Industry Review & Project Background Details (2-Page Narrative)
        writer.startNewPage(false)
        writer.drawSectionHeading(2, "Industry Review & Project Background Details")
        sectionOverrides["business_overview"]?.takeIf { it.isNotBlank() }?.let {
            writer.drawParagraph(it)
        }
        val projectDetails = ProjectDetailsBuilder.build(report, includeAdvancedMetrics = false)
        writer.drawStructuredNarrativeBlocks(
            projectDetails.pillars.map { it.title to it.summary }
        )

        // Section 3: Project Cost, Means of Finance & Fixed Assets
        writer.drawSectionHeading(3, "Project Cost, Means of Finance & Fixed Assets")
        val pcRows = listOf(
            listOf("Machinery & Operational Equipment", FormatUtils.formatInr(pc.machineryAndEquipment)),
            listOf("Furniture, Fixtures & Office Setup", FormatUtils.formatInr(pc.furnitureAndFixtures)),
            listOf("Civil Works, Shed & Interiors", FormatUtils.formatInr(pc.civilWorksAndInteriors)),
            listOf("Pre-Operative & Preliminary Expenses", FormatUtils.formatInr(pc.preOperativeExpenses)),
            listOf("Sub-Total Fixed Assets & Pre-Operative", FormatUtils.formatInr(pc.totalFixedAssets)),
            listOf("Working Capital Requirement / Margin", FormatUtils.formatInr(if (inp.loanType == LoanType.TERM_LOAN) pc.workingCapitalMargin else pc.estimatedTotalWorkingCapital)),
            listOf("Total Project Cost Outlay", FormatUtils.formatInr(pc.totalProjectCost))
        )
        writer.drawTable(
            headers = listOf("Project Cost Component", "Estimated Amount (₹)"),
            rows = pcRows,
            colWeights = listOf(0.68f, 0.32f),
            rightAlignCols = setOf(1),
            boldRows = setOf(4, 6)
        )

        val mfRows = mutableListOf(
            listOf("Promoter's Capital / Margin", FormatUtils.formatInr(mf.promoterContribution), FormatUtils.formatPercent(mf.promoterContributionPct))
        )
        if (mf.proposedTermLoan > 0.0) {
            mfRows.add(listOf("Proposed Term Loan (@ ${FormatUtils.formatPercent(report.effectiveTermLoanRate, 2)}% p.a.)", FormatUtils.formatInr(mf.proposedTermLoan), FormatUtils.formatPercent(mf.proposedTermLoanPct)))
        }
        if (mf.proposedOdCcLimit > 0.0) {
            val odPct = if (pc.totalProjectCost > 0.0) (mf.proposedOdCcLimit / pc.totalProjectCost) * 100.0 else 0.0
            mfRows.add(listOf("Proposed OD/CC Limit (@ ${FormatUtils.formatPercent(report.effectiveOdRate, 2)}% p.a.)", FormatUtils.formatInr(mf.proposedOdCcLimit), FormatUtils.formatPercent(odPct)))
        }
        mfRows.add(listOf("Total Means of Finance", FormatUtils.formatInr(mf.totalCapitalEmployed), "100.0%"))
        writer.drawTable(
            headers = listOf("Means of Finance", "Amount (₹)", "Share %"),
            rows = mfRows,
            colWeights = listOf(0.58f, 0.27f, 0.15f),
            rightAlignCols = setOf(1, 2),
            boldRows = setOf(mfRows.lastIndex)
        )

        if (report.machineryItems.isNotEmpty()) {
            val machRows = report.machineryItems.mapIndexed { idx, item ->
                listOf(
                    "${idx + 1}",
                    item.name,
                    item.quantity.toString(),
                    FormatUtils.formatInr(item.unitCost, false),
                    FormatUtils.formatInr(item.totalCost, false)
                )
            } + listOf(
                listOf("", "Total Machinery & Equipment", "", "", FormatUtils.formatInr(report.machineryItems.sumOf { it.totalCost }, false))
            )
            writer.drawTable(
                headers = listOf("#", "Machinery / Equipment Item", "Qty", "Unit Cost", "Total (₹)"),
                rows = machRows,
                colWeights = listOf(0.06f, 0.48f, 0.08f, 0.18f, 0.20f),
                rightAlignCols = setOf(2, 3, 4),
                boldRows = setOf(machRows.lastIndex)
            )
        }

        if (inp.machineryQuotations.isNotEmpty()) {
            val quoteRows = inp.machineryQuotations.mapIndexed { idx, q ->
                listOf("${idx + 1}", q.fileName, q.vendorName.ifBlank { "Supplier Quotation" }, q.quotedAmount?.let { FormatUtils.formatInr(it, false) } ?: "Attached")
            }
            writer.drawTable(
                headers = listOf("#", "Attached Quotation", "Supplier / Vendor", "Quoted (₹)"),
                rows = quoteRows,
                colWeights = listOf(0.06f, 0.40f, 0.32f, 0.22f),
                rightAlignCols = setOf(3)
            )
        }

        // Section 4: Projected Profit & Loss Account (up to 5 years or full loan term)
        writer.startNewPage(false)
        writer.drawSectionHeading(4, "Projected Profit & Loss Account (Years 1–$n, ₹)")

        val yrPrefix = if (n > 6) "Yr " else "Year "
        val yrHeaders = listOf("Particulars") + report.pnlYears.map { "$yrPrefix${it.year}" }
        val firstColW = when {
            n >= 9 -> 0.22f
            n >= 7 -> 0.25f
            else -> 0.30f
        }
        val yrColW = (1.0f - firstColW) / n
        val yrWeights = listOf(firstColW) + List(n) { yrColW }
        val yrRightCols = (1..n).toSet()

        val openingStocks = report.pnlYears.indices.map { i ->
            if (i == 0) report.openingBalanceSheet.inventory
            else report.balanceSheetYears.getOrNull(i - 1)?.inventory ?: 0.0
        }
        val closingStocks = report.pnlYears.indices.map { i ->
            report.balanceSheetYears.getOrNull(i)?.inventory ?: 0.0
        }
        val purchases = report.pnlYears.indices.map { i ->
            report.pnlYears[i].rawMaterialCost + closingStocks[i] - openingStocks[i]
        }
        val stockLabel = DetailedCmaBuilder.closingStockLabel(report.template)

        val pnlRows = listOf(
            listOf("Gross Sales / Turnover") + report.pnlYears.map { FormatUtils.formatInr(it.grossSales, false) },
            listOf("Opening Stock") + openingStocks.map { FormatUtils.formatInr(it, false) },
            listOf("Add: Purchases / Direct Inputs") + purchases.map { FormatUtils.formatInr(it, false) },
            listOf("Less: $stockLabel") + closingStocks.map { FormatUtils.formatInr(it, false) },
            listOf("Direct / Raw Material Cost") + report.pnlYears.map { FormatUtils.formatInr(it.rawMaterialCost, false) },
            listOf("Salaries & Staff Wages") + report.pnlYears.map { FormatUtils.formatInr(it.staffSalaries, false) },
            listOf("Power, Fuel & Utilities") + report.pnlYears.map { FormatUtils.formatInr(it.powerAndUtilities, false) },
            listOf("Rent, Admin & Selling Expenses") + report.pnlYears.map { FormatUtils.formatInr(it.rentAndAdmin + it.sellingAndMisc, false) },
            listOf("Total Operating Expenses") + report.pnlYears.map { FormatUtils.formatInr(it.totalOperatingExpenses, false) },
            listOf("Gross Profit") + report.pnlYears.map { FormatUtils.formatInr(it.grossProfit, false) },
            listOf("Operating Profit (EBITDA)") + report.pnlYears.map { FormatUtils.formatInr(it.ebitda, false) },
            listOf("Less: Depreciation (WDV)") + report.pnlYears.map { FormatUtils.formatInr(it.depreciation, false) },
            listOf("Less: Total Interest (TL + OD)") + report.pnlYears.map { FormatUtils.formatInr(it.totalInterest, false) },
            listOf("Profit Before Tax (PBT)") + report.pnlYears.map { FormatUtils.formatInr(it.profitBeforeTax, false) },
            listOf("Less: Provision for Income Tax") + report.pnlYears.map { FormatUtils.formatInr(it.incomeTax, false) },
            listOf("Net Profit After Tax (PAT)") + report.pnlYears.map { FormatUtils.formatInr(it.profitAfterTax, false) },
            listOf("Less: Drawings / Withdrawals") + report.pnlYears.map { FormatUtils.formatInr(it.proprietorDrawings, false) },
            listOf("Retained Profit") + report.pnlYears.map { FormatUtils.formatInr(it.retainedProfit, false) },
            listOf("Cash Accrual (PAT + Dep)") + report.pnlYears.map { FormatUtils.formatInr(it.cashAccrual, false) }
        )
        writer.drawTable(
            headers = yrHeaders,
            rows = pnlRows,
            colWeights = yrWeights,
            rightAlignCols = yrRightCols,
            boldRows = setOf(0, 8, 9, 10, 13, 15, 17, 18)
        )

        writer.drawFinancialTrendChart(
            title = "$n-Year Projected Turnover vs. Net Profit (PAT)",
            labels = report.pnlYears.map { "Yr ${it.year}" },
            primarySeriesLabel = "Gross Sales",
            primaryValues = report.pnlYears.map { it.grossSales },
            secondarySeriesLabel = "Net Profit (PAT)",
            secondaryValues = report.pnlYears.map { it.profitAfterTax },
            formatCompact = { FormatUtils.formatInrCompact(it) }
        )

        // Section 5: Projected Balance Sheet (Opening & Years 1–N — Clean Standard Balance Sheet, No CMA Analysis)
        writer.drawSectionHeading(5, "Projected Balance Sheet (Opening & Years 1–$n, ₹)")
        val allBs = listOf(report.openingBalanceSheet) + report.balanceSheetYears
        val bsCols = allBs.size
        val bsPrefix = if (bsCols > 6) "Yr " else "Year "
        val bsHeaders = listOf("Particulars", "Opening") + report.balanceSheetYears.map { "$bsPrefix${it.year}" }
        val bsFirstW = when {
            bsCols >= 10 -> 0.21f
            bsCols >= 8 -> 0.24f
            else -> 0.28f
        }
        val bsColW = (1.0f - bsFirstW) / bsCols
        val bsWeights = listOf(bsFirstW) + List(bsCols) { bsColW }
        val bsRight = (1..bsCols).toSet()

        val bsRows = listOf(
            listOf("LIABILITIES & EQUITY") + List(bsCols) { "" },
            listOf("Promoter Capital & Reserves (Net Worth)") + allBs.map { FormatUtils.formatInr(it.netWorth, false) },
            listOf("Term Loan Liabilities") + allBs.map { FormatUtils.formatInr(it.totalTermLiabilities, false) },
            listOf("Short-Term Bank Borrowings (OD/CC)") + allBs.map { FormatUtils.formatInr(it.shortTermBankBorrowings, false) },
            listOf("Trade Creditors & Other Current Liabilities") + allBs.map { FormatUtils.formatInr(it.otherCurrentLiabilitiesExclBank, false) },
            listOf("TOTAL LIABILITIES & EQUITY") + allBs.map { FormatUtils.formatInr(it.totalLiabilitiesAndEquity, false) },
            listOf("ASSETS") + List(bsCols) { "" },
            listOf("Net Fixed Assets (After Depreciation)") + allBs.map { FormatUtils.formatInr(it.netFixedAssets, false) },
            listOf(stockLabel) + allBs.map { FormatUtils.formatInr(it.inventory, false) },
            listOf("Trade Receivables (Sundry Debtors)") + allBs.map { FormatUtils.formatInr(it.receivables, false) },
            listOf("Cash & Bank Balance") + allBs.map { FormatUtils.formatInr(it.cashAndBankBalance, false) },
            listOf("Other Current Assets") + allBs.map { FormatUtils.formatInr(it.otherCurrentAssets, false) },
            listOf("TOTAL ASSETS") + allBs.map { FormatUtils.formatInr(it.totalAssets, false) }
        )
        writer.drawTable(
            headers = bsHeaders,
            rows = bsRows,
            colWeights = bsWeights,
            rightAlignCols = bsRight,
            boldRows = setOf(5, 12),
            sectionHeaderRows = setOf(0, 6)
        )

        // Section 6: Detailed Loan Amortization Schedule Breakdown (Principal & Interest per Year) & Declaration
        val amortModel = PdfAmortizationSectionBuilder.buildModel(report)
        writer.drawSectionHeading(6, amortModel.sectionTitle)
        PdfAmortizationSectionBuilder.appendToPdf(
            writer = writer,
            report = report,
            includeBreakdownChart = true,
            precomputedModel = amortModel
        )

        val cumulativeSales = report.pnlYears.sumOf { it.grossSales }
        val cumulativePat = report.pnlYears.sumOf { it.profitAfterTax }
        writer.drawCalloutBox(
            title = "Project Summary & Applicant Declaration",
            message = "Over the $n-year projection horizon, $bizName estimates cumulative sales of ${FormatUtils.formatInr(cumulativeSales, false)} and cumulative Net Profit of ${FormatUtils.formatInr(cumulativePat, false)}, expanding annual turnover from ${FormatUtils.formatInr(yr1Pnl.grossSales, false)} to ${FormatUtils.formatInr(lastPnl.grossSales, false)}. " +
                "The projections above are prepared in good faith based on realistic operating assumptions for bank loan appraisal and are subject to standard sanction terms of the lending institution.",
            isWarning = false
        )

        return writer.writeTo(outputStream)
    }

    private fun buildLoanPurposeNarrative(
        report: ProjectReportOutput,
        bizName: String,
        promoterName: String,
        schemeLabel: String
    ): String {
        val inp = report.input
        val pc = report.projectCost
        val mf = report.meansOfFinance
        val stagePhrase = when {
            inp.businessStage.contains("Expansion", ignoreCase = true) -> "expanding existing operations"
            inp.businessStage.contains("Modern", ignoreCase = true) -> "modernizing and upgrading unit capacity"
            else -> "establishing and commissioning the proposed enterprise"
        }
        val capexParts = buildList {
            if (pc.machineryAndEquipment > 0.0) add("machinery & equipment (${FormatUtils.formatInrCompact(pc.machineryAndEquipment)})")
            if (pc.civilWorksAndInteriors > 0.0) add("civil works & setup (${FormatUtils.formatInrCompact(pc.civilWorksAndInteriors)})")
            if (pc.furnitureAndFixtures > 0.0) add("furniture & fixtures (${FormatUtils.formatInrCompact(pc.furnitureAndFixtures)})")
            if (pc.estimatedTotalWorkingCapital > 0.0) add("working capital operations (${FormatUtils.formatInrCompact(pc.estimatedTotalWorkingCapital)})")
        }.joinToString(", ")

        val subsidyNote = report.subsidyBreakdown?.let { s ->
            " Under $schemeLabel, the applicant also seeks eligible government margin money subsidy of ${s.subsidyPct.toInt()}% (${FormatUtils.formatInrCompact(s.subsidyAmount)}), strengthening capital structure."
        } ?: " The proposal is structured under $schemeLabel to provide affordable institutional financing."

        return "$promoterName is applying for a ${inp.loanType.displayName} facility of ${FormatUtils.formatInr(mf.totalBankExposure, false)} for $bizName (${report.template.name}) toward $stagePhrase with a total project outlay of ${FormatUtils.formatInr(pc.totalProjectCost, false)}. " +
            "Loan funds will be deployed toward $capexParts, backed by promoter margin of ${FormatUtils.formatInr(mf.promoterContribution, false)} (${FormatUtils.formatPercent(mf.promoterContributionPct, 1)}).$subsidyNote " +
            "The unit is expected to generate employment for ${report.template.employment.totalEmployees} personnel and service loan obligations smoothly from internal operating cash accruals over the ${inp.loanTenureYears}-year loan term."
    }
}
