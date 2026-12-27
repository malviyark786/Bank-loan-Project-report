package com.example.loyalty

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * Deterministic mirror of the authoritative backend loyalty engine (/backend/loyalty-functions/loyaltyEngine.js).
 *
 * Production transactions and discounts are always validated by the trusted backend API.
 * This Kotlin engine provides exact parity for:
 * - Dashboard milestone progress calculations
 * - Deterministic JVM/Robolectric unit tests across all slabs, renewals, expiries, and revocations
 * - Admin sandbox verification when running in TEST environment without an external backend URL
 */
object LoyaltyMembershipEngine {

    const val DAY_MS = 24L * 60L * 60L * 1000L
    const val MEMBERSHIP_VALIDITY_DAYS = 365
    const val MEMBERSHIP_VALIDITY_MS = MEMBERSHIP_VALIDITY_DAYS * DAY_MS
    const val MIN_QUALIFYING_REPORTS = 5
    const val MAX_DISCOUNT_PCT = 32

    val DISCOUNT_SLABS: List<DiscountSlabDefinition> = listOf(
        DiscountSlabDefinition(5, 19, 20, "5–19 reports"),
        DiscountSlabDefinition(20, 29, 23, "20–29 reports"),
        DiscountSlabDefinition(30, 39, 26, "30–39 reports"),
        DiscountSlabDefinition(40, 49, 29, "40–49 reports"),
        DiscountSlabDefinition(50, Int.MAX_VALUE, 32, "50+ reports")
    )

    data class PendingHistoryEvent(
        val eventType: MembershipHistoryEventType,
        val previousStatus: MembershipStatus,
        val newStatus: MembershipStatus,
        val previousDiscountPct: Int,
        val newDiscountPct: Int,
        val cycleReportCount: Int,
        val lifetimeReportCount: Int,
        val cycleStartDateMs: Long,
        val cycleExpiryDateMs: Long,
        val reason: String,
        val idempotencyKey: String,
        val actorUid: String = "SYSTEM",
        val actorEmail: String = "system@projectpro.in"
    )

    data class PendingNotification(
        val type: LoyaltyNotificationType,
        val title: String,
        val message: String,
        val idempotencyKey: String
    )

    data class RenewalEvaluationResult(
        val membership: LoyaltyMembershipRecord,
        val renewed: Boolean,
        val expired: Boolean,
        val historyEvents: List<PendingHistoryEvent>,
        val notifications: List<PendingNotification>
    )

    data class TransactionProcessingResult(
        val membership: LoyaltyMembershipRecord,
        val counted: Boolean,
        val duplicate: Boolean,
        val historyEvents: List<PendingHistoryEvent>,
        val notifications: List<PendingNotification>
    )

    data class AdminStatusChangeResult(
        val membership: LoyaltyMembershipRecord,
        val historyEvent: PendingHistoryEvent,
        val notification: PendingNotification
    )

    data class ReferralValidationResult(
        val allowed: Boolean,
        val reason: String = ""
    )

    private fun round2(value: Double): Double = round(value * 100.0) / 100.0

    fun calculateNextYearDiscountSlab(annualEligibleReports: Int): Int {
        val count = max(0, annualEligibleReports)
        return when {
            count < MIN_QUALIFYING_REPORTS -> 0
            count <= 19 -> 20
            count <= 29 -> 23
            count <= 39 -> 26
            count <= 49 -> 29
            else -> MAX_DISCOUNT_PCT
        }
    }

    /**
     * Strictly filters eligible paid report transactions.
     * Excludes failed, cancelled, refunded, incomplete, and test transactions.
     */
    fun isTransactionEligibleForMembership(tx: ReportTransactionRecord): Boolean {
        if (tx.paymentStatus != "VERIFIED_PAID") return false
        if (!tx.completedFlag) return false
        if (tx.refundedFlag) return false
        if (tx.cancelledFlag) return false
        if (tx.testTransactionFlag) return false
        if (tx.gatewayMode.equals("TEST", ignoreCase = true)) return false
        return true
    }

