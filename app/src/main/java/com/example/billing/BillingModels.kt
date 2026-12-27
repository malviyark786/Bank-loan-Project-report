package com.example.billing

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import com.example.model.ProjectInput
import com.example.viewmodel.ExportKind
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

enum class ReportPackageTier(
    val code: String,
    val displayName: String,
    val shortLabel: String,
    val description: String,
    val rank: Int
) {
    NONE("NONE", "Standard Free Report", "Free", "Free Standard Bank Loan Project Report (No CMA)", 0),
    BASIC("BASIC", "Basic Project Report", "Basic Report", "Standard Bank Loan Project Report PDF", 1),
    WITH_CMA(
        "WITH_CMA",
        "Premium Project Report + CMA",
        "Premium ₹1,000",
        "Complete Standard Report + Full RBI CMA Forms I–VII, Ratio Analysis, Balance Sheet Analysis, Break-Even & Stress Testing",
        2
    ),
    WITH_CMA_EXCEL(
        "WITH_CMA_EXCEL",
        "Premium Report + CMA + Excel & CSV",
        "Premium + Excel",
        "Full Premium Report + CMA PDF + 16-Sheet Excel (.xlsx) & CSV Schedules",
        3
    );

    fun allowsExport(kind: ExportKind): Boolean = when (kind) {
        ExportKind.STANDARD_LOAN_REPORT_PDF -> true
        ExportKind.FINANCIAL_PROJECTION_PDF -> rank >= BASIC.rank
        ExportKind.PROJECT_REPORT_PDF,
        ExportKind.CMA_PDF -> rank >= WITH_CMA.rank
        ExportKind.EXCEL_WORKBOOK,
        ExportKind.AMORTIZATION_CSV,
        ExportKind.FINANCIAL_PROJECTIONS_CSV -> rank >= WITH_CMA_EXCEL.rank
    }

    companion object {
        fun fromCode(code: String?): ReportPackageTier =
            entries.firstOrNull { it.code == code } ?: NONE

        val purchasableTiers: List<ReportPackageTier> = listOf(BASIC, WITH_CMA, WITH_CMA_EXCEL)
        val checkoutTiers: List<ReportPackageTier> = listOf(WITH_CMA, WITH_CMA_EXCEL)
    }
}

enum class ReportRecordStatus(val code: String, val label: String) {
    DRAFT("DRAFT", "Draft"),
    UNPAID("UNPAID", "Unpaid"),
    PAID("PAID", "Paid");

    companion object {
        fun fromCode(code: String?): ReportRecordStatus =
            entries.firstOrNull { it.code == code } ?: DRAFT
    }
}

enum class PaymentStatus(val code: String, val label: String) {
    PENDING("PENDING", "Pending Verification"),
    VERIFIED_PAID("VERIFIED_PAID", "Paid & Verified"),
    FAILED("FAILED", "Failed"),
    REFUNDED("REFUNDED", "Refunded");

    companion object {
        fun fromCode(code: String?): PaymentStatus =
            entries.firstOrNull { it.code == code } ?: PENDING
    }
}

enum class GatewayProvider(val code: String, val displayName: String) {
    RAZORPAY("RAZORPAY", "Razorpay India"),
    CASHFREE("CASHFREE", "Cashfree Payments"),
    PHONEPE("PHONEPE", "PhonePe PG"),
    PAYU("PAYU", "PayU India");

    companion object {
        fun fromCode(code: String?): GatewayProvider =
            entries.firstOrNull { it.code == code } ?: RAZORPAY
    }
}

enum class GatewayMode(val code: String, val displayName: String) {
    TEST("TEST", "Test Mode (Sandbox)"),
    LIVE("LIVE", "Live Production");

    companion object {
        fun fromCode(code: String?): GatewayMode =
            entries.firstOrNull { it.code == code } ?: TEST
    }
}

