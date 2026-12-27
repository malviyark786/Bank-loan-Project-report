const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require("@firebase/rules-unit-testing");

const PROJECT_ID = "gen-lang-client-0240296578";

let testEnv;

function serverTs(_db) {
  return new Date(Date.now() - 1000);
}

function validPricingPayload(db) {
  return {
    basicReportPriceInr: 299,
    reportWithCmaPriceInr: 599,
    reportWithCmaExcelPriceInr: 999,
    addOnServicesJson: "[]",
    gatewayProvider: "RAZORPAY",
    gatewayMode: "TEST",
    gatewayPublicKeyId: "rzp_test_demo1234",
    verificationApiBaseUrl: "",
    currency: "INR",
    updatedByEmail: "funinlife786@gmail.com",
    updatedAt: serverTs(db),
  };
}

function validReportPayload(db, uid, overrides = {}) {
  return {
    userId: uid,
    userEmail: `${uid}@example.com`,
    businessName: "Sharma Precision Works",
    proprietorName: "Ramesh Sharma",
    industryId: "manufacturing",
    industryName: "Manufacturing",
    loanAmount: 1000000,
    loanType: "TERM_LOAN",
    inputJson: "{\"applicantBusinessName\":\"Sharma Precision Works\"}",
    status: "DRAFT",
    unlockedTier: "NONE",
    unlockedAddOnIds: [],
    lockedBusinessKey: "",
    lockedLoanAmount: 0,
    paidOrderId: "",
    paymentTransactionId: "",
    paidPriceInr: 0,
    downloadCount: 0,
    downloadStatus: "LOCKED",
    createdAt: serverTs(db),
    updatedAt: serverTs(db),
    ...overrides,
  };
}

function validOrderPayload(db, orderId, uid, reportId, overrides = {}) {
  return {
    orderId,
    userId: uid,
    userEmail: `${uid}@example.com`,
    reportId,
    businessName: "Sharma Precision Works",
    industryName: "Manufacturing",
    loanAmount: 1000000,
    reportPackage: "WITH_CMA_EXCEL",
    reportTypeLabel: "Project Report + CMA + Excel",
    addOnIds: [],
    addOnSummary: "",
    priceInr: 999,
    gatewayProvider: "RAZORPAY",
    gatewayMode: "TEST",
    gatewayOrderId: `order_test_${orderId}`,
    paymentTransactionId: "",
    paymentMethod: "PENDING",
    paymentStatus: "PENDING",
    verificationSource: "PENDING",
    failureReason: "",
    downloadStatus: "NOT_DOWNLOADED",
    purchaseDateMs: Date.now(),
    lastAuditId: "",
    createdAt: serverTs(db),
    updatedAt: serverTs(db),
    ...overrides,
  };
}

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      host: "127.0.0.1",
      port: 8085,
      rules: fs.readFileSync("firestore.rules", "utf8"),
    },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

test("unauthenticated users cannot read or write pricing, reports, or orders", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.doc("config/pricing").get());
  await assertFails(unauthDb.doc("reports/r1").set(validReportPayload(unauthDb, "anon")));
  await assertFails(unauthDb.collection("payment_orders").get());
});

test("only admin can update config/pricing; normal users can read", async () => {
  const adminDb = testEnv
    .authenticatedContext("admin1", {
      email: "funinlife786@gmail.com",
      email_verified: true,
    })
    .firestore();
  const userDb = testEnv
    .authenticatedContext("user1", { email: "user1@example.com", email_verified: true })
    .firestore();

  await assertFails(userDb.doc("config/pricing").set(validPricingPayload(userDb)));
  await assertSucceeds(adminDb.doc("config/pricing").set(validPricingPayload(adminDb)));
  await assertSucceeds(userDb.doc("config/pricing").get());
});

