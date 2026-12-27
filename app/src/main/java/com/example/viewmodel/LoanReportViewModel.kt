package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.billing.AuditAction
import com.example.billing.PaymentAuditLogRecord
import com.example.billing.PaymentMethodOption
import com.example.billing.PaymentOrderRecord
import com.example.billing.PaymentStatus
import com.example.billing.PaymentVerificationService
import com.example.billing.PricingConfig
import com.example.billing.ProjectInputSerializer
import com.example.billing.ReportPackageTier
import com.example.billing.SavedReportRecord
import com.example.billing.TestCheckoutOutcome
import com.example.data.IndustryTemplateLibrary
import com.example.data.LoanReportFirestoreRepository
import com.example.data.PreferencesRepository
import com.example.engine.BankabilityAutoTuner
import com.example.engine.CalculationCacheManager
import com.example.engine.CalculationCacheSnapshot
import com.example.engine.DefaultSetupPreset
import com.example.engine.FinancialDefaultSetup
import com.example.engine.FinancialEngine
import com.example.engine.FinancialProjectionCalculator
import com.example.engine.FormatUtils
import com.example.engine.HistoricalDataBuilder
import com.example.export.CsvScheduleExporter
import com.example.export.GeneratedPdfDocument
import com.example.export.PdfDocumentType
import com.example.export.PdfReportGeneratorService
import com.example.export.WatermarkedPreviewDocument
import com.example.export.XlsxWorkbookExporter
import com.example.jobs.CalculationCacheStatsRecord
import com.example.jobs.ReadyReportNotification
import com.example.jobs.ReportJobBackendService
import com.example.jobs.ReportJobFirestoreRepository
import com.example.jobs.ReportJobRecord
import com.example.jobs.ReportJobStatus
import com.example.loyalty.LoyaltyBackendService
import com.example.loyalty.LoyaltyFirestoreRepository
import com.example.loyalty.LoyaltyMembershipEngine
import com.example.loyalty.LoyaltyMembershipRecord
import com.example.loyalty.LoyaltyPricingQuote
import com.example.loyalty.MembershipHistoryRecord
import com.example.loyalty.MembershipNotificationRecord
import com.example.loyalty.MembershipSettingsRecord
import com.example.loyalty.MembershipStatus
import com.example.loyalty.ReferralTransactionRecord
import com.example.loyalty.ReportTransactionRecord
import com.example.loyalty.UserAccountRecord
import com.example.model.ChecklistItem
import com.example.model.CompactPdfSection
import com.example.model.ConsultantProfile
import com.example.model.FixedAssetItem
import com.example.model.HistoricalYearInput
import com.example.model.LoanType
import com.example.model.MachineryItem
import com.example.model.MachineryQuotation
import com.example.model.MpbfMethod
import com.example.model.ProductPricingItem
import com.example.model.ProjectDetailsInput
import com.example.model.ProjectInput
import com.example.model.ProjectReportOutput
import com.example.model.SubsidyBeneficiaryCategory
import com.example.model.SubsidyConfig
import com.example.model.SubsidySchemeType
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.UUID

enum class AppTab(val label: String) {
    HOME("Home"),
    INPUT("Customize"),
    EMI_CALCULATOR("EMI Calc"),
    REPORT("Report"),
    CMA("CMA"),
    MY_REPORTS("My Reports"),
    LOYALTY("Loyalty"),
    EXPORT("Export"),
    ADMIN("Admin")
}

