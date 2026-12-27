package com.example.billing

import com.example.data.IndustryTemplateLibrary
import com.example.model.ChecklistItem
import com.example.model.ExistingLoanInput
import com.example.model.FixedAssetItem
import com.example.model.HistoricalYearInput
import com.example.model.LoanType
import com.example.model.MachineryItem
import com.example.model.MachineryQuotation
import com.example.model.MpbfMethod
import com.example.model.ProductPricingItem
import com.example.model.ProjectDetailsInput
import com.example.model.ProjectInput
import com.example.model.SubsidyBeneficiaryCategory
import com.example.model.SubsidyConfig
import com.example.model.SubsidySchemeType
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

data class SerializedReportPayload(
    val input: ProjectInput,
    val sectionOverrides: Map<String, String>,
    val checklist: List<ChecklistItem>
)

object ProjectInputSerializer {

    /**
     * Normalized business fingerprint used to allow reasonable edits and regenerations
     * of the same paid report without charging again, while detecting a different business
     * or materially different loan application (>25% change in loan amount).
     */
    fun buildBusinessKey(businessName: String, industryId: String): String {
        val normalizedName = businessName
            .trim()
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
        return "${normalizedName.ifBlank { "unnamed" }}|${industryId.trim().lowercase()}"
    }

    fun isMateriallyDifferentApplication(
        lockedBusinessKey: String,
        lockedLoanAmount: Double,
        currentBusinessName: String,
        currentIndustryId: String,
        currentLoanAmount: Double
    ): Boolean {
        if (lockedBusinessKey.isBlank()) return false
        val currentKey = buildBusinessKey(currentBusinessName, currentIndustryId)
        val lockedParts = lockedBusinessKey.split("|")
        val currentParts = currentKey.split("|")
        val lockedName = lockedParts.getOrElse(0) { "" }
        val lockedIndustry = lockedParts.getOrElse(1) { "" }
        val currentName = currentParts.getOrElse(0) { "" }
        val currentIndustry = currentParts.getOrElse(1) { "" }

        // Switching to a different industry is a materially different application
        if (lockedIndustry != currentIndustry) return true

        // Changing to a completely different business name (unless it was initially unnamed)
        if (lockedName != "unnamed" && currentName != "unnamed" && lockedName != currentName) {
            // Allow minor spelling corrections (edit similarity or shared prefix/tokens)
            val lockedTokens = lockedName.split(" ").filter { it.length >= 3 }.toSet()
            val currentTokens = currentName.split(" ").filter { it.length >= 3 }.toSet()
            val overlap = lockedTokens.intersect(currentTokens).size
            if (overlap == 0 && !currentName.contains(lockedName) && !lockedName.contains(currentName)) {
                return true
            }
        }

        // Changing loan amount by more than 25% is treated as a materially different loan application
        if (lockedLoanAmount > 0.0) {
            val variancePct = abs(currentLoanAmount - lockedLoanAmount) / lockedLoanAmount
            if (variancePct > 0.25) return true
        }
        return false
    }

