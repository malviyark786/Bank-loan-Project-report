package com.example.export

import com.example.engine.AmortizationMode
import com.example.engine.BreakEvenCalculator
import com.example.engine.CmaFormTable
import com.example.engine.CmaRowKind
import com.example.engine.CmaTableRow
import com.example.engine.DetailedCmaBuilder
import com.example.engine.DetailedPnLBuilder
import com.example.engine.DscrCashFlowCalculator
import com.example.engine.FormatUtils
import com.example.engine.LoanAmortizationGenerator
import com.example.model.ConsultantProfile
import com.example.model.ProjectReportOutput
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.round

/**
 * Pure Kotlin Standards-Compliant OOXML (.xlsx) Financial Workbook Generator.
 *
 * Generates 16 banking sheets—including full-tenure Yearly & Month-by-Month Loan Amortization
 * Schedules, Break-Even & Cash-Flow DSCR analytics, Projected P&L, Balance Sheet, Cash Flow,
 * and Full-Form Detailed CMA Forms I–VII—with navy header styles, currency/numeric cells, bold totals, and column widths.
 */
object XlsxWorkbookExporter {

    private sealed class CellValue {
        data class Text(val value: String, val style: Int = 0) : CellValue()
        data class Number(val value: Double, val style: Int = 3) : CellValue()
    }

    // Style IDs defined in xl/styles.xml:
    // 0 = Normal text
    // 1 = Title / Section Banner (Navy fill, White Bold 12pt)
    // 2 = Table Header (Navy fill, White Bold 10pt)
    // 3 = Currency Number (#,##0)
    // 4 = Bold Total Text (Light blue fill, Navy Bold)
    // 5 = Bold Total Currency (Light blue fill, Navy Bold #,##0)
    // 6 = Ratio / Decimal (0.00)
    // 7 = Percent (0.0%)

    private data class SheetData(
        val name: String,
        val colWidths: List<Double>,
        val rows: List<List<CellValue>>
    )

    fun export(
        report: ProjectReportOutput,
        consultant: ConsultantProfile,
        outputStream: OutputStream
    ) {
        val sheets = buildAllSheets(report, consultant)

        ZipOutputStream(outputStream).use { zip ->
            writeEntry(zip, "[Content_Types].xml", buildContentTypes(sheets.size))
            writeEntry(zip, "_rels/.rels", buildRootRels())
            writeEntry(zip, "xl/workbook.xml", buildWorkbookXml(sheets))
            writeEntry(zip, "xl/_rels/workbook.xml.rels", buildWorkbookRels(sheets.size))
            writeEntry(zip, "xl/styles.xml", buildStylesXml())
            sheets.forEachIndexed { idx, sheet ->
                writeEntry(zip, "xl/worksheets/sheet${idx + 1}.xml", buildWorksheetXml(sheet))
            }
        }
    }

