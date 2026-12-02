package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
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
import com.example.engine.FinancialEngine
import com.example.engine.FormatUtils
import com.example.export.PdfCmaExporter
import com.example.export.PdfProjectReportExporter
import com.example.export.XlsxWorkbookExporter
import com.example.model.ChecklistItem
import com.example.model.ConsultantProfile
import com.example.model.ExistingLoanInput
import com.example.model.LoanType
import com.example.model.MachineryItem
import com.example.model.MpbfMethod
import com.example.model.ProjectInput
import com.example.model.ProjectReportOutput
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.UUID

enum class AppTab(val label: String) {
    INPUT("Input"),
    REPORT("Report"),
    CMA("CMA"),
    MY_REPORTS("My Reports"),
    EXPORT("Export"),
    ADMIN("Admin")
}

enum class ExportKind(val extension: String, val mimeType: String, val label: String) {
    PROJECT_REPORT_PDF("pdf", "application/pdf", "Project Report PDF"),
    CMA_PDF("pdf", "application/pdf", "CMA Data PDF"),
    EXCEL_WORKBOOK("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "Excel Financial Workbook");

    fun requiredTier(): ReportPackageTier = when (this) {
        PROJECT_REPORT_PDF -> ReportPackageTier.BASIC
        CMA_PDF -> ReportPackageTier.WITH_CMA
        EXCEL_WORKBOOK -> ReportPackageTier.WITH_CMA_EXCEL
    }
}

enum class CheckoutPhase {
    SELECT_PACKAGE,
    GATEWAY_PAYMENT,
    FAILED,
    SUCCESS
}

data class CheckoutSessionState(
    val isVisible: Boolean = false,
    val phase: CheckoutPhase = CheckoutPhase.SELECT_PACKAGE,
    val selectedTier: ReportPackageTier = ReportPackageTier.WITH_CMA_EXCEL,
    val selectedAddOnIds: Set<String> = emptySet(),
    val selectedMethod: PaymentMethodOption = PaymentMethodOption.UPI,
    val activeOrder: PaymentOrderRecord? = null,
    val verifiedTransactionId: String = "",
    val isBusy: Boolean = false,
    val errorMessage: String? = null
)

data class LoanReportUiState(
    val activeTab: AppTab = AppTab.INPUT,
    val currentUserUid: String = "",
    val currentUserEmail: String = "",
    val currentUserName: String = "",
    val isAdmin: Boolean = false,
    val activeReportId: String? = null,
    val input: ProjectInput = seedInputFromTemplate("manufacturing"),
    val customIndustryRates: Map<String, Pair<Double, Double>> = emptyMap(),
    val report: ProjectReportOutput = FinancialEngine.generate(seedInputFromTemplate("manufacturing")),
    val sectionOverrides: Map<String, String> = emptyMap(),
    val checklist: List<ChecklistItem> = IndustryTemplateLibrary.defaultSupportingDocuments(),
    val consultantProfile: ConsultantProfile = ConsultantProfile(),
    val pricingConfig: PricingConfig = PricingConfig(),
    val myReports: List<SavedReportRecord> = emptyList(),
    val myOrders: List<PaymentOrderRecord> = emptyList(),
    val adminAllReports: List<SavedReportRecord> = emptyList(),
    val adminAllOrders: List<PaymentOrderRecord> = emptyList(),
    val adminAuditLogs: List<PaymentAuditLogRecord> = emptyList(),
    val checkout: CheckoutSessionState = CheckoutSessionState(),
    val showMaterialChangeDialog: Boolean = false,
    val isSavingDraft: Boolean = false,
    val isRecoveringPayment: Boolean = false,
    val isExporting: Boolean = false,
    val statusMessage: String? = null,
    val lastExportedFile: File? = null,
    val lastExportedMime: String? = null
) {
    val activeSavedReport: SavedReportRecord?
        get() = activeReportId?.let { id -> myReports.firstOrNull { it.reportId == id } }

    val isCurrentReportPaid: Boolean
        get() = activeSavedReport?.paidUnlocked == true

    val currentUnlockedTier: ReportPackageTier
        get() = activeSavedReport?.tierEnum ?: ReportPackageTier.NONE

    val isMateriallyChangedFromPaid: Boolean
        get() = activeSavedReport?.isMateriallyDifferentFrom(input) == true

    val pendingOrders: List<PaymentOrderRecord>
        get() = myOrders.filter { it.statusEnum == PaymentStatus.PENDING }

    fun canExportKind(kind: ExportKind): Boolean {
        val saved = activeSavedReport ?: return false
        if (saved.isMateriallyDifferentFrom(input)) return false
        return saved.canExport(kind)
    }
}

private fun seedInputFromTemplate(
    industryId: String,
    existing: ProjectInput? = null,
    customRates: Map<String, Pair<Double, Double>> = emptyMap()
): ProjectInput {
    val tpl = IndustryTemplateLibrary.findById(industryId)
    val rates = customRates[industryId] ?: (tpl.defaultInterestRate to tpl.defaultOdInterestRate)
    return ProjectInput(
        applicantBusinessName = existing?.applicantBusinessName ?: "",
        proprietorName = existing?.proprietorName ?: "",
        businessAddress = existing?.businessAddress ?: "",
        mobileNumber = existing?.mobileNumber ?: "",
        constitution = existing?.constitution ?: "Proprietorship",
        industryId = tpl.id,
        loanAmountRequired = existing?.loanAmountRequired ?: 10_00_000.0,
        useDefaultInterestRate = existing?.useDefaultInterestRate ?: true,
        manualInterestRate = rates.first,
        manualOdInterestRate = rates.second,
        loanType = existing?.loanType ?: LoanType.TERM_LOAN,
        termLoanSplitPct = tpl.defaultTermLoanShareWhenBoth,
        loanTenureYears = tpl.defaultTenureYears,
        moratoriumMonths = tpl.defaultMoratoriumMonths,
        promoterContributionPct = tpl.defaultPromoterMarginPct,
        customProjectCostOverride = null,
        customWorkingCapitalOverride = null,
        capacityYear1Pct = tpl.capacityUtilizationYears[0],
        capacityYear2Pct = tpl.capacityUtilizationYears[1],
        capacityYear3Pct = tpl.capacityUtilizationYears[2],
        capacityYear4Pct = tpl.capacityUtilizationYears[3],
        capacityYear5Pct = tpl.capacityUtilizationYears[4],
        estimatedYear1SalesOverride = null,
        annualSalesPriceGrowthPct = 4.0,
        rawMaterialPctOfSales = tpl.rawMaterialPctOfSales,
        staffSalaryPctOfSales = tpl.staffSalaryPctOfSales,
        powerUtilitiesPctOfSales = tpl.powerUtilitiesPctOfSales,
        rentAdminPctOfSales = tpl.rentAdminPctOfSales,
        sellingMiscPctOfSales = tpl.sellingMiscPctOfSales,
        inventoryDays = tpl.inventoryDays,
        receivableDays = tpl.receivableDays,
        payableDays = tpl.payableDays,
        odUtilizationPct = tpl.defaultOdUtilizationPct,
        depreciationRatePct = tpl.depreciationRatePct,
        taxRatePct = tpl.taxRatePct,
        proprietorDrawingsPct = 15.0,
        mpbfMethod = existing?.mpbfMethod ?: MpbfMethod.TURNOVER_NAYAK,
        stockMarginPct = 25.0,
        debtorMarginPct = 40.0,
        existingLoan = existing?.existingLoan ?: ExistingLoanInput(),
        customMachineryList = null
    )
}

class LoanReportViewModel(
    application: Application,
    private val currentUser: FirebaseUser
) : AndroidViewModel(application) {

    private val prefsRepo = PreferencesRepository(application.applicationContext)
    private val firestoreRepo = LoanReportFirestoreRepository(application.applicationContext)
    private val paymentService = PaymentVerificationService()

    private val _uiState = MutableStateFlow(
        LoanReportUiState(
            currentUserUid = currentUser.uid,
            currentUserEmail = currentUser.email.orEmpty(),
            currentUserName = currentUser.displayName.orEmpty().ifBlank { currentUser.email.orEmpty() }
        )
    )
    val uiState: StateFlow<LoanReportUiState> = _uiState.asStateFlow()

    private var adminStreamsJob: Job? = null
    private var hasAutoCheckedRecovery = false

    init {
        viewModelScope.launch {
            prefsRepo.consultantProfileFlow.collect { profile ->
                _uiState.update { it.copy(consultantProfile = profile) }
            }
        }
        viewModelScope.launch {
            prefsRepo.customIndustryRatesFlow.collect { rates ->
                _uiState.update { state ->
                    val recalculated = FinancialEngine.generate(state.input, rates)
                    state.copy(customIndustryRates = rates, report = recalculated)
                }
            }
        }
        viewModelScope.launch {
            firestoreRepo.observePricingConfig().collect { pricing ->
                _uiState.update { it.copy(pricingConfig = pricing) }
            }
        }
        viewModelScope.launch {
            firestoreRepo.observeUserReports(currentUser.uid).collect { reports ->
                _uiState.update { it.copy(myReports = reports) }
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
        }
    }

    fun selectTab(tab: AppTab) {
        if (tab == AppTab.ADMIN && !_uiState.value.isAdmin) return
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun selectIndustry(industryId: String) {
        _uiState.update { state ->
            val seeded = seedInputFromTemplate(industryId, state.input, state.customIndustryRates)
            val generated = FinancialEngine.generate(seeded, state.customIndustryRates)
            state.copy(
                input = seeded,
                report = generated,
                sectionOverrides = emptyMap()
            )
        }
    }

    fun updateInput(transform: (ProjectInput) -> ProjectInput) {
        _uiState.update { state ->
            val updated = transform(state.input)
            val generated = FinancialEngine.generate(updated, state.customIndustryRates)
            state.copy(input = updated, report = generated)
        }
    }

    fun resetAdvancedToIndustryDefaults() {
        val currentId = _uiState.value.input.industryId
        selectIndustry(currentId)
        _uiState.update { it.copy(statusMessage = "Reset assumptions to ${IndustryTemplateLibrary.findById(currentId).name} defaults") }
    }

    fun updateSectionNarrative(sectionId: String, newText: String) {
        _uiState.update { state ->
            state.copy(sectionOverrides = state.sectionOverrides + (sectionId to newText))
        }
    }

    fun resetSectionNarrative(sectionId: String) {
        _uiState.update { state ->
            state.copy(sectionOverrides = state.sectionOverrides - sectionId)
        }
    }

    fun updateMachineryItems(items: List<MachineryItem>) {
        updateInput { it.copy(customMachineryList = items) }
    }

    fun toggleChecklistItem(id: String) {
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

    // ==================== SAVED REPORTS (MY REPORTS) ====================

    fun startNewReport() {
        _uiState.update { state ->
            val fresh = seedInputFromTemplate("manufacturing", existing = null, customRates = state.customIndustryRates)
            val generated = FinancialEngine.generate(fresh, state.customIndustryRates)
            state.copy(
                activeReportId = null,
                input = fresh,
                report = generated,
                sectionOverrides = emptyMap(),
                checklist = IndustryTemplateLibrary.defaultSupportingDocuments(),
                showMaterialChangeDialog = false,
                activeTab = AppTab.INPUT,
                statusMessage = "Started a new loan project report"
            )
        }
    }

    fun cloneCurrentInputsAsNewReport() {
        _uiState.update { state ->
            state.copy(
                activeReportId = null,
                showMaterialChangeDialog = false
            )
        }
        saveCurrentReport(markAsUnpaidReady = true, silent = false)
    }

    fun dismissMaterialChangeDialog() {
        _uiState.update { it.copy(showMaterialChangeDialog = false) }
    }

    fun openSavedReport(record: SavedReportRecord, targetTab: AppTab = AppTab.REPORT) {
        val payload = ProjectInputSerializer.deserialize(record.inputJson)
        _uiState.update { state ->
            val input = payload?.input ?: seedInputFromTemplate(record.industryId, customRates = state.customIndustryRates).copy(
                applicantBusinessName = record.businessName,
                proprietorName = record.proprietorName,
                loanAmountRequired = record.loanAmount,
                loanType = runCatching { LoanType.valueOf(record.loanType) }.getOrDefault(LoanType.TERM_LOAN)
            )
            val generated = FinancialEngine.generate(input, state.customIndustryRates)
            state.copy(
                activeReportId = record.reportId,
                input = input,
                report = generated,
                sectionOverrides = payload?.sectionOverrides ?: emptyMap(),
                checklist = payload?.checklist ?: IndustryTemplateLibrary.defaultSupportingDocuments(),
                activeTab = targetTab,
                statusMessage = "Loaded ${record.businessName.ifBlank { record.industryName }}"
            )
        }
    }

    fun saveCurrentReport(markAsUnpaidReady: Boolean = false, silent: Boolean = false) {
        val state = _uiState.value
        val existing = state.activeSavedReport
        if (existing != null && existing.isMateriallyDifferentFrom(state.input)) {
            _uiState.update { it.copy(showMaterialChangeDialog = true) }
            return
        }

        // Assign a stable reportId synchronously so concurrent saves or checkout never duplicate drafts
        val targetReportId = state.activeReportId?.takeIf { it.isNotBlank() }
            ?: "REP_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(8).uppercase()}"
        _uiState.update { it.copy(activeReportId = targetReportId, isSavingDraft = true) }

        viewModelScope.launch {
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
                        statusMessage = if (silent) it.statusMessage else {
                            if (existing?.paidUnlocked == true) "Saved revised paid report (no extra charge)"
                            else "Report saved to My Reports"
                        }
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

    fun openCheckoutForCurrentReport(preferredTier: ReportPackageTier = ReportPackageTier.WITH_CMA_EXCEL) {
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
    }

    fun closeCheckout() {
        _uiState.update { it.copy(checkout = CheckoutSessionState()) }
    }

    fun selectCheckoutTier(tier: ReportPackageTier) {
        _uiState.update { it.copy(checkout = it.checkout.copy(selectedTier = tier, errorMessage = null)) }
    }

    fun toggleCheckoutAddOn(addOnId: String) {
        _uiState.update { state ->
            val current = state.checkout.selectedAddOnIds
            val next = if (addOnId in current) current - addOnId else current + addOnId
            state.copy(checkout = state.checkout.copy(selectedAddOnIds = next, errorMessage = null))
        }
    }

    fun selectCheckoutMethod(method: PaymentMethodOption) {
        _uiState.update { it.copy(checkout = it.checkout.copy(selectedMethod = method, errorMessage = null)) }
    }

    fun createCheckoutOrder() {
        viewModelScope.launch {
            _uiState.update { it.copy(checkout = it.checkout.copy(isBusy = true, errorMessage = null)) }

            val state = _uiState.value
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

            // 3. Calculate exact payable INR (crediting previous paid price if upgrading tier)
            val previousPaidCredit = state.activeSavedReport?.takeIf { it.paidUnlocked }?.paidPriceInr ?: 0.0
            val amountInr = pricing.calculatePayableInr(
                tier = tier,
                selectedAddOnIds = state.checkout.selectedAddOnIds,
                alreadyPaidCreditInr = previousPaidCredit
            )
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

            // 5. Persist PENDING order record in Firestore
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
                priceInr = amountInr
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
                config = updatedConfig,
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
                val dir = File(context.filesDir, "branding").apply { mkdirs() }
                val dest = File(dir, "consultant_logo_${System.currentTimeMillis()}.png")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { out -> input.copyTo(out) }
                }
                val updated = _uiState.value.consultantProfile.copy(logoFilePath = dest.absolutePath)
                prefsRepo.saveConsultantProfile(updated)
                _uiState.update { it.copy(statusMessage = "Consultant logo updated") }
            } catch (e: Exception) {
                _uiState.update { it.copy(statusMessage = "Could not load logo: ${e.message}") }
            }
        }
    }

    fun removeLogo() {
        viewModelScope.launch {
            val updated = _uiState.value.consultantProfile.copy(logoFilePath = "")
            prefsRepo.saveConsultantProfile(updated)
        }
    }

    fun saveSignatureBitmap(bitmap: Bitmap) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val context = getApplication<Application>()
                val dir = File(context.filesDir, "branding").apply { mkdirs() }
                val dest = File(dir, "consultant_signature_${System.currentTimeMillis()}.png")
                FileOutputStream(dest).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                val updated = _uiState.value.consultantProfile.copy(signatureFilePath = dest.absolutePath)
                prefsRepo.saveConsultantProfile(updated)
                _uiState.update { it.copy(statusMessage = "Signature saved for PDF reports") }
            } catch (e: Exception) {
                _uiState.update { it.copy(statusMessage = "Failed to save signature: ${e.message}") }
            }
        }
    }

    fun clearSignature() {
        viewModelScope.launch {
            val updated = _uiState.value.consultantProfile.copy(signatureFilePath = "")
            prefsRepo.saveConsultantProfile(updated)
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
        val base = FormatUtils.sanitizeFileName(
            state.input.applicantBusinessName.ifBlank { state.report.template.name }
        )
        return when (kind) {
            ExportKind.PROJECT_REPORT_PDF -> "${base}_Project_Report.pdf"
            ExportKind.CMA_PDF -> "${base}_CMA_Analysis.pdf"
            ExportKind.EXCEL_WORKBOOK -> "${base}_Financial_Model.xlsx"
        }
    }

    fun exportToStream(kind: ExportKind, outputStream: OutputStream, onSuccess: () -> Unit = {}) {
        if (!ensureExportAllowedOrPrompt(kind)) return
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            try {
                val state = _uiState.value
                withContext(Dispatchers.IO) {
                    outputStream.use { os ->
                        writeExport(kind, state, os)
                    }
                }
                state.activeSavedReport?.let { saved ->
                    firestoreRepo.recordReportDownload(saved.reportId, saved.paidOrderId)
                }
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        statusMessage = "${kind.label} saved successfully"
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

    fun generateTempFileForShare(kind: ExportKind, onReady: (File, String) -> Unit) {
        if (!ensureExportAllowedOrPrompt(kind)) return
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            try {
                val state = _uiState.value
                val file = withContext(Dispatchers.IO) {
                    val exportDir = File(getApplication<Application>().cacheDir, "exports").apply { mkdirs() }
                    val outFile = File(exportDir, buildSuggestedFileName(kind))
                    FileOutputStream(outFile).use { os ->
                        writeExport(kind, state, os)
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

    private fun writeExport(kind: ExportKind, state: LoanReportUiState, os: OutputStream) {
        when (kind) {
            ExportKind.PROJECT_REPORT_PDF -> PdfProjectReportExporter.export(
                report = state.report,
                sectionOverrides = state.sectionOverrides,
                checklist = state.checklist,
                consultant = state.consultantProfile,
                outputStream = os
            )
            ExportKind.CMA_PDF -> PdfCmaExporter.export(
                report = state.report,
                consultant = state.consultantProfile,
                outputStream = os
            )
            ExportKind.EXCEL_WORKBOOK -> XlsxWorkbookExporter.export(
                report = state.report,
                consultant = state.consultantProfile,
                outputStream = os
            )
        }
    }
}
