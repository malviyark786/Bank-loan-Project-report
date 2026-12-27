"use strict";

const DAY_MS = 24 * 60 * 60 * 1000;
const MEMBERSHIP_VALIDITY_DAYS = 365;
const MEMBERSHIP_VALIDITY_MS = MEMBERSHIP_VALIDITY_DAYS * DAY_MS;
const MIN_QUALIFYING_REPORTS = 5;
const MAX_DISCOUNT_PCT = 32;

const MEMBERSHIP_STATUS = Object.freeze({
  NOT_QUALIFIED: "NOT_QUALIFIED",
  ACTIVE: "ACTIVE",
  EXPIRED: "EXPIRED",
  SUSPENDED: "SUSPENDED",
  REVOKED: "REVOKED",
});

const DISCOUNT_SLABS = Object.freeze([
  { minReports: 5, maxReports: 19, discountPct: 20, label: "20% Loyalty Slab" },
  { minReports: 20, maxReports: 29, discountPct: 23, label: "23% Loyalty Slab" },
  { minReports: 30, maxReports: 39, discountPct: 26, label: "26% Loyalty Slab" },
  { minReports: 40, maxReports: 49, discountPct: 29, label: "29% Loyalty Slab" },
  { minReports: 50, maxReports: Number.MAX_SAFE_INTEGER, discountPct: 32, label: "32% Max Loyalty Slab" },
]);

function round2(value) {
  return Math.round((Number(value) + Number.EPSILON) * 100) / 100;
}

/**
 * Computes next-year discount percentage from annual eligible paid reports.
 * Returns 0 if below minimum 5 reports (triggers expiry on renewal).
 */
function calculateNextYearDiscountSlab(annualEligibleReports) {
  const count = Math.max(0, Math.floor(Number(annualEligibleReports) || 0));
  if (count < MIN_QUALIFYING_REPORTS) return 0;
  if (count <= 19) return 20;
  if (count <= 29) return 23;
  if (count <= 39) return 26;
  if (count <= 49) return 29;
  return MAX_DISCOUNT_PCT;
}

/**
 * Strictly determines whether a report transaction counts toward loyalty eligibility.
 * Excludes failed, cancelled, refunded, incomplete, and test transactions.
 */
function isTransactionEligibleForMembership(tx) {
  if (!tx || typeof tx !== "object") return false;
  if (tx.paymentStatus !== "VERIFIED_PAID") return false;
  if (tx.completedFlag !== true) return false;
  if (tx.refundedFlag === true) return false;
  if (tx.cancelledFlag === true) return false;
  if (tx.testTransactionFlag === true) return false;
  if (String(tx.gatewayMode || "").toUpperCase() === "TEST") return false;
  return true;
}

/**
 * Computes deterministic membership ID (e.g. PPLM-2026-A8F3K2).
 */
function generateMembershipId(uid, activationTimeMs) {
  const year = new Date(activationTimeMs).getUTCFullYear();
  let hash = 2166136261;
  const seed = `${uid}:${activationTimeMs}:PPLM`;
  for (let i = 0; i < seed.length; i++) {
    hash ^= seed.charCodeAt(i);
    hash = Math.imul(hash, 16777619);
  }
  const suffix = (hash >>> 0).toString(36).toUpperCase().padStart(6, "0").slice(0, 6);
  return `PPLM-${year}-${suffix}`;
}

/**
 * Evaluates annual automatic renewal or expiry at or after expiryDateMs.
 * Idempotent via lastProcessedRenewalCycleId = `cycle_${renewalCycleNumber}_${expiryDateMs}`.
 */
