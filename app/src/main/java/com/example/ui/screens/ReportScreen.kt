package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import com.example.billing.ReportPackageTier
import com.example.engine.FormatUtils
import com.example.export.GeneratedPdfDocument
import com.example.export.PdfDocumentType
import com.example.export.PdfReportWriter
import com.example.model.ProjectReportOutput
import com.example.ui.components.AccountAdminCard
import com.example.ui.components.ActiveReportJobCard
import com.example.ui.components.ConsultantBrandingCard
import com.example.ui.components.DscrEligibilityBarChartCard
import com.example.ui.components.IndustryDefaultRatesCard
import com.example.ui.components.PendingPaymentRecoveryBanner
import com.example.ui.components.SignaturePadDialog
import com.example.viewmodel.ExportKind
import com.example.viewmodel.LoanReportUiState
import com.example.viewmodel.LoanReportViewModel

/**
 * Two-Report Loan PDF Hub.
 *
 * 1. Standard Bank Loan Report (FREE): No preview; direct Download & Share of a complete
 *    bank-ready loan application PDF containing customer details, loan purpose & scheme,
 *    industry review, project cost, projected P&L (up to 5 yrs / loan term), and Balance Sheet
 *    (without CMA data).
 * 2. Premium Project Report + CMA & Analytics (₹1,000): Includes everything in the Standard
 *    Report PLUS full RBI CMA Forms I–VII, Ratio Analysis, Balance Sheet Analysis, Break-Even,
 *    Cash-Flow DSCR, and Sensitivity Stress Testing.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun ReportScreen(
    state: LoanReportUiState,
    viewModel: LoanReportViewModel,
    onGoToCma: () -> Unit,
    onOpenSensitivity: () -> Unit = onGoToCma,
    onRequestSave: (ExportKind) -> Unit,
    onRequestShare: (ExportKind) -> Unit,
    onRequestDownloadPdf: (ExportKind) -> Unit = onRequestSave,
    onOpenPdf: (GeneratedPdfDocument) -> Unit = {},
    onSharePdfDocument: (GeneratedPdfDocument) -> Unit = {},
    onPickLogo: () -> Unit,
    onOpenAdmin: () -> Unit,
    onOpenLoyalty: () -> Unit = {},
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val report = state.report
    val pricing = state.pricingConfig
    val isFreeMode = LoanReportUiState.FREE_FOR_ALL_MODE
    val premiumUnlocked = state.canExportKind(ExportKind.PROJECT_REPORT_PDF)
    val excelUnlocked = state.canExportKind(ExportKind.EXCEL_WORKBOOK)
    val premiumPriceLabel = FormatUtils.formatInr(pricing.priceForPackage(ReportPackageTier.WITH_CMA), false)

    val activeBizName = state.input.applicantBusinessName.ifBlank {
        "Proposed ${report.template.name} Enterprise"
    }
    val activeCoverTheme = remember(state.input.loanSchemeName, state.input.loanAmountRequired) {
        PdfReportWriter.resolveSchemeCoverTheme(
            loanScheme = state.input.loanSchemeName,
            loanAmount = state.input.loanAmountRequired
        )
    }

    var showSignaturePad by remember { mutableStateOf(false) }
    var showSpreadsheets by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("report_screen")
    ) {
        // Compact Top Header
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Loan Reports",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "$activeBizName • ${FormatUtils.formatInr(state.input.loanAmountRequired, false)} • ${report.projectionYears}-Yr",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { onRequestShare(ExportKind.STANDARD_LOAN_REPORT_PDF) },
                        modifier = Modifier.testTag("report_quick_share_pdf_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Share Standard Bank Loan Report PDF",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                // Active Scheme Cover Style Pill
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(activeCoverTheme.heroBgColor).copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, Color(activeCoverTheme.heroBgColor).copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                        .testTag("active_scheme_cover_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(Color(activeCoverTheme.heroBgColor), CircleShape)
                        )
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(Color(activeCoverTheme.accentStripeColor), CircleShape)
                        )
                        Text(
                            text = "PDF Cover Style: ${activeCoverTheme.schemeRibbonText}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (!isFreeMode && state.pendingOrders.isNotEmpty()) {
                item(key = "report_pending_recovery") {
                    PendingPaymentRecoveryBanner(
                        pendingOrders = state.pendingOrders,
                        isRecovering = state.isRecoveringPayment,
                        onRecoverClick = { order -> viewModel.recoverPendingOrder(order) }
                    )
                }
            }

            val activeJob = state.activeBackgroundJob
            if (activeJob != null) {
                item(key = "active_background_report_job") {
                    val readyDoc = state.readyJobDocuments[activeJob.jobId]
                    ActiveReportJobCard(
                        job = activeJob,
                        hasReadyDocument = readyDoc != null,
                        onOpenReady = {
                            if (readyDoc != null) {
                                viewModel.dismissReadyReportNotification()
                                onOpenPdf(readyDoc)
                            }
                        },
                        onRetry = { viewModel.retryReportJob(activeJob.jobId) },
                        onDismiss = { viewModel.dismissActiveBackgroundJob() }
                    )
                }
            }

            if (state.isExporting) {
                item(key = "exporting_progress") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Text("Generating A4 PDF report...", style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }

            // Quick open/share bar for the most recently generated PDF
            val generatedPdf = state.lastGeneratedPdf
            if (generatedPdf != null) {
                item(key = "last_generated_pdf") {
                    LastGeneratedPdfCard(
                        generatedPdf = generatedPdf,
                        onOpenPdf = { onOpenPdf(generatedPdf) },
                        onSharePdf = { onSharePdfDocument(generatedPdf) }
                    )
                }
            }

            // REPORT TYPE 1: Standard Bank Loan Project Report (FREE — No Preview, Direct Download & Share)
            item(key = "report_type_1_standard") {
                StandardReportCard(
                    projectionYears = report.projectionYears,
                    enabled = !state.isExporting,
                    onDownload = { onRequestDownloadPdf(ExportKind.STANDARD_LOAN_REPORT_PDF) },
                    onShare = { onRequestShare(ExportKind.STANDARD_LOAN_REPORT_PDF) },
                    onSaveAs = { onRequestSave(ExportKind.STANDARD_LOAN_REPORT_PDF) }
                )
            }

            // REPORT TYPE 2: Premium Project Report + CMA & Financial Analytics (₹1,000)
            item(key = "report_type_2_premium") {
                PremiumReportCard(
                    report = report,
                    projectionYears = report.projectionYears,
                    priceLabel = premiumPriceLabel,
                    isUnlocked = premiumUnlocked,
                    enabled = !state.isExporting,
                    onOpenSensitivity = onOpenSensitivity,
                    onPreview = {
                        viewModel.openWatermarkedPdfPreview(PdfDocumentType.FULL_PROJECT_REPORT)
                    },
                    onUnlock = {
                        viewModel.openCheckoutForCurrentReport(ReportPackageTier.WITH_CMA)
                    },
                    onDownload = { onRequestDownloadPdf(ExportKind.PROJECT_REPORT_PDF) },
                    onShare = { onRequestShare(ExportKind.PROJECT_REPORT_PDF) },
                    onSaveAs = { onRequestSave(ExportKind.PROJECT_REPORT_PDF) }
                )
            }

            // Free Standard vs. Premium (₹1,000) Feature Comparison Card
            item(key = "free_vs_premium_comparison") {
                FreeVsPremiumComparisonCard(
                    projectionYears = report.projectionYears,
                    premiumPriceLabel = premiumPriceLabel,
                    isPremiumUnlocked = premiumUnlocked,
                    enabled = !state.isExporting,
                    onUnlockPremium = {
                        viewModel.openCheckoutForCurrentReport(ReportPackageTier.WITH_CMA)
                    }
                )
            }

            // Collapsible Excel & CSV Exports (collapsed by default)
            item(key = "collapsible_spreadsheets") {
                CollapsibleSectionHeader(
                    icon = Icons.Default.TableChart,
                    title = "Excel & CSV Exports",
                    subtitle = "Workbook (.xlsx), Amortization & Projections (.csv)",
                    expanded = showSpreadsheets,
                    onToggle = { showSpreadsheets = !showSpreadsheets },
                    tag = "report_toggle_spreadsheets"
                )
                AnimatedVisibility(visible = showSpreadsheets) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(top = 10.dp)
                    ) {
                        SpreadsheetExportCard(
                            icon = Icons.Default.TableChart,
                            accentColor = MaterialTheme.colorScheme.tertiary,
                            title = "Excel Financial Workbook (.xlsx)",
                            subtitle = "16 formatted sheets: P&L, Balance Sheet, Amortization & CMA Forms I–VII",
                            requiredPriceLabel = FormatUtils.formatInr(pricing.priceForPackage(ReportPackageTier.WITH_CMA_EXCEL), false),
                            isUnlocked = excelUnlocked,
                            saveTag = "save_excel_button",
                            shareTag = "share_excel_button",
                            enabled = !state.isExporting,
                            onUnlock = { viewModel.openCheckoutForCurrentReport(ReportPackageTier.WITH_CMA_EXCEL) },
                            onSave = { onRequestSave(ExportKind.EXCEL_WORKBOOK) },
                            onShare = { onRequestShare(ExportKind.EXCEL_WORKBOOK) }
                        )
                        SpreadsheetExportCard(
                            icon = Icons.Default.TableChart,
                            accentColor = MaterialTheme.colorScheme.primary,
                            title = "Loan Amortization Schedule (.csv)",
                            subtitle = "Yearly principal & interest breakdown plus month-by-month repayment ledger",
                            requiredPriceLabel = FormatUtils.formatInr(pricing.priceForPackage(ReportPackageTier.WITH_CMA_EXCEL), false),
                            isUnlocked = state.canExportKind(ExportKind.AMORTIZATION_CSV),
                            saveTag = "save_amortization_csv_button",
                            shareTag = "share_amortization_csv_button",
                            enabled = !state.isExporting,
                            onUnlock = { viewModel.openCheckoutForCurrentReport(ReportPackageTier.WITH_CMA_EXCEL) },
                            onSave = { onRequestSave(ExportKind.AMORTIZATION_CSV) },
                            onShare = { onRequestShare(ExportKind.AMORTIZATION_CSV) }
                        )
                        SpreadsheetExportCard(
                            icon = Icons.Default.TableChart,
                            accentColor = MaterialTheme.colorScheme.secondary,
                            title = "Financial Projections (.csv)",
                            subtitle = "${report.projectionYears}-year P&L, Balance Sheet, Cash Flow, DSCR & Ratios",
                            requiredPriceLabel = FormatUtils.formatInr(pricing.priceForPackage(ReportPackageTier.WITH_CMA_EXCEL), false),
                            isUnlocked = state.canExportKind(ExportKind.FINANCIAL_PROJECTIONS_CSV),
                            saveTag = "save_projections_csv_button",
                            shareTag = "share_projections_csv_button",
                            enabled = !state.isExporting,
                            onUnlock = { viewModel.openCheckoutForCurrentReport(ReportPackageTier.WITH_CMA_EXCEL) },
                            onSave = { onRequestSave(ExportKind.FINANCIAL_PROJECTIONS_CSV) },
                            onShare = { onRequestShare(ExportKind.FINANCIAL_PROJECTIONS_CSV) }
                        )
                    }
                }
            }

            // Collapsible Branding, Rates & Account settings (collapsed by default)
            item(key = "collapsible_settings") {
                CollapsibleSectionHeader(
                    icon = Icons.Default.Settings,
                    title = "Branding, Rates & Account",
                    subtitle = "Consultant logo & signature, default interest rates, account",
                    expanded = showSettings,
                    onToggle = { showSettings = !showSettings },
                    tag = "report_toggle_settings"
                )
                AnimatedVisibility(visible = showSettings) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(top = 10.dp)
                    ) {
                        ConsultantBrandingCard(
                            profile = state.consultantProfile,
                            onPickLogo = onPickLogo,
                            onRemoveLogo = { viewModel.removeLogo() },
                            onOpenSignaturePad = { showSignaturePad = true },
                            onClearSignature = { viewModel.clearSignature() },
                            onSaveProfile = { updated -> viewModel.saveConsultantProfile(updated) }
                        )
                        IndustryDefaultRatesCard(
                            state = state,
                            viewModel = viewModel
                        )
                        AccountAdminCard(
                            state = state,
                            onOpenAdmin = onOpenAdmin,
                            onOpenLoyalty = onOpenLoyalty,
                            onSignOut = onSignOut
                        )
                    }
                }
            }

            item(key = "report_bottom_spacer") {
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showSignaturePad) {
        SignaturePadDialog(
            onDismiss = { showSignaturePad = false },
            onSave = { bmp ->
                viewModel.saveSignatureBitmap(bmp)
                showSignaturePad = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StandardReportCard(
    projectionYears: Int,
    enabled: Boolean,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onSaveAs: () -> Unit
) {
    val freeGreen = Color(0xFF15803D)
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("standard_loan_report_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.PictureAsPdf,
                            contentDescription = "Standard Bank Loan Report",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Standard Bank Loan Report",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFFDCFCE7)
                        ) {
                            Text(
                                text = "FREE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = freeGreen,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = "Complete bank loan application PDF without CMA data — ready to download & share.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ReportFeaturePill("Customer & Loan Scheme")
                ReportFeaturePill("Loan Purpose")
                ReportFeaturePill("Industry Review")
                ReportFeaturePill("${projectionYears}-Yr P&L Account")
                ReportFeaturePill("${projectionYears}-Yr Balance Sheet")
                ReportFeaturePill("5-Yr Loan Amortization")
            }

            // Direct Download & Share only (No Preview for Standard Report)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onDownload,
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("save_standard_report_pdf_button")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Download PDF")
                }
                OutlinedButton(
                    onClick = onShare,
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("share_standard_report_pdf_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share PDF")
                }
            }

            TextButton(
                onClick = onSaveAs,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("save_standard_report_pdf_button_save_as")
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save As (Choose Folder / Drive)")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PremiumReportCard(
    report: ProjectReportOutput,
    projectionYears: Int,
    priceLabel: String,
    isUnlocked: Boolean,
    enabled: Boolean,
    onOpenSensitivity: () -> Unit,
    onPreview: () -> Unit,
    onUnlock: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onSaveAs: () -> Unit
) {
    val amberAccent = Color(0xFFB45309)
    val unlockedGreen = Color(0xFF15803D)

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isUnlocked) {
                MaterialTheme.colorScheme.surface
            } else {
                Color(0xFFFFFBEB)
            }
        ),
        border = BorderStroke(
            width = 1.5.dp,
            color = if (isUnlocked) unlockedGreen.copy(alpha = 0.5f) else Color(0xFFD97706)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("premium_cma_report_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isUnlocked) Color(0xFFDCFCE7) else Color(0xFFFEF3C7),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.WorkspacePremium,
                            contentDescription = "Premium Project Report + CMA",
                            tint = if (isUnlocked) unlockedGreen else amberAccent
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Premium Report + CMA",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isUnlocked) Color(0xFFDCFCE7) else Color(0xFFFEF3C7)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Icon(
                                    imageVector = if (isUnlocked) Icons.Default.CheckCircle else Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = if (isUnlocked) unlockedGreen else amberAccent,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = if (isUnlocked) "UNLOCKED" else "PREMIUM • $priceLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isUnlocked) unlockedGreen else Color(0xFF92400E)
                                )
                            }
                        }
                    }
                    Text(
                        text = "Includes the entire Standard Report PLUS complete RBI CMA data, Ratio Analysis, Balance Sheet Analysis & banking stress tests.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ReportFeaturePill("Full Standard Report")
                ReportFeaturePill("CMA Forms I–VII")
                ReportFeaturePill("Ratio Analysis")
                ReportFeaturePill("Balance Sheet Analysis")
                ReportFeaturePill("DSCR & Break-Even")
                ReportFeaturePill("${projectionYears}-Yr Cash Flow & Sensitivity")
            }

            // Interactive 5-Year DSCR Bar Graph highlighting Bank Eligibility Thresholds
            DscrEligibilityBarChartCard(report = report)

            // Direct Jump to Interactive Sales Growth & Interest Rate Sensitivity Module
            OutlinedButton(
                onClick = onOpenSensitivity,
                enabled = enabled,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("open_sensitivity_analysis_button")
            ) {
                Icon(
                    imageVector = Icons.Default.ShowChart,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Sales Growth & Interest Rate Sensitivity Test",
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (isUnlocked) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onPreview,
                        enabled = enabled,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("preview_watermarked_report_pdf_button")
                    ) {
                        Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Preview")
                    }
                    Button(
                        onClick = onDownload,
                        enabled = enabled,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("save_report_pdf_button")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Download")
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onShare,
                        enabled = enabled,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("share_report_pdf_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share PDF")
                    }
                    TextButton(
                        onClick = onSaveAs,
                        enabled = enabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("save_report_pdf_button_save_as")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save As")
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onPreview,
                        enabled = enabled,
                        border = BorderStroke(1.dp, Color(0xFFD97706)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("preview_watermarked_report_pdf_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Visibility,
                            contentDescription = null,
                            tint = amberAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Preview Sample (Watermarked)",
                            color = Color(0xFF92400E)
                        )
                    }
                    Button(
                        onClick = onUnlock,
                        enabled = enabled,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFB45309),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("save_report_pdf_button")
                    ) {
                        Icon(Icons.Default.Payment, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Unlock Premium Report • $priceLabel")
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportFeaturePill(label: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private data class ReportComparisonRow(
    val feature: String,
    val inStandard: Boolean,
    val inPremium: Boolean
)

@Composable
private fun FreeVsPremiumComparisonCard(
    projectionYears: Int,
    premiumPriceLabel: String,
    isPremiumUnlocked: Boolean,
    enabled: Boolean,
    onUnlockPremium: () -> Unit
) {
    val rows = remember(projectionYears) {
        listOf(
            ReportComparisonRow("Scheme-specific PDF cover (Mudra / PMEGP / MSME)", inStandard = true, inPremium = true),
            ReportComparisonRow("Customer profile, loan purpose & scheme details", inStandard = true, inPremium = true),
            ReportComparisonRow("2-page industry review & project background", inStandard = true, inPremium = true),
            ReportComparisonRow("Project cost, $projectionYears-Yr P&L & Balance Sheet", inStandard = true, inPremium = true),
            ReportComparisonRow("5-Yr Loan Amortization (Principal & Interest split)", inStandard = true, inPremium = true),
            ReportComparisonRow("Full RBI CMA Data (Forms I–VII)", inStandard = false, inPremium = true),
            ReportComparisonRow("Ratio & Balance Sheet Analysis", inStandard = false, inPremium = true),
            ReportComparisonRow("Break-Even, CF-DSCR & Stress Tests", inStandard = false, inPremium = true),
            ReportComparisonRow("Watermarked preview before download", inStandard = false, inPremium = true)
        )
    }
    val checkGreen = Color(0xFF15803D)
    val premiumAmber = Color(0xFFB45309)

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("free_vs_premium_comparison_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Free vs. Premium ($premiumPriceLabel)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Compare what each bank loan PDF includes",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Table Header
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Included Section",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Free",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = checkGreen,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(54.dp)
                    )
                    Text(
                        text = "Premium",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = premiumAmber,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(64.dp)
                    )
                }
            }

            Column {
                rows.forEachIndexed { idx, row ->
                    val bgColor = if (idx % 2 == 1) {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                    } else {
                        Color.Transparent
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bgColor, RoundedCornerShape(6.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = row.feature,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.width(54.dp)
                        ) {
                            if (row.inStandard) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Included in Free Standard Report",
                                    tint = checkGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Remove,
                                    contentDescription = "Not included in Free Standard Report",
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.width(64.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Included in Premium Report",
                                tint = if (row.inStandard) checkGreen else premiumAmber,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            if (!isPremiumUnlocked) {
                OutlinedButton(
                    onClick = onUnlockPremium,
                    enabled = enabled,
                    border = BorderStroke(1.2.dp, premiumAmber),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("comparison_unlock_premium_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.WorkspacePremium,
                        contentDescription = null,
                        tint = premiumAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Upgrade to Premium • $premiumPriceLabel (One-Time)",
                        color = Color(0xFF92400E),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun CollapsibleSectionHeader(
    icon: ImageVector,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    tag: String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onToggle)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LastGeneratedPdfCard(
    generatedPdf: GeneratedPdfDocument,
    onOpenPdf: () -> Unit,
    onSharePdf: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("last_generated_pdf_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PictureAsPdf,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = generatedPdf.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${generatedPdf.pageCount} pages • ${generatedPdf.formattedSize} • ${generatedPdf.savedLocationLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onOpenPdf,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("open_last_pdf_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open PDF")
                }
                Button(
                    onClick = onSharePdf,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("share_last_pdf_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share PDF")
                }
            }
        }
    }
}

@Composable
private fun SpreadsheetExportCard(
    icon: ImageVector,
    accentColor: Color,
    title: String,
    subtitle: String,
    requiredPriceLabel: String,
    isUnlocked: Boolean,
    saveTag: String,
    shareTag: String,
    enabled: Boolean,
    onUnlock: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accentColor.copy(alpha = 0.12f),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = title, tint = accentColor)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isUnlocked) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onSave,
                        enabled = enabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag(saveTag)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Download")
                    }
                    OutlinedButton(
                        onClick = onShare,
                        enabled = enabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag(shareTag)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share")
                    }
                }
            } else {
                Button(
                    onClick = onUnlock,
                    enabled = enabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag(saveTag)
                ) {
                    Icon(Icons.Default.Payment, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Unlock Premium + Excel • $requiredPriceLabel")
                }
            }
        }
    }
}