enum class PaymentMethodOption(val code: String, val label: String, val subtitle: String) {
    UPI("UPI", "UPI (GPay / PhonePe / BHIM)", "Instant zero-fee UPI intent or UPI ID"),
    CARD("CARD", "Debit / Credit Card", "Visa, Mastercard, RuPay"),
    NETBANKING("NETBANKING", "Net Banking", "SBI, HDFC, ICICI, Axis & 50+ banks"),
    WALLET("WALLET", "Wallets", "Paytm, Amazon Pay, Mobikwik")
}

enum class AuditAction(val code: String, val label: String) {
    MARK_REFUNDED("MARK_REFUNDED", "Mark Refunded"),
    MARK_VERIFIED_PAID("MARK_VERIFIED_PAID", "Reconcile as Verified Paid"),
    MARK_FAILED("MARK_FAILED", "Mark Failed"),
    RECONCILE_STATUS("RECONCILE_STATUS", "Reconcile Payment Status"),
    UPDATE_PRICING("UPDATE_PRICING", "Update Pricing / Gateway")
}

@Immutable
data class AddOnService(
    val id: String,
    val name: String,
    val description: String,
    val priceInr: Double,
    val enabled: Boolean = true
)

@Immutable
@Keep
@IgnoreExtraProperties
data class PricingConfig(
    val basicReportPriceInr: Double = 1000.0,
    val reportWithCmaPriceInr: Double = 1000.0,
    val reportWithCmaExcelPriceInr: Double = 1499.0,
    val addOnServicesJson: String = defaultAddOnsJson(),
    val gatewayProvider: String = GatewayProvider.RAZORPAY.code,
    val gatewayMode: String = GatewayMode.TEST.code,
    val gatewayPublicKeyId: String = "rzp_test_loanreportpro",
    val verificationApiBaseUrl: String = "",
    val currency: String = "INR",
    val updatedByEmail: String = "",
    val updatedAt: Timestamp? = null
) {
    /**
     * Ensures every purchasable package satisfies the mandatory minimum ₹1,000 floor,
     * even when older Firestore pricing documents are loaded.
     */
    fun sanitizedWithMinimumFloor(): PricingConfig {
        val safeBasic = basicReportPriceInr.coerceAtLeast(MINIMUM_PAYMENT_INR)
        val safeCma = reportWithCmaPriceInr.coerceAtLeast(safeBasic)
        val safeExcel = reportWithCmaExcelPriceInr.coerceAtLeast(safeCma)
        return copy(
            basicReportPriceInr = safeBasic,
            reportWithCmaPriceInr = safeCma,
            reportWithCmaExcelPriceInr = safeExcel
        )
    }

    fun priceForPackage(tier: ReportPackageTier): Double {
        val safe = sanitizedWithMinimumFloor()
        return when (tier) {
            ReportPackageTier.NONE -> 0.0
            ReportPackageTier.BASIC -> safe.basicReportPriceInr
            ReportPackageTier.WITH_CMA -> safe.reportWithCmaPriceInr
            ReportPackageTier.WITH_CMA_EXCEL -> safe.reportWithCmaExcelPriceInr
        }
    }

    fun parseAddOns(): List<AddOnService> {
        return try {
            val arr = JSONArray(addOnServicesJson.ifBlank { "[]" })
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.optString("id", "addon_$i")
                    val name = obj.optString("name", "Additional Service")
                    val isDeprecatedCaOption = id.equals("ca_review", ignoreCase = true) ||
                        name.contains("CA Cert", ignoreCase = true) ||
                        name.contains("CA Certified", ignoreCase = true) ||
                        name.contains("Chartered Accountant", ignoreCase = true)
                    if (!isDeprecatedCaOption) {
                        add(
                            AddOnService(
                                id = id,
                                name = name,
                                description = obj.optString("description", ""),
                                priceInr = obj.optDouble("priceInr", 0.0),
                                enabled = obj.optBoolean("enabled", true)
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            defaultAddOns()
        }
    }

    fun calculatePayableInr(
        tier: ReportPackageTier,
        selectedAddOnIds: Set<String>,
        alreadyPaidCreditInr: Double = 0.0
    ): Double {
        val packagePrice = priceForPackage(tier)
        val addOnTotal = parseAddOns()
            .filter { it.enabled && it.id in selectedAddOnIds }
            .sumOf { it.priceInr }
        val gross = packagePrice + addOnTotal
        val minimumRequired = if (alreadyPaidCreditInr <= 0.0) MINIMUM_PAYMENT_INR else 1.0
        return (gross - alreadyPaidCreditInr).coerceAtLeast(minimumRequired)
    }

    companion object {
        const val MINIMUM_PAYMENT_INR = 1000.0
        fun defaultAddOns(): List<AddOnService> = listOf(
            AddOnService(
                id = "subsidy_note",
                name = "PMEGP / MUDRA / CGTMSE Eligibility Note",
                description = "Scheme-aligned subsidy & collateral coverage annexure",
                priceInr = 149.0,
                enabled = true
            ),
            AddOnService(
                id = "executive_pitch",
                name = "Bank Branch Sanction Summary Sheet",
                description = "1-page credit manager ratio & collateral highlights cover note",
                priceInr = 199.0,
                enabled = true
            )
        )

        fun serializeAddOns(items: List<AddOnService>): String {
            val arr = JSONArray()
            items.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("name", item.name)
                        put("description", item.description)
                        put("priceInr", item.priceInr)
                        put("enabled", item.enabled)
                    }
                )
            }
            return arr.toString()
        }

        fun defaultAddOnsJson(): String =
            """[{"id":"subsidy_note","name":"PMEGP / MUDRA / CGTMSE Eligibility Note","description":"Scheme-aligned subsidy & collateral coverage annexure","priceInr":149.0,"enabled":true},{"id":"executive_pitch","name":"Bank Branch Sanction Summary Sheet","description":"1-page credit manager ratio & collateral highlights cover note","priceInr":199.0,"enabled":true}]"""
    }
}