    fun generateMembershipId(uid: String, activationTimeMs: Long): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = activationTimeMs
        }
        val year = cal.get(Calendar.YEAR)
        var hash = -0x7ee3623b // 2166136261 signed 32-bit FNV offset basis
        val seed = "$uid:$activationTimeMs:PPLM"
        for (ch in seed) {
            hash = hash xor ch.code
            hash *= 16777619
        }
        val unsigned = hash.toUInt().toString(36).uppercase().padStart(6, '0').take(6)
        return "PPLM-$year-$unsigned"
    }

    fun generateReferralCode(uid: String): String {
        var hash = -0x7ee3623b
        val seed = "REF:$uid:PROJECTPRO"
        for (ch in seed) {
            hash = hash xor ch.code
            hash *= 16777619
        }
        val codePart = hash.toUInt().toString(36).uppercase().padStart(6, '0').take(6)
        return "PP$codePart"
    }

    fun buildReferralLink(code: String): String =
        "https://projectpro.in/join?ref=${code.trim().uppercase()}"

    fun evaluateAnnualRenewal(
        membership: LoyaltyMembershipRecord,
        nowMs: Long
    ): RenewalEvaluationResult {
        if (membership.statusEnum != MembershipStatus.ACTIVE) {
            return RenewalEvaluationResult(
                membership = membership,
                renewed = false,
                expired = false,
                historyEvents = emptyList(),
                notifications = emptyList()
            )
        }

        val notifications = mutableListOf<PendingNotification>()
        val historyEvents = mutableListOf<PendingHistoryEvent>()

        if (nowMs < membership.expiryDateMs) {
            val daysLeft = ceil((membership.expiryDateMs - nowMs).toDouble() / DAY_MS).toInt()
            if (daysLeft in 1..30) {
                val bucket = if (daysLeft <= 7) "7D" else "30D"
                val needed = max(0, MIN_QUALIFYING_REPORTS - membership.annualEligibleReportCount)
                val msg = if (needed > 0) {
                    "Your membership (${membership.membershipId}) expires in $daysLeft day(s). Complete $needed more paid report(s) to auto-renew."
                } else {
                    "Your membership (${membership.membershipId}) renews in $daysLeft day(s) at ${calculateNextYearDiscountSlab(membership.annualEligibleReportCount)}% discount."
                }
                notifications += PendingNotification(
                    type = LoyaltyNotificationType.EXPIRY_APPROACHING,
                    title = "Loyalty Membership Expiry Approaching",
                    message = msg,
                    idempotencyKey = "expiry_warn_${membership.userId}_c${membership.renewalCycleNumber}_$bucket"
                )
            }
            return RenewalEvaluationResult(
                membership = membership,
                renewed = false,
                expired = false,
                historyEvents = emptyList(),
                notifications = notifications
            )
        }

        val cycleId = "cycle_${membership.renewalCycleNumber}_${membership.expiryDateMs}"
        if (membership.lastProcessedRenewalCycleId == cycleId) {
            return RenewalEvaluationResult(
                membership = membership,
                renewed = false,
                expired = false,
                historyEvents = emptyList(),
                notifications = emptyList()
            )
        }

        val earnedDiscount = calculateNextYearDiscountSlab(membership.annualEligibleReportCount)
        if (earnedDiscount >= 20) {
            val nextCycle = membership.renewalCycleNumber + 1
            val newStart = nowMs
            val newExpiry = newStart + MEMBERSHIP_VALIDITY_MS
            val reason = "Automatically renewed for Year $nextCycle at $earnedDiscount% discount (${membership.annualEligibleReportCount} eligible reports completed)."
            val updated = membership.copy(
                status = MembershipStatus.ACTIVE.code,
                currentDiscountPct = earnedDiscount,
                startDateMs = newStart,
                expiryDateMs = newExpiry,
                annualEligibleReportCount = 0,
                renewalCycleNumber = nextCycle,
                lastProcessedRenewalCycleId = cycleId,
                statusReason = reason
            )
            historyEvents += PendingHistoryEvent(
                eventType = MembershipHistoryEventType.RENEWED,
                previousStatus = MembershipStatus.ACTIVE,
                newStatus = MembershipStatus.ACTIVE,
                previousDiscountPct = membership.currentDiscountPct,
                newDiscountPct = earnedDiscount,
                cycleReportCount = membership.annualEligibleReportCount,
                lifetimeReportCount = membership.lifetimeEligibleReportCount,
                cycleStartDateMs = membership.startDateMs,
                cycleExpiryDateMs = membership.expiryDateMs,
                reason = reason,
                idempotencyKey = "hist_renew_${membership.userId}_$cycleId"
            )
            notifications += PendingNotification(
                type = LoyaltyNotificationType.RENEWAL_COMPLETED,
                title = "Loyalty Membership Renewed!",
                message = "Your membership renewed automatically for 365 days at $earnedDiscount% discount based on ${membership.annualEligibleReportCount} paid reports.",
                idempotencyKey = "notif_renew_${membership.userId}_$cycleId"
            )
            return RenewalEvaluationResult(
                membership = updated,
                renewed = true,
                expired = false,
                historyEvents = historyEvents,
                notifications = notifications
            )
        }

        val expireReason = "Membership expired with ${membership.annualEligibleReportCount} eligible report(s) in the annual year (minimum 5 required). Generate 5 paid reports to qualify again."
        val expired = membership.copy(
            status = MembershipStatus.EXPIRED.code,
            currentDiscountPct = 0,
            qualifyingReportCount = 0,
            lastProcessedRenewalCycleId = cycleId,
            statusReason = expireReason
        )
        historyEvents += PendingHistoryEvent(
            eventType = MembershipHistoryEventType.EXPIRED,
            previousStatus = MembershipStatus.ACTIVE,
            newStatus = MembershipStatus.EXPIRED,
            previousDiscountPct = membership.currentDiscountPct,
            newDiscountPct = 0,
            cycleReportCount = membership.annualEligibleReportCount,
            lifetimeReportCount = membership.lifetimeEligibleReportCount,
            cycleStartDateMs = membership.startDateMs,
            cycleExpiryDateMs = membership.expiryDateMs,
            reason = expireReason,
            idempotencyKey = "hist_expire_${membership.userId}_$cycleId"
        )
        notifications += PendingNotification(
            type = LoyaltyNotificationType.MEMBERSHIP_EXPIRED,
            title = "Loyalty Membership Expired",
            message = expireReason,
            idempotencyKey = "notif_expire_${membership.userId}_$cycleId"
        )
        return RenewalEvaluationResult(
            membership = expired,
            renewed = false,
            expired = true,
            historyEvents = historyEvents,
            notifications = notifications
        )
    }

    fun processReportTransactionForMembership(
        currentMembership: LoyaltyMembershipRecord,
        tx: ReportTransactionRecord,
        nowMs: Long,
        processedTransactionIds: Set<String> = emptySet()
    ): TransactionProcessingResult {
        if (tx.transactionId.isBlank()) {
            return TransactionProcessingResult(currentMembership, false, false, emptyList(), emptyList())
        }
        if (tx.transactionId in processedTransactionIds) {
            return TransactionProcessingResult(currentMembership, false, true, emptyList(), emptyList())
        }

        val renewal = evaluateAnnualRenewal(currentMembership, nowMs)
        val historyEvents = renewal.historyEvents.toMutableList()
        val notifications = renewal.notifications.toMutableList()
        var state = renewal.membership

        if (!isTransactionEligibleForMembership(tx)) {
            return TransactionProcessingResult(state, false, false, historyEvents, notifications)
        }

        // Suspended or Revoked users keep paid history count, but do not activate or earn active discounts
        if (state.statusEnum == MembershipStatus.SUSPENDED || state.statusEnum == MembershipStatus.REVOKED) {
            state = state.copy(lifetimeEligibleReportCount = state.lifetimeEligibleReportCount + 1)
            return TransactionProcessingResult(state, false, false, historyEvents, notifications)
        }

        val nextLifetime = state.lifetimeEligibleReportCount + 1

        if (state.statusEnum == MembershipStatus.NOT_QUALIFIED || state.statusEnum == MembershipStatus.EXPIRED) {
            val nextQualifying = state.qualifyingReportCount + 1
            if (nextQualifying >= MIN_QUALIFYING_REPORTS) {
                val memberId = state.membershipId.ifBlank { generateMembershipId(state.userId, nowMs) }
                val nextCycle = state.renewalCycleNumber + 1
                val reason = "Automatically activated after 5 successfully paid reports."
                val activated = state.copy(
                    membershipId = memberId,
                    status = MembershipStatus.ACTIVE.code,
                    currentDiscountPct = 20,
                    startDateMs = nowMs,
                    expiryDateMs = nowMs + MEMBERSHIP_VALIDITY_MS,
                    annualEligibleReportCount = 0,
                    qualifyingReportCount = 0,
                    lifetimeEligibleReportCount = nextLifetime,
                    renewalCycleNumber = nextCycle,
                    statusReason = reason
                )
                historyEvents += PendingHistoryEvent(
                    eventType = MembershipHistoryEventType.ACTIVATED,
                    previousStatus = state.statusEnum,
                    newStatus = MembershipStatus.ACTIVE,
                    previousDiscountPct = 0,
                    newDiscountPct = 20,
                    cycleReportCount = MIN_QUALIFYING_REPORTS,
                    lifetimeReportCount = nextLifetime,
                    cycleStartDateMs = activated.startDateMs,
                    cycleExpiryDateMs = activated.expiryDateMs,
                    reason = reason,
                    idempotencyKey = "hist_activate_${state.userId}_c$nextCycle"
                )
                notifications += PendingNotification(
                    type = LoyaltyNotificationType.MEMBERSHIP_ACTIVATED,
                    title = "Project Pro Loyalty Membership Activated!",
                    message = "Membership $memberId is now ACTIVE for 365 days with 20% off eligible report generation.",
                    idempotencyKey = "notif_activate_${state.userId}_c$nextCycle"
                )
                return TransactionProcessingResult(activated, true, false, historyEvents, notifications)
            }

            val updated = state.copy(
                qualifyingReportCount = nextQualifying,
                lifetimeEligibleReportCount = nextLifetime
            )
            if (nextQualifying == 3 || nextQualifying == 4) {
                notifications += PendingNotification(
                    type = LoyaltyNotificationType.REPORT_MILESTONE,
                    title = "$nextQualifying/5 Qualifying Reports Completed",
                    message = "Generate ${MIN_QUALIFYING_REPORTS - nextQualifying} more paid report(s) to unlock 20% Loyalty Membership automatically.",
                    idempotencyKey = "notif_qual_${state.userId}_c${state.renewalCycleNumber}_$nextQualifying"
                )
            }
            return TransactionProcessingResult(updated, true, false, historyEvents, notifications)
        }

        // Active membership year
        val prevAnnual = state.annualEligibleReportCount
        val nextAnnual = prevAnnual + 1
        val prevSlab = calculateNextYearDiscountSlab(prevAnnual)
        val nextSlab = calculateNextYearDiscountSlab(nextAnnual)

        val updated = state.copy(
            annualEligibleReportCount = nextAnnual,
            lifetimeEligibleReportCount = nextLifetime
        )

        if (nextAnnual == 5) {
            notifications += PendingNotification(
                type = LoyaltyNotificationType.REPORT_MILESTONE,
                title = "Annual Renewal Milestone Achieved!",
                message = "You generated 5 eligible reports this year. Automatic 365-day renewal at 20%+ discount is secured.",
                idempotencyKey = "notif_m5_${state.userId}_c${state.renewalCycleNumber}"
            )
        } else if (nextAnnual == 20) {
            notifications += PendingNotification(
                type = LoyaltyNotificationType.MILESTONE_20_REPORTS,
                title = "20-Report Milestone Achieved!",
                message = "Congratulations on 20 eligible reports this year! You unlocked the 23% next-year discount slab.",
                idempotencyKey = "notif_m20_${state.userId}_c${state.renewalCycleNumber}"
            )
        }

        if (nextSlab > prevSlab && prevSlab >= 20) {
            val slabReason = "Earned next-year discount slab upgrade from $prevSlab% to $nextSlab% at $nextAnnual annual reports."
            historyEvents += PendingHistoryEvent(
                eventType = MembershipHistoryEventType.SLAB_UPGRADED,
                previousStatus = MembershipStatus.ACTIVE,
                newStatus = MembershipStatus.ACTIVE,
                previousDiscountPct = prevSlab,
                newDiscountPct = nextSlab,
                cycleReportCount = nextAnnual,
                lifetimeReportCount = nextLifetime,
                cycleStartDateMs = state.startDateMs,
                cycleExpiryDateMs = state.expiryDateMs,
                reason = slabReason,
                idempotencyKey = "hist_slab_${state.userId}_c${state.renewalCycleNumber}_$nextSlab"
            )
            notifications += PendingNotification(
                type = LoyaltyNotificationType.SLAB_UPGRADED,
                title = "Discount Slab Upgraded to $nextSlab%!",
                message = "You reached $nextAnnual eligible reports this year. Your next renewal will apply a $nextSlab% discount.",
                idempotencyKey = "notif_slab_${state.userId}_c${state.renewalCycleNumber}_$nextSlab"
            )
        }

        return TransactionProcessingResult(updated, true, false, historyEvents, notifications)
    }

    fun calculateCheckoutPricingQuote(
        eligibleReportChargeInr: Double,
        addOnChargeInr: Double = 0.0,
        alreadyPaidCreditInr: Double = 0.0,
        membership: LoyaltyMembershipRecord?,
        settings: MembershipSettingsRecord = MembershipSettingsRecord(),
        couponCode: String = "",
        nowMs: Long = System.currentTimeMillis(),
        verificationSource: String = "BACKEND_VERIFIED"
    ): LoyaltyPricingQuote {
        val baseEligible = max(0.0, eligibleReportChargeInr)
        val baseAddOns = max(0.0, addOnChargeInr)
        val credit = max(0.0, alreadyPaidCreditInr)
        val originalSubtotal = round2(max(0.0, baseEligible + baseAddOns - credit))
        val netEligible = round2(max(0.0, baseEligible - credit))

        val isMemberActive = membership != null &&
            membership.statusEnum == MembershipStatus.ACTIVE &&
            membership.expiryDateMs > nowMs &&
            membership.currentDiscountPct > 0

        val normalizedCoupon = couponCode.trim().uppercase()
        val isCouponIncompatible = normalizedCoupon.isNotEmpty() && (
            !settings.allowCouponStacking ||
                settings.incompatibleCoupons.any { it.equals(normalizedCoupon, ignoreCase = true) }
            )

        var appliedDiscountPct = 0
        var blockedReason = ""

        if (isMemberActive) {
            appliedDiscountPct = min(MAX_DISCOUNT_PCT, max(0, membership!!.currentDiscountPct))
            if (normalizedCoupon.isNotEmpty() && isCouponIncompatible) {
                blockedReason = "Coupon \"$normalizedCoupon\" cannot be combined with your $appliedDiscountPct% Loyalty Membership discount."
            }
        }

        val discountAmount = round2((netEligible * appliedDiscountPct) / 100.0)
        val discountedReportCharge = round2(max(0.0, netEligible - discountAmount))
        val taxableBase = if (settings.applyDiscountToTaxes) {
            round2(discountedReportCharge + baseAddOns)
        } else {
            originalSubtotal
        }
        val taxRate = settings.taxRatePct.coerceIn(0.0, 50.0)
        val taxAmount = round2((taxableBase * taxRate) / 100.0)
        val finalPayable = round2(max(1.0, discountedReportCharge + baseAddOns + taxAmount))

        return LoyaltyPricingQuote(
            membershipId = membership?.membershipId.orEmpty(),
            membershipStatus = membership?.statusEnum ?: MembershipStatus.NOT_QUALIFIED,
            originalPriceInr = originalSubtotal,
            eligibleReportChargeInr = netEligible,
            addOnChargeInr = round2(baseAddOns),
            discountPct = appliedDiscountPct,
            discountAmountInr = discountAmount,
            taxRatePct = taxRate,
            taxAmountInr = taxAmount,
            discountAppliedToTaxes = settings.applyDiscountToTaxes,
            couponCode = if (blockedReason.isEmpty()) normalizedCoupon else "",
            couponBlockedReason = blockedReason,
            finalPayableInr = finalPayable,
            verificationSource = verificationSource
        )
    }

    fun applyAdminStatusChange(
        membership: LoyaltyMembershipRecord,
        targetStatus: MembershipStatus,
        reason: String,
        actorUid: String,
        actorEmail: String,
        supportContact: String,
        nowMs: Long
    ): AdminStatusChangeResult {
        require(
            targetStatus == MembershipStatus.SUSPENDED ||
                targetStatus == MembershipStatus.REVOKED ||
                targetStatus == MembershipStatus.ACTIVE
        ) { "Unsupported admin status transition: $targetStatus" }
        val trimmedReason = reason.trim()
        require(trimmedReason.length >= 5) { "Reason must be at least 5 characters." }

        val nextDiscount = if (targetStatus == MembershipStatus.ACTIVE) {
            max(20, membership.currentDiscountPct)
        } else {
            0
        }

        val updated = membership.copy(
            status = targetStatus.code,
            currentDiscountPct = nextDiscount,
            statusReason = trimmedReason,
            supportContact = supportContact.ifBlank { membership.supportContact.ifBlank { "support@projectpro.in" } }
        )

        val eventType = when (targetStatus) {
            MembershipStatus.SUSPENDED -> MembershipHistoryEventType.SUSPENDED
            MembershipStatus.REVOKED -> MembershipHistoryEventType.REVOKED
            else -> MembershipHistoryEventType.REINSTATED
        }
        val notifType = when (targetStatus) {
            MembershipStatus.SUSPENDED -> LoyaltyNotificationType.MEMBERSHIP_SUSPENDED
            MembershipStatus.REVOKED -> LoyaltyNotificationType.MEMBERSHIP_REVOKED
            else -> LoyaltyNotificationType.MEMBERSHIP_REINSTATED
        }
        val title = when (targetStatus) {
            MembershipStatus.REVOKED -> "Loyalty Membership Revoked"
            MembershipStatus.SUSPENDED -> "Loyalty Membership Suspended"
            else -> "Loyalty Membership Reinstated"
        }
        val message = if (targetStatus == MembershipStatus.ACTIVE) {
            "Your Project Pro Loyalty Membership (${membership.membershipId}) has been reinstated at $nextDiscount% discount."
        } else {
            "Your membership is ${targetStatus.label}. Future discounts are paused immediately while previous transactions remain preserved. Reason: $trimmedReason. Support: ${updated.supportContact}"
        }

        return AdminStatusChangeResult(
            membership = updated,
            historyEvent = PendingHistoryEvent(
                eventType = eventType,
                previousStatus = membership.statusEnum,
                newStatus = targetStatus,
                previousDiscountPct = membership.currentDiscountPct,
                newDiscountPct = nextDiscount,
                cycleReportCount = membership.annualEligibleReportCount,
                lifetimeReportCount = membership.lifetimeEligibleReportCount,
                cycleStartDateMs = membership.startDateMs,
                cycleExpiryDateMs = membership.expiryDateMs,
                reason = trimmedReason,
                idempotencyKey = "hist_admin_${membership.userId}_${targetStatus.code}_$nowMs",
                actorUid = actorUid,
                actorEmail = actorEmail
            ),
            notification = PendingNotification(
                type = notifType,
                title = title,
                message = message,
                idempotencyKey = "notif_admin_${membership.userId}_${targetStatus.code}_$nowMs"
            )
        )
    }

    fun validateReferralRegistration(
        referrerUid: String,
        referrerEmail: String,
        referredUid: String,
        referredEmail: String,
        existingReferredByUid: String,
        existingCircularReferral: Boolean
    ): ReferralValidationResult {
        if (referrerUid.isBlank() || referredUid.isBlank()) {
            return ReferralValidationResult(false, "Invalid account details for referral.")
        }
        if (referrerUid == referredUid) {
            return ReferralValidationResult(false, "Self-referrals are not permitted.")
        }
        if (referrerEmail.isNotBlank() && referredEmail.isNotBlank() &&
            referrerEmail.trim().equals(referredEmail.trim(), ignoreCase = true)
        ) {
            return ReferralValidationResult(false, "Duplicate account / same-email referrals are not permitted.")
        }
        if (existingReferredByUid.isNotBlank()) {
            return ReferralValidationResult(false, "Your account has already redeemed a referral code.")
        }
        if (existingCircularReferral) {
            return ReferralValidationResult(false, "Circular or duplicate referral detected.")
        }
        return ReferralValidationResult(true)
    }

    fun buildProgressSummary(
        membership: LoyaltyMembershipRecord?,
        nowMs: Long = System.currentTimeMillis()
    ): MembershipProgressSummary {
        val m = membership ?: LoyaltyMembershipRecord()
        val status = m.statusEnum
        val daysRemaining = if (status == MembershipStatus.ACTIVE && m.expiryDateMs > nowMs) {
            ceil((m.expiryDateMs - nowMs).toDouble() / DAY_MS).toInt()
        } else {
            0
        }

        val trackingCount = if (status == MembershipStatus.ACTIVE) {
            m.annualEligibleReportCount
        } else {
            m.qualifyingReportCount
        }
        val projectedNextYear = calculateNextYearDiscountSlab(m.annualEligibleReportCount)
        val neededForQual = if (status == MembershipStatus.NOT_QUALIFIED || status == MembershipStatus.EXPIRED) {
            max(0, MIN_QUALIFYING_REPORTS - m.qualifyingReportCount)
        } else {
            0
        }
        val neededForRenewal = if (status == MembershipStatus.ACTIVE) {
            max(0, MIN_QUALIFYING_REPORTS - m.annualEligibleReportCount)
        } else {
            neededForQual
        }

        val nextSlab = DISCOUNT_SLABS.firstOrNull { trackingCount < it.minReports }
        val slabs = DISCOUNT_SLABS.mapIndexed { idx, slab ->
            val reached = trackingCount >= slab.minReports
            val prevThreshold = if (idx == 0) 0 else DISCOUNT_SLABS[idx - 1].minReports
            val progress = when {
                reached -> 1f
                trackingCount <= prevThreshold -> 0f
                else -> ((trackingCount - prevThreshold).toFloat() / (slab.minReports - prevThreshold).toFloat()).coerceIn(0f, 1f)
            }
            SlabMilestoneProgress(
                slab = slab,
                reached = reached,
                isCurrentTarget = nextSlab == slab,
                progressFraction = progress,
                reportsRemaining = max(0, slab.minReports - trackingCount)
            )
        }

        return MembershipProgressSummary(
            status = status,
            membershipId = m.membershipId,
            currentDiscountPct = if (status == MembershipStatus.ACTIVE) m.currentDiscountPct else 0,
            projectedNextYearDiscountPct = if (status == MembershipStatus.ACTIVE) projectedNextYear else 0,
            startDateMs = m.startDateMs,
            expiryDateMs = m.expiryDateMs,
            daysRemaining = daysRemaining,
            annualEligibleReportCount = m.annualEligibleReportCount,
            qualifyingReportCount = m.qualifyingReportCount,
            lifetimeEligibleReportCount = m.lifetimeEligibleReportCount,
            reportsNeededForQualification = neededForQual,
            reportsNeededForRenewal = neededForRenewal,
            nextSlabDiscountPct = nextSlab?.discountPct,
            reportsNeededForNextSlab = nextSlab?.let { max(0, it.minReports - trackingCount) } ?: 0,
            slabs = slabs
        )
    }
}
