"use strict";

const express = require("express");
const admin = require("firebase-admin");
const {
  MEMBERSHIP_STATUS,
  evaluateAnnualRenewal,
  processReportTransactionForMembership,
  calculateCheckoutPricingQuote,
  applyAdminMembershipStatusChange,
  validateReferralRegistration,
} = require("./loyaltyEngine");
const {
  CALCULATION_ENGINE_VERSION,
  DEFAULT_CONFIG_VERSION,
  DEFAULT_CACHE_TTL_MS,
  JOB_STATUS,
  buildCalculationCacheKey,
  computeAuthoritativeFinancialOutput,
  CalculationCacheStore,
  buildCustomerSpecificReportEnvelope,
} = require("./calculationCacheEngine");

if (!admin.apps.length) {
  admin.initializeApp();
}

const DATABASE_ID =
  process.env.FIRESTORE_DATABASE_ID ||
  "ai-studio-android-loanrepo-d2f34ee2-23fa-43d8-b56d-9afad11a3b9c";
const db = admin.firestore();
if (typeof db.settings === "function" && DATABASE_ID) {
  try {
    db.settings({ databaseId: DATABASE_ID });
  } catch (_) {
    // Already configured
  }
}

const BOOTSTRAP_ADMIN_EMAIL = "funinlife786@gmail.com";

const app = express();
app.use(express.json({ limit: "256kb" }));

async function requireAuth(req, res, next) {
  try {
    const authHeader = req.headers.authorization || "";
    const token = authHeader.startsWith("Bearer ") ? authHeader.slice(7).trim() : "";
    if (!token) {
      return res.status(401).json({ error: "Missing Authorization Bearer token." });
    }
    const decoded = await admin.auth().verifyIdToken(token);
    req.user = decoded;
    return next();
  } catch (err) {
    return res.status(401).json({ error: "Invalid or expired Firebase ID token." });
  }
}

async function isAdminUser(decodedUser) {
  if (!decodedUser) return false;
  if (
    String(decodedUser.email || "").toLowerCase() === BOOTSTRAP_ADMIN_EMAIL &&
    decodedUser.email_verified === true
  ) {
    return true;
  }
  const adminSnap = await db.collection("admins").doc(decodedUser.uid).get();
  return adminSnap.exists;
}

function defaultMembershipDoc(uid, email) {
  return {
    userId: uid,
    userEmail: email || "",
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
  };
}

/**
 * POST /api/loyalty/quote
 * Calculates authoritative discount, tax, and final payable amount before payment.
 */
app.post("/api/loyalty/quote", requireAuth, async (req, res) => {
  try {
    const uid = req.user.uid;
    const {
      eligibleReportChargeInr,
      addOnChargeInr = 0,
      alreadyPaidCreditInr = 0,
      couponCode = "",
    } = req.body || {};

    const [memberSnap, settingsSnap] = await Promise.all([
      db.collection("memberships").doc(uid).get(),
      db.collection("membership_settings").doc("default").get(),
    ]);

    let membership = memberSnap.exists
      ? memberSnap.data()
      : defaultMembershipDoc(uid, req.user.email);

    // Evaluate expiry/renewal lazily so expired members never receive stale discounts
    const nowMs = Date.now();
    const renewal = evaluateAnnualRenewal(membership, nowMs);
    if (renewal.renewed || renewal.expired) {
      membership = renewal.membership;
      const batch = db.batch();
      batch.set(
        db.collection("memberships").doc(uid),
        { ...membership, updatedAt: admin.firestore.FieldValue.serverTimestamp() },
        { merge: true }
      );
      renewal.historyEvents.forEach((evt) => {
        const ref = db.collection("membership_history").doc(evt.idempotencyKey);
        batch.set(ref, {
          historyId: evt.idempotencyKey,
          userId: uid,
          membershipId: membership.membershipId,
          actorUid: "SYSTEM",
          actorEmail: "system@projectpro.in",
          ...evt,
          createdAt: admin.firestore.FieldValue.serverTimestamp(),
        });
      });
      renewal.notifications.forEach((n) => {
        const ref = db.collection("membership_notifications").doc(n.idempotencyKey);
        batch.set(ref, {
          notifId: n.idempotencyKey,
          userId: uid,
          ...n,
          readFlag: false,
          readAtMs: 0,
          createdAt: admin.firestore.FieldValue.serverTimestamp(),
        });
      });
      await batch.commit();
    }

    const quote = calculateCheckoutPricingQuote({
      eligibleReportChargeInr,
      addOnChargeInr,
      alreadyPaidCreditInr,
      membership,
      settings: settingsSnap.exists ? settingsSnap.data() : {},
      couponCode,
      nowMs,
    });

    return res.json(quote);
  } catch (err) {
    return res.status(500).json({ error: err.message || "Failed to calculate loyalty quote." });
  }
});

