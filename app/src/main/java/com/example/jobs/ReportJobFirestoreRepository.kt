package com.example.jobs

import android.content.Context
import com.example.R
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.example.engine.CalculationCacheSnapshot
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Firestore persistence layer for user-isolated async [ReportJobRecord] history
 * and admin-only [CalculationCacheStatsRecord] telemetry.
 */
class ReportJobFirestoreRepository(context: Context) {

    private val db: FirebaseFirestore =
        FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))

    private fun requireUserId(): String =
        Firebase.auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in.")

    /**
     * Real-time stream of the signed-in user's report generation jobs (strictly scoped by userId).
     */
    fun observeUserReportJobs(userId: String): Flow<List<ReportJobRecord>> = callbackFlow {
        if (userId.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val registration = db.collection("report_jobs")
            .whereEqualTo("userId", userId)
            .orderBy("createdAtMs", Query.Direction.DESCENDING)
            .limit(30)
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    runCatching {
                        doc.toObject(
                            ReportJobRecord::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }.getOrNull()
                }.orEmpty()
                trySend(list)
            }
        awaitClose { registration.remove() }
    }

    /**
     * Admin-only real-time observer of distributed calculation cache statistics.
     */
    fun observeAdminCacheStats(): Flow<CalculationCacheStatsRecord?> = callbackFlow {
        val registration = db.collection("calculation_cache_stats")
            .document("global")
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val record = if (snap != null && snap.exists()) {
                    runCatching {
                        snap.toObject(
                            CalculationCacheStatsRecord::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }.getOrNull()
                } else null
                trySend(record)
            }
        awaitClose { registration.remove() }
    }

    suspend fun createJobRecord(
        jobId: String,
        reportId: String,
        reportFormat: String,
        businessName: String,
        idempotencyKey: String,
        estimatedSeconds: Int
    ): Result<Unit> = runCatching {
        val uid = requireUserId()
        val email = Firebase.auth.currentUser?.email.orEmpty()
        val nowMs = System.currentTimeMillis()
        val payload = hashMapOf<String, Any>(
            "jobId" to jobId,
            "userId" to uid,
            "userEmail" to email,
            "reportId" to reportId,
            "reportFormat" to reportFormat,
            "businessName" to businessName.take(200),
            "idempotencyKey" to idempotencyKey.take(160),
            "status" to ReportJobStatus.QUEUED.code,
            "progressPct" to 10,
            "stageLabel" to "Queued for processing",
            "estimatedSecondsRemaining" to estimatedSeconds.coerceIn(0, 3600),
            "retryCount" to 0,
            "errorMessage" to "",
            "createdAtMs" to nowMs,
            "completedAtMs" to 0L,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection("report_jobs").document(jobId).set(payload).await()
        Unit
    }.onFailure { e ->
        if (e is CancellationException) throw e
        handleFirestoreError(e, OperationType.CREATE, "report_jobs/$jobId")
    }

    suspend fun updateJobProgress(
        jobId: String,
        status: ReportJobStatus,
        progressPct: Int,
        stageLabel: String,
        estimatedSecondsRemaining: Int = 0,
        retryCount: Int? = null,
        errorMessage: String = "",
        completedAtMs: Long? = null
    ): Result<Unit> = runCatching {
        requireUserId()
        val updates = hashMapOf<String, Any>(
            "status" to status.code,
            "progressPct" to progressPct.coerceIn(0, 100),
            "stageLabel" to stageLabel.take(200),
            "estimatedSecondsRemaining" to estimatedSecondsRemaining.coerceIn(0, 3600),
            "errorMessage" to errorMessage.take(500),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (retryCount != null) updates["retryCount"] = retryCount.coerceIn(0, 20)
        if (completedAtMs != null) updates["completedAtMs"] = completedAtMs.coerceAtLeast(0L)
        db.collection("report_jobs").document(jobId).update(updates).await()
        Unit
    }.onFailure { e ->
        if (e is CancellationException) throw e
        handleFirestoreError(e, OperationType.UPDATE, "report_jobs/$jobId")
    }

    suspend fun publishAdminCacheStats(
        snapshot: CalculationCacheSnapshot,
        clearedByEmail: String = ""
    ): Result<Unit> = runCatching {
        requireUserId()
        val payload = hashMapOf<String, Any>(
            "hits" to snapshot.hits,
            "misses" to snapshot.misses,
            "coalescedHits" to snapshot.coalescedHits,
            "evictions" to snapshot.evictions,
            "expirations" to snapshot.expirations,
            "manualClears" to snapshot.manualClears,
            "activeEntries" to snapshot.activeEntries,
            "hitRatePct" to snapshot.hitRatePct,
            "engineVersion" to snapshot.engineVersion,
            "configVersion" to snapshot.configVersion,
            "clearedByEmail" to clearedByEmail,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection("calculation_cache_stats").document("global").set(payload).await()
        Unit
    }.onFailure { e ->
        if (e is CancellationException) throw e
        handleFirestoreError(e, OperationType.WRITE, "calculation_cache_stats/global")
    }
}