test("user cannot create report directly as PAID or unlock without verified order", async () => {
  const userDb = testEnv
    .authenticatedContext("user1", { email: "user1@example.com", email_verified: true })
    .firestore();

  // Direct PAID creation must fail
  await assertFails(
    userDb.doc("reports/rep_cheat").set(
      validReportPayload(userDb, "user1", {
        status: "PAID",
        unlockedTier: "BASIC",
        paidOrderId: "fake_order",
        downloadStatus: "READY",
      })
    )
  );

  // Normal DRAFT creation succeeds
  await assertSucceeds(userDb.doc("reports/rep_1").set(validReportPayload(userDb, "user1")));

  // Trying to unlock report without a verified order fails
  await assertFails(
    userDb.doc("reports/rep_1").update({
      status: "PAID",
      unlockedTier: "BASIC",
      paidOrderId: "nonexistent_order",
      downloadStatus: "READY",
      updatedAt: serverTs(userDb),
    })
  );
});

test("complete pay-per-report lifecycle: create pending order, verify payment, unlock report, and isolate users", async () => {
  const user1Db = testEnv
    .authenticatedContext("user1", { email: "user1@example.com", email_verified: true })
    .firestore();
  const user2Db = testEnv
    .authenticatedContext("user2", { email: "user2@example.com", email_verified: true })
    .firestore();

  // 1. User 1 creates draft report
  await assertSucceeds(user1Db.doc("reports/rep_1").set(validReportPayload(user1Db, "user1")));

  // 2. User 2 cannot read or query User 1's report
  await assertFails(user2Db.doc("reports/rep_1").get());
  await assertFails(user2Db.collection("reports").where("userId", "==", "user1").get());
  await assertSucceeds(user2Db.collection("reports").where("userId", "==", "user2").get());

  // 3. User 1 cannot create order directly as VERIFIED_PAID
  await assertFails(
    user1Db.doc("payment_orders/ord_cheat").set(
      validOrderPayload(user1Db, "ord_cheat", "user1", "rep_1", {
        paymentStatus: "VERIFIED_PAID",
        paymentTransactionId: "pay_cheat",
        verificationSource: "TEST_SANDBOX_VERIFIER",
      })
    )
  );

  // 4. User 1 creates PENDING order
  await assertSucceeds(
    user1Db.doc("payment_orders/ord_1").set(validOrderPayload(user1Db, "ord_1", "user1", "rep_1"))
  );

  // 5. After verification, atomic batch marks order VERIFIED_PAID and unlocks report
  const batch = user1Db.batch();
  batch.update(user1Db.doc("payment_orders/ord_1"), {
    paymentStatus: "VERIFIED_PAID",
    paymentTransactionId: "pay_test_998877",
    paymentMethod: "UPI",
    verificationSource: "TEST_SANDBOX_VERIFIER",
    updatedAt: serverTs(user1Db),
  });
  batch.update(user1Db.doc("reports/rep_1"), {
    status: "PAID",
    unlockedTier: "WITH_CMA_EXCEL",
    lockedBusinessKey: "sharma precision works|manufacturing",
    lockedLoanAmount: 1000000,
    paidOrderId: "ord_1",
    paymentTransactionId: "pay_test_998877",
    paidPriceInr: 999,
    downloadStatus: "READY",
    updatedAt: serverTs(user1Db),
  });
  await assertSucceeds(batch.commit());

  // 6. User 1 can edit same paid report and increment download count without paying again
  await assertSucceeds(
    user1Db.doc("reports/rep_1").update({
      downloadCount: 1,
      downloadStatus: "DOWNLOADED",
      updatedAt: serverTs(user1Db),
    })
  );

  // 7. User 1 cannot delete a PAID report
  await assertFails(user1Db.doc("reports/rep_1").delete());
});

