package com.example.model

import androidx.compose.runtime.Immutable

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

@Immutable
data class MachineryItem(
    val id: String,
    val name: String,
    val specification: String,
    val quantity: Int,
    val unitCost: Double
) {
    val totalCost: Double get() = quantity * unitCost
}

@Immutable
data class MachineryQuotation(
    val id: String,
    val fileName: String,
    val localFilePath: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val vendorName: String = "",
    val quotedAmount: Double? = null
)

enum class SubsidySchemeType(val displayName: String) {
    NONE("None"),
    PMEGP("PMEGP"),
    CMEGP("CMEGP")
}

enum class SubsidyBeneficiaryCategory(
    val displayName: String,
    val shortLabel: String,
    val subsidyPct: Double,
    val promoterMarginPct: Double
) {
    GENERAL_URBAN("General Category — Urban", "Gen Urban (15%)", 15.0, 10.0),
    GENERAL_RURAL("General Category — Rural", "Gen Rural (25%)", 25.0, 10.0),
    SPECIAL_URBAN("Special (SC/ST/Women/OBC/Min.) — Urban", "Special Urban (25%)", 25.0, 5.0),
    SPECIAL_RURAL("Special (SC/ST/Women/OBC/Min.) — Rural", "Special Rural (35%)", 35.0, 5.0)
}

@Immutable
data class SubsidyConfig(
    val scheme: SubsidySchemeType = SubsidySchemeType.NONE,
    val category: SubsidyBeneficiaryCategory = SubsidyBeneficiaryCategory.GENERAL_URBAN,
    val lockInYears: Int = 3
) {
    val isActive: Boolean get() = scheme != SubsidySchemeType.NONE
    val subsidyPct: Double get() = if (isActive) category.subsidyPct else 0.0
    val requiredPromoterMarginPct: Double get() = if (isActive) category.promoterMarginPct else 20.0
}

@Immutable
data class SubsidyBreakdown(
    val scheme: SubsidySchemeType,
    val category: SubsidyBeneficiaryCategory,
    val subsidyPct: Double,
    val subsidyAmount: Double,
    val promoterMarginPct: Double,
    val promoterMarginAmount: Double,
    val lockInYears: Int,
    val interestSavedDuringLockIn: Double,
    val effectiveNetLoanAfterAdjustment: Double,
    val schemeCeilingNote: String
)

@Immutable
data class ProductPricingItem(
    val id: String,
    val name: String,
    val unit: String = "Units",
    val annualCapacityUnits: Double,
    val year1UtilizationPct: Double = 70.0,
    val sellingPricePerUnit: Double
) {
    val year1Volume: Double get() = annualCapacityUnits * (year1UtilizationPct.coerceIn(1.0, 100.0) / 100.0)
    val year1Revenue: Double get() = year1Volume * sellingPricePerUnit
}

@Immutable
data class FixedAssetItem(
    val id: String,
    val name: String,
    val category: String = "Plant & Machinery",
    val cost: Double,
    val depreciationRatePct: Double = 15.0
)

@Immutable
data class FixedAssetDepreciationRow(
    val assetId: String,
    val name: String,
    val category: String,
    val grossCost: Double,
    val depreciationRatePct: Double,
    val yearlyDepreciation: List<Double>,
    val yearlyClosingWdv: List<Double>
)

@Immutable
data class HistoricalYearInput(
    val label: String,
    val isProvisional: Boolean = false,
    val grossSales: Double,
    val rawMaterialCost: Double,
    val operatingExpenses: Double,
    val depreciation: Double,
    val interest: Double,
    val incomeTax: Double,
    val netFixedAssets: Double,
    val inventory: Double,
    val receivables: Double,
    val cashAndBank: Double,
    val netWorth: Double,
    val termLoanBalance: Double,
    val shortTermBankBorrowing: Double,
    val sundryCreditors: Double
)

@Immutable
data class HistoricalYearSnapshot(
    val label: String,
    val isProvisional: Boolean,
    val pnl: YearlyPnL,
    val balanceSheet: YearlyBalanceSheet
)

