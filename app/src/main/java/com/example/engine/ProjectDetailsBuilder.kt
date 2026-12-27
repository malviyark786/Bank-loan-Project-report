package com.example.engine

import androidx.compose.runtime.Immutable
import com.example.model.IndustryTemplate
import com.example.model.ProjectReportOutput
import java.util.Locale

@Immutable
data class ProjectDetailPillar(
    val id: String,
    val badge: String,
    val title: String,
    val summary: String,
    val isCustomized: Boolean
)

@Immutable
data class ProjectDetailsNarrative(
    val pillars: List<ProjectDetailPillar>
)

/**
 * Generates comprehensive 2-page Project Background Details combining the classic DPR narrative
 * sections (Industry Profile, Business Overview, Products & Services, Owner & Business Potential,
 * Location Analysis, Market Potential, Competition & Edge) with structured commercial rationale
 * (Why Project Is Taken & Advantages, Market Feasibility, Profitability Drivers, Core Competence,
 * and Future Prospects).
 *
 * Uses live financial metrics from [ProjectReportOutput] and seamlessly respects user overrides
 * stored in [com.example.model.ProjectInput.projectDetails].
 */
object ProjectDetailsBuilder {

    private data class IndustryBackgroundSeed(
        val whyTaken: String,
        val feasibility: String,
        val moneyMakingDrivers: String,
        val competitorsAndEdge: String,
        val futureOutlook: String
    )

