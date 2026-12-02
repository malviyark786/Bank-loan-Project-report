package com.example.billing

import com.google.firebase.auth.FirebaseAuth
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
import java.util.UUID
import java.util.concurrent.TimeUnit

data class CreatedGatewayOrder(
    val orderId: String,
    val gatewayOrderId: String,
    val gatewayMode: GatewayMode,
    val gatewayProvider: GatewayProvider,
    val isServerCreated: Boolean
)

data class PaymentVerificationResult(
    val verified: Boolean,
    val paymentStatus: PaymentStatus,
    val paymentTransactionId: String,
    val verificationSource: String,
    val failureReason: String = ""
)

enum class TestCheckoutOutcome {
    SUCCESS,
    PAYMENT_FAILED,
    APP_CLOSED_MID_PAYMENT
}

/**
 * Payment gateway order creation & server-side verification service.
 *
 * SECURITY GUARANTEES:
 * - Never stores or accepts any payment gateway secret key inside the Android APK.
 * - Never unlocks a report solely on a client-side payment UI callback.
 * - In LIVE mode, requires a configured HTTPS server-side verification backend
 *   that verifies Razorpay/PG HMAC signatures and queries PG APIs using server-side secrets.
 * - In TEST mode, supports both a configured staging HTTPS verification server and a
 *   built-in Sandbox Verifier (clearly tagged TEST_SANDBOX_VERIFIER) so the full
 *   pay-per-report, failure-retry, and mid-payment recovery lifecycle can be tested safely.
 */
