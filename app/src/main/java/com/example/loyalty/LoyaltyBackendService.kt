package com.example.loyalty

import com.example.billing.GatewayMode
import com.example.billing.PricingConfig
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Trusted HTTPS client for Project Pro Loyalty Membership backend operations.
 *
 * SECURITY ARCHITECTURE:
 * - Always authenticates requests using the signed-in user's Firebase ID token.
 * - When an HTTPS verification server URL is configured (mandatory in LIVE mode),
 *   ALL discount quotes, report eligibility counts, renewals, referral registrations,
 *   and admin status changes execute strictly on the trusted backend server.
 * - Never trusts client-modified discount rates or report counters in LIVE mode.
 */
class LoyaltyBackendService(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun isValidHttpsEndpoint(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("https://", ignoreCase = true) && trimmed.length > 10
    }

    private suspend fun getFirebaseIdToken(): String? = try {
        FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
    } catch (_: Exception) {
        null
    }

    suspend fun fetchDiscountQuote(
        pricingConfig: PricingConfig,
        eligibleReportChargeInr: Double,
        addOnChargeInr: Double,
        alreadyPaidCreditInr: Double,
        couponCode: String,
        cachedMembership: LoyaltyMembershipRecord?,
        settings: MembershipSettingsRecord
    ): Result<LoyaltyPricingQuote> = withContext(Dispatchers.IO) {
        val baseUrl = pricingConfig.verificationApiBaseUrl.trim().trimEnd('/')
        val isLive = GatewayMode.fromCode(pricingConfig.gatewayMode) == GatewayMode.LIVE

        if (isValidHttpsEndpoint(baseUrl)) {
            return@withContext try {
                val token = getFirebaseIdToken()
                    ?: return@withContext Result.failure(IllegalStateException("User session expired. Please sign in again."))
                val payload = JSONObject().apply {
                    put("eligibleReportChargeInr", eligibleReportChargeInr)
                    put("addOnChargeInr", addOnChargeInr)
                    put("alreadyPaidCreditInr", alreadyPaidCreditInr)
                    put("couponCode", couponCode.trim().uppercase())
                }
                val request = Request.Builder()
                    .url("$baseUrl/api/loyalty/quote")
                    .header("Authorization", "Bearer $token")
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()
                httpClient.newCall(request).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException("Backend loyalty quote failed (HTTP ${resp.code}).")
                        )
                    }
                    val json = JSONObject(body)
                    Result.success(
                        LoyaltyPricingQuote(
                            membershipId = json.optString("membershipId", ""),
                            membershipStatus = MembershipStatus.fromCode(json.optString("membershipStatus", "NOT_QUALIFIED")),
                            originalPriceInr = json.optDouble("originalPriceInr", eligibleReportChargeInr + addOnChargeInr),
                            eligibleReportChargeInr = json.optDouble("eligibleReportChargeInr", eligibleReportChargeInr),
                            addOnChargeInr = json.optDouble("addOnChargeInr", addOnChargeInr),
                            discountPct = json.optInt("discountPct", 0),
                            discountAmountInr = json.optDouble("discountAmountInr", 0.0),
                            taxRatePct = json.optDouble("taxRatePct", settings.taxRatePct),
                            taxAmountInr = json.optDouble("taxAmountInr", 0.0),
                            discountAppliedToTaxes = json.optBoolean("discountAppliedToTaxes", settings.applyDiscountToTaxes),
                            couponCode = json.optString("couponCode", ""),
                            couponBlockedReason = json.optString("couponBlockedReason", ""),
                            finalPayableInr = json.optDouble("finalPayableInr", eligibleReportChargeInr + addOnChargeInr),
                            verificationSource = "BACKEND_VERIFIED"
                        )
                    )
                }
            } catch (e: Exception) {
                Result.failure(Exception("Could not fetch loyalty quote from backend: ${e.localizedMessage}"))
            }
        }

        if (isLive) {
            return@withContext Result.failure(
                IllegalStateException("LIVE mode requires a configured HTTPS backend URL for loyalty discount verification.")
            )
        }

        // Sandbox preview quote derived from Firestore-synced backend membership record
        val quote = LoyaltyMembershipEngine.calculateCheckoutPricingQuote(
            eligibleReportChargeInr = eligibleReportChargeInr,
            addOnChargeInr = addOnChargeInr,
            alreadyPaidCreditInr = alreadyPaidCreditInr,
            membership = cachedMembership,
            settings = settings,
            couponCode = couponCode,
            verificationSource = "FIRESTORE_SYNCED_SANDBOX"
        )
        Result.success(quote)
    }

    suspend fun notifyBackendOfVerifiedPayment(
        pricingConfig: PricingConfig,
        tx: ReportTransactionRecord
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val baseUrl = pricingConfig.verificationApiBaseUrl.trim().trimEnd('/')
        if (!isValidHttpsEndpoint(baseUrl)) {
            return@withContext Result.success(false)
        }
        try {
            val token = getFirebaseIdToken()
                ?: return@withContext Result.failure(IllegalStateException("User session expired."))
            val payload = JSONObject().apply {
                put("transactionId", tx.transactionId)
                put("orderId", tx.orderId)
                put("reportId", tx.reportId)
                put("userEmail", tx.userEmail)
                put("businessName", tx.businessName)
                put("reportPackage", tx.reportPackage)
                put("originalPriceInr", tx.originalPriceInr)
                put("eligibleChargeInr", tx.eligibleChargeInr)
                put("addOnChargeInr", tx.addOnChargeInr)
                put("membershipId", tx.membershipId)
                put("membershipStatusAtPurchase", tx.membershipStatusAtPurchase)
                put("discountPct", tx.discountPct)
                put("discountAmountInr", tx.discountAmountInr)
                put("taxRatePct", tx.taxRatePct)
                put("taxAmountInr", tx.taxAmountInr)
                put("couponCode", tx.couponCode)
                put("finalPayableInr", tx.finalPayableInr)
                put("paymentStatus", tx.paymentStatus)
                put("gatewayMode", tx.gatewayMode)
                put("completedFlag", tx.completedFlag)
                put("refundedFlag", tx.refundedFlag)
                put("cancelledFlag", tx.cancelledFlag)
                put("testTransactionFlag", tx.testTransactionFlag)
            }
            val request = Request.Builder()
                .url("$baseUrl/api/loyalty/record-payment")
                .header("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Backend loyalty payment sync failed (HTTP ${resp.code}).")
                    )
                }
                Result.success(true)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun registerReferralViaBackend(
        pricingConfig: PricingConfig,
        referralCode: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = pricingConfig.verificationApiBaseUrl.trim().trimEnd('/')
        if (!isValidHttpsEndpoint(baseUrl)) {
            return@withContext Result.failure(
                IllegalStateException("Referral registration requires the Loyalty Backend HTTPS URL in Admin Panel.")
            )
        }
        try {
            val token = getFirebaseIdToken()
                ?: return@withContext Result.failure(IllegalStateException("User session expired."))
            val payload = JSONObject().put("referralCode", referralCode.trim().uppercase())
            val request = Request.Builder()
                .url("$baseUrl/api/loyalty/referral/register")
                .header("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            httpClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(body) }.getOrNull()
                if (!resp.isSuccessful) {
                    val msg = json?.optString("error").orEmpty().ifBlank { "Referral rejected (HTTP ${resp.code})." }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                Result.success(json?.optString("refTxnId").orEmpty())
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateMembershipStatusViaBackend(
        pricingConfig: PricingConfig,
        targetUid: String,
        targetStatus: MembershipStatus,
        reason: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val baseUrl = pricingConfig.verificationApiBaseUrl.trim().trimEnd('/')
        if (!isValidHttpsEndpoint(baseUrl)) {
            return@withContext Result.success(false)
        }
        try {
            val token = getFirebaseIdToken()
                ?: return@withContext Result.failure(IllegalStateException("User session expired."))
            val payload = JSONObject().apply {
                put("targetUid", targetUid)
                put("targetStatus", targetStatus.code)
                put("reason", reason.trim())
            }
            val request = Request.Builder()
                .url("$baseUrl/api/loyalty/admin/status")
                .header("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            httpClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { JSONObject(body).optString("error") }.getOrNull()
                        .orEmpty().ifBlank { "Admin status update rejected (HTTP ${resp.code})." }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                Result.success(true)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
