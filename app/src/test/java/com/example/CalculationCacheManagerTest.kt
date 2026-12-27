package com.example

import com.example.engine.CalculationCacheManager
import com.example.engine.FinancialDefaultSetup
import com.example.engine.FinancialEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class CalculationCacheManagerTest {

    @Before
    fun setUp() {
        CalculationCacheManager.resetForTesting()
    }

    @After
    fun tearDown() {
        CalculationCacheManager.resetForTesting()
    }

    @Test
    fun identicalFinancialInputsDifferentCustomersShareCacheKeyWithZeroPiiLeak() {
        val base = FinancialDefaultSetup.defaultNewProject()
        val customerA = base.copy(
            applicantBusinessName = "Alpha Agro Mills Pvt Ltd",
            proprietorName = "Rajesh Sharma",
            businessAddress = "Plot 12, Industrial Area, Jaipur",
            mobileNumber = "9876543210",
            emailAddress = "alpha@example.com",
            panNumber = "ABCDE1234F",
            gstNumber = "08ABCDE1234F1Z5",
            submittedToBank = "State Bank of India",
            bankBranchName = "MI Road Jaipur"
        )
        val customerB = base.copy(
            applicantBusinessName = "Zeta Foods Enterprise",
            proprietorName = "Meera Nair",
            businessAddress = "44 MG Road, Kochi",
            mobileNumber = "9123456789",
            emailAddress = "zeta@example.com",
            panNumber = "WXYZP9876K",
            gstNumber = "32WXYZP9876K1Z2",
            submittedToBank = "HDFC Bank",
            bankBranchName = "Ernakulam Main"
        )

        val keyA = CalculationCacheManager.buildCanonicalCacheKey(customerA)
        val keyB = CalculationCacheManager.buildCanonicalCacheKey(customerB)
        assertEquals("PII differences must not alter cache key", keyA, keyB)

        val reportA = FinancialEngine.generate(customerA)
        val reportB = FinancialEngine.generate(customerB)

        // Verify cache hit occurred on Customer B
        val stats = CalculationCacheManager.snapshot()
        assertEquals(1L, stats.misses)
        assertEquals(1L, stats.hits)

        // Verify strict customer isolation: Customer B's report contains ONLY Customer B's metadata
        assertEquals("Zeta Foods Enterprise", reportB.input.applicantBusinessName)
        assertEquals("Meera Nair", reportB.input.proprietorName)
        assertEquals("HDFC Bank", reportB.input.submittedToBank)
        assertTrue(reportB.defaultSections.none { it.narrative.contains("Alpha Agro") })
        assertTrue(reportB.defaultSections.none { it.narrative.contains("Rajesh Sharma") })

        // Verify mathematical parity
        assertEquals(reportA.projectCost.totalProjectCost, reportB.projectCost.totalProjectCost, 0.01)
        assertEquals(reportA.averageDscr ?: 0.0, reportB.averageDscr ?: 0.0, 0.0001)
    }

    @Test
    fun cacheKeyChangesWhenAnyFinancialInputOrVersionChanges() {
        val base = FinancialDefaultSetup.defaultNewProject()
        val baseKey = CalculationCacheManager.buildCanonicalCacheKey(base)

        val diffLoan = CalculationCacheManager.buildCanonicalCacheKey(base.copy(loanAmountRequired = base.loanAmountRequired + 250_000.0))
        val diffRate = CalculationCacheManager.buildCanonicalCacheKey(base.copy(useDefaultInterestRate = false, manualInterestRate = 12.75))
        val diffTenure = CalculationCacheManager.buildCanonicalCacheKey(base.copy(loanTenureYears = base.loanTenureYears + 1))
        val diffDep = CalculationCacheManager.buildCanonicalCacheKey(base.copy(depreciationRatePct = base.depreciationRatePct + 5.0))
        val diffTax = CalculationCacheManager.buildCanonicalCacheKey(base.copy(taxRatePct = base.taxRatePct + 2.0))
        val diffEngine = CalculationCacheManager.buildCanonicalCacheKey(base, engineVersion = "2026.06.v3")
        val diffConfig = CalculationCacheManager.buildCanonicalCacheKey(base, configVersion = "cfg-v2")

        assertNotEquals(baseKey, diffLoan)
        assertNotEquals(baseKey, diffRate)
        assertNotEquals(baseKey, diffTenure)
        assertNotEquals(baseKey, diffDep)
        assertNotEquals(baseKey, diffTax)
        assertNotEquals(baseKey, diffEngine)
        assertNotEquals(baseKey, diffConfig)
    }

    @Test
    fun singleFlightCoalescingDeduplicatesConcurrentIdenticalCalculations() = runBlocking {
        val base = FinancialDefaultSetup.defaultNewProject()
        val sampleOutput = FinancialEngine.generate(base)
        CalculationCacheManager.resetForTesting()
        val computeCount = AtomicInteger(0)

        val results = (1..10).map { idx ->
            async(Dispatchers.Default) {
                CalculationCacheManager.getOrComputeCoalesced(
                    input = base.copy(applicantBusinessName = "Customer $idx"),
                    customIndustryRates = emptyMap()
                ) {
                    computeCount.incrementAndGet()
                    delay(80L)
                    sampleOutput
                }
            }
        }.awaitAll()

        assertEquals(10, results.size)
        assertEquals("Concurrent identical requests must execute core calculation only once", 1, computeCount.get())

        val stats = CalculationCacheManager.snapshot()
        assertEquals(1L, stats.misses)
        assertEquals(9L, stats.coalescedHits + stats.hits)
    }

    @Test
    fun ttlExpirationVersionBumpAndManualClearInvalidateEntries() {
        val base = FinancialDefaultSetup.defaultNewProject()
        val sampleOutput = FinancialEngine.generate(base)
        CalculationCacheManager.resetForTesting()
        CalculationCacheManager.setTtlForTesting(100L)

        val t0 = 1_000_000L
        val (_, hit1) = CalculationCacheManager.getOrComputeSync(base, emptyMap(), nowMs = t0) {
            sampleOutput
        }
        assertFalse(hit1)

        val (_, hit2) = CalculationCacheManager.getOrComputeSync(base, emptyMap(), nowMs = t0 + 50L) {
            sampleOutput
        }
        assertTrue(hit2)

        // Past TTL -> expired, recomputes
        val (_, hit3) = CalculationCacheManager.getOrComputeSync(base, emptyMap(), nowMs = t0 + 250L) {
            sampleOutput
        }
        assertFalse(hit3)

        // Version bump invalidates active cache
        CalculationCacheManager.setTtlForTesting(60_000L)
        assertTrue(CalculationCacheManager.updateVersions(configVersion = "cfg-v2"))
        assertEquals(0, CalculationCacheManager.snapshot().activeEntries)

        // Repopulate and manually clear
        FinancialEngine.generate(base)
        assertEquals(1, CalculationCacheManager.snapshot().activeEntries)
        val cleared = CalculationCacheManager.clear()
        assertEquals(1, cleared)
        assertEquals(0, CalculationCacheManager.snapshot().activeEntries)
        assertEquals(1L, CalculationCacheManager.snapshot().manualClears)
    }
}