enum class ExportKind(val extension: String, val mimeType: String, val label: String) {
    STANDARD_LOAN_REPORT_PDF("pdf", "application/pdf", "Standard Bank Loan Report PDF"),
    PROJECT_REPORT_PDF("pdf", "application/pdf", "Premium Project Report + CMA PDF"),
    CMA_PDF("pdf", "application/pdf", "CMA Data PDF"),
    FINANCIAL_PROJECTION_PDF("pdf", "application/pdf", "Executive Summary PDF"),
    EXCEL_WORKBOOK("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "Excel Financial Workbook"),
    AMORTIZATION_CSV("csv", "text/csv", "Loan Amortization CSV"),
    FINANCIAL_PROJECTIONS_CSV("csv", "text/csv", "Financial Projections CSV");

    fun requiredTier(): ReportPackageTier = when (this) {
        STANDARD_LOAN_REPORT_PDF -> ReportPackageTier.NONE
        FINANCIAL_PROJECTION_PDF -> ReportPackageTier.BASIC
        PROJECT_REPORT_PDF,
        CMA_PDF -> ReportPackageTier.WITH_CMA
        EXCEL_WORKBOOK,
        AMORTIZATION_CSV,
        FINANCIAL_PROJECTIONS_CSV -> ReportPackageTier.WITH_CMA_EXCEL
    }
}

enum class CheckoutPhase {
    SELECT_PACKAGE,
    GATEWAY_PAYMENT,
    FAILED,
    SUCCESS
}

@Immutable
data class CheckoutSessionState(
    val isVisible: Boolean = false,
    val phase: CheckoutPhase = CheckoutPhase.SELECT_PACKAGE,
    val selectedTier: ReportPackageTier = ReportPackageTier.WITH_CMA,
    val selectedAddOnIds: Set<String> = emptySet(),
    val selectedMethod: PaymentMethodOption = PaymentMethodOption.UPI,
    val couponCodeInput: String = "",
    val loyaltyQuote: LoyaltyPricingQuote? = null,
    val activeOrder: PaymentOrderRecord? = null,
    val verifiedTransactionId: String = "",
    val isBusy: Boolean = false,
    val errorMessage: String? = null
)

@Immutable
data class WatermarkedPreviewState(
    val isVisible: Boolean = false,
    val isLoading: Boolean = false,
    val documentType: PdfDocumentType = PdfDocumentType.FULL_PROJECT_REPORT,
    val previewFile: File? = null,
    val pageCount: Int = 0,
    val firstPageBitmap: Bitmap? = null,
    val errorMessage: String? = null
)

@Immutable
data class LoanReportUiState(
    val activeTab: AppTab = AppTab.HOME,
    val currentUserUid: String = "",
    val currentUserEmail: String = "",
    val currentUserName: String = "",
    val isAdmin: Boolean = false,
    val activeReportId: String? = null,
    val defaultSetupVersion: Int = 0,
    val input: ProjectInput = INITIAL_DEFAULT_INPUT,
    val customIndustryRates: Map<String, Pair<Double, Double>> = emptyMap(),
    val report: ProjectReportOutput = INITIAL_DEFAULT_REPORT,
    val sectionOverrides: Map<String, String> = emptyMap(),
    val checklist: List<ChecklistItem> = IndustryTemplateLibrary.defaultSupportingDocuments(),
    val consultantProfile: ConsultantProfile = ConsultantProfile(),
    val pricingConfig: PricingConfig = PricingConfig(),
    val myReports: List<SavedReportRecord> = emptyList(),
    val myOrders: List<PaymentOrderRecord> = emptyList(),
    val adminAllReports: List<SavedReportRecord> = emptyList(),
    val adminAllOrders: List<PaymentOrderRecord> = emptyList(),
    val adminAuditLogs: List<PaymentAuditLogRecord> = emptyList(),
    val userAccount: UserAccountRecord? = null,
    val loyaltyMembership: LoyaltyMembershipRecord? = null,
    val loyaltyHistory: List<MembershipHistoryRecord> = emptyList(),
    val loyaltyReportTransactions: List<ReportTransactionRecord> = emptyList(),
    val myReferrals: List<ReferralTransactionRecord> = emptyList(),
    val loyaltyNotifications: List<MembershipNotificationRecord> = emptyList(),
    val membershipSettings: MembershipSettingsRecord = MembershipSettingsRecord(),
    val adminAllMemberships: List<LoyaltyMembershipRecord> = emptyList(),
    val isRedeemingReferral: Boolean = false,
    val checkout: CheckoutSessionState = CheckoutSessionState(),
    val watermarkedPreview: WatermarkedPreviewState = WatermarkedPreviewState(),
    val showMaterialChangeDialog: Boolean = false,
    val isSavingDraft: Boolean = false,
    val isRecoveringPayment: Boolean = false,
    val isExporting: Boolean = false,
    val statusMessage: String? = null,
    val lastGeneratedPdf: GeneratedPdfDocument? = null,
    val lastExportedFile: File? = null,
    val lastExportedMime: String? = null,
    val reportJobs: List<ReportJobRecord> = emptyList(),
    val activeBackgroundJob: ReportJobRecord? = null,
    val readyReportNotification: ReadyReportNotification? = null,
    val readyJobDocuments: Map<String, GeneratedPdfDocument> = emptyMap(),
    val adminCacheStats: CalculationCacheSnapshot = CalculationCacheManager.snapshot(),
    val adminRemoteCacheStats: CalculationCacheStatsRecord? = null,
    val isClearingCache: Boolean = false
) {
    val activeSavedReport: SavedReportRecord?
        get() = activeReportId?.let { id -> myReports.firstOrNull { it.reportId == id } }

    val isFreeAccessMode: Boolean
        get() = FREE_FOR_ALL_MODE

    val isCurrentReportPaid: Boolean
        get() = if (FREE_FOR_ALL_MODE) true else activeSavedReport?.paidUnlocked == true

    val currentUnlockedTier: ReportPackageTier
        get() = if (FREE_FOR_ALL_MODE) ReportPackageTier.WITH_CMA_EXCEL else (activeSavedReport?.tierEnum ?: ReportPackageTier.NONE)

    val isMateriallyChangedFromPaid: Boolean
        get() = if (FREE_FOR_ALL_MODE) false else activeSavedReport?.isMateriallyDifferentFrom(input) == true

    val pendingOrders: List<PaymentOrderRecord>
        get() = if (FREE_FOR_ALL_MODE) emptyList() else myOrders.filter { it.statusEnum == PaymentStatus.PENDING }

    fun canExportKind(kind: ExportKind): Boolean {
        // Report Type 1 (Standard Bank Loan Project Report without CMA) is always FREE
        if (kind == ExportKind.STANDARD_LOAN_REPORT_PDF) return true
        if (FREE_FOR_ALL_MODE) return true
        val saved = activeSavedReport ?: return false
        if (saved.isMateriallyDifferentFrom(input)) return false
        return saved.canExport(kind)
    }

    /**
     * Standard Bank Loan Report has NO preview (direct download & share only).
     * Premium Project Report + CMA offers a watermarked preview before ₹1,000 payment
     * and clean preview after unlock.
     */
    fun canPreviewPdfDocument(documentType: PdfDocumentType): Boolean = when (documentType) {
        PdfDocumentType.STANDARD_LOAN_REPORT -> false
        PdfDocumentType.FULL_PROJECT_REPORT -> true
        PdfDocumentType.CMA_ANALYSIS -> canExportKind(ExportKind.CMA_PDF)
        PdfDocumentType.FINANCIAL_PROJECTION_SUMMARY -> canExportKind(ExportKind.FINANCIAL_PROJECTION_PDF)
    }

    companion object {
        // Freemium 2-report mode: Standard Loan Report (no CMA) is FREE with direct download/share,
        // while Premium Project Report + CMA, Ratio Analysis & Balance Sheet Analysis costs ₹1,000.
        const val FREE_FOR_ALL_MODE = false
        private val INITIAL_DEFAULT_INPUT: ProjectInput by lazy { FinancialDefaultSetup.defaultNewProject() }
        private val INITIAL_DEFAULT_REPORT: ProjectReportOutput by lazy { FinancialEngine.generate(INITIAL_DEFAULT_INPUT) }
    }
}


class LoanReportViewModel(
    application: Application,
    private val currentUser: FirebaseUser
) : AndroidViewModel(application) {

    private val prefsRepo = PreferencesRepository(application.applicationContext)
    private val firestoreRepo = LoanReportFirestoreRepository(application.applicationContext)
    private val loyaltyRepo = LoyaltyFirestoreRepository(application.applicationContext)
    private val reportJobRepo = ReportJobFirestoreRepository(application.applicationContext)
    // Lazy init avoids constructing OkHttpClient & connection pools on the main thread during startup
    private val paymentService by lazy { PaymentVerificationService() }
    private val loyaltyBackendService by lazy { LoyaltyBackendService() }
    private val reportJobBackendService by lazy { ReportJobBackendService() }
    private val pdfGeneratorService = PdfReportGeneratorService(application.applicationContext)

    private data class PreservedJobPayload(
        val reportId: String,
        val kind: ExportKind,
        val idempotencyKey: String,
        val input: ProjectInput,
        val customIndustryRates: Map<String, Pair<Double, Double>>,
        val sectionOverrides: Map<String, String>,
        val checklist: List<ChecklistItem>,
        val consultantProfile: ConsultantProfile,
        val remoteJobId: String? = null
    )

    private val preservedJobPayloads = java.util.concurrent.ConcurrentHashMap<String, PreservedJobPayload>()
    private val activeIdempotencyJobIds = java.util.concurrent.ConcurrentHashMap<String, String>()

    private val _uiState = MutableStateFlow(
        LoanReportUiState(
            currentUserUid = currentUser.uid,
            currentUserEmail = currentUser.email.orEmpty(),
            currentUserName = currentUser.displayName.orEmpty().ifBlank { currentUser.email.orEmpty() }
        )
    )
    val uiState: StateFlow<LoanReportUiState> = _uiState.asStateFlow()

    private var adminStreamsJob: Job? = null
    private var recomputeJob: Job? = null
    private var previewGenerationJob: Job? = null
    private var prewarmPreviewJob: Job? = null
    private var siblingPrewarmJob: Job? = null
    private var hasAutoCheckedRecovery = false

    private data class CachedPreviewEntry(
        val key: String,
        val file: File,
        val pageCount: Int,
        val firstPageBitmap: Bitmap? = null
    )

    // Multi-document in-app preview cache keyed by PdfDocumentType so switching between
    // Project Report, CMA Analytics, and Executive Summary previews is instant (0ms).
    private val previewCache = java.util.concurrent.ConcurrentHashMap<PdfDocumentType, CachedPreviewEntry>()
    // Deduplicates concurrent pre-warm & user-triggered preview generation for the same input snapshot
    private val inFlightPreviews = java.util.concurrent.ConcurrentHashMap<String, Deferred<Result<WatermarkedPreviewDocument>>>()

    init {
        viewModelScope.launch {
            prefsRepo.consultantProfileFlow.collect { profile ->
                if (profile != _uiState.value.consultantProfile) {
                    invalidateWatermarkedPreviewCache()
                }
                _uiState.update { it.copy(consultantProfile = profile) }
            }
        }
        viewModelScope.launch {
            prefsRepo.customIndustryRatesFlow.collect { rates ->
                val current = _uiState.value
                if (rates == current.customIndustryRates) return@collect
                val recalculated = withContext(Dispatchers.Default) {
                    FinancialEngine.generate(current.input, rates)
                }
                _uiState.update { state ->
                    if (state.input == current.input) {
                        state.copy(customIndustryRates = rates, report = recalculated)
                    } else {
                        state.copy(customIndustryRates = rates)
                    }
                }
            }
        }
        viewModelScope.launch {
            firestoreRepo.observeUserReports(currentUser.uid).collect { reports ->
                _uiState.update { it.copy(myReports = reports) }
            }
        }
        // Skip billing & order Firestore snapshot listeners when FREE_FOR_ALL_MODE is active
        // to save network sockets, battery, Firestore reads, and redundant startup recompositions.
        if (!LoanReportUiState.FREE_FOR_ALL_MODE) {
            viewModelScope.launch {
                firestoreRepo.observePricingConfig().collect { pricing ->
                    _uiState.update { it.copy(pricingConfig = pricing.sanitizedWithMinimumFloor()) }
                }
            }
            viewModelScope.launch {
                firestoreRepo.observeUserOrders(currentUser.uid).collect { orders ->
                    _uiState.update { it.copy(myOrders = orders) }
                    if (!hasAutoCheckedRecovery) {
                        val pending = orders.filter { it.statusEnum == PaymentStatus.PENDING }
                        if (pending.isNotEmpty()) {
                            hasAutoCheckedRecovery = true
                            recoverPendingOrder(pending.first(), silentIfStillPending = true)
                        }
                    }
                }
            }
        }
        viewModelScope.launch {
            loyaltyRepo.ensureUserProfileAndReferralCode(currentUser)
        }
        viewModelScope.launch {
            loyaltyRepo.observeUserAccount(currentUser.uid).collect { account ->
                _uiState.update { it.copy(userAccount = account) }
            }
        }
        viewModelScope.launch {
            loyaltyRepo.observeMembership(currentUser.uid).collect { membership ->
                _uiState.update { it.copy(loyaltyMembership = membership) }
            }
        }
        viewModelScope.launch {
            loyaltyRepo.observeMembershipHistory(currentUser.uid).collect { hist ->
                _uiState.update { it.copy(loyaltyHistory = hist) }
            }
        }
        viewModelScope.launch {
            loyaltyRepo.observeReportTransactions(currentUser.uid).collect { txns ->
                _uiState.update { it.copy(loyaltyReportTransactions = txns) }
            }
        }
        viewModelScope.launch {
            loyaltyRepo.observeReferralsByReferrer(currentUser.uid).collect { refs ->
                _uiState.update { it.copy(myReferrals = refs) }
            }
        }
        viewModelScope.launch {
            loyaltyRepo.observeNotifications(currentUser.uid).collect { notifs ->
                _uiState.update { it.copy(loyaltyNotifications = notifs) }
            }
        }
        viewModelScope.launch {
            loyaltyRepo.observeMembershipSettings().collect { cfg ->
                _uiState.update { it.copy(membershipSettings = cfg) }
            }
        }
        viewModelScope.launch {
            reportJobRepo.observeUserReportJobs(currentUser.uid)
                .catch { /* Keep local in-memory job state if Firestore index/offline error occurs */ }
                .collect { jobs ->
                    _uiState.update { state ->
                        val merged = mergeReportJobs(localActive = state.activeBackgroundJob, remoteJobs = jobs)
                        state.copy(reportJobs = merged)
                    }
                }
        }
        viewModelScope.launch {
            firestoreRepo.observeIsAdmin(currentUser).collect { admin ->
                _uiState.update { it.copy(isAdmin = admin) }
                if (admin) {
                    startAdminStreams()
                } else {
                    adminStreamsJob?.cancel()
                    adminStreamsJob = null
                }
            }
        }
        // Gently pre-warm the clean Full Project Report preview & Page 0 bitmap after startup settles
        schedulePreviewPrewarm(PdfDocumentType.FULL_PROJECT_REPORT, delayMs = 900L)
    }

    private fun startAdminStreams() {
        if (adminStreamsJob?.isActive == true) return
        adminStreamsJob = viewModelScope.launch {
            launch {
                firestoreRepo.observeAllReportsForAdmin().collect { list ->
                    _uiState.update { it.copy(adminAllReports = list) }
                }
            }
            launch {
                firestoreRepo.observeAllOrdersForAdmin().collect { list ->
                    _uiState.update { it.copy(adminAllOrders = list) }
                }
            }
            launch {
                firestoreRepo.observeAuditLogsForAdmin().collect { list ->
                    _uiState.update { it.copy(adminAuditLogs = list) }
                }
            }
            launch {
                loyaltyRepo.observeAllMembershipsForAdmin().collect { list ->
                    _uiState.update { it.copy(adminAllMemberships = list) }
                }
            }
            launch {
                reportJobRepo.observeAdminCacheStats()
                    .catch { /* Non-fatal if global cache stats doc has not been seeded yet */ }
                    .collect { remoteStats ->
                        _uiState.update {
                            it.copy(
                                adminRemoteCacheStats = remoteStats,
                                adminCacheStats = CalculationCacheManager.snapshot()
                            )
                        }
                    }
            }
        }
    }

    fun selectTab(tab: AppTab) {
        val current = _uiState.value
        val targetTab = if (tab == AppTab.EXPORT) AppTab.REPORT else tab
        if (targetTab == AppTab.ADMIN && !current.isAdmin) return
        val needsSync = (targetTab == AppTab.REPORT || targetTab == AppTab.CMA) &&
            current.report.input != current.input
        if (needsSync && current.report.input.financialCoreKey() == current.input.financialCoreKey()) {
            val refreshed = FinancialEngine.refreshMetadataOnly(current.report, current.input)
            _uiState.update { state ->
                state.copy(
                    activeTab = targetTab,
                    report = if (state.input == current.input) refreshed else state.report
                )
            }
            maybeSchedulePreviewPrewarmForTab(targetTab, delayMs = 50L)
            return
        }
        _uiState.update { it.copy(activeTab = targetTab) }
        if (needsSync) {
            scheduleRecompute(current.input, current.customIndustryRates, debounceMs = 0L)
        } else {
            maybeSchedulePreviewPrewarmForTab(targetTab, delayMs = 50L)
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun selectIndustry(industryId: String, statusFeedback: String? = null) {
        recomputeJob?.cancel()
        val snapshot = _uiState.value
        val seeded = FinancialDefaultSetup.createDefaultInput(
            industryId = industryId,
            existing = snapshot.input,
            customRates = snapshot.customIndustryRates
        )
        val rates = snapshot.customIndustryRates
        _uiState.update { state ->
            state.copy(
                input = seeded,
                sectionOverrides = emptyMap(),
                defaultSetupVersion = state.defaultSetupVersion + 1,
                statusMessage = statusFeedback ?: state.statusMessage
            )
        }
        scheduleRecompute(seeded, rates, debounceMs = 0L)
    }

    fun applyDefaultSetupPreset(preset: DefaultSetupPreset) {
        recomputeJob?.cancel()
        val rates = _uiState.value.customIndustryRates
        _uiState.update { state ->
            state.copy(
                activeReportId = null,
                input = preset.input,
                sectionOverrides = emptyMap(),
                lastGeneratedPdf = null,
                defaultSetupVersion = state.defaultSetupVersion + 1,
                statusMessage = "Loaded default setup: ${preset.title} (${preset.loanBadge})"
            )
        }
        scheduleRecompute(preset.input, rates, debounceMs = 0L)
    }

    private fun scheduleRecompute(
        targetInput: ProjectInput,
        rates: Map<String, Pair<Double, Double>>,
        debounceMs: Long
    ) {
        invalidateWatermarkedPreviewCache()
        recomputeJob?.cancel()
        recomputeJob = viewModelScope.launch(Dispatchers.Default) {
            if (debounceMs > 0L) delay(debounceMs)
            val generated = FinancialEngine.generate(targetInput, rates)
            _uiState.update { current ->
                if (current.input == targetInput) current.copy(report = generated) else current
            }
            val updated = _uiState.value
            if (updated.input == targetInput &&
                (updated.activeTab == AppTab.REPORT || updated.activeTab == AppTab.EXPORT)
            ) {
                schedulePreviewPrewarm(PdfDocumentType.FULL_PROJECT_REPORT, delayMs = 150L)
            }
        }
    }

    fun updateInput(transform: (ProjectInput) -> ProjectInput) {
        var prevInput: ProjectInput? = null
        var nextInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            prevInput = state.input
            val updated = transform(state.input)
            nextInput = updated
            rates = state.customIndustryRates
            state.copy(input = updated)
        }
        val targetInput = nextInput ?: return
        val oldInput = prevInput ?: return
        if (oldInput == targetInput) return
        // Lite fast-path: skip expensive recomputation while typing non-financial text fields
        // (Name, Firm Name, Address, Scheme, Bank, KYC). Metadata refreshes instantly on report open.
        if (oldInput.financialCoreKey() == targetInput.financialCoreKey()) {
            invalidateWatermarkedPreviewCache()
            val activeTab = _uiState.value.activeTab
            if (activeTab == AppTab.REPORT || activeTab == AppTab.EXPORT) {
                schedulePreviewPrewarm(PdfDocumentType.FULL_PROJECT_REPORT, delayMs = 850L)
            }
            return
        }
        scheduleRecompute(targetInput, rates, debounceMs = 220L)
    }

    fun saveCoverOrApplicantDetails(
        updatedInput: ProjectInput,
        sectionId: String,
        customNote: String?,
        feedbackMessage: String
    ) {
        recomputeJob?.cancel()
        val rates = _uiState.value.customIndustryRates
        _uiState.update { state ->
            val updatedOverrides = if (customNote.isNullOrBlank()) {
                state.sectionOverrides - sectionId
            } else {
                state.sectionOverrides + (sectionId to customNote)
            }
            state.copy(
                input = updatedInput,
                sectionOverrides = updatedOverrides,
                statusMessage = feedbackMessage
            )
        }
        scheduleRecompute(updatedInput, rates, debounceMs = 0L)
    }

    private suspend fun ensureReportSyncedOffMain(): LoanReportUiState {
        recomputeJob?.cancel()
        recomputeJob = null
        val current = _uiState.value
        if (current.report.input == current.input) return current
        val freshReport = if (current.report.input.financialCoreKey() == current.input.financialCoreKey()) {
            FinancialEngine.refreshMetadataOnly(current.report, current.input)
        } else {
            withContext(Dispatchers.Default) {
                FinancialEngine.generate(current.input, current.customIndustryRates)
            }
        }
        var synced = current
        _uiState.update { latest ->
            if (latest.input == current.input) {
                latest.copy(report = freshReport).also { synced = it }
            } else {
                latest.also { synced = it }
            }
        }
        return synced
    }

    fun resetAdvancedToIndustryDefaults() {
        val currentId = _uiState.value.input.industryId
        selectIndustry(
            industryId = currentId,
            statusFeedback = "Reset assumptions to ${IndustryTemplateLibrary.findById(currentId).name} defaults"
        )
    }

    fun updateLoanTenureYears(years: Int, showFeedback: Boolean = false) {
        recomputeJob?.cancel()
        val safeYears = years.coerceIn(
            FinancialDefaultSetup.MIN_LOAN_TENURE_YEARS,
            FinancialDefaultSetup.MAX_LOAN_TENURE_YEARS
        )
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val maxMoratorium = ((safeYears * 12) - 12).coerceAtLeast(0)
            val updatedInput = state.input.copy(
                loanTenureYears = safeYears,
                moratoriumMonths = state.input.moratoriumMonths.coerceIn(0, maxMoratorium)
            )
            targetInput = updatedInput
            rates = state.customIndustryRates
            state.copy(
                input = updatedInput,
                statusMessage = if (showFeedback) {
                    "Updated loan tenure & all CMA/report projections to $safeYears years"
                } else {
                    state.statusMessage
                }
            )
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
    }

    fun applyEmiCalculatorToProject(
        principal: Double,
        annualRatePct: Double,
        tenureYears: Int,
        moratoriumMonths: Int
    ) {
        recomputeJob?.cancel()
        val safeYears = tenureYears.coerceIn(
            FinancialDefaultSetup.MIN_LOAN_TENURE_YEARS,
            FinancialDefaultSetup.MAX_LOAN_TENURE_YEARS
        )
        val maxMoratorium = ((safeYears * 12) - 12).coerceAtLeast(0)
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val updatedInput = state.input.copy(
                loanAmountRequired = principal.coerceAtLeast(10_000.0),
                useDefaultInterestRate = false,
                manualInterestRate = annualRatePct.coerceIn(0.0, 36.0),
                loanTenureYears = safeYears,
                moratoriumMonths = moratoriumMonths.coerceIn(0, maxMoratorium)
            )
            targetInput = updatedInput
            rates = state.customIndustryRates
            state.copy(
                input = updatedInput,
                defaultSetupVersion = state.defaultSetupVersion + 1,
                statusMessage = "Applied EMI setup: ${FormatUtils.formatInrCompact(updatedInput.loanAmountRequired)} at ${FormatUtils.formatPercent(annualRatePct, 2)} for ${updatedInput.loanTenureYears} yrs (Report & CMA updated)"
            )
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
    }

    fun applyRevenueGrowthToProject(annualGrowthPct: Double) {
        recomputeJob?.cancel()
        val clamped = annualGrowthPct.coerceIn(0.0, 20.0)
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val updatedInput = state.input.copy(annualSalesPriceGrowthPct = clamped)
            targetInput = updatedInput
            rates = state.customIndustryRates
            state.copy(
                input = updatedInput,
                defaultSetupVersion = state.defaultSetupVersion + 1,
                statusMessage = "Applied ${FormatUtils.formatPercent(clamped, 1)} annual revenue growth to projections"
            )
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
    }

    fun updateSectionNarrative(sectionId: String, newText: String) {
        invalidateWatermarkedPreviewCache()
        _uiState.update { state ->
            state.copy(sectionOverrides = state.sectionOverrides + (sectionId to newText))
        }
    }

    fun resetSectionNarrative(sectionId: String) {
        invalidateWatermarkedPreviewCache()
        _uiState.update { state ->
            state.copy(sectionOverrides = state.sectionOverrides - sectionId)
        }
    }

    fun updateMachineryItems(items: List<MachineryItem>) {
        recomputeJob?.cancel()
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val updated = state.input.copy(customMachineryList = items)
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(input = updated)
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
    }

    fun toggleChecklistItem(id: String) {
        invalidateWatermarkedPreviewCache()
        _uiState.update { state ->
            state.copy(
                checklist = state.checklist.map { item ->
                    if (item.id == id) item.copy(isChecked = !item.isChecked) else item
                }
            )
        }
    }

    fun updateMpbfMethod(method: MpbfMethod) {
        updateInput { it.copy(mpbfMethod = method) }
    }

    // ==================== ADVANCED BANKING MODULES ====================

    fun applySubsidyPreset(
        scheme: SubsidySchemeType,
        category: SubsidyBeneficiaryCategory = _uiState.value.input.subsidyConfig.category
    ) {
        recomputeJob?.cancel()
        invalidateWatermarkedPreviewCache()
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val current = state.input
            val newConfig = SubsidyConfig(scheme = scheme, category = category, lockInYears = 3)
            val newSchemeName = when (scheme) {
                SubsidySchemeType.PMEGP -> "PMEGP"
                SubsidySchemeType.CMEGP -> "CMEGP"
                SubsidySchemeType.NONE -> if (current.loanSchemeName == "PMEGP" || current.loanSchemeName == "CMEGP") "MSME General" else current.loanSchemeName
            }
            val newMarginPct = if (newConfig.isActive) {
                category.promoterMarginPct
            } else {
                val template = IndustryTemplateLibrary.findById(current.industryId)
                template.defaultPromoterMarginPct
            }
            val updatedLoanAmt = if (current.customProjectCostOverride != null && current.loanType != LoanType.OD_CC) {
                (current.customProjectCostOverride * (1.0 - newMarginPct / 100.0)).coerceAtLeast(10_000.0)
            } else {
                current.loanAmountRequired
            }
            val updated = current.copy(
                subsidyConfig = newConfig,
                loanSchemeName = newSchemeName,
                promoterContributionPct = newMarginPct,
                loanAmountRequired = updatedLoanAmt
            )
            targetInput = updated
            rates = state.customIndustryRates
            val msg = if (newConfig.isActive) {
                "Applied ${scheme.displayName} ${category.shortLabel} — ${category.subsidyPct.toInt()}% subsidy (3-Yr TDR lock-in), ${category.promoterMarginPct.toInt()}% margin"
            } else {
                "Cleared government subsidy preset"
            }
            state.copy(
                input = updated,
                defaultSetupVersion = state.defaultSetupVersion + 1,
                statusMessage = msg
            )
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
    }

    fun setBusinessStageAndHistory(stage: String, enableHistorical: Boolean) {
        recomputeJob?.cancel()
        invalidateWatermarkedPreviewCache()
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val current = state.input
            val overrides = if (enableHistorical && current.historicalYearOverrides.isEmpty()) {
                HistoricalDataBuilder.buildDefaultHistoricalInputs(state.report)
            } else {
                current.historicalYearOverrides
            }
            val updated = current.copy(
                businessStage = stage,
                includeHistoricalYears = enableHistorical,
                historicalYearOverrides = overrides
            )
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(
                input = updated,
                statusMessage = if (enableHistorical) {
                    "Enabled 2-Year Historical Financials (FY-2 Actual & FY-1 Provisional auto-prefilled)"
                } else {
                    "Switched to New Unit (Projected financials only)"
                }
            )
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
    }

    fun toggleHistoricalYears(enabled: Boolean) {
        val targetStage = if (enabled) "Existing / Expansion" else "New Unit"
        setBusinessStageAndHistory(targetStage, enabled)
    }

    fun updateHistoricalYear(index: Int, transform: (HistoricalYearInput) -> HistoricalYearInput) {
        recomputeJob?.cancel()
        invalidateWatermarkedPreviewCache()
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val baseList = state.input.historicalYearOverrides.ifEmpty {
                HistoricalDataBuilder.buildDefaultHistoricalInputs(state.report)
            }
            if (index !in baseList.indices) return@update state
            val updatedList = baseList.mapIndexed { idx, item ->
                if (idx == index) transform(item) else item
            }
            val updated = state.input.copy(
                includeHistoricalYears = true,
                historicalYearOverrides = updatedList
            )
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(input = updated)
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 120L) }
    }

    fun resetHistoricalYearsToAutoPrefill() {
        recomputeJob?.cancel()
        invalidateWatermarkedPreviewCache()
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val freshDefaults = HistoricalDataBuilder.buildDefaultHistoricalInputs(state.report)
            val updated = state.input.copy(
                includeHistoricalYears = true,
                historicalYearOverrides = freshDefaults
            )
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(
                input = updated,
                defaultSetupVersion = state.defaultSetupVersion + 1,
                statusMessage = "Auto-prefilled FY-2 Actual & FY-1 Provisional from current projections"
            )
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
    }

