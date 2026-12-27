package com.example.engine

import com.example.data.IndustryTemplateLibrary
import com.example.model.ExistingLoanInput
import com.example.model.LoanType
import com.example.model.MpbfMethod
import com.example.model.ProjectInput

/**
 * Curated, bank-ready default scenario preset that consultants can load in one tap
 * or invoke programmatically when initializing the financial projection calculator.
 */
data class DefaultSetupPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val loanBadge: String,
    val input: ProjectInput
)

/**
 * Single source of truth for LoanReport Pro's default financial modeling setup.
 *
 * Seeds every parameter of [ProjectInput] deterministically from [IndustryTemplateLibrary]
 * and standard Indian MSME / Mudra / PMEGP banking norms so the core projection engine
 * always operates on realistic, balanced, audit-ready defaults.
 */
object FinancialDefaultSetup {

    const val DEFAULT_INDUSTRY_ID: String = "manufacturing"
    const val DEFAULT_LOAN_AMOUNT_INR: Double = 10_00_000.0
    const val MIN_LOAN_TENURE_YEARS: Int = 2
    const val MAX_LOAN_TENURE_YEARS: Int = 10
    const val DEFAULT_PROJECTION_YEARS: Int = 5
    const val DEFAULT_ANNUAL_SALES_GROWTH_PCT: Double = 4.0
    const val DEFAULT_PROPRIETOR_DRAWINGS_PCT: Double = 15.0
    const val DEFAULT_STOCK_MARGIN_PCT: Double = 25.0
    const val DEFAULT_DEBTOR_MARGIN_PCT: Double = 40.0
    const val DEFAULT_CONSTITUTION: String = "Proprietorship"

    /**
     * Builds a complete, deterministically populated [ProjectInput] for the given industry.
     *
     * When [existing] is provided (e.g., when switching industries in the form), applicant identity
     * and high-level loan preferences are preserved while industry-specific operating ratios,
     * tenure, moratorium, promoter margin, and working capital days are re-seeded cleanly.
     */
    fun createDefaultInput(
        industryId: String = DEFAULT_INDUSTRY_ID,
        loanAmountRequired: Double? = null,
        loanType: LoanType? = null,
        applicantBusinessName: String? = null,
        existing: ProjectInput? = null,
        customRates: Map<String, Pair<Double, Double>> = emptyMap()
    ): ProjectInput {
        val tpl = IndustryTemplateLibrary.findById(industryId)
        val rates = customRates[tpl.id] ?: (tpl.defaultInterestRate to tpl.defaultOdInterestRate)
        val capYears = tpl.capacityUtilizationYears

        return ProjectInput(
            applicantBusinessName = applicantBusinessName ?: existing?.applicantBusinessName.orEmpty(),
            proprietorName = existing?.proprietorName.orEmpty(),
            businessAddress = existing?.businessAddress.orEmpty(),
            mobileNumber = existing?.mobileNumber.orEmpty(),
            constitution = existing?.constitution ?: DEFAULT_CONSTITUTION,
            reportTitle = existing?.reportTitle.orEmpty(),
            submittedToBank = existing?.submittedToBank.orEmpty(),
            bankBranchName = existing?.bankBranchName.orEmpty(),
            loanSchemeName = existing?.loanSchemeName ?: "MSME General",
            projectLocation = existing?.projectLocation.orEmpty(),
            reportPreparedDate = existing?.reportPreparedDate.orEmpty(),
            emailAddress = existing?.emailAddress.orEmpty(),
            panNumber = existing?.panNumber.orEmpty(),
            gstNumber = existing?.gstNumber.orEmpty(),
            udyamNumber = existing?.udyamNumber.orEmpty(),
            promoterQualification = existing?.promoterQualification.orEmpty(),
            businessStage = existing?.businessStage ?: "New Enterprise",
            industryId = tpl.id,
            loanAmountRequired = (loanAmountRequired ?: existing?.loanAmountRequired ?: DEFAULT_LOAN_AMOUNT_INR)
                .coerceAtLeast(10_000.0),
            useDefaultInterestRate = existing?.useDefaultInterestRate ?: true,
            manualInterestRate = rates.first,
            manualOdInterestRate = rates.second,
            loanType = loanType ?: existing?.loanType ?: LoanType.TERM_LOAN,
            termLoanSplitPct = tpl.defaultTermLoanShareWhenBoth,
            loanTenureYears = (existing?.loanTenureYears ?: tpl.defaultTenureYears)
                .coerceIn(MIN_LOAN_TENURE_YEARS, MAX_LOAN_TENURE_YEARS),
            moratoriumMonths = tpl.defaultMoratoriumMonths,
            promoterContributionPct = tpl.defaultPromoterMarginPct,
            customProjectCostOverride = null,
            customWorkingCapitalOverride = null,
            capacityYear1Pct = capYears.getOrElse(0) { 100.0 },
            capacityYear2Pct = capYears.getOrElse(1) { 100.0 },
            capacityYear3Pct = capYears.getOrElse(2) { 100.0 },
            capacityYear4Pct = capYears.getOrElse(3) { 100.0 },
            capacityYear5Pct = capYears.getOrElse(4) { 100.0 },
            estimatedYear1SalesOverride = null,
            annualSalesPriceGrowthPct = DEFAULT_ANNUAL_SALES_GROWTH_PCT,
            rawMaterialPctOfSales = tpl.rawMaterialPctOfSales,
            staffSalaryPctOfSales = tpl.staffSalaryPctOfSales,
            powerUtilitiesPctOfSales = tpl.powerUtilitiesPctOfSales,
            rentAdminPctOfSales = tpl.rentAdminPctOfSales,
            sellingMiscPctOfSales = tpl.sellingMiscPctOfSales,
            inventoryDays = tpl.inventoryDays,
            receivableDays = tpl.receivableDays,
            payableDays = tpl.payableDays,
            odUtilizationPct = tpl.defaultOdUtilizationPct,
            depreciationRatePct = tpl.depreciationRatePct,
            taxRatePct = tpl.taxRatePct,
            proprietorDrawingsPct = DEFAULT_PROPRIETOR_DRAWINGS_PCT,
            mpbfMethod = existing?.mpbfMethod ?: MpbfMethod.TURNOVER_NAYAK,
            stockMarginPct = DEFAULT_STOCK_MARGIN_PCT,
            debtorMarginPct = DEFAULT_DEBTOR_MARGIN_PCT,
            existingLoan = existing?.existingLoan ?: ExistingLoanInput(),
            customMachineryList = null,
            machineryCostOverride = existing?.machineryCostOverride,
            machineryQuotations = existing?.machineryQuotations ?: emptyList()
        )
    }

