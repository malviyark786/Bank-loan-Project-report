package com.example.jobs

import com.example.model.ProjectInput
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class SubmittedBackendJob(
    val jobId: String,
    val status: ReportJobStatus,
    val progressPct: Int,
    val stageLabel: String,
    val estimatedSecondsRemaining: Int?,
    val retryCount: Int,
    val errorMessage: String
)

/**
 * Authenticated HTTP client for the Project Pro Backend Calculation & Async Report Job Engine.
 *
 * Implements automatic bounded exponential-backoff retry on transient 5xx/network errors
 * using the exact same [idempotencyKey] so retries never trigger duplicate work or charges.
 */
class ReportJobBackendService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private suspend fun getFirebaseIdToken(): String? {
        val user = Firebase.auth.currentUser ?: return null
        return runCatching { user.getIdToken(false).await().token }.getOrNull()
    }

    /**
     * Submits a report generation job asynchronously and returns the assigned jobId immediately.
     * Automatically retries temporary server/network failures up to 3 times with backoff.
     */
    suspend fun submitReportJob(
        apiBaseUrl: String,
        reportId: String,
        reportFormat: String,
        idempotencyKey: String,
        input: ProjectInput,
        customIndustryRates: Map<String, Pair<Double, Double>>
    ): Result<SubmittedBackendJob> = withContext(Dispatchers.IO) {
        val cleanBase = apiBaseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Backend URL not configured"))
        }
        val token = getFirebaseIdToken()
            ?: return@withContext Result.failure(IllegalStateException("Sign in required"))

        val payload = buildJobRequestJson(
            reportId = reportId,
            reportFormat = reportFormat,
            idempotencyKey = idempotencyKey,
            input = input,
            customIndustryRates = customIndustryRates
        )

        executeWithTransientRetry {
            val req = Request.Builder()
                .url("$cleanBase/api/reports/jobs")
                .addHeader("Authorization", "Bearer $token")
                .addHeader("X-Idempotency-Key", idempotencyKey)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.code >= 500) {
                    throw TransientServerException("Temporary server error (${resp.code})")
                }
                if (!resp.isSuccessful) {
                    val msg = runCatching { JSONObject(raw).optString("error") }
                        .getOrNull().orEmpty().ifBlank { "Request could not be accepted (${resp.code})" }
                    throw IllegalStateException(msg)
                }
                parseSubmittedJob(JSONObject(raw))
            }
        }
    }

    /**
     * Polls an existing report generation job status by jobId.
     */
    suspend fun pollReportJob(
        apiBaseUrl: String,
        jobId: String
    ): Result<SubmittedBackendJob> = withContext(Dispatchers.IO) {
        val cleanBase = apiBaseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Backend URL not configured"))
        }
        val token = getFirebaseIdToken()
            ?: return@withContext Result.failure(IllegalStateException("Sign in required"))

        executeWithTransientRetry {
            val req = Request.Builder()
                .url("$cleanBase/api/reports/jobs/$jobId")
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.code >= 500) {
                    throw TransientServerException("Temporary status check error (${resp.code})")
                }
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Unable to check report status (${resp.code})")
                }
                parseSubmittedJob(JSONObject(raw))
            }
        }
    }

    /**
     * Safely retries a failed report job on the backend without creating duplicate charges.
     */
    suspend fun retryReportJob(
        apiBaseUrl: String,
        jobId: String
    ): Result<SubmittedBackendJob> = withContext(Dispatchers.IO) {
        val cleanBase = apiBaseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Backend URL not configured"))
        }
        val token = getFirebaseIdToken()
            ?: return@withContext Result.failure(IllegalStateException("Sign in required"))

        executeWithTransientRetry {
            val req = Request.Builder()
                .url("$cleanBase/api/reports/jobs/$jobId/retry")
                .addHeader("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.code >= 500) {
                    throw TransientServerException("Temporary retry error (${resp.code})")
                }
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Unable to retry report generation (${resp.code})")
                }
                parseSubmittedJob(JSONObject(raw))
            }
        }
    }

    /**
     * Admin-only manual backend calculation cache clear.
     */
    suspend fun adminClearBackendCache(
        apiBaseUrl: String,
        nextConfigVersion: String? = null
    ): Result<CalculationCacheStatsRecord> = withContext(Dispatchers.IO) {
        val cleanBase = apiBaseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Backend URL not configured"))
        }
        val token = getFirebaseIdToken()
            ?: return@withContext Result.failure(IllegalStateException("Admin sign-in required"))

        runCatching {
            val bodyJson = JSONObject().apply {
                if (!nextConfigVersion.isNullOrBlank()) put("nextConfigVersion", nextConfigVersion.trim())
            }
            val req = Request.Builder()
                .url("$cleanBase/api/reports/cache/clear")
                .addHeader("Authorization", "Bearer $token")
                .post(bodyJson.toString().toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Cache clear failed (${resp.code})")
                }
                val statsObj = JSONObject(raw).optJSONObject("stats") ?: JSONObject()
                CalculationCacheStatsRecord(
                    hits = statsObj.optLong("hits", 0L),
                    misses = statsObj.optLong("misses", 0L),
                    coalescedHits = statsObj.optLong("coalescedHits", 0L),
                    evictions = statsObj.optLong("evictions", 0L),
                    expirations = statsObj.optLong("expirations", 0L),
                    manualClears = statsObj.optLong("manualClears", 0L),
                    activeEntries = statsObj.optInt("activeEntries", 0),
                    hitRatePct = statsObj.optDouble("hitRatePct", 0.0),
                    engineVersion = statsObj.optString("engineVersion", "2026.05.v2"),
                    configVersion = statsObj.optString("configVersion", "cfg-v1")
                )
            }
        }
    }

    private class TransientServerException(message: String) : IOException(message)

    private suspend fun <T> executeWithTransientRetry(
        maxAttempts: Int = 3,
        initialBackoffMs: Long = 350L,
        block: () -> T
    ): Result<T> {
        var attempt = 0
        var backoffMs = initialBackoffMs
        var lastError: Throwable? = null
        while (attempt < maxAttempts) {
            try {
                return Result.success(block())
            } catch (e: IOException) {
                lastError = e
                attempt++
                if (attempt < maxAttempts) {
                    delay(backoffMs)
                    backoffMs *= 2
                }
            } catch (e: Throwable) {
                return Result.failure(e)
            }
        }
        return Result.failure(lastError ?: IOException("Network request failed after retries"))
    }

    private fun parseSubmittedJob(obj: JSONObject): SubmittedBackendJob = SubmittedBackendJob(
        jobId = obj.optString("jobId", ""),
        status = ReportJobStatus.fromCode(obj.optString("status", "QUEUED")),
        progressPct = obj.optInt("progressPct", 0).coerceIn(0, 100),
        stageLabel = obj.optString("stageLabel", "Preparing report"),
        estimatedSecondsRemaining = if (obj.has("estimatedSecondsRemaining") && !obj.isNull("estimatedSecondsRemaining")) {
            obj.optInt("estimatedSecondsRemaining", 0).takeIf { it > 0 }
        } else null,
        retryCount = obj.optInt("retryCount", 0),
        errorMessage = obj.optString("errorMessage", "")
    )

    private fun buildJobRequestJson(
        reportId: String,
        reportFormat: String,
        idempotencyKey: String,
        input: ProjectInput,
        customIndustryRates: Map<String, Pair<Double, Double>>
    ): JSONObject {
        val financials = JSONObject().apply {
            put("industryId", input.industryId)
            put("loanAmountRequired", input.loanAmountRequired)
            put("loanType", input.loanType.name)
            put("termLoanSplitPct", input.termLoanSplitPct)
            if (input.customTermLoanAmount != null) put("customTermLoanAmount", input.customTermLoanAmount)
            put("useDefaultInterestRate", input.useDefaultInterestRate)
            put("manualInterestRate", input.manualInterestRate)
            put("manualOdInterestRate", input.manualOdInterestRate)
            put("loanTenureYears", input.loanTenureYears)
            put("moratoriumMonths", input.moratoriumMonths)
            put("promoterContributionPct", input.promoterContributionPct)
            if (input.customProjectCostOverride != null) put("customProjectCostOverride", input.customProjectCostOverride)
            if (input.customWorkingCapitalOverride != null) put("customWorkingCapitalOverride", input.customWorkingCapitalOverride)
            if (input.machineryCostOverride != null) put("machineryCostOverride", input.machineryCostOverride)
            put("capacityYear1Pct", input.capacityYear1Pct)
            put("capacityYear2Pct", input.capacityYear2Pct)
            put("capacityYear3Pct", input.capacityYear3Pct)
            put("capacityYear4Pct", input.capacityYear4Pct)
            put("capacityYear5Pct", input.capacityYear5Pct)
            if (input.estimatedYear1SalesOverride != null) put("estimatedYear1SalesOverride", input.estimatedYear1SalesOverride)
            put("annualSalesPriceGrowthPct", input.annualSalesPriceGrowthPct)
            put("rawMaterialPctOfSales", input.rawMaterialPctOfSales)
            put("staffSalaryPctOfSales", input.staffSalaryPctOfSales)
            put("powerUtilitiesPctOfSales", input.powerUtilitiesPctOfSales)
            put("rentAdminPctOfSales", input.rentAdminPctOfSales)
            put("sellingMiscPctOfSales", input.sellingMiscPctOfSales)
            put("inventoryDays", input.inventoryDays)
            put("receivableDays", input.receivableDays)
            put("payableDays", input.payableDays)
            put("odUtilizationPct", input.odUtilizationPct)
            put("depreciationRatePct", input.depreciationRatePct)
            put("taxRatePct", input.taxRatePct)
            put("proprietorDrawingsPct", input.proprietorDrawingsPct)
            put("mpbfMethod", input.mpbfMethod.name)
            put("stockMarginPct", input.stockMarginPct)
            put("debtorMarginPct", input.debtorMarginPct)
            put("existingLoan", JSONObject().apply {
                put("hasExistingLoan", input.existingLoan.hasExistingLoan)
                put("existingTermLoanBalance", input.existingLoan.existingTermLoanBalance)
                put("existingTermLoanRate", input.existingLoan.existingTermLoanRate)
                put("existingTermLoanRemainingYears", input.existingLoan.existingTermLoanRemainingYears)
                put("existingOdLimit", input.existingLoan.existingOdLimit)
                put("existingOdUtilizedPct", input.existingLoan.existingOdUtilizedPct)
                put("existingOdRate", input.existingLoan.existingOdRate)
            })
            put("subsidyConfig", JSONObject().apply {
                put("scheme", input.subsidyConfig.scheme.name)
                put("category", input.subsidyConfig.category.name)
                put("subsidyPct", input.subsidyConfig.subsidyPct)
                put("lockInYears", input.subsidyConfig.lockInYears)
            })
            put("includeHistoricalYears", input.includeHistoricalYears)
            put("customFixedAssets", JSONArray().apply {
                input.customFixedAssets.filter { it.cost > 0.0 }.forEach { fa ->
                    put(JSONObject().apply {
                        put("category", fa.category)
                        put("cost", fa.cost)
                        put("depreciationRatePct", fa.depreciationRatePct)
                    })
                }
            })
            put("productPricingItems", JSONArray().apply {
                input.productPricingItems.forEach { p ->
                    put(JSONObject().apply {
                        put("sellingPricePerUnit", p.sellingPricePerUnit)
                        put("annualCapacityUnits", p.annualCapacityUnits)
                        put("year1UtilizationPct", p.year1UtilizationPct)
                    })
                }
            })
        }

        val ratesJson = JSONObject().apply {
            customIndustryRates.forEach { (id, pair) ->
                put(id, JSONObject().apply {
                    put("tl", pair.first)
                    put("od", pair.second)
                })
            }
        }

        // Customer metadata is kept strictly separate from financial inputs so the backend
        // NEVER mixes PII into calculation cache keys or cached numeric results.
        val customerMetadata = JSONObject().apply {
            put("applicantBusinessName", input.applicantBusinessName)
            put("proprietorName", input.proprietorName)
            put("businessAddress", input.businessAddress)
            put("submittedToBank", input.submittedToBank)
            put("bankBranchName", input.bankBranchName)
            put("loanSchemeName", input.loanSchemeName)
            put("projectLocation", input.projectLocation)
            put("reportTitle", input.reportTitle)
        }

        return JSONObject().apply {
            put("reportId", reportId)
            put("reportFormat", reportFormat)
            put("idempotencyKey", idempotencyKey)
            put("financialInput", financials)
            put("customIndustryRates", ratesJson)
            put("customerMetadata", customerMetadata)
        }
    }
}
