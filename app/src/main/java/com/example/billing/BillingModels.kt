package com.example.billing

import androidx.annotation.Keep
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
    NONE("NONE", "Free Preview", "Preview", "Watermarked preview of all 22 sections & CMA schedules", 0),
    BASIC("BASIC", "Basic Project Report", "Basic Report", "Unwatermarked 22-section bank Project Report PDF", 1),
    WITH_CMA("WITH_CMA", "Project Report + CMA", "Report + CMA", "Full Project Report PDF + Dedicated CMA 1–6 & MPBF PDF", 2),
    WITH_CMA_EXCEL(
        "WITH_CMA_EXCEL",
        "Project Report + CMA + Excel",
        "Complete Bundle",
        "Full Project Report PDF + CMA PDF + 14-Sheet Editable Excel (.xlsx)",
        3
    );

    fun allowsExport(kind: ExportKind): Boolean = when (kind) {
        ExportKind.PROJECT_REPORT_PDF -> rank >= BASIC.rank
        ExportKind.CMA_PDF -> rank >= WITH_CMA.rank
        ExportKind.EXCEL_WORKBOOK -> rank >= WITH_CMA_EXCEL.rank
    }

    companion object {
        fun fromCode(code: String?): ReportPackageTier =
            entries.firstOrNull { it.code == code } ?: NONE

        val purchasableTiers: List<ReportPackageTier> = listOf(BASIC, WITH_CMA, WITH_CMA_EXCEL)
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

data class AddOnService(
    val id: String,
    val name: String,
    val description: String,
    val priceInr: Double,
    val enabled: Boolean = true
)

@Keep
@IgnoreExtraProperties
data class PricingConfig(
    val basicReportPriceInr: Double = 299.0,
    val reportWithCmaPriceInr: Double = 599.0,
    val reportWithCmaExcelPriceInr: Double = 999.0,
    val addOnServicesJson: String = defaultAddOnsJson(),
    val gatewayProvider: String = GatewayProvider.RAZORPAY.code,
    val gatewayMode: String = GatewayMode.TEST.code,
    val gatewayPublicKeyId: String = "rzp_test_loanreportpro",
    val verificationApiBaseUrl: String = "",
    val currency: String = "INR",
    val updatedByEmail: String = "",
    val updatedAt: Timestamp? = null
) {
    fun priceForPackage(tier: ReportPackageTier): Double = when (tier) {
        ReportPackageTier.NONE -> 0.0
        ReportPackageTier.BASIC -> basicReportPriceInr
        ReportPackageTier.WITH_CMA -> reportWithCmaPriceInr
        ReportPackageTier.WITH_CMA_EXCEL -> reportWithCmaExcelPriceInr
    }

    fun parseAddOns(): List<AddOnService> {
        return try {
            val arr = JSONArray(addOnServicesJson.ifBlank { "[]" })
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        AddOnService(
                            id = obj.optString("id", "addon_$i"),
                            name = obj.optString("name", "Additional Service"),
                            description = obj.optString("description", ""),
                            priceInr = obj.optDouble("priceInr", 0.0),
                            enabled = obj.optBoolean("enabled", true)
                        )
                    )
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
        return (gross - alreadyPaidCreditInr).coerceAtLeast(1.0)
    }

    companion object {
        fun defaultAddOns(): List<AddOnService> = listOf(
            AddOnService(
                id = "ca_review",
                name = "CA Certification Review Checklist",
                description = "Detailed bank officer query readiness & document attestation checklist",
                priceInr = 249.0,
                enabled = true
            ),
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
            """[{"id":"ca_review","name":"CA Certification Review Checklist","description":"Detailed bank officer query readiness & document attestation checklist","priceInr":249.0,"enabled":true},{"id":"subsidy_note","name":"PMEGP / MUDRA / CGTMSE Eligibility Note","description":"Scheme-aligned subsidy & collateral coverage annexure","priceInr":149.0,"enabled":true},{"id":"executive_pitch","name":"Bank Branch Sanction Summary Sheet","description":"1-page credit manager ratio & collateral highlights cover note","priceInr":199.0,"enabled":true}]"""
    }
}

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