    private fun buildAllSheets(
        r: ProjectReportOutput,
        consultant: ConsultantProfile
    ): List<SheetData> {
        val biz = r.input.applicantBusinessName.ifBlank { "Proposed ${r.template.name} Enterprise" }
        val n = r.pnlYears.size.coerceAtLeast(1)
        val yrHeaders = listOf("Particulars (Estimated ₹)") + r.pnlYears.map { "Year ${it.year}" }
        val yrColWidths = listOf(36.0) + List(n) { 16.0 }
        val yrWideColWidths = listOf(40.0) + List(n) { 16.0 }

        // 1. Project Inputs
        val s1 = SheetData(
            name = "Project Inputs",
            colWidths = listOf(36.0, 34.0, 28.0),
            rows = buildList {
                add(titleRow("PROJECT REPORT PRO — PROJECT INPUTS & ASSUMPTIONS (ESTIMATED PROJECTIONS)"))
                add(headerRow("Parameter", "Selected Value", "Notes / Basis"))
                add(textRow("Applicant / Business Name", biz, r.input.constitution))
                add(textRow("Proprietor / Promoter", r.input.proprietorName.ifBlank { "Applicant" }, r.input.mobileNumber))
                add(textRow("Industry / Business Type", r.template.name, r.template.category))
                add(textRow("Loan Type", r.input.loanType.displayName, "Generated ${r.generatedDateLabel}"))
                add(numRow("Loan Amount Required (₹)", listOf(r.input.loanAmountRequired)))
                add(textRow("Interest Rate Source", if (r.input.useDefaultInterestRate) "Default Industry Rate (Estimate)" else "Manual Override", "Editable modeling estimate"))
                add(decimalRow("Effective Term Loan Interest Rate (%)", listOf(r.effectiveTermLoanRate)))
                add(decimalRow("Effective OD/CC Interest Rate (%)", listOf(r.effectiveOdRate)))
                add(numRow("Loan Tenure (Years)", listOf(r.input.loanTenureYears.toDouble())))
                add(numRow("Moratorium Period (Months)", listOf(r.input.moratoriumMonths.toDouble())))
                add(decimalRow("Promoter Contribution (%)", listOf(r.input.promoterContributionPct)))
                add(decimalRow("OD/CC Assumed Utilization (%)", listOf(r.input.odUtilizationPct)))
                add(textRow("MPBF Method", r.input.mpbfMethod.displayName, r.input.mpbfMethod.description))
                add(decimalRow("Inventory / Receivable / Payable Days", listOf(r.input.inventoryDays, r.input.receivableDays, r.input.payableDays)))
                r.subsidyBreakdown?.let { sub ->
                    add(textRow("Govt. Subsidy Scheme", "${sub.scheme.displayName} (${sub.category.shortLabel})", "${sub.lockInYears}Y TDR Lock-In"))
                    add(numRow("Eligible Margin Money Subsidy (₹)", listOf(sub.subsidyAmount)))
                    add(numRow("3-Yr Lock-In Interest Saved (₹)", listOf(sub.interestSavedDuringLockIn)))
                }
                add(textRow("Prepared By (Consultant)", consultant.consultantName.ifBlank { "Project Report Pro" }, consultant.firmName))
                add(textRow("Disclaimer", "Estimated Projections Only", "Prepared for bank credit appraisal; does not guarantee sanction."))
                if (r.input.productPricingItems.isNotEmpty()) {
                    add(listOf())
                    add(titleRow("UNIT-WISE SALES CAPACITY & PRODUCT PRICING SCHEDULE"))
                    add(headerRow("Product / Service", "Annual Capacity & Yr 1 Util.", "Yr 1 Revenue (₹)"))
                    r.input.productPricingItems.forEach { p ->
                        add(
                            listOf(
                                CellValue.Text(p.name),
                                CellValue.Text("${p.annualCapacityUnits.toLong()} ${p.unit} @ ${p.year1UtilizationPct.toInt()}% × ${FormatUtils.formatInr(p.sellingPricePerUnit, false)}"),
                                CellValue.Number(round(p.year1Revenue), 3)
                            )
                        )
                    }
                    add(totalRow("Total Year 1 Unit-Wise Revenue", listOf(r.input.productPricingItems.sumOf { it.year1Revenue })))
                }
            }
        )

        // 2. Project Cost & Asset-Wise WDV Depreciation Schedule
        val pc = r.projectCost
        val s2 = SheetData(
            name = "Project Cost",
            colWidths = listOf(42.0, 20.0, 16.0, 16.0, 16.0),
            rows = buildList {
                add(titleRow("PROJECT COST BREAKDOWN — $biz"))
                add(headerRow("Cost Head", "Amount (₹)", "Share %"))
                add(costShareRow("Machinery & Operational Equipment", pc.machineryAndEquipment, pc.totalProjectCost))
                add(costShareRow("Furniture, Fixtures & Office Setup", pc.furnitureAndFixtures, pc.totalProjectCost))
                add(costShareRow("Civil Works, Shed & Interiors", pc.civilWorksAndInteriors, pc.totalProjectCost))
                add(costShareRow("Pre-Operative & Preliminary Expenses", pc.preOperativeExpenses, pc.totalProjectCost))
                add(totalRow("Sub-Total Fixed Assets", listOf(pc.totalFixedAssets)))
                add(costShareRow("Working Capital Requirement / Margin", pc.totalProjectCost - pc.totalFixedAssets, pc.totalProjectCost))
                add(totalRow("TOTAL PROJECT COST", listOf(pc.totalProjectCost)))
                if (r.fixedAssetSchedule.isNotEmpty()) {
                    add(listOf())
                    add(titleRow("FIXED ASSETS & ASSET-WISE WDV DEPRECIATION SCHEDULE"))
                    add(headerRow("Fixed Asset", "Gross Cost (₹)", "WDV Rate %", "Yr 1 Dep (₹)", "Closing WDV (₹)"))
                    r.fixedAssetSchedule.forEach { fa ->
                        add(
                            listOf(
                                CellValue.Text("${fa.name} (${fa.category})"),
                                CellValue.Number(round(fa.grossCost), 3),
                                CellValue.Number(fa.depreciationRatePct, 6),
                                CellValue.Number(round(fa.yearlyDepreciation.firstOrNull() ?: 0.0), 3),
                                CellValue.Number(round(fa.yearlyClosingWdv.lastOrNull() ?: 0.0), 3)
                            )
                        )
                    }
                }
                add(listOf())
                add(headerRow("Machinery Item", "Quantity", "Total Cost (₹)"))
                r.machineryItems.forEach { m ->
                    add(listOf(CellValue.Text(m.name), CellValue.Number(m.quantity.toDouble(), 3), CellValue.Number(m.totalCost, 3)))
                }
            }
        )

        // 3. Means of Finance
        val mf = r.meansOfFinance
        val s3 = SheetData(
            name = "Means of Finance",
            colWidths = listOf(44.0, 22.0, 24.0),
            rows = buildList {
                add(titleRow("MEANS OF FINANCE — $biz"))
                add(headerRow("Source of Finance", "Amount (₹)", "Rate / Note"))
                add(listOf(CellValue.Text("Promoter's Contribution / Margin"), CellValue.Number(mf.promoterContribution), CellValue.Text(FormatUtils.formatPercent(mf.promoterContributionPct))))
                add(listOf(CellValue.Text("Proposed Term Loan"), CellValue.Number(mf.proposedTermLoan), CellValue.Text("${FormatUtils.formatPercent(r.effectiveTermLoanRate, 2)} p.a.")))
                add(listOf(CellValue.Text("Proposed OD/CC Sanctioned Limit"), CellValue.Number(mf.proposedOdCcLimit), CellValue.Text("${FormatUtils.formatPercent(r.effectiveOdRate, 2)} p.a.")))
                add(listOf(CellValue.Text("Assumed OD/CC Utilized (for Interest)"), CellValue.Number(mf.assumedOdCcUtilized), CellValue.Text("${FormatUtils.formatPercent(r.input.odUtilizationPct, 0)} utilization")))
                add(totalRow("Total Capital & Credit Facilities", listOf(mf.totalCapitalEmployed)))
                add(totalRow("Total Bank Exposure (TL + OD Limit)", listOf(mf.totalBankExposure)))
                r.subsidyBreakdown?.let { sub ->
                    add(listOf())
                    add(titleRow("${sub.scheme.displayName} SUBSIDY & ${sub.lockInYears}-YEAR TDR LOCK-IN"))
                    add(listOf(CellValue.Text("Eligible Margin Money Subsidy (${sub.subsidyPct.toInt()}%)"), CellValue.Number(sub.subsidyAmount), CellValue.Text(sub.category.shortLabel)))
                    add(listOf(CellValue.Text("Interest Saved During ${sub.lockInYears}Y Lock-In"), CellValue.Number(sub.interestSavedDuringLockIn), CellValue.Text("Zero interest on subsidy TDR")))
                    add(totalRow("Effective Net Term Loan After Subsidy Adjustment", listOf(sub.effectiveNetLoanAfterAdjustment)))
                }
            }
        )

        // 4. Detailed Projected P&L (Trading, Direct, SG&A, Finance, Tax, Appropriation & Common-Size %)
        val detailedPnl = DetailedPnLBuilder.build(r)
        val s4 = SheetData(
            name = "Projected P&L",
            colWidths = listOf(44.0) + List(detailedPnl.headers.size - 1) { 16.0 },
            rows = listOf(
                titleRow("${detailedPnl.title.uppercase()} — $biz"),
                textRow(detailedPnl.subtitle),
                headerRow(*detailedPnl.headers.toTypedArray())
            ) + convertStructuredRows(detailedPnl.rows)
        )

        // 5. Projected Balance Sheet (includes Historical Actual/Provisional if enabled)
        val bsAll = r.historicalYears.map { it.balanceSheet } + listOf(r.openingBalanceSheet) + r.balanceSheetYears
        val bsHeaders = listOf("Balance Sheet (Estimated ₹)") +
            r.historicalYears.map { it.label } +
            listOf("Opening") +
            r.balanceSheetYears.map { "Year ${it.year}" }
        val s5 = SheetData(
            name = "Projected Balance Sheet",
            colWidths = listOf(36.0) + List(bsAll.size) { 15.0 },
            rows = listOf(
                titleRow("BALANCE SHEET (${if (r.historicalYears.isNotEmpty()) "${r.historicalYears.size}Y HIST + " else ""}OPENING & YEARS 1–$n) — $biz"),
                headerRow(*bsHeaders.toTypedArray()),
                numRow("Net Worth (Capital + Reserves)", bsAll.map { it.netWorth }),
                numRow("Proposed Term Loan", bsAll.map { it.proposedTermLoanBalance }),
                numRow("Existing Term Loan", bsAll.map { it.existingTermLoanBalance }),
                totalRow("Total Term Liabilities", bsAll.map { it.totalTermLiabilities }),
                numRow("Short-Term Bank Borrowings (OD/CC)", bsAll.map { it.shortTermBankBorrowings }),
                numRow("Sundry Creditors", bsAll.map { it.sundryCreditors }),
                numRow("Other Current Liabilities", bsAll.map { it.otherCurrentLiabilities }),
                totalRow("Total Current Liabilities", bsAll.map { it.totalCurrentLiabilities }),
                totalRow("TOTAL LIABILITIES & EQUITY", bsAll.map { it.totalLiabilitiesAndEquity }),
                listOf(),
                numRow("Gross Fixed Assets", bsAll.map { it.grossFixedAssets }),
                numRow("Less: Accumulated Depreciation", bsAll.map { it.accumulatedDepreciation }),
                totalRow("Net Fixed Assets", bsAll.map { it.netFixedAssets }),
                numRow(DetailedCmaBuilder.closingStockLabel(r.template), bsAll.map { it.inventory }),
                numRow("Trade Receivables", bsAll.map { it.receivables }),
                numRow("Cash & Bank Balance", bsAll.map { it.cashAndBankBalance }),
                numRow("Other Current Assets", bsAll.map { it.otherCurrentAssets }),
                totalRow("Total Current Assets", bsAll.map { it.totalCurrentAssets }),
                totalRow("TOTAL ASSETS", bsAll.map { it.totalAssets }),
                numRow("Balance Check (Assets - Liab)", bsAll.map { it.balanceDifference })
            )
        )

        // 6. Cash Flow
        val s6 = SheetData(
            name = "Cash Flow",
            colWidths = yrColWidths,
            rows = listOf(
                titleRow("PROJECTED CASH FLOW STATEMENT (INDIRECT METHOD) — $biz"),
                headerRow(*yrHeaders.toTypedArray()),
                totalRow("Opening Cash Balance", r.cashFlowYears.map { it.openingCash }),
                numRow("Profit After Tax (PAT)", r.cashFlowYears.map { it.profitAfterTax }),
                numRow("Add: Depreciation", r.cashFlowYears.map { it.depreciationAddBack }),
                numRow("Change in Inventory", r.cashFlowYears.map { it.changeInInventory }),
                numRow("Change in Receivables", r.cashFlowYears.map { it.changeInReceivables }),
                numRow("Change in Other Current Assets", r.cashFlowYears.map { it.changeInOtherCurrentAssets }),
                numRow("Change in Sundry Creditors", r.cashFlowYears.map { it.changeInCreditors }),
                numRow("Change in Other Current Liabilities", r.cashFlowYears.map { it.changeInOtherCurrentLiabilities }),
                totalRow("Cash Flow from Operating Activities", r.cashFlowYears.map { it.cashFromOperations }),
                numRow("Capital Expenditure", r.cashFlowYears.map { -it.capitalExpenditure }),
                totalRow("Cash Flow from Investing Activities", r.cashFlowYears.map { it.cashFromInvesting }),
                numRow("Change in OD/CC Bank Borrowings", r.cashFlowYears.map { it.changeInShortTermBankBorrowing }),
                numRow("Term Loan Principal Repaid", r.cashFlowYears.map { it.termLoanPrincipalRepaid }),
                numRow("Proprietor Drawings", r.cashFlowYears.map { it.proprietorDrawings }),
                totalRow("Cash Flow from Financing Activities", r.cashFlowYears.map { it.cashFromFinancing }),
                totalRow("Net Cash Flow", r.cashFlowYears.map { it.netCashFlow }),
                totalRow("Closing Cash Balance (Matches BS)", r.cashFlowYears.map { it.closingCash })
            )
        )

        // 7. Loan Repayment & Full-Tenure Yearly Amortization Schedule
        val amort = LoanAmortizationGenerator.generate(r, AmortizationMode.PROJECT_SCHEDULE)
        val emiAmort = LoanAmortizationGenerator.generate(r, AmortizationMode.FIXED_EMI)
        val s7 = SheetData(
            name = "Loan Repayment",
            colWidths = listOf(14.0, 18.0, 18.0, 18.0, 18.0, 18.0, 18.0, 14.0, 14.0, 14.0),
            rows = buildList {
                add(titleRow("FULL-TENURE YEARLY LOAN AMORTIZATION SCHEDULE — $biz"))
                add(
                    textRow(
                        "Term Loan Principal: ${FormatUtils.formatInr(amort.principalAmount, false)}",
                        "Rate: ${FormatUtils.formatPercent(amort.annualInterestRatePct, 2)} p.a.",
                        "Tenure: ${amort.tenureYears} Yrs (${amort.tenureMonths} Mos)",
                        "Moratorium: ${amort.moratoriumMonths} Mos",
                        "Fixed EMI Ref.: ${FormatUtils.formatInr(emiAmort.firstRepaymentInstallment, false)}/mo"
                    )
                )
                add(
                    headerRow(
                        "Year",
                        "Opening Bal. (₹)",
                        "Principal Paid (₹)",
                        "TL Interest (₹)",
                        "OD/CC Int. (₹)",
                        "Total Outflow (₹)",
                        "Closing Bal. (₹)",
                        "Principal %",
                        "Interest %",
                        "Paid Off %"
                    )
                )
                amort.yearlyRows.forEach { y ->
                    val label = if (y.moratoriumMonthsInYear > 0) "Year ${y.year} (Mor.)" else "Year ${y.year}"
                    add(
                        listOf(
                            CellValue.Text(label),
                            CellValue.Number(round(y.openingBalance)),
                            CellValue.Number(round(y.principalPaid)),
                            CellValue.Number(round(y.interestPaid)),
                            CellValue.Number(round(y.odCcInterest)),
                            CellValue.Number(round(y.totalDebtOutflow)),
                            CellValue.Number(round(y.closingBalance)),
                            CellValue.Number(y.principalSharePct, 6),
                            CellValue.Number(y.interestSharePct, 6),
                            CellValue.Number(y.payoffProgressPct, 6)
                        )
                    )
                }
                add(
                    listOf(
                        CellValue.Text("GRAND TOTAL", 4),
                        CellValue.Text("—", 4),
                        CellValue.Number(round(amort.totalPrincipalPaid), 5),
                        CellValue.Number(round(amort.totalTermLoanInterest), 5),
                        CellValue.Number(round(amort.totalOdInterest), 5),
                        CellValue.Number(round(amort.totalAmountPayable), 5),
                        CellValue.Number(round(amort.yearlyRows.lastOrNull()?.closingBalance ?: 0.0), 5),
                        CellValue.Number(amort.principalPctOfTotal, 6),
                        CellValue.Number(amort.interestPctOfTotal, 6),
                        CellValue.Number(if (amort.hasTermLoan) 100.0 else 0.0, 6)
                    )
                )
                add(listOf())
                add(titleRow("${n}-YEAR PROJECTION FACILITY SUMMARY (LINKED TO P&L & CMA)"))
                add(headerRow("Year", "Opening TL", "TL Principal", "TL Interest", "Closing TL", "OD Limit", "OD Utilized", "OD Interest"))
                r.annualLoanSchedule.forEach { y ->
                    add(
                        listOf(
                            CellValue.Text("Year ${y.year}"),
                            CellValue.Number(round(y.openingTermLoan)),
                            CellValue.Number(round(y.totalTermLoanPrincipal)),
                            CellValue.Number(round(y.totalTermLoanInterest)),
                            CellValue.Number(round(y.totalClosingTermDebt)),
                            CellValue.Number(round(y.odSanctionedLimit + y.existingOdLimit)),
                            CellValue.Number(round(y.totalShortTermBankBorrowing)),
                            CellValue.Number(round(y.totalOdInterest))
                        )
                    )
                }
                add(
                    listOf(
                        CellValue.Text("${n}-Yr Total", 4),
                        CellValue.Text("—", 4),
                        CellValue.Number(round(r.annualLoanSchedule.sumOf { it.totalTermLoanPrincipal }), 5),
                        CellValue.Number(round(r.totalTermLoanInterest5Yr), 5),
                        CellValue.Number(round(r.annualLoanSchedule.last().totalClosingTermDebt), 5),
                        CellValue.Text("—", 4),
                        CellValue.Text("—", 4),
                        CellValue.Number(round(r.totalOdInterest5Yr), 5)
                    )
                )
            }
        )

        // 8–14. Full-Form Detailed CMA Format (Forms I – VII)
        val cmaBundle = DetailedCmaBuilder.build(r)
        val s8 = cmaFormSheet(
            sheetName = "CMA Form I",
            table = cmaBundle.form1BankingArrangement,
            colWidths = listOf(34.0, 22.0, 16.0, 16.0, 16.0, 12.0, 38.0),
            businessName = biz
        )
        val s9 = cmaFormSheet(
            sheetName = "CMA Form II",
            table = cmaBundle.form2OperatingStatement,
            colWidths = yrWideColWidths,
            businessName = biz
        )
        val s10 = cmaFormSheet(
            sheetName = "CMA Form III",
            table = cmaBundle.form3BalanceSheetAnalysis,
            colWidths = listOf(40.0) + List(bsAll.size) { 15.0 },
            businessName = biz
        )
        val s11 = cmaFormSheet(
            sheetName = "CMA Form IV",
            table = cmaBundle.form4CurrentAssetsLiabilities,
            colWidths = yrWideColWidths,
            businessName = biz
        )
        val s12 = cmaFormSheet(
            sheetName = "CMA Form V (MPBF)",
            table = cmaBundle.form5MpbfAssessment,
            colWidths = yrWideColWidths,
            businessName = biz
        )
        val s13 = cmaFormSheet(
            sheetName = "CMA Form VI",
            table = cmaBundle.form6FundFlowStatement,
            colWidths = yrWideColWidths,
            businessName = biz
        )
        val s14 = cmaFormSheet(
            sheetName = "CMA Form VII Ratios",
            table = cmaBundle.form7FinancialIndicators,
            colWidths = yrWideColWidths,
            businessName = biz
        )

        // 15. Month-by-Month Loan Amortization Schedule (Full Tenure)
        val s15 = SheetData(
            name = "Amortization Monthly",
            colWidths = listOf(10.0, 10.0, 15.0, 18.0, 17.0, 17.0, 18.0, 18.0, 18.0, 18.0),
            rows = buildList {
                add(titleRow("MONTH-BY-MONTH LOAN AMORTIZATION SCHEDULE (${amort.tenureMonths} MONTHS) — $biz"))
                add(
                    headerRow(
                        "Month",
                        "Year",
                        "Phase",
                        "Opening Bal. (₹)",
                        "Principal (₹)",
                        "Interest (₹)",
                        "Installment (₹)",
                        "Closing Bal. (₹)",
                        "Cum. Principal (₹)",
                        "Cum. Interest (₹)"
                    )
                )
                if (amort.monthlyRows.isNotEmpty()) {
                    amort.monthlyRows.forEach { m ->
                        add(
                            listOf(
                                CellValue.Number(m.monthNumber.toDouble(), 3),
                                CellValue.Number(m.yearNumber.toDouble(), 3),
                                CellValue.Text(if (m.isMoratorium) "Moratorium" else "Repayment"),
                                CellValue.Number(round(m.openingBalance)),
                                CellValue.Number(round(m.principalPaid)),
                                CellValue.Number(round(m.interestPaid)),
                                CellValue.Number(round(m.totalInstallment)),
                                CellValue.Number(round(m.closingBalance)),
                                CellValue.Number(round(m.cumulativePrincipal)),
                                CellValue.Number(round(m.cumulativeInterest))
                            )
                        )
                    }
                    add(
                        listOf(
                            CellValue.Text("TOTAL", 4),
                            CellValue.Text("${amort.tenureYears} Yrs", 4),
                            CellValue.Text("${amort.repaymentMonths}m Repay", 4),
                            CellValue.Text("—", 4),
                            CellValue.Number(round(amort.totalPrincipalPaid), 5),
                            CellValue.Number(round(amort.totalTermLoanInterest), 5),
                            CellValue.Number(round(amort.totalPrincipalPaid + amort.totalTermLoanInterest), 5),
                            CellValue.Number(round(amort.monthlyRows.last().closingBalance), 5),
                            CellValue.Number(round(amort.totalPrincipalPaid), 5),
                            CellValue.Number(round(amort.totalTermLoanInterest), 5)
                        )
                    )
                } else {
                    add(textRow("No Term Loan selected (OD/CC revolving facility only). See Loan Repayment tab for annual OD/CC interest."))
                }
            }
        )

        // 16. Break-Even Point & Cash-Flow DSCR Analytics
        val bep = BreakEvenCalculator.calculate(r)
        val dscr = DscrCashFlowCalculator.calculate(r)
        val s16 = SheetData(
            name = "Break-Even & DSCR",
            colWidths = listOf(38.0) + List(n) { 16.0 },
            rows = listOf(
                titleRow("BREAK-EVEN POINT (CVP ANALYSIS) & CASH-FLOW DSCR — $biz"),
                headerRow(*yrHeaders.toTypedArray()),
                numRow("Projected Revenue / Gross Sales", bep.yearlyBreakdown.map { it.projectedSales }),
                numRow("Variable Costs (RM + Power + Selling)", bep.yearlyBreakdown.map { it.variableCosts }),
                totalRow("Contribution Margin", bep.yearlyBreakdown.map { it.contributionMargin }),
                decimalRow("P/V Ratio (Contribution Margin %)", bep.yearlyBreakdown.map { it.contributionMarginPct }),
                numRow("Fixed Operating & Interest Costs", bep.yearlyBreakdown.map { it.totalFixedCosts }),
                totalRow("Break-Even Sales (₹)", bep.yearlyBreakdown.map { it.breakEvenSales }),
                decimalRow("Break-Even Point (% of Sales)", bep.yearlyBreakdown.map { it.breakEvenPctOfSales }),
                numRow("Margin of Safety Sales (₹)", bep.yearlyBreakdown.map { it.marginOfSafetySales }),
                decimalRow("Margin of Safety (%)", bep.yearlyBreakdown.map { it.marginOfSafetyPct }),
                listOf(),
                titleRow("CASH-FLOW DEBT SERVICE COVERAGE RATIO (DSCR) — OVERALL: ${dscr.overallCashFlowDscr?.let { FormatUtils.formatRatio(it) } ?: "N/A"}"),
                headerRow(*yrHeaders.toTypedArray()),
                numRow("Operating Cash Flow (CFO)", dscr.yearlyBreakdown.map { it.operatingCashFlow }),
                numRow("Interest Added Back (TL + OD)", dscr.yearlyBreakdown.map { it.interestAddedBack }),
                totalRow("Cash Flow Available for Debt Service (CFADS)", dscr.yearlyBreakdown.map { it.cashFlowAvailableForDebtService }),
                totalRow("Total Debt Service (Principal + Interest)", dscr.yearlyBreakdown.map { it.totalDebtService }),
                numRow("Net Surplus After Debt Service", dscr.yearlyBreakdown.map { it.netSurplusAfterDebtService }),
                listOf(CellValue.Text("Cash-Flow DSCR (x)", 4)) + dscr.yearlyBreakdown.map {
                    it.cashFlowDscr?.let { v -> CellValue.Number(v, 6) } ?: CellValue.Text("N/A", 4)
                },
                listOf(CellValue.Text("Accrual DSCR (x)", 4)) + r.ratiosYears.map {
                    it.dscr?.let { v -> CellValue.Number(v, 6) } ?: CellValue.Text("N/A", 4)
                }
            )
        )

        return listOf(s1, s2, s3, s4, s5, s6, s7, s8, s9, s10, s11, s12, s13, s14, s15, s16)
    }