test("admin cannot modify payment_orders without atomic immutable payment_audit_logs entry", async () => {
  const user1Db = testEnv
    .authenticatedContext("user1", { email: "user1@example.com", email_verified: true })
    .firestore();
  const adminDb = testEnv
    .authenticatedContext("admin1", {
      email: "funinlife786@gmail.com",
      email_verified: true,
    })
    .firestore();

  await assertSucceeds(user1Db.doc("reports/rep_1").set(validReportPayload(user1Db, "user1")));
  await assertSucceeds(
    user1Db.doc("payment_orders/ord_1").set(validOrderPayload(user1Db, "ord_1", "user1", "rep_1"))
  );
  await assertSucceeds(
    user1Db.doc("payment_orders/ord_1").update({
      paymentStatus: "VERIFIED_PAID",
      paymentTransactionId: "pay_test_111",
      paymentMethod: "CARD",
      verificationSource: "TEST_SANDBOX_VERIFIER",
      updatedAt: serverTs(user1Db),
    })
  );

  // Admin attempting to refund WITHOUT an audit log entry MUST FAIL
  await assertFails(
    adminDb.doc("payment_orders/ord_1").update({
      paymentStatus: "REFUNDED",
      updatedAt: serverTs(adminDb),
    })
  );

  // Admin writing atomic batch with immutable audit log SUCCEEDS
  const auditBatch = adminDb.batch();
  auditBatch.set(adminDb.doc("payment_audit_logs/aud_1"), {
    auditId: "aud_1",
    adminUid: "admin1",
    adminEmail: "funinlife786@gmail.com",
    targetOrderId: "ord_1",
    targetReportId: "rep_1",
    action: "MARK_REFUNDED",
    previousStatus: "VERIFIED_PAID",
    newStatus: "REFUNDED",
    reason: "Customer requested duplicate charge refund via UPI",
    createdAt: serverTs(adminDb),
  });
  auditBatch.update(adminDb.doc("payment_orders/ord_1"), {
    paymentStatus: "REFUNDED",
    lastAuditId: "aud_1",
    updatedAt: serverTs(adminDb),
  });
  await assertSucceeds(auditBatch.commit());

  // Audit log cannot be edited or deleted even by admin
  await assertFails(adminDb.doc("payment_audit_logs/aud_1").update({ reason: "Tampered" }));
  await assertFails(adminDb.doc("payment_audit_logs/aud_1").delete());
});

// ===============================================================
// Project Pro Loyalty Membership Security Rule Tests
// ===============================================================

function validMembershipPayload(db, uid, overrides = {}) {
  return {
    userId: uid,
    userEmail: `${uid}@example.com`,
    membershipId: "PPLM-2026-ABC123",
    status: "ACTIVE",
    currentDiscountPct: 20,
    startDateMs: Date.now() - 10000,
    expiryDateMs: Date.now() + 365 * 86400 * 1000,
    annualEligibleReportCount: 5,
    qualifyingReportCount: 0,
    lifetimeEligibleReportCount: 10,
    renewalCycleNumber: 1,
    lastProcessedRenewalCycleId: "",
    statusReason: "Automatically activated after 5 paid reports.",
    supportContact: "support@projectpro.in",
    createdAt: serverTs(db),
    updatedAt: serverTs(db),
    ...overrides,
  };
}

test("loyalty memberships: users cannot self-grant or tamper membership discounts; owner can read; admin can manage", async () => {
  const user1Db = testEnv
    .authenticatedContext("user1", { email: "user1@example.com", email_verified: true })
    .firestore();
  const user2Db = testEnv
    .authenticatedContext("user2", { email: "user2@example.com", email_verified: true })
    .firestore();
  const adminDb = testEnv
    .authenticatedContext("admin1", { email: "funinlife786@gmail.com", email_verified: true })
    .firestore();

  // Regular user cannot create or modify their own membership document (zero-trust backend rule)
  await assertFails(user1Db.doc("memberships/user1").set(validMembershipPayload(user1Db, "user1")));

  // Admin / backend can create and update membership
  await assertSucceeds(adminDb.doc("memberships/user1").set(validMembershipPayload(adminDb, "user1")));

  // Owner can read own membership; other user cannot
  await assertSucceeds(user1Db.doc("memberships/user1").get());
  await assertFails(user2Db.doc("memberships/user1").get());
  await assertFails(user1Db.collection("memberships").get());

  // Regular user cannot escalate discount to 32%
  await assertFails(
    user1Db.doc("memberships/user1").update({
      currentDiscountPct: 32,
      updatedAt: serverTs(user1Db),
    })
  );

  // Nobody can delete historical membership records
  await assertFails(adminDb.doc("memberships/user1").delete());
});

