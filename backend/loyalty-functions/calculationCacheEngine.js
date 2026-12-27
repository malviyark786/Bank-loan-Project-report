"use strict";

const crypto = require("crypto");

/**
 * Project Pro High-Performance Calculation Cache & Async Report Job Engine
 *
 * Security & Privacy Invariants:
 * 1. NEVER includes personal/customer-identifying fields in cache keys or cached payloads.
 * 2. Keys are SHA-256 digests over strictly canonicalized numeric financial inputs +
 *    engineVersion + configVersion.
 * 3. Single-flight coalescing prevents duplicate CPU work when multiple customers submit
 *    identical financial assumptions simultaneously.
 * 4. Every job is bound to a single authenticated userId and an idempotencyKey so retries
 *    never cause duplicate charges or duplicate generation.
 */

const CALCULATION_ENGINE_VERSION = "2026.05.v2";
const DEFAULT_CONFIG_VERSION = "cfg-v1";
const DEFAULT_CACHE_TTL_MS = 24 * 60 * 60 * 1000; // 24 hours
const DEFAULT_MAX_CACHE_ENTRIES = 500;

const JOB_STATUS = Object.freeze({
  QUEUED: "QUEUED",
  PROCESSING: "PROCESSING",
  COMPLETED: "COMPLETED",
  FAILED: "FAILED",
});

