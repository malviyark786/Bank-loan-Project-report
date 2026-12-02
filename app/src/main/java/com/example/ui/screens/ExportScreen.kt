package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.billing.ReportPackageTier
import com.example.data.IndustryTemplateLibrary
import com.example.engine.FormatUtils
import com.example.ui.components.NumericInputField
import com.example.ui.components.PayAndDownloadBanner
import com.example.ui.components.PendingPaymentRecoveryBanner
import com.example.ui.components.SignaturePadDialog
import com.example.ui.theme.LedgerNumberStyle
import com.example.viewmodel.AppTab
import com.example.viewmodel.ExportKind
import com.example.viewmodel.LoanReportUiState
import com.example.viewmodel.LoanReportViewModel
import java.io.File

@Composable
fun ExportScreen(
    state: LoanReportUiState,
    viewModel: LoanReportViewModel,
    onRequestSave: (ExportKind) -> Unit,
    onRequestShare: (ExportKind) -> Unit,
    onPickLogo: () -> Unit,
    onOpenAdmin: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val profile = state.consultantProfile
    var consultantName by remember(profile.consultantName) { mutableStateOf(profile.consultantName) }
    var firmName by remember(profile.firmName) { mutableStateOf(profile.firmName) }
    var qualification by remember(profile.qualification) { mutableStateOf(profile.qualification) }
    var phone by remember(profile.phone) { mutableStateOf(profile.phone) }
    var email by remember(profile.email) { mutableStateOf(profile.email) }
    var address by remember(profile.officeAddress) { mutableStateOf(profile.officeAddress) }

    var showSignaturePad by remember { mutableStateOf(false) }
    var showRateConfig by remember { mutableStateOf(false) }

    val pricing = state.pricingConfig
    val reportPdfUnlocked = state.canExportKind(ExportKind.PROJECT_REPORT_PDF)
    val cmaPdfUnlocked = state.canExportKind(ExportKind.CMA_PDF)
    val excelUnlocked = state.canExportKind(ExportKind.EXCEL_WORKBOOK)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Pay & Download Final Reports",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Pay separately for each final report (no subscriptions). Once paid, re-download or revise this same report anytime at no extra cost.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (state.pendingOrders.isNotEmpty()) {
            PendingPaymentRecoveryBanner(
                pendingOrders = state.pendingOrders,
                isRecovering = state.isRecoveringPayment,
                onRecoverClick = { viewModel.recoverPendingOrder(it) }
            )
        }

        PayAndDownloadBanner(
            activeReport = state.activeSavedReport,
            pricing = pricing,
            onPayClick = { viewModel.openCheckoutForCurrentReport(ReportPackageTier.WITH_CMA_EXCEL) },
            onDownloadClick = {
                if (reportPdfUnlocked) onRequestSave(ExportKind.PROJECT_REPORT_PDF)
            }
        )

        if (state.isMateriallyChangedFromPaid) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "New Business or Material Loan Change Detected",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = "Because the business name/industry changed or loan amount moved by >25%, save this as a new report before purchasing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Button(
                        onClick = { viewModel.cloneCurrentInputsAsNewReport() },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Save as New Report")
                    }
                }
            }
        }

        if (state.isExporting) {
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
                    Text("Generating banking document...", style = MaterialTheme.typography.titleSmall)
                }
            }
        }

        // Export Action Cards (strictly gated by verified payment tier)
        ExportFormatCard(
            icon = Icons.Default.PictureAsPdf,
            accentColor = MaterialTheme.colorScheme.primary,
            title = "Full Project Report PDF",
            subtitle = "All 22 sections, edited narratives, financial statements, CMA summary, checklist & signature",
            requiredPriceLabel = FormatUtils.formatInr(pricing.basicReportPriceInr),
            requiredTierLabel = "Basic Report",
            isUnlocked = reportPdfUnlocked,
            saveTag = "save_report_pdf_button",
            shareTag = "share_report_pdf_button",
            enabled = !state.isExporting,
            onUnlock = { viewModel.openCheckoutForCurrentReport(ReportPackageTier.BASIC) },
            onSave = { onRequestSave(ExportKind.PROJECT_REPORT_PDF) },
            onShare = { onRequestShare(ExportKind.PROJECT_REPORT_PDF) }
        )

        ExportFormatCard(
            icon = Icons.Default.PictureAsPdf,
            accentColor = MaterialTheme.colorScheme.secondary,
            title = "CMA Analysis PDF",
            subtitle = "Dedicated bank CMA package: CMA 1–6, MPBF (${state.input.mpbfMethod.displayName}), Drawing Power & Ratios",
            requiredPriceLabel = FormatUtils.formatInr(pricing.reportWithCmaPriceInr),
            requiredTierLabel = "Report + CMA",
            isUnlocked = cmaPdfUnlocked,
            saveTag = "save_cma_pdf_button",
            shareTag = "share_cma_pdf_button",
            enabled = !state.isExporting,
            onUnlock = { viewModel.openCheckoutForCurrentReport(ReportPackageTier.WITH_CMA) },
            onSave = { onRequestSave(ExportKind.CMA_PDF) },
            onShare = { onRequestShare(ExportKind.CMA_PDF) }
        )

        ExportFormatCard(
            icon = Icons.Default.TableChart,
            accentColor = MaterialTheme.colorScheme.tertiary,
            title = "Excel Financial Workbook (.xlsx)",
            subtitle = "14 separate formatted tabs: Inputs, Cost, Finance, P&L, BS, Cash Flow, Loan, CMA 1–6 & Ratios",
            requiredPriceLabel = FormatUtils.formatInr(pricing.reportWithCmaExcelPriceInr),
            requiredTierLabel = "Report + CMA + Excel",
            isUnlocked = excelUnlocked,
            saveTag = "save_excel_button",
            shareTag = "share_excel_button",
            enabled = !state.isExporting,
            onUnlock = { viewModel.openCheckoutForCurrentReport(ReportPackageTier.WITH_CMA_EXCEL) },
            onSave = { onRequestSave(ExportKind.EXCEL_WORKBOOK) },
            onShare = { onRequestShare(ExportKind.EXCEL_WORKBOOK) }
        )

        // Account & Admin Panel Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.currentUserName.ifBlank { "Signed-In Consultant" },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = state.currentUserEmail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier.testTag("sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sign Out")
                    }
                }

                if (state.isAdmin) {
                    Button(
                        onClick = onOpenAdmin,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_admin_panel_button")
                    ) {
                        Icon(Icons.Default.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open Admin Panel (Pricing, Gateway, Refunds & Sales)")
                    }
                }
            }
        }

        // Consultant Branding Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Badge, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(
                            text = "Consultant Profile, Logo & Signature",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Displayed on PDF Cover Page & Certification Footer",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Logo & Signature visual preview row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Firm Logo", style = MaterialTheme.typography.labelMedium)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(84.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                                .clickable { onPickLogo() }
                                .testTag("pick_logo_box"),
                            contentAlignment = Alignment.Center
                        ) {
                            val logoFile = profile.logoFilePath.takeIf { it.isNotBlank() }?.let { File(it) }
                            if (logoFile != null && logoFile.exists()) {
                                AsyncImage(
                                    model = logoFile,
                                    contentDescription = "Consultant Firm Logo",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(6.dp)
                                )
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.Image, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Tap to Pick Logo", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        if (profile.logoFilePath.isNotBlank()) {
                            TextButton(onClick = { viewModel.removeLogo() }) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Remove Logo", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Signature", style = MaterialTheme.typography.labelMedium)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(84.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                                .clickable { showSignaturePad = true }
                                .testTag("draw_signature_box"),
                            contentAlignment = Alignment.Center
                        ) {
                            val sigFile = profile.signatureFilePath.takeIf { it.isNotBlank() }?.let { File(it) }
                            if (sigFile != null && sigFile.exists()) {
                                AsyncImage(
                                    model = sigFile,
                                    contentDescription = "Consultant Signature",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(6.dp)
                                )
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.Draw, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Tap to Sign", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                        if (profile.signatureFilePath.isNotBlank()) {
                            TextButton(onClick = { viewModel.clearSignature() }) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Clear Sign", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = consultantName,
                    onValueChange = { consultantName = it },
                    label = { Text("Consultant Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("consultant_name_input")
                )
                OutlinedTextField(
                    value = firmName,
                    onValueChange = { firmName = it },
                    label = { Text("Consultancy / CA Firm Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("consultant_firm_input")
                )
                OutlinedTextField(
                    value = qualification,
                    onValueChange = { qualification = it },
                    label = { Text("Designation / Qualification") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("Phone") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Office Address") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        viewModel.saveConsultantProfile(
                            profile.copy(
                                consultantName = consultantName.trim(),
                                firmName = firmName.trim(),
                                qualification = qualification.trim(),
                                phone = phone.trim(),
                                email = email.trim(),
                                officeAddress = address.trim()
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_consultant_profile_button")
                ) {
                    Text("Save Consultant Branding")
                }
            }
        }

        // Configurable Industry Default Interest Rates Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showRateConfig = !showRateConfig }
                        .padding(16.dp)
                        .testTag("configure_industry_rates_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Percent, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Column {
                            Text("Configure Default Industry Interest Rates", style = MaterialTheme.typography.titleMedium)
                            Text("Customize indicative TL & OD/CC rates across all 17 templates", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Icon(
                        imageVector = if (showRateConfig) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null
                    )
                }

                AnimatedVisibility(visible = showRateConfig) {
                    Column(
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Indicative modeling rates (editable)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = { viewModel.resetAllIndustryDefaultRates() }) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reset All")
                            }
                        }

                        IndustryTemplateLibrary.templates.forEach { tpl ->
                            val current = state.customIndustryRates[tpl.id]
                                ?: (tpl.defaultInterestRate to tpl.defaultOdInterestRate)
                            IndustryRateEditorRow(
                                name = tpl.name,
                                tlRate = current.first,
                                odRate = current.second,
                                onSave = { tl, od -> viewModel.saveIndustryDefaultRates(tpl.id, tl, od) }
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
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

@Composable
private fun ExportFormatCard(
    icon: ImageVector,
    accentColor: Color,
    title: String,
    subtitle: String,
    requiredPriceLabel: String,
    requiredTierLabel: String,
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
        border = BorderStroke(
            width = 1.dp,
            color = if (isUnlocked) Color(0xFF1E7E34).copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
        ),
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        if (isUnlocked) {
                            Icon(Icons.Default.CheckCircle, contentDescription = "Unlocked", tint = Color(0xFF1E7E34), modifier = Modifier.size(16.dp))
                        } else {
                            Icon(Icons.Default.Lock, contentDescription = "Locked", tint = Color(0xFFB45309), modifier = Modifier.size(15.dp))
                        }
                    }
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (isUnlocked) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onSave,
                        enabled = enabled,
                        modifier = Modifier
                            .weight(1f)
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
                        .testTag(saveTag)
                ) {
                    Icon(Icons.Default.Payment, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pay & Download Report • $requiredPriceLabel ($requiredTierLabel)")
                }
            }
        }
    }
}

@Composable
private fun IndustryRateEditorRow(
    name: String,
    tlRate: Double,
    odRate: Double,
    onSave: (Double, Double) -> Unit
) {
    var tlText by remember(tlRate) { mutableStateOf(FormatUtils.formatDecimal(tlRate)) }
    var odText by remember(odRate) { mutableStateOf(FormatUtils.formatDecimal(odRate)) }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                TextButton(
                    onClick = {
                        val tl = tlText.toDoubleOrNull() ?: tlRate
                        val od = odText.toDoubleOrNull() ?: odRate
                        onSave(tl, od)
                    }
                ) {
                    Text("Apply", style = LedgerNumberStyle)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumericInputField(
                    label = "TL %",
                    valueText = tlText,
                    onValueChange = { tlText = it },
                    testTagName = "rate_tl_$name",
                    modifier = Modifier.weight(1f)
                )
                NumericInputField(
                    label = "OD/CC %",
                    valueText = odText,
                    onValueChange = { odText = it },
                    testTagName = "rate_od_$name",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