    /**
     * Standard ready-to-run default project setup: ₹10 Lakh MSME Manufacturing Term Loan.
     */
    fun defaultNewProject(
        customRates: Map<String, Pair<Double, Double>> = emptyMap()
    ): ProjectInput = createDefaultInput(
        industryId = DEFAULT_INDUSTRY_ID,
        loanAmountRequired = DEFAULT_LOAN_AMOUNT_INR,
        loanType = LoanType.TERM_LOAN,
        customRates = customRates
    )

    /**
     * Curated one-tap default setups covering Term Loan, OD/CC, and Combined TL + OD/CC
     * structures for quick consultant onboarding and verification.
     */
    fun quickPresets(
        customRates: Map<String, Pair<Double, Double>> = emptyMap()
    ): List<DefaultSetupPreset> = listOf(
        DefaultSetupPreset(
            id = "msme_mfg_tl",
            title = "Manufacturing TL",
            subtitle = "₹10L Term Loan • 5Y • 6M Moratorium",
            loanBadge = "₹10L TL",
            input = createDefaultInput(
                industryId = "manufacturing",
                loanAmountRequired = 10_00_000.0,
                loanType = LoanType.TERM_LOAN,
                applicantBusinessName = "Shree Ganesh Precision Works",
                customRates = customRates
            )
        ),
        DefaultSetupPreset(
            id = "trading_od_cc",
            title = "Trading OD/CC",
            subtitle = "₹6L Cash Credit • Nayak 20% Norm",
            loanBadge = "₹6L OD/CC",
            input = createDefaultInput(
                industryId = "trading",
                loanAmountRequired = 6_00_000.0,
                loanType = LoanType.OD_CC,
                applicantBusinessName = "Mahalaxmi Wholesale Traders",
                customRates = customRates
            )
        ),
        DefaultSetupPreset(
            id = "food_both_tl_od",
            title = "Food Unit TL+OD",
            subtitle = "₹15L Combined • 65% TL / 35% OD",
            loanBadge = "₹15L Both",
            input = createDefaultInput(
                industryId = "food_processing",
                loanAmountRequired = 15_00_000.0,
                loanType = LoanType.BOTH,
                applicantBusinessName = "Annapurna Agro Food Products",
                customRates = customRates
            ).copy(termLoanSplitPct = 65.0)
        ),
        DefaultSetupPreset(
            id = "bakery_mudra_tl",
            title = "Bakery Mudra TL",
            subtitle = "₹8L Term Loan • Mudra / PMEGP Scale",
            loanBadge = "₹8L TL",
            input = createDefaultInput(
                industryId = "bakery",
                loanAmountRequired = 8_00_000.0,
                loanType = LoanType.TERM_LOAN,
                applicantBusinessName = "Golden Crust Artisan Bakery",
                customRates = customRates
            )
        )
    )
}
