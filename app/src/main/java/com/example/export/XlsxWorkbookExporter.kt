package com.example.export

import com.example.engine.FormatUtils
import com.example.model.ConsultantProfile
import com.example.model.ProjectReportOutput
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.round

/**
 * Pure Kotlin Standards-Compliant OOXML (.xlsx) Financial Workbook Generator.
 *
 * Generates all 14 required banking sheets with navy header styles, currency/numeric cells,
 * bold total rows, and readable column widths—compatible with Excel, Google Sheets, and LibreOffice.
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
        val sheets = buildAll14Sheets(report, consultant)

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

    private fun buildAll14Sheets(
        r: ProjectReportOutput,
        consultant: ConsultantProfile
    ): List<SheetData> {
        val biz = r.input.applicantBusinessName.ifBlank { "Proposed ${r.template.name} Enterprise" }
        val yrHeaders = listOf("Particulars (Estimated ₹)", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5")

        // 1. Project Inputs
        val s1 = SheetData(
            name = "Project Inputs",
            colWidths = listOf(36.0, 34.0, 28.0),
            rows = listOf(
                titleRow("LOANREPORT PRO — PROJECT INPUTS & ASSUMPTIONS (ESTIMATED PROJECTIONS)"),
                headerRow("Parameter", "Selected Value", "Notes / Basis"),
                textRow("Applicant / Business Name", biz, r.input.constitution),
                textRow("Proprietor / Promoter", r.input.proprietorName.ifBlank { "Applicant" }, r.input.mobileNumber),
                textRow("Industry / Business Type", r.template.name, r.template.category),
                textRow("Loan Type", r.input.loanType.displayName, "Generated ${r.generatedDateLabel}"),
                numRow("Loan Amount Required (₹)", listOf(r.input.loanAmountRequired)),
                textRow("Interest Rate Source", if (r.input.useDefaultInterestRate) "Default Industry Rate (Estimate)" else "Manual Override", "Editable modeling estimate"),
                decimalRow("Effective Term Loan Interest Rate (%)", listOf(r.effectiveTermLoanRate)),
                decimalRow("Effective OD/CC Interest Rate (%)", listOf(r.effectiveOdRate)),
                numRow("Loan Tenure (Years)", listOf(r.input.loanTenureYears.toDouble())),
                numRow("Moratorium Period (Months)", listOf(r.input.moratoriumMonths.toDouble())),
                decimalRow("Promoter Contribution (%)", listOf(r.input.promoterContributionPct)),
                decimalRow("OD/CC Assumed Utilization (%)", listOf(r.input.odUtilizationPct)),
                textRow("MPBF Method", r.input.mpbfMethod.displayName, r.input.mpbfMethod.description),
                decimalRow("Inventory / Receivable / Payable Days", listOf(r.input.inventoryDays, r.input.receivableDays, r.input.payableDays)),
                textRow("Prepared By (Consultant)", consultant.consultantName.ifBlank { "LoanReport Pro" }, consultant.firmName),
                textRow("Disclaimer", "Estimated Projections Only", "No historical statements fabricated; does not guarantee bank sanction.")
            )
        )

        // 2. Project Cost
        val pc = r.projectCost
        val s2 = SheetData(
            name = "Project Cost",
            colWidths = listOf(42.0, 20.0, 16.0),
            rows = listOf(
                titleRow("PROJECT COST BREAKDOWN — $biz"),
                headerRow("Cost Head", "Amount (₹)", "Share %"),
                costShareRow("Machinery & Operational Equipment", pc.machineryAndEquipment, pc.totalProjectCost),
                costShareRow("Furniture, Fixtures & Office Setup", pc.furnitureAndFixtures, pc.totalProjectCost),
                costShareRow("Civil Works, Shed & Interiors", pc.civilWorksAndInteriors, pc.totalProjectCost),
                costShareRow("Pre-Operative & Preliminary Expenses", pc.preOperativeExpenses, pc.totalProjectCost),
                totalRow("Sub-Total Fixed Assets", listOf(pc.totalFixedAssets)),
                costShareRow("Working Capital Requirement / Margin", pc.totalProjectCost - pc.totalFixedAssets, pc.totalProjectCost),
                totalRow("TOTAL PROJECT COST", listOf(pc.totalProjectCost)),
                listOf(),
                headerRow("Machinery Item", "Quantity", "Total Cost (₹)")
            ) + r.machineryItems.map { m ->
                listOf(CellValue.Text(m.name), CellValue.Number(m.quantity.toDouble(), 3), CellValue.Number(m.totalCost, 3))
            }
        )

        // 3. Means of Finance
        val mf = r.meansOfFinance
        val s3 = SheetData(
            name = "Means of Finance",
            colWidths = listOf(44.0, 22.0, 18.0),
            rows = listOf(
                titleRow("MEANS OF FINANCE — $biz"),
                headerRow("Source of Finance", "Amount (₹)", "Rate / Note"),
                listOf(CellValue.Text("Promoter's Contribution / Margin"), CellValue.Number(mf.promoterContribution), CellValue.Text(FormatUtils.formatPercent(mf.promoterContributionPct))),
                listOf(CellValue.Text("Proposed Term Loan"), CellValue.Number(mf.proposedTermLoan), CellValue.Text("${FormatUtils.formatPercent(r.effectiveTermLoanRate, 2)} p.a.")),
                listOf(CellValue.Text("Proposed OD/CC Sanctioned Limit"), CellValue.Number(mf.proposedOdCcLimit), CellValue.Text("${FormatUtils.formatPercent(r.effectiveOdRate, 2)} p.a.")),
                listOf(CellValue.Text("Assumed OD/CC Utilized (for Interest)"), CellValue.Number(mf.assumedOdCcUtilized), CellValue.Text("${FormatUtils.formatPercent(r.input.odUtilizationPct, 0)} utilization")),
                totalRow("Total Capital & Credit Facilities", listOf(mf.totalCapitalEmployed)),
                totalRow("Total Bank Exposure (TL + OD Limit)", listOf(mf.totalBankExposure))
            )
        )

        // 4. Projected P&L
        val s4 = SheetData(
            name = "Projected P&L",
            colWidths = listOf(36.0, 16.0, 16.0, 16.0, 16.0, 16.0),
            rows = listOf(
                titleRow("PROJECTED PROFIT & LOSS STATEMENT (ESTIMATED) — $biz"),
                headerRow(*yrHeaders.toTypedArray()),
                decimalRow("Capacity Utilization (%)", r.pnlYears.map { it.capacityUtilizationPct }),
                totalRow("Gross Sales", r.pnlYears.map { it.grossSales }),
                numRow("Raw Material / Purchases", r.pnlYears.map { it.rawMaterialCost }),
                numRow("Staff Salaries & Wages", r.pnlYears.map { it.staffSalaries }),
                numRow("Power, Fuel & Utilities", r.pnlYears.map { it.powerAndUtilities }),
                numRow("Rent, Repairs & Admin", r.pnlYears.map { it.rentAndAdmin }),
                numRow("Selling & Misc Expenses", r.pnlYears.map { it.sellingAndMisc }),
                totalRow("Total Operating Expenses", r.pnlYears.map { it.totalOperatingExpenses }),
                totalRow("Gross Profit", r.pnlYears.map { it.grossProfit }),
                totalRow("EBITDA (PBDIT)", r.pnlYears.map { it.ebitda }),
                numRow("Less: Depreciation (WDV)", r.pnlYears.map { it.depreciation }),
                numRow("EBIT (Operating Profit)", r.pnlYears.map { it.ebit }),
                numRow("Less: Interest on Term Loan", r.pnlYears.map { it.interestOnTermLoan }),
                numRow("Less: Interest on OD/CC", r.pnlYears.map { it.interestOnOdCc }),
                totalRow("Profit Before Tax (PBT)", r.pnlYears.map { it.profitBeforeTax }),
                numRow("Less: Income Tax", r.pnlYears.map { it.incomeTax }),
                totalRow("Net Profit After Tax (PAT)", r.pnlYears.map { it.profitAfterTax }),
                numRow("Less: Proprietor Drawings", r.pnlYears.map { it.proprietorDrawings }),
                totalRow("Retained Profit Transferred to BS", r.pnlYears.map { it.retainedProfit }),
                totalRow("Cash Accrual (PAT + Depreciation)", r.pnlYears.map { it.cashAccrual })
            )
        )

        // 5. Projected Balance Sheet
        val bsAll = listOf(r.openingBalanceSheet) + r.balanceSheetYears
        val bsHeaders = listOf("Balance Sheet (Estimated ₹)", "Opening", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5")
        val s5 = SheetData(
            name = "Projected Balance Sheet",
            colWidths = listOf(36.0, 15.0, 15.0, 15.0, 15.0, 15.0, 15.0),
            rows = listOf(
                titleRow("PROJECTED BALANCE SHEET (OPENING & YEARS 1–5) — $biz"),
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
                numRow("Inventory", bsAll.map { it.inventory }),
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
            colWidths = listOf(36.0, 16.0, 16.0, 16.0, 16.0, 16.0),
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

        // 7. Loan Repayment
        val s7 = SheetData(
            name = "Loan Repayment",
            colWidths = listOf(14.0, 18.0, 18.0, 18.0, 18.0, 18.0, 18.0, 18.0),
            rows = listOf(
                titleRow("ANNUAL LOAN REPAYMENT & OD/CC INTEREST SCHEDULE — $biz"),
                headerRow("Year", "Opening TL", "TL Principal", "TL Interest", "Closing TL", "OD Limit", "OD Utilized", "OD Interest")
            ) + r.annualLoanSchedule.map { y ->
                listOf(
                    CellValue.Text("Year ${y.year}"),
                    CellValue.Number(y.openingTermLoan),
                    CellValue.Number(y.totalTermLoanPrincipal),
                    CellValue.Number(y.totalTermLoanInterest),
                    CellValue.Number(y.totalClosingTermDebt),
                    CellValue.Number(y.odSanctionedLimit + y.existingOdLimit),
                    CellValue.Number(y.totalShortTermBankBorrowing),
                    CellValue.Number(y.totalOdInterest)
                )
            } + listOf(
                listOf(
                    CellValue.Text("5-Yr Total", 4),
                    CellValue.Text("—", 4),
                    CellValue.Number(r.annualLoanSchedule.sumOf { it.totalTermLoanPrincipal }, 5),
                    CellValue.Number(r.totalTermLoanInterest5Yr, 5),
                    CellValue.Number(r.annualLoanSchedule.last().totalClosingTermDebt, 5),
                    CellValue.Text("—", 4),
                    CellValue.Text("—", 4),
                    CellValue.Number(r.totalOdInterest5Yr, 5)
                )
            )
        )

        // 8. CMA 1
        val s8 = SheetData(
            name = "CMA 1",
            colWidths = listOf(34.0, 22.0, 16.0, 16.0, 16.0, 12.0, 34.0),
            rows = listOf(
                titleRow("CMA 1: PARTICULARS OF EXISTING & PROPOSED BANK FACILITIES"),
                headerRow("Facility Name", "Bank / Institution", "Existing (₹)", "Proposed (₹)", "Total Limit (₹)", "Rate (%)", "Repayment / Utilization Terms")
            ) + r.cma.cma1Facilities.map { row ->
                listOf(
                    CellValue.Text(row.facilityName),
                    CellValue.Text(row.institution),
                    CellValue.Number(row.existingLimit),
                    CellValue.Number(row.proposedLimit),
                    CellValue.Number(row.totalLimit),
                    CellValue.Number(row.interestRatePct, 6),
                    CellValue.Text(row.repaymentTerms)
                )
            }
        )

        // 9. CMA 2
        val s9 = SheetData(
            name = "CMA 2",
            colWidths = listOf(36.0, 16.0, 16.0, 16.0, 16.0, 16.0),
            rows = listOf(
                titleRow("CMA 2: OPERATING STATEMENT (ESTIMATED)"),
                headerRow(*yrHeaders.toTypedArray()),
                totalRow("Gross Sales", r.cma.cma2OperatingStatement.map { it.grossSales }),
                numRow("Raw Material / Purchases", r.cma.cma2OperatingStatement.map { it.rawMaterialCost }),
                numRow("Direct Staff & Wages", r.cma.cma2OperatingStatement.map { it.staffSalaries }),
                numRow("Power & Utilities", r.cma.cma2OperatingStatement.map { it.powerAndUtilities }),
                totalRow("Gross Profit", r.cma.cma2OperatingStatement.map { it.grossProfit }),
                numRow("Admin, Rent & Selling Expenses", r.cma.cma2OperatingStatement.map { it.rentAndAdmin + it.sellingAndMisc }),
                totalRow("EBITDA (PBDIT)", r.cma.cma2OperatingStatement.map { it.ebitda }),
                numRow("Depreciation", r.cma.cma2OperatingStatement.map { it.depreciation }),
                numRow("Interest on Term Loan", r.cma.cma2OperatingStatement.map { it.interestOnTermLoan }),
                numRow("Interest on OD/CC", r.cma.cma2OperatingStatement.map { it.interestOnOdCc }),
                totalRow("Profit Before Tax", r.cma.cma2OperatingStatement.map { it.profitBeforeTax }),
                numRow("Provision for Tax", r.cma.cma2OperatingStatement.map { it.incomeTax }),
                totalRow("Net Profit (PAT)", r.cma.cma2OperatingStatement.map { it.profitAfterTax })
            )
        )

        // 10. CMA 3
        val s10 = SheetData(
            name = "CMA 3",
            colWidths = listOf(36.0, 16.0, 16.0, 16.0, 16.0, 16.0),
            rows = listOf(
                titleRow("CMA 3: ANALYSIS OF BALANCE SHEET"),
                headerRow(*yrHeaders.toTypedArray()),
                numRow("Short-Term Bank Borrowings (OD/CC)", r.cma.cma3BalanceSheetAnalysis.map { it.shortTermBankBorrowings }),
                numRow("Other Current Liabilities & Creditors", r.cma.cma3BalanceSheetAnalysis.map { it.otherCurrentLiabilitiesExclBank }),
                totalRow("Total Current Liabilities", r.cma.cma3BalanceSheetAnalysis.map { it.totalCurrentLiabilities }),
                numRow("Term Liabilities (TL)", r.cma.cma3BalanceSheetAnalysis.map { it.totalTermLiabilities }),
                totalRow("Total Outside Liabilities (TOL)", r.cma.cma3BalanceSheetAnalysis.map { it.totalOutsideLiabilities }),
                totalRow("Tangible Net Worth (TNW)", r.cma.cma3BalanceSheetAnalysis.map { it.netWorth }),
                totalRow("TOTAL LIABILITIES", r.cma.cma3BalanceSheetAnalysis.map { it.totalLiabilitiesAndEquity }),
                numRow("Total Current Assets", r.cma.cma3BalanceSheetAnalysis.map { it.totalCurrentAssets }),
                numRow("Net Fixed Assets", r.cma.cma3BalanceSheetAnalysis.map { it.netFixedAssets }),
                totalRow("TOTAL ASSETS", r.cma.cma3BalanceSheetAnalysis.map { it.totalAssets })
            )
        )

        // 11. CMA 4
        val s11 = SheetData(
            name = "CMA 4",
            colWidths = listOf(36.0, 16.0, 16.0, 16.0, 16.0, 16.0),
            rows = listOf(
                titleRow("CMA 4: COMPARATIVE STATEMENT OF CURRENT ASSETS & CURRENT LIABILITIES"),
                headerRow(*yrHeaders.toTypedArray()),
                numRow("Inventory", r.cma.cma4CurrentAssetsLiabilities.map { it.inventory }),
                numRow("Trade Receivables", r.cma.cma4CurrentAssetsLiabilities.map { it.receivables }),
                numRow("Cash & Bank Balance", r.cma.cma4CurrentAssetsLiabilities.map { it.cashAndBankBalance }),
                numRow("Other Current Assets", r.cma.cma4CurrentAssetsLiabilities.map { it.otherCurrentAssets }),
                totalRow("Total Current Assets", r.cma.cma4CurrentAssetsLiabilities.map { it.totalCurrentAssets }),
                numRow("Sundry Creditors", r.cma.cma4CurrentAssetsLiabilities.map { it.sundryCreditors }),
                numRow("Other Current Liabilities", r.cma.cma4CurrentAssetsLiabilities.map { it.otherCurrentLiabilities }),
                numRow("Short-Term Bank Borrowings (OD/CC)", r.cma.cma4CurrentAssetsLiabilities.map { it.shortTermBankBorrowings }),
                totalRow("Total Current Liabilities", r.cma.cma4CurrentAssetsLiabilities.map { it.totalCurrentLiabilities })
            )
        )

        // 12. CMA 5
        val s12 = SheetData(
            name = "CMA 5",
            colWidths = listOf(40.0, 16.0, 16.0, 16.0, 16.0, 16.0),
            rows = listOf(
                titleRow("CMA 5: MAXIMUM PERMISSIBLE BANK FINANCE (MPBF) & DRAWING POWER"),
                headerRow(*yrHeaders.toTypedArray()),
                numRow("Projected Annual Sales", r.cma.cma5MpbfAssessment.map { it.projectedSales }),
                numRow("Total Current Assets (TCA)", r.cma.cma5MpbfAssessment.map { it.totalCurrentAssets }),
                numRow("Less: Other Current Liabilities (Excl. Bank)", r.cma.cma5MpbfAssessment.map { it.otherCurrentLiabilities }),
                totalRow("Working Capital Gap (WCG)", r.cma.cma5MpbfAssessment.map { it.workingCapitalGap }),
                numRow("Actual Net Working Capital (NWC)", r.cma.cma5MpbfAssessment.map { it.actualNetWorkingCapital }),
                numRow("Turnover Method: 25% WC Requirement", r.cma.cma5MpbfAssessment.map { it.turnoverWcRequirement25Pct }),
                numRow("Turnover Method: 5% Borrower Margin", r.cma.cma5MpbfAssessment.map { it.turnoverBorrowerMargin5Pct }),
                numRow("Turnover Method: 20% Eligible Bank Finance", r.cma.cma5MpbfAssessment.map { it.turnoverEligibleBankFinance20Pct }),
                numRow("Tandon Method I MPBF", r.cma.cma5MpbfAssessment.map { it.tandon1Mpbf }),
                numRow("Tandon Method II MPBF", r.cma.cma5MpbfAssessment.map { it.tandon2Mpbf }),
                totalRow("Selected MPBF (${r.input.mpbfMethod.displayName})", r.cma.cma5MpbfAssessment.map { it.selectedMethodMpbf }),
                numRow("Proposed OD/CC Bank Limit", r.cma.cma5MpbfAssessment.map { it.proposedBankFinance }),
                numRow("Excess Borrowing (if any)", r.cma.cma5MpbfAssessment.map { it.excessBorrowingIfAny }),
                numRow("Paid Stock (Inventory - Creditors)", r.cma.cma5MpbfAssessment.map { it.paidStock }),
                numRow("DP on Stock", r.cma.cma5MpbfAssessment.map { it.dpOnStock }),
                numRow("DP on Receivables", r.cma.cma5MpbfAssessment.map { it.dpOnReceivables }),
                totalRow("Total Drawing Power (DP)", r.cma.cma5MpbfAssessment.map { it.totalDrawingPower })
            )
        )

        // 13. CMA 6
        val s13 = SheetData(
            name = "CMA 6",
            colWidths = listOf(40.0, 16.0, 16.0, 16.0, 16.0, 16.0),
            rows = listOf(
                titleRow("CMA 6: FUND FLOW STATEMENT"),
                headerRow(*yrHeaders.toTypedArray()),
                numRow("Net Profit After Tax", r.cma.cma6FundFlowStatement.map { it.netProfitAfterTax }),
                numRow("Add: Depreciation", r.cma.cma6FundFlowStatement.map { it.depreciation }),
                totalRow("Total Long-Term Sources", r.cma.cma6FundFlowStatement.map { it.totalLongTermSources }),
                numRow("Fixed Asset Additions", r.cma.cma6FundFlowStatement.map { it.fixedAssetAdditions }),
                numRow("Repayment of Term Loan", r.cma.cma6FundFlowStatement.map { it.repaymentOfTermLoan }),
                numRow("Proprietor Drawings", r.cma.cma6FundFlowStatement.map { it.proprietorDrawings }),
                totalRow("Total Long-Term Uses", r.cma.cma6FundFlowStatement.map { it.totalLongTermUses }),
                totalRow("Long-Term Surplus / (Deficit)", r.cma.cma6FundFlowStatement.map { it.longTermSurplusDeficit }),
                numRow("Increase in Current Assets", r.cma.cma6FundFlowStatement.map { it.increaseInCurrentAssets }),
                numRow("Increase in CL (Excl. Bank)", r.cma.cma6FundFlowStatement.map { it.increaseInCurrentLiabilitiesExclBank }),
                numRow("Increase in Short-Term Bank Borrowings", r.cma.cma6FundFlowStatement.map { it.increaseInShortTermBankBorrowing }),
                totalRow("Net Change in Working Capital (Matches Surplus)", r.cma.cma6FundFlowStatement.map { it.netChangeInWorkingCapital })
            )
        )

        // 14. Financial Ratios
        val s14 = SheetData(
            name = "Financial Ratios",
            colWidths = listOf(36.0, 15.0, 15.0, 15.0, 15.0, 15.0),
            rows = listOf(
                titleRow("KEY FINANCIAL & BANKING APPRAISAL RATIOS — $biz"),
                headerRow("Ratio / Metric", "Year 1", "Year 2", "Year 3", "Year 4", "Year 5"),
                decimalRow("Current Ratio (x)", r.ratiosYears.map { it.currentRatio }),
                decimalRow("Debt-Equity Ratio (x)", r.ratiosYears.map { it.debtEquityRatio }),
                decimalRow("TOL / TNW (x)", r.ratiosYears.map { it.tolToTnwRatio }),
                listOf(CellValue.Text("DSCR (x)")) + r.ratiosYears.map { it.dscr?.let { d -> CellValue.Number(d, 6) } ?: CellValue.Text("N/A") },
                listOf(CellValue.Text("Interest Coverage Ratio (x)")) + r.ratiosYears.map { it.interestCoverageRatio?.let { i -> CellValue.Number(i, 6) } ?: CellValue.Text("N/A") },
                numRow("Working Capital Gap (₹)", r.ratiosYears.map { it.workingCapitalGap }),
                numRow("Net Working Capital (₹)", r.ratiosYears.map { it.netWorkingCapital }),
                listOf(CellValue.Text("Drawing Power (₹)")) + r.ratiosYears.map { it.drawingPower?.let { dp -> CellValue.Number(dp, 3) } ?: CellValue.Text("N/A") },
                decimalRow("Gross Profit Margin (%)", r.ratiosYears.map { it.grossProfitMarginPct }),
                decimalRow("EBITDA Margin (%)", r.ratiosYears.map { it.ebitdaMarginPct }),
                decimalRow("Net Profit Margin (%)", r.ratiosYears.map { it.netProfitMarginPct }),
                numRow("Break-Even Sales (₹)", r.ratiosYears.map { it.breakEvenSales }),
                decimalRow("Break-Even Point (% of Sales)", r.ratiosYears.map { it.breakEvenPct })
            )
        )

        return listOf(s1, s2, s3, s4, s5, s6, s7, s8, s9, s10, s11, s12, s13, s14)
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
