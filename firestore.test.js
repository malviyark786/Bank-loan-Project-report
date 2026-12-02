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