function evaluateAnnualRenewal(membership, nowMs) {
  const notifications = [];
  const historyEvents = [];

  if (!membership || membership.status !== MEMBERSHIP_STATUS.ACTIVE) {
    return { membership, renewed: false, expired: false, notifications, historyEvents };
  }

  if (nowMs < membership.expiryDateMs) {
    const daysLeft = Math.ceil((membership.expiryDateMs - nowMs) / DAY_MS);
    if (daysLeft <= 30 && daysLeft > 0) {
      const bucket = daysLeft <= 7 ? "7D" : "30D";
      notifications.push({
        type: "EXPIRY_APPROACHING",
        title: "Loyalty Membership Expiry Approaching",
        message: `Your membership (${membership.membershipId}) expires in ${daysLeft} day(s). Generate at least ${Math.max(0, MIN_QUALIFYING_REPORTS - membership.annualEligibleReportCount)} more eligible report(s) to auto-renew.`,
        idempotencyKey: `expiry_warn_${membership.userId}_c${membership.renewalCycleNumber}_${bucket}`,
      });
    }
    return { membership, renewed: false, expired: false, notifications, historyEvents };
  }

  const cycleId = `cycle_${membership.renewalCycleNumber}_${membership.expiryDateMs}`;
  if (membership.lastProcessedRenewalCycleId === cycleId) {
    // Already processed idempotently
    return { membership, renewed: false, expired: false, notifications, historyEvents };
  }

  const earnedDiscount = calculateNextYearDiscountSlab(membership.annualEligibleReportCount);

  if (earnedDiscount >= 20) {
    const nextCycleNumber = membership.renewalCycleNumber + 1;
    const newStartMs = nowMs;
    const newExpiryMs = newStartMs + MEMBERSHIP_VALIDITY_MS;
    const updated = {
      ...membership,
      status: MEMBERSHIP_STATUS.ACTIVE,
      currentDiscountPct: earnedDiscount,
      startDateMs: newStartMs,
      expiryDateMs: newExpiryMs,
      annualEligibleReportCount: 0,
      renewalCycleNumber: nextCycleNumber,
      lastProcessedRenewalCycleId: cycleId,
      statusReason: `Automatically renewed for Year ${nextCycleNumber} with ${earnedDiscount}% discount (${membership.annualEligibleReportCount} eligible reports in prior year).`,
    };

    historyEvents.push({
      eventType: "RENEWED",
      previousStatus: MEMBERSHIP_STATUS.ACTIVE,
      newStatus: MEMBERSHIP_STATUS.ACTIVE,
      previousDiscountPct: membership.currentDiscountPct,
      newDiscountPct: earnedDiscount,
      cycleReportCount: membership.annualEligibleReportCount,
      lifetimeReportCount: membership.lifetimeEligibleReportCount,
      cycleStartDateMs: membership.startDateMs,
      cycleExpiryDateMs: membership.expiryDateMs,
      reason: updated.statusReason,
      idempotencyKey: `hist_renew_${membership.userId}_${cycleId}`,
    });

    notifications.push({
      type: "RENEWAL_COMPLETED",
      title: "Loyalty Membership Renewed!",
      message: `Your Project Pro Loyalty Membership renewed automatically for 365 days at ${earnedDiscount}% discount based on ${membership.annualEligibleReportCount} eligible reports.`,
      idempotencyKey: `notif_renew_${membership.userId}_${cycleId}`,
    });

    return { membership: updated, renewed: true, expired: false, notifications, historyEvents };
  }

  // Fewer than 5 reports -> Expired (preserve all history & lifetime count)
  const expiredState = {
    ...membership,
    status: MEMBERSHIP_STATUS.EXPIRED,
    currentDiscountPct: 0,
    qualifyingReportCount: 0,
    lastProcessedRenewalCycleId: cycleId,
    statusReason: `Membership expired after ${membership.annualEligibleReportCount} eligible report(s) in the annual cycle (minimum 5 required). Generate 5 paid reports to qualify again.`,
  };

  historyEvents.push({
    eventType: "EXPIRED",
    previousStatus: MEMBERSHIP_STATUS.ACTIVE,
    newStatus: MEMBERSHIP_STATUS.EXPIRED,
    previousDiscountPct: membership.currentDiscountPct,
    newDiscountPct: 0,
    cycleReportCount: membership.annualEligibleReportCount,
    lifetimeReportCount: membership.lifetimeEligibleReportCount,
    cycleStartDateMs: membership.startDateMs,
    cycleExpiryDateMs: membership.expiryDateMs,
    reason: expiredState.statusReason,
    idempotencyKey: `hist_expire_${membership.userId}_${cycleId}`,
  });

  notifications.push({
    type: "MEMBERSHIP_EXPIRED",
    title: "Loyalty Membership Expired",
    message: expiredState.statusReason,
    idempotencyKey: `notif_expire_${membership.userId}_${cycleId}`,
  });

  return { membership: expiredState, renewed: false, expired: true, notifications, historyEvents };
}