    fun serialize(
        input: ProjectInput,
        sectionOverrides: Map<String, String>,
        checklist: List<ChecklistItem>
    ): String {
        val root = JSONObject()
        val inp = JSONObject().apply {
            put("applicantBusinessName", input.applicantBusinessName)
            put("proprietorName", input.proprietorName)
            put("businessAddress", input.businessAddress)
            put("mobileNumber", input.mobileNumber)
            put("constitution", input.constitution)
            put("reportTitle", input.reportTitle)
            put("submittedToBank", input.submittedToBank)
            put("bankBranchName", input.bankBranchName)
            put("loanSchemeName", input.loanSchemeName)
            put("projectLocation", input.projectLocation)
            put("reportPreparedDate", input.reportPreparedDate)
            put("emailAddress", input.emailAddress)
            put("panNumber", input.panNumber)
            put("gstNumber", input.gstNumber)
            put("udyamNumber", input.udyamNumber)
            put("promoterQualification", input.promoterQualification)
            put("businessStage", input.businessStage)
            put("industryId", input.industryId)
            put("loanAmountRequired", input.loanAmountRequired)
            put("useDefaultInterestRate", input.useDefaultInterestRate)
            put("manualInterestRate", input.manualInterestRate)
            put("manualOdInterestRate", input.manualOdInterestRate)
            put("loanType", input.loanType.name)
            put("termLoanSplitPct", input.termLoanSplitPct)
            if (input.customTermLoanAmount != null) put("customTermLoanAmount", input.customTermLoanAmount)
            put("loanTenureYears", input.loanTenureYears)
            put("moratoriumMonths", input.moratoriumMonths)
            put("promoterContributionPct", input.promoterContributionPct)
            if (input.customProjectCostOverride != null) put("customProjectCostOverride", input.customProjectCostOverride)
            if (input.customWorkingCapitalOverride != null) put("customWorkingCapitalOverride", input.customWorkingCapitalOverride)
            put("capacityYear1Pct", input.capacityYear1Pct)
            put("capacityYear2Pct", input.capacityYear2Pct)
            put("capacityYear3Pct", input.capacityYear3Pct)
            put("capacityYear4Pct", input.capacityYear4Pct)
            put("capacityYear5Pct", input.capacityYear5Pct)
            if (input.estimatedYear1SalesOverride != null) put("estimatedYear1SalesOverride", input.estimatedYear1SalesOverride)
            put("annualSalesPriceGrowthPct", input.annualSalesPriceGrowthPct)
            put("rawMaterialPctOfSales", input.rawMaterialPctOfSales)
            put("staffSalaryPctOfSales", input.staffSalaryPctOfSales)
            put("powerUtilitiesPctOfSales", input.powerUtilitiesPctOfSales)
            put("rentAdminPctOfSales", input.rentAdminPctOfSales)
            put("sellingMiscPctOfSales", input.sellingMiscPctOfSales)
            put("inventoryDays", input.inventoryDays)
            put("receivableDays", input.receivableDays)
            put("payableDays", input.payableDays)
            put("odUtilizationPct", input.odUtilizationPct)
            put("depreciationRatePct", input.depreciationRatePct)
            put("taxRatePct", input.taxRatePct)
            put("proprietorDrawingsPct", input.proprietorDrawingsPct)
            put("mpbfMethod", input.mpbfMethod.name)
            put("stockMarginPct", input.stockMarginPct)
            put("debtorMarginPct", input.debtorMarginPct)
            put("existingLoan", JSONObject().apply {
                put("hasExistingLoan", input.existingLoan.hasExistingLoan)
                put("bankName", input.existingLoan.bankName)
                put("existingTermLoanBalance", input.existingLoan.existingTermLoanBalance)
                put("existingTermLoanRate", input.existingLoan.existingTermLoanRate)
                put("existingTermLoanRemainingYears", input.existingLoan.existingTermLoanRemainingYears)
                put("existingOdLimit", input.existingLoan.existingOdLimit)
                put("existingOdUtilizedPct", input.existingLoan.existingOdUtilizedPct)
                put("existingOdRate", input.existingLoan.existingOdRate)
            })
            if (input.customMachineryList != null) {
                val machArr = JSONArray()
                input.customMachineryList.forEach { m ->
                    machArr.put(JSONObject().apply {
                        put("id", m.id)
                        put("name", m.name)
                        put("specification", m.specification)
                        put("quantity", m.quantity)
                        put("unitCost", m.unitCost)
                    })
                }
                put("customMachineryList", machArr)
            }
            if (input.machineryCostOverride != null) {
                put("machineryCostOverride", input.machineryCostOverride)
            }
            if (input.machineryQuotations.isNotEmpty()) {
                val quoteArr = JSONArray()
                input.machineryQuotations.forEach { q ->
                    quoteArr.put(JSONObject().apply {
                        put("id", q.id)
                        put("fileName", q.fileName)
                        put("localFilePath", q.localFilePath)
                        put("mimeType", q.mimeType)
                        put("fileSizeBytes", q.fileSizeBytes)
                        put("vendorName", q.vendorName)
                        if (q.quotedAmount != null) put("quotedAmount", q.quotedAmount)
                    })
                }
                put("machineryQuotations", quoteArr)
            }
            put("subsidyConfig", JSONObject().apply {
                put("scheme", input.subsidyConfig.scheme.name)
                put("category", input.subsidyConfig.category.name)
                put("lockInYears", input.subsidyConfig.lockInYears)
            })
            put("includeHistoricalYears", input.includeHistoricalYears)
            if (input.historicalYearOverrides.isNotEmpty()) {
                val histArr = JSONArray()
                input.historicalYearOverrides.forEach { h ->
                    histArr.put(JSONObject().apply {
                        put("label", h.label)
                        put("isProvisional", h.isProvisional)
                        put("grossSales", h.grossSales)
                        put("rawMaterialCost", h.rawMaterialCost)
                        put("operatingExpenses", h.operatingExpenses)
                        put("depreciation", h.depreciation)
                        put("interest", h.interest)
                        put("incomeTax", h.incomeTax)
                        put("netFixedAssets", h.netFixedAssets)
                        put("inventory", h.inventory)
                        put("receivables", h.receivables)
                        put("cashAndBank", h.cashAndBank)
                        put("netWorth", h.netWorth)
                        put("termLoanBalance", h.termLoanBalance)
                        put("shortTermBankBorrowing", h.shortTermBankBorrowing)
                        put("sundryCreditors", h.sundryCreditors)
                    })
                }
                put("historicalYearOverrides", histArr)
            }
            if (input.productPricingItems.isNotEmpty()) {
                val prodArr = JSONArray()
                input.productPricingItems.forEach { p ->
                    prodArr.put(JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("unit", p.unit)
                        put("annualCapacityUnits", p.annualCapacityUnits)
                        put("year1UtilizationPct", p.year1UtilizationPct)
                        put("sellingPricePerUnit", p.sellingPricePerUnit)
                    })
                }
                put("productPricingItems", prodArr)
            }
            if (input.customFixedAssets.isNotEmpty()) {
                val assetArr = JSONArray()
                input.customFixedAssets.forEach { a ->
                    assetArr.put(JSONObject().apply {
                        put("id", a.id)
                        put("name", a.name)
                        put("category", a.category)
                        put("cost", a.cost)
                        put("depreciationRatePct", a.depreciationRatePct)
                    })
                }
                put("customFixedAssets", assetArr)
            }
            if (input.disabledPdfSections.isNotEmpty()) {
                val disArr = JSONArray()
                input.disabledPdfSections.forEach { disArr.put(it) }
                put("disabledPdfSections", disArr)
            }
            if (input.projectDetails.hasCustomEntries) {
                put("projectDetails", JSONObject().apply {
                    put("whyTakenAndAdvantage", input.projectDetails.whyTakenAndAdvantage)
                    put("marketFeasibility", input.projectDetails.marketFeasibility)
                    put("profitabilityDrivers", input.projectDetails.profitabilityDrivers)
                    put("competitorsAndCompetence", input.projectDetails.competitorsAndCompetence)
                    put("futureProspects", input.projectDetails.futureProspects)
                })
            }
        }
        root.put("input", inp)

