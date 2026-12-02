package com.example.model

enum class LoanType(val displayName: String, val shortLabel: String) {
    TERM_LOAN("Term Loan (TL)", "Term Loan"),
    OD_CC("Overdraft / Cash Credit (OD/CC)", "OD / CC"),
    BOTH("Both TL & OD/CC", "Both TL + OD")
}

enum class MpbfMethod(val displayName: String, val description: String) {
    TURNOVER_NAYAK(
        "Turnover Method (Nayak)",
        "WC Req = 25% of Sales | Borrower Margin = 5% | Eligible Bank Finance = 20% of Sales"
    ),
    TANDON_METHOD_1(
        "MPBF Method I (Tandon)",
        "Borrower Margin = 25% of Working Capital Gap | MPBF = 75% of WCG"
    ),
    TANDON_METHOD_2(
        "MPBF Method II (Tandon)",
        "Borrower Margin = 25% of Total Current Assets | MPBF = WCG - 25% of TCA"
    )
}

enum class ValidationSeverity {
    PASS,
    WARNING,
    ERROR
}

data class MachineryItem(
    val id: String,
    val name: String,
    val specification: String,
    val quantity: Int,
    val unitCost: Double
) {
    val totalCost: Double get() = quantity * unitCost
}

data class EmploymentBreakdown(
    val skilledCount: Int,
    val semiSkilledCount: Int,
    val unskilledCount: Int,
    val avgMonthlyWagePerEmployee: Double
) {
    val totalEmployees: Int get() = skilledCount + semiSkilledCount + unskilledCount
    val annualWageEstimate: Double get() = totalEmployees * avgMonthlyWagePerEmployee * 12.0
}

data class IndustryTemplate(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val businessOverview: String,
    val productsAndServices: String,
    val marketPotential: String,
    val defaultInterestRate: Double,
    val defaultOdInterestRate: Double,
    val defaultTenureYears: Int,
    val defaultMoratoriumMonths: Int,
    val defaultPromoterMarginPct: Double,
    val defaultTermLoanShareWhenBoth: Double,
    // Project cost allocation weights (sum to 1.0)
    val machineryShare: Double,
    val furnitureFixturesShare: Double,
    val civilInteriorsShare: Double,
    val preOperativeShare: Double,
    val workingCapitalMarginShare: Double,
    // Operating & sales assumptions
    val salesToProjectCostRatio: Double,
    val capacityUtilizationYears: List<Double>, // 5 years, e.g. 60, 70, 80, 85, 90
    val rawMaterialPctOfSales: Double,
    val staffSalaryPctOfSales: Double,
    val powerUtilitiesPctOfSales: Double,
    val rentAdminPctOfSales: Double,
    val sellingMiscPctOfSales: Double,
    // Working capital cycle days
    val inventoryDays: Double,
    val receivableDays: Double,
    val payableDays: Double,
    val otherCurrentAssetsPct: Double,
    val otherCurrentLiabilitiesPct: Double,
    val defaultOdUtilizationPct: Double,
    val depreciationRatePct: Double,
    val taxRatePct: Double,
    val machineryBlueprints: List<Pair<String, Double>>, // (Name & spec, share of machinery budget)
    val employment: EmploymentBreakdown
)

data class ExistingLoanInput(
    val hasExistingLoan: Boolean = false,
    val bankName: String = "",
    val existingTermLoanBalance: Double = 0.0,
    val existingTermLoanRate: Double = 11.0,
    val existingTermLoanRemainingYears: Int = 3,
    val existingOdLimit: Double = 0.0,
    val existingOdUtilizedPct: Double = 75.0,
    val existingOdRate: Double = 11.5
)