    fun build(
        report: ProjectReportOutput,
        includeAdvancedMetrics: Boolean = true
    ): ProjectDetailsNarrative {
        val inp = report.input
        val custom = inp.projectDetails
        val tpl = report.template
        val seed = seedFor(tpl)

        fun defaultSection(id: String): String =
            report.defaultSections.firstOrNull { it.id == id }?.narrative?.trim().orEmpty()

        val bizName = inp.applicantBusinessName.ifBlank { "Proposed ${tpl.name} Enterprise" }
        val location = inp.projectLocation.ifBlank {
            inp.businessAddress.ifBlank { "the target regional market" }
        }
        val nYrs = report.projectionYears
        val yr1Pnl = report.pnlYears.first()
        val lastPnl = report.pnlYears.last()
        val yr1Ratios = report.ratiosYears.first()
        val yr1EbitdaPct = if (yr1Pnl.grossSales > 0.0) (yr1Pnl.ebitda / yr1Pnl.grossSales) * 100.0 else 0.0
        val yr1NetMarginPct = if (yr1Pnl.grossSales > 0.0) (yr1Pnl.profitAfterTax / yr1Pnl.grossSales) * 100.0 else 0.0
        val subsidy = report.subsidyBreakdown
        val subsidyNote = subsidy?.let { s ->
            " Additionally, ${s.scheme.displayName} provides a ${s.subsidyPct.toInt()}% government margin subsidy (${FormatUtils.formatInrCompact(s.subsidyAmount)}), lowering effective debt burden."
        } ?: ""

        val defaultWhyTaken = "${tpl.description} $bizName is undertaken in the ${tpl.name} (${tpl.category}) segment at $location with an estimated project outlay of ${FormatUtils.formatInrCompact(report.projectCost.totalProjectCost)} and ${FormatUtils.formatPercent(report.meansOfFinance.promoterContributionPct, 1)} promoter margin. ${seed.whyTaken}$subsidyNote"

        val businessOverviewAndProducts = buildString {
            val overview = defaultSection("business_overview").ifBlank { tpl.businessOverview }
            val products = defaultSection("products_services").ifBlank { tpl.productsAndServices }
            append(overview)
            if (products.isNotBlank()) {
                append("\n\nProducts & Services Offered: ")
                append(products)
            }
        }

        val ownerAndPotential = defaultSection("owner_business_potential").ifBlank {
            "$bizName is promoted by ${inp.proprietorName.ifBlank { "Applicant Promoter" }} (${inp.constitution}) committing ${FormatUtils.formatInrCompact(report.meansOfFinance.promoterContribution)} equity, scaling sales from ${FormatUtils.formatInrCompact(yr1Pnl.grossSales)} to ${FormatUtils.formatInrCompact(lastPnl.grossSales)} over $nYrs years while generating direct employment for ${tpl.employment.totalEmployees} personnel."
        }

        val locationAnalysis = defaultSection("location_analysis").ifBlank {
            "Proposed operations at $location benefit from accessible utilities, skilled local manpower (${tpl.employment.totalEmployees} personnel), and commercially viable occupancy costs (Power ${FormatUtils.formatPercent(inp.powerUtilitiesPctOfSales)} and Rent/Admin ${FormatUtils.formatPercent(inp.rentAdminPctOfSales)} of turnover)."
        }

        val defaultFeasibility = if (includeAdvancedMetrics) {
            "${tpl.marketPotential} ${seed.feasibility} Technically and commercially, the unit breaks even at ${FormatUtils.formatPercent(yr1Ratios.breakEvenPct, 1)} of Year 1 turnover (${FormatUtils.formatInrCompact(yr1Ratios.breakEvenSales)}), leaving a strong safety cushion."
        } else {
            "${tpl.marketPotential} ${seed.feasibility} Projected turnover scales smoothly from ${FormatUtils.formatInrCompact(yr1Pnl.grossSales)} in Year 1 to ${FormatUtils.formatInrCompact(lastPnl.grossSales)} by Year $nYrs, supporting reliable loan servicing."
        }

        val defaultMoneyDrivers = "${seed.moneyMakingDrivers} Financially, the unit achieves an estimated Year 1 EBITDA margin of ${FormatUtils.formatPercent(yr1EbitdaPct, 1)} and Net Profit margin of ${FormatUtils.formatPercent(yr1NetMarginPct, 1)}, expanding sales from ${FormatUtils.formatInrCompact(yr1Pnl.grossSales)} to ${FormatUtils.formatInrCompact(lastPnl.grossSales)} and Net Profit (PAT) from ${FormatUtils.formatInrCompact(yr1Pnl.profitAfterTax)} to ${FormatUtils.formatInrCompact(lastPnl.profitAfterTax)} across $nYrs years."

        val defaultCompetitors = defaultSection("competition_edge_analysis").ifBlank {
            "${seed.competitorsAndEdge} Dedicated equipment outlay of ${FormatUtils.formatInrCompact(report.projectCost.machineryAndEquipment)} and disciplined working-capital norms (${inp.inventoryDays.toInt()}d inventory, ${inp.receivableDays.toInt()}d receivables, ${inp.payableDays.toInt()}d payables) protect quality, turnaround speed, and margin stability."
        }

        val dscrSuffix = if (includeAdvancedMetrics) {
            report.averageDscr?.let { " (Avg. DSCR ${FormatUtils.formatRatio(it)})" } ?: ""
        } else {
            ""
        }
        val defaultFuture = "${seed.futureOutlook} With cumulative $nYrs-year cash accruals comfortably supporting debt service$dscrSuffix, $bizName is well positioned to reinvest internal surpluses into higher-value offerings, wider territory coverage, and digital B2B/B2C channels."

        val pillars = listOf(
            ProjectDetailPillar(
                id = "why_taken",
                badge = "INDUSTRY & RATIONALE",
                title = "Industry Profile, Why Project Is Taken & Advantages",
                summary = custom.whyTakenAndAdvantage.trim().ifBlank { defaultWhyTaken },
                isCustomized = custom.whyTakenAndAdvantage.isNotBlank()
            ),
            ProjectDetailPillar(
                id = "business_products",
                badge = "OVERVIEW & OFFERINGS",
                title = "Business Overview, Capacity & Products / Services",
                summary = businessOverviewAndProducts,
                isCustomized = false
            ),
            ProjectDetailPillar(
                id = "owner_potential",
                badge = "PROMOTER",
                title = "Owner Strength & Business Scalability",
                summary = ownerAndPotential,
                isCustomized = false
            ),
            ProjectDetailPillar(
                id = "location_analysis",
                badge = "LOCATION",
                title = "Location, Catchment & Infrastructure Analysis",
                summary = locationAnalysis,
                isCustomized = false
            ),
            ProjectDetailPillar(
                id = "market_feasibility",
                badge = "FEASIBILITY",
                title = "Market Potential & Commercial Feasibility",
                summary = custom.marketFeasibility.trim().ifBlank { defaultFeasibility },
                isCustomized = custom.marketFeasibility.isNotBlank()
            ),
            ProjectDetailPillar(
                id = "profitability_drivers",
                badge = "PROFITABILITY",
                title = "Chances & Reasons for Making Money in the Market",
                summary = custom.profitabilityDrivers.trim().ifBlank { defaultMoneyDrivers },
                isCustomized = custom.profitabilityDrivers.isNotBlank()
            ),
            ProjectDetailPillar(
                id = "competitors_competence",
                badge = "COMPETENCE",
                title = "Competition Landscape & Core Competence",
                summary = custom.competitorsAndCompetence.trim().ifBlank { defaultCompetitors },
                isCustomized = custom.competitorsAndCompetence.isNotBlank()
            ),
            ProjectDetailPillar(
                id = "future_prospects",
                badge = "OUTLOOK",
                title = "Future Prospects & Growth Roadmap",
                summary = custom.futureProspects.trim().ifBlank { defaultFuture },
                isCustomized = custom.futureProspects.isNotBlank()
            )
        )

        return ProjectDetailsNarrative(pillars = pillars)
    }