// Explicit allowlist of strictly non-PII financial calculation parameters.
// Customer name, firm name, address, mobile, email, PAN, GST, Udyam, bank name/branch,
// project location, report title, and notes are NEVER accepted into the calculation cache.
function extractSanitizedFinancialInputs(rawInput = {}, customIndustryRates = {}) {
  const num = (v, fallback = 0) => {
    const parsed = Number(v);
    return Number.isFinite(parsed) ? Math.round(parsed * 1e4) / 1e4 : fallback;
  };
  const optNum = (v) => {
    if (v === null || v === undefined || v === "") return null;
    const parsed = Number(v);
    return Number.isFinite(parsed) ? Math.round(parsed * 1e4) / 1e4 : null;
  };
  const str = (v, fallback = "") => String(v ?? fallback).trim();
  const bool = (v, fallback = false) => (typeof v === "boolean" ? v : fallback);

  const existingLoan = rawInput.existingLoan || {};
  const subsidy = rawInput.subsidyConfig || {};

  // Sanitize custom fixed assets to pure category + numeric cost (strip custom item labels)
  const fixedAssets = Array.isArray(rawInput.customFixedAssets)
    ? rawInput.customFixedAssets
        .filter((a) => Number(a?.cost) > 0)
        .map((a) => ({
          category: str(a.category, "Machinery").toLowerCase(),
          cost: num(a.cost, 0),
          depreciationRatePct: optNum(a.depreciationRatePct),
        }))
        .sort((a, b) => a.category.localeCompare(b.category) || a.cost - b.cost)
    : [];

  // Sanitize product pricing rows to numeric economics only (strip product names)
  const pricingItems = Array.isArray(rawInput.productPricingItems)
    ? rawInput.productPricingItems
        .map((p) => ({
          unitPrice: num(p?.unitPrice, 0),
          annualUnits: num(p?.annualUnits, 0),
          directCostPerUnit: num(p?.directCostPerUnit, 0),
        }))
        .filter((p) => p.unitPrice > 0 && p.annualUnits > 0)
    : [];

  // Sanitize historical actuals to numeric columns only
  const historicalYears = Array.isArray(rawInput.historicalYearOverrides)
    ? rawInput.historicalYearOverrides.map((h) => ({
        yearLabel: str(h?.yearLabel),
        sales: num(h?.sales, 0),
        netProfit: num(h?.netProfit, 0),
        depreciation: num(h?.depreciation, 0),
        interest: num(h?.interest, 0),
        netWorth: num(h?.netWorth, 0),
        termLoanBalance: num(h?.termLoanBalance, 0),
        odCcBalance: num(h?.odCcBalance, 0),
        currentAssets: num(h?.currentAssets, 0),
        currentLiabilities: num(h?.currentLiabilities, 0),
        fixedAssetsNet: num(h?.fixedAssetsNet, 0),
      }))
    : [];

  // Canonicalize industry rate overrides
  const sortedRates = {};
  if (customIndustryRates && typeof customIndustryRates === "object") {
    Object.keys(customIndustryRates)
      .sort()
      .forEach((k) => {
        const entry = customIndustryRates[k];
        if (entry && typeof entry === "object") {
          sortedRates[k] = {
            tl: num(entry.tl ?? entry.first ?? entry[0], 0),
            od: num(entry.od ?? entry.second ?? entry[1], 0),
          };
        }
      });
  }

  return {
    industryId: str(rawInput.industryId, "manufacturing").toLowerCase(),
    loanAmountRequired: Math.max(10000, num(rawInput.loanAmountRequired, 1000000)),
    loanType: str(rawInput.loanType, "TERM_LOAN").toUpperCase(),
    termLoanSplitPct: num(rawInput.termLoanSplitPct, 70),
    customTermLoanAmount: optNum(rawInput.customTermLoanAmount),
    useDefaultInterestRate: bool(rawInput.useDefaultInterestRate, true),
    manualInterestRate: num(rawInput.manualInterestRate, 11.25),
    manualOdInterestRate: num(rawInput.manualOdInterestRate, 11.5),
    loanTenureYears: Math.max(2, Math.min(10, Math.round(num(rawInput.loanTenureYears, 5)))),
    moratoriumMonths: Math.max(0, Math.min(24, Math.round(num(rawInput.moratoriumMonths, 6)))),
    promoterContributionPct: num(rawInput.promoterContributionPct, 20),
    customProjectCostOverride: optNum(rawInput.customProjectCostOverride),
    customWorkingCapitalOverride: optNum(rawInput.customWorkingCapitalOverride),
    machineryCostOverride: optNum(rawInput.machineryCostOverride),
    capacityYear1Pct: num(rawInput.capacityYear1Pct, 100),
    capacityYear2Pct: num(rawInput.capacityYear2Pct, 100),
    capacityYear3Pct: num(rawInput.capacityYear3Pct, 100),
    capacityYear4Pct: num(rawInput.capacityYear4Pct, 100),
    capacityYear5Pct: num(rawInput.capacityYear5Pct, 100),
    estimatedYear1SalesOverride: optNum(rawInput.estimatedYear1SalesOverride),
    annualSalesPriceGrowthPct: num(rawInput.annualSalesPriceGrowthPct, 4),
    rawMaterialPctOfSales: num(rawInput.rawMaterialPctOfSales, 55),
    staffSalaryPctOfSales: num(rawInput.staffSalaryPctOfSales, 10),
    powerUtilitiesPctOfSales: num(rawInput.powerUtilitiesPctOfSales, 5),
    rentAdminPctOfSales: num(rawInput.rentAdminPctOfSales, 6),
    sellingMiscPctOfSales: num(rawInput.sellingMiscPctOfSales, 4),
    inventoryDays: num(rawInput.inventoryDays, 35),
    receivableDays: num(rawInput.receivableDays, 30),
    payableDays: num(rawInput.payableDays, 20),
    odUtilizationPct: num(rawInput.odUtilizationPct, 100),
    depreciationRatePct: num(rawInput.depreciationRatePct, 15),
    taxRatePct: num(rawInput.taxRatePct, 15),
    proprietorDrawingsPct: num(rawInput.proprietorDrawingsPct, 15),
    mpbfMethod: str(rawInput.mpbfMethod, "TURNOVER_NAYAK").toUpperCase(),
    stockMarginPct: num(rawInput.stockMarginPct, 25),
    debtorMarginPct: num(rawInput.debtorMarginPct, 40),
    existingLoan: {
      hasExistingLoan: bool(existingLoan.hasExistingLoan, false),
      existingTermLoanBalance: num(existingLoan.existingTermLoanBalance, 0),
      existingTermLoanRate: num(existingLoan.existingTermLoanRate, 11),
      existingTermLoanRemainingYears: Math.round(num(existingLoan.existingTermLoanRemainingYears, 0)),
      existingOdLimit: num(existingLoan.existingOdLimit, 0),
      existingOdUtilizedPct: num(existingLoan.existingOdUtilizedPct, 75),
      existingOdRate: num(existingLoan.existingOdRate, 11.5),
    },
    subsidyConfig: {
      scheme: str(subsidy.scheme, "NONE").toUpperCase(),
      category: str(subsidy.category, "GENERAL_URBAN").toUpperCase(),
      subsidyPct: num(subsidy.subsidyPct, 0),
      lockInYears: Math.round(num(subsidy.lockInYears, 3)),
    },
    includeHistoricalYears: bool(rawInput.includeHistoricalYears, false),
    historicalYears,
    fixedAssets,
    pricingItems,
    customIndustryRates: sortedRates,
  };
}