    private fun cmaFormSheet(
        sheetName: String,
        table: CmaFormTable,
        colWidths: List<Double>,
        businessName: String
    ): SheetData {
        return SheetData(
            name = sheetName,
            colWidths = colWidths,
            rows = listOf(
                titleRow("${table.formCode}: ${table.title.uppercase()} — $businessName"),
                textRow(table.subtitle),
                headerRow(*table.headers.toTypedArray())
            ) + convertStructuredRows(table.rows)
        )
    }

    private fun convertStructuredRows(rows: List<CmaTableRow>): List<List<CellValue>> =
        rows.map { row ->
            when (row.kind) {
                CmaRowKind.SECTION_HEADER -> listOf(CellValue.Text(row.label, 4))
                else -> {
                    val isTotalStyle = row.kind == CmaRowKind.TOTAL || row.kind == CmaRowKind.SUBTOTAL
                    val labelCell = CellValue.Text(row.label, if (isTotalStyle) 4 else 0)
                    val valueCells = row.values.mapIndexed { idx, display ->
                        val raw = row.rawNumbers.getOrNull(idx)
                        if (raw != null) {
                            val numStyle = when {
                                row.isDecimal -> 6
                                isTotalStyle -> 5
                                else -> 3
                            }
                            CellValue.Number(if (row.isDecimal) raw else round(raw), numStyle)
                        } else {
                            CellValue.Text(display, if (isTotalStyle) 4 else 0)
                        }
                    }
                    listOf(labelCell) + valueCells
                }
            }
        }

