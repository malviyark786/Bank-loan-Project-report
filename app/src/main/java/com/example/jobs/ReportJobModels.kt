package com.example.jobs

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

enum class ReportJobStatus(val code: String, val userLabel: String) {
    QUEUED("QUEUED", "Queued"),
    PROCESSING("PROCESSING", "Generating"),
    COMPLETED("COMPLETED", "Ready"),
    FAILED("FAILED", "Failed");

    companion object {
        fun fromCode(raw: String?): ReportJobStatus =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: QUEUED
    }
}

@Keep
@IgnoreExtraProperties
@Immutable
data class ReportJobRecord(
    @DocumentId val docId: String = "",
    val jobId: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val reportId: String = "",
    val reportFormat: String = "PROJECT_REPORT_PDF",
    val businessName: String = "",
    val idempotencyKey: String = "",
    val status: String = ReportJobStatus.QUEUED.code,
    val progressPct: Int = 0,
    val stageLabel: String = "Queued for processing",
    val estimatedSecondsRemaining: Int = 0,
    val retryCount: Int = 0,
    val errorMessage: String = "",
    val createdAtMs: Long = 0L,
    val completedAtMs: Long = 0L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val parsedStatus: ReportJobStatus
        get() = ReportJobStatus.fromCode(status)

    val displayFormatLabel: String
        get() = when (reportFormat) {
            "STANDARD_LOAN_REPORT_PDF" -> "Standard Loan Project Report (PDF)"
            "PROJECT_REPORT_PDF" -> "Premium Project Report & CMA (PDF)"
            "CMA_REPORT_PDF" -> "CMA Financial Statements (PDF)"
            "CMA_EXCEL" -> "CMA Workbook (Excel)"
            "FINANCIAL_CSV" -> "Financial Statements (CSV)"
            "ALL_REPORT_DATA" -> "Project Report & CMA Data"
            else -> "Project Report"
        }
}

@Keep
@IgnoreExtraProperties
@Immutable
data class CalculationCacheStatsRecord(
    val hits: Long = 0L,
    val misses: Long = 0L,
    val coalescedHits: Long = 0L,
    val evictions: Long = 0L,
    val expirations: Long = 0L,
    val manualClears: Long = 0L,
    val activeEntries: Int = 0,
    val hitRatePct: Double = 0.0,
    val engineVersion: String = "2026.05.v2",
    val configVersion: String = "cfg-v1",
    val clearedByEmail: String = "",
    val updatedAt: Timestamp? = null
)

@Immutable
data class ReadyReportNotification(
    val jobId: String,
    val reportId: String,
    val reportFormat: String,
    val title: String,
    val subtitle: String,
    val localPdfPath: String? = null
)
