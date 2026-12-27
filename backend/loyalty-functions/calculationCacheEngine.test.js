"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const {
  CALCULATION_ENGINE_VERSION,
  extractSanitizedFinancialInputs,
  buildCalculationCacheKey,
  CalculationCacheStore,
  buildCustomerSpecificReportEnvelope,
} = require("./calculationCacheEngine");

test("identical financial inputs from two different customers produce the exact same PII-free cache key", () => {
  const customerA = {
    applicantBusinessName: "Shree Ganesh Textiles",
    proprietorName: "Rajesh Sharma",
    mobileNumber: "9876543210",
    panNumber: "ABCDE1234F",
    submittedToBank: "State Bank of India",
    industryId: "manufacturing",
    loanAmountRequired: 1500000,
    loanType: "BOTH",
    customTermLoanAmount: 900000,
    termLoanSplitPct: 60,
    loanTenureYears: 5,
    moratoriumMonths: 6,
    promoterContributionPct: 20,
    useDefaultInterestRate: false,
    manualInterestRate: 10.75,
    manualOdInterestRate: 11.25,
    depreciationRatePct: 15,
    taxRatePct: 15,
  };

  const customerB = {
    ...customerA,
    applicantBusinessName: "Apex Precision Foods",
    proprietorName: "Priya Verma",
    mobileNumber: "9123456789",
    panNumber: "ZZZZZ9999Z",
    submittedToBank: "HDFC Bank",
    bankBranchName: "MG Road",
  };

  const keyA = buildCalculationCacheKey(customerA);
  const keyB = buildCalculationCacheKey(customerB);

  assert.equal(keyA.cacheKey, keyB.cacheKey);
  assert.equal(keyA.sha256, keyB.sha256);

  // Confirm ZERO PII fields leak into sanitizedInputs
  const serialized = JSON.stringify(keyA.sanitizedInputs);
  assert.ok(!serialized.includes("Ganesh"));
  assert.ok(!serialized.includes("Rajesh"));
  assert.ok(!serialized.includes("9876543210"));
  assert.ok(!serialized.includes("ABCDE1234F"));
  assert.ok(!serialized.includes("State Bank"));
});

test("any change in financial input, interest rate, depreciation, engine version, or config version changes cache key", () => {
  const base = {
    industryId: "manufacturing",
    loanAmountRequired: 1000000,
    loanType: "TERM_LOAN",
    loanTenureYears: 5,
    useDefaultInterestRate: false,
    manualInterestRate: 11.25,
    depreciationRatePct: 15,
    taxRatePct: 15,
  };

  const baseKey = buildCalculationCacheKey(base, {}, "2026.05.v2", "cfg-v1").cacheKey;
  const diffRateKey = buildCalculationCacheKey({ ...base, manualInterestRate: 11.5 }, {}, "2026.05.v2", "cfg-v1").cacheKey;
  const diffDepKey = buildCalculationCacheKey({ ...base, depreciationRatePct: 20 }, {}, "2026.05.v2", "cfg-v1").cacheKey;
  const diffEngineKey = buildCalculationCacheKey(base, {}, "2026.06.v3", "cfg-v1").cacheKey;
  const diffConfigKey = buildCalculationCacheKey(base, {}, "2026.05.v2", "cfg-v2").cacheKey;

  assert.notEqual(baseKey, diffRateKey);
  assert.notEqual(baseKey, diffDepKey);
  assert.notEqual(baseKey, diffEngineKey);
  assert.notEqual(baseKey, diffConfigKey);
});

