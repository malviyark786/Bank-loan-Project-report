package com.example

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ads.AdMobManager
import com.example.auth.GoogleSignInHelper
import com.example.export.PdfDocumentType
import com.example.jobs.ReportJobStatus
import com.example.model.MachineryQuotation
import com.example.ui.components.AdMobBannerBar
import com.example.ui.components.BackgroundJobInProgressStrip
import com.example.ui.components.GlobalReportReadyBanner
import com.example.ui.components.MaterialChangeWarningDialog
import com.example.ui.components.PayPerReportCheckoutDialog
import com.example.ui.components.WatermarkedPdfPreviewDialog
import com.example.ui.screens.AdminPanelScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CmaScreen
import com.example.ui.screens.EmiCalculatorScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.InputScreen
import com.example.ui.screens.LoyaltyMembershipScreen
import com.example.ui.screens.MyReportsScreen
import com.example.ui.screens.ReportScreen
import com.example.ui.theme.LoanReportTheme
import com.example.viewmodel.AppTab
import com.example.viewmodel.ExportKind
import com.example.viewmodel.LoanReportUiState
import com.example.viewmodel.LoanReportViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LoanReportTheme {
                LoanReportAuthGate()
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private data class NavItem(
    val tab: AppTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val shortLabel: String = tab.label
)

@Composable
fun LoanReportAuthGate() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth = remember { FirebaseAuth.getInstance() }
    var currentUser by remember { mutableStateOf<FirebaseUser?>(auth.currentUser) }
    var isSigningIn by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    // Attempt silent returning-user sign-in once when signed out
    LaunchedEffect(Unit) {
        if (auth.currentUser == null) {
            GoogleSignInHelper.trySilentSignIn(context)
        }
    }

    val signedInUser = currentUser
    if (signedInUser == null) {
        AuthScreen(
            isLoading = isSigningIn,
            errorMessage = authError,
            onSignInWithGoogle = {
                scope.launch {
                    isSigningIn = true
                    authError = null
                    GoogleSignInHelper.signInInteractive(context)
                        .onFailure { err -> authError = err.localizedMessage }
                    isSigningIn = false
                }
            }
        )
    } else {
        key(signedInUser.uid) {
            val app = context.applicationContext as Application
            val vm: LoanReportViewModel = viewModel(
                key = signedInUser.uid,
                factory = viewModelFactory {
                    initializer { LoanReportViewModel(app, signedInUser) }
                }
            )
            LoanReportProApp(
                viewModel = vm,
                onSignOut = {
                    scope.launch {
                        GoogleSignInHelper.signOut(context)
                    }
                }
            )
        }
    }
}

