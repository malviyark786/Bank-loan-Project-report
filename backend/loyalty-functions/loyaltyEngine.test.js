"use strict";

const { test } = require("node:test");
const assert = require("node:assert/strict");
const {
  DAY_MS,
  MEMBERSHIP_VALIDITY_MS,
  MEMBERSHIP_STATUS,
  calculateNextYearDiscountSlab,
  isTransactionEligibleForMembership,
  evaluateAnnualRenewal,
  processReportTransactionForMembership,
  calculateCheckoutPricingQuote,
  applyAdminMembershipStatusChange,
  validateReferralRegistration,
} = require("./loyaltyEngine");

function baseMembership(overrides = {}) {
  return {
    userId: "user_1",
    userEmail: "user1@example.com",
    membershipId: "",
    status: MEMBERSHIP_STATUS.NOT_QUALIFIED,
    currentDiscountPct: 0,
    startDateMs: 0,
    expiryDateMs: 0,
    annualEligibleReportCount: 0,
    qualifyingReportCount: 0,
    lifetimeEligibleReportCount: 0,
    renewalCycleNumber: 0,
    lastProcessedRenewalCycleId: "",
    statusReason: "",
    supportContact: "support@projectpro.in",
    ...overrides,
  };
}

function paidTx(id, overrides = {}) {
  return {
    transactionId: id,
    paymentStatus: "VERIFIED_PAID",
    gatewayMode: "LIVE",
    completedFlag: true,
    refundedFlag: false,
    cancelledFlag: false,
    testTransactionFlag: false,
    ...overrides,
  };
}

test("all annual discount slabs map accurately with 32% maximum cap", () => {
  assert.equal(calculateNextYearDiscountSlab(0), 0);
  assert.equal(calculateNextYearDiscountSlab(4), 0);
  assert.equal(calculateNextYearDiscountSlab(5), 20);
  assert.equal(calculateNextYearDiscountSlab(19), 20);
  assert.equal(calculateNextYearDiscountSlab(20), 23);
  assert.equal(calculateNextYearDiscountSlab(29), 23);
  assert.equal(calculateNextYearDiscountSlab(30), 26);
  assert.equal(calculateNextYearDiscountSlab(39), 26);
  assert.equal(calculateNextYearDiscountSlab(40), 29);
  assert.equal(calculateNextYearDiscountSlab(49), 29);
  assert.equal(calculateNextYearDiscountSlab(50), 32);
  assert.equal(calculateNextYearDiscountSlab(120), 32);
});

test("excludes refunded, cancelled, failed, incomplete, and test transactions", () => {
  assert.equal(isTransactionEligibleForMembership(paidTx("tx_ok")), true);
  assert.equal(isTransactionEligibleForMembership(paidTx("tx_ref", { refundedFlag: true })), false);
  assert.equal(isTransactionEligibleForMembership(paidTx("tx_can", { cancelledFlag: true })), false);
  assert.equal(isTransactionEligibleForMembership(paidTx("tx_fail", { paymentStatus: "FAILED" })), false);
  assert.equal(isTransactionEligibleForMembership(paidTx("tx_inc", { completedFlag: false })), false);
  assert.equal(isTransactionEligibleForMembership(paidTx("tx_test1", { testTransactionFlag: true })), false);
  assert.equal(isTransactionEligibleForMembership(paidTx("tx_test2", { gatewayMode: "TEST" })), false);
});

test("auto-activates on 5th paid report with 20% discount for 365 days and prevents duplicate counting", () => {
  const now = 1_700_000_000_000;
  let state = baseMembership();
  const seen = new Set();

  for (let i = 1; i <= 4; i++) {
    const res = processReportTransactionForMembership(state, paidTx(`tx_${i}`), now + i * 1000, seen);
    seen.add(`tx_${i}`);
    assert.equal(res.counted, true);
    state = res.membership;
    assert.equal(state.status, MEMBERSHIP_STATUS.NOT_QUALIFIED);
  }

  // Duplicate tx_4 must NOT activate membership
  const dup = processReportTransactionForMembership(state, paidTx("tx_4"), now + 4500, seen);
  assert.equal(dup.duplicate, true);
  assert.equal(dup.membership.status, MEMBERSHIP_STATUS.NOT_QUALIFIED);

  // 5th paid report activates membership
  const fifth = processReportTransactionForMembership(state, paidTx("tx_5"), now + 5000, seen);
  seen.add("tx_5");
  assert.equal(fifth.membership.status, MEMBERSHIP_STATUS.ACTIVE);
  assert.equal(fifth.membership.currentDiscountPct, 20);
  assert.equal(fifth.membership.expiryDateMs - fifth.membership.startDateMs, MEMBERSHIP_VALIDITY_MS);
  assert.ok(fifth.membership.membershipId.startsWith("PPLM-"));
  assert.equal(fifth.notifications.some((n) => n.type === "MEMBERSHIP_ACTIVATED"), true);
});