test("cache reuses calculations across customers while isolating personal report details", async () => {
  const store = new CalculationCacheStore({ ttlMs: 60_000, maxEntries: 10 });
  let computeCount = 0;

  const baseFinancials = {
    industryId: "dairy",
    loanAmountRequired: 1200000,
    loanType: "BOTH",
    customTermLoanAmount: 800000,
    loanTenureYears: 5,
  };

  const resA = await store.getOrCompute({
    rawInput: { ...baseFinancials, applicantBusinessName: "Kamdhenu Dairy", proprietorName: "Amit Patel" },
    computeFn: (sanitized) => {
      computeCount += 1;
      const { computeAuthoritativeFinancialOutput } = require("./calculationCacheEngine");
      return computeAuthoritativeFinancialOutput(sanitized);
    },
    nowMs: 1000,
  });

  const resB = await store.getOrCompute({
    rawInput: { ...baseFinancials, applicantBusinessName: "Nandini Milk Plant", proprietorName: "Sunita Rao" },
    computeFn: () => {
      computeCount += 1;
      throw new Error("Should not recompute on exact cache hit");
    },
    nowMs: 2000,
  });

  assert.equal(computeCount, 1);
  assert.equal(resA.cacheHit, false);
  assert.equal(resB.cacheHit, true);
  assert.equal(resB.output.projectCost.proposedTermLoan, 800000);
  assert.equal(resB.output.projectCost.proposedOdLimit, 400000);

  const reportA = buildCustomerSpecificReportEnvelope({
    jobId: "JOB_A",
    userId: "uid_a",
    reportId: "REP_A",
    reportFormat: "PROJECT_REPORT_PDF",
    customerMetadata: { applicantBusinessName: "Kamdhenu Dairy", proprietorName: "Amit Patel" },
    calculationOutput: resA.output,
  });
  const reportB = buildCustomerSpecificReportEnvelope({
    jobId: "JOB_B",
    userId: "uid_b",
    reportId: "REP_B",
    reportFormat: "PROJECT_REPORT_PDF",
    customerMetadata: { applicantBusinessName: "Nandini Milk Plant", proprietorName: "Sunita Rao" },
    calculationOutput: resB.output,
  });

  assert.equal(reportA.customerProfile.applicantBusinessName, "Kamdhenu Dairy");
  assert.equal(reportB.customerProfile.applicantBusinessName, "Nandini Milk Plant");
  assert.ok(!JSON.stringify(reportB).includes("Kamdhenu"));
  assert.ok(!JSON.stringify(reportB).includes("Amit Patel"));
});

test("single-flight coalescing prevents duplicate calculations for simultaneous identical requests", async () => {
  const store = new CalculationCacheStore();
  let computeCalls = 0;

  const slowCompute = async (sanitized) => {
    computeCalls += 1;
    await new Promise((resolve) => setTimeout(resolve, 25));
    const { computeAuthoritativeFinancialOutput } = require("./calculationCacheEngine");
    return computeAuthoritativeFinancialOutput(sanitized);
  };

  const sharedInput = {
    industryId: "manufacturing",
    loanAmountRequired: 2500000,
    loanType: "TERM_LOAN",
    loanTenureYears: 7,
  };

  const results = await Promise.all(
    Array.from({ length: 12 }, () =>
      store.getOrCompute({ rawInput: sharedInput, computeFn: slowCompute, nowMs: 5000 })
    )
  );

  assert.equal(computeCalls, 1);
  const coalescedCount = results.filter((r) => r.coalesced).length;
  assert.equal(coalescedCount, 11);
  const stats = store.getStats(5050);
  assert.equal(stats.misses, 1);
  assert.equal(stats.coalescedHits, 11);
  assert.ok(stats.hitRatePct > 90);
});

test("cache automatically expires stale entries, invalidates on version update, and supports manual clear", async () => {
  const store = new CalculationCacheStore({ ttlMs: 1000, maxEntries: 5 });
  const input = { industryId: "retail", loanAmountRequired: 500000, loanType: "OD_CC" };

  const first = await store.getOrCompute({ rawInput: input, nowMs: 1000 });
  assert.equal(first.cacheHit, false);

  // Valid within TTL
  const second = await store.getOrCompute({ rawInput: input, nowMs: 1500 });
  assert.equal(second.cacheHit, true);

  // Expired after TTL
  const third = await store.getOrCompute({ rawInput: input, nowMs: 2500 });
  assert.equal(third.cacheHit, false);
  assert.equal(store.getStats(2500).expirations, 1);

  // Version bump invalidates cache
  const changed = store.updateVersions({ engineVersion: `${CALCULATION_ENGINE_VERSION}-next` });
  assert.equal(changed, true);
  assert.equal(store.getStats(2600).activeEntries, 0);

  // Re-populate and manual clear
  await store.getOrCompute({ rawInput: input, nowMs: 2600 });
  assert.equal(store.getStats(2600).activeEntries, 1);
  const cleared = store.clear(2700);
  assert.equal(cleared, 1);
  assert.equal(store.getStats(2700).manualClears, 1);
  assert.equal(store.getStats(2700).activeEntries, 0);
});
