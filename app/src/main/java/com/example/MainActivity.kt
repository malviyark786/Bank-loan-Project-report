package com.example

import android.app.Application
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.IosShare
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.GoogleSignInHelper
import com.example.ui.components.MaterialChangeWarningDialog
import com.example.ui.components.PayPerReportCheckoutDialog
import com.example.ui.screens.AdminPanelScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CmaScreen
import com.example.ui.screens.ExportScreen
import com.example.ui.screens.InputScreen
import com.example.ui.screens.MyReportsScreen
import com.example.ui.screens.ReportScreen
import com.example.ui.theme.LoanReportTheme
import com.example.viewmodel.AppTab
import com.example.viewmodel.ExportKind
import com.example.viewmodel.LoanReportViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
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

private data class NavItem(
    val tab: AppTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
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

    var pendingSaveKind by remember { mutableStateOf<ExportKind?>(null) }

    // Zero-permission Storage Access Framework (SAF) launchers for PDF & XLSX
    val createPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val kind = pendingSaveKind
        if (uri != null && kind != null) {
            context.contentResolver.openOutputStream(uri)?.let { os ->
                viewModel.exportToStream(kind, os)
            }
        }
        pendingSaveKind = null
    }

    val createExcelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
    ) { uri ->
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.let { os ->
                viewModel.exportToStream(ExportKind.EXCEL_WORKBOOK, os)
            }
        }
        pendingSaveKind = null
    }

    // Zero-permission Android Photo Picker for Consultant Logo
    val logoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.saveLogoFromUri(uri)
        }
    }

    fun triggerSave(kind: ExportKind) {
        if (!viewModel.ensureExportAllowedOrPrompt(kind)) return
        pendingSaveKind = kind
        val fileName = viewModel.buildSuggestedFileName(kind)
        if (kind == ExportKind.EXCEL_WORKBOOK) {
            createExcelLauncher.launch(fileName)
        } else {
            createPdfLauncher.launch(fileName)
        }
    }

    fun triggerShare(kind: ExportKind) {
        if (!viewModel.ensureExportAllowedOrPrompt(kind)) return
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
            context.startActivity(Intent.createChooser(shareIntent, "Share ${kind.label}"))
        }
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    // Handle hardware/gesture back press from secondary tabs back to Input tab
    BackHandler(enabled = state.activeTab != AppTab.INPUT) {
        if (state.activeTab == AppTab.ADMIN) {
            viewModel.selectTab(AppTab.EXPORT)
        } else {
            viewModel.selectTab(AppTab.INPUT)
        }
    }

    val bottomNavItems = listOf(
        NavItem(AppTab.INPUT, Icons.Filled.EditNote, Icons.Outlined.EditNote),
        NavItem(AppTab.REPORT, Icons.Filled.Description, Icons.Outlined.Description),
        NavItem(AppTab.CMA, Icons.Filled.Assessment, Icons.Outlined.Assessment),
        NavItem(AppTab.MY_REPORTS, Icons.Filled.FolderOpen, Icons.Outlined.FolderOpen),
        NavItem(AppTab.EXPORT, Icons.Filled.IosShare, Icons.Outlined.IosShare)
    )
    val railNavItems = if (state.isAdmin) {
        bottomNavItems + NavItem(
            AppTab.ADMIN,
            Icons.Filled.AdminPanelSettings,
            Icons.Outlined.AdminPanelSettings
        )
    } else {
        bottomNavItems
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
                                label = { Text(item.tab.label, maxLines = 1) },
                                modifier = Modifier.testTag("nav_${item.tab.name.lowercase()}")
                            )
                        }
                    }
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

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val contentModifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 920.dp)

                    when (state.activeTab) {
                        AppTab.INPUT -> InputScreen(
                            state = state,
                            viewModel = viewModel,
                            onOpenReport = {
                                viewModel.saveCurrentReport(markAsUnpaidReady = false, silent = true)
                                viewModel.selectTab(AppTab.REPORT)
                            },
                            onOpenCma = {
                                viewModel.saveCurrentReport(markAsUnpaidReady = false, silent = true)
                                viewModel.selectTab(AppTab.CMA)
                            },
                            modifier = contentModifier
                        )
                        AppTab.REPORT -> ReportScreen(
                            state = state,
                            viewModel = viewModel,
                            onGoToCma = { viewModel.selectTab(AppTab.CMA) },
                            onGoToExport = { viewModel.selectTab(AppTab.EXPORT) },
                            modifier = contentModifier
                        )
                        AppTab.CMA -> CmaScreen(
                            state = state,
                            viewModel = viewModel,
                            onExportCmaPdf = { triggerShare(ExportKind.CMA_PDF) },
                            modifier = contentModifier
                        )
                        AppTab.MY_REPORTS -> MyReportsScreen(
                            state = state,
                            viewModel = viewModel,
                            modifier = contentModifier
                        )
                        AppTab.EXPORT -> ExportScreen(
                            state = state,
                            viewModel = viewModel,
                            onRequestSave = { kind -> triggerSave(kind) },
                            onRequestShare = { kind -> triggerShare(kind) },
                            onPickLogo = {
                                logoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onOpenAdmin = { viewModel.selectTab(AppTab.ADMIN) },
                            onSignOut = onSignOut,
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

    if (state.checkout.isVisible) {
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
            onCreateOrder = { viewModel.createCheckoutOrder() },
            onExecutePayment = { outcome -> viewModel.executeAndVerifyPayment(outcome) },
            onRetryFailedPayment = { viewModel.retryAfterFailedPayment() },
            onDismiss = {
                val wasSuccess = state.checkout.phase == com.example.viewmodel.CheckoutPhase.SUCCESS
                viewModel.closeCheckout()
                if (wasSuccess) {
                    viewModel.selectTab(AppTab.EXPORT)
                }
            }
        )
    }

    if (state.showMaterialChangeDialog) {
        MaterialChangeWarningDialog(
            businessName = state.input.applicantBusinessName.ifBlank { state.report.template.name },
            onStartNewReport = { viewModel.cloneCurrentInputsAsNewReport() },
            onDismiss = { viewModel.dismissMaterialChangeDialog() }
        )
    }
}