@Immutable
@Keep
@IgnoreExtraProperties
data class SavedReportRecord(
    @DocumentId val reportId: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val businessName: String = "",
    val proprietorName: String = "",
    val industryId: String = "manufacturing",
    val industryName: String = "Manufacturing",
    val loanAmount: Double = 10_00_000.0,
    val loanType: String = "TERM_LOAN",
    val inputJson: String = "",
    val status: String = ReportRecordStatus.DRAFT.code,
    val unlockedTier: String = ReportPackageTier.NONE.code,
    val unlockedAddOnIds: List<String> = emptyList(),
    val lockedBusinessKey: String = "",
    val lockedLoanAmount: Double = 0.0,
    val paidOrderId: String = "",
    val paymentTransactionId: String = "",
    val paidPriceInr: Double = 0.0,
    val downloadCount: Long = 0L,
    val downloadStatus: String = "LOCKED",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val tierEnum: ReportPackageTier get() = ReportPackageTier.fromCode(unlockedTier)
    val statusEnum: ReportRecordStatus get() = ReportRecordStatus.fromCode(status)
    val paidUnlocked: Boolean get() = statusEnum == ReportRecordStatus.PAID && tierEnum != ReportPackageTier.NONE

    fun canExport(kind: ExportKind): Boolean = paidUnlocked && tierEnum.allowsExport(kind)

    fun isMateriallyDifferentFrom(input: ProjectInput): Boolean {
        if (!paidUnlocked || lockedBusinessKey.isBlank()) return false
        return ProjectInputSerializer.isMateriallyDifferentApplication(
            lockedBusinessKey = lockedBusinessKey,
            lockedLoanAmount = lockedLoanAmount,
            currentBusinessName = input.applicantBusinessName,
            currentIndustryId = input.industryId,
            currentLoanAmount = input.loanAmountRequired
        )
    }
}

