package com.example.data

import android.content.Context
import com.example.R
import com.example.auth.GoogleSignInHelper
import com.example.billing.AuditAction
import com.example.billing.CreatedGatewayOrder
import com.example.billing.PaymentAuditLogRecord
import com.example.billing.PaymentMethodOption
import com.example.billing.PaymentOrderRecord
import com.example.billing.PaymentStatus
import com.example.billing.PricingConfig
import com.example.billing.ProjectInputSerializer
import com.example.billing.ReportPackageTier
import com.example.billing.ReportRecordStatus
import com.example.billing.SavedReportRecord
import com.example.model.ChecklistItem
import com.example.model.ProjectInput
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.UUID

class LoanReportFirestoreRepository(context: Context) {

    // ALWAYS obtain Firestore with the provisioned database ID from firebase_applet_config.xml
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.getString(R.string.firestore_database_id)
    )

    companion object {
        const val PATH_PRICING = "config/pricing"
        const val COL_ADMINS = "admins"
        const val COL_REPORTS = "reports"
        const val COL_ORDERS = "payment_orders"
        const val COL_AUDIT_LOGS = "payment_audit_logs"
    }

    fun observePricingConfig(): Flow<PricingConfig> = callbackFlow {
        val reg = db.document(PATH_PRICING).addSnapshotListener { snapshot, error ->
            if (error != null) {
                handleFirestoreError(error, OperationType.GET, PATH_PRICING)
                trySend(PricingConfig())
                return@addSnapshotListener
            }
            val cfg = if (snapshot != null && snapshot.exists()) {
                snapshot.toObject(PricingConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: PricingConfig()
            } else {
                PricingConfig()
            }
            trySend(cfg)
        }
        awaitClose { reg.remove() }
    }

    fun observeIsAdmin(user: FirebaseUser): Flow<Boolean> = callbackFlow {
        if (GoogleSignInHelper.isBootstrapAdmin(user)) {
            trySend(true)
            awaitClose { }
            return@callbackFlow
        }
        val path = "$COL_ADMINS/${user.uid}"
        val reg = db.document(path).addSnapshotListener { snapshot, error ->
            if (error != null) {
                handleFirestoreError(error, OperationType.GET, path)
                trySend(false)
                return@addSnapshotListener
            }
            trySend(snapshot != null && snapshot.exists())
        }
        awaitClose { reg.remove() }
    }

    fun observeUserReports(uid: String): Flow<List<SavedReportRecord>> = callbackFlow {
        val reg = db.collection(COL_REPORTS)
            .whereEqualTo("userId", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, COL_REPORTS)
                    return@addSnapshotListener
                }
                val list = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(SavedReportRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }?.sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L } ?: emptyList()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeUserOrders(uid: String): Flow<List<PaymentOrderRecord>> = callbackFlow {
        val reg = db.collection(COL_ORDERS)
            .whereEqualTo("userId", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, COL_ORDERS)
                    return@addSnapshotListener
                }
                val list = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(PaymentOrderRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }?.sortedByDescending { it.purchaseDateMs } ?: emptyList()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeAllReportsForAdmin(): Flow<List<SavedReportRecord>> = callbackFlow {
        val reg = db.collection(COL_REPORTS)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, COL_REPORTS)
                    return@addSnapshotListener
                }
                val list = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(SavedReportRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }?.sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L } ?: emptyList()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeAllOrdersForAdmin(): Flow<List<PaymentOrderRecord>> = callbackFlow {
        val reg = db.collection(COL_ORDERS)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, COL_ORDERS)
                    return@addSnapshotListener
                }
                val list = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(PaymentOrderRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }?.sortedByDescending { it.purchaseDateMs } ?: emptyList()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeAuditLogsForAdmin(): Flow<List<PaymentAuditLogRecord>> = callbackFlow {
        val reg = db.collection(COL_AUDIT_LOGS)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, COL_AUDIT_LOGS)
                    return@addSnapshotListener
                }
                val list = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(PaymentAuditLogRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } ?: emptyList()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    suspend fun saveReport(
        reportIdOverride: String?,
        existingReport: SavedReportRecord?,
        userId: String,
        userEmail: String,
        input: ProjectInput,
        industryName: String,
        sectionOverrides: Map<String, String>,
        checklist: List<ChecklistItem>,
        markAsUnpaidReady: Boolean = false,
        knownNewDocument: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        val serialized = ProjectInputSerializer.serialize(input, sectionOverrides, checklist)
        val reportId = reportIdOverride?.takeIf { it.isNotBlank() }
            ?: existingReport?.reportId?.takeIf { it.isNotBlank() }
            ?: "REP_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(8).uppercase()}"
        val path = "$COL_REPORTS/$reportId"

        try {
            val docRef = db.document(path)
            val alreadyExists = when {
                existingReport != null -> true
                knownNewDocument -> false
                else -> docRef.get().await().exists()
            }
            if (!alreadyExists) {
                val status = if (markAsUnpaidReady) ReportRecordStatus.UNPAID.code else ReportRecordStatus.DRAFT.code
                val data = mapOf(
                    "userId" to userId,
                    "userEmail" to userEmail,
                    "businessName" to input.applicantBusinessName.trim(),
                    "proprietorName" to input.proprietorName.trim(),
                    "industryId" to input.industryId,
                    "industryName" to industryName,
                    "loanAmount" to input.loanAmountRequired,
                    "loanType" to input.loanType.name,
                    "inputJson" to serialized,
                    "status" to status,
                    "unlockedTier" to ReportPackageTier.NONE.code,
                    "unlockedAddOnIds" to emptyList<String>(),
                    "lockedBusinessKey" to "",
                    "lockedLoanAmount" to 0.0,
                    "paidOrderId" to "",
                    "paymentTransactionId" to "",
                    "paidPriceInr" to 0.0,
                    "downloadCount" to 0L,
                    "downloadStatus" to "LOCKED",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(data).await()
            } else {
                val nextStatus = when {
                    existingReport?.paidUnlocked == true -> ReportRecordStatus.PAID.code
                    markAsUnpaidReady -> ReportRecordStatus.UNPAID.code
                    else -> existingReport?.status?.ifBlank { ReportRecordStatus.DRAFT.code } ?: ReportRecordStatus.DRAFT.code
                }
                val updates = mapOf(
                    "businessName" to input.applicantBusinessName.trim(),
                    "proprietorName" to input.proprietorName.trim(),
                    "industryId" to input.industryId,
                    "industryName" to industryName,
                    "loanAmount" to input.loanAmountRequired,
                    "loanType" to input.loanType.name,
                    "inputJson" to serialized,
                    "status" to nextStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updates).await()
            }
            Result.success(reportId)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteDraftReport(reportId: String): Result<Unit> {
        val path = "$COL_REPORTS/$reportId"
        return try {
            db.document(path).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun createPendingOrder(
        createdGatewayOrder: CreatedGatewayOrder,
        userId: String,
        userEmail: String,
        reportId: String,
        businessName: String,
        industryName: String,
        loanAmount: Double,
        tier: ReportPackageTier,
        addOnIds: List<String>,
        addOnSummary: String,
        priceInr: Double,
        loyaltyQuote: com.example.loyalty.LoyaltyPricingQuote? = null
    ): Result<PaymentOrderRecord> {
        val orderId = createdGatewayOrder.orderId
        val path = "$COL_ORDERS/$orderId"
        val nowMs = System.currentTimeMillis()
        val originalPrice = loyaltyQuote?.originalPriceInr ?: priceInr
        val membershipId = loyaltyQuote?.membershipId.orEmpty()
        val discountPct = loyaltyQuote?.discountPct ?: 0
        val discountAmt = loyaltyQuote?.discountAmountInr ?: 0.0
        val taxRate = loyaltyQuote?.taxRatePct ?: 0.0
        val taxAmt = loyaltyQuote?.taxAmountInr ?: 0.0
        val appliedCoupon = loyaltyQuote?.couponCode.orEmpty()
        val payload = mapOf(
            "orderId" to orderId,
            "userId" to userId,
            "userEmail" to userEmail,
            "reportId" to reportId,
            "businessName" to businessName.ifBlank { "Untitled Business" },
            "industryName" to industryName,
            "loanAmount" to loanAmount,
            "reportPackage" to tier.code,
            "reportTypeLabel" to tier.displayName,
            "addOnIds" to addOnIds,
            "addOnSummary" to addOnSummary,
            "priceInr" to priceInr,
            "originalPriceInr" to originalPrice,
            "membershipId" to membershipId,
            "membershipDiscountPct" to discountPct,
            "membershipDiscountAmountInr" to discountAmt,
            "taxRatePct" to taxRate,
            "taxAmountInr" to taxAmt,
            "couponCode" to appliedCoupon,
            "gatewayProvider" to createdGatewayOrder.gatewayProvider.code,
            "gatewayMode" to createdGatewayOrder.gatewayMode.code,
            "gatewayOrderId" to createdGatewayOrder.gatewayOrderId,
            "paymentTransactionId" to "",
            "paymentMethod" to "PENDING",
            "paymentStatus" to PaymentStatus.PENDING.code,
            "verificationSource" to "PENDING",
            "failureReason" to "",
            "downloadStatus" to "NOT_DOWNLOADED",
            "purchaseDateMs" to nowMs,
            "lastAuditId" to "",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        return try {
            db.document(path).set(payload).await()
            Result.success(
                PaymentOrderRecord(
                    docId = orderId,
                    orderId = orderId,
                    userId = userId,
                    userEmail = userEmail,
                    reportId = reportId,
                    businessName = businessName.ifBlank { "Untitled Business" },
                    industryName = industryName,
                    loanAmount = loanAmount,
                    reportPackage = tier.code,
                    reportTypeLabel = tier.displayName,
                    addOnIds = addOnIds,
                    addOnSummary = addOnSummary,
                    priceInr = priceInr,
                    originalPriceInr = originalPrice,
                    membershipId = membershipId,
                    membershipDiscountPct = discountPct,
                    membershipDiscountAmountInr = discountAmt,
                    taxRatePct = taxRate,
                    taxAmountInr = taxAmt,
                    couponCode = appliedCoupon,
                    gatewayProvider = createdGatewayOrder.gatewayProvider.code,
                    gatewayMode = createdGatewayOrder.gatewayMode.code,
                    gatewayOrderId = createdGatewayOrder.gatewayOrderId,
                    paymentStatus = PaymentStatus.PENDING.code,
                    purchaseDateMs = nowMs
                )
            )
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Atomically marks the payment order as VERIFIED_PAID and unlocks the report document.
     * Enforced by firestore.rules `hasVerifiedOrderForReport(...)`.
     */
    suspend fun completeVerifiedPaymentAndUnlock(
        order: PaymentOrderRecord,
        paymentTransactionId: String,
        paymentMethod: PaymentMethodOption,
        verificationSource: String,
        currentBusinessName: String,
        currentIndustryId: String,
        currentLoanAmount: Double,
        previousPaidPriceInr: Double = 0.0,
        existingUnlockedAddOns: List<String> = emptyList()
    ): Result<Unit> {
        val orderPath = "$COL_ORDERS/${order.orderId}"
        val reportPath = "$COL_REPORTS/${order.reportId}"
        return try {
            val batch = db.batch()
            batch.update(
                db.document(orderPath),
                mapOf(
                    "paymentStatus" to PaymentStatus.VERIFIED_PAID.code,
                    "paymentTransactionId" to paymentTransactionId,
                    "paymentMethod" to paymentMethod.code,
                    "verificationSource" to verificationSource,
                    "failureReason" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val mergedAddOns = (existingUnlockedAddOns + order.addOnIds).distinct()
            val businessKey = ProjectInputSerializer.buildBusinessKey(currentBusinessName, currentIndustryId)
            val cumulativePaid = previousPaidPriceInr + order.priceInr
            batch.update(
                db.document(reportPath),
                mapOf(
                    "status" to ReportRecordStatus.PAID.code,
                    "unlockedTier" to order.reportPackage,
                    "unlockedAddOnIds" to mergedAddOns,
                    "lockedBusinessKey" to businessKey,
                    "lockedLoanAmount" to currentLoanAmount,
                    "paidOrderId" to order.orderId,
                    "paymentTransactionId" to paymentTransactionId,
                    "paidPriceInr" to cumulativePaid,
                    "downloadStatus" to "READY",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "$orderPath + $reportPath")
            Result.failure(e)
        }
    }

    suspend fun markOrderFailed(
        orderId: String,
        failureReason: String,
        paymentMethod: PaymentMethodOption? = null
    ): Result<Unit> {
        val path = "$COL_ORDERS/$orderId"
        return try {
            val updates = mutableMapOf<String, Any>(
                "paymentStatus" to PaymentStatus.FAILED.code,
                "failureReason" to failureReason.take(380),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (paymentMethod != null) {
                updates["paymentMethod"] = paymentMethod.code
            }
            db.document(path).update(updates).await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markOrderInterruptedPending(
        orderId: String,
        note: String,
        paymentMethod: PaymentMethodOption
    ): Result<Unit> {
        val path = "$COL_ORDERS/$orderId"
        return try {
            db.document(path).update(
                mapOf(
                    "failureReason" to note.take(380),
                    "paymentMethod" to paymentMethod.code,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordReportDownload(reportId: String, paidOrderId: String): Result<Unit> {
        val reportPath = "$COL_REPORTS/$reportId"
        return try {
            val batch = db.batch()
            batch.update(
                db.document(reportPath),
                mapOf(
                    "downloadCount" to FieldValue.increment(1L),
                    "downloadStatus" to "DOWNLOADED",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (paidOrderId.isNotBlank()) {
                batch.update(
                    db.document("$COL_ORDERS/$paidOrderId"),
                    mapOf(
                        "downloadStatus" to "DOWNLOADED",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, reportPath)
            Result.failure(e)
        }
    }

    suspend fun savePricingConfig(
        config: PricingConfig,
        adminUid: String,
        adminEmail: String,
        auditReason: String
    ): Result<Unit> {
        val auditId = "AUD_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(6).uppercase()}"
        return try {
            val batch = db.batch()
            batch.set(
                db.document(PATH_PRICING),
                mapOf(
                    "basicReportPriceInr" to config.basicReportPriceInr,
                    "reportWithCmaPriceInr" to config.reportWithCmaPriceInr,
                    "reportWithCmaExcelPriceInr" to config.reportWithCmaExcelPriceInr,
                    "addOnServicesJson" to config.addOnServicesJson,
                    "gatewayProvider" to config.gatewayProvider,
                    "gatewayMode" to config.gatewayMode,
                    "gatewayPublicKeyId" to config.gatewayPublicKeyId.trim(),
                    "verificationApiBaseUrl" to config.verificationApiBaseUrl.trim(),
                    "currency" to "INR",
                    "updatedByEmail" to adminEmail,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.document("$COL_AUDIT_LOGS/$auditId"),
                mapOf(
                    "auditId" to auditId,
                    "adminUid" to adminUid,
                    "adminEmail" to adminEmail,
                    "targetOrderId" to "CONFIG_PRICING",
                    "targetReportId" to "",
                    "action" to AuditAction.UPDATE_PRICING.code,
                    "previousStatus" to "CONFIG",
                    "newStatus" to "${config.gatewayProvider}/${config.gatewayMode}/₹${config.basicReportPriceInr.toInt()}-₹${config.reportWithCmaExcelPriceInr.toInt()}",
                    "reason" to auditReason.trim().ifBlank { "Updated pricing and gateway configuration" },
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, PATH_PRICING)
            Result.failure(e)
        }
    }

    /**
     * Enforces mandatory immutable audit trail for any admin modification to a payment record.
     * Atomically writes payment_audit_logs/{auditId}, updates payment_orders/{orderId}, and
     * updates reports/{reportId} unlock state when refunding or manually reconciling.
     */
    suspend fun adminModifyPaymentOrderWithAudit(
        order: PaymentOrderRecord,
        newStatus: PaymentStatus,
        action: AuditAction,
        reason: String,
        adminUid: String,
        adminEmail: String,
        manualTxnId: String = ""
    ): Result<Unit> {
        val trimmedReason = reason.trim()
        if (trimmedReason.length < 5) {
            return Result.failure(IllegalArgumentException("Audit reason must be at least 5 characters."))
        }

        val auditId = "AUD_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(8).uppercase()}"
        val orderPath = "$COL_ORDERS/${order.orderId}"
        val auditPath = "$COL_AUDIT_LOGS/$auditId"
        val reportPath = "$COL_REPORTS/${order.reportId}"

        return try {
            val batch = db.batch()
            // 1. Immutable audit trail entry (required by firestore.rules existsAfter check)
            batch.set(
                db.document(auditPath),
                mapOf(
                    "auditId" to auditId,
                    "adminUid" to adminUid,
                    "adminEmail" to adminEmail,
                    "targetOrderId" to order.orderId,
                    "targetReportId" to order.reportId,
                    "action" to action.code,
                    "previousStatus" to order.paymentStatus,
                    "newStatus" to newStatus.code,
                    "reason" to trimmedReason,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            // 2. Payment order status update referencing the new auditId
            val orderUpdates = mutableMapOf<String, Any>(
                "paymentStatus" to newStatus.code,
                "lastAuditId" to auditId,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (newStatus == PaymentStatus.VERIFIED_PAID) {
                orderUpdates["verificationSource"] = "ADMIN_OVERRIDE"
                if (manualTxnId.isNotBlank()) {
                    orderUpdates["paymentTransactionId"] = manualTxnId.trim()
                } else if (order.paymentTransactionId.isBlank()) {
                    orderUpdates["paymentTransactionId"] = "admin_rec_${System.currentTimeMillis()}"
                }
                orderUpdates["failureReason"] = ""
            } else if (newStatus == PaymentStatus.REFUNDED || newStatus == PaymentStatus.FAILED) {
                orderUpdates["failureReason"] = trimmedReason
            }
            batch.update(db.document(orderPath), orderUpdates)

            // 3. Keep linked report lock/unlock state aligned with payment status
            if (order.reportId.isNotBlank()) {
                val reportSnap = db.document(reportPath).get().await()
                if (reportSnap.exists()) {
                    when (newStatus) {
                        PaymentStatus.REFUNDED -> {
                            batch.update(
                                db.document(reportPath),
                                mapOf(
                                    "status" to ReportRecordStatus.UNPAID.code,
                                    "unlockedTier" to ReportPackageTier.NONE.code,
                                    "unlockedAddOnIds" to emptyList<String>(),
                                    "lockedBusinessKey" to "",
                                    "lockedLoanAmount" to 0.0,
                                    "paidOrderId" to "",
                                    "paymentTransactionId" to "",
                                    "paidPriceInr" to 0.0,
                                    "downloadStatus" to "LOCKED",
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            )
                        }
                        PaymentStatus.VERIFIED_PAID -> {
                            val txnId = (orderUpdates["paymentTransactionId"] as? String)
                                ?: order.paymentTransactionId
                            batch.update(
                                db.document(reportPath),
                                mapOf(
                                    "status" to ReportRecordStatus.PAID.code,
                                    "unlockedTier" to order.reportPackage,
                                    "paidOrderId" to order.orderId,
                                    "paymentTransactionId" to txnId,
                                    "paidPriceInr" to order.priceInr,
                                    "downloadStatus" to "READY",
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            )
                        }
                        else -> Unit
                    }
                }
            }

            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "$auditPath + $orderPath")
            Result.failure(e)
        }
    }
}