data class ProjectInput(
    // Core required inputs
    val applicantBusinessName: String = "",
    val proprietorName: String = "",
    val businessAddress: String = "",
    val mobileNumber: String = "",
    val constitution: String = "Proprietorship",
    val industryId: String = "manufacturing",
    val loanAmountRequired: Double = 10_00_000.0, // Default ₹10 Lakh
    val useDefaultInterestRate: Boolean = true,
    val manualInterestRate: Double = 11.25,
    val manualOdInterestRate: Double = 11.50,
    val loanType: LoanType = LoanType.TERM_LOAN,
    val termLoanSplitPct: Double = 70.0, // Used when loanType == BOTH

    // Advanced Settings (auto-seeded from IndustryTemplate, editable by consultant)
    val loanTenureYears: Int = 5,
    val moratoriumMonths: Int = 6,
    val promoterContributionPct: Double = 20.0,
    val customProjectCostOverride: Double? = null,
    val customWorkingCapitalOverride: Double? = null,
    val capacityYear1Pct: Double = 60.0,
    val capacityYear2Pct: Double = 70.0,
    val capacityYear3Pct: Double = 80.0,
    val capacityYear4Pct: Double = 85.0,
    val capacityYear5Pct: Double = 90.0,
    val estimatedYear1SalesOverride: Double? = null,
    val annualSalesPriceGrowthPct: Double = 4.0,
    val rawMaterialPctOfSales: Double = 55.0,
    val staffSalaryPctOfSales: Double = 10.0,
    val powerUtilitiesPctOfSales: Double = 5.0,
    val rentAdminPctOfSales: Double = 6.0,
    val sellingMiscPctOfSales: Double = 4.0,
    val inventoryDays: Double = 35.0,
    val receivableDays: Double = 30.0,
    val payableDays: Double = 20.0,
    val odUtilizationPct: Double = 80.0,
    val depreciationRatePct: Double = 15.0,
    val taxRatePct: Double = 15.0,
    val proprietorDrawingsPct: Double = 15.0,
    val mpbfMethod: MpbfMethod = MpbfMethod.TURNOVER_NAYAK,
    val stockMarginPct: Double = 25.0,
    val debtorMarginPct: Double = 40.0,
    val existingLoan: ExistingLoanInput = ExistingLoanInput(),
    val customMachineryList: List<MachineryItem>? = null
)

data class ConsultantProfile(
    val consultantName: String = "",
    val firmName: String = "",
    val qualification: String = "Project Finance & CMA Consultant",
    val phone: String = "",
    val email: String = "",
    val officeAddress: String = "",
    val logoFilePath: String = "",
    val signatureFilePath: String = ""
)

data class ChecklistItem(
    val id: String,
    val title: String,
    val category: String,
    val isChecked: Boolean = false
)

// ==================== FINANCIAL OUTPUT MODELS ====================

data class ProjectCostBreakdown(
    val machineryAndEquipment: Double,
    val furnitureAndFixtures: Double,
    val civilWorksAndInteriors: Double,
    val preOperativeExpenses: Double,
    val workingCapitalMargin: Double,
    val totalFixedAssets: Double,
    val totalProjectCost: Double,
    val estimatedTotalWorkingCapital: Double
)

data class MeansOfFinance(
    val promoterContribution: Double,
    val promoterContributionPct: Double,
    val proposedTermLoan: Double,
    val proposedTermLoanPct: Double,
    val proposedOdCcLimit: Double,
    val assumedOdCcUtilized: Double,
    val totalCapitalEmployed: Double,
    val totalBankExposure: Double
)

data class TermLoanMonthRow(
    val monthNumber: Int,
    val yearNumber: Int,
    val isMoratorium: Boolean,
    val openingBalance: Double,
    val principalRepaid: Double,
    val interestCharged: Double,
    val totalInstallment: Double,
    val closingBalance: Double
)

data class LoanScheduleYear(
    val year: Int,
    val openingTermLoan: Double,
    val termLoanPrincipalRepaid: Double,
    val termLoanInterest: Double,
    val closingTermLoan: Double,
    val existingTlPrincipalRepaid: Double,
    val existingTlInterest: Double,
    val closingExistingTl: Double,
    val odSanctionedLimit: Double,
    val odAssumedUtilized: Double,
    val odInterest: Double,
    val existingOdLimit: Double,
    val existingOdUtilized: Double,
    val existingOdInterest: Double
) {
    val totalTermLoanPrincipal: Double get() = termLoanPrincipalRepaid + existingTlPrincipalRepaid
    val totalTermLoanInterest: Double get() = termLoanInterest + existingTlInterest
    val totalOdInterest: Double get() = odInterest + existingOdInterest
    val totalInterest: Double get() = totalTermLoanInterest + totalOdInterest
    val totalDebtService: Double get() = totalTermLoanPrincipal + totalTermLoanInterest
    val totalClosingTermDebt: Double get() = closingTermLoan + closingExistingTl
    val totalShortTermBankBorrowing: Double get() = odAssumedUtilized + existingOdUtilized
}