/**
 * Processes a report transaction idempotently against the user's membership state.
 */
function processReportTransactionForMembership(currentMembership, tx, nowMs, processedTransactionIds = new Set()) {
  const notifications = [];
  const historyEvents = [];

  if (!tx || !tx.transactionId) {
    return { membership: currentMembership, counted: false, duplicate: false, notifications, historyEvents };
  }
  if (processedTransactionIds.has(tx.transactionId)) {
    return { membership: currentMembership, counted: false, duplicate: true, notifications, historyEvents };
  }

  // First evaluate expiry/renewal if currently active
  const renewalEval = evaluateAnnualRenewal(currentMembership, nowMs);
  let state = renewalEval.membership;
  notifications.push(...renewalEval.notifications);
  historyEvents.push(...renewalEval.historyEvents);

  if (!isTransactionEligibleForMembership(tx)) {
    return { membership: state, counted: false, duplicate: false, notifications, historyEvents };
  }

  // Suspended or Revoked memberships cannot earn active activation/discounts until reinstated
  if (state.status === MEMBERSHIP_STATUS.SUSPENDED || state.status === MEMBERSHIP_STATUS.REVOKED) {
    state = {
      ...state,
      lifetimeEligibleReportCount: state.lifetimeEligibleReportCount + 1,
    };
    return { membership: state, counted: false, duplicate: false, notifications, historyEvents };
  }

  const nextLifetime = state.lifetimeEligibleReportCount + 1;

  if (state.status === MEMBERSHIP_STATUS.NOT_QUALIFIED || state.status === MEMBERSHIP_STATUS.EXPIRED) {
    const nextQualifying = state.qualifyingReportCount + 1;
    if (nextQualifying >= MIN_QUALIFYING_REPORTS) {
      const membershipId = state.membershipId || generateMembershipId(state.userId, nowMs);
      const nextCycle = state.renewalCycleNumber + 1;
      const activated = {
        ...state,
        membershipId,
        status: MEMBERSHIP_STATUS.ACTIVE,
        currentDiscountPct: 20,
        startDateMs: nowMs,
        expiryDateMs: nowMs + MEMBERSHIP_VALIDITY_MS,
        annualEligibleReportCount: 0,
        qualifyingReportCount: 0,
        lifetimeEligibleReportCount: nextLifetime,
        renewalCycleNumber: nextCycle,
        statusReason: "Automatically activated after 5 successfully paid reports.",
      };

      historyEvents.push({
        eventType: "ACTIVATED",
        previousStatus: state.status,
        newStatus: MEMBERSHIP_STATUS.ACTIVE,
        previousDiscountPct: 0,
        newDiscountPct: 20,
        cycleReportCount: MIN_QUALIFYING_REPORTS,
        lifetimeReportCount: nextLifetime,
        cycleStartDateMs: activated.startDateMs,
        cycleExpiryDateMs: activated.expiryDateMs,
        reason: activated.statusReason,
        idempotencyKey: `hist_activate_${state.userId}_c${nextCycle}`,
      });

      notifications.push({
        type: "MEMBERSHIP_ACTIVATED",
        title: "Welcome to Project Pro Loyalty Membership!",
        message: `Membership ${membershipId} is now ACTIVE for 365 days with a 20% discount on eligible report generation.`,
        idempotencyKey: `notif_activate_${state.userId}_c${nextCycle}`,
      });

      return { membership: activated, counted: true, duplicate: false, notifications, historyEvents };
    }

    const updated = {
      ...state,
      qualifyingReportCount: nextQualifying,
      lifetimeEligibleReportCount: nextLifetime,
    };
    if (nextQualifying === 3 || nextQualifying === 4) {
      notifications.push({
        type: "REPORT_MILESTONE",
        title: `${nextQualifying}/5 Qualifying Reports Completed`,
        message: `Only ${MIN_QUALIFYING_REPORTS - nextQualifying} more paid report(s) needed to unlock 20% Project Pro Loyalty Membership automatically.`,
        idempotencyKey: `notif_qual_${state.userId}_c${state.renewalCycleNumber}_${nextQualifying}`,
      });
    }
    return { membership: updated, counted: true, duplicate: false, notifications, historyEvents };
  }

  // Active membership year: count toward annual performance slab
  const prevAnnual = state.annualEligibleReportCount;
  const nextAnnual = prevAnnual + 1;
  const prevProjectedSlab = calculateNextYearDiscountSlab(prevAnnual);
  const nextProjectedSlab = calculateNextYearDiscountSlab(nextAnnual);

  const updated = {
    ...state,
    annualEligibleReportCount: nextAnnual,
    lifetimeEligibleReportCount: nextLifetime,
  };

  if (nextAnnual === 5) {
    notifications.push({
      type: "REPORT_MILESTONE",
      title: "Annual Renewal Qualified!",
      message: `You completed 5 eligible reports this year. Automatic 365-day renewal at 20%+ discount is secured.`,
      idempotencyKey: `notif_m5_${state.userId}_c${state.renewalCycleNumber}`,
    });
  } else if (nextAnnual === 20) {
    notifications.push({
      type: "MILESTONE_20_REPORTS",
      title: "20-Report Milestone Achieved!",
      message: `Outstanding performance! You completed 20 reports this year and unlocked the 23% next-year discount slab.`,
      idempotencyKey: `notif_m20_${state.userId}_c${state.renewalCycleNumber}`,
    });
  }

  if (nextProjectedSlab > prevProjectedSlab && prevProjectedSlab >= 20) {
    historyEvents.push({
      eventType: "SLAB_UPGRADED",
      previousStatus: MEMBERSHIP_STATUS.ACTIVE,
      newStatus: MEMBERSHIP_STATUS.ACTIVE,
      previousDiscountPct: prevProjectedSlab,
      newDiscountPct: nextProjectedSlab,
      cycleReportCount: nextAnnual,
      lifetimeReportCount: nextLifetime,
      cycleStartDateMs: state.startDateMs,
      cycleExpiryDateMs: state.expiryDateMs,
      reason: `Earned next-year discount slab upgrade from ${prevProjectedSlab}% to ${nextProjectedSlab}% at ${nextAnnual} annual reports.`,
      idempotencyKey: `hist_slab_${state.userId}_c${state.renewalCycleNumber}_${nextProjectedSlab}`,
    });
    notifications.push({
      type: "SLAB_UPGRADED",
      title: `Discount Slab Upgraded to ${nextProjectedSlab}%!`,
      message: `You reached ${nextAnnual} eligible reports this year. Your next membership year will renew at ${nextProjectedSlab}% off.`,
      idempotencyKey: `notif_slab_${state.userId}_c${state.renewalCycleNumber}_${nextProjectedSlab}`,
    });
  }

  return { membership: updated, counted: true, duplicate: false, notifications, historyEvents };
}