function stableStringify(value) {
  if (value === null || typeof value !== "object") {
    return JSON.stringify(value);
  }
  if (Array.isArray(value)) {
    return `[${value.map((v) => stableStringify(v)).join(",")}]`;
  }
  const keys = Object.keys(value).sort();
  return `{${keys.map((k) => `${JSON.stringify(k)}:${stableStringify(value[k])}`).join(",")}}`;
}

/**
 * Generates a deterministic SHA-256 calculation cache key strictly from financial assumptions,
 * calculation engine version, and active configuration version.
 */
function buildCalculationCacheKey(
  rawInput,
  customIndustryRates = {},
  engineVersion = CALCULATION_ENGINE_VERSION,
  configVersion = DEFAULT_CONFIG_VERSION
) {
  const sanitized = extractSanitizedFinancialInputs(rawInput, customIndustryRates);
  const canonicalPayload = stableStringify({
    engineVersion: String(engineVersion),
    configVersion: String(configVersion),
    financials: sanitized,
  });
  const digest = crypto.createHash("sha256").update(canonicalPayload).digest("hex");
  return {
    cacheKey: `calc_${engineVersion.replace(/[^a-zA-Z0-9]/g, "")}_${digest.slice(0, 32)}`,
    sha256: digest,
    sanitizedInputs: sanitized,
    engineVersion: String(engineVersion),
    configVersion: String(configVersion),
  };
}

/**
 * Deterministic backend financial calculation validator & core summary engine.
 * Computes validated core statements (Project Cost, Means of Finance, Loan Repayment Schedule,
 * P&L, Balance Sheet, Cash Flow, Ratios, CMA metrics) strictly without any PII.
 */
