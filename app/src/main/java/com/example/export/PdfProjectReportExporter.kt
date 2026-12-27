package com.example.export

import com.example.engine.BreakEvenCalculator
import com.example.engine.BreakEvenSafetyBand
import com.example.engine.DetailedCmaBuilder
import com.example.engine.DetailedPnLBuilder
import com.example.engine.DscrCashFlowCalculator
import com.example.engine.FormatUtils
import com.example.engine.ProjectDetailsBuilder
import com.example.model.ChecklistItem
import com.example.model.CompactPdfSection
import com.example.model.ConsultantProfile
import com.example.model.LoanType
import com.example.model.ProjectReportOutput
import java.io.OutputStream

/**
 * Generates the streamlined, bank-ready Compact 12-Section Project Report PDF (~8–10 pages).
 *
 * Consolidates redundant text narratives into executive tables while preserving 100% of required
 * RBI / MSME banking schedules (Detailed P&L with Closing Stock & optional 2-Yr Historicals,
 * CMA Forms I–VII, Cash Flow, Loan Amortization, PMEGP/CMEGP Subsidy Lock-In, Unit-Wise Sales
 * Capacity, and Asset-Wise WDV Depreciation). Respects [ProjectInput.disabledPdfSections].
 */
object PdfProjectReportExporter {