    fun seedDefaultProductPricing() {
        val state = _uiState.value
        val yr1Sales = state.report.pnlYears.firstOrNull()?.grossSales?.coerceAtLeast(500_000.0) ?: 2_000_000.0
        val template = state.report.template
        val isService = template.category.contains("Service", ignoreCase = true) ||
            template.category.contains("Healthcare", ignoreCase = true)
        val isTrading = template.category.contains("Trading", ignoreCase = true) ||
            template.category.contains("Retail", ignoreCase = true)
        val unitLabel = when {
            isService -> "Orders"
            isTrading -> "Units"
            else -> "Kg"
        }
        val primaryPrice = when {
            isService -> 1_200.0
            isTrading -> 650.0
            else -> 250.0
        }
        val secondaryPrice = when {
            isService -> 2_400.0
            isTrading -> 1_100.0
            else -> 420.0
        }
        val util = (state.report.pnlYears.firstOrNull()?.capacityUtilizationPct ?: 70.0).coerceIn(40.0, 95.0)
        val primaryCap = kotlin.math.round((yr1Sales * 0.65) / (primaryPrice * (util / 100.0))).coerceAtLeast(100.0)
        val secondaryCap = kotlin.math.round((yr1Sales * 0.35) / (secondaryPrice * (util / 100.0))).coerceAtLeast(50.0)

        val seeded = listOf(
            ProductPricingItem(
                id = UUID.randomUUID().toString(),
                name = "${template.name} — Core Line",
                unit = unitLabel,
                annualCapacityUnits = primaryCap,
                year1UtilizationPct = util,
                sellingPricePerUnit = primaryPrice
            ),
            ProductPricingItem(
                id = UUID.randomUUID().toString(),
                name = "${template.name} — Premium Line",
                unit = unitLabel,
                annualCapacityUnits = secondaryCap,
                year1UtilizationPct = util,
                sellingPricePerUnit = secondaryPrice
            )
        )
        recomputeJob?.cancel()
        invalidateWatermarkedPreviewCache()
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { s ->
            val updated = s.input.copy(productPricingItems = seeded)
            targetInput = updated
            rates = s.customIndustryRates
            s.copy(
                input = updated,
                statusMessage = "Loaded unit-wise sales capacity schedule matching Yr 1 sales"
            )
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
    }

    fun addProductPricingItem(
        name: String,
        unit: String,
        annualCapacityUnits: Double,
        year1UtilizationPct: Double,
        sellingPricePerUnit: Double
    ) {
        val cleanName = name.trim()
        if (cleanName.isBlank() || annualCapacityUnits <= 0.0 || sellingPricePerUnit <= 0.0) return
        val newItem = ProductPricingItem(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            unit = unit.trim().ifBlank { "Units" },
            annualCapacityUnits = annualCapacityUnits,
            year1UtilizationPct = year1UtilizationPct.coerceIn(5.0, 100.0),
            sellingPricePerUnit = sellingPricePerUnit
        )
        recomputeJob?.cancel()
        invalidateWatermarkedPreviewCache()
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val updated = state.input.copy(productPricingItems = state.input.productPricingItems + newItem)
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(
                input = updated,
                statusMessage = "Added $cleanName to unit-wise sales schedule"
            )
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
    }

    fun removeProductPricingItem(id: String) {
        recomputeJob?.cancel()
        invalidateWatermarkedPreviewCache()
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val updated = state.input.copy(
                productPricingItems = state.input.productPricingItems.filterNot { it.id == id }
            )
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(input = updated)
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
    }

    fun seedDefaultFixedAssets() {
        val state = _uiState.value
        val pc = state.report.projectCost
        val seeded = buildList {
            if (pc.civilWorksAndInteriors > 0.0) {
                add(
                    FixedAssetItem(
                        id = UUID.randomUUID().toString(),
                        name = "Factory Shed / Civil & Interiors",
                        category = "Building / Civil",
                        cost = pc.civilWorksAndInteriors,
                        depreciationRatePct = 10.0
                    )
                )
            }
            if (pc.machineryAndEquipment > 0.0) {
                add(
                    FixedAssetItem(
                        id = UUID.randomUUID().toString(),
                        name = "Plant, Machinery & Core Equipment",
                        category = "Plant & Machinery",
                        cost = pc.machineryAndEquipment,
                        depreciationRatePct = 15.0
                    )
                )
            }
            val furn = (pc.furnitureAndFixtures * 0.70).coerceAtLeast(0.0)
            val comp = (pc.furnitureAndFixtures * 0.30).coerceAtLeast(0.0)
            if (furn > 0.0) {
                add(
                    FixedAssetItem(
                        id = UUID.randomUUID().toString(),
                        name = "Furniture, Fixtures & Racks",
                        category = "Furniture & Fixtures",
                        cost = kotlin.math.round(furn),
                        depreciationRatePct = 10.0
                    )
                )
            }
            if (comp > 0.0) {
                add(
                    FixedAssetItem(
                        id = UUID.randomUUID().toString(),
                        name = "Computers, Billing & Printers",
                        category = "Computers & IT",
                        cost = kotlin.math.round(comp),
                        depreciationRatePct = 40.0
                    )
                )
            }
        }
        if (seeded.isEmpty()) return
        recomputeJob?.cancel()
        invalidateWatermarkedPreviewCache()
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { s ->
            val updated = s.input.copy(customFixedAssets = seeded)
            targetInput = updated
            rates = s.customIndustryRates
            s.copy(
                input = updated,
                statusMessage = "Loaded asset-wise Income Tax WDV schedule (10% / 15% / 40%)"
            )
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
    }

    fun addFixedAssetItem(
        name: String,
        category: String,
        cost: Double,
        depreciationRatePct: Double
    ) {
        val cleanName = name.trim()
        if (cleanName.isBlank() || cost <= 0.0) return
        val newItem = FixedAssetItem(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            category = category.trim().ifBlank { "Plant & Machinery" },
            cost = cost,
            depreciationRatePct = depreciationRatePct.coerceIn(0.0, 60.0)
        )
        recomputeJob?.cancel()
        invalidateWatermarkedPreviewCache()
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val updated = state.input.copy(customFixedAssets = state.input.customFixedAssets + newItem)
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(
                input = updated,
                statusMessage = "Added $cleanName (${depreciationRatePct.toInt()}% WDV)"
            )
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
    }

    fun removeFixedAssetItem(id: String) {
        recomputeJob?.cancel()
        invalidateWatermarkedPreviewCache()
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val updated = state.input.copy(
                customFixedAssets = state.input.customFixedAssets.filterNot { it.id == id }
            )
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(input = updated)
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
    }

    fun clearCustomFixedAssets() {
        recomputeJob?.cancel()
        invalidateWatermarkedPreviewCache()
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val updated = state.input.copy(customFixedAssets = emptyList())
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(
                input = updated,
                statusMessage = "Reverted to standard industry WDV depreciation"
            )
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
    }

    fun autoTuneForBankability() {
        recomputeJob?.cancel()
        invalidateWatermarkedPreviewCache()
        val current = _uiState.value
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                BankabilityAutoTuner.optimize(current.input, current.customIndustryRates)
            }
            _uiState.update { state ->
                if (result.improved) {
                    state.copy(
                        input = result.tunedInput,
                        report = result.tunedReport,
                        defaultSetupVersion = state.defaultSetupVersion + 1,
                        statusMessage = result.headline
                    )
                } else {
                    state.copy(statusMessage = result.headline)
                }
            }
            if (result.improved) {
                maybeSchedulePreviewPrewarmForTab(_uiState.value.activeTab, delayMs = 80L)
            }
        }
    }

    fun togglePdfSection(sectionId: String) {
        val section = CompactPdfSection.entries.firstOrNull { it.id == sectionId } ?: return
        if (section.isEssential) {
            _uiState.update { it.copy(statusMessage = "${section.title} is required for bank submission") }
            return
        }
        invalidateWatermarkedPreviewCache()
        _uiState.update { state ->
            val currentDisabled = state.input.disabledPdfSections
            val updatedDisabled = if (sectionId in currentDisabled) {
                currentDisabled - sectionId
            } else {
                currentDisabled + sectionId
            }
            val updatedInput = state.input.copy(disabledPdfSections = updatedDisabled)
            val refreshedReport = FinancialEngine.refreshMetadataOnly(state.report, updatedInput)
            state.copy(
                input = updatedInput,
                report = refreshedReport
            )
        }
        maybeSchedulePreviewPrewarmForTab(_uiState.value.activeTab, delayMs = 200L)
    }

    fun resetPdfSectionsToAll() {
        invalidateWatermarkedPreviewCache()
        _uiState.update { state ->
            val updatedInput = state.input.copy(disabledPdfSections = emptySet())
            val refreshedReport = FinancialEngine.refreshMetadataOnly(state.report, updatedInput)
            state.copy(
                input = updatedInput,
                report = refreshedReport,
                statusMessage = "Enabled all 12 compact DPR sections"
            )
        }
        maybeSchedulePreviewPrewarmForTab(_uiState.value.activeTab, delayMs = 150L)
    }

    fun saveProjectDetails(details: ProjectDetailsInput) {
        invalidateWatermarkedPreviewCache()
        _uiState.update { state ->
            val updatedInput = state.input.copy(projectDetails = details)
            val refreshedReport = FinancialEngine.refreshMetadataOnly(state.report, updatedInput)
            state.copy(
                input = updatedInput,
                report = refreshedReport,
                statusMessage = if (details.hasCustomEntries) {
                    "Project details & market feasibility saved"
                } else {
                    "Project details reset to smart auto-generated text"
                }
            )
        }
        maybeSchedulePreviewPrewarmForTab(_uiState.value.activeTab, delayMs = 150L)
    }

    /**
     * Switches Loan Type while respecting distinct Term Loan vs. Working Capital Limit rules:
     * - Switching to OD/CC clears Term Loan project/machinery overrides so the demanded limit is never reduced.
     */
    fun updateLoanType(newType: LoanType) {
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val current = state.input
            val updated = if (newType == LoanType.OD_CC) {
                current.copy(
                    loanType = newType,
                    customProjectCostOverride = null,
                    machineryCostOverride = null
                )
            } else {
                current.copy(loanType = newType)
            }
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(input = updated)
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
    }