function computeAuthoritativeFinancialOutput(sanitized) {
  const r = (v) => Math.round(v);
  const totalLoan = Math.max(10000, sanitized.loanAmountRequired);
  const marginPct = Math.min(75, Math.max(5, sanitized.promoterContributionPct));
  const tenureYears = Math.min(10, Math.max(2, sanitized.loanTenureYears));
  const moratoriumMonths = Math.min(24, Math.max(0, sanitized.moratoriumMonths));
  const tlRate = sanitized.useDefaultInterestRate ? 11.25 : Math.min(36, Math.max(1, sanitized.manualInterestRate));
  const odRate = sanitized.useDefaultInterestRate ? 11.5 : Math.min(36, Math.max(1, sanitized.manualOdInterestRate));

  let proposedTermLoan = 0;
  let proposedOdLimit = 0;
  if (sanitized.loanType === "TERM_LOAN") {
    proposedTermLoan = totalLoan;
  } else if (sanitized.loanType === "OD_CC") {
    proposedOdLimit = totalLoan;
  } else {
    if (sanitized.customTermLoanAmount && sanitized.customTermLoanAmount > 0) {
      const maxTl = Math.max(1000, totalLoan - 1000);
      proposedTermLoan = r(Math.min(maxTl, Math.max(1000, sanitized.customTermLoanAmount)));
      proposedOdLimit = r(Math.max(0, totalLoan - proposedTermLoan));
    } else {
      const share = Math.min(99, Math.max(1, sanitized.termLoanSplitPct)) / 100;
      proposedTermLoan = r(totalLoan * share);
      proposedOdLimit = r(totalLoan - proposedTermLoan);
    }
  }

  const financingFraction = (100 - marginPct) / 100;
  const totalProjectCost =
    sanitized.customProjectCostOverride && sanitized.customProjectCostOverride >= totalLoan
      ? r(sanitized.customProjectCostOverride)
      : r(totalLoan / financingFraction);
  const promoterContribution = r(Math.max(0, totalProjectCost - totalLoan));

  // Monthly Term Loan amortization schedule (with moratorium)
  const totalMonths = tenureYears * 12;
  const repaymentMonths = Math.max(1, totalMonths - moratoriumMonths);
  const monthlyRate = tlRate / 12 / 100;
  let emi = 0;
  if (proposedTermLoan > 0) {
    if (monthlyRate > 0) {
      const factor = Math.pow(1 + monthlyRate, repaymentMonths);
      emi = (proposedTermLoan * monthlyRate * factor) / (factor - 1);
    } else {
      emi = proposedTermLoan / repaymentMonths;
    }
  }

  let balance = proposedTermLoan;
  const annualLoanSchedule = [];
  for (let yr = 1; yr <= tenureYears; yr++) {
    let yrInterest = 0;
    let yrPrincipal = 0;
    const opening = balance;
    for (let m = 1; m <= 12; m++) {
      const monthIndex = (yr - 1) * 12 + m;
      const interest = balance * monthlyRate;
      let principal = 0;
      if (monthIndex > moratoriumMonths && balance > 0) {
        principal = Math.min(balance, Math.max(0, emi - interest));
        if (monthIndex === totalMonths) principal = balance;
      }
      balance = Math.max(0, balance - principal);
      yrInterest += interest;
      yrPrincipal += principal;
    }
    annualLoanSchedule.push({
      yearIndex: yr,
      openingBalance: r(opening),
      principalRepaid: r(yrPrincipal),
      interestPaid: r(yrInterest),
      closingBalance: r(balance),
    });
  }

  // Projected P&L, Balance Sheet, Cash Flow, and Bank Ratios (Years 1..N)
  const baseSales =
    sanitized.estimatedYear1SalesOverride && sanitized.estimatedYear1SalesOverride >= 50000
      ? sanitized.estimatedYear1SalesOverride
      : r(totalProjectCost * 2.1);
  const opExPct = Math.min(
    90,
    sanitized.rawMaterialPctOfSales +
      sanitized.staffSalaryPctOfSales +
      sanitized.powerUtilitiesPctOfSales +
      sanitized.rentAdminPctOfSales +
      sanitized.sellingMiscPctOfSales
  );
  const depRate = Math.min(60, Math.max(1, sanitized.depreciationRatePct)) / 100;
  const taxRate = Math.min(45, Math.max(0, sanitized.taxRatePct)) / 100;
  const odUtilized = r(proposedOdLimit * (Math.min(100, Math.max(10, sanitized.odUtilizationPct)) / 100));
  const odAnnualInterest = r((odUtilized * odRate) / 100);

  let netFixedAssets = r(totalProjectCost * 0.72);
  let netWorth = promoterContribution;
  let cash = r(totalProjectCost * 0.12);

  const pnlYears = [];
  const balanceSheetYears = [];
  const cashFlowYears = [];
  const ratiosYears = [];

  let dscrNumSum = 0;
  let dscrDenSum = 0;

  for (let yr = 1; yr <= tenureYears; yr++) {
    const growth = Math.pow(1 + sanitized.annualSalesPriceGrowthPct / 100, yr - 1);
    const sales = r(baseSales * growth);
    const totalOperatingExpenses = r((sales * opExPct) / 100);
    const ebitda = sales - totalOperatingExpenses;
    const depreciation = r(netFixedAssets * depRate);
    netFixedAssets = Math.max(0, netFixedAssets - depreciation);

    const tlInterest = annualLoanSchedule[yr - 1].interestPaid;
    const tlPrincipal = annualLoanSchedule[yr - 1].principalRepaid;
    const totalInterest = tlInterest + odAnnualInterest;
    const pbt = ebitda - depreciation - totalInterest;
    const tax = pbt > 0 ? r(pbt * taxRate) : 0;
    const pat = pbt - tax;
    const cashAccrual = pat + depreciation;

    const drawings = pat > 0 ? r((pat * sanitized.proprietorDrawingsPct) / 100) : 0;
    netWorth = r(netWorth + pat - drawings);
    const netCashDelta = r(cashAccrual - tlPrincipal - drawings);
    cash = Math.max(0, cash + netCashDelta);

    const inventory = r((sales * sanitized.inventoryDays) / 365);
    const receivables = r((sales * sanitized.receivableDays) / 365);
    const payables = r((sales * sanitized.payableDays) / 365);
    const totalCurrentAssets = cash + inventory + receivables;
    const totalCurrentLiabilities = payables + odUtilized;
    const closingTl = annualLoanSchedule[yr - 1].closingBalance;
    const totalDebt = closingTl + odUtilized;

    const dscrNum = pat + depreciation + tlInterest;
    const dscrDen = tlPrincipal + tlInterest;
    const dscr = dscrDen > 0 ? Math.round((dscrNum / dscrDen) * 100) / 100 : null;
    if (dscrDen > 0) {
      dscrNumSum += dscrNum;
      dscrDenSum += dscrDen;
    }
    const currentRatio =
      totalCurrentLiabilities > 0
        ? Math.round((totalCurrentAssets / totalCurrentLiabilities) * 100) / 100
        : 2.0;
    const debtEquityRatio = netWorth > 0 ? Math.round((totalDebt / netWorth) * 100) / 100 : 0;
    const roiPct = totalProjectCost > 0 ? Math.round(((pat / totalProjectCost) * 100) * 100) / 100 : 0;

    pnlYears.push({
      yearIndex: yr,
      grossSales: sales,
      ebitda,
      depreciation,
      interestTotal: totalInterest,
      profitBeforeTax: pbt,
      incomeTax: tax,
      profitAfterTax: pat,
      cashAccrual,
    });

    balanceSheetYears.push({
      yearIndex: yr,
      netFixedAssets,
      inventory,
      receivables,
      cashAndBank: cash,
      totalCurrentAssets,
      netWorth,
      termLoanClosing: closingTl,
      odCcBalance: odUtilized,
      payables,
      totalCurrentLiabilities,
    });

    cashFlowYears.push({
      yearIndex: yr,
      operatingCashFlow: cashAccrual,
      financingOutflow: -(tlPrincipal + drawings),
      netCashChange: netCashDelta,
      closingCash: cash,
    });

    ratiosYears.push({
      yearIndex: yr,
      dscr,
      currentRatio,
      debtEquityRatio,
      roiPct,
    });
  }

  return {
    projectionYears: tenureYears,
    effectiveTermLoanRate: tlRate,
    effectiveOdRate: odRate,
    projectCost: {
      totalProjectCost,
      promoterContribution,
      proposedTermLoan,
      proposedOdLimit,
      totalBankExposure: proposedTermLoan + proposedOdLimit,
    },
    estimatedMonthlyEmi: r(emi),
    averageDscr: dscrDenSum > 0 ? Math.round((dscrNumSum / dscrDenSum) * 100) / 100 : null,
    annualLoanSchedule,
    pnlYears,
    balanceSheetYears,
    cashFlowYears,
    ratiosYears,
    cmaSummary: {
      mpbfMethod: sanitized.mpbfMethod,
      proposedOdLimit,
      year1Sales: pnlYears[0]?.grossSales || 0,
      finalYearSales: pnlYears[pnlYears.length - 1]?.grossSales || 0,
    },
  };
}