enum class CompactPdfSection(
    val id: String,
    val number: Int,
    val title: String,
    val badge: String,
    val estPages: Double,
    val isEssential: Boolean = false
) {
    COVER_SUMMARY("cover_summary", 1, "Cover & Executive Summary", "EXECUTIVE", 1.0, isEssential = true),
    APPLICANT_PROFILE("applicant_profile", 2, "Applicant KYC & Proposal", "KYC", 0.5),
    BUSINESS_MARKET("business_market", 3, "Project Background Details (2 Pages)", "BACKGROUND", 2.0),
    COST_MEANS_SUBSIDY("cost_means_subsidy", 4, "Project Cost, Finance & Subsidy", "CAPEX", 0.7),
    ASSETS_MACHINERY("assets_machinery", 5, "Fixed Assets, Machinery & Dep.", "ASSETS", 0.6),
    SALES_WC_NORMS("sales_wc_norms", 6, "Sales Capacity, Cost & WC Norms", "NORMS", 0.6),
    DETAILED_PNL_BEP("detailed_pnl_bep", 7, "Detailed P&L & Break-Even", "CMA FORM II", 1.5, isEssential = true),
    BALANCE_SHEET("balance_sheet", 8, "Balance Sheet (CMA Form III)", "CMA FORM III", 0.9, isEssential = true),
    CASHFLOW_LOAN("cashflow_loan", 9, "Cash Flow & Loan Schedule", "LEDGER", 1.0),
    RATIOS_DSCR("ratios_dscr", 10, "Credit Ratios & CF-DSCR", "CMA FORM VII", 1.0),
    CMA_SCHEDULES("cma_schedules", 11, "CMA Forms I, IV, V & VI", "MPBF & FF", 1.2),
    VIABILITY_DISCLAIMER("viability_disclaimer", 12, "Viability Verdict & Disclaimer", "SUMMARY", 0.3)
}

@Immutable
data class EmploymentBreakdown(
    val skilledCount: Int,
    val semiSkilledCount: Int,
    val unskilledCount: Int,
    val avgMonthlyWagePerEmployee: Double
) {
    val totalEmployees: Int get() = skilledCount + semiSkilledCount + unskilledCount
    val annualWageEstimate: Double get() = totalEmployees * avgMonthlyWagePerEmployee * 12.0
}

@Immutable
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

@Immutable
data class ExistingLoanInput(
    val hasExistingLoan: Boolean = false,
    val bankName: String = "",
    val existingTermLoanBalance: Double = 0.0,
    val existingTermLoanRate: Double = 11.0,
    val existingTermLoanRemainingYears: Int = 3,
    val existingOdLimit: Double = 0.0,
    val existingOdUtilizedPct: Double = 100.0,
    val existingOdRate: Double = 11.5
)

@Immutable
data class ProjectDetailsInput(
    val whyTakenAndAdvantage: String = "",
    val marketFeasibility: String = "",
    val profitabilityDrivers: String = "",
    val competitorsAndCompetence: String = "",
    val futureProspects: String = ""
) {
    val hasCustomEntries: Boolean
        get() = whyTakenAndAdvantage.isNotBlank() ||
            marketFeasibility.isNotBlank() ||
            profitabilityDrivers.isNotBlank() ||
            competitorsAndCompetence.isNotBlank() ||
            futureProspects.isNotBlank()
}