test("loyalty referrals, history, and notifications enforce anti-abuse and immutability", async () => {
  const user1Db = testEnv
    .authenticatedContext("user1", { email: "user1@example.com", email_verified: true })
    .firestore();
  const user2Db = testEnv
    .authenticatedContext("user2", { email: "user2@example.com", email_verified: true })
    .firestore();
  const adminDb = testEnv
    .authenticatedContext("admin1", { email: "funinlife786@gmail.com", email_verified: true })
    .firestore();

  // User creates own user account with 0 referral reward balance
  await assertSucceeds(
    user1Db.doc("users/user1").set({
      userId: "user1",
      email: "user1@example.com",
      displayName: "User One",
      referralCode: "PPUSER01",
      referredByCode: "",
      referredByUid: "",
      referralRewardBalanceInr: 0,
      createdAt: serverTs(user1Db),
      updatedAt: serverTs(user1Db),
    })
  );

  // User cannot inflate their own referralRewardBalanceInr
  await assertFails(
    user1Db.doc("users/user1").update({
      referralRewardBalanceInr: 5000,
      updatedAt: serverTs(user1Db),
    })
  );

  // User can create their own referral code once, and another user can validate it via get()
  await assertSucceeds(
    user1Db.doc("referral_codes/PPUSER01").set({
      code: "PPUSER01",
      userId: "user1",
      userEmail: "user1@example.com",
      activeFlag: true,
      createdAt: serverTs(user1Db),
    })
  );
  await assertSucceeds(user2Db.doc("referral_codes/PPUSER01").get());
  await assertFails(user2Db.collection("referral_codes").get());

  // Self-referral in referral_transactions is blocked even for admin writes
  await assertFails(
    adminDb.doc("referral_transactions/REF_SELF").set({
      refTxnId: "REF_SELF",
      referralCode: "PPUSER01",
      referrerUid: "user1",
      referrerEmail: "user1@example.com",
      referredUid: "user1",
      referredEmail: "user1@example.com",
      triggerTransactionId: "",
      status: "REGISTERED",
      rewardAmountInr: 0,
      countedTowardReportMilestones: false,
      createdAt: serverTs(adminDb),
      updatedAt: serverTs(adminDb),
    })
  );

  // Valid separate referral transaction succeeds (must have countedTowardReportMilestones == false)
  await assertSucceeds(
    adminDb.doc("referral_transactions/REF_U2").set({
      refTxnId: "REF_U2",
      referralCode: "PPUSER01",
      referrerUid: "user1",
      referrerEmail: "user1@example.com",
      referredUid: "user2",
      referredEmail: "user2@example.com",
      triggerTransactionId: "tx_live_1",
      status: "PAID_REWARDED",
      rewardAmountInr: 150,
      countedTowardReportMilestones: false,
      createdAt: serverTs(adminDb),
      updatedAt: serverTs(adminDb),
    })
  );
  await assertSucceeds(
    user1Db.collection("referral_transactions").where("referrerUid", "==", "user1").get()
  );

  // Notifications: admin creates, owner can mark readFlag=true, owner cannot tamper title
  await assertSucceeds(
    adminDb.doc("membership_notifications/notif_1").set({
      notifId: "notif_1",
      userId: "user1",
      type: "MEMBERSHIP_ACTIVATED",
      title: "Welcome!",
      message: "Membership activated at 20% off.",
      readFlag: false,
      idempotencyKey: "notif_activate_user1_c1",
      readAtMs: 0,
      createdAt: serverTs(adminDb),
    })
  );
  await assertSucceeds(
    user1Db.doc("membership_notifications/notif_1").update({
      readFlag: true,
      readAtMs: Date.now(),
    })
  );
  await assertFails(
    user1Db.doc("membership_notifications/notif_1").update({
      title: "Tampered Title",
    })
  );
  await assertFails(user2Db.doc("membership_notifications/notif_1").get());
});

