package com.example.loyalty

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

enum class MembershipStatus(val code: String, val label: String) {
    NOT_QUALIFIED("NOT_QUALIFIED", "Not Yet Active"),
    ACTIVE("ACTIVE", "Active"),
    EXPIRED("EXPIRED", "Expired"),
    SUSPENDED("SUSPENDED", "Suspended"),
    REVOKED("REVOKED", "Revoked");

    companion object {
        fun fromCode(raw: String?): MembershipStatus =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: NOT_QUALIFIED
    }
}

enum class MembershipHistoryEventType(val code: String, val label: String) {
    ACTIVATED("ACTIVATED", "Membership Activated"),
    RENEWED("RENEWED", "Annual Renewal"),
    SLAB_UPGRADED("SLAB_UPGRADED", "Discount Slab Upgraded"),
    EXPIRED("EXPIRED", "Membership Expired"),
    SUSPENDED("SUSPENDED", "Membership Suspended"),
    REVOKED("REVOKED", "Membership Revoked"),
    REINSTATED("REINSTATED", "Membership Reinstated"),
    MILESTONE_REACHED("MILESTONE_REACHED", "Milestone Reached");

    companion object {
        fun fromCode(raw: String?): MembershipHistoryEventType =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: MILESTONE_REACHED
    }
}

enum class LoyaltyNotificationType(val code: String, val badgeLabel: String) {
    MEMBERSHIP_ACTIVATED("MEMBERSHIP_ACTIVATED", "Activated"),
    REPORT_MILESTONE("REPORT_MILESTONE", "Milestone"),
    MILESTONE_20_REPORTS("MILESTONE_20_REPORTS", "20 Reports"),
    SLAB_UPGRADED("SLAB_UPGRADED", "Slab Upgrade"),
    RENEWAL_COMPLETED("RENEWAL_COMPLETED", "Renewed"),
    EXPIRY_APPROACHING("EXPIRY_APPROACHING", "Expiring Soon"),
    MEMBERSHIP_EXPIRED("MEMBERSHIP_EXPIRED", "Expired"),
    MEMBERSHIP_SUSPENDED("MEMBERSHIP_SUSPENDED", "Suspended"),
    MEMBERSHIP_REVOKED("MEMBERSHIP_REVOKED", "Revoked"),
    MEMBERSHIP_REINSTATED("MEMBERSHIP_REINSTATED", "Reinstated");

    companion object {
        fun fromCode(raw: String?): LoyaltyNotificationType =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: REPORT_MILESTONE
    }
}

enum class ReferralStatus(val code: String, val label: String) {
    REGISTERED("REGISTERED", "Registered"),
    PAID_REWARDED("PAID_REWARDED", "Paid & Rewarded"),
    REJECTED("REJECTED", "Rejected");

    companion object {
        fun fromCode(raw: String?): ReferralStatus =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: REGISTERED
    }
}

@Immutable
data class DiscountSlabDefinition(
    val minReports: Int,
    val maxReports: Int,
    val discountPct: Int,
    val rangeLabel: String
)

@Immutable
data class SlabMilestoneProgress(
    val slab: DiscountSlabDefinition,
    val reached: Boolean,
    val isCurrentTarget: Boolean,
    val progressFraction: Float,
    val reportsRemaining: Int
)

@Immutable
data class MembershipProgressSummary(
    val status: MembershipStatus,
    val membershipId: String,
    val currentDiscountPct: Int,
    val projectedNextYearDiscountPct: Int,
    val startDateMs: Long,
    val expiryDateMs: Long,
    val daysRemaining: Int,
    val annualEligibleReportCount: Int,
    val qualifyingReportCount: Int,
    val lifetimeEligibleReportCount: Int,
    val reportsNeededForQualification: Int,
    val reportsNeededForRenewal: Int,
    val nextSlabDiscountPct: Int?,
    val reportsNeededForNextSlab: Int,
    val slabs: List<SlabMilestoneProgress>
)

@Immutable
data class LoyaltyPricingQuote(
    val membershipId: String = "",
    val membershipStatus: MembershipStatus = MembershipStatus.NOT_QUALIFIED,
    val originalPriceInr: Double = 0.0,
    val eligibleReportChargeInr: Double = 0.0,
    val addOnChargeInr: Double = 0.0,
    val discountPct: Int = 0,
    val discountAmountInr: Double = 0.0,
    val taxRatePct: Double = 18.0,
    val taxAmountInr: Double = 0.0,
    val discountAppliedToTaxes: Boolean = false,
    val couponCode: String = "",
    val couponBlockedReason: String = "",
    val finalPayableInr: Double = 0.0,
    val verificationSource: String = "BACKEND_VERIFIED"
)