/**
 * Calculates authoritative checkout pricing with membership discount, tax rules, and coupon conflict protection.
 */
function calculateCheckoutPricingQuote({
  eligibleReportChargeInr,
  addOnChargeInr = 0,
  alreadyPaidCreditInr = 0,
  membership,
  settings,
  couponCode = "",
  nowMs = Date.now(),
}) {
  const safeSettings = {
    taxRatePct: 18,
    applyDiscountToTaxes: false,
    allowCouponStacking: false,
    incompatibleCoupons: ["WELCOME10", "FESTIVE15", "PROMO20", "FLAT200"],
    ...(settings || {}),
  };

  const baseEligible = Math.max(0, Number(eligibleReportChargeInr) || 0);
  const baseAddOns = Math.max(0, Number(addOnChargeInr) || 0);
  const credit = Math.max(0, Number(alreadyPaidCreditInr) || 0);
  const originalSubtotal = round2(Math.max(0, baseEligible + baseAddOns - credit));
  const netEligibleForDiscount = round2(Math.max(0, baseEligible - credit));

  const isMemberActive =
    membership &&
    membership.status === MEMBERSHIP_STATUS.ACTIVE &&
    membership.expiryDateMs > nowMs &&
    membership.currentDiscountPct > 0;

  const trimmedCoupon = String(couponCode || "").trim().toUpperCase();
  const isCouponIncompatible =
    trimmedCoupon.length > 0 &&
    (!safeSettings.allowCouponStacking ||
      (Array.isArray(safeSettings.incompatibleCoupons) &&
        safeSettings.incompatibleCoupons.map((c) => String(c).toUpperCase()).includes(trimmedCoupon)));

  let appliedDiscountPct = 0;
  let couponBlockedReason = "";

  if (isMemberActive) {
    appliedDiscountPct = Math.min(MAX_DISCOUNT_PCT, Math.max(0, membership.currentDiscountPct));
    if (trimmedCoupon.length > 0 && isCouponIncompatible) {
      couponBlockedReason = `Coupon "${trimmedCoupon}" cannot be combined with your ${appliedDiscountPct}% Loyalty Membership discount.`;
    }
  }

  const discountAmountInr = round2((netEligibleForDiscount * appliedDiscountPct) / 100);
  const discountedReportCharge = round2(Math.max(0, netEligibleForDiscount - discountAmountInr));
  const taxableBase = safeSettings.applyDiscountToTaxes
    ? round2(discountedReportCharge + baseAddOns)
    : round2(originalSubtotal);

  const taxRatePct = Math.max(0, Math.min(50, Number(safeSettings.taxRatePct) || 0));
  const taxAmountInr = round2((taxableBase * taxRatePct) / 100);
  const finalPayableInr = round2(Math.max(1, discountedReportCharge + baseAddOns + taxAmountInr));

  return {
    membershipId: isMemberActive ? membership.membershipId : (membership?.membershipId || ""),
    membershipStatus: membership?.status || MEMBERSHIP_STATUS.NOT_QUALIFIED,
    originalPriceInr: originalSubtotal,
    eligibleReportChargeInr: netEligibleForDiscount,
    addOnChargeInr: round2(baseAddOns),
    discountPct: appliedDiscountPct,
    discountAmountInr,
    taxRatePct,
    taxAmountInr,
    discountAppliedToTaxes: Boolean(safeSettings.applyDiscountToTaxes),
    couponCode: couponBlockedReason ? "" : trimmedCoupon,
    couponBlockedReason,
    finalPayableInr,
  };
}

