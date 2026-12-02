package com.example.billing

import com.example.data.IndustryTemplateLibrary
import com.example.model.ChecklistItem
import com.example.model.ExistingLoanInput
import com.example.model.LoanType
import com.example.model.MachineryItem
import com.example.model.MpbfMethod
import com.example.model.ProjectInput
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
            put("industryId", input.industryId)
            put("loanAmountRequired", input.loanAmountRequired)
            put("useDefaultInterestRate", input.useDefaultInterestRate)
            put("manualInterestRate", input.manualInterestRate)
            put("manualOdInterestRate", input.manualOdInterestRate)
            put("loanType", input.loanType.name)
            put("termLoanSplitPct", input.termLoanSplitPct)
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
                    existingOdUtilizedPct = exObj.optDouble("existingOdUtilizedPct", 75.0),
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

            val projectInput = ProjectInput(
                applicantBusinessName = inp.optString("applicantBusinessName", ""),
                proprietorName = inp.optString("proprietorName", ""),
                businessAddress = inp.optString("businessAddress", ""),
                mobileNumber = inp.optString("mobileNumber", ""),
                constitution = inp.optString("constitution", "Proprietorship"),
                industryId = inp.optString("industryId", "manufacturing"),
                loanAmountRequired = inp.optDouble("loanAmountRequired", 10_00_000.0),
                useDefaultInterestRate = inp.optBoolean("useDefaultInterestRate", true),
                manualInterestRate = inp.optDouble("manualInterestRate", 11.25),
                manualOdInterestRate = inp.optDouble("manualOdInterestRate", 11.50),
                loanType = runCatching { LoanType.valueOf(inp.optString("loanType", LoanType.TERM_LOAN.name)) }
                    .getOrDefault(LoanType.TERM_LOAN),
                termLoanSplitPct = inp.optDouble("termLoanSplitPct", 70.0),
                loanTenureYears = inp.optInt("loanTenureYears", 5),
                moratoriumMonths = inp.optInt("moratoriumMonths", 6),
                promoterContributionPct = inp.optDouble("promoterContributionPct", 20.0),
                customProjectCostOverride = if (inp.has("customProjectCostOverride") && !inp.isNull("customProjectCostOverride"))
                    inp.optDouble("customProjectCostOverride") else null,
                customWorkingCapitalOverride = if (inp.has("customWorkingCapitalOverride") && !inp.isNull("customWorkingCapitalOverride"))
                    inp.optDouble("customWorkingCapitalOverride") else null,
                capacityYear1Pct = inp.optDouble("capacityYear1Pct", 60.0),
                capacityYear2Pct = inp.optDouble("capacityYear2Pct", 70.0),
                capacityYear3Pct = inp.optDouble("capacityYear3Pct", 80.0),
                capacityYear4Pct = inp.optDouble("capacityYear4Pct", 85.0),
                capacityYear5Pct = inp.optDouble("capacityYear5Pct", 90.0),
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
                odUtilizationPct = inp.optDouble("odUtilizationPct", 80.0),
                depreciationRatePct = inp.optDouble("depreciationRatePct", 15.0),
                taxRatePct = inp.optDouble("taxRatePct", 15.0),
                proprietorDrawingsPct = inp.optDouble("proprietorDrawingsPct", 15.0),
                mpbfMethod = runCatching { MpbfMethod.valueOf(inp.optString("mpbfMethod", MpbfMethod.TURNOVER_NAYAK.name)) }
                    .getOrDefault(MpbfMethod.TURNOVER_NAYAK),
                stockMarginPct = inp.optDouble("stockMarginPct", 25.0),
                debtorMarginPct = inp.optDouble("debtorMarginPct", 40.0),
                existingLoan = existingLoan,
                customMachineryList = customMachinery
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