test("annual renewal upgrades slab idempotently and expires when under 5 reports", () => {
  const start = 1_700_000_000_000;
  const expiry = start + MEMBERSHIP_VALIDITY_MS;
  const active35 = baseMembership({
    membershipId: "PPLM-2026-ABC123",
    status: MEMBERSHIP_STATUS.ACTIVE,
    currentDiscountPct: 20,
    startDateMs: start,
    expiryDateMs: expiry,
    annualEligibleReportCount: 35,
    lifetimeEligibleReportCount: 40,
    renewalCycleNumber: 1,
  });

  const renewed = evaluateAnnualRenewal(active35, expiry + 1000);
  assert.equal(renewed.renewed, true);
  assert.equal(renewed.membership.currentDiscountPct, 26);
  assert.equal(renewed.membership.annualEligibleReportCount, 0);
  assert.equal(renewed.membership.renewalCycleNumber, 2);

  // Re-running on same cycle must be idempotent (no double renewal)
  const dupRenewal = evaluateAnnualRenewal(renewed.membership, expiry + 2000);
  assert.equal(dupRenewal.renewed, false);

  // Under 5 reports -> expires
  const lowActive = baseMembership({
    membershipId: "PPLM-2026-LOW123",
    status: MEMBERSHIP_STATUS.ACTIVE,
    currentDiscountPct: 20,
    startDateMs: start,
    expiryDateMs: expiry,
    annualEligibleReportCount: 3,
    lifetimeEligibleReportCount: 8,
    renewalCycleNumber: 1,
  });
  const expired = evaluateAnnualRenewal(lowActive, expiry + 1000);
  assert.equal(expired.expired, true);
  assert.equal(expired.membership.status, MEMBERSHIP_STATUS.EXPIRED);
  assert.equal(expired.membership.currentDiscountPct, 0);
  assert.equal(expired.membership.lifetimeEligibleReportCount, 8);
});

test("discount quote excludes taxes by default and blocks incompatible coupons", () => {
  const now = 1_700_000_000_000;
  const member = baseMembership({
    membershipId: "PPLM-2026-MEM001",
    status: MEMBERSHIP_STATUS.ACTIVE,
    currentDiscountPct: 20,
    startDateMs: now - DAY_MS,
    expiryDateMs: now + 300 * DAY_MS,
  });

  const quote = calculateCheckoutPricingQuote({
    eligibleReportChargeInr: 1000,
    addOnChargeInr: 200,
    membership: member,
    settings: { taxRatePct: 18, applyDiscountToTaxes: false, allowCouponStacking: false },
    couponCode: "WELCOME10",
    nowMs: now,
  });

  assert.equal(quote.discountPct, 20);
  assert.equal(quote.discountAmountInr, 200);
  assert.equal(quote.taxAmountInr, 216); // 18% of 1200 (not discounted)
  assert.equal(quote.finalPayableInr, 1216); // 800 + 200 + 216
  assert.ok(quote.couponBlockedReason.includes("cannot be combined"));
});

test("revocation immediately stops future discounts and preserves records", () => {
  const now = 1_700_000_000_000;
  const member = baseMembership({
    membershipId: "PPLM-2026-REV001",
    status: MEMBERSHIP_STATUS.ACTIVE,
    currentDiscountPct: 29,
    startDateMs: now - 10 * DAY_MS,
    expiryDateMs: now + 355 * DAY_MS,
    lifetimeEligibleReportCount: 45,
  });

  const revoked = applyAdminMembershipStatusChange(
    member,
    MEMBERSHIP_STATUS.REVOKED,
    "Violation of published referral terms",
    "admin_1",
    "funinlife786@gmail.com",
    "support@projectpro.in",
    now
  );

  assert.equal(revoked.membership.status, MEMBERSHIP_STATUS.REVOKED);
  assert.equal(revoked.membership.currentDiscountPct, 0);
  assert.equal(revoked.membership.lifetimeEligibleReportCount, 45);
  assert.equal(revoked.notification.type, "MEMBERSHIP_REVOKED");

  const quoteAfter = calculateCheckoutPricingQuote({
    eligibleReportChargeInr: 1000,
    membership: revoked.membership,
    settings: { taxRatePct: 18, applyDiscountToTaxes: false },
    nowMs: now,
  });
  assert.equal(quoteAfter.discountPct, 0);
  assert.equal(quoteAfter.discountAmountInr, 0);
});

test("referral validation prevents self-referral and duplicate accounts", () => {
  assert.equal(
    validateReferralRegistration({
      referrerUid: "u1",
      referrerEmail: "a@test.com",
      referredUid: "u1",
      referredEmail: "a@test.com",
    }).allowed,
    false
  );
  assert.equal(
    validateReferralRegistration({
      referrerUid: "u1",
      referrerEmail: "a@test.com",
      referredUid: "u2",
      referredEmail: "A@TEST.COM",
    }).allowed,
    false
  );
  assert.equal(
    validateReferralRegistration({
      referrerUid: "u1",
      referrerEmail: "a@test.com",
      referredUid: "u2",
      referredEmail: "b@test.com",
      existingReferredByUid: "u0",
    }).allowed,
    false
  );
  assert.equal(
    validateReferralRegistration({
      referrerUid: "u1",
      referrerEmail: "a@test.com",
      referredUid: "u2",
      referredEmail: "b@test.com",
    }).allowed,
    true
  );
});