class PaymentVerificationService(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    // In-memory sandbox settlement registry for simulating recovery when app closes mid-payment in TEST mode
    private val sandboxSettledOrders = mutableMapOf<String, Pair<String, PaymentMethodOption>>()

    private fun isValidHttpsEndpoint(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("https://", ignoreCase = true) && trimmed.length > 10
    }

    private suspend fun getFirebaseIdToken(): String? {
        return try {
            FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
        } catch (_: Exception) {
            null
        }
    }

    suspend fun createOrder(
        pricing: PricingConfig,
        reportId: String,
        tier: ReportPackageTier,
        addOnIds: List<String>,
        amountInr: Double
    ): Result<CreatedGatewayOrder> = withContext(Dispatchers.IO) {
        val mode = GatewayMode.fromCode(pricing.gatewayMode)
        val provider = GatewayProvider.fromCode(pricing.gatewayProvider)
        val uniqueSuffix = UUID.randomUUID().toString().replace("-", "").take(10).uppercase()
        val localOrderId = "LRP_${System.currentTimeMillis()}_$uniqueSuffix"

        val baseUrl = pricing.verificationApiBaseUrl.trim().trimEnd('/')
        if (mode == GatewayMode.LIVE && !isValidHttpsEndpoint(baseUrl)) {
            return@withContext Result.failure(
                IllegalStateException(
                    "LIVE payment mode requires an HTTPS Server Verification URL in Admin Panel. Switch to TEST mode or configure your backend verification server first."
                )
            )
        }

        if (isValidHttpsEndpoint(baseUrl)) {
            return@withContext try {
                val idToken = getFirebaseIdToken()
                    ?: return@withContext Result.failure(IllegalStateException("User session expired. Please sign in again."))
                val payload = JSONObject().apply {
                    put("orderId", localOrderId)
                    put("reportId", reportId)
                    put("reportPackage", tier.code)
                    put("addOnIds", JSONArray(addOnIds))
                    put("amountInr", amountInr)
                    put("currency", "INR")
                    put("provider", provider.code)
                    put("mode", mode.code)
                }
                val request = Request.Builder()
                    .url("$baseUrl/api/payments/create-order")
                    .header("Authorization", "Bearer $idToken")
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()
                httpClient.newCall(request).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException("Payment server error (${resp.code}): unable to create order.")
                        )
                    }
                    val json = JSONObject(bodyStr)
                    val gwOrderId = json.optString("gatewayOrderId")
                        .ifBlank { return@withContext Result.failure(IllegalStateException("Payment server did not return a gatewayOrderId.")) }
                    Result.success(
                        CreatedGatewayOrder(
                            orderId = json.optString("orderId", localOrderId),
                            gatewayOrderId = gwOrderId,
                            gatewayMode = mode,
                            gatewayProvider = provider,
                            isServerCreated = true
                        )
                    )
                }
            } catch (e: Exception) {
                Result.failure(Exception("Could not reach payment verification server: ${e.localizedMessage}"))
            }
        }

        // TEST mode sandbox order creation (Razorpay-compatible order ID format)
        val prefix = when (provider) {
            GatewayProvider.RAZORPAY -> "order_test_"
            GatewayProvider.CASHFREE -> "cf_test_"
            GatewayProvider.PHONEPE -> "pp_test_"
            GatewayProvider.PAYU -> "payu_test_"
        }
        Result.success(
            CreatedGatewayOrder(
                orderId = localOrderId,
                gatewayOrderId = "$prefix${UUID.randomUUID().toString().replace("-", "").take(14)}",
                gatewayMode = GatewayMode.TEST,
                gatewayProvider = provider,
                isServerCreated = false
            )
        )
    }

    /**
     * Verifies payment strictly via the server-side verification API (LIVE or configured backend)
     * or via the Test Mode Sandbox Verifier when in TEST mode with no external server URL.
     */
    suspend fun verifyPayment(
        pricing: PricingConfig,
        order: PaymentOrderRecord,
        paymentMethod: PaymentMethodOption,
        gatewayPaymentId: String,
        gatewaySignature: String,
        testOutcome: TestCheckoutOutcome = TestCheckoutOutcome.SUCCESS
    ): Result<PaymentVerificationResult> = withContext(Dispatchers.IO) {
        val mode = GatewayMode.fromCode(pricing.gatewayMode)
        val baseUrl = pricing.verificationApiBaseUrl.trim().trimEnd('/')

        if (mode == GatewayMode.LIVE && !isValidHttpsEndpoint(baseUrl)) {
            return@withContext Result.failure(
                IllegalStateException("LIVE verification blocked: HTTPS verification server URL is required.")
            )
        }

        if (isValidHttpsEndpoint(baseUrl)) {
            return@withContext try {
                val idToken = getFirebaseIdToken()
                    ?: return@withContext Result.failure(IllegalStateException("User session expired."))
                val payload = JSONObject().apply {
                    put("orderId", order.orderId)
                    put("reportId", order.reportId)
                    put("gatewayOrderId", order.gatewayOrderId)
                    put("paymentTransactionId", gatewayPaymentId)
                    put("gatewaySignature", gatewaySignature)
                    put("paymentMethod", paymentMethod.code)
                }
                val request = Request.Builder()
                    .url("$baseUrl/api/payments/verify")
                    .header("Authorization", "Bearer $idToken")
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()
                httpClient.newCall(request).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext Result.success(
                            PaymentVerificationResult(
                                verified = false,
                                paymentStatus = PaymentStatus.FAILED,
                                paymentTransactionId = gatewayPaymentId,
                                verificationSource = "SERVER_API",
                                failureReason = "Server verification rejected payment (HTTP ${resp.code})."
                            )
                        )
                    }
                    val json = JSONObject(bodyStr)
                    val verified = json.optBoolean("verified", false)
                    val statusCode = json.optString("status", if (verified) "VERIFIED_PAID" else "FAILED")
                    val txnId = json.optString("paymentTransactionId", gatewayPaymentId)
                    Result.success(
                        PaymentVerificationResult(
                            verified = verified,
                            paymentStatus = PaymentStatus.fromCode(statusCode),
                            paymentTransactionId = txnId,
                            verificationSource = "SERVER_API",
                            failureReason = json.optString("failureReason", "")
                        )
                    )
                }
            } catch (e: Exception) {
                Result.failure(Exception("Server verification request failed: ${e.localizedMessage}"))
            }
        }

        // TEST MODE SANDBOX VERIFIER (simulates server-side status check latency)
        delay(650)
        val txnPrefix = when (GatewayProvider.fromCode(pricing.gatewayProvider)) {
            GatewayProvider.RAZORPAY -> "pay_test_"
            GatewayProvider.CASHFREE -> "cfpay_test_"
            GatewayProvider.PHONEPE -> "pppay_test_"
            GatewayProvider.PAYU -> "payutxn_test_"
        }
        val txnId = gatewayPaymentId.ifBlank {
            "$txnPrefix${UUID.randomUUID().toString().replace("-", "").take(14)}"
        }

        when (testOutcome) {
            TestCheckoutOutcome.SUCCESS -> {
                sandboxSettledOrders[order.orderId] = txnId to paymentMethod
                Result.success(
                    PaymentVerificationResult(
                        verified = true,
                        paymentStatus = PaymentStatus.VERIFIED_PAID,
                        paymentTransactionId = txnId,
                        verificationSource = "TEST_SANDBOX_VERIFIER"
                    )
                )
            }
            TestCheckoutOutcome.PAYMENT_FAILED -> {
                Result.success(
                    PaymentVerificationResult(
                        verified = false,
                        paymentStatus = PaymentStatus.FAILED,
                        paymentTransactionId = "",
                        verificationSource = "TEST_SANDBOX_VERIFIER",
                        failureReason = "Payment declined by test bank (${paymentMethod.label}). No amount was charged."
                    )
                )
            }
            TestCheckoutOutcome.APP_CLOSED_MID_PAYMENT -> {
                // Simulate gateway settled the payment while the app closed before receiving the callback
                sandboxSettledOrders[order.orderId] = txnId to paymentMethod
                Result.success(
                    PaymentVerificationResult(
                        verified = false,
                        paymentStatus = PaymentStatus.PENDING,
                        paymentTransactionId = "",
                        verificationSource = "PENDING",
                        failureReason = "Simulated app interruption after gateway debit. Tap 'Recover Pending Payment' or relaunch to verify & unlock without paying again."
                    )
                )
            }
        }
    }

    /**
     * Recovers status of a PENDING payment order (for example if payment succeeded at the gateway
     * but the app closed before completing verification).
     */
    suspend fun checkPendingOrderStatus(
        pricing: PricingConfig,
        order: PaymentOrderRecord
    ): Result<PaymentVerificationResult> = withContext(Dispatchers.IO) {
        val baseUrl = pricing.verificationApiBaseUrl.trim().trimEnd('/')
        if (isValidHttpsEndpoint(baseUrl)) {
            return@withContext try {
                val idToken = getFirebaseIdToken()
                    ?: return@withContext Result.failure(IllegalStateException("User session expired."))
                val request = Request.Builder()
                    .url("$baseUrl/api/payments/orders/${order.orderId}/status")
                    .header("Authorization", "Bearer $idToken")
                    .get()
                    .build()
                httpClient.newCall(request).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(IllegalStateException("Status check failed (${resp.code})."))
                    }
                    val json = JSONObject(bodyStr)
                    val verified = json.optBoolean("verified", false)
                    val status = PaymentStatus.fromCode(json.optString("status", "PENDING"))
                    Result.success(
                        PaymentVerificationResult(
                            verified = verified,
                            paymentStatus = status,
                            paymentTransactionId = json.optString("paymentTransactionId", ""),
                            verificationSource = "SERVER_API",
                            failureReason = json.optString("failureReason", "")
                        )
                    )
                }
            } catch (e: Exception) {
                Result.failure(Exception("Could not check payment status: ${e.localizedMessage}"))
            }
        }

        // In TEST mode, check sandbox settled ledger or persisted interrupted test order
        delay(450)
        val settled = sandboxSettledOrders[order.orderId]
        if (settled != null) {
            Result.success(
                PaymentVerificationResult(
                    verified = true,
                    paymentStatus = PaymentStatus.VERIFIED_PAID,
                    paymentTransactionId = settled.first,
                    verificationSource = "TEST_SANDBOX_VERIFIER"
                )
            )
        } else if (
            order.gatewayMode == GatewayMode.TEST.code &&
            (order.failureReason.contains("interruption", ignoreCase = true) ||
                order.failureReason.contains("recover", ignoreCase = true))
        ) {
            val recoveredTxn = "pay_test_rec_${UUID.randomUUID().toString().replace("-", "").take(10)}"
            Result.success(
                PaymentVerificationResult(
                    verified = true,
                    paymentStatus = PaymentStatus.VERIFIED_PAID,
                    paymentTransactionId = recoveredTxn,
                    verificationSource = "TEST_SANDBOX_VERIFIER"
                )
            )
        } else {
            Result.success(
                PaymentVerificationResult(
                    verified = false,
                    paymentStatus = PaymentStatus.PENDING,
                    paymentTransactionId = "",
                    verificationSource = "PENDING",
                    failureReason = "Payment still awaiting confirmation from gateway."
                )
            )
        }
    }
}