@Immutable
@Keep
@IgnoreExtraProperties
data class PaymentOrderRecord(
    @DocumentId val docId: String = "",
    val orderId: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val reportId: String = "",
    val businessName: String = "",
    val industryName: String = "",
    val loanAmount: Double = 0.0,
    val reportPackage: String = ReportPackageTier.BASIC.code,
    val reportTypeLabel: String = "",
    val addOnIds: List<String> = emptyList(),
    val addOnSummary: String = "",
    val priceInr: Double = 0.0,
    val originalPriceInr: Double = 0.0,
    val membershipId: String = "",
    val membershipDiscountPct: Int = 0,
    val membershipDiscountAmountInr: Double = 0.0,
    val taxRatePct: Double = 0.0,
    val taxAmountInr: Double = 0.0,
    val couponCode: String = "",
    val gatewayProvider: String = GatewayProvider.RAZORPAY.code,
    val gatewayMode: String = GatewayMode.TEST.code,
    val gatewayOrderId: String = "",
    val paymentTransactionId: String = "",
    val paymentMethod: String = "PENDING",
    val paymentStatus: String = PaymentStatus.PENDING.code,
    val verificationSource: String = "PENDING",
    val failureReason: String = "",
    val downloadStatus: String = "NOT_DOWNLOADED",
    val purchaseDateMs: Long = 0L,
    val lastAuditId: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val statusEnum: PaymentStatus get() = PaymentStatus.fromCode(paymentStatus)
    val tierEnum: ReportPackageTier get() = ReportPackageTier.fromCode(reportPackage)
}

@Immutable
@Keep
@IgnoreExtraProperties
data class PaymentAuditLogRecord(
    @DocumentId val docId: String = "",
    val auditId: String = "",
    val adminUid: String = "",
    val adminEmail: String = "",
    val targetOrderId: String = "",
    val targetReportId: String = "",
    val action: String = "",
    val previousStatus: String = "",
    val newStatus: String = "",
    val reason: String = "",
    val createdAt: Timestamp? = null
)

@Immutable
data class SalesReportSummary(
    val totalOrders: Int,
    val paidOrders: Int,
    val pendingOrders: Int,
    val failedOrders: Int,
    val refundedOrders: Int,
    val grossSalesInr: Double,
    val refundedAmountInr: Double,
    val netRevenueInr: Double,
    val revenueByPackage: Map<ReportPackageTier, Double>,
    val countByPackage: Map<ReportPackageTier, Int>,
    val topIndustries: List<Pair<String, Double>>
) {
    companion object {
        fun compute(orders: List<PaymentOrderRecord>): SalesReportSummary {
            val paid = orders.filter { it.statusEnum == PaymentStatus.VERIFIED_PAID }
            val pending = orders.filter { it.statusEnum == PaymentStatus.PENDING }
            val failed = orders.filter { it.statusEnum == PaymentStatus.FAILED }
            val refunded = orders.filter { it.statusEnum == PaymentStatus.REFUNDED }

            val gross = (paid + refunded).sumOf { it.priceInr }
            val refundedSum = refunded.sumOf { it.priceInr }
            val net = paid.sumOf { it.priceInr }

            val revByPkg = ReportPackageTier.purchasableTiers.associateWith { tier ->
                paid.filter { it.tierEnum == tier }.sumOf { it.priceInr }
            }
            val cntByPkg = ReportPackageTier.purchasableTiers.associateWith { tier ->
                paid.count { it.tierEnum == tier }
            }
            val topIndustries = paid
                .groupBy { it.industryName.ifBlank { "Other" } }
                .map { (industry, list) -> industry to list.sumOf { it.priceInr } }
                .sortedByDescending { it.second }
                .take(5)

            return SalesReportSummary(
                totalOrders = orders.size,
                paidOrders = paid.size,
                pendingOrders = pending.size,
                failedOrders = failed.size,
                refundedOrders = refunded.size,
                grossSalesInr = gross,
                refundedAmountInr = refundedSum,
                netRevenueInr = net,
                revenueByPackage = revByPkg,
                countByPackage = cntByPkg,
                topIndustries = topIndustries
            )
        }
    }
}