/**
 * Applies admin suspension, revocation, or reinstatement while preserving all historical records.
 */
function applyAdminMembershipStatusChange(membership, targetStatus, reason, actorUid, actorEmail, supportContact, nowMs) {
  const validTargets = [MEMBERSHIP_STATUS.SUSPENDED, MEMBERSHIP_STATUS.REVOKED, MEMBERSHIP_STATUS.ACTIVE];
  if (!validTargets.includes(targetStatus)) {
    throw new Error(`Invalid target status: ${targetStatus}`);
  }
  const trimmedReason = String(reason || "").trim();
  if (trimmedReason.length < 5) {
    throw new Error("Admin status change reason must be at least 5 characters.");
  }

  const nextDiscountPct =
    targetStatus === MEMBERSHIP_STATUS.ACTIVE
      ? Math.max(20, membership.currentDiscountPct || 20)
      : 0;

  const updated = {
    ...membership,
    status: targetStatus,
    currentDiscountPct: nextDiscountPct,
    statusReason: trimmedReason,
    supportContact: supportContact || membership.supportContact || "support@projectpro.in",
  };

  const eventType =
    targetStatus === MEMBERSHIP_STATUS.SUSPENDED
      ? "SUSPENDED"
      : targetStatus === MEMBERSHIP_STATUS.REVOKED
      ? "REVOKED"
      : "REINSTATED";

  const notifType =
    targetStatus === MEMBERSHIP_STATUS.SUSPENDED
      ? "MEMBERSHIP_SUSPENDED"
      : targetStatus === MEMBERSHIP_STATUS.REVOKED
      ? "MEMBERSHIP_REVOKED"
      : "MEMBERSHIP_REINSTATED";

  return {
    membership: updated,
    historyEvent: {
      eventType,
      previousStatus: membership.status,
      newStatus: targetStatus,
      previousDiscountPct: membership.currentDiscountPct,
      newDiscountPct: nextDiscountPct,
      cycleReportCount: membership.annualEligibleReportCount,
      lifetimeReportCount: membership.lifetimeEligibleReportCount,
      cycleStartDateMs: membership.startDateMs,
      cycleExpiryDateMs: membership.expiryDateMs,
      reason: trimmedReason,
      actorUid,
      actorEmail,
      idempotencyKey: `hist_admin_${membership.userId}_${targetStatus}_${nowMs}`,
    },
    notification: {
      type: notifType,
      title:
        targetStatus === MEMBERSHIP_STATUS.REVOKED
          ? "Loyalty Membership Revoked"
          : targetStatus === MEMBERSHIP_STATUS.SUSPENDED
          ? "Loyalty Membership Suspended"
          : "Loyalty Membership Reinstated",
      message:
        targetStatus === MEMBERSHIP_STATUS.ACTIVE
          ? `Your Project Pro Loyalty Membership has been reinstated at ${nextDiscountPct}% discount.`
          : `Your membership is ${targetStatus}. Future membership discounts are paused. Reason: ${trimmedReason}. Support: ${updated.supportContact}`,
      idempotencyKey: `notif_admin_${membership.userId}_${targetStatus}_${nowMs}`,
    },
  };
}