    /**
     * Updates Total Project Cost (inclusive of promoter margin) for Term Loan / Combined projects
     * and automatically calculates Loan Amount = Project Cost - Promoter Margin.
     * In Working Capital Limit (OD/CC) mode, the demanded limit is never reduced by margin.
     */
    fun updateProjectCostAndSyncLoan(projectCost: Double?) {
        val cleanCost = projectCost?.takeIf { it >= 10_000.0 }
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val current = state.input
            val updated = when {
                cleanCost == null -> current.copy(customProjectCostOverride = null)
                current.loanType == LoanType.OD_CC -> current.copy(customProjectCostOverride = cleanCost)
                else -> {
                    val derivedLoan = FinancialProjectionCalculator.computeTermLoanFromProjectCost(
                        projectCost = cleanCost,
                        promoterContributionPct = current.promoterContributionPct
                    )
                    current.copy(
                        customProjectCostOverride = cleanCost,
                        machineryCostOverride = null,
                        customTermLoanAmount = null,
                        loanAmountRequired = derivedLoan
                    )
                }
            }
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(input = updated)
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 60L) }
    }

    /**
     * Updates Loan Amount (or Working Capital Limit) directly and clears stale project/machinery
     * overrides so Project Cost (for Term Loan) or auto-included WC Margin (for OD/CC) stays in sync.
     */
    fun updateLoanAmountDirectly(loanAmount: Double) {
        val cleanLoan = loanAmount.coerceAtLeast(10_000.0)
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val updated = state.input.copy(
                loanAmountRequired = cleanLoan,
                customProjectCostOverride = null,
                machineryCostOverride = null,
                customTermLoanAmount = null
            )
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(input = updated)
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 60L) }
    }

    /**
     * Updates the Term Loan (TL) amount directly inside a Composite Loan (Both TL + OD/CC):
     * - If entered TL is below Total Bank Loan, keeps Total Bank Loan fixed and adjusts OD/CC = Total − TL.
     * - If entered TL reaches or exceeds Total Bank Loan, keeps current OD/CC limit and expands Total = TL + OD/CC.
     */
    fun updateCompositeTermLoanAmount(termLoanAmount: Double) {
        val cleanTl = kotlin.math.round(termLoanAmount.coerceAtLeast(1_000.0))
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val current = state.input
            if (current.loanType != LoanType.BOTH) return@update state
            val currentTotal = current.loanAmountRequired.coerceAtLeast(10_000.0)
            val currentTl = current.customTermLoanAmount
                ?: kotlin.math.round(currentTotal * (current.termLoanSplitPct.coerceIn(1.0, 99.0) / 100.0))
            val currentOd = (currentTotal - currentTl).coerceAtLeast(1_000.0)

            val newTotal = if (cleanTl <= currentTotal - 1_000.0) {
                currentTotal
            } else {
                (cleanTl + currentOd).coerceAtLeast(10_000.0)
            }
            val newSplitPct = ((cleanTl / newTotal) * 100.0).coerceIn(1.0, 99.0)
            val updated = current.copy(
                loanAmountRequired = newTotal,
                termLoanSplitPct = newSplitPct,
                customTermLoanAmount = cleanTl,
                customProjectCostOverride = null,
                machineryCostOverride = null
            )
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(input = updated)
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 60L) }
    }

    /**
     * Updates the OD/CC Working Capital Limit directly inside a Composite Loan (Both TL + OD/CC),
     * preserving the current Term Loan (TL) amount and updating Total Bank Finance = TL + OD/CC.
     */
    fun updateCompositeOdCcAmount(odCcAmount: Double) {
        val cleanOd = kotlin.math.round(odCcAmount.coerceAtLeast(1_000.0))
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val current = state.input
            if (current.loanType != LoanType.BOTH) return@update state
            val currentTotal = current.loanAmountRequired.coerceAtLeast(10_000.0)
            val currentTl = (current.customTermLoanAmount
                ?: kotlin.math.round(currentTotal * (current.termLoanSplitPct.coerceIn(1.0, 99.0) / 100.0)))
                .coerceAtLeast(1_000.0)

            val newTotal = (currentTl + cleanOd).coerceAtLeast(10_000.0)
            val newSplitPct = ((currentTl / newTotal) * 100.0).coerceIn(1.0, 99.0)
            val updated = current.copy(
                loanAmountRequired = newTotal,
                termLoanSplitPct = newSplitPct,
                customTermLoanAmount = currentTl,
                customProjectCostOverride = null,
                machineryCostOverride = null
            )
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(input = updated)
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 60L) }
    }

    /**
     * Updates the Composite Loan TL/OD percentage split via slider, clearing exact TL override
     * so both TL and OD/CC follow the chosen percentage cleanly.
     */
    fun updateCompositeSplitPct(splitPct: Double) {
        val cleanPct = splitPct.coerceIn(10.0, 90.0)
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val updated = state.input.copy(
                termLoanSplitPct = cleanPct,
                customTermLoanAmount = null
            )
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(input = updated)
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 40L) }
    }

    /**
     * Updates Promoter Margin %:
     * - Term Loan / Combined with Project Cost (or Machinery Cost) entered: keeps Project Cost fixed
     *   and recalculates Loan Amount = Project Cost - Margin.
     * - Working Capital Limit (OD/CC): keeps the demanded Working Capital Limit 100% unchanged and
     *   auto-recalculates the excluded promoter margin on top.
     */
    fun updatePromoterMarginPct(marginPct: Double) {
        val safeMargin = marginPct.coerceIn(5.0, 75.0)
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val current = state.input
            val updatedLoan = when {
                current.loanType == LoanType.OD_CC -> current.loanAmountRequired
                current.customProjectCostOverride != null && current.customProjectCostOverride > 0.0 -> {
                    FinancialProjectionCalculator.computeTermLoanFromProjectCost(
                        projectCost = current.customProjectCostOverride,
                        promoterContributionPct = safeMargin
                    )
                }
                current.machineryCostOverride != null && current.machineryCostOverride > 0.0 -> {
                    FinancialProjectionCalculator.computeLoanAmountFromMachineryCost(
                        machineryCost = current.machineryCostOverride,
                        promoterContributionPct = safeMargin,
                        loanType = current.loanType,
                        termLoanSplitPct = current.termLoanSplitPct
                    )
                }
                else -> current.loanAmountRequired
            }
            val updated = current.copy(
                promoterContributionPct = safeMargin,
                loanAmountRequired = updatedLoan,
                customTermLoanAmount = if (updatedLoan != current.loanAmountRequired) null else current.customTermLoanAmount
            )
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(input = updated)
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 40L) }
    }

    /**
     * Updates the entered machinery cost for Term Loan / Combined projects and automatically
     * recalculates the required bank loan amount based on the promoter margin.
     */
    fun updateMachineryCostAndSyncLoan(machineryCost: Double?) {
        val cleanCost = machineryCost?.takeIf { it > 0.0 }
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val current = state.input
            val updatedLoan = if (cleanCost != null && current.loanType != LoanType.OD_CC) {
                FinancialProjectionCalculator.computeLoanAmountFromMachineryCost(
                    machineryCost = cleanCost,
                    promoterContributionPct = current.promoterContributionPct,
                    loanType = current.loanType,
                    termLoanSplitPct = current.termLoanSplitPct
                )
            } else {
                current.loanAmountRequired
            }
            val updated = current.copy(
                machineryCostOverride = cleanCost,
                customProjectCostOverride = if (cleanCost != null) null else current.customProjectCostOverride,
                loanAmountRequired = updatedLoan,
                customTermLoanAmount = if (cleanCost != null) null else current.customTermLoanAmount
            )
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(input = updated)
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 60L) }
    }

    /**
     * Copies a user-picked machinery quotation (PDF or image) into private app storage
     * using zero-permission SAF URIs and attaches it to the active project.
     */
    fun addMachineryQuotationFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val context = getApplication<Application>()
                val resolver = context.contentResolver
                val mimeType = resolver.getType(uri) ?: "application/pdf"
                var displayName = "Machinery_Quotation_${System.currentTimeMillis()}"
                var reportedSize = 0L

                resolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) {
                            cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                        }
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            reportedSize = cursor.getLong(sizeIdx)
                        }
                    }
                }

                val ext = displayName.substringAfterLast('.', "").take(8).ifBlank {
                    when {
                        mimeType.contains("pdf", ignoreCase = true) -> "pdf"
                        mimeType.contains("png", ignoreCase = true) -> "png"
                        mimeType.contains("jpeg", ignoreCase = true) || mimeType.contains("jpg", ignoreCase = true) -> "jpg"
                        else -> "dat"
                    }
                }
                val dir = File(context.filesDir, "quotations").apply { mkdirs() }
                val dest = File(dir, "quote_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.$ext")
                resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { out -> input.copyTo(out) }
                } ?: throw IllegalStateException("Unable to read selected quotation file")

                val finalSize = if (dest.length() > 0L) dest.length() else reportedSize
                val quotation = MachineryQuotation(
                    id = "MQ_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
                    fileName = displayName,
                    localFilePath = dest.absolutePath,
                    mimeType = mimeType,
                    fileSizeBytes = finalSize
                )

                var targetInput: ProjectInput? = null
                var rates: Map<String, Pair<Double, Double>> = emptyMap()
                _uiState.update { state ->
                    val updated = state.input.copy(
                        machineryQuotations = state.input.machineryQuotations + quotation
                    )
                    targetInput = updated
                    rates = state.customIndustryRates
                    state.copy(
                        input = updated,
                        statusMessage = "Uploaded machinery quotation: $displayName"
                    )
                }
                targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(statusMessage = "Could not attach quotation: ${e.localizedMessage ?: "File unreadable"}")
                }
            }
        }
    }

    fun updateMachineryQuotationDetails(
        quotationId: String,
        vendorName: String,
        quotedAmount: Double?,
        syncMachineryCostAndLoan: Boolean = true
    ) {
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val updatedList = state.input.machineryQuotations.map { q ->
                if (q.id == quotationId) {
                    q.copy(
                        vendorName = vendorName.trim(),
                        quotedAmount = quotedAmount?.takeIf { it > 0.0 }
                    )
                } else q
            }
            val quotedSum = updatedList.mapNotNull { it.quotedAmount }.sum()
            val shouldSync = syncMachineryCostAndLoan && quotedSum > 0.0 && state.input.loanType != LoanType.OD_CC
            val updatedLoan = if (shouldSync) {
                FinancialProjectionCalculator.computeLoanAmountFromMachineryCost(
                    machineryCost = quotedSum,
                    promoterContributionPct = state.input.promoterContributionPct,
                    loanType = state.input.loanType,
                    termLoanSplitPct = state.input.termLoanSplitPct
                )
            } else {
                state.input.loanAmountRequired
            }
            val updated = state.input.copy(
                machineryQuotations = updatedList,
                machineryCostOverride = if (shouldSync) quotedSum else state.input.machineryCostOverride,
                loanAmountRequired = updatedLoan
            )
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(
                input = updated,
                defaultSetupVersion = if (shouldSync) state.defaultSetupVersion + 1 else state.defaultSetupVersion,
                statusMessage = if (shouldSync) {
                    "Updated machinery cost (${FormatUtils.formatInrCompact(quotedSum)}) & loan amount (${FormatUtils.formatInrCompact(updatedLoan)})"
                } else {
                    "Updated quotation details"
                }
            )
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
    }

    fun removeMachineryQuotation(quotationId: String) {
        val removed = _uiState.value.input.machineryQuotations.firstOrNull { it.id == quotationId }
        var targetInput: ProjectInput? = null
        var rates: Map<String, Pair<Double, Double>> = emptyMap()
        _uiState.update { state ->
            val updated = state.input.copy(
                machineryQuotations = state.input.machineryQuotations.filterNot { it.id == quotationId }
            )
            targetInput = updated
            rates = state.customIndustryRates
            state.copy(
                input = updated,
                statusMessage = "Removed quotation ${removed?.fileName.orEmpty()}".trim()
            )
        }
        targetInput?.let { scheduleRecompute(it, rates, debounceMs = 0L) }
        if (removed != null && removed.localFilePath.isNotBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { File(removed.localFilePath).delete() }
            }
        }
    }

    fun createQuotationViewIntent(quotation: MachineryQuotation): Intent? {
        val file = File(quotation.localFilePath)
        if (!file.exists()) return null
        val context = getApplication<Application>()
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, quotation.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * Unified Home & Customize CTA: switches immediately to the interactive 22-Section Report
     * (with watermarked preview when unpaid) and saves the draft to My Reports in the background.
     */
    fun generateAndOpenReport() {
        generateReportFromHome(goToSavedReports = false)
    }

    fun generateAndOpenCma() {
        generateReportFromHome(goToSavedReports = false, destinationTab = AppTab.CMA)
    }

    fun generateReportFromHome(
        goToSavedReports: Boolean = false,
        destinationTab: AppTab? = null
    ) {
        val current = _uiState.value
        val existing = current.activeSavedReport
        if (!LoanReportUiState.FREE_FOR_ALL_MODE && existing != null && existing.isMateriallyDifferentFrom(current.input)) {
            _uiState.update { it.copy(showMaterialChangeDialog = true) }
            return
        }

        val isBrandNewReport = existing == null && current.activeReportId.isNullOrBlank()
        val targetReportId = current.activeReportId?.takeIf { it.isNotBlank() }
            ?: "REP_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(8).uppercase()}"
        val destination = destinationTab ?: if (goToSavedReports) AppTab.MY_REPORTS else AppTab.REPORT
        val message = when (destination) {
            AppTab.MY_REPORTS -> "Report generated & saved in My Reports"
            AppTab.CMA -> "CMA 1–6 Data ready & saved automatically"
            else -> "Project report ready & saved automatically"
        }

        val alreadySynced = current.report.input == current.input
        val onlyMetadataChanged = !alreadySynced &&
            current.report.input.financialCoreKey() == current.input.financialCoreKey()

        if (alreadySynced || onlyMetadataChanged) {
            // Instant zero-jank switch in a single atomic state update (zero financial math needed)
            val readyReport = if (alreadySynced) {
                current.report
            } else {
                FinancialEngine.refreshMetadataOnly(current.report, current.input)
            }
            _uiState.update { state ->
                state.copy(
                    activeReportId = targetReportId,
                    report = if (state.input == current.input) readyReport else state.report,
                    activeTab = destination,
                    statusMessage = message
                )
            }
            maybeSchedulePreviewPrewarmForTab(destination, delayMs = 0L)
            viewModelScope.launch(Dispatchers.IO) {
                val saveResult = firestoreRepo.saveReport(
                    reportIdOverride = targetReportId,
                    existingReport = existing,
                    userId = currentUser.uid,
                    userEmail = currentUser.email.orEmpty(),
                    input = current.input,
                    industryName = readyReport.template.name,
                    sectionOverrides = current.sectionOverrides,
                    checklist = current.checklist,
                    markAsUnpaidReady = true,
                    knownNewDocument = isBrandNewReport
                )
                saveResult.onFailure { err ->
                    _uiState.update {
                        it.copy(statusMessage = "Could not save report: ${err.localizedMessage}")
                    }
                }
            }
        } else {
            // Compute latest lite report off-main first (~1ms), then switch tabs in ONE atomic update
            recomputeJob?.cancel()
            recomputeJob = null
            viewModelScope.launch {
                val freshReport = withContext(Dispatchers.Default) {
                    FinancialEngine.generate(current.input, current.customIndustryRates)
                }
                _uiState.update { state ->
                    state.copy(
                        activeReportId = targetReportId,
                        report = if (state.input == current.input) freshReport else state.report,
                        activeTab = destination,
                        statusMessage = message
                    )
                }
                maybeSchedulePreviewPrewarmForTab(destination, delayMs = 0L)
                val latest = _uiState.value
                withContext(Dispatchers.IO) {
                    val saveResult = firestoreRepo.saveReport(
                        reportIdOverride = targetReportId,
                        existingReport = existing,
                        userId = currentUser.uid,
                        userEmail = currentUser.email.orEmpty(),
                        input = latest.input,
                        industryName = latest.report.template.name,
                        sectionOverrides = latest.sectionOverrides,
                        checklist = latest.checklist,
                        markAsUnpaidReady = true,
                        knownNewDocument = isBrandNewReport
                    )
                    saveResult.onFailure { err ->
                        _uiState.update {
                            it.copy(statusMessage = "Could not save report: ${err.localizedMessage}")
                        }
                    }
                }
            }
        }
    }

    // ==================== SAVED REPORTS (MY REPORTS) ====================

    fun startNewReport() {
        recomputeJob?.cancel()
        previewGenerationJob?.cancel()
        invalidateWatermarkedPreviewCache()
        val rates = _uiState.value.customIndustryRates
        val fresh = FinancialDefaultSetup.defaultNewProject(customRates = rates)
        _uiState.update { state ->
            state.copy(
                activeReportId = null,
                defaultSetupVersion = state.defaultSetupVersion + 1,
                input = fresh,
                sectionOverrides = emptyMap(),
                checklist = IndustryTemplateLibrary.defaultSupportingDocuments(),
                lastGeneratedPdf = null,
                watermarkedPreview = WatermarkedPreviewState(),
                showMaterialChangeDialog = false,
                activeTab = AppTab.HOME,
                statusMessage = "Started a new loan project report"
            )
        }
        scheduleRecompute(fresh, rates, debounceMs = 0L)
    }

    fun cloneCurrentInputsAsNewReport() {
        _uiState.update { state ->
            state.copy(
                activeReportId = null,
                lastGeneratedPdf = null,
                showMaterialChangeDialog = false
            )
        }
        saveCurrentReport(markAsUnpaidReady = true, silent = false)
    }

    fun dismissMaterialChangeDialog() {
        _uiState.update { it.copy(showMaterialChangeDialog = false) }
    }

    fun openSavedReport(
        record: SavedReportRecord,
        targetTab: AppTab = AppTab.REPORT
    ) {
        recomputeJob?.cancel()
        previewGenerationJob?.cancel()
        invalidateWatermarkedPreviewCache()
        val rates = _uiState.value.customIndustryRates
        recomputeJob = viewModelScope.launch(Dispatchers.Default) {
            val payload = ProjectInputSerializer.deserialize(record.inputJson)
            val input = payload?.input ?: FinancialDefaultSetup.createDefaultInput(
                industryId = record.industryId,
                loanAmountRequired = record.loanAmount,
                loanType = runCatching { LoanType.valueOf(record.loanType) }.getOrDefault(LoanType.TERM_LOAN),
                applicantBusinessName = record.businessName,
                customRates = rates
            ).copy(proprietorName = record.proprietorName)
            val generated = FinancialEngine.generate(input, rates)
            _uiState.update { state ->
                state.copy(
                    activeReportId = record.reportId,
                    defaultSetupVersion = state.defaultSetupVersion + 1,
                    input = input,
                    report = generated,
                    sectionOverrides = payload?.sectionOverrides ?: emptyMap(),
                    checklist = payload?.checklist ?: IndustryTemplateLibrary.defaultSupportingDocuments(),
                    lastGeneratedPdf = null,
                    activeTab = targetTab,
                    watermarkedPreview = WatermarkedPreviewState(),
                    statusMessage = "Loaded ${record.businessName.ifBlank { record.industryName }}"
                )
            }
            maybeSchedulePreviewPrewarmForTab(targetTab, delayMs = 0L)
        }
    }

    fun cloneSavedReport(record: SavedReportRecord) {
        recomputeJob?.cancel()
        previewGenerationJob?.cancel()
        invalidateWatermarkedPreviewCache()
        val rates = _uiState.value.customIndustryRates
        recomputeJob = viewModelScope.launch(Dispatchers.Default) {
            val payload = ProjectInputSerializer.deserialize(record.inputJson)
            val sourceInput = payload?.input ?: FinancialDefaultSetup.createDefaultInput(
                industryId = record.industryId,
                loanAmountRequired = record.loanAmount,
                loanType = runCatching { LoanType.valueOf(record.loanType) }.getOrDefault(LoanType.TERM_LOAN),
                applicantBusinessName = record.businessName,
                customRates = rates
            ).copy(proprietorName = record.proprietorName)
            val baseName = sourceInput.applicantBusinessName.ifBlank { record.businessName.ifBlank { record.industryName } }
            val clonedInput = sourceInput.copy(
                applicantBusinessName = if (baseName.endsWith("(Copy)")) baseName else "$baseName (Copy)"
            )
            val generated = FinancialEngine.generate(clonedInput, rates)
            _uiState.update { state ->
                state.copy(
                    activeReportId = null,
                    defaultSetupVersion = state.defaultSetupVersion + 1,
                    input = clonedInput,
                    report = generated,
                    sectionOverrides = payload?.sectionOverrides ?: emptyMap(),
                    checklist = payload?.checklist ?: IndustryTemplateLibrary.defaultSupportingDocuments(),
                    lastGeneratedPdf = null,
                    activeTab = AppTab.INPUT,
                    watermarkedPreview = WatermarkedPreviewState(),
                    statusMessage = "Cloned \"${clonedInput.applicantBusinessName}\" — ready to edit"
                )
            }
            saveCurrentReport(markAsUnpaidReady = true, silent = true)
        }
    }

    fun saveCurrentReport(markAsUnpaidReady: Boolean = false, silent: Boolean = false) {
        val current = _uiState.value
        val existing = current.activeSavedReport
        if (!LoanReportUiState.FREE_FOR_ALL_MODE && existing != null && existing.isMateriallyDifferentFrom(current.input)) {
            _uiState.update { it.copy(showMaterialChangeDialog = true) }
            return
        }

        // Assign a stable reportId synchronously so concurrent saves or checkout never duplicate drafts
        val targetReportId = current.activeReportId?.takeIf { it.isNotBlank() }
            ?: "REP_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(8).uppercase()}"
        _uiState.update { it.copy(activeReportId = targetReportId, isSavingDraft = true) }

        viewModelScope.launch {
            val state = ensureReportSyncedOffMain()
            val result = firestoreRepo.saveReport(
                reportIdOverride = targetReportId,
                existingReport = existing,
                userId = currentUser.uid,
                userEmail = currentUser.email.orEmpty(),
                input = state.input,
                industryName = state.report.template.name,
                sectionOverrides = state.sectionOverrides,
                checklist = state.checklist,
                markAsUnpaidReady = markAsUnpaidReady
            )
            result.onSuccess { savedId ->
                _uiState.update {
                    it.copy(
                        activeReportId = savedId,
                        isSavingDraft = false,
                        statusMessage = if (silent) it.statusMessage else "Report saved to My Reports"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSavingDraft = false,
                        statusMessage = "Could not save report: ${err.localizedMessage}"
                    )
                }
            }
        }
    }

    fun deleteDraftReport(record: SavedReportRecord) {
        if (record.paidUnlocked) {
            _uiState.update { it.copy(statusMessage = "Paid purchase reports cannot be deleted.") }
            return
        }
        viewModelScope.launch {
            firestoreRepo.deleteDraftReport(record.reportId)
                .onSuccess {
                    _uiState.update { state ->
                        val nextActive = if (state.activeReportId == record.reportId) null else state.activeReportId
                        state.copy(activeReportId = nextActive, statusMessage = "Draft deleted")
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(statusMessage = "Delete failed: ${err.localizedMessage}") }
                }
        }
    }

    // ==================== PAY-PER-REPORT CHECKOUT & VERIFICATION ====================

    fun openCheckoutForCurrentReport(preferredTier: ReportPackageTier = ReportPackageTier.WITH_CMA) {
        if (LoanReportUiState.FREE_FOR_ALL_MODE) return
        val state = _uiState.value
        val existing = state.activeSavedReport

        // If user edited a paid report into a materially different business/loan, require creating a new report first
        if (existing != null && existing.isMateriallyDifferentFrom(state.input)) {
            _uiState.update { it.copy(showMaterialChangeDialog = true) }
            return
        }

        // Prevent duplicate purchase if already unlocked at full bundle
        if (existing != null && existing.paidUnlocked && existing.tierEnum == ReportPackageTier.WITH_CMA_EXCEL) {
            _uiState.update { it.copy(statusMessage = "This report is already unlocked for all formats. Download anytime at no extra cost.") }
            return
        }

        val unlockedRank = existing?.tierEnum?.rank ?: 0
        val defaultTier = when {
            preferredTier.rank > unlockedRank -> preferredTier
            unlockedRank < ReportPackageTier.WITH_CMA_EXCEL.rank -> ReportPackageTier.WITH_CMA_EXCEL
            else -> ReportPackageTier.WITH_CMA_EXCEL
        }

        // Check if there is an existing PENDING order for this report so we resume/recover rather than duplicate-charging
        val existingPending = existing?.reportId?.let { repId ->
            state.myOrders.firstOrNull { it.reportId == repId && it.statusEnum == PaymentStatus.PENDING }
        }
        if (existingPending != null) {
            _uiState.update {
                it.copy(
                    checkout = CheckoutSessionState(
                        isVisible = true,
                        phase = CheckoutPhase.GATEWAY_PAYMENT,
                        selectedTier = existingPending.tierEnum,
                        selectedAddOnIds = existingPending.addOnIds.toSet(),
                        activeOrder = existingPending,
                        errorMessage = "Resuming your existing unpaid order (${existingPending.orderId}) to prevent duplicate charges."
                    )
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                checkout = CheckoutSessionState(
                    isVisible = true,
                    phase = CheckoutPhase.SELECT_PACKAGE,
                    selectedTier = defaultTier,
                    selectedAddOnIds = existing?.unlockedAddOnIds?.toSet() ?: emptySet(),
                    activeOrder = null,
                    errorMessage = null
                )
            )
        }
        refreshCheckoutLoyaltyQuote()
    }

    fun closeCheckout() {
        _uiState.update { it.copy(checkout = CheckoutSessionState()) }
    }

    fun selectCheckoutTier(tier: ReportPackageTier) {
        _uiState.update { it.copy(checkout = it.checkout.copy(selectedTier = tier, errorMessage = null)) }
        refreshCheckoutLoyaltyQuote()
    }

    fun toggleCheckoutAddOn(addOnId: String) {
        _uiState.update { state ->
            val current = state.checkout.selectedAddOnIds
            val next = if (addOnId in current) current - addOnId else current + addOnId
            state.copy(checkout = state.checkout.copy(selectedAddOnIds = next, errorMessage = null))
        }
        refreshCheckoutLoyaltyQuote()
    }

    fun updateCheckoutCouponCode(code: String) {
        _uiState.update { it.copy(checkout = it.checkout.copy(couponCodeInput = code.trim().uppercase())) }
        refreshCheckoutLoyaltyQuote()
    }

    private fun refreshCheckoutLoyaltyQuote() {
        viewModelScope.launch {
            val state = _uiState.value
            val pricing = state.pricingConfig
            val tier = state.checkout.selectedTier
            val eligibleCharge = pricing.priceForPackage(tier)
            val addOnCharge = pricing.parseAddOns()
                .filter { it.enabled && it.id in state.checkout.selectedAddOnIds }
                .sumOf { it.priceInr }
            val previousPaidCredit = state.activeSavedReport?.takeIf { it.paidUnlocked }?.paidPriceInr ?: 0.0
            val quoteRes = loyaltyBackendService.fetchDiscountQuote(
                pricingConfig = pricing,
                eligibleReportChargeInr = eligibleCharge,
                addOnChargeInr = addOnCharge,
                alreadyPaidCreditInr = previousPaidCredit,
                couponCode = state.checkout.couponCodeInput,
                cachedMembership = state.loyaltyMembership,
                settings = state.membershipSettings
            )
            quoteRes.onSuccess { quote ->
                _uiState.update { s ->
                    if (s.checkout.isVisible) {
                        s.copy(checkout = s.checkout.copy(loyaltyQuote = quote))
                    } else {
                        s
                    }
                }
            }
        }
    }

    fun selectCheckoutMethod(method: PaymentMethodOption) {
        _uiState.update { it.copy(checkout = it.checkout.copy(selectedMethod = method, errorMessage = null)) }
    }

    fun createCheckoutOrder() {
        viewModelScope.launch {
            _uiState.update { it.copy(checkout = it.checkout.copy(isBusy = true, errorMessage = null)) }

            val state = ensureReportSyncedOffMain()
            val tier = state.checkout.selectedTier
            val addOnIds = state.checkout.selectedAddOnIds.toList()
            val pricing = state.pricingConfig

            // 1. Always save latest report inputs to Firestore before creating order
            val targetReportId = state.activeReportId?.takeIf { it.isNotBlank() }
                ?: "REP_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(8).uppercase()}"
            val saveRes = firestoreRepo.saveReport(
                reportIdOverride = targetReportId,
                existingReport = state.activeSavedReport,
                userId = currentUser.uid,
                userEmail = currentUser.email.orEmpty(),
                input = state.input,
                industryName = state.report.template.name,
                sectionOverrides = state.sectionOverrides,
                checklist = state.checklist,
                markAsUnpaidReady = true
            )
            val reportId = saveRes.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        checkout = it.checkout.copy(
                            isBusy = false,
                            errorMessage = "Failed to save report draft before checkout: ${err.localizedMessage}"
                        )
                    )
                }
                return@launch
            }
            _uiState.update { it.copy(activeReportId = reportId) }

            // 2. Duplicate purchase protection: check if already VERIFIED_PAID for same or higher tier
            val existingPaidForReport = state.myOrders.firstOrNull {
                it.reportId == reportId &&
                    it.statusEnum == PaymentStatus.VERIFIED_PAID &&
                    it.tierEnum.rank >= tier.rank
            }
            if (existingPaidForReport != null) {
                _uiState.update {
                    it.copy(
                        checkout = it.checkout.copy(
                            isBusy = false,
                            errorMessage = "This report package was already purchased (Order ${existingPaidForReport.orderId}). No duplicate charge allowed."
                        )
                    )
                }
                return@launch
            }

            // 3. Fetch authoritative backend loyalty discount & tax quote before payment
            val previousPaidCredit = state.activeSavedReport?.takeIf { it.paidUnlocked }?.paidPriceInr ?: 0.0
            val eligibleCharge = pricing.priceForPackage(tier)
            val addOnCharge = pricing.parseAddOns()
                .filter { it.enabled && it.id in state.checkout.selectedAddOnIds }
                .sumOf { it.priceInr }
            val quoteRes = loyaltyBackendService.fetchDiscountQuote(
                pricingConfig = pricing,
                eligibleReportChargeInr = eligibleCharge,
                addOnChargeInr = addOnCharge,
                alreadyPaidCreditInr = previousPaidCredit,
                couponCode = state.checkout.couponCodeInput,
                cachedMembership = state.loyaltyMembership,
                settings = state.membershipSettings
            )
            val verifiedQuote = quoteRes.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        checkout = it.checkout.copy(
                            isBusy = false,
                            errorMessage = err.localizedMessage ?: "Unable to verify loyalty discount with backend."
                        )
                    )
                }
                return@launch
            }
            val amountInr = verifiedQuote.finalPayableInr
            val addOnSummary = pricing.parseAddOns()
                .filter { it.id in addOnIds }
                .joinToString(", ") { it.name }

            // 4. Create unique gateway order (server-side in LIVE/configured mode, sandbox in TEST mode)
            val createdOrderRes = paymentService.createOrder(
                pricing = pricing,
                reportId = reportId,
                tier = tier,
                addOnIds = addOnIds,
                amountInr = amountInr
            )
            val createdGatewayOrder = createdOrderRes.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        checkout = it.checkout.copy(
                            isBusy = false,
                            errorMessage = err.localizedMessage ?: "Unable to create payment order."
                        )
                    )
                }
                return@launch
            }

            // 5. Persist PENDING order record in Firestore with applied loyalty discount snapshot
            val persistedRes = firestoreRepo.createPendingOrder(
                createdGatewayOrder = createdGatewayOrder,
                userId = currentUser.uid,
                userEmail = currentUser.email.orEmpty(),
                reportId = reportId,
                businessName = state.input.applicantBusinessName,
                industryName = state.report.template.name,
                loanAmount = state.input.loanAmountRequired,
                tier = tier,
                addOnIds = addOnIds,
                addOnSummary = addOnSummary,
                priceInr = amountInr,
                loyaltyQuote = verifiedQuote
            )

            persistedRes.onSuccess { orderRecord ->
                _uiState.update {
                    it.copy(
                        checkout = it.checkout.copy(
                            isBusy = false,
                            phase = CheckoutPhase.GATEWAY_PAYMENT,
                            activeOrder = orderRecord,
                            errorMessage = null
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        checkout = it.checkout.copy(
                            isBusy = false,
                            errorMessage = "Could not record order: ${err.localizedMessage}"
                        )
                    )
                }
            }
        }
    }

    fun executeAndVerifyPayment(testOutcome: TestCheckoutOutcome = TestCheckoutOutcome.SUCCESS) {
        val state = _uiState.value
        val order = state.checkout.activeOrder ?: return
        val method = state.checkout.selectedMethod

        viewModelScope.launch {
            _uiState.update { it.copy(checkout = it.checkout.copy(isBusy = true, errorMessage = null)) }

            val verificationRes = paymentService.verifyPayment(
                pricing = state.pricingConfig,
                order = order,
                paymentMethod = method,
                gatewayPaymentId = "",
                gatewaySignature = "",
                testOutcome = testOutcome
            )

            val result = verificationRes.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        checkout = it.checkout.copy(
                            isBusy = false,
                            errorMessage = err.localizedMessage ?: "Verification error."
                        )
                    )
                }
                return@launch
            }

            when {
                result.verified && result.paymentStatus == PaymentStatus.VERIFIED_PAID -> {
                    val unlockRes = firestoreRepo.completeVerifiedPaymentAndUnlock(
                        order = order,
                        paymentTransactionId = result.paymentTransactionId,
                        paymentMethod = method,
                        verificationSource = result.verificationSource,
                        currentBusinessName = state.input.applicantBusinessName,
                        currentIndustryId = state.input.industryId,
                        currentLoanAmount = state.input.loanAmountRequired,
                        previousPaidPriceInr = state.activeSavedReport?.takeIf { it.paidUnlocked }?.paidPriceInr ?: 0.0,
                        existingUnlockedAddOns = state.activeSavedReport?.unlockedAddOnIds ?: emptyList()
                    )
                    unlockRes.onSuccess {
                        // Record idempotent loyalty transaction via trusted backend (excludes TEST transactions)
                        val isTestGateway = order.gatewayMode.equals("TEST", ignoreCase = true)
                        val loyaltyTx = ReportTransactionRecord(
                            transactionId = result.paymentTransactionId,
                            orderId = order.orderId,
                            reportId = order.reportId,
                            userId = currentUser.uid,
                            userEmail = currentUser.email.orEmpty(),
                            businessName = order.businessName,
                            reportPackage = order.reportPackage,
                            originalPriceInr = if (order.originalPriceInr > 0) order.originalPriceInr else order.priceInr,
                            eligibleChargeInr = state.checkout.loyaltyQuote?.eligibleReportChargeInr ?: order.priceInr,
                            addOnChargeInr = state.checkout.loyaltyQuote?.addOnChargeInr ?: 0.0,
                            membershipId = order.membershipId,
                            membershipStatusAtPurchase = state.loyaltyMembership?.status ?: MembershipStatus.NOT_QUALIFIED.code,
                            discountPct = order.membershipDiscountPct,
                            discountAmountInr = order.membershipDiscountAmountInr,
                            taxRatePct = order.taxRatePct,
                            taxAmountInr = order.taxAmountInr,
                            couponCode = order.couponCode,
                            finalPayableInr = order.priceInr,
                            paymentStatus = PaymentStatus.VERIFIED_PAID.code,
                            gatewayMode = order.gatewayMode,
                            completedFlag = true,
                            refundedFlag = false,
                            cancelledFlag = false,
                            testTransactionFlag = isTestGateway
                        )
                        viewModelScope.launch {
                            val synced = loyaltyBackendService.notifyBackendOfVerifiedPayment(state.pricingConfig, loyaltyTx)
                            if (synced.getOrDefault(false) == false && _uiState.value.isAdmin) {
                                loyaltyRepo.adminRecordTransactionAndEvaluate(loyaltyTx, currentUser.email.orEmpty())
                            }
                        }
                        _uiState.update {
                            it.copy(
                                checkout = it.checkout.copy(
                                    isBusy = false,
                                    phase = CheckoutPhase.SUCCESS,
                                    verifiedTransactionId = result.paymentTransactionId,
                                    errorMessage = null
                                ),
                                statusMessage = "Payment verified! Report unlocked for download."
                            )
                        }
                    }.onFailure { err ->
                        _uiState.update {
                            it.copy(
                                checkout = it.checkout.copy(
                                    isBusy = false,
                                    phase = CheckoutPhase.FAILED,
                                    errorMessage = "Payment verified but unlocking failed: ${err.localizedMessage}. Use Recovery in My Reports."
                                )
                            )
                        }
                    }
                }
                result.paymentStatus == PaymentStatus.PENDING -> {
                    val note = result.failureReason.ifBlank {
                        "Payment interruption before confirmation. Tap Recover to verify & unlock without paying again."
                    }
                    firestoreRepo.markOrderInterruptedPending(order.orderId, note, method)
                    _uiState.update {
                        it.copy(
                            checkout = CheckoutSessionState(),
                            statusMessage = note
                        )
                    }
                }
                else -> {
                    firestoreRepo.markOrderFailed(
                        orderId = order.orderId,
                        failureReason = result.failureReason.ifBlank { "Payment declined or failed verification." },
                        paymentMethod = method
                    )
                    _uiState.update {
                        it.copy(
                            checkout = it.checkout.copy(
                                isBusy = false,
                                phase = CheckoutPhase.FAILED,
                                errorMessage = result.failureReason.ifBlank { "Payment failed. Your draft is saved." }
                            )
                        )
                    }
                }
            }
        }
    }

    fun retryAfterFailedPayment() {
        _uiState.update {
            it.copy(
                checkout = it.checkout.copy(
                    phase = CheckoutPhase.SELECT_PACKAGE,
                    activeOrder = null,
                    errorMessage = null
                )
            )
        }
    }

    fun recoverPendingOrder(order: PaymentOrderRecord, silentIfStillPending: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRecoveringPayment = true) }
            val statusRes = paymentService.checkPendingOrderStatus(_uiState.value.pricingConfig, order)
            statusRes.onSuccess { result ->
                if (result.verified && result.paymentStatus == PaymentStatus.VERIFIED_PAID) {
                    val targetReport = _uiState.value.myReports.firstOrNull { it.reportId == order.reportId }
                    firestoreRepo.completeVerifiedPaymentAndUnlock(
                        order = order,
                        paymentTransactionId = result.paymentTransactionId,
                        paymentMethod = runCatching { PaymentMethodOption.valueOf(order.paymentMethod) }
                            .getOrDefault(PaymentMethodOption.UPI),
                        verificationSource = result.verificationSource,
                        currentBusinessName = targetReport?.businessName ?: order.businessName,
                        currentIndustryId = targetReport?.industryId ?: "manufacturing",
                        currentLoanAmount = targetReport?.loanAmount ?: order.loanAmount,
                        previousPaidPriceInr = targetReport?.takeIf { it.paidUnlocked }?.paidPriceInr ?: 0.0,
                        existingUnlockedAddOns = targetReport?.unlockedAddOnIds ?: emptyList()
                    ).onSuccess {
                        _uiState.update {
                            it.copy(
                                isRecoveringPayment = false,
                                statusMessage = "Recovered payment (${order.orderId})! Report unlocked without charging again."
                            )
                        }
                    }.onFailure { err ->
                        _uiState.update {
                            it.copy(
                                isRecoveringPayment = false,
                                statusMessage = "Recovery unlock error: ${err.localizedMessage}"
                            )
                        }
                    }
                } else if (result.paymentStatus == PaymentStatus.FAILED) {
                    firestoreRepo.markOrderFailed(order.orderId, result.failureReason.ifBlank { "Payment failed at gateway" })
                    _uiState.update {
                        it.copy(
                            isRecoveringPayment = false,
                            statusMessage = "Order ${order.orderId} failed at gateway. You can safely retry payment."
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isRecoveringPayment = false,
                            statusMessage = if (silentIfStillPending) it.statusMessage
                            else "Order ${order.orderId} is still awaiting gateway confirmation."
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isRecoveringPayment = false,
                        statusMessage = if (silentIfStillPending) it.statusMessage
                        else "Could not recover payment: ${err.localizedMessage}"
                    )
                }
            }
        }
    }

    // ==================== ADMIN PANEL OPERATIONS ====================

    fun adminSavePricingConfig(updatedConfig: PricingConfig, auditReason: String) {
        if (!_uiState.value.isAdmin) return
        viewModelScope.launch {
            val res = firestoreRepo.savePricingConfig(
                config = updatedConfig.sanitizedWithMinimumFloor(),
                adminUid = currentUser.uid,
                adminEmail = currentUser.email.orEmpty(),
                auditReason = auditReason
            )
            res.onSuccess {
                _uiState.update { it.copy(statusMessage = "Pricing & gateway settings saved with audit log") }
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = "Failed to save settings: ${err.localizedMessage}") }
            }
        }
    }

    fun adminUpdateOrderStatusWithAudit(
        order: PaymentOrderRecord,
        newStatus: PaymentStatus,
        action: AuditAction,
        reason: String,
        manualTxnId: String = ""
    ) {
        if (!_uiState.value.isAdmin) return
        viewModelScope.launch {
            val res = firestoreRepo.adminModifyPaymentOrderWithAudit(
                order = order,
                newStatus = newStatus,
                action = action,
                reason = reason,
                adminUid = currentUser.uid,
                adminEmail = currentUser.email.orEmpty(),
                manualTxnId = manualTxnId
            )
            res.onSuccess {
                _uiState.update { it.copy(statusMessage = "Updated order ${order.orderId} to ${newStatus.label} (audit logged)") }
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = "Admin update rejected: ${err.localizedMessage}") }
            }
        }
    }

    // ==================== LOYALTY MEMBERSHIP, REFERRALS & ADMIN CONTROLS ====================

    fun showStatusToast(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun redeemReferralCode(rawCode: String) {
        val code = rawCode.trim().uppercase()
        if (code.length < 5) {
            _uiState.update { it.copy(statusMessage = "Please enter a valid referral code.") }
            return
        }
        val ownCode = _uiState.value.userAccount?.referralCode.orEmpty()
        if (ownCode.isNotBlank() && ownCode.equals(code, ignoreCase = true)) {
            _uiState.update { it.copy(statusMessage = "Self-referrals are not permitted.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isRedeemingReferral = true) }
            val res = loyaltyBackendService.registerReferralViaBackend(_uiState.value.pricingConfig, code)
            res.onSuccess {
                _uiState.update {
                    it.copy(
                        isRedeemingReferral = false,
                        statusMessage = "Referral code $code registered successfully!"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isRedeemingReferral = false,
                        statusMessage = err.localizedMessage ?: "Unable to apply referral code."
                    )
                }
            }
        }
    }

    fun markLoyaltyNotificationRead(notifId: String) {
        viewModelScope.launch {
            loyaltyRepo.markNotificationRead(notifId)
        }
    }

    fun markAllLoyaltyNotificationsRead() {
        val unreadIds = _uiState.value.loyaltyNotifications.filter { !it.readFlag }.map { it.notifId }
        if (unreadIds.isEmpty()) return
        viewModelScope.launch {
            loyaltyRepo.markAllNotificationsRead(unreadIds)
            _uiState.update { it.copy(statusMessage = "All membership alerts marked as read") }
        }
    }

    fun adminSaveMembershipSettings(updated: MembershipSettingsRecord) {
        if (!_uiState.value.isAdmin) return
        viewModelScope.launch {
            loyaltyRepo.saveMembershipSettings(updated, currentUser.email.orEmpty())
                .onSuccess {
                    _uiState.update { it.copy(statusMessage = "Loyalty program settings saved") }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(statusMessage = "Failed to save loyalty settings: ${err.localizedMessage}") }
                }
        }
    }

    fun adminChangeMembershipStatus(
        targetMembership: LoyaltyMembershipRecord,
        targetStatus: MembershipStatus,
        reason: String
    ) {
        if (!_uiState.value.isAdmin) return
        viewModelScope.launch {
            val backendRes = loyaltyBackendService.updateMembershipStatusViaBackend(
                pricingConfig = _uiState.value.pricingConfig,
                targetUid = targetMembership.userId,
                targetStatus = targetStatus,
                reason = reason
            )
            if (backendRes.isSuccess && backendRes.getOrDefault(false)) {
                _uiState.update {
                    it.copy(statusMessage = "Membership updated to ${targetStatus.label} via backend")
                }
                return@launch
            }
            val directRes = loyaltyRepo.adminUpdateMembershipStatus(
                targetMembership = targetMembership,
                targetStatus = targetStatus,
                reason = reason,
                adminUid = currentUser.uid,
                adminEmail = currentUser.email.orEmpty(),
                supportContact = _uiState.value.membershipSettings.supportEmail
            )
            directRes.onSuccess {
                _uiState.update { it.copy(statusMessage = "Membership updated to ${targetStatus.label}") }
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = "Status change failed: ${err.localizedMessage}") }
            }
        }
    }

    fun adminEvaluateMembershipRenewal(targetMembership: LoyaltyMembershipRecord) {
        if (!_uiState.value.isAdmin) return
        viewModelScope.launch {
            loyaltyRepo.adminEvaluateRenewalNow(targetMembership)
                .onSuccess { eval ->
                    val msg = when {
                        eval.renewed -> "Membership renewed at ${eval.membership.currentDiscountPct}% discount"
                        eval.expired -> "Membership expired (under 5 annual reports)"
                        else -> "Membership cycle still active (${eval.membership.annualEligibleReportCount} eligible reports)"
                    }
                    _uiState.update { it.copy(statusMessage = msg) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(statusMessage = "Renewal check failed: ${err.localizedMessage}") }
                }
        }
    }

    // ==================== CONSULTANT BRANDING & RATES ====================

    fun saveConsultantProfile(profile: ConsultantProfile) {
        viewModelScope.launch {
            prefsRepo.saveConsultantProfile(profile)
            _uiState.update { it.copy(statusMessage = "Consultant branding saved") }
        }
    }

    fun saveLogoFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val context = getApplication<Application>()
                val previousPath = _uiState.value.consultantProfile.logoFilePath
                val dir = File(context.filesDir, "branding").apply { mkdirs() }
                val dest = File(dir, "consultant_logo_${System.currentTimeMillis()}.png")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { out -> input.copyTo(out) }
                }
                val updated = _uiState.value.consultantProfile.copy(logoFilePath = dest.absolutePath)
                prefsRepo.saveConsultantProfile(updated)
                if (previousPath.isNotBlank() && previousPath != dest.absolutePath) {
                    runCatching { File(previousPath).delete() }
                }
                _uiState.update { it.copy(statusMessage = "Consultant logo updated") }
            } catch (e: Exception) {
                _uiState.update { it.copy(statusMessage = "Could not load logo: ${e.message}") }
            }
        }
    }

    fun removeLogo() {
        val previousPath = _uiState.value.consultantProfile.logoFilePath
        viewModelScope.launch(Dispatchers.IO) {
            val updated = _uiState.value.consultantProfile.copy(logoFilePath = "")
            prefsRepo.saveConsultantProfile(updated)
            if (previousPath.isNotBlank()) runCatching { File(previousPath).delete() }
        }
    }

    fun saveSignatureBitmap(bitmap: Bitmap) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val context = getApplication<Application>()
                val previousPath = _uiState.value.consultantProfile.signatureFilePath
                val dir = File(context.filesDir, "branding").apply { mkdirs() }
                val dest = File(dir, "consultant_signature_${System.currentTimeMillis()}.png")
                FileOutputStream(dest).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                val updated = _uiState.value.consultantProfile.copy(signatureFilePath = dest.absolutePath)
                prefsRepo.saveConsultantProfile(updated)
                if (previousPath.isNotBlank() && previousPath != dest.absolutePath) {
                    runCatching { File(previousPath).delete() }
                }
                _uiState.update { it.copy(statusMessage = "Signature saved for PDF reports") }
            } catch (e: Exception) {
                _uiState.update { it.copy(statusMessage = "Failed to save signature: ${e.message}") }
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
    }

    fun clearSignature() {
        val previousPath = _uiState.value.consultantProfile.signatureFilePath
        viewModelScope.launch(Dispatchers.IO) {
            val updated = _uiState.value.consultantProfile.copy(signatureFilePath = "")
            prefsRepo.saveConsultantProfile(updated)
            if (previousPath.isNotBlank()) runCatching { File(previousPath).delete() }
        }
    }

    fun saveIndustryDefaultRates(industryId: String, tlRate: Double, odRate: Double) {
        viewModelScope.launch {
            prefsRepo.saveIndustryDefaultRates(industryId, tlRate, odRate)
            _uiState.update { it.copy(statusMessage = "Updated default interest rate for ${IndustryTemplateLibrary.findById(industryId).name}") }
        }
    }

    fun resetAllIndustryDefaultRates() {
        viewModelScope.launch {
            prefsRepo.resetAllIndustryRates()
            _uiState.update { it.copy(statusMessage = "Restored all default industry interest rates") }
        }
    }

    // ==================== GATED FINAL REPORT EXPORTS ====================

    fun ensureExportAllowedOrPrompt(kind: ExportKind): Boolean {
        if (kind == ExportKind.STANDARD_LOAN_REPORT_PDF) return true
        if (LoanReportUiState.FREE_FOR_ALL_MODE) return true
        val state = _uiState.value
        val saved = state.activeSavedReport
        if (saved != null && saved.isMateriallyDifferentFrom(state.input)) {
            _uiState.update { it.copy(showMaterialChangeDialog = true) }
            return false
        }
        if (!state.canExportKind(kind)) {
            openCheckoutForCurrentReport(preferredTier = kind.requiredTier())
            return false
        }
        return true
    }

    fun buildSuggestedFileName(kind: ExportKind): String {
        val state = _uiState.value
        val bizName = state.input.applicantBusinessName
        val industryName = state.report.template.name
        return when (kind) {
            ExportKind.STANDARD_LOAN_REPORT_PDF -> pdfGeneratorService.buildFileName(
                businessName = bizName,
                industryName = industryName,
                documentType = PdfDocumentType.STANDARD_LOAN_REPORT
            )
            ExportKind.PROJECT_REPORT_PDF -> pdfGeneratorService.buildFileName(
                businessName = bizName,
                industryName = industryName,
                documentType = PdfDocumentType.FULL_PROJECT_REPORT
            )
            ExportKind.CMA_PDF -> pdfGeneratorService.buildFileName(
                businessName = bizName,
                industryName = industryName,
                documentType = PdfDocumentType.CMA_ANALYSIS
            )
            ExportKind.FINANCIAL_PROJECTION_PDF -> pdfGeneratorService.buildFileName(
                businessName = bizName,
                industryName = industryName,
                documentType = PdfDocumentType.FINANCIAL_PROJECTION_SUMMARY
            )
            ExportKind.EXCEL_WORKBOOK -> {
                val base = FormatUtils.sanitizeFileName(bizName.ifBlank { industryName })
                "${base}_Financial_Model.xlsx"
            }
            ExportKind.AMORTIZATION_CSV -> {
                val base = FormatUtils.sanitizeFileName(bizName.ifBlank { industryName })
                "${base}_Loan_Amortization.csv"
            }
            ExportKind.FINANCIAL_PROJECTIONS_CSV -> {
                val base = FormatUtils.sanitizeFileName(bizName.ifBlank { industryName })
                "${base}_Financial_Projections.csv"
            }
        }
    }

    fun createPdfShareIntent(document: GeneratedPdfDocument): Intent {
        val state = _uiState.value
        val bizName = state.input.applicantBusinessName.ifBlank { state.report.template.name }
        return pdfGeneratorService.createShareIntent(
            document = document,
            subject = "$bizName — ${document.documentType.displayTitle}",
            bodyText = "Attached: ${document.documentType.displayTitle} for $bizName (${FormatUtils.formatInr(state.input.loanAmountRequired)}, ${document.pageCount} pages, ${document.formattedSize})."
        )
    }

    fun createPdfViewIntent(document: GeneratedPdfDocument): Intent =
        pdfGeneratorService.createViewIntent(document)

    /**
     * Opens the SAF destination [uri] off the Main thread and guarantees stream closure
     * across both PDF and spreadsheet exports.
     */
    fun exportToUri(kind: ExportKind, uri: Uri, onSuccess: () -> Unit = {}) {
        if (!ensureExportAllowedOrPrompt(kind)) return
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            try {
                val state = ensureReportSyncedOffMain()
                val pdfType = kind.toPdfDocumentTypeOrNull()
                val statusText = withContext(Dispatchers.IO) {
                    val resolver = getApplication<Application>().contentResolver
                    val outputStream = resolver.openOutputStream(uri)
                        ?: throw IllegalStateException("Unable to open selected destination file.")
                    outputStream.use { os ->
                        if (pdfType != null) {
                            val pageCount = pdfGeneratorService.generateToOutputStream(
                                documentType = pdfType,
                                report = state.report,
                                outputStream = os,
                                sectionOverrides = state.sectionOverrides,
                                checklist = state.checklist,
                                consultant = state.consultantProfile
                            ).getOrThrow()
                            "${kind.label} saved ($pageCount pages)"
                        } else {
                            writeSpreadsheetToStream(kind, state, os)
                            "${kind.label} saved successfully"
                        }
                    }
                }
                state.activeSavedReport?.let { saved ->
                    firestoreRepo.recordReportDownload(saved.reportId, saved.paidOrderId)
                }
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        statusMessage = statusText
                    )
                }
                onSuccess()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        statusMessage = "Export failed: ${e.message}"
                    )
                }
            }
        }
    }

    fun exportToStream(kind: ExportKind, outputStream: OutputStream, onSuccess: () -> Unit = {}) {
        if (!ensureExportAllowedOrPrompt(kind)) {
            viewModelScope.launch(Dispatchers.IO) { runCatching { outputStream.close() } }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            try {
                val state = ensureReportSyncedOffMain()
                val pdfType = kind.toPdfDocumentTypeOrNull()
                val statusText = if (pdfType != null) {
                    val pageCount = pdfGeneratorService.generateToOutputStream(
                        documentType = pdfType,
                        report = state.report,
                        outputStream = outputStream,
                        sectionOverrides = state.sectionOverrides,
                        checklist = state.checklist,
                        consultant = state.consultantProfile
                    ).getOrThrow()
                    "${kind.label} saved ($pageCount pages)"
                } else {
                    withContext(Dispatchers.IO) {
                        writeSpreadsheetToStream(kind, state, outputStream)
                    }
                    "${kind.label} saved successfully"
                }
                state.activeSavedReport?.let { saved ->
                    firestoreRepo.recordReportDownload(saved.reportId, saved.paidOrderId)
                }
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        statusMessage = statusText
                    )
                }
                onSuccess()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        statusMessage = "Export failed: ${e.message}"
                    )
                }
            } finally {
                withContext(Dispatchers.IO) {
                    runCatching { outputStream.close() }
                }
            }
        }
    }

    fun generateShareablePdf(kind: ExportKind, onReady: (GeneratedPdfDocument) -> Unit) {
        if (!ensureExportAllowedOrPrompt(kind)) return
        val pdfType = kind.toPdfDocumentTypeOrNull() ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            val state = ensureReportSyncedOffMain()
            val result = pdfGeneratorService.generateShareablePdf(
                documentType = pdfType,
                report = state.report,
                sectionOverrides = state.sectionOverrides,
                checklist = state.checklist,
                consultant = state.consultantProfile
            )
            result.onSuccess { doc ->
                state.activeSavedReport?.let { saved ->
                    firestoreRepo.recordReportDownload(saved.reportId, saved.paidOrderId)
                }
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        lastGeneratedPdf = doc,
                        lastExportedFile = doc.file,
                        lastExportedMime = doc.mimeType,
                        statusMessage = "${doc.documentType.displayTitle} ready (${doc.pageCount} pages, ${doc.formattedSize})"
                    )
                }
                onReady(doc)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        statusMessage = "PDF generation failed: ${err.message}"
                    )
                }
            }
        }
    }

    /**
     * One-tap zero-permission download directly to Downloads/LoanReportPro on Android 10+.
     * Automatically falls back to the SAF "Save As" picker on Android 7–9 or if MediaStore rejects.
     */
    fun downloadPdfToDeviceDownloads(
        kind: ExportKind,
        onFallbackSaveAs: () -> Unit,
        onReady: (GeneratedPdfDocument) -> Unit = {}
    ) {
        if (!ensureExportAllowedOrPrompt(kind)) return
        val pdfType = kind.toPdfDocumentTypeOrNull() ?: return
        if (!pdfGeneratorService.supportsDirectDownloadsFolder()) {
            onFallbackSaveAs()
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            val state = ensureReportSyncedOffMain()
            val result = pdfGeneratorService.saveToDeviceDownloads(
                documentType = pdfType,
                report = state.report,
                sectionOverrides = state.sectionOverrides,
                checklist = state.checklist,
                consultant = state.consultantProfile
            )
            result.onSuccess { doc ->
                state.activeSavedReport?.let { saved ->
                    firestoreRepo.recordReportDownload(saved.reportId, saved.paidOrderId)
                }
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        lastGeneratedPdf = doc,
                        lastExportedFile = doc.file,
                        lastExportedMime = doc.mimeType,
                        statusMessage = "Downloaded ${doc.fileName} (${doc.pageCount} pages) to Downloads/LoanReportPro"
                    )
                }
                onReady(doc)
            }.onFailure {
                _uiState.update { it.copy(isExporting = false) }
                onFallbackSaveAs()
            }
        }
    }

    fun generateTempFileForShare(kind: ExportKind, onReady: (File, String) -> Unit) {
        val pdfType = kind.toPdfDocumentTypeOrNull()
        if (pdfType != null) {
            generateShareablePdf(kind) { doc -> onReady(doc.file, doc.mimeType) }
            return
        }
        if (!ensureExportAllowedOrPrompt(kind)) return
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            try {
                val state = ensureReportSyncedOffMain()
                val file = withContext(Dispatchers.IO) {
                    val exportDir = File(getApplication<Application>().cacheDir, "exports").apply { mkdirs() }
                    val outFile = File(exportDir, buildSuggestedFileName(kind))
                    FileOutputStream(outFile).use { os ->
                        writeSpreadsheetToStream(kind, state, os)
                    }
                    outFile
                }
                state.activeSavedReport?.let { saved ->
                    firestoreRepo.recordReportDownload(saved.reportId, saved.paidOrderId)
                }
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        lastExportedFile = file,
                        lastExportedMime = kind.mimeType
                    )
                }
                onReady(file, kind.mimeType)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        statusMessage = "Share export failed: ${e.message}"
                    )
                }
            }
        }
    }

    private fun writeSpreadsheetToStream(kind: ExportKind, state: LoanReportUiState, os: OutputStream) {
        when (kind) {
            ExportKind.EXCEL_WORKBOOK -> XlsxWorkbookExporter.export(
                report = state.report,
                consultant = state.consultantProfile,
                outputStream = os
            )
            ExportKind.AMORTIZATION_CSV -> CsvScheduleExporter.exportAmortizationCsv(
                report = state.report,
                outputStream = os
            )
            ExportKind.FINANCIAL_PROJECTIONS_CSV -> CsvScheduleExporter.exportFinancialProjectionsCsv(
                report = state.report,
                consultant = state.consultantProfile,
                outputStream = os
            )
            ExportKind.STANDARD_LOAN_REPORT_PDF,
            ExportKind.PROJECT_REPORT_PDF,
            ExportKind.CMA_PDF,
            ExportKind.FINANCIAL_PROJECTION_PDF -> Unit
        }
    }

    /**
     * Generates and opens a strictly in-app, view-only watermarked PDF preview for Premium reports.
     * Standard Bank Loan Report has no preview (direct download & share only).
     */
    fun openWatermarkedPdfPreview(documentType: PdfDocumentType) {
        if (documentType == PdfDocumentType.STANDARD_LOAN_REPORT) return
        val currentState = _uiState.value
        if (!currentState.canPreviewPdfDocument(documentType)) {
            val requiredTier = when (documentType) {
                PdfDocumentType.STANDARD_LOAN_REPORT -> ReportPackageTier.NONE
                PdfDocumentType.CMA_ANALYSIS,
                PdfDocumentType.FULL_PROJECT_REPORT -> ReportPackageTier.WITH_CMA
                PdfDocumentType.FINANCIAL_PROJECTION_SUMMARY -> ReportPackageTier.BASIC
            }
            _uiState.update {
                it.copy(
                    statusMessage = "${documentType.displayTitle} is locked. Unlock Premium (₹1,000) to access."
                )
            }
            openCheckoutForCurrentReport(requiredTier)
            return
        }
        previewGenerationJob?.cancel()

        // Fast-path: reuse already-rendered private preview file for this documentType when inputs are unchanged
        val isFresh = currentState.report.input == currentState.input
        val cacheKey = if (isFresh) buildPreviewCacheKey(documentType, currentState) else null
        val cachedEntry = if (cacheKey != null) {
            previewCache[documentType]?.takeIf {
                it.key == cacheKey && it.file.exists() && it.file.length() > 0L
            }
        } else {
            null
        }
        if (cachedEntry != null) {
            _uiState.update {
                it.copy(
                    watermarkedPreview = WatermarkedPreviewState(
                        isVisible = true,
                        isLoading = false,
                        documentType = documentType,
                        previewFile = cachedEntry.file,
                        pageCount = cachedEntry.pageCount,
                        firstPageBitmap = cachedEntry.firstPageBitmap,
                        errorMessage = null
                    )
                )
            }
            prewarmSiblingPreviews(documentType, currentState)
            return
        }

        _uiState.update {
            it.copy(
                watermarkedPreview = WatermarkedPreviewState(
                    isVisible = true,
                    isLoading = true,
                    documentType = documentType,
                    previewFile = null,
                    pageCount = 0,
                    firstPageBitmap = null,
                    errorMessage = null
                )
            )
        }
        previewGenerationJob = viewModelScope.launch {
            val state = ensureReportSyncedOffMain()
            renderAndPublishWatermarkedPreview(documentType, state)
        }
    }

    private fun maybeSchedulePreviewPrewarmForTab(tab: AppTab, delayMs: Long = 0L) {
        val docType = when (tab) {
            AppTab.REPORT, AppTab.EXPORT -> PdfDocumentType.FULL_PROJECT_REPORT
            else -> return
        }
        schedulePreviewPrewarm(docType, delayMs)
    }

    private fun schedulePreviewPrewarm(docType: PdfDocumentType, delayMs: Long) {
        prewarmPreviewJob?.cancel()
        prewarmPreviewJob = viewModelScope.launch(Dispatchers.IO) {
            if (delayMs > 0L) delay(delayMs)
            val current = _uiState.value
            val syncedSnapshot = if (current.report.input == current.input) {
                current
            } else if (current.report.input.financialCoreKey() == current.input.financialCoreKey()) {
                val refreshed = FinancialEngine.refreshMetadataOnly(current.report, current.input)
                _uiState.update { latest ->
                    if (latest.input == current.input) latest.copy(report = refreshed) else latest
                }
                _uiState.value
            } else {
                return@launch
            }
            if (syncedSnapshot.report.input != syncedSnapshot.input) return@launch
            val targetKey = buildPreviewCacheKey(docType, syncedSnapshot)
            val cached = previewCache[docType]
            if (cached != null && cached.key == targetKey && cached.file.exists() && cached.file.length() > 0L) {
                return@launch
            }
            getOrGeneratePreview(docType, syncedSnapshot)
        }
    }

    private fun prewarmSiblingPreviews(activeDocType: PdfDocumentType, state: LoanReportUiState) {
        siblingPrewarmJob?.cancel()
        // Wait 2.5s before background-warming sibling PDFs so native PdfRenderer gets 100% CPU
        // while rendering the active document's initial pages.
        val siblings = PdfDocumentType.entries.filter { it != activeDocType && state.canPreviewPdfDocument(it) }
        if (siblings.isEmpty()) return
        siblingPrewarmJob = viewModelScope.launch(Dispatchers.IO) {
            delay(2500L)
            for (docType in siblings) {
                val latest = _uiState.value
                if (!latest.watermarkedPreview.isVisible || latest.report.input != state.report.input) break
                val targetKey = buildPreviewCacheKey(docType, latest)
                val cached = previewCache[docType]
                if (cached != null && cached.key == targetKey && cached.file.exists() && cached.file.length() > 0L) {
                    continue
                }
                getOrGeneratePreview(docType, latest)
            }
        }
    }

    private suspend fun getOrGeneratePreview(
        documentType: PdfDocumentType,
        state: LoanReportUiState
    ): Result<WatermarkedPreviewDocument> {
        val targetKey = buildPreviewCacheKey(documentType, state)
        previewCache[documentType]?.takeIf {
            it.key == targetKey && it.file.exists() && it.file.length() > 0L
        }?.let { hit ->
            return Result.success(
                WatermarkedPreviewDocument(
                    file = hit.file,
                    documentType = documentType,
                    pageCount = hit.pageCount,
                    firstPageBitmap = hit.firstPageBitmap
                )
            )
        }

        val isDocUnlocked = when (documentType) {
            PdfDocumentType.STANDARD_LOAN_REPORT -> true
            PdfDocumentType.FULL_PROJECT_REPORT -> state.canExportKind(ExportKind.PROJECT_REPORT_PDF)
            PdfDocumentType.CMA_ANALYSIS -> state.canExportKind(ExportKind.CMA_PDF)
            PdfDocumentType.FINANCIAL_PROJECTION_SUMMARY -> state.canExportKind(ExportKind.FINANCIAL_PROJECTION_PDF)
        }
        val deferred = inFlightPreviews.computeIfAbsent(targetKey) {
            viewModelScope.async(Dispatchers.IO) {
                pdfGeneratorService.generateWatermarkedPreviewFile(
                    documentType = documentType,
                    report = state.report,
                    sectionOverrides = state.sectionOverrides,
                    checklist = state.checklist,
                    consultant = state.consultantProfile,
                    watermarkText = if (isDocUnlocked) "" else PdfReportGeneratorService.PREVIEW_WATERMARK_TEXT
                )
            }
        }

        return try {
            val result = deferred.await()
            result.onSuccess { previewDoc ->
                previewCache[documentType] = CachedPreviewEntry(
                    key = targetKey,
                    file = previewDoc.file,
                    pageCount = previewDoc.pageCount,
                    firstPageBitmap = previewDoc.firstPageBitmap
                )
            }
            result
        } finally {
            inFlightPreviews.remove(targetKey, deferred)
        }
    }

    private suspend fun renderAndPublishWatermarkedPreview(
        documentType: PdfDocumentType,
        state: LoanReportUiState
    ) {
        val result = getOrGeneratePreview(documentType, state)
        result.onSuccess { previewDoc ->
            _uiState.update { current ->
                if (!current.watermarkedPreview.isVisible) {
                    current
                } else {
                    current.copy(
                        watermarkedPreview = current.watermarkedPreview.copy(
                            isLoading = false,
                            documentType = previewDoc.documentType,
                            previewFile = previewDoc.file,
                            pageCount = previewDoc.pageCount,
                            firstPageBitmap = previewDoc.firstPageBitmap,
                            errorMessage = null
                        )
                    )
                }
            }
            prewarmSiblingPreviews(documentType, state)
        }.onFailure { err ->
            _uiState.update { current ->
                current.copy(
                    watermarkedPreview = current.watermarkedPreview.copy(
                        isLoading = false,
                        errorMessage = err.localizedMessage ?: "Unable to render watermarked PDF preview."
                    )
                )
            }
        }
    }

    private fun buildPreviewCacheKey(
        documentType: PdfDocumentType,
        state: LoanReportUiState
    ): String {
        val unlockedFlag = when (documentType) {
            PdfDocumentType.STANDARD_LOAN_REPORT -> true
            PdfDocumentType.FULL_PROJECT_REPORT -> state.canExportKind(ExportKind.PROJECT_REPORT_PDF)
            PdfDocumentType.CMA_ANALYSIS -> state.canExportKind(ExportKind.CMA_PDF)
            PdfDocumentType.FINANCIAL_PROJECTION_SUMMARY -> state.canExportKind(ExportKind.FINANCIAL_PROJECTION_PDF)
        }
        return listOf(
            documentType.name,
            unlockedFlag,
            state.report.input.hashCode(),
            state.report.generatedDateLabel,
            state.sectionOverrides.hashCode(),
            state.checklist.hashCode(),
            state.consultantProfile.hashCode()
        ).joinToString("|")
    }

    private fun invalidateWatermarkedPreviewCache() {
        prewarmPreviewJob?.cancel()
        prewarmPreviewJob = null
        siblingPrewarmJob?.cancel()
        siblingPrewarmJob = null
        inFlightPreviews.values.forEach { it.cancel() }
        inFlightPreviews.clear()
        val hadCache = previewCache.isNotEmpty()
        previewCache.clear()
        if (hadCache) {
            viewModelScope.launch(Dispatchers.IO) {
                pdfGeneratorService.clearPrivatePreviewFiles()
            }
        }
    }

    /**
     * Closes the in-app watermarked PDF preview while retaining the private app-only cache
     * for instant reopen until inputs change or the session clears.
     */
    fun closeWatermarkedPdfPreview() {
        previewGenerationJob?.cancel()
        previewGenerationJob = null
        siblingPrewarmJob?.cancel()
        siblingPrewarmJob = null
        _uiState.update { it.copy(watermarkedPreview = WatermarkedPreviewState()) }
    }

    override fun onCleared() {
        super.onCleared()
        prewarmPreviewJob?.cancel()
        siblingPrewarmJob?.cancel()
        inFlightPreviews.values.forEach { it.cancel() }
        inFlightPreviews.clear()
        previewCache.clear()
        // Dispatch disk cleanup off-main so ViewModel teardown never blocks UI thread
        val service = pdfGeneratorService
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            service.clearPrivatePreviewFiles()
        }
    }

    // ==================== ASYNC BACKGROUND REPORT GENERATION & CACHE MANAGEMENT ====================

    private fun mergeReportJobs(
        localActive: ReportJobRecord?,
        remoteJobs: List<ReportJobRecord>
    ): List<ReportJobRecord> {
        if (localActive == null) return remoteJobs
        val byId = LinkedHashMap<String, ReportJobRecord>()
        byId[localActive.jobId] = localActive
        remoteJobs.forEach { job ->
            val existing = byId[job.jobId]
            if (existing == null || job.progressPct >= existing.progressPct) {
                byId[job.jobId] = job
            }
        }
        return byId.values.sortedByDescending { it.createdAtMs }.take(30)
    }

    private fun ExportKind.toJobFormatCode(): String = when (this) {
        ExportKind.STANDARD_LOAN_REPORT_PDF -> "STANDARD_LOAN_REPORT_PDF"
        ExportKind.PROJECT_REPORT_PDF -> "PROJECT_REPORT_PDF"
        ExportKind.CMA_PDF -> "CMA_REPORT_PDF"
        ExportKind.FINANCIAL_PROJECTION_PDF -> "PROJECT_REPORT_PDF"
        ExportKind.EXCEL_WORKBOOK -> "CMA_EXCEL"
        ExportKind.AMORTIZATION_CSV,
        ExportKind.FINANCIAL_PROJECTIONS_CSV -> "FINANCIAL_CSV"
    }

    private fun resolveExportKindFromJobFormat(formatCode: String): ExportKind = when (formatCode) {
        "STANDARD_LOAN_REPORT_PDF" -> ExportKind.STANDARD_LOAN_REPORT_PDF
        "CMA_REPORT_PDF" -> ExportKind.CMA_PDF
        "CMA_EXCEL" -> ExportKind.EXCEL_WORKBOOK
        "FINANCIAL_CSV" -> ExportKind.FINANCIAL_PROJECTIONS_CSV
        else -> ExportKind.PROJECT_REPORT_PDF
    }

    /**
     * Submits a non-blocking background report generation job.
     * - Prevents duplicate concurrent report generation and duplicate charges via idempotency keys.
     * - Reuses the PII-free [CalculationCacheManager] (with single-flight coalescing) and optionally
     *   dispatches to the backend calculation job engine when configured.
     * - Allows the user to freely leave the Report screen while generation completes in the background,
     *   notifying them when the report is ready to download/open.
     */
    fun submitAsyncReportGenerationJob(kind: ExportKind) {
        if (!ensureExportAllowedOrPrompt(kind)) return

        val state = _uiState.value
        val reportId = state.activeReportId ?: "draft_${UUID.randomUUID().toString().take(8)}"
        val calcKey = CalculationCacheManager.buildCanonicalCacheKey(state.input, state.customIndustryRates)
        val idempotencyKey = "${reportId}_${kind.name}_${calcKey.take(24)}"

        val existingActiveId = activeIdempotencyJobIds[idempotencyKey]
        if (existingActiveId != null) {
            val existing = state.reportJobs.firstOrNull { it.jobId == existingActiveId }
                ?: state.activeBackgroundJob?.takeIf { it.jobId == existingActiveId }
            if (existing != null &&
                (existing.parsedStatus == ReportJobStatus.QUEUED || existing.parsedStatus == ReportJobStatus.PROCESSING)
            ) {
                _uiState.update {
                    it.copy(
                        activeBackgroundJob = existing,
                        statusMessage = "Your report is already being generated in the background."
                    )
                }
                return
            }
        }

        val jobId = "job_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val bizName = state.input.applicantBusinessName.ifBlank { state.report.template.name }
        val payload = PreservedJobPayload(
            reportId = reportId,
            kind = kind,
            idempotencyKey = idempotencyKey,
            input = state.input,
            customIndustryRates = state.customIndustryRates,
            sectionOverrides = state.sectionOverrides,
            checklist = state.checklist,
            consultantProfile = state.consultantProfile
        )
        preservedJobPayloads[jobId] = payload
        activeIdempotencyJobIds[idempotencyKey] = jobId

        val initialJob = ReportJobRecord(
            docId = jobId,
            jobId = jobId,
            userId = currentUser.uid,
            userEmail = currentUser.email.orEmpty(),
            reportId = reportId,
            reportFormat = kind.toJobFormatCode(),
            businessName = bizName,
            idempotencyKey = idempotencyKey,
            status = ReportJobStatus.QUEUED.code,
            progressPct = 10,
            stageLabel = "Queued for processing",
            estimatedSecondsRemaining = 4,
            retryCount = 0,
            createdAtMs = System.currentTimeMillis()
        )
        updateLocalJobState(initialJob)
        launchBackgroundJobWorker(jobId = jobId, payload = payload, retryAttempt = 0, isNewRecord = true)
    }

    /**
     * Safely retries a failed report generation job while preserving all submitted financial inputs
     * and preventing duplicate charges.
     */
    fun retryReportJob(jobId: String) {
        val state = _uiState.value
        val existingJob = state.reportJobs.firstOrNull { it.jobId == jobId }
            ?: state.activeBackgroundJob?.takeIf { it.jobId == jobId }
        val preserved = preservedJobPayloads[jobId] ?: run {
            val fallbackKind = existingJob?.let { resolveExportKindFromJobFormat(it.reportFormat) }
                ?: ExportKind.PROJECT_REPORT_PDF
            if (!ensureExportAllowedOrPrompt(fallbackKind)) return
            val reportId = existingJob?.reportId?.ifBlank { state.activeReportId } ?: "retry_${jobId.takeLast(6)}"
            val calcKey = CalculationCacheManager.buildCanonicalCacheKey(state.input, state.customIndustryRates)
            PreservedJobPayload(
                reportId = reportId,
                kind = fallbackKind,
                idempotencyKey = existingJob?.idempotencyKey?.ifBlank { "${reportId}_${fallbackKind.name}_${calcKey.take(24)}" }
                    ?: "${reportId}_${fallbackKind.name}_${calcKey.take(24)}",
                input = state.input,
                customIndustryRates = state.customIndustryRates,
                sectionOverrides = state.sectionOverrides,
                checklist = state.checklist,
                consultantProfile = state.consultantProfile
            ).also { preservedJobPayloads[jobId] = it }
        }

        val nextRetryCount = (existingJob?.retryCount ?: 0) + 1
        activeIdempotencyJobIds[preserved.idempotencyKey] = jobId
        val retryingJob = (existingJob ?: ReportJobRecord(
            docId = jobId,
            jobId = jobId,
            userId = currentUser.uid,
            userEmail = currentUser.email.orEmpty(),
            reportId = preserved.reportId,
            reportFormat = preserved.kind.toJobFormatCode(),
            businessName = preserved.input.applicantBusinessName.ifBlank { state.report.template.name },
            idempotencyKey = preserved.idempotencyKey,
            createdAtMs = System.currentTimeMillis()
        )).copy(
            status = ReportJobStatus.QUEUED.code,
            progressPct = 10,
            stageLabel = "Retrying report generation",
            estimatedSecondsRemaining = 4,
            retryCount = nextRetryCount,
            errorMessage = ""
        )
        updateLocalJobState(retryingJob)
        launchBackgroundJobWorker(
            jobId = jobId,
            payload = preserved,
            retryAttempt = nextRetryCount,
            isNewRecord = existingJob == null
        )
    }

    private fun launchBackgroundJobWorker(
        jobId: String,
        payload: PreservedJobPayload,
        retryAttempt: Int,
        isNewRecord: Boolean
    ) {
        viewModelScope.launch(Dispatchers.Default) {
            val apiBaseUrl = _uiState.value.pricingConfig.verificationApiBaseUrl.trim()
            val bizName = payload.input.applicantBusinessName.ifBlank {
                IndustryTemplateLibrary.findById(payload.input.industryId).name
            }

            try {
                // Step 1: Persist queued job in user-scoped Firestore history
                if (isNewRecord) {
                    reportJobRepo.createJobRecord(
                        jobId = jobId,
                        reportId = payload.reportId,
                        reportFormat = payload.kind.toJobFormatCode(),
                        businessName = bizName,
                        idempotencyKey = payload.idempotencyKey,
                        estimatedSeconds = 4
                    )
                } else {
                    reportJobRepo.updateJobProgress(
                        jobId = jobId,
                        status = ReportJobStatus.QUEUED,
                        progressPct = 10,
                        stageLabel = "Retrying report generation",
                        estimatedSecondsRemaining = 4,
                        retryCount = retryAttempt,
                        errorMessage = ""
                    )
                }

                // Optional backend async submission when HTTPS backend API is configured
                if (apiBaseUrl.startsWith("https://", ignoreCase = true)) {
                    val backendRes = if (payload.remoteJobId != null && retryAttempt > 0) {
                        reportJobBackendService.retryReportJob(apiBaseUrl, payload.remoteJobId)
                    } else {
                        reportJobBackendService.submitReportJob(
                            apiBaseUrl = apiBaseUrl,
                            reportId = payload.reportId,
                            reportFormat = payload.kind.toJobFormatCode(),
                            idempotencyKey = payload.idempotencyKey,
                            input = payload.input,
                            customIndustryRates = payload.customIndustryRates
                        )
                    }
                    backendRes.onSuccess { remote ->
                        if (remote.jobId.isNotBlank()) {
                            preservedJobPayloads[jobId] = payload.copy(remoteJobId = remote.jobId)
                        }
                    }
                }

                // Step 2: Run single-flight cached financial projection calculation (zero PII in cache)
                publishJobProgress(
                    jobId = jobId,
                    status = ReportJobStatus.PROCESSING,
                    progressPct = 35,
                    stageLabel = "Calculating financial projections & CMA",
                    estimatedSecondsRemaining = 3,
                    retryCount = retryAttempt
                )

                val (computedReport, _) = FinancialEngine.generateCoalesced(
                    input = payload.input,
                    customIndustryRates = payload.customIndustryRates
                )

                // Step 3: Render customer-specific report document off-main with automatic transient retry
                publishJobProgress(
                    jobId = jobId,
                    status = ReportJobStatus.PROCESSING,
                    progressPct = 70,
                    stageLabel = "Formatting ${payload.kind.label}",
                    estimatedSecondsRemaining = 1,
                    retryCount = retryAttempt
                )

                val pdfType = payload.kind.toPdfDocumentTypeOrNull()
                if (pdfType != null) {
                    val generatedDoc = runWithTransientRetry {
                        val directRes = if (pdfGeneratorService.supportsDirectDownloadsFolder()) {
                            pdfGeneratorService.saveToDeviceDownloads(
                                documentType = pdfType,
                                report = computedReport,
                                sectionOverrides = payload.sectionOverrides,
                                checklist = payload.checklist,
                                consultant = payload.consultantProfile
                            )
                        } else {
                            Result.failure(IllegalStateException("Fallback to shareable PDF"))
                        }
                        if (directRes.isSuccess) {
                            directRes.getOrThrow()
                        } else {
                            pdfGeneratorService.generateShareablePdf(
                                documentType = pdfType,
                                report = computedReport,
                                sectionOverrides = payload.sectionOverrides,
                                checklist = payload.checklist,
                                consultant = payload.consultantProfile
                            ).getOrThrow()
                        }
                    }

                    val activeSaved = _uiState.value.activeSavedReport
                    if (activeSaved != null && activeSaved.reportId == payload.reportId) {
                        firestoreRepo.recordReportDownload(activeSaved.reportId, activeSaved.paidOrderId)
                    }

                    val completedAt = System.currentTimeMillis()
                    publishJobProgress(
                        jobId = jobId,
                        status = ReportJobStatus.COMPLETED,
                        progressPct = 100,
                        stageLabel = "Report ready for download",
                        estimatedSecondsRemaining = 0,
                        retryCount = retryAttempt,
                        completedAtMs = completedAt
                    )

                    val freshSnapshot = CalculationCacheManager.snapshot()
                    _uiState.update { state ->
                        state.copy(
                            lastGeneratedPdf = generatedDoc,
                            lastExportedFile = generatedDoc.file,
                            lastExportedMime = generatedDoc.mimeType,
                            readyJobDocuments = state.readyJobDocuments + (jobId to generatedDoc),
                            readyReportNotification = ReadyReportNotification(
                                jobId = jobId,
                                reportId = payload.reportId,
                                reportFormat = payload.kind.toJobFormatCode(),
                                title = "Report Ready: $bizName",
                                subtitle = "${generatedDoc.documentType.displayTitle} (${generatedDoc.pageCount} pages, ${generatedDoc.formattedSize})",
                                localPdfPath = generatedDoc.file.absolutePath
                            ),
                            adminCacheStats = freshSnapshot
                        )
                    }
                    if (_uiState.value.isAdmin) {
                        reportJobRepo.publishAdminCacheStats(freshSnapshot)
                    }
                } else {
                    val exportFile = runWithTransientRetry {
                        withContext(Dispatchers.IO) {
                            val exportDir = File(getApplication<Application>().cacheDir, "exports").apply { mkdirs() }
                            val outFile = File(exportDir, buildSuggestedFileName(payload.kind))
                            val syncedState = _uiState.value.copy(
                                report = computedReport,
                                consultantProfile = payload.consultantProfile
                            )
                            FileOutputStream(outFile).use { os ->
                                writeSpreadsheetToStream(payload.kind, syncedState, os)
                            }
                            outFile
                        }
                    }
                    val completedAt = System.currentTimeMillis()
                    publishJobProgress(
                        jobId = jobId,
                        status = ReportJobStatus.COMPLETED,
                        progressPct = 100,
                        stageLabel = "Report ready for download",
                        estimatedSecondsRemaining = 0,
                        retryCount = retryAttempt,
                        completedAtMs = completedAt
                    )
                    val freshSnapshot = CalculationCacheManager.snapshot()
                    _uiState.update { state ->
                        state.copy(
                            lastExportedFile = exportFile,
                            lastExportedMime = payload.kind.mimeType,
                            readyReportNotification = ReadyReportNotification(
                                jobId = jobId,
                                reportId = payload.reportId,
                                reportFormat = payload.kind.toJobFormatCode(),
                                title = "File Ready: $bizName",
                                subtitle = "${payload.kind.label} is ready to open or share."
                            ),
                            adminCacheStats = freshSnapshot
                        )
                    }
                    if (_uiState.value.isAdmin) {
                        reportJobRepo.publishAdminCacheStats(freshSnapshot)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val friendlyError = "Report generation encountered a temporary issue. Your inputs are saved — tap Retry safely."
                publishJobProgress(
                    jobId = jobId,
                    status = ReportJobStatus.FAILED,
                    progressPct = 0,
                    stageLabel = "Generation paused",
                    estimatedSecondsRemaining = 0,
                    retryCount = retryAttempt,
                    errorMessage = friendlyError
                )
            } finally {
                activeIdempotencyJobIds.remove(payload.idempotencyKey, jobId)
            }
        }
    }

    private suspend fun <T> runWithTransientRetry(
        maxAttempts: Int = 2,
        block: suspend () -> T
    ): T {
        var attempt = 0
        var lastErr: Throwable? = null
        while (attempt < maxAttempts) {
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastErr = e
                attempt++
                if (attempt < maxAttempts) {
                    delay(400L * attempt)
                }
            }
        }
        throw lastErr ?: IllegalStateException("Generation failed")
    }

    private suspend fun publishJobProgress(
        jobId: String,
        status: ReportJobStatus,
        progressPct: Int,
        stageLabel: String,
        estimatedSecondsRemaining: Int,
        retryCount: Int,
        errorMessage: String = "",
        completedAtMs: Long? = null
    ) {
        val current = _uiState.value.reportJobs.firstOrNull { it.jobId == jobId }
            ?: _uiState.value.activeBackgroundJob?.takeIf { it.jobId == jobId }
        val updated = (current ?: ReportJobRecord(
            docId = jobId,
            jobId = jobId,
            userId = currentUser.uid,
            createdAtMs = System.currentTimeMillis()
        )).copy(
            status = status.code,
            progressPct = progressPct,
            stageLabel = stageLabel,
            estimatedSecondsRemaining = estimatedSecondsRemaining,
            retryCount = retryCount,
            errorMessage = errorMessage,
            completedAtMs = completedAtMs ?: current?.completedAtMs ?: 0L
        )
        updateLocalJobState(updated)
        reportJobRepo.updateJobProgress(
            jobId = jobId,
            status = status,
            progressPct = progressPct,
            stageLabel = stageLabel,
            estimatedSecondsRemaining = estimatedSecondsRemaining,
            retryCount = retryCount,
            errorMessage = errorMessage,
            completedAtMs = completedAtMs
        )
    }

    private fun updateLocalJobState(job: ReportJobRecord) {
        _uiState.update { state ->
            val updatedList = mergeReportJobs(localActive = job, remoteJobs = state.reportJobs)
            state.copy(
                activeBackgroundJob = job,
                reportJobs = updatedList
            )
        }
    }

    fun dismissReadyReportNotification() {
        _uiState.update { it.copy(readyReportNotification = null) }
    }

    fun dismissActiveBackgroundJob() {
        _uiState.update { state ->
            val active = state.activeBackgroundJob
            if (active != null && (active.parsedStatus == ReportJobStatus.COMPLETED || active.parsedStatus == ReportJobStatus.FAILED)) {
                state.copy(activeBackgroundJob = null)
            } else {
                state
            }
        }
    }

    fun getReadyDocumentForJob(jobId: String): GeneratedPdfDocument? =
        _uiState.value.readyJobDocuments[jobId] ?: _uiState.value.lastGeneratedPdf

    fun adminRefreshCacheStats() {
        if (!_uiState.value.isAdmin) return
        val snapshot = CalculationCacheManager.snapshot()
        _uiState.update { it.copy(adminCacheStats = snapshot) }
        viewModelScope.launch {
            reportJobRepo.publishAdminCacheStats(snapshot)
        }
    }

    fun adminClearCalculationCache(bumpConfigVersion: Boolean = false) {
        if (!_uiState.value.isAdmin) return
        viewModelScope.launch {
            _uiState.update { it.copy(isClearingCache = true) }
            val clearedLocal = CalculationCacheManager.clear()
            var nextConfigVersion: String? = null
            if (bumpConfigVersion) {
                val bumped = "cfg-${System.currentTimeMillis() / 1000L}"
                CalculationCacheManager.updateVersions(configVersion = bumped)
                nextConfigVersion = bumped
            }
            val apiBaseUrl = _uiState.value.pricingConfig.verificationApiBaseUrl.trim()
            if (apiBaseUrl.startsWith("https://", ignoreCase = true)) {
                reportJobBackendService.adminClearBackendCache(apiBaseUrl, nextConfigVersion)
            }
            val updatedSnapshot = CalculationCacheManager.snapshot()
            reportJobRepo.publishAdminCacheStats(
                snapshot = updatedSnapshot,
                clearedByEmail = currentUser.email.orEmpty()
            )
            _uiState.update {
                it.copy(
                    isClearingCache = false,
                    adminCacheStats = updatedSnapshot,
                    statusMessage = if (bumpConfigVersion) {
                        "Cleared $clearedLocal cached calculations and bumped config version to ${updatedSnapshot.configVersion}"
                    } else {
                        "Cleared $clearedLocal cached calculation entries"
                    }
                )
            }
        }
    }

    private fun ExportKind.toPdfDocumentTypeOrNull(): PdfDocumentType? = when (this) {
        ExportKind.STANDARD_LOAN_REPORT_PDF -> PdfDocumentType.STANDARD_LOAN_REPORT
        ExportKind.PROJECT_REPORT_PDF -> PdfDocumentType.FULL_PROJECT_REPORT
        ExportKind.CMA_PDF -> PdfDocumentType.CMA_ANALYSIS
        ExportKind.FINANCIAL_PROJECTION_PDF -> PdfDocumentType.FINANCIAL_PROJECTION_SUMMARY
        ExportKind.EXCEL_WORKBOOK,
        ExportKind.AMORTIZATION_CSV,
        ExportKind.FINANCIAL_PROJECTIONS_CSV -> null
    }
}