@Immutable
@Keep
@IgnoreExtraProperties
data class UserAccountRecord(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val referralCode: String = "",
    val referredByCode: String = "",
    val referredByUid: String = "",
    val referralRewardBalanceInr: Double = 0.0,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Immutable
@Keep
@IgnoreExtraProperties
data class LoyaltyMembershipRecord(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val membershipId: String = "",
    val status: String = MembershipStatus.NOT_QUALIFIED.code,
    val currentDiscountPct: Int = 0,
    val startDateMs: Long = 0L,
    val expiryDateMs: Long = 0L,
    val annualEligibleReportCount: Int = 0,
    val qualifyingReportCount: Int = 0,
    val lifetimeEligibleReportCount: Int = 0,
    val renewalCycleNumber: Int = 0,
    val lastProcessedRenewalCycleId: String = "",
    val statusReason: String = "",
    val supportContact: String = "support@projectpro.in",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val statusEnum: MembershipStatus get() = MembershipStatus.fromCode(status)
}

@Immutable
@Keep
@IgnoreExtraProperties
data class MembershipHistoryRecord(
    @DocumentId val docId: String = "",
    val historyId: String = "",
    val userId: String = "",
    val membershipId: String = "",
    val eventType: String = MembershipHistoryEventType.MILESTONE_REACHED.code,
    val previousStatus: String = "",
    val newStatus: String = "",
    val previousDiscountPct: Int = 0,
    val newDiscountPct: Int = 0,
    val cycleReportCount: Int = 0,
    val lifetimeReportCount: Int = 0,
    val cycleStartDateMs: Long = 0L,
    val cycleExpiryDateMs: Long = 0L,
    val reason: String = "",
    val actorUid: String = "",
    val actorEmail: String = "",
    val idempotencyKey: String = "",
    val createdAt: Timestamp? = null
) {
    val eventEnum: MembershipHistoryEventType get() = MembershipHistoryEventType.fromCode(eventType)
}

@Immutable
@Keep
@IgnoreExtraProperties
data class ReportTransactionRecord(
    @DocumentId val docId: String = "",
    val transactionId: String = "",
    val orderId: String = "",
    val reportId: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val businessName: String = "",
    val reportPackage: String = "",
    val originalPriceInr: Double = 0.0,
    val eligibleChargeInr: Double = 0.0,
    val addOnChargeInr: Double = 0.0,
    val membershipId: String = "",
    val membershipStatusAtPurchase: String = MembershipStatus.NOT_QUALIFIED.code,
    val discountPct: Int = 0,
    val discountAmountInr: Double = 0.0,
    val taxRatePct: Double = 18.0,
    val taxAmountInr: Double = 0.0,
    val couponCode: String = "",
    val finalPayableInr: Double = 0.0,
    val paymentStatus: String = "VERIFIED_PAID",
    val gatewayMode: String = "LIVE",
    val completedFlag: Boolean = true,
    val refundedFlag: Boolean = false,
    val cancelledFlag: Boolean = false,
    val testTransactionFlag: Boolean = false,
    val countedForMembership: Boolean = false,
    val membershipCycleNumber: Int = 0,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Immutable
@Keep
@IgnoreExtraProperties
data class ReferralCodeRecord(
    @DocumentId val docId: String = "",
    val code: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val activeFlag: Boolean = true,
    val createdAt: Timestamp? = null
)

@Immutable
@Keep
@IgnoreExtraProperties
data class ReferralTransactionRecord(
    @DocumentId val docId: String = "",
    val refTxnId: String = "",
    val referralCode: String = "",
    val referrerUid: String = "",
    val referrerEmail: String = "",
    val referredUid: String = "",
    val referredEmail: String = "",
    val triggerTransactionId: String = "",
    val status: String = ReferralStatus.REGISTERED.code,
    val rewardAmountInr: Double = 0.0,
    val countedTowardReportMilestones: Boolean = false,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val statusEnum: ReferralStatus get() = ReferralStatus.fromCode(status)
}

@Immutable
@Keep
@IgnoreExtraProperties
data class MembershipNotificationRecord(
    @DocumentId val docId: String = "",
    val notifId: String = "",
    val userId: String = "",
    val type: String = LoyaltyNotificationType.REPORT_MILESTONE.code,
    val title: String = "",
    val message: String = "",
    val readFlag: Boolean = false,
    val idempotencyKey: String = "",
    val readAtMs: Long = 0L,
    val createdAt: Timestamp? = null
) {
    val typeEnum: LoyaltyNotificationType get() = LoyaltyNotificationType.fromCode(type)
}

@Immutable
@Keep
@IgnoreExtraProperties
data class MembershipSettingsRecord(
    @DocumentId val docId: String = "",
    val programName: String = "Project Pro Loyalty Membership",
    val taxRatePct: Double = 18.0,
    val applyDiscountToTaxes: Boolean = false,
    val allowCouponStacking: Boolean = false,
    val incompatibleCoupons: List<String> = listOf("WELCOME10", "FESTIVE15", "PROMO20", "FLAT200"),
    val referralRewardInr: Double = 150.0,
    val supportEmail: String = "support@projectpro.in",
    val supportPhone: String = "+91-1800-120-7760",
    val termsSummary: String = "Project Pro Loyalty Membership grants 20%–32% annual performance discounts on eligible paid report generation. Project Pro reserves the right to suspend or revoke membership for fraud, self-referral, or terms violations while preserving paid transaction history.",
    val updatedByEmail: String = "",
    val updatedAt: Timestamp? = null
)