/**
 * POST /api/loyalty/record-payment
 * Idempotently records a verified paid report transaction, updates annual counts/slabs,
 * and triggers separate referral reward credit if applicable.
 */
app.post("/api/loyalty/record-payment", requireAuth, async (req, res) => {
  try {
    const uid = req.user.uid;
    const payload = req.body || {};
    const transactionId = String(payload.transactionId || "").trim();
    if (!transactionId) {
      return res.status(400).json({ error: "transactionId is required." });
    }

    const nowMs = Date.now();
    const txRef = db.collection("report_transactions").doc(transactionId);
    const memberRef = db.collection("memberships").doc(uid);

    const outcome = await db.runTransaction(async (trx) => {
      const existingTx = await trx.get(txRef);
      if (existingTx.exists) {
        return { duplicate: true, counted: false };
      }

      const memberSnap = await trx.get(memberRef);
      const currentMembership = memberSnap.exists
        ? memberSnap.data()
        : defaultMembershipDoc(uid, req.user.email);

      const result = processReportTransactionForMembership(
        currentMembership,
        payload,
        nowMs,
        new Set()
      );

      trx.set(txRef, {
        ...payload,
        transactionId,
        userId: uid,
        userEmail: req.user.email || payload.userEmail || "",
        countedForMembership: result.counted,
        membershipCycleNumber: result.membership.renewalCycleNumber,
        createdAt: admin.firestore.FieldValue.serverTimestamp(),
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
      });

      trx.set(
        memberRef,
        {
          ...result.membership,
          userId: uid,
          userEmail: req.user.email || result.membership.userEmail || "",
          createdAt: memberSnap.exists
            ? memberSnap.data().createdAt
            : admin.firestore.FieldValue.serverTimestamp(),
          updatedAt: admin.firestore.FieldValue.serverTimestamp(),
        },
        { merge: true }
      );

      result.historyEvents.forEach((evt) => {
        const ref = db.collection("membership_history").doc(evt.idempotencyKey);
        trx.set(ref, {
          historyId: evt.idempotencyKey,
          userId: uid,
          membershipId: result.membership.membershipId,
          actorUid: "SYSTEM",
          actorEmail: "system@projectpro.in",
          ...evt,
          createdAt: admin.firestore.FieldValue.serverTimestamp(),
        });
      });

      result.notifications.forEach((n) => {
        const ref = db.collection("membership_notifications").doc(n.idempotencyKey);
        trx.set(ref, {
          notifId: n.idempotencyKey,
          userId: uid,
          ...n,
          readFlag: false,
          readAtMs: 0,
          createdAt: admin.firestore.FieldValue.serverTimestamp(),
        });
      });

      return { duplicate: false, counted: result.counted, membership: result.membership };
    });

    return res.json(outcome);
  } catch (err) {
    return res.status(500).json({ error: err.message || "Failed to record loyalty payment." });
  }
});

/**
 * POST /api/loyalty/referral/register
 * Registers a referral code redemption with strict self-referral & duplicate prevention.
 */