data class YearlyPnL(
    val year: Int,
    val capacityUtilizationPct: Double,
    val grossSales: Double,
    val rawMaterialCost: Double,
    val staffSalaries: Double,
    val powerAndUtilities: Double,
    val rentAndAdmin: Double,
    val sellingAndMisc: Double,
    val totalOperatingExpenses: Double,
    val grossProfit: Double,
    val ebitda: Double,
    val depreciation: Double,
    val ebit: Double,
    val interestOnTermLoan: Double,
    val interestOnOdCc: Double,
    val totalInterest: Double,
    val profitBeforeTax: Double,
    val incomeTax: Double,
    val profitAfterTax: Double,
    val proprietorDrawings: Double,
    val retainedProfit: Double,
    val cashAccrual: Double // PAT + Depreciation
)

data class YearlyBalanceSheet(
    val year: Int, // 0 = Opening, 1..5 = Projected Years
    // Liabilities & Equity
    val openingCapital: Double,
    val retainedEarningsAdded: Double,
    val netWorth: Double, // Tangible Net Worth (TNW)
    val proposedTermLoanBalance: Double,
    val existingTermLoanBalance: Double,
    val totalTermLiabilities: Double,
    val shortTermBankBorrowings: Double, // OD/CC Utilized (Proposed + Existing)
    val sundryCreditors: Double,
    val otherCurrentLiabilities: Double,
    val totalCurrentLiabilities: Double,
    val totalOutsideLiabilities: Double, // Term Liabilities + Total Current Liabilities
    val totalLiabilitiesAndEquity: Double,
    // Assets
    val grossFixedAssets: Double,
    val accumulatedDepreciation: Double,
    val netFixedAssets: Double,
    val inventory: Double,
    val receivables: Double,
    val cashAndBankBalance: Double,
    val otherCurrentAssets: Double,
    val totalCurrentAssets: Double,
    val totalAssets: Double
) {
    val balanceDifference: Double get() = totalAssets - totalLiabilitiesAndEquity
    val otherCurrentLiabilitiesExclBank: Double get() = sundryCreditors + otherCurrentLiabilities
}

data class YearlyCashFlow(
    val year: Int,
    val openingCash: Double,
    // Operating activities
    val profitAfterTax: Double,
    val depreciationAddBack: Double,
    val changeInInventory: Double, // negative when inventory increases
    val changeInReceivables: Double,
    val changeInOtherCurrentAssets: Double,
    val changeInCreditors: Double, // positive when creditors increase
    val changeInOtherCurrentLiabilities: Double,
    val cashFromOperations: Double,
    // Investing activities
    val capitalExpenditure: Double,
    val cashFromInvesting: Double,
    // Financing activities
    val changeInShortTermBankBorrowing: Double,
    val termLoanPrincipalRepaid: Double, // negative cash outflow
    val proprietorDrawings: Double, // negative cash outflow
    val cashFromFinancing: Double,
    // Net & Closing
    val netCashFlow: Double,
    val closingCash: Double
)

data class Cma1FacilityRow(
    val facilityName: String,
    val institution: String,
    val existingLimit: Double,
    val proposedLimit: Double,
    val totalLimit: Double,
    val interestRatePct: Double,
    val assumedUtilizationPct: Double?,
    val marginPct: Double,
    val repaymentTerms: String
)