    private fun titleRow(title: String) = listOf(CellValue.Text(title, 1))
    private fun headerRow(vararg cols: String) = cols.map { CellValue.Text(it, 2) }
    private fun textRow(vararg cols: String) = cols.map { CellValue.Text(it, 0) }
    private fun numRow(label: String, vals: List<Double>) = listOf(CellValue.Text(label, 0)) + vals.map { CellValue.Number(round(it), 3) }
    private fun decimalRow(label: String, vals: List<Double>) = listOf(CellValue.Text(label, 0)) + vals.map { CellValue.Number(it, 6) }
    private fun totalRow(label: String, vals: List<Double>) = listOf(CellValue.Text(label, 4)) + vals.map { CellValue.Number(round(it), 5) }
    private fun costShareRow(label: String, amount: Double, total: Double) = listOf(
        CellValue.Text(label, 0),
        CellValue.Number(round(amount), 3),
        CellValue.Number(if (total > 0) (amount / total) * 100.0 else 0.0, 6)
    )

    private fun writeEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun buildContentTypes(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..sheetCount) {
            append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("""</Types>""")
    }

    private fun buildRootRels(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    private fun buildWorkbookXml(sheets: List<SheetData>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""")
        sheets.forEachIndexed { idx, s ->
            append("""<sheet name="${escapeXml(s.name)}" sheetId="${idx + 1}" r:id="rId${idx + 1}"/>""")
        }
        append("""</sheets></workbook>""")
    }

    private fun buildWorkbookRels(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..sheetCount) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        append("""<Relationship Id="rId${sheetCount + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("""</Relationships>""")
    }

    private fun buildStylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <numFmts count="2">
    <numFmt numFmtId="164" formatCode="#,##0"/>
    <numFmt numFmtId="165" formatCode="0.00"/>
  </numFmts>
  <fonts count="4">
    <font><sz val="10"/><color rgb="FF1E293B"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
    <font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
    <font><b/><sz val="10"/><color rgb="FF0D2B4E"/><name val="Calibri"/></font>
  </fonts>
  <fills count="4">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0D2B4E"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE6EEF7"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FFCBD5E1"/></left>
      <right style="thin"><color rgb="FFCBD5E1"/></right>
      <top style="thin"><color rgb="FFCBD5E1"/></top>
      <bottom style="thin"><color rgb="FFCBD5E1"/></bottom>
      <diagonal/>
    </border>
  </borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="7">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0"/>
    <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1"><alignment horizontal="right"/></xf>
    <xf numFmtId="0" fontId="3" fillId="3" borderId="1" xfId="0"/>
    <xf numFmtId="164" fontId="3" fillId="3" borderId="1" xfId="0" applyNumberFormat="1"><alignment horizontal="right"/></xf>
    <xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1"><alignment horizontal="right"/></xf>
  </cellXfs>
</styleSheet>"""

    private fun buildWorksheetXml(sheet: SheetData): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        if (sheet.colWidths.isNotEmpty()) {
            append("<cols>")
            sheet.colWidths.forEachIndexed { i, w ->
                append("""<col min="${i + 1}" max="${i + 1}" width="$w" customWidth="1"/>""")
            }
            append("</cols>")
        }
        append("<sheetData>")
        sheet.rows.forEachIndexed { rIdx, row ->
            val rowNum = rIdx + 1
            append("""<row r="$rowNum">""")
            row.forEachIndexed { cIdx, cell ->
                val ref = "${colLetter(cIdx)}$rowNum"
                when (cell) {
                    is CellValue.Text -> {
                        append("""<c r="$ref" s="${cell.style}" t="inlineStr"><is><t>${escapeXml(cell.value)}</t></is></c>""")
                    }
                    is CellValue.Number -> {
                        val safeVal = if (cell.value.isNaN() || cell.value.isInfinite()) 0.0 else cell.value
                        append("""<c r="$ref" s="${cell.style}"><v>$safeVal</v></c>""")
                    }
                }
            }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }

    private fun colLetter(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A'.code + (n % 26)).toChar())
            n = (n / 26) - 1
        }
        return sb.toString()
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