@Immutable
data class ProjectInput(
    // Core required inputs
    val applicantBusinessName: String = "",
    val proprietorName: String = "",
    val businessAddress: String = "",
    val mobileNumber: String = "",
    val constitution: String = "Proprietorship",
    // Cover Page & Common Bank Submission Details
    val reportTitle: String = "",
    val submittedToBank: String = "",
    val bankBranchName: String = "",
    val loanSchemeName: String = "MSME General",
    val projectLocation: String = "",
    val reportPreparedDate: String = "",
    // Extended Applicant & Promoter KYC Details
    val emailAddress: String = "",
    val panNumber: String = "",
    val gstNumber: String = "",
    val udyamNumber: String = "",
    val promoterQualification: String = "",
    val businessStage: String = "New Enterprise",
    val industryId: String = "manufacturing",
    val loanAmountRequired: Double = 10_00_000.0, // Default ₹10 Lakh
    val useDefaultInterestRate: Boolean = true,
    val manualInterestRate: Double = 11.25,
    val manualOdInterestRate: Double = 11.50,
    val loanType: LoanType = LoanType.TERM_LOAN,
    val termLoanSplitPct: Double = 70.0, // Used when loanType == BOTH
    val customTermLoanAmount: Double? = null, // Exact editable TL amount (₹) when loanType == BOTH

    // Advanced Settings (auto-seeded from IndustryTemplate, editable by consultant)
    val loanTenureYears: Int = 5,
    val moratoriumMonths: Int = 6,
    val promoterContributionPct: Double = 20.0,
    val customProjectCostOverride: Double? = null,
    val customWorkingCapitalOverride: Double? = null,
    val capacityYear1Pct: Double = 100.0,
    val capacityYear2Pct: Double = 100.0,
    val capacityYear3Pct: Double = 100.0,
    val capacityYear4Pct: Double = 100.0,
    val capacityYear5Pct: Double = 100.0,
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
    val odUtilizationPct: Double = 100.0,
    val depreciationRatePct: Double = 15.0,
    val taxRatePct: Double = 15.0,
    val proprietorDrawingsPct: Double = 15.0,
    val mpbfMethod: MpbfMethod = MpbfMethod.TURNOVER_NAYAK,
    val stockMarginPct: Double = 25.0,
    val debtorMarginPct: Double = 40.0,
    val existingLoan: ExistingLoanInput = ExistingLoanInput(),
    val customMachineryList: List<MachineryItem>? = null,
    val machineryCostOverride: Double? = null,
    val machineryQuotations: List<MachineryQuotation> = emptyList(),
    // Advanced Banking Modules (backward-compatible defaults)
    val subsidyConfig: SubsidyConfig = SubsidyConfig(),
    val includeHistoricalYears: Boolean = false,
    val historicalYearOverrides: List<HistoricalYearInput> = emptyList(),
    val productPricingItems: List<ProductPricingItem> = emptyList(),
    val customFixedAssets: List<FixedAssetItem> = emptyList(),
    val disabledPdfSections: Set<String> = emptySet(),
    val projectDetails: ProjectDetailsInput = ProjectDetailsInput()
) {
    /**
     * Fingerprint of ONLY the numeric/structural inputs that affect financial calculations.
     * Editing identity/text fields (Name, Firm, Address, Scheme, Bank, KYC, etc.) or toggling
     * PDF sections keeps this key identical so the calculation engine can reuse cached projections in ~0ms.
     */
    fun financialCoreKey(): FinancialCoreKey = FinancialCoreKey(
        industryId = industryId,
        loanAmountRequired = loanAmountRequired,
        useDefaultInterestRate = useDefaultInterestRate,
        manualInterestRate = manualInterestRate,
        manualOdInterestRate = manualOdInterestRate,
        loanType = loanType,
        termLoanSplitPct = termLoanSplitPct,
        customTermLoanAmount = customTermLoanAmount,
        loanTenureYears = loanTenureYears,
        moratoriumMonths = moratoriumMonths,
        promoterContributionPct = promoterContributionPct,
        customProjectCostOverride = customProjectCostOverride,
        customWorkingCapitalOverride = customWorkingCapitalOverride,
        capacityYear1Pct = capacityYear1Pct,
        capacityYear2Pct = capacityYear2Pct,
        capacityYear3Pct = capacityYear3Pct,
        capacityYear4Pct = capacityYear4Pct,
        capacityYear5Pct = capacityYear5Pct,
        estimatedYear1SalesOverride = estimatedYear1SalesOverride,
        annualSalesPriceGrowthPct = annualSalesPriceGrowthPct,
        rawMaterialPctOfSales = rawMaterialPctOfSales,
        staffSalaryPctOfSales = staffSalaryPctOfSales,
        powerUtilitiesPctOfSales = powerUtilitiesPctOfSales,
        rentAdminPctOfSales = rentAdminPctOfSales,
        sellingMiscPctOfSales = sellingMiscPctOfSales,
        inventoryDays = inventoryDays,
        receivableDays = receivableDays,
        payableDays = payableDays,
        odUtilizationPct = odUtilizationPct,
        depreciationRatePct = depreciationRatePct,
        taxRatePct = taxRatePct,
        proprietorDrawingsPct = proprietorDrawingsPct,
        mpbfMethod = mpbfMethod,
        stockMarginPct = stockMarginPct,
        debtorMarginPct = debtorMarginPct,
        existingLoan = existingLoan,
        customMachineryList = customMachineryList,
        machineryCostOverride = machineryCostOverride,
        subsidyConfig = subsidyConfig,
        includeHistoricalYears = includeHistoricalYears,
        historicalYearOverrides = historicalYearOverrides,
        productPricingItems = productPricingItems,
        customFixedAssets = customFixedAssets
    )
}