/**
 * Validates referral registration to prevent self-referrals, duplicate accounts, and manipulation.
 */
function validateReferralRegistration({ referrerUid, referrerEmail, referredUid, referredEmail, existingReferredByUid, existingReferralBetweenPair }) {
  if (!referrerUid || !referredUid) {
    return { allowed: false, reason: "Invalid referral account details." };
  }
  if (referrerUid === referredUid) {
    return { allowed: false, reason: "Self-referrals are not permitted." };
  }
  if (
    referrerEmail &&
    referredEmail &&
    String(referrerEmail).trim().toLowerCase() === String(referredEmail).trim().toLowerCase()
  ) {
    return { allowed: false, reason: "Duplicate account / same-email referrals are not permitted." };
  }
  if (existingReferredByUid) {
    return { allowed: false, reason: "This account has already redeemed a referral code." };
  }
  if (existingReferralBetweenPair) {
    return { allowed: false, reason: "Circular or duplicate referral detected." };
  }
  return { allowed: true, reason: "" };
}

module.exports = {
  DAY_MS,
  MEMBERSHIP_VALIDITY_DAYS,
  MEMBERSHIP_VALIDITY_MS,
  MIN_QUALIFYING_REPORTS,
  MAX_DISCOUNT_PCT,
  MEMBERSHIP_STATUS,
  DISCOUNT_SLABS,
  calculateNextYearDiscountSlab,
  isTransactionEligibleForMembership,
  generateMembershipId,
  evaluateAnnualRenewal,
  processReportTransactionForMembership,
  calculateCheckoutPricingQuote,
  applyAdminMembershipStatusChange,
  validateReferralRegistration,
};