    fun export(
        report: ProjectReportOutput,
        sectionOverrides: Map<String, String>,
        checklist: List<ChecklistItem>,
        consultant: ConsultantProfile,
        outputStream: OutputStream,
        watermarkText: String? = null
    ): Int {
        val inp = report.input
        val disabled = inp.disabledPdfSections
        fun isEnabled(sec: CompactPdfSection): Boolean = sec.isEssential || sec.id !in disabled

        val activeSections = CompactPdfSection.entries.filter(::isEnabled)
        val sectionNumberMap = activeSections.mapIndexed { idx, sec -> sec to (idx + 1) }.toMap()
        fun secNum(sec: CompactPdfSection): Int = sectionNumberMap[sec] ?: sec.number

        val bizName = inp.applicantBusinessName.ifBlank { "Proposed ${report.template.name} Enterprise" }
        val writer = PdfReportWriter(
            headerTitle = "Premium Project Report • Full CMA & Financial Analytics",
            applicantName = bizName,
            generatedDate = report.generatedDateLabel,
            watermarkText = watermarkText
        )

        fun sectionText(id: String): String {
            val defaultText = report.defaultSections.firstOrNull { it.id == id }?.narrative ?: ""
            return sectionOverrides[id]?.takeIf { it.isNotBlank() } ?: defaultText
        }

        val facilitySummary = when (inp.loanType) {
            LoanType.TERM_LOAN -> "Term Loan: ${FormatUtils.formatInr(report.meansOfFinance.proposedTermLoan)} @ ${FormatUtils.formatPercent(report.effectiveTermLoanRate, 2)} p.a. (${inp.loanTenureYears} Yrs, ${inp.moratoriumMonths}M Moratorium)"
            LoanType.OD_CC -> "OD/CC Limit: ${FormatUtils.formatInr(report.meansOfFinance.proposedOdCcLimit)} @ ${FormatUtils.formatPercent(report.effectiveOdRate, 2)} p.a. (${FormatUtils.formatPercent(inp.odUtilizationPct, 0)} Utilized = ${FormatUtils.formatInr(report.meansOfFinance.assumedOdCcUtilized)})"
            LoanType.BOTH -> "TL: ${FormatUtils.formatInr(report.meansOfFinance.proposedTermLoan)} @ ${FormatUtils.formatPercent(report.effectiveTermLoanRate, 2)}%  +  OD/CC: ${FormatUtils.formatInr(report.meansOfFinance.proposedOdCcLimit)} @ ${FormatUtils.formatPercent(report.effectiveOdRate, 2)}%"
        }

        val subsidy = report.subsidyBreakdown
        val kpis = buildList {
            add("Total Project Cost" to FormatUtils.formatInr(report.projectCost.totalProjectCost))
            add("Total Bank Loan" to FormatUtils.formatInr(report.meansOfFinance.totalBankExposure))
            if (subsidy != null) {
                add("${subsidy.scheme.displayName} Subsidy (${subsidy.subsidyPct.toInt()}%)" to FormatUtils.formatInr(subsidy.subsidyAmount))
            } else {
                add("Promoter Margin" to "${FormatUtils.formatInr(report.meansOfFinance.promoterContribution)} (${FormatUtils.formatPercent(report.meansOfFinance.promoterContributionPct)})")
            }
            add("Year 1 Est. Sales" to FormatUtils.formatInr(report.pnlYears.first().grossSales))
            add("Average DSCR" to (report.averageDscr?.let { FormatUtils.formatRatio(it) } ?: "N/A (OD/CC)"))
            add("Avg Current Ratio" to FormatUtils.formatRatio(report.averageCurrentRatio))
        }

        val submittedToText = listOf(inp.submittedToBank, inp.bankBranchName)
            .filter { it.isNotBlank() }
            .joinToString(" — ")

        // 1. Cover Page
        writer.drawCoverPage(
            documentBadge = "Premium Bank DPR • Full CMA Forms I–VII | Ratio & Balance Sheet Analysis",
            mainTitle = inp.reportTitle.ifBlank { "Premium Project Report & CMA" },
            businessName = bizName,
            industryName = "${report.template.name} (${report.template.category})",
            facilitySummary = facilitySummary,
            kpis = kpis,
            consultant = consultant,
            submittedTo = submittedToText,
            loanScheme = subsidy?.let { "${it.scheme.displayName} (${it.category.shortLabel})" } ?: inp.loanSchemeName,
            location = inp.projectLocation.ifBlank { inp.businessAddress },
            proprietorName = inp.proprietorName,
            loanAmount = report.meansOfFinance.totalBankExposure
        )

        // Page 2: Compact Contents Index + Audit Summary + Executive Summary
        writer.startNewPage(false)

        val projYears = report.projectionYears
        val histTag = if (report.historicalYears.isNotEmpty()) "${report.historicalYears.size}Y Hist + " else ""
        writer.drawTableOfContents(
            title = "Report Index — ${activeSections.size}-Section Compact Bank DPR (${histTag}${projYears}Y Horizon)",
            entries = activeSections.map { sec ->
                "${secNum(sec)}. ${sec.title}" to sec.badge
            }
        )

        val auditSummary = report.validationFindings.joinToString("  |  ") { it.title }
        writer.drawCalloutBox(
            title = if (report.hasErrors || report.warningCount > 0) {
                "Financial Audit Check (${report.warningCount} Warning / ${report.errorCount} Error)"
            } else {
                "Financial Audit Check: All Statements Reconciled (₹0 Variance)"
            },
            message = auditSummary,
            isWarning = report.hasErrors || report.warningCount > 0
        )

        writer.drawSectionHeading(secNum(CompactPdfSection.COVER_SUMMARY), "Executive Summary")
        writer.drawParagraph(sectionText("executive_summary"))

        // 2. Applicant KYC & Proposal Profile
        if (isEnabled(CompactPdfSection.APPLICANT_PROFILE)) {
            writer.drawSectionHeading(secNum(CompactPdfSection.APPLICANT_PROFILE), "Applicant KYC & Proposal Profile")
            val applicantRows = buildList {
                add(listOf("Enterprise & Promoter", "$bizName  •  ${inp.proprietorName.ifBlank { "Applicant Promoter" }} (${inp.constitution})"))
                add(listOf("Business Stage & Activity", "${inp.businessStage.ifBlank { "New Enterprise" }}  •  ${report.template.name} (${report.template.category})"))
                add(listOf("Submitted To & Scheme", "${submittedToText.ifBlank { "Proposed Lending Bank" }}  •  ${inp.loanSchemeName.ifBlank { "MSME General" }}"))
                val terms = buildString {
                    append("${inp.loanType.displayName} • ${inp.loanTenureYears} Yrs")
                    if (inp.moratoriumMonths > 0) append(" (${inp.moratoriumMonths}M Mor.)")
                    append(" • ROI ${FormatUtils.formatPercent(report.effectiveTermLoanRate, 2)}%")
                    append(" • Margin ${FormatUtils.formatPercent(report.meansOfFinance.promoterContributionPct, 1)}")
                }
                add(listOf("Facility & Repayment Terms", terms))
                if (subsidy != null) {
                    add(listOf("Govt. Subsidy Benefit", "${subsidy.scheme.displayName} ${subsidy.subsidyPct.toInt()}% (${FormatUtils.formatInr(subsidy.subsidyAmount)}) • ${subsidy.lockInYears}Y TDR Lock-In"))
                }
                val locationStr = listOf(inp.businessAddress, inp.projectLocation).filter { it.isNotBlank() }.joinToString(", ")
                add(listOf("Location & Contact", "${locationStr.ifBlank { "As per KYC" }}  |  ${listOf(inp.mobileNumber, inp.emailAddress).filter { it.isNotBlank() }.joinToString(" / ").ifBlank { "On Application" }}"))
                val regStr = listOfNotNull(
                    inp.panNumber.takeIf { it.isNotBlank() }?.let { "PAN: ${it.uppercase()}" },
                    inp.gstNumber.takeIf { it.isNotBlank() }?.let { "GSTIN: ${it.uppercase()}" },
                    inp.udyamNumber.takeIf { it.isNotBlank() }?.let { "Udyam: ${it.uppercase()}" }
                ).joinToString("  |  ")
                if (regStr.isNotBlank()) add(listOf("Statutory Registrations", regStr))
                add(listOf("Planned Employment", "${report.template.employment.totalEmployees} Personnel (${report.template.employment.skilledCount} Skilled, ${report.template.employment.semiSkilledCount} Semi-Skilled, ${report.template.employment.unskilledCount} Unskilled)"))
            }
            writer.drawTable(
                headers = listOf("Proposal Field", "Particulars"),
                rows = applicantRows,
                colWeights = listOf(0.32f, 0.68f),
                boldRows = setOf(0)
            )
            sectionOverrides["applicant"]?.takeIf { it.isNotBlank() }?.let { writer.drawParagraph(it) }
        }

        // 3. Project Background Details (2-Page Industry, Business, Owner, Location, Market, Profitability, Competence & Outlook)
        if (isEnabled(CompactPdfSection.BUSINESS_MARKET)) {
            writer.startNewPage(false)
            writer.drawSectionHeading(
                secNum(CompactPdfSection.BUSINESS_MARKET),
                "Project Background Details & Market Appraisal"
            )
            sectionOverrides["business_overview"]?.takeIf { it.isNotBlank() }?.let {
                writer.drawParagraph(it)
            }
            val projectDetails = ProjectDetailsBuilder.build(report)
            writer.drawStructuredNarrativeBlocks(
                projectDetails.pillars.map { it.title to it.summary }
            )
        }

        // 4. Project Cost, Means of Finance & PMEGP/CMEGP Subsidy
        if (isEnabled(CompactPdfSection.COST_MEANS_SUBSIDY)) {
            writer.drawSectionHeading(secNum(CompactPdfSection.COST_MEANS_SUBSIDY), "Project Cost, Means of Finance & Subsidy")
            val pc = report.projectCost
            val pcRows = listOf(
                listOf("Machinery & Operational Equipment", FormatUtils.formatInr(pc.machineryAndEquipment)),
                listOf("Furniture, Fixtures & Office Setup", FormatUtils.formatInr(pc.furnitureAndFixtures)),
                listOf("Civil Works, Shed & Interiors", FormatUtils.formatInr(pc.civilWorksAndInteriors)),
                listOf("Pre-operative & Preliminary Expenses", FormatUtils.formatInr(pc.preOperativeExpenses)),
                listOf("Sub-Total Fixed Assets & Pre-op", FormatUtils.formatInr(pc.totalFixedAssets)),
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

            val mf = report.meansOfFinance
            val mfRows = mutableListOf(
                listOf("Promoter's Capital / Margin", FormatUtils.formatInr(mf.promoterContribution), FormatUtils.formatPercent(mf.promoterContributionPct))
            )
            if (mf.proposedTermLoan > 0) {
                mfRows.add(listOf("Proposed Term Loan (@ ${FormatUtils.formatPercent(report.effectiveTermLoanRate, 2)}% p.a.)", FormatUtils.formatInr(mf.proposedTermLoan), FormatUtils.formatPercent(mf.proposedTermLoanPct)))
            }
            if (mf.proposedOdCcLimit > 0) {
                val odPct = if (pc.totalProjectCost > 0) (mf.proposedOdCcLimit / pc.totalProjectCost) * 100.0 else 0.0
                mfRows.add(listOf("Proposed OD/CC Limit (@ ${FormatUtils.formatPercent(report.effectiveOdRate, 2)}% p.a., ${FormatUtils.formatPercent(inp.odUtilizationPct, 0)} Util.)", FormatUtils.formatInr(mf.proposedOdCcLimit), FormatUtils.formatPercent(odPct)))
            }
            mfRows.add(listOf("Total Means of Finance", FormatUtils.formatInr(mf.totalCapitalEmployed), "100.0%"))
            writer.drawTable(
                headers = listOf("Means of Finance", "Amount (₹)", "Share %"),
                rows = mfRows,
                colWeights = listOf(0.58f, 0.27f, 0.15f),
                rightAlignCols = setOf(1, 2),
                boldRows = setOf(mfRows.lastIndex)
            )

            if (subsidy != null) {
                val subRows = listOf(
                    listOf("Government Scheme & Category", "${subsidy.scheme.displayName} — ${subsidy.category.displayName}"),
                    listOf("Eligible Margin Money Subsidy (${subsidy.subsidyPct.toInt()}%)", FormatUtils.formatInr(subsidy.subsidyAmount)),
                    listOf("TDR Lock-In Period & Interest Saved", "${subsidy.lockInYears} Years • ${FormatUtils.formatInr(subsidy.interestSavedDuringLockIn)} Interest Saved"),
                    listOf("Effective Net Bank Loan Post Adjustment", FormatUtils.formatInr(subsidy.effectiveNetLoanAfterAdjustment))
                )
                writer.drawTable(
                    headers = listOf("${subsidy.scheme.displayName} Subsidy & Margin Lock-In Parameter", "Modeled Value"),
                    rows = subRows,
                    colWeights = listOf(0.54f, 0.46f),
                    rightAlignCols = setOf(1),
                    boldRows = setOf(1, 3)
                )
            }
        }

        // 5. Machinery, Fixed Assets & Asset-Wise Depreciation Schedule
        if (isEnabled(CompactPdfSection.ASSETS_MACHINERY)) {
            writer.drawSectionHeading(secNum(CompactPdfSection.ASSETS_MACHINERY), "Fixed Assets, Machinery & WDV Depreciation")
            if (report.fixedAssetSchedule.isNotEmpty()) {
                val faRows = report.fixedAssetSchedule.map { row ->
                    val yr1Dep = row.yearlyDepreciation.firstOrNull() ?: 0.0
                    val totalDep = row.yearlyDepreciation.sum()
                    val endWdv = row.yearlyClosingWdv.lastOrNull() ?: 0.0
                    listOf(
                        row.name,
                        row.category,
                        FormatUtils.formatInr(row.grossCost, false),
                        FormatUtils.formatPercent(row.depreciationRatePct, 0),
                        FormatUtils.formatInr(yr1Dep, false),
                        FormatUtils.formatInr(totalDep, false),
                        FormatUtils.formatInr(endWdv, false)
                    )
                } + listOf(
                    listOf(
                        "TOTAL FIXED ASSETS BLOCK",
                        "—",
                        FormatUtils.formatInr(report.fixedAssetSchedule.sumOf { it.grossCost }, false),
                        "—",
                        FormatUtils.formatInr(report.fixedAssetSchedule.sumOf { it.yearlyDepreciation.firstOrNull() ?: 0.0 }, false),
                        FormatUtils.formatInr(report.fixedAssetSchedule.sumOf { it.yearlyDepreciation.sum() }, false),
                        FormatUtils.formatInr(report.fixedAssetSchedule.sumOf { it.yearlyClosingWdv.lastOrNull() ?: 0.0 }, false)
                    )
                )
                writer.drawTable(
                    headers = listOf("Asset Head", "Category", "Cost (₹)", "WDV %", "Yr 1 Dep", "${projYears}Y Dep", "Yr $projYears WDV"),
                    rows = faRows,
                    colWeights = listOf(0.24f, 0.16f, 0.14f, 0.08f, 0.12f, 0.13f, 0.13f),
                    rightAlignCols = setOf(2, 3, 4, 5, 6),
                    boldRows = setOf(faRows.lastIndex)
                )
            }

            if (report.machineryItems.isNotEmpty() && inp.customFixedAssets.isEmpty()) {
                val machRows = report.machineryItems.mapIndexed { idx, item ->
                    listOf("${idx + 1}", item.name, item.quantity.toString(), FormatUtils.formatInr(item.unitCost, false), FormatUtils.formatInr(item.totalCost, false))
                } + listOf(listOf("", "Total Machinery & Equipment", "", "", FormatUtils.formatInr(report.machineryItems.sumOf { it.totalCost }, false)))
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
        }

        // 6. Unit-Wise Sales Capacity, Cost & Working Capital Norms
        val n = report.pnlYears.size.coerceAtLeast(1)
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

        if (isEnabled(CompactPdfSection.SALES_WC_NORMS)) {
            writer.drawSectionHeading(secNum(CompactPdfSection.SALES_WC_NORMS), "Sales Capacity, Cost Structure & Working Capital Norms")
            if (inp.productPricingItems.isNotEmpty()) {
                val prodRows = inp.productPricingItems.mapIndexed { idx, p ->
                    listOf(
                        "${idx + 1}",
                        p.name,
                        "${p.annualCapacityUnits.toLong()} ${p.unit}",
                        FormatUtils.formatPercent(p.year1UtilizationPct, 0),
                        FormatUtils.formatInr(p.sellingPricePerUnit, false),
                        FormatUtils.formatInr(p.year1Revenue, false)
                    )
                } + listOf(
                    listOf(
                        "",
                        "Total Year 1 Unit-Wise Projected Revenue",
                        "",
                        "",
                        "",
                        FormatUtils.formatInr(inp.productPricingItems.sumOf { it.year1Revenue }, false)
                    )
                )
                writer.drawTable(
                    headers = listOf("#", "Product / Service Line", "Annual Cap.", "Yr 1 Util.", "Price/Unit", "Yr 1 Sales (₹)"),
                    rows = prodRows,
                    colWeights = listOf(0.06f, 0.30f, 0.18f, 0.12f, 0.15f, 0.19f),
                    rightAlignCols = setOf(2, 3, 4, 5),
                    boldRows = setOf(prodRows.lastIndex)
                )
            }

            val netCycleDays = (inp.inventoryDays + inp.receivableDays - inp.payableDays).toInt()
            val normRows = listOf(
                listOf("Sales Realization Growth", FormatUtils.formatPercent(inp.annualSalesPriceGrowthPct, 1), "Compounded annually over $n yrs"),
                listOf("Raw Material / Direct Cost", FormatUtils.formatPercent(inp.rawMaterialPctOfSales, 1), "Staff ${FormatUtils.formatPercent(inp.staffSalaryPctOfSales, 1)} | Power ${FormatUtils.formatPercent(inp.powerUtilitiesPctOfSales, 1)}"),
                listOf("SG&A (Rent, Admin & Selling)", FormatUtils.formatPercent(inp.rentAdminPctOfSales + inp.sellingMiscPctOfSales, 1), "Tax ${FormatUtils.formatPercent(inp.taxRatePct, 0)} | Drawings ${FormatUtils.formatPercent(inp.proprietorDrawingsPct, 0)}"),
                listOf("Working Capital Holding Cycle", "$netCycleDays Days Net", "Inv ${inp.inventoryDays.toInt()}d (${DetailedCmaBuilder.stockHoldingNote(report.template)}) • Rec ${inp.receivableDays.toInt()}d • Pay ${inp.payableDays.toInt()}d"),
                listOf("MPBF Appraisal Norm", inp.mpbfMethod.displayName, "Stock Margin ${inp.stockMarginPct.toInt()}% • Debtor Margin ${inp.debtorMarginPct.toInt()}%")
            )
            writer.drawTable(
                headers = listOf("Modeling Assumption", "Norm / Rate", "Operational Basis"),
                rows = normRows,
                colWeights = listOf(0.32f, 0.22f, 0.46f),
                rightAlignCols = setOf(1),
                boldRows = setOf(3)
            )
        }

        // 7. Detailed Profit & Loss Account (CMA Form II) & Break-Even Analysis (Essential)
        val detailedPnl = DetailedPnLBuilder.build(report, compactYearLabels = true)
        val bep = BreakEvenCalculator.calculate(report)
        val bepHealthy = bep.safetyBand == BreakEvenSafetyBand.EXCELLENT ||
            bep.safetyBand == BreakEvenSafetyBand.HEALTHY ||
            bep.safetyBand == BreakEvenSafetyBand.MODERATE

        writer.drawSectionHeading(secNum(CompactPdfSection.DETAILED_PNL_BEP), detailedPnl.title)
        writer.drawMetricCardsRow(
            metrics = listOf(
                "${n}-Yr Proj. Sales" to FormatUtils.formatInrCompact(detailedPnl.summary.cumulativeSales),
                "${n}-Yr Net Profit" to FormatUtils.formatInrCompact(detailedPnl.summary.cumulativePat),
                "Avg EBITDA %" to FormatUtils.formatPercent(detailedPnl.summary.averageEbitdaMarginPct, 1),
                "Avg Break-Even" to FormatUtils.formatPercent(bep.averageBreakEvenPct, 1)
            ),
            accentColor = PdfReportWriter.COLOR_NAVY
        )
        val pnlDataCols = detailedPnl.headers.size - 1
        val pnlLabelWeight = if (pnlDataCols <= 6) 2.55f else 2.15f
        val pnlWeights = listOf(pnlLabelWeight) + List(pnlDataCols) { 1f }
        writer.drawTable(
            headers = detailedPnl.headers,
            rows = detailedPnl.toStringRows(),
            colWeights = pnlWeights,
            rightAlignCols = detailedPnl.rightAlignCols,
            boldRows = detailedPnl.boldRowIndices(),
            sectionHeaderRows = detailedPnl.sectionHeaderIndices()
        )
        writer.drawFinancialTrendChart(
            title = "${n}-Year Projected Turnover vs. Net Profit (PAT)",
            labels = report.pnlYears.map { "Yr ${it.year}" },
            primarySeriesLabel = "Gross Sales",
            primaryValues = report.pnlYears.map { it.grossSales },
            secondarySeriesLabel = "Net Profit (PAT)",
            secondaryValues = report.pnlYears.map { it.profitAfterTax },
            formatCompact = { FormatUtils.formatInrCompact(it) }
        )

        val bepRows = listOf(
            listOf("Projected Gross Sales") + bep.yearlyBreakdown.map { FormatUtils.formatInr(it.projectedSales, false) },
            listOf("Contribution Margin (P/V ${FormatUtils.formatPercent(bep.averageContributionMarginPct, 0)})") + bep.yearlyBreakdown.map { FormatUtils.formatInr(it.contributionMargin, false) },
            listOf("Fixed Costs (Incl. Dep & Int)") + bep.yearlyBreakdown.map { FormatUtils.formatInr(it.totalFixedCosts, false) },
            listOf("Break-Even Sales (₹)") + bep.yearlyBreakdown.map { FormatUtils.formatInr(it.breakEvenSales, false) },
            listOf("Break-Even % / Safety %") + bep.yearlyBreakdown.map { "${FormatUtils.formatPercent(it.breakEvenPctOfSales, 0)} / ${FormatUtils.formatPercent(it.marginOfSafetyPct, 0)}" }
        )
        writer.drawTable(yrHeaders, bepRows, yrWeights, yrRightCols, setOf(3, 4))
        writer.drawCalloutBox(
            title = "Break-Even Assessment: ${bep.headline}",
            message = "${bep.interpretation} ${bep.bankerNote}",
            isWarning = !bepHealthy
        )

        // 8. Analysis of Balance Sheet — CMA Form III (Essential)
        val cfDscr = DscrCashFlowCalculator.calculate(report)
        val cmaBundle = DetailedCmaBuilder.build(report, compactYearLabels = true, precomputedCfDscr = cfDscr)
        val bsTitleSuffix = if (report.historicalYears.isNotEmpty()) {
            "${report.historicalYears.size}Y Historical, Opening & Years 1–$n"
        } else {
            "Opening & Years 1–$n"
        }
        writer.drawSectionHeading(secNum(CompactPdfSection.BALANCE_SHEET), "Analysis of Balance Sheet — CMA Form III ($bsTitleSuffix, ₹)")
        PdfCmaExporter.renderSingleCmaForm(writer, cmaBundle.form3BalanceSheetAnalysis, showHeading = false)

        // 9. Cash Flow Statement & Loan Repayment Amortization Schedule
        if (isEnabled(CompactPdfSection.CASHFLOW_LOAN)) {
            writer.drawSectionHeading(secNum(CompactPdfSection.CASHFLOW_LOAN), "Cash Flow Statement & Loan Amortization Schedule (₹)")
            val cfRows = listOf(
                listOf("Opening Cash Balance") + report.cashFlowYears.map { FormatUtils.formatInr(it.openingCash, false) },
                listOf("Cash From Operations (CFO)") + report.cashFlowYears.map { FormatUtils.formatInr(it.cashFromOperations, false) },
                listOf("Cash From Investing (CFI)") + report.cashFlowYears.map { FormatUtils.formatInr(it.cashFromInvesting, false) },
                listOf("Cash From Financing (CFF)") + report.cashFlowYears.map { FormatUtils.formatInr(it.cashFromFinancing, false) },
                listOf("Net Cash Flow") + report.cashFlowYears.map { FormatUtils.formatInr(it.netCashFlow, false) },
                listOf("Closing Cash Balance (Matches BS)") + report.cashFlowYears.map { FormatUtils.formatInr(it.closingCash, false) }
            )
            writer.drawTable(yrHeaders, cfRows, yrWeights, yrRightCols, setOf(4, 5))

            val amortModel = PdfAmortizationSectionBuilder.buildModel(report)
            writer.drawSectionHeading(null, amortModel.sectionTitle)
            PdfAmortizationSectionBuilder.appendToPdf(
                writer = writer,
                report = report,
                includeBreakdownChart = true,
                precomputedModel = amortModel
            )
        }

        // 10. Credit Ratios (CMA Form VII) & CF-DSCR Analytics
        if (isEnabled(CompactPdfSection.RATIOS_DSCR)) {
            writer.drawSectionHeading(secNum(CompactPdfSection.RATIOS_DSCR), "Financial Ratios (CMA Form VII) & CF-DSCR Analytics")
            PdfCmaExporter.renderSingleCmaForm(writer, cmaBundle.form7FinancialIndicators, showHeading = false)
            PdfCmaExporter.appendCmaDashboardAnalytics(
                writer = writer,
                report = report,
                precomputedBep = bep,
                precomputedDscr = cfDscr
            )
        }

        // 11. CMA Banking Schedules (Forms I, IV, V MPBF & VI Funds Flow)
        if (isEnabled(CompactPdfSection.CMA_SCHEDULES)) {
            writer.drawSectionHeading(secNum(CompactPdfSection.CMA_SCHEDULES), "CMA Banking Schedules (Forms I, IV, V & VI)")
            PdfCmaExporter.appendCmaTables(
                writer = writer,
                report = report,
                includeFullOperatingAndBs = false,
                includeForm7Ratios = false,
                precomputedBundle = cmaBundle
            )
        }

        // 12. Viability Verdict & Disclaimer
        if (isEnabled(CompactPdfSection.VIABILITY_DISCLAIMER)) {
            writer.drawSectionHeading(secNum(CompactPdfSection.VIABILITY_DISCLAIMER), "Viability Verdict & Appraisal Disclaimer")
            writer.drawParagraph(sectionText("business_viability"))
            writer.drawParagraph(sectionText("conclusion"))
        }

        return writer.writeTo(outputStream)
    }
}