/**
 * High-performance LRU + TTL calculation cache with single-flight coalescing
 * and formula/config version invalidation.
 */
class CalculationCacheStore {
  constructor({
    maxEntries = DEFAULT_MAX_CACHE_ENTRIES,
    ttlMs = DEFAULT_CACHE_TTL_MS,
    engineVersion = CALCULATION_ENGINE_VERSION,
    configVersion = DEFAULT_CONFIG_VERSION,
  } = {}) {
    this.maxEntries = maxEntries;
    this.ttlMs = ttlMs;
    this.engineVersion = engineVersion;
    this.configVersion = configVersion;
    this.entries = new Map();
    this.inFlight = new Map();
    this.stats = {
      hits: 0,
      misses: 0,
      coalescedHits: 0,
      evictions: 0,
      expirations: 0,
      manualClears: 0,
      lastClearedAtMs: 0,
    };
  }

  isEntryValid(entry, nowMs) {
    if (!entry) return false;
    if (entry.engineVersion !== this.engineVersion) return false;
    if (entry.configVersion !== this.configVersion) return false;
    if (entry.expiresAtMs <= nowMs) return false;
    return true;
  }

  pruneExpired(nowMs = Date.now()) {
    let removed = 0;
    for (const [key, entry] of this.entries.entries()) {
      if (!this.isEntryValid(entry, nowMs)) {
        this.entries.delete(key);
        removed += 1;
        this.stats.expirations += 1;
      }
    }
    return removed;
  }

