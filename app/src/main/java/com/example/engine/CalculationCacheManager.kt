package com.example.engine

import androidx.compose.runtime.Immutable
import com.example.model.ProjectInput
import com.example.model.ProjectReportOutput
import kotlinx.coroutines.CompletableDeferred
import java.security.MessageDigest
import java.util.LinkedHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.round

/**
 * Snapshot of Calculation Cache performance telemetry (Admin-only visibility).
 */
@Immutable
data class CalculationCacheSnapshot(
    val hits: Long = 0L,
    val misses: Long = 0L,
    val coalescedHits: Long = 0L,
    val evictions: Long = 0L,
    val expirations: Long = 0L,
    val manualClears: Long = 0L,
    val activeEntries: Int = 0,
    val maxEntries: Int = 64,
    val hitRatePct: Double = 0.0,
    val engineVersion: String = CalculationCacheManager.ENGINE_VERSION,
    val configVersion: String = CalculationCacheManager.DEFAULT_CONFIG_VERSION,
    val lastClearedAtMs: Long = 0L
)

/**
 * High-performance Calculation Cache Engine for Project Pro.
 *
 * Design Guarantees:
 * 1. Zero PII in cache keys or stored base calculation outputs: customer name, business name,
 *    address, bank details, PAN/GST/Udyam, and notes are stripped before hashing.
 * 2. Deterministic SHA-256 keys cover all financial inputs, interest rates, tenure, moratorium,
 *    depreciation, tax, MPBF/working capital assumptions, engine version, and config version.
 * 3. LRU + TTL automatic expiration and formula/config version invalidation.
 * 4. Single-flight coalescing deduplicates concurrent identical calculation requests.
 * 5. Never shares customer-specific formatted reports — every consumer hydrates its own
 *    customer metadata freshly via [FinancialEngine.refreshMetadataOnly].
 */
object CalculationCacheManager {

    const val ENGINE_VERSION = "2026.05.v2"
    const val DEFAULT_CONFIG_VERSION = "cfg-v1"
    private const val MAX_ENTRIES = 64
    private const val DEFAULT_TTL_MS = 24L * 60L * 60L * 1000L // 24 hours

    private data class CacheEntry(
        val cacheKey: String,
        val engineVersion: String,
        val configVersion: String,
        val createdAtMs: Long,
        @Volatile var lastAccessedAtMs: Long,
        val expiresAtMs: Long,
        val sanitizedOutput: ProjectReportOutput
    )

    @Volatile
    private var currentEngineVersion: String = ENGINE_VERSION

    @Volatile
    private var currentConfigVersion: String = DEFAULT_CONFIG_VERSION

    @Volatile
    private var ttlMs: Long = DEFAULT_TTL_MS