data class Cma5MpbfYear(
    val year: Int,
    val projectedSales: Double,
    val totalCurrentAssets: Double,
    val otherCurrentLiabilities: Double, // Excl. Bank Borrowings
    val workingCapitalGap: Double, // TCA - OCL
    val actualNetWorkingCapital: Double, // TCA - Total CL
    // Method-specific results
    val turnoverWcRequirement25Pct: Double,
    val turnoverBorrowerMargin5Pct: Double,
    val turnoverEligibleBankFinance20Pct: Double,
    val tandon1MinNwc: Double,
    val tandon1Mpbf: Double,
    val tandon2MinNwc: Double,
    val tandon2Mpbf: Double,
    val selectedMethodMpbf: Double,
    val proposedBankFinance: Double,
    val excessBorrowingIfAny: Double,
    // Drawing Power (OD/CC)
    val paidStock: Double,
    val dpOnStock: Double,
    val dpOnReceivables: Double,
    val totalDrawingPower: Double,
    val effectiveDrawingLimit: Double
)

data class Cma6FundFlowYear(
    val year: Int,
    // Long-Term Sources
    val netProfitAfterTax: Double,
    val depreciation: Double,
    val increaseInTermLoan: Double,
    val totalLongTermSources: Double,
    // Long-Term Uses
    val fixedAssetAdditions: Double,
    val repaymentOfTermLoan: Double,
    val proprietorDrawings: Double,
    val totalLongTermUses: Double,
    val longTermSurplusDeficit: Double,
    // Working Capital Changes
    val increaseInCurrentAssets: Double,
    val increaseInCurrentLiabilitiesExclBank: Double,
    val increaseInShortTermBankBorrowing: Double,
    val netChangeInWorkingCapital: Double
)

data class YearlyRatios(
    val year: Int,
    val currentRatio: Double,
    val debtEquityRatio: Double,
    val tolToTnwRatio: Double,
    val dscr: Double?, // null if no term loan repayment in that year
    val interestCoverageRatio: Double?,
    val workingCapitalGap: Double,
    val netWorkingCapital: Double,
    val drawingPower: Double?,
    val grossProfitMarginPct: Double,
    val ebitdaMarginPct: Double,
    val netProfitMarginPct: Double,
    val breakEvenSales: Double,
    val breakEvenPct: Double
)

data class CmaData(
    val cma1Facilities: List<Cma1FacilityRow>,
    val cma2OperatingStatement: List<YearlyPnL>,
    val cma3BalanceSheetAnalysis: List<YearlyBalanceSheet>,
    val cma4CurrentAssetsLiabilities: List<YearlyBalanceSheet>,
    val cma5MpbfAssessment: List<Cma5MpbfYear>,
    val cma6FundFlowStatement: List<Cma6FundFlowYear>
)

data class ValidationFinding(
    val id: String,
    val title: String,
    val detail: String,
    val severity: ValidationSeverity
)

data class ReportSection(
    val number: Int,
    val id: String,
    val title: String,
    val narrative: String,
    val isEditable: Boolean = true
)

data class ProjectReportOutput(
    val input: ProjectInput,
    val template: IndustryTemplate,
    val effectiveTermLoanRate: Double,
    val effectiveOdRate: Double,
    val projectCost: ProjectCostBreakdown,
    val meansOfFinance: MeansOfFinance,
    val machineryItems: List<MachineryItem>,
    val monthlyTermLoanSchedule: List<TermLoanMonthRow>,
    val annualLoanSchedule: List<LoanScheduleYear>,
    val pnlYears: List<YearlyPnL>,
    val openingBalanceSheet: YearlyBalanceSheet,
    val balanceSheetYears: List<YearlyBalanceSheet>,
    val cashFlowYears: List<YearlyCashFlow>,
    val ratiosYears: List<YearlyRatios>,
    val averageDscr: Double?,
    val averageCurrentRatio: Double,
    val averageTolTnw: Double,
    val averageDebtEquity: Double,
    val totalTermLoanInterest5Yr: Double,
    val totalOdInterest5Yr: Double,
    val cma: CmaData,
    val validationFindings: List<ValidationFinding>,
    val defaultSections: List<ReportSection>,
    val generatedDateLabel: String
) {
    val hasErrors: Boolean get() = validationFindings.any { it.severity == ValidationSeverity.ERROR }
    val warningCount: Int get() = validationFindings.count { it.severity == ValidationSeverity.WARNING }
    val errorCount: Int get() = validationFindings.count { it.severity == ValidationSeverity.ERROR }
}