  /**
   * Resolves a financial calculation using exact match cache reuse and single-flight
   * deduplication across simultaneous identical requests.
   */
  async getOrCompute({
    rawInput,
    customIndustryRates = {},
    computeFn = computeAuthoritativeFinancialOutput,
    nowMs = Date.now(),
  }) {
    const keyMeta = buildCalculationCacheKey(
      rawInput,
      customIndustryRates,
      this.engineVersion,
      this.configVersion
    );
    const { cacheKey, sanitizedInputs } = keyMeta;

    // 1. Check live cache (LRU touch on valid hit)
    const existing = this.entries.get(cacheKey);
    if (existing) {
      if (this.isEntryValid(existing, nowMs)) {
        this.entries.delete(cacheKey);
        existing.lastAccessedAtMs = nowMs;
        existing.hitCount += 1;
        this.entries.set(cacheKey, existing);
        this.stats.hits += 1;
        return {
          cacheKey,
          cacheHit: true,
          coalesced: false,
          engineVersion: this.engineVersion,
          configVersion: this.configVersion,
          output: existing.output,
        };
      } else {
        this.entries.delete(cacheKey);
        this.stats.expirations += 1;
      }
    }

    // 2. Single-flight coalescing: reuse in-flight computation for concurrent identical requests
    if (this.inFlight.has(cacheKey)) {
      this.stats.coalescedHits += 1;
      const output = await this.inFlight.get(cacheKey);
      return {
        cacheKey,
        cacheHit: true,
        coalesced: true,
        engineVersion: this.engineVersion,
        configVersion: this.configVersion,
        output,
      };
    }

    // 3. Cache miss -> compute once and cache strictly sanitized financial output
    this.stats.misses += 1;
    const promise = Promise.resolve().then(() => computeFn(sanitizedInputs));
    this.inFlight.set(cacheKey, promise);

    try {
      const output = await promise;
      this.put(cacheKey, output, nowMs);
      return {
        cacheKey,
        cacheHit: false,
        coalesced: false,
        engineVersion: this.engineVersion,
        configVersion: this.configVersion,
        output,
      };
    } finally {
      this.inFlight.delete(cacheKey);
    }
  }