    private fun seedFor(template: IndustryTemplate): IndustryBackgroundSeed = when (template.id.lowercase(Locale.US)) {
        "manufacturing", "welding_workshop", "furniture" -> IndustryBackgroundSeed(
            whyTaken = "Rising infrastructure, housing, and industrial outsourcing create dependable B2B order flow; setting up dedicated in-house machining cuts subcontracting leakage and gives full control over delivery timelines.",
            feasibility = "Raw materials, standard three-phase power, skilled shop-floor labor, and regional transport networks are readily available, making local production cost-competitive against distant metro suppliers.",
            moneyMakingDrivers = "Consistent value-addition over raw materials, repeat bulk/job-work orders from regional contractors and OEMs, minimal scrap loss, and higher capacity utilization steadily expand operating profit.",
            competitorsAndEdge = "Existing local units are largely unorganized workshops with manual tooling and delayed schedules; modern semi-automatic equipment, uniform tolerances, and GST-compliant billing build strong buyer preference.",
            futureOutlook = "Growing domestic manufacturing push, infrastructure spending, and custom B2B orders allow step-by-step addition of higher-margin product lines, second-shift capacity, and regional dealer tie-ups."
        )
        "trading", "retail", "electrical_shop" -> IndustryBackgroundSeed(
            whyTaken = "Essential fast-moving goods and electrical/trade supplies enjoy year-round non-discretionary demand with quick cash conversion, low fixed-asset risk, and immediate day-one revenue generation.",
            feasibility = "Dense neighborhood/commercial catchment, direct access to wholesale distributors, and strong UPI/digital billing adoption ensure smooth daily footfall and predictable stock replenishment.",
            moneyMakingDrivers = "Profitability is driven by rapid inventory turnover, bulk-purchase distributor rebates, a balanced mix of high-velocity staples and higher-margin accessories, and tight credit control.",
            competitorsAndEdge = "Nearby small shops often carry limited assortments and inconsistent stock; curated fast-moving SKUs, transparent computerized GST billing, competitive pricing, and reliable after-sales support retain repeat customers.",
            futureOutlook = "Expanding urban and semi-urban consumption opens clear paths to add wholesale/contractor accounts, WhatsApp/local delivery ordering, and additional high-margin brand agencies."
        )
        "food_processing", "dairy", "flour_mill", "bakery" -> IndustryBackgroundSeed(
            whyTaken = "Daily essential food consumption offers recession-resilient, repeat household and institutional demand with rapid cash recovery and direct value-addition from locally sourced agri-inputs.",
            feasibility = "Abundant local raw-material supply belts, potable water, reliable power, and dense retail/household distribution routes support fresh daily production with minimal transit spoilage.",
            moneyMakingDrivers = "High repeat-purchase frequency, hygienic branded packaging that commands better realization than loose commodities, direct retail-counter placement, and low wastage drive healthy cash profits.",
            competitorsAndEdge = "Unorganized local producers often struggle with uneven taste, hygiene gaps, and irregular supply; FSSAI-compliant hygienic processing, consistent quality, and fresh daily dispatches create lasting customer trust.",
            futureOutlook = "Rising preference for packaged, hygienic local food brands enables expansion into institutional catering, kirana/supermarket chains, value-added SKUs, and neighboring town distribution."
        )
        "garments", "printing" -> IndustryBackgroundSeed(
            whyTaken = "Continuous seasonal, institutional, and local commercial demand makes organized production attractive, allowing profitable capture of both custom short-run orders and recurring bulk contracts.",
            feasibility = "Direct access to wholesale fabric/paper hubs, skilled operators, and local retail/corporate clients ensures short turnaround cycles and dependable order visibility throughout the year.",
            moneyMakingDrivers = "Strong conversion margins on customized batches, repeat institutional/retail accounts, controlled raw-material wastage, and efficient machine scheduling translate directly into high operating margins.",
            competitorsAndEdge = "Smaller unorganized peers face peak-season bottlenecks and inconsistent finish; modern commercial machinery, sharp quality inspection, and on-time delivery win sticky B2B and retail clients.",
            futureOutlook = "Growing e-commerce, regional branding, and corporate/school procurement provide scalable growth through online catalogs, bulk B2B retainers, and specialized value-added finishes."
        )
        "service", "beauty_parlour", "mobile_repairing", "computer_centre" -> IndustryBackgroundSeed(
            whyTaken = "Service businesses require lower inventory lock-in, deliver high gross margins, and convert promoter skill directly into immediate cash inflows with strong local repeat patronage.",
            feasibility = "Accessible commercial/neighborhood premises near residential clusters, colleges, or offices ensure steady walk-in traffic, low overhead burden, and quick break-even from early months.",
            moneyMakingDrivers = "Low direct material cost, recurring repeat visits/subscriptions, bundled service packages, and referral-driven customer acquisition keep profitability strong with minimal working-capital strain.",
            competitorsAndEdge = "Local unorganized providers frequently lack modern diagnostic/service tools and transparent pricing; skilled delivery, clean modern setup, fair pricing, and courteous follow-up drive repeat referrals.",
            futureOutlook = "Rising disposable incomes and digital adoption create clear room to introduce premium service tiers, membership/AMC plans, digital bookings, and trained staff expansion."
        )
        else -> IndustryBackgroundSeed(
            whyTaken = "Selected to address an underserved local market gap with modest capital intensity, active promoter supervision, and clear commercial demand across residential and business customers.",
            feasibility = "Well-connected premises, ready availability of utilities and manpower, and established supplier channels confirm smooth technical and commercial execution in the target catchment.",
            moneyMakingDrivers = "Repeat customer demand, competitive cost structure, disciplined expense control, and steady capacity scaling combine to generate reliable operating cash flows and positive net margins.",
            competitorsAndEdge = "Regional competitors are largely informal operators; organized GST-compliant billing, modern equipment, consistent service quality, and dependable turnaround differentiate the enterprise.",
            futureOutlook = "Sustained MSME formalization and local economic growth enable gradual capacity expansion, diversified offerings, digital customer outreach, and stronger regional market share."
        )
    }
}