app.post("/api/loyalty/referral/register", requireAuth, async (req, res) => {
  try {
    const referredUid = req.user.uid;
    const referredEmail = req.user.email || "";
    const code = String(req.body?.referralCode || "").trim().toUpperCase();
    if (!code) {
      return res.status(400).json({ error: "Referral code is required." });
    }

    const codeSnap = await db.collection("referral_codes").doc(code).get();
    if (!codeSnap.exists || codeSnap.data().activeFlag !== true) {
      return res.status(404).json({ error: "Referral code not found or inactive." });
    }

    const { userId: referrerUid, userEmail: referrerEmail } = codeSnap.data();
    const userRef = db.collection("users").doc(referredUid);
    const userSnap = await userRef.get();
    const existingReferredByUid = userSnap.exists ? userSnap.data().referredByUid : "";

    const reverseSnap = await db
      .collection("referral_transactions")
      .where("referrerUid", "==", referredUid)
      .where("referredUid", "==", referrerUid)
      .limit(1)
      .get();

    const validation = validateReferralRegistration({
      referrerUid,
      referrerEmail,
      referredUid,
      referredEmail,
      existingReferredByUid,
      existingReferralBetweenPair: !reverseSnap.empty,
    });

    if (!validation.allowed) {
      return res.status(400).json({ error: validation.reason });
    }

    const refTxnId = `REF_${referredUid}`;
    const batch = db.batch();
    batch.set(
      userRef,
      {
        referredByCode: code,
        referredByUid: referrerUid,
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
    batch.set(db.collection("referral_transactions").doc(refTxnId), {
      refTxnId,
      referralCode: code,
      referrerUid,
      referrerEmail: referrerEmail || "",
      referredUid,
      referredEmail,
      triggerTransactionId: "",
      status: "REGISTERED",
      rewardAmountInr: 0,
      countedTowardReportMilestones: false,
      createdAt: admin.firestore.FieldValue.serverTimestamp(),
      updatedAt: admin.firestore.FieldValue.serverTimestamp(),
    });
    await batch.commit();

    return res.json({ success: true, refTxnId });
  } catch (err) {
    return res.status(500).json({ error: err.message || "Failed to register referral." });
  }
});

/**
 * POST /api/loyalty/admin/status
 * Admin-only endpoint to suspend, revoke, or reinstate a membership without deleting historical records.
 */
app.post("/api/loyalty/admin/status", requireAuth, async (req, res) => {
  try {
    if (!(await isAdminUser(req.user))) {
      return res.status(403).json({ error: "Admin privileges required." });
    }
    const { targetUid, targetStatus, reason } = req.body || {};
    if (!targetUid || !targetStatus) {
      return res.status(400).json({ error: "targetUid and targetStatus are required." });
    }

    const [memberSnap, settingsSnap] = await Promise.all([
      db.collection("memberships").doc(targetUid).get(),
      db.collection("membership_settings").doc("default").get(),
    ]);
    if (!memberSnap.exists) {
      return res.status(404).json({ error: "Membership record not found." });
    }

    const supportContact = settingsSnap.exists
      ? settingsSnap.data().supportEmail || "support@projectpro.in"
      : "support@projectpro.in";

    const nowMs = Date.now();
    const change = applyAdminMembershipStatusChange(
      memberSnap.data(),
      targetStatus,
      reason,
      req.user.uid,
      req.user.email || "",
      supportContact,
      nowMs
    );

    const batch = db.batch();
    batch.set(
      db.collection("memberships").doc(targetUid),
      { ...change.membership, updatedAt: admin.firestore.FieldValue.serverTimestamp() },
      { merge: true }
    );
    batch.set(
      db.collection("membership_history").doc(change.historyEvent.idempotencyKey),
      {
        historyId: change.historyEvent.idempotencyKey,
        userId: targetUid,
        membershipId: change.membership.membershipId,
        ...change.historyEvent,
        createdAt: admin.firestore.FieldValue.serverTimestamp(),
      }
    );
    batch.set(
      db.collection("membership_notifications").doc(change.notification.idempotencyKey),
      {
        notifId: change.notification.idempotencyKey,
        userId: targetUid,
        ...change.notification,
        readFlag: false,
        readAtMs: 0,
        createdAt: admin.firestore.FieldValue.serverTimestamp(),
      }
    );
    await batch.commit();

    return res.json({ success: true, membership: change.membership });
  } catch (err) {
    return res.status(400).json({ error: err.message || "Failed to update membership status." });
  }
});

// ============================================================================
// High-Performance Async Report Generation & Reusable Calculation Cache API
// ============================================================================
const calculationCache = new CalculationCacheStore({
  engineVersion: process.env.CALCULATION_ENGINE_VERSION || CALCULATION_ENGINE_VERSION,
  configVersion: process.env.CALCULATION_CONFIG_VERSION || DEFAULT_CONFIG_VERSION,
  ttlMs: DEFAULT_CACHE_TTL_MS,
});

function sanitizeJobForCustomer(jobDoc) {
  if (!jobDoc) return null;
  // Never expose internal cache keys, server memory metrics, or technical diagnostics to customers
  return {
    jobId: jobDoc.jobId,
    reportId: jobDoc.reportId,
    reportFormat: jobDoc.reportFormat,
    businessName: jobDoc.businessName || "",
    status: jobDoc.status,
    progressPct: jobDoc.progressPct || 0,
    stageLabel: jobDoc.stageLabel || "Preparing report",
    estimatedSecondsRemaining:
      typeof jobDoc.estimatedSecondsRemaining === "number" && jobDoc.estimatedSecondsRemaining > 0
        ? jobDoc.estimatedSecondsRemaining
        : null,
    retryCount: jobDoc.retryCount || 0,
    errorMessage: jobDoc.errorMessage || "",
    financialSummary: jobDoc.financialSummary || null,
    createdAtMs: jobDoc.createdAtMs || 0,
    completedAtMs: jobDoc.completedAtMs || 0,
  };
}

async function resolveWithFirestoreBackedCache(rawInput, customIndustryRates) {
  const nowMs = Date.now();
  const keyMeta = buildCalculationCacheKey(
    rawInput,
    customIndustryRates,
    calculationCache.engineVersion,
    calculationCache.configVersion
  );

  return calculationCache.getOrCompute({
    rawInput,
    customIndustryRates,
    nowMs,
    computeFn: async (sanitizedInputs) => {
      // Check distributed Firestore calculation_cache before recomputing across instances
      const cacheRef = db.collection("calculation_cache").doc(keyMeta.cacheKey);
      const snap = await cacheRef.get();
      if (snap.exists) {
        const doc = snap.data();
        const valid =
          doc.engineVersion === calculationCache.engineVersion &&
          doc.configVersion === calculationCache.configVersion &&
          Number(doc.expiresAtMs || 0) > nowMs &&
          doc.calculationOutputJson;
        if (valid) {
          cacheRef
            .update({
              hitCount: admin.firestore.FieldValue.increment(1),
              lastAccessedAtMs: nowMs,
            })
            .catch(() => {});
          return JSON.parse(doc.calculationOutputJson);
        }
      }

      const computed = computeAuthoritativeFinancialOutput(sanitizedInputs);
      // Persist strictly sanitized numeric calculation output (ZERO customer PII)
      cacheRef
        .set({
          cacheKey: keyMeta.cacheKey,
          engineVersion: calculationCache.engineVersion,
          configVersion: calculationCache.configVersion,
          calculationOutputJson: JSON.stringify(computed),
          hitCount: 0,
          createdAtMs: nowMs,
          lastAccessedAtMs: nowMs,
          expiresAtMs: nowMs + DEFAULT_CACHE_TTL_MS,
          updatedAt: admin.firestore.FieldValue.serverTimestamp(),
        })
        .catch(() => {});

      return computed;
    },
  });
}

function dispatchAsyncReportJob({
  jobId,
  userId,
  reportId,
  reportFormat,
  rawInput,
  customIndustryRates,
  customerMetadata,
}) {
  const jobRef = db.collection("report_jobs").doc(jobId);

  setImmediate(async () => {
    try {
      await jobRef.update({
        status: JOB_STATUS.PROCESSING,
        progressPct: 30,
        stageLabel: "Validating financial assumptions",
        estimatedSecondsRemaining: 3,
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
      });

      const calcResult = await resolveWithFirestoreBackedCache(rawInput, customIndustryRates);

      await jobRef.update({
        progressPct: 75,
        stageLabel: "Preparing personalized statements & schedules",
        estimatedSecondsRemaining: 1,
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
      });

      const completedAtMs = Date.now();
      const envelope = buildCustomerSpecificReportEnvelope({
        jobId,
        userId,
        reportId,
        reportFormat,
        customerMetadata,
        calculationOutput: calcResult.output,
        nowMs: completedAtMs,
      });

      await jobRef.update({
        status: JOB_STATUS.COMPLETED,
        progressPct: 100,
        stageLabel: "Report ready for download",
        estimatedSecondsRemaining: 0,
        errorMessage: "",
        financialSummary: envelope.financialSummary,
        completedAtMs,
        updatedAt: admin.firestore.FieldValue.serverTimestamp(),
      });

      // Update aggregate server telemetry (admin-only collection)
      db.collection("calculation_cache_stats")
        .doc("global")
        .set(
          {
            ...calculationCache.getStats(completedAtMs),
            updatedAt: admin.firestore.FieldValue.serverTimestamp(),
          },
          { merge: true }
        )
        .catch(() => {});
    } catch (err) {
      await jobRef
        .update({
          status: JOB_STATUS.FAILED,
          progressPct: 0,
          stageLabel: "Generation could not be completed",
          estimatedSecondsRemaining: 0,
          errorMessage: "Unable to complete report generation right now. Please tap Retry safely.",
          updatedAt: admin.firestore.FieldValue.serverTimestamp(),
        })
        .catch(() => {});
    }
  });
}

/**
 * POST /api/reports/jobs
 * Idempotently queues an asynchronous report generation job and returns jobId immediately.
 */
app.post("/api/reports/jobs", requireAuth, async (req, res) => {
  try {
    const uid = req.user.uid;
    const body = req.body || {};
    const reportId = String(body.reportId || "").trim();
    const reportFormat = String(body.reportFormat || "PROJECT_REPORT_PDF").trim().toUpperCase();
    const idempotencyKey = String(body.idempotencyKey || "").trim();
    const rawInput = body.financialInput || {};
    const customIndustryRates = body.customIndustryRates || {};
    const customerMetadata = body.customerMetadata || {};

    if (!reportId || !idempotencyKey) {
      return res.status(400).json({ error: "reportId and idempotencyKey are required." });
    }

    // Prevent duplicate report generation for identical idempotency key belonging to this user
    const existingSnap = await db
      .collection("report_jobs")
      .where("userId", "==", uid)
      .where("idempotencyKey", "==", idempotencyKey)
      .limit(1)
      .get();

    if (!existingSnap.empty) {
      const existingJob = existingSnap.docs[0].data();
      return res.status(200).json(sanitizeJobForCustomer(existingJob));
    }

    const nowMs = Date.now();
    const jobId = `JOB_${nowMs}_${Math.random().toString(36).slice(2, 8).toUpperCase()}`;
    const jobDoc = {
      jobId,
      userId: uid,
      userEmail: req.user.email || "",
      reportId,
      reportFormat,
      businessName: String(customerMetadata.applicantBusinessName || "").trim().slice(0, 200),
      idempotencyKey: idempotencyKey.slice(0, 160),
      status: JOB_STATUS.QUEUED,
      progressPct: 10,
      stageLabel: "Queued for processing",
      estimatedSecondsRemaining: 4,
      retryCount: 0,
      errorMessage: "",
      submittedInputJson: JSON.stringify({
        financialInput: rawInput,
        customIndustryRates,
        customerMetadata,
      }),
      createdAtMs: nowMs,
      completedAtMs: 0,
      createdAt: admin.firestore.FieldValue.serverTimestamp(),
      updatedAt: admin.firestore.FieldValue.serverTimestamp(),
    };

    await db.collection("report_jobs").doc(jobId).set(jobDoc);

    dispatchAsyncReportJob({
      jobId,
      userId: uid,
      reportId,
      reportFormat,
      rawInput,
      customIndustryRates,
      customerMetadata,
    });

    return res.status(202).json(sanitizeJobForCustomer(jobDoc));
  } catch (err) {
    return res.status(500).json({ error: "Unable to queue report generation job." });
  }
});

/**
 * GET /api/reports/jobs/:jobId
 * Returns status and progress for an authorized user's report generation job.
 */
app.get("/api/reports/jobs/:jobId", requireAuth, async (req, res) => {
  try {
    const jobId = String(req.params.jobId || "").trim();
    const snap = await db.collection("report_jobs").doc(jobId).get();
    if (!snap.exists) {
      return res.status(404).json({ error: "Report job not found." });
    }
    const job = snap.data();
    if (job.userId !== req.user.uid && !(await isAdminUser(req.user))) {
      return res.status(403).json({ error: "Not authorized to access this report job." });
    }
    return res.json(sanitizeJobForCustomer(job));
  } catch (err) {
    return res.status(500).json({ error: "Failed to check report status." });
  }
});

/**
 * GET /api/reports/jobs
 * Lists the authenticated user's recent report generation jobs.
 */
app.get("/api/reports/jobs", requireAuth, async (req, res) => {
  try {
    const snap = await db
      .collection("report_jobs")
      .where("userId", "==", req.user.uid)
      .orderBy("createdAtMs", "desc")
      .limit(25)
      .get();
    return res.json({
      jobs: snap.docs.map((d) => sanitizeJobForCustomer(d.data())),
    });
  } catch (err) {
    return res.status(500).json({ error: "Failed to load report job history." });
  }
});

/**
 * POST /api/reports/jobs/:jobId/retry
 * Safely retries a failed report job using its preserved inputs without duplicate billing.
 */
app.post("/api/reports/jobs/:jobId/retry", requireAuth, async (req, res) => {
  try {
    const jobId = String(req.params.jobId || "").trim();
    const jobRef = db.collection("report_jobs").doc(jobId);
    const snap = await jobRef.get();
    if (!snap.exists) {
      return res.status(404).json({ error: "Report job not found." });
    }
    const job = snap.data();
    if (job.userId !== req.user.uid) {
      return res.status(403).json({ error: "Not authorized to retry this report job." });
    }
    if (job.status === JOB_STATUS.QUEUED || job.status === JOB_STATUS.PROCESSING) {
      return res.status(200).json(sanitizeJobForCustomer(job));
    }

    const parsed = JSON.parse(job.submittedInputJson || "{}");
    const nextRetryCount = Number(job.retryCount || 0) + 1;

    await jobRef.update({
      status: JOB_STATUS.QUEUED,
      progressPct: 10,
      stageLabel: "Retrying report generation",
      estimatedSecondsRemaining: 4,
      retryCount: nextRetryCount,
      errorMessage: "",
      updatedAt: admin.firestore.FieldValue.serverTimestamp(),
    });

    dispatchAsyncReportJob({
      jobId,
      userId: job.userId,
      reportId: job.reportId,
      reportFormat: job.reportFormat,
      rawInput: parsed.financialInput || {},
      customIndustryRates: parsed.customIndustryRates || {},
      customerMetadata: parsed.customerMetadata || {},
    });

    return res.status(202).json(
      sanitizeJobForCustomer({
        ...job,
        status: JOB_STATUS.QUEUED,
        progressPct: 10,
        stageLabel: "Retrying report generation",
        retryCount: nextRetryCount,
        errorMessage: "",
      })
    );
  } catch (err) {
    return res.status(500).json({ error: "Unable to retry report generation." });
  }
});

/**
 * GET /api/reports/cache/stats (Admin Only)
 */
app.get("/api/reports/cache/stats", requireAuth, async (req, res) => {
  try {
    if (!(await isAdminUser(req.user))) {
      return res.status(403).json({ error: "Admin privileges required." });
    }
    return res.json(calculationCache.getStats());
  } catch (err) {
    return res.status(500).json({ error: "Failed to load cache statistics." });
  }
});

/**
 * POST /api/reports/cache/clear (Admin Only)
 */
app.post("/api/reports/cache/clear", requireAuth, async (req, res) => {
  try {
    if (!(await isAdminUser(req.user))) {
      return res.status(403).json({ error: "Admin privileges required." });
    }
    const nowMs = Date.now();
    const { nextConfigVersion } = req.body || {};
    if (nextConfigVersion && typeof nextConfigVersion === "string") {
      calculationCache.updateVersions({ configVersion: nextConfigVersion.trim() });
    }
    const clearedLocal = calculationCache.clear(nowMs);

    // Delete distributed Firestore calculation cache entries in batches
    const cacheSnap = await db.collection("calculation_cache").limit(200).get();
    if (!cacheSnap.empty) {
      const batch = db.batch();
      cacheSnap.docs.forEach((doc) => batch.delete(doc.ref));
      await batch.commit();
    }

    const stats = calculationCache.getStats(nowMs);
    await db
      .collection("calculation_cache_stats")
      .doc("global")
      .set(
        {
          ...stats,
          clearedByEmail: req.user.email || "",
          updatedAt: admin.firestore.FieldValue.serverTimestamp(),
        },
        { merge: true }
      );

    return res.json({
      success: true,
      clearedLocalEntries: clearedLocal,
      clearedFirestoreEntries: cacheSnap.size,
      stats,
    });
  } catch (err) {
    return res.status(500).json({ error: "Failed to clear calculation cache." });
  }
});

if (require.main === module) {
  const port = process.env.PORT || 8090;
  app.listen(port, () => {
    console.log(`Project Pro Backend (Loyalty + Calculation Engine) listening on port ${port}`);
  });
}

module.exports = { app, calculationCache };