@Immutable
data class FinancialCoreKey(
    val industryId: String,
    val loanAmountRequired: Double,
    val useDefaultInterestRate: Boolean,
    val manualInterestRate: Double,
    val manualOdInterestRate: Double,
    val loanType: LoanType,
    val termLoanSplitPct: Double,
    val customTermLoanAmount: Double? = null,
    val loanTenureYears: Int,
    val moratoriumMonths: Int,
    val promoterContributionPct: Double,
    val customProjectCostOverride: Double?,
    val customWorkingCapitalOverride: Double?,
    val capacityYear1Pct: Double,
    val capacityYear2Pct: Double,
    val capacityYear3Pct: Double,
    val capacityYear4Pct: Double,
    val capacityYear5Pct: Double,
    val estimatedYear1SalesOverride: Double?,
    val annualSalesPriceGrowthPct: Double,
    val rawMaterialPctOfSales: Double,
    val staffSalaryPctOfSales: Double,
    val powerUtilitiesPctOfSales: Double,
    val rentAdminPctOfSales: Double,
    val sellingMiscPctOfSales: Double,
    val inventoryDays: Double,
    val receivableDays: Double,
    val payableDays: Double,
    val odUtilizationPct: Double,
    val depreciationRatePct: Double,
    val taxRatePct: Double,
    val proprietorDrawingsPct: Double,
    val mpbfMethod: MpbfMethod,
    val stockMarginPct: Double,
    val debtorMarginPct: Double,
    val existingLoan: ExistingLoanInput,
    val customMachineryList: List<MachineryItem>?,
    val machineryCostOverride: Double?,
    val subsidyConfig: SubsidyConfig = SubsidyConfig(),
    val includeHistoricalYears: Boolean = false,
    val historicalYearOverrides: List<HistoricalYearInput> = emptyList(),
    val productPricingItems: List<ProductPricingItem> = emptyList(),
    val customFixedAssets: List<FixedAssetItem> = emptyList()
)

@Immutable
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

@Immutable
data class ChecklistItem(
    val id: String,
    val title: String,
    val category: String,
    val isChecked: Boolean = false
)

// ==================== FINANCIAL OUTPUT MODELS ====================

@Immutable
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

@Immutable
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

@Immutable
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

@Immutable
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

@Immutable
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

@Immutable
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

@Immutable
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

@Immutable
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

@Immutable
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

@Immutable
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

@Immutable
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

@Immutable
data class CmaData(
    val cma1Facilities: List<Cma1FacilityRow>,
    val cma2OperatingStatement: List<YearlyPnL>,
    val cma3BalanceSheetAnalysis: List<YearlyBalanceSheet>,
    val cma4CurrentAssetsLiabilities: List<YearlyBalanceSheet>,
    val cma5MpbfAssessment: List<Cma5MpbfYear>,
    val cma6FundFlowStatement: List<Cma6FundFlowYear>
)

@Immutable
data class ValidationFinding(
    val id: String,
    val title: String,
    val detail: String,
    val severity: ValidationSeverity
)

@Immutable
data class ReportSection(
    val number: Int,
    val id: String,
    val title: String,
    val narrative: String,
    val isEditable: Boolean = true
)

@Immutable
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
    val generatedDateLabel: String,
    val subsidyBreakdown: SubsidyBreakdown? = null,
    val historicalYears: List<HistoricalYearSnapshot> = emptyList(),
    val fixedAssetSchedule: List<FixedAssetDepreciationRow> = emptyList()
) {
    val projectionYears: Int get() = pnlYears.size
    val hasErrors: Boolean get() = validationFindings.any { it.severity == ValidationSeverity.ERROR }
    val warningCount: Int get() = validationFindings.count { it.severity == ValidationSeverity.WARNING }
    val errorCount: Int get() = validationFindings.count { it.severity == ValidationSeverity.ERROR }
}