test("report_jobs enforces per-user isolation and calculation_cache blocks all customer access and PII fields", async () => {
  const user1Db = testEnv
    .authenticatedContext("user1", { email: "user1@example.com", email_verified: true })
    .firestore();
  const user2Db = testEnv
    .authenticatedContext("user2", { email: "user2@example.com", email_verified: true })
    .firestore();
  const adminDb = testEnv
    .authenticatedContext("admin1", { email: "funinlife786@gmail.com", email_verified: true })
    .firestore();

  const validJob = (db, uid, jobId) => ({
    jobId,
    userId: uid,
    userEmail: `${uid}@example.com`,
    reportId: "REP_101",
    reportFormat: "PROJECT_REPORT_PDF",
    businessName: "User One Metals",
    idempotencyKey: `idem_${uid}_101`,
    status: "QUEUED",
    progressPct: 10,
    stageLabel: "Queued for processing",
    estimatedSecondsRemaining: 4,
    retryCount: 0,
    errorMessage: "",
    createdAtMs: Date.now() - 1000,
    completedAtMs: 0,
    createdAt: serverTs(db),
    updatedAt: serverTs(db),
  });

  // Owner can create and update their own report job
  await assertSucceeds(user1Db.doc("report_jobs/JOB_1").set(validJob(user1Db, "user1", "JOB_1")));
  await assertSucceeds(
    user1Db.doc("report_jobs/JOB_1").update({
      status: "COMPLETED",
      progressPct: 100,
      stageLabel: "Report ready for download",
      completedAtMs: Date.now(),
      updatedAt: serverTs(user1Db),
    })
  );

  // Another user cannot read, modify, or spoof a job for user1
  await assertFails(user2Db.doc("report_jobs/JOB_1").get());
  await assertFails(user2Db.doc("report_jobs/JOB_2").set(validJob(user2Db, "user1", "JOB_2")));
  await assertFails(user1Db.doc("report_jobs/JOB_1").delete());

  // Customers have ZERO read/write access to calculation_cache and calculation_cache_stats
  await assertFails(
    user1Db.doc("calculation_cache/calc_v2_abc").set({
      cacheKey: "calc_v2_abc",
      engineVersion: "2026.05.v2",
      configVersion: "cfg-v1",
      calculationOutputJson: "{\"totalProjectCost\":1250000}",
      hitCount: 0,
      expiresAtMs: Date.now() + 86400000,
      updatedAt: serverTs(user1Db),
    })
  );

  // Admin write with PII field is rejected by rules
  await assertFails(
    adminDb.doc("calculation_cache/calc_v2_pii").set({
      cacheKey: "calc_v2_pii",
      engineVersion: "2026.05.v2",
      configVersion: "cfg-v1",
      calculationOutputJson: "{}",
      applicantBusinessName: "Leaked Business Name",
      hitCount: 0,
      expiresAtMs: Date.now() + 86400000,
      updatedAt: serverTs(adminDb),
    })
  );

  // Valid sanitized admin cache write succeeds; customer still cannot read it
  await assertSucceeds(
    adminDb.doc("calculation_cache/calc_v2_abc").set({
      cacheKey: "calc_v2_abc",
      engineVersion: "2026.05.v2",
      configVersion: "cfg-v1",
      calculationOutputJson: "{\"totalProjectCost\":1250000}",
      hitCount: 1,
      expiresAtMs: Date.now() + 86400000,
      updatedAt: serverTs(adminDb),
    })
  );
  await assertFails(user1Db.doc("calculation_cache/calc_v2_abc").get());

  // Admin-only cache stats
  await assertSucceeds(
    adminDb.doc("calculation_cache_stats/global").set({
      hits: 15,
      misses: 3,
      coalescedHits: 4,
      activeEntries: 3,
      engineVersion: "2026.05.v2",
      configVersion: "cfg-v1",
      updatedAt: serverTs(adminDb),
    })
  );
  await assertFails(user1Db.doc("calculation_cache_stats/global").get());
  await assertSucceeds(adminDb.doc("calculation_cache/calc_v2_abc").delete());
});