    private val lock = Any()
    private val lruCache = object : LinkedHashMap<String, CacheEntry>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean {
            val shouldEvict = size > MAX_ENTRIES
            if (shouldEvict) evictions.incrementAndGet()
            return shouldEvict
        }
    }

    private val inFlightAsync = ConcurrentHashMap<String, CompletableDeferred<ProjectReportOutput>>()

    private val hits = AtomicLong(0L)
    private val misses = AtomicLong(0L)
    private val coalescedHits = AtomicLong(0L)
    private val evictions = AtomicLong(0L)
    private val expirations = AtomicLong(0L)
    private val manualClears = AtomicLong(0L)
    private val lastClearedAtMs = AtomicLong(0L)

    /**
     * Strips all personal/identifying fields from a [ProjectInput] so cached base outputs
     * never retain any customer's name, business details, address, KYC, or bank details.
     */
    fun stripPiiForSharedCalculation(input: ProjectInput): ProjectInput = input.copy(
        applicantBusinessName = "",
        proprietorName = "",
        businessAddress = "",
        mobileNumber = "",
        reportTitle = "",
        submittedToBank = "",
        bankBranchName = "",
        projectLocation = "",
        reportPreparedDate = "",
        emailAddress = "",
        panNumber = "",
        gstNumber = "",
        udyamNumber = "",
        promoterQualification = "",
        existingLoan = input.existingLoan.copy(bankName = ""),
        machineryQuotations = emptyList(),
        disabledPdfSections = emptySet(),
        projectDetails = com.example.model.ProjectDetailsInput(),
        customFixedAssets = input.customFixedAssets.mapIndexed { idx, item ->
            item.copy(id = "asset_$idx", name = "")
        },
        productPricingItems = input.productPricingItems.mapIndexed { idx, item ->
            item.copy(id = "prod_$idx", name = "")
        },
        customMachineryList = input.customMachineryList?.mapIndexed { idx, item ->
            item.copy(name = "Machine_${idx + 1}", specification = "")
        }
    )

    /**
     * Produces a deterministic SHA-256 calculation cache key strictly from numeric financial
     * assumptions, active engine version, and active config version (zero PII).
     */
    fun buildCanonicalCacheKey(
        input: ProjectInput,
        customIndustryRates: Map<String, Pair<Double, Double>> = emptyMap(),
        engineVersion: String = currentEngineVersion,
        configVersion: String = currentConfigVersion
    ): String {
        val sb = StringBuilder(512)
        fun appendNum(label: String, v: Double?) {
            sb.append(label).append('=')
            if (v == null) sb.append("null") else sb.append(round(v * 10_000.0) / 10_000.0)
            sb.append('|')
        }
        sb.append("ev=").append(engineVersion).append('|')
        sb.append("cv=").append(configVersion).append('|')
        sb.append("ind=").append(input.industryId.trim().lowercase()).append('|')
        sb.append("lt=").append(input.loanType.name).append('|')
        appendNum("loan", input.loanAmountRequired)
        appendNum("split", input.termLoanSplitPct)
        appendNum("ctl", input.customTermLoanAmount)
        sb.append("defR=").append(input.useDefaultInterestRate).append('|')
        appendNum("tlR", input.manualInterestRate)
        appendNum("odR", input.manualOdInterestRate)
        sb.append("ten=").append(input.loanTenureYears).append('|')
        sb.append("mor=").append(input.moratoriumMonths).append('|')
        appendNum("mar", input.promoterContributionPct)
        appendNum("pcO", input.customProjectCostOverride)
        appendNum("wcO", input.customWorkingCapitalOverride)
        appendNum("mcO", input.machineryCostOverride)
        appendNum("c1", input.capacityYear1Pct)
        appendNum("c2", input.capacityYear2Pct)
        appendNum("c3", input.capacityYear3Pct)
        appendNum("c4", input.capacityYear4Pct)
        appendNum("c5", input.capacityYear5Pct)
        appendNum("y1S", input.estimatedYear1SalesOverride)
        appendNum("gr", input.annualSalesPriceGrowthPct)
        appendNum("rm", input.rawMaterialPctOfSales)
        appendNum("sal", input.staffSalaryPctOfSales)
        appendNum("pow", input.powerUtilitiesPctOfSales)
        appendNum("rent", input.rentAdminPctOfSales)
        appendNum("sell", input.sellingMiscPctOfSales)
        appendNum("invD", input.inventoryDays)
        appendNum("recD", input.receivableDays)
        appendNum("payD", input.payableDays)
        appendNum("odU", input.odUtilizationPct)
        appendNum("dep", input.depreciationRatePct)
        appendNum("tax", input.taxRatePct)
        appendNum("drw", input.proprietorDrawingsPct)
        sb.append("mpbf=").append(input.mpbfMethod.name).append('|')
        appendNum("stM", input.stockMarginPct)
        appendNum("dbM", input.debtorMarginPct)

        // Existing loan numeric assumptions (excludes bankName)
        val ex = input.existingLoan
        sb.append("ex=").append(ex.hasExistingLoan).append('|')
        if (ex.hasExistingLoan) {
            appendNum("exTl", ex.existingTermLoanBalance)
            appendNum("exTlR", ex.existingTermLoanRate)
            sb.append("exTlY=").append(ex.existingTermLoanRemainingYears).append('|')
            appendNum("exOd", ex.existingOdLimit)
            appendNum("exOdU", ex.existingOdUtilizedPct)
            appendNum("exOdR", ex.existingOdRate)
        }

        // Subsidy assumptions
        val sub = input.subsidyConfig
        sb.append("sub=").append(sub.scheme.name).append(':').append(sub.category.name)
            .append(':').append(sub.lockInYears).append('|')
        appendNum("subPct", sub.subsidyPct)

        // Historical financial actuals (numeric only)
        sb.append("hist=").append(input.includeHistoricalYears).append('|')
        if (input.includeHistoricalYears) {
            input.historicalYearOverrides.forEach { h ->
                sb.append(h.label).append(':').append(h.isProvisional).append(':')
                appendNum("s", h.grossSales)
                appendNum("rm", h.rawMaterialCost)
                appendNum("op", h.operatingExpenses)
                appendNum("d", h.depreciation)
                appendNum("i", h.interest)
                appendNum("tx", h.incomeTax)
                appendNum("fa", h.netFixedAssets)
                appendNum("inv", h.inventory)
                appendNum("rec", h.receivables)
                appendNum("cb", h.cashAndBank)
                appendNum("nw", h.netWorth)
                appendNum("tl", h.termLoanBalance)
                appendNum("od", h.shortTermBankBorrowing)
                appendNum("cr", h.sundryCreditors)
            }
        }

        // Custom fixed assets (category + numeric cost + depreciation only)
        input.customFixedAssets
            .filter { it.cost > 0.0 }
            .sortedWith(compareBy({ it.category.lowercase() }, { it.cost }))
            .forEach { fa ->
                sb.append("fa:").append(fa.category.trim().lowercase()).append(':')
                appendNum("c", fa.cost)
                appendNum("dr", fa.depreciationRatePct)
            }

        // Product pricing economics (numeric only)
        input.productPricingItems
            .filter { it.sellingPricePerUnit > 0.0 && it.annualCapacityUnits > 0.0 }
            .forEach { p ->
                appendNum("sp", p.sellingPricePerUnit)
                appendNum("ac", p.annualCapacityUnits)
                appendNum("yu", p.year1UtilizationPct)
            }

        // Custom machinery costs (numeric only)
        input.customMachineryList?.forEach { m ->
            appendNum("mq", m.quantity.toDouble())
            appendNum("mc", m.unitCost)
        }

        // Custom industry rates (sorted deterministically)
        customIndustryRates.keys.sorted().forEach { k ->
            val pair = customIndustryRates[k]
            if (pair != null) {
                sb.append("ir:").append(k).append(':')
                appendNum("t", pair.first)
                appendNum("o", pair.second)
            }
        }

        val digest = MessageDigest.getInstance("SHA-256")
            .digest(sb.toString().toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        val cleanVersion = engineVersion.replace(Regex("[^a-zA-Z0-9]"), "")
        return "calc_${cleanVersion}_${hex.take(32)}"
    }

    /**
     * Synchronous lookup / compute (used by [FinancialEngine.generate]).
     */
    fun getOrComputeSync(
        input: ProjectInput,
        customIndustryRates: Map<String, Pair<Double, Double>>,
        nowMs: Long = System.currentTimeMillis(),
        compute: (ProjectInput) -> ProjectReportOutput
    ): Pair<ProjectReportOutput, Boolean> {
        val key = buildCanonicalCacheKey(input, customIndustryRates)
        val cached = lookupValidEntry(key, nowMs)
        if (cached != null) {
            return cached.sanitizedOutput to true
        }
        misses.incrementAndGet()
        val sanitizedInput = stripPiiForSharedCalculation(input)
        val computed = compute(sanitizedInput)
        putEntry(key, computed, nowMs)
        return computed to false
    }

    /**
     * Asynchronous single-flight lookup / compute for concurrent report generation jobs.
     * Simultaneous identical financial requests share one execution instead of recomputing.
     */
    suspend fun getOrComputeCoalesced(
        input: ProjectInput,
        customIndustryRates: Map<String, Pair<Double, Double>>,
        nowMs: Long = System.currentTimeMillis(),
        compute: suspend (ProjectInput) -> ProjectReportOutput
    ): Pair<ProjectReportOutput, Boolean> {
        val key = buildCanonicalCacheKey(input, customIndustryRates)
        val cached = lookupValidEntry(key, nowMs)
        if (cached != null) {
            return cached.sanitizedOutput to true
        }

        val newDeferred = CompletableDeferred<ProjectReportOutput>()
        val existingDeferred = inFlightAsync.putIfAbsent(key, newDeferred)
        if (existingDeferred != null) {
            coalescedHits.incrementAndGet()
            return existingDeferred.await() to true
        }

        misses.incrementAndGet()
        return try {
            val sanitizedInput = stripPiiForSharedCalculation(input)
            val computed = compute(sanitizedInput)
            putEntry(key, computed, nowMs)
            newDeferred.complete(computed)
            computed to false
        } catch (t: Throwable) {
            newDeferred.completeExceptionally(t)
            throw t
        } finally {
            inFlightAsync.remove(key, newDeferred)
        }
    }

    private fun lookupValidEntry(key: String, nowMs: Long): CacheEntry? = synchronized(lock) {
        val entry = lruCache[key] ?: return@synchronized null
        val isValid = entry.engineVersion == currentEngineVersion &&
            entry.configVersion == currentConfigVersion &&
            entry.expiresAtMs > nowMs
        if (isValid) {
            entry.lastAccessedAtMs = nowMs
            hits.incrementAndGet()
            entry
        } else {
            lruCache.remove(key)
            expirations.incrementAndGet()
            null
        }
    }

    private fun putEntry(key: String, output: ProjectReportOutput, nowMs: Long) = synchronized(lock) {
        lruCache[key] = CacheEntry(
            cacheKey = key,
            engineVersion = currentEngineVersion,
            configVersion = currentConfigVersion,
            createdAtMs = nowMs,
            lastAccessedAtMs = nowMs,
            expiresAtMs = nowMs + ttlMs,
            sanitizedOutput = output
        )
    }

    fun updateVersions(
        engineVersion: String = currentEngineVersion,
        configVersion: String = currentConfigVersion
    ): Boolean = synchronized(lock) {
        val changed = engineVersion != currentEngineVersion || configVersion != currentConfigVersion
        if (changed) {
            currentEngineVersion = engineVersion
            currentConfigVersion = configVersion
            lruCache.clear()
        }
        changed
    }

    fun setTtlForTesting(newTtlMs: Long) {
        ttlMs = newTtlMs.coerceAtLeast(1L)
    }

    fun clear(nowMs: Long = System.currentTimeMillis()): Int = synchronized(lock) {
        val count = lruCache.size
        lruCache.clear()
        manualClears.incrementAndGet()
        lastClearedAtMs.set(nowMs)
        count
    }

    fun resetForTesting() = synchronized(lock) {
        lruCache.clear()
        inFlightAsync.clear()
        currentEngineVersion = ENGINE_VERSION
        currentConfigVersion = DEFAULT_CONFIG_VERSION
        ttlMs = DEFAULT_TTL_MS
        hits.set(0L)
        misses.set(0L)
        coalescedHits.set(0L)
        evictions.set(0L)
        expirations.set(0L)
        manualClears.set(0L)
        lastClearedAtMs.set(0L)
    }

    fun snapshot(nowMs: Long = System.currentTimeMillis()): CalculationCacheSnapshot = synchronized(lock) {
        val iter = lruCache.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next().value
            if (e.expiresAtMs <= nowMs ||
                e.engineVersion != currentEngineVersion ||
                e.configVersion != currentConfigVersion
            ) {
                iter.remove()
                expirations.incrementAndGet()
            }
        }
        val h = hits.get()
        val c = coalescedHits.get()
        val m = misses.get()
        val total = h + c + m
        val rate = if (total > 0L) round(((h + c).toDouble() / total.toDouble()) * 10000.0) / 100.0 else 0.0
        CalculationCacheSnapshot(
            hits = h,
            misses = m,
            coalescedHits = c,
            evictions = evictions.get(),
            expirations = expirations.get(),
            manualClears = manualClears.get(),
            activeEntries = lruCache.size,
            maxEntries = MAX_ENTRIES,
            hitRatePct = rate,
            engineVersion = currentEngineVersion,
            configVersion = currentConfigVersion,
            lastClearedAtMs = lastClearedAtMs.get()
        )
    }
}