        val overridesObj = JSONObject()
        sectionOverrides.forEach { (k, v) -> overridesObj.put(k, v) }
        root.put("sectionOverrides", overridesObj)

        val checkedArr = JSONArray()
        checklist.filter { it.isChecked }.forEach { checkedArr.put(it.id) }
        root.put("checkedChecklistIds", checkedArr)

        return root.toString()
    }

    fun deserialize(json: String): SerializedReportPayload? {
        return try {
            val root = JSONObject(json)
            val inp = root.getJSONObject("input")
            val exObj = inp.optJSONObject("existingLoan")
            val existingLoan = if (exObj != null) {
                ExistingLoanInput(
                    hasExistingLoan = exObj.optBoolean("hasExistingLoan", false),
                    bankName = exObj.optString("bankName", ""),
                    existingTermLoanBalance = exObj.optDouble("existingTermLoanBalance", 0.0),
                    existingTermLoanRate = exObj.optDouble("existingTermLoanRate", 11.0),
                    existingTermLoanRemainingYears = exObj.optInt("existingTermLoanRemainingYears", 3),
                    existingOdLimit = exObj.optDouble("existingOdLimit", 0.0),
                    existingOdUtilizedPct = exObj.optDouble("existingOdUtilizedPct", 100.0),
                    existingOdRate = exObj.optDouble("existingOdRate", 11.5)
                )
            } else {
                ExistingLoanInput()
            }

            val customMachinery = inp.optJSONArray("customMachineryList")?.let { arr ->
                buildList {
                    for (i in 0 until arr.length()) {
                        val m = arr.getJSONObject(i)
                        add(
                            MachineryItem(
                                id = m.optString("id", "m_$i"),
                                name = m.optString("name", "Equipment"),
                                specification = m.optString("specification", ""),
                                quantity = m.optInt("quantity", 1),
                                unitCost = m.optDouble("unitCost", 0.0)
                            )
                        )
                    }
                }
            }

            val machineryQuotations = inp.optJSONArray("machineryQuotations")?.let { arr ->
                buildList {
                    for (i in 0 until arr.length()) {
                        val q = arr.getJSONObject(i)
                        add(
                            MachineryQuotation(
                                id = q.optString("id", "q_$i"),
                                fileName = q.optString("fileName", "Quotation_${i + 1}"),
                                localFilePath = q.optString("localFilePath", ""),
                                mimeType = q.optString("mimeType", "application/pdf"),
                                fileSizeBytes = q.optLong("fileSizeBytes", 0L),
                                vendorName = q.optString("vendorName", ""),
                                quotedAmount = if (q.has("quotedAmount") && !q.isNull("quotedAmount")) {
                                    q.optDouble("quotedAmount")
                                } else null
                            )
                        )
                    }
                }
            } ?: emptyList()

            val subsidyConfig = inp.optJSONObject("subsidyConfig")?.let { s ->
                SubsidyConfig(
                    scheme = runCatching { SubsidySchemeType.valueOf(s.optString("scheme", SubsidySchemeType.NONE.name)) }
                        .getOrDefault(SubsidySchemeType.NONE),
                    category = runCatching { SubsidyBeneficiaryCategory.valueOf(s.optString("category", SubsidyBeneficiaryCategory.GENERAL_URBAN.name)) }
                        .getOrDefault(SubsidyBeneficiaryCategory.GENERAL_URBAN),
                    lockInYears = s.optInt("lockInYears", 3).coerceIn(1, 5)
                )
            } ?: SubsidyConfig()

            val historicalOverrides = inp.optJSONArray("historicalYearOverrides")?.let { arr ->
                buildList {
                    for (i in 0 until arr.length()) {
                        val h = arr.getJSONObject(i)
                        add(
                            HistoricalYearInput(
                                label = h.optString("label", if (i == 0) "FY-2 (Act)" else "FY-1 (Prov)"),
                                isProvisional = h.optBoolean("isProvisional", i > 0),
                                grossSales = h.optDouble("grossSales", 0.0),
                                rawMaterialCost = h.optDouble("rawMaterialCost", 0.0),
                                operatingExpenses = h.optDouble("operatingExpenses", 0.0),
                                depreciation = h.optDouble("depreciation", 0.0),
                                interest = h.optDouble("interest", 0.0),
                                incomeTax = h.optDouble("incomeTax", 0.0),
                                netFixedAssets = h.optDouble("netFixedAssets", 0.0),
                                inventory = h.optDouble("inventory", 0.0),
                                receivables = h.optDouble("receivables", 0.0),
                                cashAndBank = h.optDouble("cashAndBank", 0.0),
                                netWorth = h.optDouble("netWorth", 0.0),
                                termLoanBalance = h.optDouble("termLoanBalance", 0.0),
                                shortTermBankBorrowing = h.optDouble("shortTermBankBorrowing", 0.0),
                                sundryCreditors = h.optDouble("sundryCreditors", 0.0)
                            )
                        )
                    }
                }
            } ?: emptyList()

            val productPricingItems = inp.optJSONArray("productPricingItems")?.let { arr ->
                buildList {
                    for (i in 0 until arr.length()) {
                        val p = arr.getJSONObject(i)
                        add(
                            ProductPricingItem(
                                id = p.optString("id", "prod_$i"),
                                name = p.optString("name", "Product ${i + 1}"),
                                unit = p.optString("unit", "Units"),
                                annualCapacityUnits = p.optDouble("annualCapacityUnits", 1000.0),
                                year1UtilizationPct = p.optDouble("year1UtilizationPct", 70.0),
                                sellingPricePerUnit = p.optDouble("sellingPricePerUnit", 100.0)
                            )
                        )
                    }
                }
            } ?: emptyList()

            val customFixedAssets = inp.optJSONArray("customFixedAssets")?.let { arr ->
                buildList {
                    for (i in 0 until arr.length()) {
                        val a = arr.getJSONObject(i)
                        add(
                            FixedAssetItem(
                                id = a.optString("id", "asset_$i"),
                                name = a.optString("name", "Fixed Asset ${i + 1}"),
                                category = a.optString("category", "Plant & Machinery"),
                                cost = a.optDouble("cost", 0.0),
                                depreciationRatePct = a.optDouble("depreciationRatePct", 15.0)
                            )
                        )
                    }
                }
            } ?: emptyList()

            val disabledPdfSections = inp.optJSONArray("disabledPdfSections")?.let { arr ->
                buildSet {
                    for (i in 0 until arr.length()) {
                        val id = arr.optString(i, "")
                        if (id.isNotBlank()) add(id)
                    }
                }
            } ?: emptySet()

            val projectDetails = inp.optJSONObject("projectDetails")?.let { pd ->
                ProjectDetailsInput(
                    whyTakenAndAdvantage = pd.optString("whyTakenAndAdvantage", ""),
                    marketFeasibility = pd.optString("marketFeasibility", ""),
                    profitabilityDrivers = pd.optString("profitabilityDrivers", ""),
                    competitorsAndCompetence = pd.optString("competitorsAndCompetence", ""),
                    futureProspects = pd.optString("futureProspects", "")
                )
            } ?: ProjectDetailsInput()

            val projectInput = ProjectInput(
                applicantBusinessName = inp.optString("applicantBusinessName", ""),
                proprietorName = inp.optString("proprietorName", ""),
                businessAddress = inp.optString("businessAddress", ""),
                mobileNumber = inp.optString("mobileNumber", ""),
                constitution = inp.optString("constitution", "Proprietorship"),
                reportTitle = inp.optString("reportTitle", ""),
                submittedToBank = inp.optString("submittedToBank", ""),
                bankBranchName = inp.optString("bankBranchName", ""),
                loanSchemeName = inp.optString("loanSchemeName", "MSME General"),
                projectLocation = inp.optString("projectLocation", ""),
                reportPreparedDate = inp.optString("reportPreparedDate", ""),
                emailAddress = inp.optString("emailAddress", ""),
                panNumber = inp.optString("panNumber", ""),
                gstNumber = inp.optString("gstNumber", ""),
                udyamNumber = inp.optString("udyamNumber", ""),
                promoterQualification = inp.optString("promoterQualification", ""),
                businessStage = inp.optString("businessStage", "New Enterprise"),
                industryId = inp.optString("industryId", "manufacturing"),
                loanAmountRequired = inp.optDouble("loanAmountRequired", 10_00_000.0),
                useDefaultInterestRate = inp.optBoolean("useDefaultInterestRate", true),
                manualInterestRate = inp.optDouble("manualInterestRate", 11.25),
                manualOdInterestRate = inp.optDouble("manualOdInterestRate", 11.50),
                loanType = runCatching { LoanType.valueOf(inp.optString("loanType", LoanType.TERM_LOAN.name)) }
                    .getOrDefault(LoanType.TERM_LOAN),
                termLoanSplitPct = inp.optDouble("termLoanSplitPct", 70.0),
                customTermLoanAmount = if (inp.has("customTermLoanAmount") && !inp.isNull("customTermLoanAmount"))
                    inp.optDouble("customTermLoanAmount") else null,
                loanTenureYears = inp.optInt("loanTenureYears", 5),
                moratoriumMonths = inp.optInt("moratoriumMonths", 6),
                promoterContributionPct = inp.optDouble("promoterContributionPct", 20.0),
                customProjectCostOverride = if (inp.has("customProjectCostOverride") && !inp.isNull("customProjectCostOverride"))
                    inp.optDouble("customProjectCostOverride") else null,
                customWorkingCapitalOverride = if (inp.has("customWorkingCapitalOverride") && !inp.isNull("customWorkingCapitalOverride"))
                    inp.optDouble("customWorkingCapitalOverride") else null,
                capacityYear1Pct = inp.optDouble("capacityYear1Pct", 100.0),
                capacityYear2Pct = inp.optDouble("capacityYear2Pct", 100.0),
                capacityYear3Pct = inp.optDouble("capacityYear3Pct", 100.0),
                capacityYear4Pct = inp.optDouble("capacityYear4Pct", 100.0),
                capacityYear5Pct = inp.optDouble("capacityYear5Pct", 100.0),
                estimatedYear1SalesOverride = if (inp.has("estimatedYear1SalesOverride") && !inp.isNull("estimatedYear1SalesOverride"))
                    inp.optDouble("estimatedYear1SalesOverride") else null,
                annualSalesPriceGrowthPct = inp.optDouble("annualSalesPriceGrowthPct", 4.0),
                rawMaterialPctOfSales = inp.optDouble("rawMaterialPctOfSales", 55.0),
                staffSalaryPctOfSales = inp.optDouble("staffSalaryPctOfSales", 10.0),
                powerUtilitiesPctOfSales = inp.optDouble("powerUtilitiesPctOfSales", 5.0),
                rentAdminPctOfSales = inp.optDouble("rentAdminPctOfSales", 6.0),
                sellingMiscPctOfSales = inp.optDouble("sellingMiscPctOfSales", 4.0),
                inventoryDays = inp.optDouble("inventoryDays", 35.0),
                receivableDays = inp.optDouble("receivableDays", 30.0),
                payableDays = inp.optDouble("payableDays", 20.0),
                odUtilizationPct = inp.optDouble("odUtilizationPct", 100.0),
                depreciationRatePct = inp.optDouble("depreciationRatePct", 15.0),
                taxRatePct = inp.optDouble("taxRatePct", 15.0),
                proprietorDrawingsPct = inp.optDouble("proprietorDrawingsPct", 15.0),
                mpbfMethod = runCatching { MpbfMethod.valueOf(inp.optString("mpbfMethod", MpbfMethod.TURNOVER_NAYAK.name)) }
                    .getOrDefault(MpbfMethod.TURNOVER_NAYAK),
                stockMarginPct = inp.optDouble("stockMarginPct", 25.0),
                debtorMarginPct = inp.optDouble("debtorMarginPct", 40.0),
                existingLoan = existingLoan,
                customMachineryList = customMachinery,
                machineryCostOverride = if (inp.has("machineryCostOverride") && !inp.isNull("machineryCostOverride"))
                    inp.optDouble("machineryCostOverride") else null,
                machineryQuotations = machineryQuotations,
                subsidyConfig = subsidyConfig,
                includeHistoricalYears = inp.optBoolean("includeHistoricalYears", false),
                historicalYearOverrides = historicalOverrides,
                productPricingItems = productPricingItems,
                customFixedAssets = customFixedAssets,
                disabledPdfSections = disabledPdfSections,
                projectDetails = projectDetails
            )

            val overrides = mutableMapOf<String, String>()
            root.optJSONObject("sectionOverrides")?.let { obj ->
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    overrides[k] = obj.optString(k, "")
                }
            }

            val checkedIds = mutableSetOf<String>()
            root.optJSONArray("checkedChecklistIds")?.let { arr ->
                for (i in 0 until arr.length()) {
                    checkedIds.add(arr.optString(i, ""))
                }
            }
            val checklist = IndustryTemplateLibrary.defaultSupportingDocuments().map { item ->
                item.copy(isChecked = item.id in checkedIds)
            }

            SerializedReportPayload(
                input = projectInput,
                sectionOverrides = overrides,
                checklist = checklist
            )
        } catch (_: Exception) {
            null
        }
    }
}
