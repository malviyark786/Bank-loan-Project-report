package com.example.loyalty

import android.content.Context
import com.example.R
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Firestore data access layer for the Project Pro Loyalty Membership system.
 * Always connects to the provisioned named database via R.string.firestore_database_id.
 */
class LoyaltyFirestoreRepository(context: Context) {

    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.getString(R.string.firestore_database_id)
    )

    companion object {
        const val COL_USERS = "users"
        const val COL_MEMBERSHIPS = "memberships"
        const val COL_MEMBERSHIP_HISTORY = "membership_history"
        const val COL_REPORT_TRANSACTIONS = "report_transactions"
        const val COL_REFERRAL_CODES = "referral_codes"
        const val COL_REFERRAL_TRANSACTIONS = "referral_transactions"
        const val COL_MEMBERSHIP_NOTIFICATIONS = "membership_notifications"
        const val PATH_MEMBERSHIP_SETTINGS = "membership_settings/default"
    }

    fun observeUserAccount(uid: String): Flow<UserAccountRecord?> = callbackFlow {
        if (uid.isBlank()) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val path = "$COL_USERS/$uid"
        val reg = db.document(path).addSnapshotListener { snap, error ->
            if (error != null) {
                handleFirestoreError(error, OperationType.GET, path)
                return@addSnapshotListener
            }
            val account = snap?.takeIf { it.exists() }
                ?.toObject(UserAccountRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            trySend(account)
        }
        awaitClose { reg.remove() }
    }

    fun observeMembership(uid: String): Flow<LoyaltyMembershipRecord?> = callbackFlow {
        if (uid.isBlank()) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val path = "$COL_MEMBERSHIPS/$uid"
        val reg = db.document(path).addSnapshotListener { snap, error ->
            if (error != null) {
                handleFirestoreError(error, OperationType.GET, path)
                return@addSnapshotListener
            }
            val rec = snap?.takeIf { it.exists() }
                ?.toObject(LoyaltyMembershipRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            trySend(rec)
        }
        awaitClose { reg.remove() }
    }

    fun observeAllMembershipsForAdmin(): Flow<List<LoyaltyMembershipRecord>> = callbackFlow {
        val reg = db.collection(COL_MEMBERSHIPS).addSnapshotListener { snap, error ->
            if (error != null) {
                handleFirestoreError(error, OperationType.LIST, COL_MEMBERSHIPS)
                return@addSnapshotListener
            }
            val list = snap?.documents?.mapNotNull { doc ->
                doc.toObject(LoyaltyMembershipRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }?.sortedByDescending { it.lifetimeEligibleReportCount } ?: emptyList()
            trySend(list)
        }
        awaitClose { reg.remove() }
    }

    fun observeMembershipHistory(uid: String): Flow<List<MembershipHistoryRecord>> = callbackFlow {
        if (uid.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val reg = db.collection(COL_MEMBERSHIP_HISTORY)
            .whereEqualTo("userId", uid)
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, COL_MEMBERSHIP_HISTORY)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(MembershipHistoryRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }?.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L } ?: emptyList()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeReportTransactions(uid: String): Flow<List<ReportTransactionRecord>> = callbackFlow {
        if (uid.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val reg = db.collection(COL_REPORT_TRANSACTIONS)
            .whereEqualTo("userId", uid)
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, COL_REPORT_TRANSACTIONS)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(ReportTransactionRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }?.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L } ?: emptyList()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeReferralsByReferrer(uid: String): Flow<List<ReferralTransactionRecord>> = callbackFlow {
        if (uid.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val reg = db.collection(COL_REFERRAL_TRANSACTIONS)
            .whereEqualTo("referrerUid", uid)
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, COL_REFERRAL_TRANSACTIONS)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(ReferralTransactionRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }?.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L } ?: emptyList()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeNotifications(uid: String): Flow<List<MembershipNotificationRecord>> = callbackFlow {
        if (uid.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val reg = db.collection(COL_MEMBERSHIP_NOTIFICATIONS)
            .whereEqualTo("userId", uid)
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    handleFirestoreError(error, OperationType.LIST, COL_MEMBERSHIP_NOTIFICATIONS)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    doc.toObject(MembershipNotificationRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }?.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L } ?: emptyList()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeMembershipSettings(): Flow<MembershipSettingsRecord> = callbackFlow {
        val reg = db.document(PATH_MEMBERSHIP_SETTINGS).addSnapshotListener { snap, error ->
            if (error != null) {
                handleFirestoreError(error, OperationType.GET, PATH_MEMBERSHIP_SETTINGS)
                trySend(MembershipSettingsRecord())
                return@addSnapshotListener
            }
            val cfg = snap?.takeIf { it.exists() }
                ?.toObject(MembershipSettingsRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: MembershipSettingsRecord()
            trySend(cfg)
        }
        awaitClose { reg.remove() }
    }

    /**
     * Ensures the signed-in user has a `users/{uid}` profile and a unique `referral_codes/{code}` entry.
     */
    suspend fun ensureUserProfileAndReferralCode(user: FirebaseUser): Result<String> = withContext(Dispatchers.IO) {
        val uid = user.uid
        if (uid.isBlank()) return@withContext Result.failure(IllegalStateException("User not signed in."))
        val userPath = "$COL_USERS/$uid"
        try {
            val userDoc = db.document(userPath).get().await()
            val existingCode = userDoc.getString("referralCode").orEmpty()
            val code = existingCode.ifBlank { LoyaltyMembershipEngine.generateReferralCode(uid) }

            val batch = db.batch()
            if (!userDoc.exists()) {
                batch.set(
                    db.document(userPath),
                    mapOf(
                        "userId" to uid,
                        "email" to user.email.orEmpty(),
                        "displayName" to user.displayName.orEmpty().ifBlank { user.email.orEmpty() },
                        "referralCode" to code,
                        "referredByCode" to "",
                        "referredByUid" to "",
                        "referralRewardBalanceInr" to 0.0,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else if (existingCode.isBlank()) {
                batch.update(
                    db.document(userPath),
                    mapOf(
                        "referralCode" to code,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            val codeDocRef = db.document("$COL_REFERRAL_CODES/$code")
            val codeSnap = codeDocRef.get().await()
            if (!codeSnap.exists()) {
                batch.set(
                    codeDocRef,
                    mapOf(
                        "code" to code,
                        "userId" to uid,
                        "userEmail" to user.email.orEmpty(),
                        "activeFlag" to true,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userPath)
            Result.failure(e)
        }
    }

    suspend fun markNotificationRead(notifId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val path = "$COL_MEMBERSHIP_NOTIFICATIONS/$notifId"
        try {
            db.document(path).update(
                mapOf(
                    "readFlag" to true,
                    "readAtMs" to System.currentTimeMillis()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markAllNotificationsRead(unreadNotifIds: List<String>): Result<Unit> = withContext(Dispatchers.IO) {
        if (unreadNotifIds.isEmpty()) return@withContext Result.success(Unit)
        try {
            val now = System.currentTimeMillis()
            val batch = db.batch()
            unreadNotifIds.take(450).forEach { id ->
                batch.update(
                    db.document("$COL_MEMBERSHIP_NOTIFICATIONS/$id"),
                    mapOf("readFlag" to true, "readAtMs" to now)
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, COL_MEMBERSHIP_NOTIFICATIONS)
            Result.failure(e)
        }
    }

    suspend fun saveMembershipSettings(
        settings: MembershipSettingsRecord,
        adminEmail: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            db.document(PATH_MEMBERSHIP_SETTINGS).set(
                mapOf(
                    "programName" to settings.programName.trim().ifBlank { "Project Pro Loyalty Membership" },
                    "taxRatePct" to settings.taxRatePct.coerceIn(0.0, 50.0),
                    "applyDiscountToTaxes" to settings.applyDiscountToTaxes,
                    "allowCouponStacking" to settings.allowCouponStacking,
                    "incompatibleCoupons" to settings.incompatibleCoupons.map { it.trim().uppercase() }.filter { it.isNotBlank() }.take(50),
                    "referralRewardInr" to settings.referralRewardInr.coerceIn(0.0, 50000.0),
                    "supportEmail" to settings.supportEmail.trim().ifBlank { "support@projectpro.in" },
                    "supportPhone" to settings.supportPhone.trim(),
                    "termsSummary" to settings.termsSummary.trim().take(1000),
                    "updatedByEmail" to adminEmail,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, PATH_MEMBERSHIP_SETTINGS)
            Result.failure(e)
        }
    }

    /**
     * Admin-only direct Firestore status transition (Suspension / Revocation / Reinstatement)
     * preserving all historical membership records and transaction ledgers.
     */
    suspend fun adminUpdateMembershipStatus(
        targetMembership: LoyaltyMembershipRecord,
        targetStatus: MembershipStatus,
        reason: String,
        adminUid: String,
        adminEmail: String,
        supportContact: String
    ): Result<LoyaltyMembershipRecord> = withContext(Dispatchers.IO) {
        val path = "$COL_MEMBERSHIPS/${targetMembership.userId}"
        try {
            val nowMs = System.currentTimeMillis()
            val change = LoyaltyMembershipEngine.applyAdminStatusChange(
                membership = targetMembership,
                targetStatus = targetStatus,
                reason = reason,
                actorUid = adminUid,
                actorEmail = adminEmail,
                supportContact = supportContact,
                nowMs = nowMs
            )
            val updated = change.membership
            val batch = db.batch()
            val memberSnap = db.document(path).get().await()
            val memberPayload = buildMembershipMap(
                record = updated,
                preserveCreatedAt = memberSnap.getTimestamp("createdAt")
            )
            batch.set(db.document(path), memberPayload)
            writeHistoryEventToBatch(batch, updated.userId, updated.membershipId, change.historyEvent)
            writeNotificationToBatch(batch, updated.userId, change.notification)
            batch.commit().await()
            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * Admin-only idempotent report transaction recording for local sandbox verification when
     * no external HTTPS backend server is configured yet.
     */
    suspend fun adminRecordTransactionAndEvaluate(
        tx: ReportTransactionRecord,
        userEmail: String
    ): Result<LoyaltyMembershipRecord> = withContext(Dispatchers.IO) {
        val txPath = "$COL_REPORT_TRANSACTIONS/${tx.transactionId}"
        val memberPath = "$COL_MEMBERSHIPS/${tx.userId}"
        try {
            val existingTx = db.document(txPath).get().await()
            val existingMemberSnap = db.document(memberPath).get().await()
            val currentMembership = existingMemberSnap.takeIf { it.exists() }
                ?.toObject(LoyaltyMembershipRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: LoyaltyMembershipRecord(userId = tx.userId, userEmail = userEmail)

            if (existingTx.exists()) {
                return@withContext Result.success(currentMembership)
            }

            val nowMs = System.currentTimeMillis()
            val result = LoyaltyMembershipEngine.processReportTransactionForMembership(
                currentMembership = currentMembership,
                tx = tx,
                nowMs = nowMs
            )

            val batch = db.batch()
            batch.set(
                db.document(txPath),
                mapOf(
                    "transactionId" to tx.transactionId,
                    "orderId" to tx.orderId,
                    "reportId" to tx.reportId,
                    "userId" to tx.userId,
                    "userEmail" to userEmail,
                    "businessName" to tx.businessName,
                    "reportPackage" to tx.reportPackage,
                    "originalPriceInr" to tx.originalPriceInr,
                    "eligibleChargeInr" to tx.eligibleChargeInr,
                    "addOnChargeInr" to tx.addOnChargeInr,
                    "membershipId" to tx.membershipId,
                    "membershipStatusAtPurchase" to tx.membershipStatusAtPurchase,
                    "discountPct" to tx.discountPct,
                    "discountAmountInr" to tx.discountAmountInr,
                    "taxRatePct" to tx.taxRatePct,
                    "taxAmountInr" to tx.taxAmountInr,
                    "couponCode" to tx.couponCode,
                    "finalPayableInr" to tx.finalPayableInr,
                    "paymentStatus" to tx.paymentStatus,
                    "gatewayMode" to tx.gatewayMode,
                    "completedFlag" to tx.completedFlag,
                    "refundedFlag" to tx.refundedFlag,
                    "cancelledFlag" to tx.cancelledFlag,
                    "testTransactionFlag" to tx.testTransactionFlag,
                    "countedForMembership" to result.counted,
                    "membershipCycleNumber" to result.membership.renewalCycleNumber,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.document(memberPath),
                buildMembershipMap(
                    record = result.membership.copy(userEmail = userEmail),
                    preserveCreatedAt = existingMemberSnap.getTimestamp("createdAt")
                )
            )
            result.historyEvents.forEach { evt ->
                writeHistoryEventToBatch(batch, tx.userId, result.membership.membershipId, evt)
            }
            result.notifications.forEach { notif ->
                writeNotificationToBatch(batch, tx.userId, notif)
            }
            batch.commit().await()
            Result.success(result.membership)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, txPath)
            Result.failure(e)
        }
    }

    /**
     * Admin-only renewal evaluator for verifying annual renewals/expiries cleanly.
     */
    suspend fun adminEvaluateRenewalNow(
        targetMembership: LoyaltyMembershipRecord,
        nowMs: Long = System.currentTimeMillis()
    ): Result<LoyaltyMembershipEngine.RenewalEvaluationResult> = withContext(Dispatchers.IO) {
        val memberPath = "$COL_MEMBERSHIPS/${targetMembership.userId}"
        try {
            val snap = db.document(memberPath).get().await()
            val eval = LoyaltyMembershipEngine.evaluateAnnualRenewal(targetMembership, nowMs)
            if (eval.renewed || eval.expired || eval.notifications.isNotEmpty()) {
                val batch = db.batch()
                if (eval.renewed || eval.expired) {
                    batch.set(
                        db.document(memberPath),
                        buildMembershipMap(eval.membership, snap.getTimestamp("createdAt"))
                    )
                }
                eval.historyEvents.forEach { evt ->
                    writeHistoryEventToBatch(batch, targetMembership.userId, eval.membership.membershipId, evt)
                }
                eval.notifications.forEach { notif ->
                    writeNotificationToBatch(batch, targetMembership.userId, notif)
                }
                batch.commit().await()
            }
            Result.success(eval)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, memberPath)
            Result.failure(e)
        }
    }

    private fun buildMembershipMap(
        record: LoyaltyMembershipRecord,
        preserveCreatedAt: com.google.firebase.Timestamp?
    ): Map<String, Any> = mapOf(
        "userId" to record.userId,
        "userEmail" to record.userEmail,
        "membershipId" to record.membershipId,
        "status" to record.status,
        "currentDiscountPct" to record.currentDiscountPct,
        "startDateMs" to record.startDateMs,
        "expiryDateMs" to record.expiryDateMs,
        "annualEligibleReportCount" to record.annualEligibleReportCount,
        "qualifyingReportCount" to record.qualifyingReportCount,
        "lifetimeEligibleReportCount" to record.lifetimeEligibleReportCount,
        "renewalCycleNumber" to record.renewalCycleNumber,
        "lastProcessedRenewalCycleId" to record.lastProcessedRenewalCycleId,
        "statusReason" to record.statusReason.take(500),
        "supportContact" to record.supportContact.ifBlank { "support@projectpro.in" },
        "createdAt" to (preserveCreatedAt ?: FieldValue.serverTimestamp()),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    private fun writeHistoryEventToBatch(
        batch: com.google.firebase.firestore.WriteBatch,
        userId: String,
        membershipId: String,
        evt: LoyaltyMembershipEngine.PendingHistoryEvent
    ) {
        val historyId = evt.idempotencyKey
        batch.set(
            db.document("$COL_MEMBERSHIP_HISTORY/$historyId"),
            mapOf(
                "historyId" to historyId,
                "userId" to userId,
                "membershipId" to membershipId,
                "eventType" to evt.eventType.code,
                "previousStatus" to evt.previousStatus.code,
                "newStatus" to evt.newStatus.code,
                "previousDiscountPct" to evt.previousDiscountPct,
                "newDiscountPct" to evt.newDiscountPct,
                "cycleReportCount" to evt.cycleReportCount,
                "lifetimeReportCount" to evt.lifetimeReportCount,
                "cycleStartDateMs" to evt.cycleStartDateMs,
                "cycleExpiryDateMs" to evt.cycleExpiryDateMs,
                "reason" to evt.reason.take(500),
                "actorUid" to evt.actorUid,
                "actorEmail" to evt.actorEmail,
                "idempotencyKey" to evt.idempotencyKey,
                "createdAt" to FieldValue.serverTimestamp()
            )
        )
    }

    private fun writeNotificationToBatch(
        batch: com.google.firebase.firestore.WriteBatch,
        userId: String,
        notif: LoyaltyMembershipEngine.PendingNotification
    ) {
        val notifId = notif.idempotencyKey
        batch.set(
            db.document("$COL_MEMBERSHIP_NOTIFICATIONS/$notifId"),
            mapOf(
                "notifId" to notifId,
                "userId" to userId,
                "type" to notif.type.code,
                "title" to notif.title.take(160),
                "message" to notif.message.take(600),
                "readFlag" to false,
                "idempotencyKey" to notif.idempotencyKey,
                "readAtMs" to 0L,
                "createdAt" to FieldValue.serverTimestamp()
            )
        )
    }
}