@Composable
fun LoanReportProApp(
    viewModel: LoanReportViewModel,
    onSignOut: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    // Defer AdMob SDK / WebView warmup slightly so cold-start first frame renders uncontended
    LaunchedEffect(Unit) {
        delay(350L)
        AdMobManager.initialize(context.applicationContext)
    }

    // Block screenshots only while inspecting unpaid CMA data or a locked watermarked preview.
    val shouldBlockScreenshots = !LoanReportUiState.FREE_FOR_ALL_MODE && (
        (state.activeTab == AppTab.CMA && !state.canExportKind(ExportKind.CMA_PDF)) ||
            (state.watermarkedPreview.isVisible && !state.canExportKind(ExportKind.PROJECT_REPORT_PDF))
        )

    LaunchedEffect(context, shouldBlockScreenshots) {
        val window = context.findActivity()?.window ?: return@LaunchedEffect
        val isCurrentlySecure = (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        if (shouldBlockScreenshots && !isCurrentlySecure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else if (!shouldBlockScreenshots && isCurrentlySecure) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    DisposableEffect(context) {
        onDispose {
            val window = context.findActivity()?.window
            if (window != null && (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    var pendingSaveKindName by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var cmaSensitivityJumpTick by remember { mutableIntStateOf(0) }

    // Zero-permission Storage Access Framework (SAF) launchers for PDF & XLSX
    val createPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val kind = pendingSaveKindName?.let { runCatching { ExportKind.valueOf(it) }.getOrNull() }
        if (uri != null && kind != null) {
            viewModel.exportToUri(kind, uri)
        }
        pendingSaveKindName = null
    }

    val createExcelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
    ) { uri ->
        if (uri != null) {
            viewModel.exportToUri(ExportKind.EXCEL_WORKBOOK, uri)
        }
        pendingSaveKindName = null
    }

    val createCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val kind = pendingSaveKindName?.let { runCatching { ExportKind.valueOf(it) }.getOrNull() }
        if (uri != null && kind != null) {
            viewModel.exportToUri(kind, uri)
        }
        pendingSaveKindName = null
    }

    // Zero-permission Android Photo Picker for Consultant Logo
    val logoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.saveLogoFromUri(uri)
        }
    }

    // Zero-permission Storage Access Framework picker for Machinery Quotations (PDF or Image)
    val quotationPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.addMachineryQuotationFromUri(uri)
        }
    }

    fun launchQuotationPicker() {
        quotationPickerLauncher.launch(arrayOf("application/pdf", "image/*"))
    }

    fun openQuotationFile(quotation: MachineryQuotation) {
        val intent = viewModel.createQuotationViewIntent(quotation) ?: return
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Open ${quotation.fileName}"))
        }
    }

    fun launchSaveDocument(kind: ExportKind) {
        pendingSaveKindName = kind.name
        val fileName = viewModel.buildSuggestedFileName(kind)
        when (kind) {
            ExportKind.EXCEL_WORKBOOK -> createExcelLauncher.launch(fileName)
            ExportKind.AMORTIZATION_CSV,
            ExportKind.FINANCIAL_PROJECTIONS_CSV -> createCsvLauncher.launch(fileName)
            ExportKind.STANDARD_LOAN_REPORT_PDF,
            ExportKind.PROJECT_REPORT_PDF,
            ExportKind.CMA_PDF,
            ExportKind.FINANCIAL_PROJECTION_PDF -> createPdfLauncher.launch(fileName)
        }
    }

    fun launchShareDocument(kind: ExportKind) {
        if (kind == ExportKind.STANDARD_LOAN_REPORT_PDF ||
            kind == ExportKind.PROJECT_REPORT_PDF ||
            kind == ExportKind.CMA_PDF ||
            kind == ExportKind.FINANCIAL_PROJECTION_PDF
        ) {
            viewModel.generateShareablePdf(kind) { doc ->
                runCatching {
                    context.startActivity(viewModel.createPdfShareIntent(doc))
                }
            }
        } else {
            viewModel.generateTempFileForShare(kind) { file, mimeType ->
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = mimeType
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, file.name)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching {
                    context.startActivity(Intent.createChooser(shareIntent, "Share ${kind.label}"))
                }
            }
        }
    }

    fun triggerSave(kind: ExportKind) {
        if (!viewModel.ensureExportAllowedOrPrompt(kind)) return
        AdMobManager.showInterstitialThen(context.findActivity()) {
            launchSaveDocument(kind)
        }
    }

    fun openGeneratedPdfDocument(doc: com.example.export.GeneratedPdfDocument) {
        runCatching {
            context.startActivity(viewModel.createPdfViewIntent(doc))
        }.onFailure {
            runCatching {
                context.startActivity(viewModel.createPdfShareIntent(doc))
            }
        }
    }

    fun openReadyJobReport(jobId: String) {
        val doc = viewModel.getReadyDocumentForJob(jobId)
        viewModel.dismissReadyReportNotification()
        if (doc != null) {
            openGeneratedPdfDocument(doc)
        } else {
            viewModel.selectTab(AppTab.REPORT)
        }
    }

    fun triggerDownloadPdf(kind: ExportKind) {
        if (!viewModel.ensureExportAllowedOrPrompt(kind)) return
        AdMobManager.showInterstitialThen(context.findActivity()) {
            viewModel.submitAsyncReportGenerationJob(kind)
        }
    }

    fun triggerShare(kind: ExportKind) {
        if (!viewModel.ensureExportAllowedOrPrompt(kind)) return
        AdMobManager.showInterstitialThen(context.findActivity()) {
            launchShareDocument(kind)
        }
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    // Handle hardware/gesture back press from secondary tabs back to Home tab
    BackHandler(enabled = state.activeTab != AppTab.HOME) {
        if (state.activeTab == AppTab.ADMIN) {
            viewModel.selectTab(AppTab.REPORT)
        } else {
            viewModel.selectTab(AppTab.HOME)
        }
    }

    val bottomNavItems = remember {
        listOf(
            NavItem(AppTab.HOME, Icons.Filled.Home, Icons.Outlined.Home, shortLabel = "Home"),
            NavItem(AppTab.INPUT, Icons.Filled.Tune, Icons.Outlined.Tune, shortLabel = "Custom"),
            NavItem(AppTab.REPORT, Icons.Filled.Description, Icons.Outlined.Description, shortLabel = "Report"),
            NavItem(AppTab.CMA, Icons.Filled.Assessment, Icons.Outlined.Assessment, shortLabel = "CMA"),
            NavItem(AppTab.EMI_CALCULATOR, Icons.Filled.Calculate, Icons.Outlined.Calculate, shortLabel = "EMI")
        )
    }
    val railNavItems = remember(state.isAdmin) {
        val baseRail = listOf(
            NavItem(AppTab.HOME, Icons.Filled.Home, Icons.Outlined.Home),
            NavItem(AppTab.INPUT, Icons.Filled.Tune, Icons.Outlined.Tune),
            NavItem(AppTab.REPORT, Icons.Filled.Description, Icons.Outlined.Description),
            NavItem(AppTab.CMA, Icons.Filled.Assessment, Icons.Outlined.Assessment),
            NavItem(AppTab.EMI_CALCULATOR, Icons.Filled.Calculate, Icons.Outlined.Calculate),
            NavItem(AppTab.LOYALTY, Icons.Filled.WorkspacePremium, Icons.Outlined.WorkspacePremium)
        )
        if (state.isAdmin) {
            baseRail + NavItem(
                AppTab.ADMIN,
                Icons.Filled.AdminPanelSettings,
                Icons.Outlined.AdminPanelSettings
            )
        } else {
            baseRail
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        AdMobBannerBar()
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            bottomNavItems.forEach { item ->
                                val selected = state.activeTab == item.tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(item.tab) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.tab.label
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = item.shortLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag("nav_${item.tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                } else {
                    AdMobBannerBar(modifier = Modifier.navigationBarsPadding())
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        railNavItems.forEach { item ->
                            val selected = state.activeTab == item.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(item.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.tab.label
                                    )
                                },
                                label = { Text(item.tab.label) },
                                modifier = Modifier.testTag("nav_rail_${item.tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val readyNotif = state.readyReportNotification
                    val activeJob = state.activeBackgroundJob
                    if (readyNotif != null) {
                        GlobalReportReadyBanner(
                            notification = readyNotif,
                            onOpen = { openReadyJobReport(readyNotif.jobId) },
                            onDismiss = { viewModel.dismissReadyReportNotification() },
                            modifier = Modifier.widthIn(max = 920.dp)
                        )
                    } else if (activeJob != null &&
                        state.activeTab != AppTab.REPORT &&
                        state.activeTab != AppTab.EXPORT &&
                        (activeJob.parsedStatus == ReportJobStatus.QUEUED || activeJob.parsedStatus == ReportJobStatus.PROCESSING)
                    ) {
                        BackgroundJobInProgressStrip(
                            job = activeJob,
                            onViewProgress = { viewModel.selectTab(AppTab.REPORT) },
                            modifier = Modifier.widthIn(max = 920.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        val contentModifier = remember {
                            Modifier
                                .fillMaxSize()
                                .widthIn(max = 920.dp)
                        }

                        when (state.activeTab) {
                            AppTab.HOME -> HomeScreen(
                                state = state,
                                viewModel = viewModel,
                                onGenerateReport = {
                                    viewModel.generateReportFromHome(goToSavedReports = false)
                                },
                                onOpenSavedReports = {
                                    viewModel.selectTab(AppTab.MY_REPORTS)
                                },
                                onOpenLoyalty = {
                                    viewModel.selectTab(AppTab.LOYALTY)
                                },
                                onUploadQuotation = { launchQuotationPicker() },
                                onViewQuotation = { q -> openQuotationFile(q) },
                                modifier = contentModifier
                            )
                            AppTab.EMI_CALCULATOR -> EmiCalculatorScreen(
                                state = state,
                                onBack = { viewModel.selectTab(AppTab.HOME) },
                                onApplyToProject = { p, r, y, m ->
                                    viewModel.applyEmiCalculatorToProject(p, r, y, m)
                                },
                                onApplyAndGenerateReport = { p, r, y, m ->
                                    viewModel.applyEmiCalculatorToProject(p, r, y, m)
                                    viewModel.generateReportFromHome(goToSavedReports = false)
                                },
                                modifier = contentModifier
                            )
                            AppTab.INPUT -> InputScreen(
                                state = state,
                                viewModel = viewModel,
                                onOpenReport = {
                                    viewModel.generateAndOpenReport()
                                },
                                onOpenCma = {
                                    viewModel.generateAndOpenCma()
                                },
                                onBackToHome = { viewModel.selectTab(AppTab.HOME) },
                                onUploadQuotation = { launchQuotationPicker() },
                                onViewQuotation = { q -> openQuotationFile(q) },
                                modifier = contentModifier
                            )
                            AppTab.REPORT, AppTab.EXPORT -> ReportScreen(
                                state = state,
                                viewModel = viewModel,
                                onGoToCma = { viewModel.selectTab(AppTab.CMA) },
                                onOpenSensitivity = {
                                    cmaSensitivityJumpTick += 1
                                    viewModel.selectTab(AppTab.CMA)
                                },
                                onRequestSave = { kind -> triggerSave(kind) },
                                onRequestShare = { kind -> triggerShare(kind) },
                                onRequestDownloadPdf = { kind -> triggerDownloadPdf(kind) },
                                onOpenPdf = { doc -> openGeneratedPdfDocument(doc) },
                                onSharePdfDocument = { doc ->
                                    context.startActivity(viewModel.createPdfShareIntent(doc))
                                },
                                onPickLogo = {
                                    logoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onOpenAdmin = { viewModel.selectTab(AppTab.ADMIN) },
                                onOpenLoyalty = { viewModel.selectTab(AppTab.LOYALTY) },
                                onSignOut = onSignOut,
                                modifier = contentModifier
                            )
                            AppTab.CMA -> CmaScreen(
                                state = state,
                                viewModel = viewModel,
                                openSensitivitySignal = cmaSensitivityJumpTick,
                                modifier = contentModifier
                            )
                            AppTab.MY_REPORTS -> MyReportsScreen(
                                state = state,
                                viewModel = viewModel,
                                onOpenReadyJob = { jobId -> openReadyJobReport(jobId) },
                                modifier = contentModifier
                            )
                            AppTab.LOYALTY -> LoyaltyMembershipScreen(
                                state = state,
                                viewModel = viewModel,
                                onBack = { viewModel.selectTab(AppTab.HOME) },
                                modifier = contentModifier
                            )
                            AppTab.ADMIN -> AdminPanelScreen(
                                state = state,
                                viewModel = viewModel,
                                modifier = contentModifier
                            )
                        }
                    }
                }
            }
        }
    }

    if (!state.isFreeAccessMode && state.checkout.isVisible) {
        val activeSaved = state.activeSavedReport
        PayPerReportCheckoutDialog(
            checkout = state.checkout,
            pricing = state.pricingConfig,
            alreadyUnlockedTier = state.currentUnlockedTier,
            alreadyPaidCreditInr = activeSaved?.takeIf { it.paidUnlocked }?.paidPriceInr ?: 0.0,
            businessName = state.input.applicantBusinessName,
            loanAmount = state.input.loanAmountRequired,
            onSelectTier = { viewModel.selectCheckoutTier(it) },
            onToggleAddOn = { viewModel.toggleCheckoutAddOn(it) },
            onSelectMethod = { viewModel.selectCheckoutMethod(it) },
            onCouponCodeChange = { viewModel.updateCheckoutCouponCode(it) },
            onCreateOrder = { viewModel.createCheckoutOrder() },
            onExecutePayment = { outcome -> viewModel.executeAndVerifyPayment(outcome) },
            onRetryFailedPayment = { viewModel.retryAfterFailedPayment() },
            onDismiss = {
                val wasSuccess = state.checkout.phase == com.example.viewmodel.CheckoutPhase.SUCCESS
                viewModel.closeCheckout()
                if (wasSuccess) {
                    viewModel.selectTab(AppTab.REPORT)
                }
            }
        )
    }

    if (!state.isFreeAccessMode && state.showMaterialChangeDialog) {
        MaterialChangeWarningDialog(
            businessName = state.input.applicantBusinessName.ifBlank { state.report.template.name },
            onStartNewReport = { viewModel.cloneCurrentInputsAsNewReport() },
            onDismiss = { viewModel.dismissMaterialChangeDialog() }
        )
    }

    if (state.watermarkedPreview.isVisible) {
        val previewDocType = state.watermarkedPreview.documentType
        val isPreviewDocUnlocked = when (previewDocType) {
            PdfDocumentType.CMA_ANALYSIS -> state.canExportKind(ExportKind.CMA_PDF)
            else -> state.canExportKind(ExportKind.PROJECT_REPORT_PDF)
        }
        WatermarkedPdfPreviewDialog(
            previewState = state.watermarkedPreview,
            pricing = state.pricingConfig,
            isCurrentDocUnlocked = isPreviewDocUnlocked,
            canPreviewCma = state.canPreviewPdfDocument(PdfDocumentType.CMA_ANALYSIS),
            canPreviewSummary = state.canPreviewPdfDocument(PdfDocumentType.FINANCIAL_PROJECTION_SUMMARY),
            onSwitchDocumentType = { docType -> viewModel.openWatermarkedPdfPreview(docType) },
            onPayAndUnlock = { tier ->
                viewModel.closeWatermarkedPdfPreview()
                viewModel.openCheckoutForCurrentReport(tier)
            },
            onDismiss = { viewModel.closeWatermarkedPdfPreview() }
        )
    }
}