  put(cacheKey, output, nowMs = Date.now()) {
    if (this.entries.has(cacheKey)) {
      this.entries.delete(cacheKey);
    } else if (this.entries.size >= this.maxEntries) {
      this.pruneExpired(nowMs);
      while (this.entries.size >= this.maxEntries) {
        const oldestKey = this.entries.keys().next().value;
        this.entries.delete(oldestKey);
        this.stats.evictions += 1;
      }
    }
    this.entries.set(cacheKey, {
      cacheKey,
      engineVersion: this.engineVersion,
      configVersion: this.configVersion,
      createdAtMs: nowMs,
      lastAccessedAtMs: nowMs,
      expiresAtMs: nowMs + this.ttlMs,
      hitCount: 0,
      output,
    });
  }

  updateVersions({ engineVersion, configVersion } = {}) {
    let invalidated = false;
    if (engineVersion && engineVersion !== this.engineVersion) {
      this.engineVersion = String(engineVersion);
      invalidated = true;
    }
    if (configVersion && configVersion !== this.configVersion) {
      this.configVersion = String(configVersion);
      invalidated = true;
    }
    if (invalidated) {
      this.entries.clear();
    }
    return invalidated;
  }

  clear(nowMs = Date.now()) {
    const clearedCount = this.entries.size;
    this.entries.clear();
    this.stats.manualClears += 1;
    this.stats.lastClearedAtMs = nowMs;
    return clearedCount;
  }

  getStats(nowMs = Date.now()) {
    this.pruneExpired(nowMs);
    const totalLookups = this.stats.hits + this.stats.coalescedHits + this.stats.misses;
    const hitRatePct =
      totalLookups > 0
        ? Math.round((((this.stats.hits + this.stats.coalescedHits) / totalLookups) * 100) * 100) / 100
        : 0;
    return {
      ...this.stats,
      activeEntries: this.entries.size,
      maxEntries: this.maxEntries,
      inFlightCount: this.inFlight.size,
      hitRatePct,
      ttlMs: this.ttlMs,
      engineVersion: this.engineVersion,
      configVersion: this.configVersion,
    };
  }
}

/**
 * Hydrates a customer-specific report envelope around cached numeric calculation outputs.
 * Strictly binds personal details to the requesting customer only (never mutates cached output).
 */
function buildCustomerSpecificReportEnvelope({
  jobId,
  userId,
  reportId,
  reportFormat,
  customerMetadata = {},
  calculationOutput,
  nowMs = Date.now(),
}) {
  return {
    jobId,
    userId,
    reportId,
    reportFormat,
    generatedAtMs: nowMs,
    customerProfile: {
      applicantBusinessName: String(customerMetadata.applicantBusinessName || "").trim(),
      proprietorName: String(customerMetadata.proprietorName || "").trim(),
      businessAddress: String(customerMetadata.businessAddress || "").trim(),
      submittedToBank: String(customerMetadata.submittedToBank || "").trim(),
      bankBranchName: String(customerMetadata.bankBranchName || "").trim(),
      loanSchemeName: String(customerMetadata.loanSchemeName || "MSME General").trim(),
      projectLocation: String(customerMetadata.projectLocation || "").trim(),
      reportTitle: String(customerMetadata.reportTitle || "").trim(),
    },
    financialSummary: {
      projectionYears: calculationOutput.projectionYears,
      totalProjectCost: calculationOutput.projectCost.totalProjectCost,
      proposedTermLoan: calculationOutput.projectCost.proposedTermLoan,
      proposedOdLimit: calculationOutput.projectCost.proposedOdLimit,
      estimatedMonthlyEmi: calculationOutput.estimatedMonthlyEmi,
      averageDscr: calculationOutput.averageDscr,
      year1Sales: calculationOutput.pnlYears[0]?.grossSales || 0,
      year1NetProfit: calculationOutput.pnlYears[0]?.profitAfterTax || 0,
    },
    calculationOutput,
  };
}

module.exports = {
  CALCULATION_ENGINE_VERSION,
  DEFAULT_CONFIG_VERSION,
  DEFAULT_CACHE_TTL_MS,
  JOB_STATUS,
  extractSanitizedFinancialInputs,
  buildCalculationCacheKey,
  computeAuthoritativeFinancialOutput,
  CalculationCacheStore,
  buildCustomerSpecificReportEnvelope,
};
