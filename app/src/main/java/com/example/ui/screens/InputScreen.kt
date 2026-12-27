package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Factory
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.IndustryTemplateLibrary
import com.example.engine.FinancialDefaultSetup
import com.example.engine.FormatUtils
import com.example.model.LoanType
import com.example.model.MachineryQuotation
import com.example.ui.components.AdvancedSettingsContent
import com.example.ui.components.ApplicantDetailsEditorDialog
import com.example.ui.components.BankabilityAutoTuneBanner
import com.example.ui.components.CoverAndApplicantLauncherCard
import com.example.ui.components.CoverPageEditorDialog
import com.example.ui.components.EmiCalculatorDialog
import com.example.ui.components.FixedAssetScheduleCard
import com.example.ui.components.HistoricalActualsCard
import com.example.ui.components.PdfSectionToggleCard
import com.example.ui.components.ProductPricingScheduleCard
import com.example.ui.components.SubsidyPresetCard
import com.example.ui.components.EmiQuickLauncherCard
import com.example.ui.components.KpiMetricTile
import com.example.ui.components.MachineryCostAndQuotationsCard
import com.example.ui.components.NumericInputField
import com.example.ui.components.ProjectDetailsEditorDialog
import com.example.ui.components.ProjectDetailsLauncherRow
import com.example.ui.components.ValidationAuditBanner
import com.example.ui.theme.LedgerNumberStyle
import com.example.viewmodel.LoanReportUiState
import com.example.viewmodel.LoanReportViewModel
import kotlin.math.abs
import kotlin.math.roundToInt

private val ProjectCostQuickPresets = listOf(
    5_00_000.0 to "₹5 L",
    10_00_000.0 to "₹10 L",
    12_50_000.0 to "₹12.5 L",
    15_00_000.0 to "₹15 L",
    25_00_000.0 to "₹25 L"
)

private val LoanAmountQuickPresets = listOf(
    2_00_000.0 to "₹2 L",
    5_00_000.0 to "₹5 L",
    10_00_000.0 to "₹10 L",
    15_00_000.0 to "₹15 L",
    20_00_000.0 to "₹20 L"
)

private val MarginQuickOptions = listOf(10.0, 15.0, 20.0, 25.0, 30.0)

private val LoanTenureQuickOptions = listOf(2, 3, 4, 5, 6, 7, 8, 9, 10)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InputScreen(
    state: LoanReportUiState,
    viewModel: LoanReportViewModel,
    onOpenReport: () -> Unit,
    onOpenCma: () -> Unit,
    onBackToHome: () -> Unit = {},
    onUploadQuotation: () -> Unit = {},
    onViewQuotation: (MachineryQuotation) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val input = state.input
    val report = state.report
    val template = report.template
    val focusManager = LocalFocusManager.current

    var industryMenuExpanded by remember { mutableStateOf(false) }
    var showCoverPageEditor by remember { mutableStateOf(false) }
    var showApplicantEditor by remember { mutableStateOf(false) }
    var showProjectDetailsEditor by remember { mutableStateOf(false) }
    var showEmiCalculator by remember { mutableStateOf(false) }
    var showAdvancedSettings by remember { mutableStateOf(false) }

    // Keep text fields responsive without cursor jumps and refresh when switching reports or loading default setups
    var projectCostText by remember(state.activeReportId, state.defaultSetupVersion) {
        mutableStateOf(report.projectCost.totalProjectCost.toLong().toString())
    }
    var loanAmountText by remember(state.activeReportId, state.defaultSetupVersion) {
        mutableStateOf(input.loanAmountRequired.toLong().toString())
    }
    var compositeTlText by remember(state.activeReportId, state.defaultSetupVersion) {
        mutableStateOf(report.meansOfFinance.proposedTermLoan.toLong().toString())
    }
    var compositeOdText by remember(state.activeReportId, state.defaultSetupVersion) {
        mutableStateOf(report.meansOfFinance.proposedOdCcLimit.toLong().toString())
    }
    var projectedRevenueText by remember(state.activeReportId, state.defaultSetupVersion, input.industryId) {
        mutableStateOf(input.estimatedYear1SalesOverride?.toLong()?.toString() ?: "")
    }
    var tlRateText by remember(state.activeReportId, state.defaultSetupVersion) {
        mutableStateOf(FormatUtils.formatDecimal(report.effectiveTermLoanRate))
    }
    var odRateText by remember(state.activeReportId, state.defaultSetupVersion) {
        mutableStateOf(FormatUtils.formatDecimal(report.effectiveOdRate))
    }

    var isProjectCostFocused by remember { mutableStateOf(false) }
    var isLoanAmountFocused by remember { mutableStateOf(false) }
    var isCompositeTlFocused by remember { mutableStateOf(false) }
    var isCompositeOdFocused by remember { mutableStateOf(false) }
    var isProjectedRevenueFocused by remember { mutableStateOf(false) }

    LaunchedEffect(state.activeReportId, state.defaultSetupVersion) {
        projectCostText = (input.customProjectCostOverride ?: report.projectCost.totalProjectCost).toLong().toString()
        loanAmountText = input.loanAmountRequired.toLong().toString()
        compositeTlText = report.meansOfFinance.proposedTermLoan.toLong().toString()
        compositeOdText = report.meansOfFinance.proposedOdCcLimit.toLong().toString()
        projectedRevenueText = input.estimatedYear1SalesOverride?.toLong()?.toString() ?: ""
    }
    LaunchedEffect(isProjectCostFocused, report.projectCost.totalProjectCost, input.loanType, input.customProjectCostOverride) {
        if (isProjectCostFocused || report.input != input) return@LaunchedEffect
        val targetProjectCost = input.customProjectCostOverride ?: report.projectCost.totalProjectCost
        val parsed = projectCostText.toDoubleOrNull()
        if (parsed == null || abs(parsed - targetProjectCost) > 1.0) {
            projectCostText = targetProjectCost.toLong().toString()
        }
    }
    LaunchedEffect(isLoanAmountFocused, input.loanAmountRequired) {
        if (isLoanAmountFocused) return@LaunchedEffect
        val parsed = loanAmountText.toDoubleOrNull()
        if (parsed == null || abs(parsed - input.loanAmountRequired) > 0.5) {
            loanAmountText = input.loanAmountRequired.toLong().toString()
        }
    }
    LaunchedEffect(
        isCompositeTlFocused,
        input.loanType,
        input.loanAmountRequired,
        input.termLoanSplitPct,
        input.customTermLoanAmount,
        report.meansOfFinance.proposedTermLoan
    ) {
        if (isCompositeTlFocused || input.loanType != LoanType.BOTH) return@LaunchedEffect
        val targetTl = if (report.input == input) {
            report.meansOfFinance.proposedTermLoan
        } else {
            input.customTermLoanAmount ?: kotlin.math.round(input.loanAmountRequired * (input.termLoanSplitPct.coerceIn(1.0, 99.0) / 100.0))
        }
        val parsed = compositeTlText.toDoubleOrNull()
        if (parsed == null || abs(parsed - targetTl) > 0.5) {
            compositeTlText = targetTl.toLong().toString()
        }
    }
    LaunchedEffect(
        isCompositeOdFocused,
        input.loanType,
        input.loanAmountRequired,
        input.termLoanSplitPct,
        input.customTermLoanAmount,
        report.meansOfFinance.proposedOdCcLimit
    ) {
        if (isCompositeOdFocused || input.loanType != LoanType.BOTH) return@LaunchedEffect
        val targetOd = if (report.input == input) {
            report.meansOfFinance.proposedOdCcLimit
        } else {
            val tl = input.customTermLoanAmount ?: kotlin.math.round(input.loanAmountRequired * (input.termLoanSplitPct.coerceIn(1.0, 99.0) / 100.0))
            (input.loanAmountRequired - tl).coerceAtLeast(0.0)
        }
        val parsed = compositeOdText.toDoubleOrNull()
        if (parsed == null || abs(parsed - targetOd) > 0.5) {
            compositeOdText = targetOd.toLong().toString()
        }
    }
    LaunchedEffect(isProjectedRevenueFocused, input.estimatedYear1SalesOverride) {
        if (isProjectedRevenueFocused) return@LaunchedEffect
        val overrideVal = input.estimatedYear1SalesOverride
        val parsed = projectedRevenueText.toDoubleOrNull()
        if (overrideVal == null && parsed != null && parsed >= 50_000.0) {
            projectedRevenueText = ""
        } else if (overrideVal != null && (parsed == null || abs(parsed - overrideVal) > 0.5)) {
            projectedRevenueText = overrideVal.toLong().toString()
        }
    }
    LaunchedEffect(state.activeReportId, state.defaultSetupVersion, input.industryId, input.useDefaultInterestRate, state.customIndustryRates) {
        if (input.useDefaultInterestRate) {
            tlRateText = FormatUtils.formatDecimal(report.effectiveTermLoanRate)
            odRateText = FormatUtils.formatDecimal(report.effectiveOdRate)
        }
    }

    val defaultPresets = remember(state.customIndustryRates) {
        FinancialDefaultSetup.quickPresets(state.customIndustryRates)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top-level Customized Report Tab Header with quick CMA jump
        item(key = "customize_top_bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.customize_screen_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(R.string.customize_screen_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onOpenCma,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("customize_top_cma_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Assessment,
                        contentDescription = stringResource(R.string.home_open_cma_cta),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.home_hero_cma_pill))
                }
            }
        }

        // Editorial Banking Hero Banner
        item(key = "hero_banner") {
            HeroHeaderBanner(
                businessName = input.applicantBusinessName.ifBlank { "New Bank Loan Project" },
                industryName = template.name,
                loanDisplay = FormatUtils.formatInrCompact(input.loanAmountRequired),
                loanTypeLabel = "${input.loanType.shortLabel} • ${input.loanTenureYears}Y"
            )
        }

        // Term Loan Machinery Cost & Quotations (also accessible inside Detailed Customize)
        if (input.loanType != LoanType.OD_CC) {
            item(key = "input_machinery_quotations") {
                MachineryCostAndQuotationsCard(
                    loanType = input.loanType,
                    machineryCostOverride = input.machineryCostOverride,
                    derivedLoanAmount = input.loanAmountRequired,
                    promoterContributionPct = input.promoterContributionPct,
                    quotations = input.machineryQuotations,
                    syncKey = "${state.activeReportId}_${state.defaultSetupVersion}",
                    onMachineryCostChange = { cost -> viewModel.updateMachineryCostAndSyncLoan(cost) },
                    onUploadQuotationClick = onUploadQuotation,
                    onViewQuotation = onViewQuotation,
                    onUpdateQuotationDetails = { id, vendor, amt ->
                        viewModel.updateMachineryQuotationDetails(
                            quotationId = id,
                            vendorName = vendor,
                            quotedAmount = amt,
                            syncMachineryCostAndLoan = true
                        )
                    },
                    onRemoveQuotation = { id -> viewModel.removeMachineryQuotation(id) }
                )
            }
        }

        // Core Single-Page Form Card
        item(key = "core_form_card") {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountBalance,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = "Project Details & Financial Inputs",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Enter business name, loan amount & projected revenue — CMA & PDF auto-build",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Quick Default Setups (1-Tap bank-ready MSME scenarios)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Quick Default Setups",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            defaultPresets.forEach { preset ->
                                val isActivePreset = input.industryId == preset.input.industryId &&
                                    input.loanType == preset.input.loanType &&
                                    input.loanAmountRequired == preset.input.loanAmountRequired &&
                                    input.applicantBusinessName == preset.input.applicantBusinessName
                                FilterChip(
                                    selected = isActivePreset,
                                    onClick = { viewModel.applyDefaultSetupPreset(preset) },
                                    label = {
                                        Text(
                                            text = "${preset.title} • ${preset.loanBadge}",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    ),
                                    modifier = Modifier.testTag("default_preset_${preset.id}")
                                )
                            }
                        }
                    }

                    // 1. Applicant / Business Name
                    OutlinedTextField(
                        value = input.applicantBusinessName,
                        onValueChange = { name -> viewModel.updateInput { it.copy(applicantBusinessName = name) } },
                        label = { Text("1. Applicant / Business Name *") },
                        placeholder = { Text("e.g., Shree Ganesh Food Industries") },
                        leadingIcon = { Icon(Icons.Default.Business, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("applicant_name_input")
                    )

                    // Beautified Cover Page & Applicant KYC Launcher Card
                    CoverAndApplicantLauncherCard(
                        input = input,
                        onEditCoverPage = { showCoverPageEditor = true },
                        onEditApplicantDetails = { showApplicantEditor = true }
                    )

                    ProjectDetailsLauncherRow(
                        hasCustomEntries = input.projectDetails.hasCustomEntries,
                        onEditClick = { showProjectDetailsEditor = true }
                    )

                    // 2. Industry / Business Type Dropdown TextField (Pre-populated with all 17 industries)
                    ExposedDropdownMenuBox(
                        expanded = industryMenuExpanded,
                        onExpandedChange = { industryMenuExpanded = it },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = template.name,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("2. Industry / Business Type *") },
                            supportingText = {
                                Text(
                                    text = "${template.category} • Default ${FormatUtils.formatPercent(report.effectiveTermLoanRate, 2)} • ${template.defaultTenureYears} Yr Tenure",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Factory,
                                    contentDescription = "Industry",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = industryMenuExpanded)
                            },
                            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                            singleLine = true,
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                                .testTag("industry_selector_button")
                        )

                        ExposedDropdownMenu(
                            expanded = industryMenuExpanded,
                            onDismissRequest = { industryMenuExpanded = false },
                            modifier = Modifier.heightIn(max = 360.dp)
                        ) {
                            IndustryTemplateLibrary.templates.forEach { tpl ->
                                val rates = state.customIndustryRates[tpl.id]
                                    ?: (tpl.defaultInterestRate to tpl.defaultOdInterestRate)
                                val isSelected = tpl.id == input.industryId
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = tpl.name,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = tpl.category,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                text = FormatUtils.formatPercent(rates.first, 2),
                                                style = LedgerNumberStyle,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                    },
                                    trailingIcon = if (isSelected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = "Selected",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    } else null,
                                    onClick = {
                                        viewModel.selectIndustry(tpl.id)
                                        industryMenuExpanded = false
                                    },
                                    modifier = Modifier.testTag("industry_item_${tpl.id}")
                                )
                            }
                        }
                    }

                    // 3. Project Cost (for Term Loan) & Loan / Working Capital Limit Required
                    val parsedLoan = loanAmountText.toDoubleOrNull()
                    val loanInputInvalid = loanAmountText.isNotBlank() && (parsedLoan == null || parsedLoan < 10_000.0)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (input.loanType != LoanType.OD_CC) {
                            NumericInputField(
                                label = "3A. Total Project Cost — Incl. Margin (₹)",
                                valueText = projectCostText,
                                onValueChange = { txt ->
                                    projectCostText = txt
                                    txt.toDoubleOrNull()?.let { cost ->
                                        if (cost >= 10_000.0) {
                                            viewModel.updateProjectCostAndSyncLoan(cost)
                                        }
                                    }
                                },
                                prefix = "₹ ",
                                trailingIcon = if (projectCostText.isNotEmpty() && isProjectCostFocused) {
                                    {
                                        IconButton(onClick = { projectCostText = "" }) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Clear project cost",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                } else null,
                                supportingText = "Includes ${FormatUtils.formatPercent(input.promoterContributionPct, 0)} Promoter Margin (${FormatUtils.formatInr(report.meansOfFinance.promoterContribution)}) • Loan = Project Cost − Margin",
                                testTagName = "project_cost_input",
                                modifier = Modifier.onFocusChanged { isProjectCostFocused = it.isFocused }
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ProjectCostQuickPresets.forEach { (amt, label) ->
                                    val selected = abs(report.projectCost.totalProjectCost - amt) < 5.0
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            focusManager.clearFocus()
                                            projectCostText = amt.toLong().toString()
                                            viewModel.updateProjectCostAndSyncLoan(amt)
                                        },
                                        label = { Text(label, style = LedgerNumberStyle) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.secondary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onSecondary
                                        ),
                                        modifier = Modifier.testTag("preset_project_cost_${amt.toLong()}")
                                    )
                                }
                            }
                        }

                        // Promoter Margin quick chips
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (input.loanType == LoanType.OD_CC) "WC Margin (Auto):" else "Margin:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            MarginQuickOptions.forEach { pct ->
                                val selected = abs(input.promoterContributionPct - pct) < 0.1
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        focusManager.clearFocus()
                                        viewModel.updatePromoterMarginPct(pct)
                                    },
                                    label = { Text("${pct.toInt()}%", style = LedgerNumberStyle) },
                                    modifier = Modifier.testTag("input_margin_preset_${pct.toInt()}")
                                )
                            }
                        }

                        NumericInputField(
                            label = when (input.loanType) {
                                LoanType.OD_CC -> "3. Working Capital Limit Required (₹) *"
                                LoanType.TERM_LOAN -> "3B. Term Loan Amount — Project Cost Minus Margin (₹) *"
                                LoanType.BOTH -> "3B. Total Composite Bank Loan & Limit (₹) *"
                            },
                            valueText = loanAmountText,
                            onValueChange = { txt ->
                                loanAmountText = txt
                                txt.toDoubleOrNull()?.let { amt ->
                                    if (amt >= 10_000.0) {
                                        viewModel.updateLoanAmountDirectly(amt)
                                    }
                                }
                            },
                            prefix = "₹ ",
                            isError = loanInputInvalid,
                            trailingIcon = if (loanAmountText.isNotEmpty() && isLoanAmountFocused) {
                                {
                                    IconButton(onClick = { loanAmountText = "" }) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Clear loan amount",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            } else null,
                            supportingText = when {
                                loanInputInvalid -> "Enter at least ₹10,000 for valid bank loan modeling"
                                input.loanType == LoanType.OD_CC -> "Maximum Bank Finance = ${FormatUtils.formatInr(report.meansOfFinance.proposedOdCcLimit)} (full limit) • Auto WC Margin ${FormatUtils.formatInr(report.projectCost.workingCapitalMargin)} added on top (Total WC: ${FormatUtils.formatInr(report.projectCost.estimatedTotalWorkingCapital)})"
                                else -> "Project Cost ${FormatUtils.formatInr(report.projectCost.totalProjectCost)} − Margin ${FormatUtils.formatInr(report.meansOfFinance.promoterContribution)} = Loan ${FormatUtils.formatInr(report.meansOfFinance.totalBankExposure)}"
                            },
                            testTagName = "loan_amount_input",
                            modifier = Modifier.onFocusChanged { isLoanAmountFocused = it.isFocused }
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LoanAmountQuickPresets.forEach { (amt, label) ->
                                val selected = abs(input.loanAmountRequired - amt) < 1.0
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        focusManager.clearFocus()
                                        loanAmountText = amt.toLong().toString()
                                        viewModel.updateLoanAmountDirectly(amt)
                                    },
                                    label = { Text(label, style = LedgerNumberStyle) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier.testTag("preset_loan_${amt.toLong()}")
                                )
                            }
                        }
                    }

                    // 4. Projected Annual Revenue (Year 1 Turnover)
                    val parsedRev = projectedRevenueText.toDoubleOrNull()
                    val revenueInputTooLow = projectedRevenueText.isNotBlank() && (parsedRev == null || parsedRev < 50_000.0)
                    val currentYr1Sales = report.pnlYears.first().grossSales
                    NumericInputField(
                        label = "4. Projected Annual Revenue — Year 1 (₹)",
                        valueText = projectedRevenueText,
                        onValueChange = { txt ->
                            projectedRevenueText = txt
                            if (txt.isBlank()) {
                                viewModel.updateInput { it.copy(estimatedYear1SalesOverride = null) }
                            } else {
                                txt.toDoubleOrNull()?.let { rev ->
                                    if (rev >= 50_000.0) {
                                        viewModel.updateInput { it.copy(estimatedYear1SalesOverride = rev) }
                                    }
                                }
                            }
                        },
                        prefix = "₹ ",
                        placeholder = currentYr1Sales.toLong().toString(),
                        isError = revenueInputTooLow,
                        trailingIcon = if (input.estimatedYear1SalesOverride != null || projectedRevenueText.isNotBlank()) {
                            {
                                TextButton(
                                    onClick = {
                                        projectedRevenueText = ""
                                        viewModel.updateInput { it.copy(estimatedYear1SalesOverride = null) }
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    modifier = Modifier.testTag("reset_projected_revenue_auto")
                                ) {
                                    Text("Auto", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        } else null,
                        supportingText = when {
                            revenueInputTooLow -> "Enter at least ₹50,000 or leave blank to use industry auto-estimate"
                            input.estimatedYear1SalesOverride != null -> "Custom Year 1 revenue: ${FormatUtils.formatInr(currentYr1Sales)} (scales across Years 1–${report.projectionYears})"
                            else -> "Auto-estimated from ${template.name} norms: ${FormatUtils.formatInr(currentYr1Sales)} (tap to customize)"
                        },
                        testTagName = "projected_revenue_input",
                        modifier = Modifier.onFocusChanged { isProjectedRevenueFocused = it.isFocused }
                    )

                    // 5. Loan Type RadioButtons (Term Loan, OD/CC, Both)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.selectableGroup()
                    ) {
                        Text(
                            text = "5. Loan Type *",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        LoanType.entries.forEach { lt ->
                            val selected = input.loanType == lt
                            val helperText = when (lt) {
                                LoanType.TERM_LOAN -> "Fixed assets & machinery • Full repayment schedule with moratorium"
                                LoanType.OD_CC -> "Working capital facility • MPBF assessment & utilization-based interest"
                                LoanType.BOTH -> "Combined Term Loan & OD/CC • Separate schedules merged in CMA & P&L"
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                },
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .selectable(
                                        selected = selected,
                                        onClick = { viewModel.updateLoanType(lt) },
                                        role = Role.RadioButton
                                    )
                                    .testTag("loan_type_${lt.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    RadioButton(selected = selected, onClick = null)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = lt.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = helperText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(visible = input.loanType == LoanType.BOTH) {
                            val parsedTl = compositeTlText.toDoubleOrNull()
                            val tlInvalid = compositeTlText.isNotBlank() && (parsedTl == null || parsedTl < 1_000.0)
                            val parsedOd = compositeOdText.toDoubleOrNull()
                            val odInvalid = compositeOdText.isNotBlank() && (parsedOd == null || parsedOd < 1_000.0)
                            val tlPctDisplay = input.termLoanSplitPct.roundToInt()
                            val odPctDisplay = (100 - tlPctDisplay).coerceIn(1, 99)

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Term Loan (${tlPctDisplay}%): ${FormatUtils.formatInr(report.meansOfFinance.proposedTermLoan)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                        Text(
                                            text = "OD/CC (${odPctDisplay}%): ${FormatUtils.formatInr(report.meansOfFinance.proposedOdCcLimit)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }

                                    NumericInputField(
                                        label = "Term Loan (TL) Amount (₹)",
                                        valueText = compositeTlText,
                                        onValueChange = { txt ->
                                            compositeTlText = txt
                                            txt.toDoubleOrNull()?.let { tl ->
                                                if (tl >= 1_000.0) {
                                                    viewModel.updateCompositeTermLoanAmount(tl)
                                                }
                                            }
                                        },
                                        prefix = "₹ ",
                                        isError = tlInvalid,
                                        trailingIcon = if (compositeTlText.isNotEmpty() && isCompositeTlFocused) {
                                            {
                                                IconButton(onClick = { compositeTlText = "" }) {
                                                    Icon(
                                                        imageVector = Icons.Default.Close,
                                                        contentDescription = "Clear Term Loan amount",
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        } else null,
                                        supportingText = if (tlInvalid) {
                                            "Enter at least ₹1,000 for Term Loan"
                                        } else {
                                            "Direct TL entry • OD/CC balances to Total (or expands Total if TL exceeds Total)"
                                        },
                                        testTagName = "composite_tl_input",
                                        modifier = Modifier.onFocusChanged { isCompositeTlFocused = it.isFocused }
                                    )

                                    NumericInputField(
                                        label = "OD / CC Working Capital Limit (₹)",
                                        valueText = compositeOdText,
                                        onValueChange = { txt ->
                                            compositeOdText = txt
                                            txt.toDoubleOrNull()?.let { od ->
                                                if (od >= 1_000.0) {
                                                    viewModel.updateCompositeOdCcAmount(od)
                                                }
                                            }
                                        },
                                        prefix = "₹ ",
                                        isError = odInvalid,
                                        trailingIcon = if (compositeOdText.isNotEmpty() && isCompositeOdFocused) {
                                            {
                                                IconButton(onClick = { compositeOdText = "" }) {
                                                    Icon(
                                                        imageVector = Icons.Default.Close,
                                                        contentDescription = "Clear OD/CC limit",
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        } else null,
                                        supportingText = if (odInvalid) {
                                            "Enter at least ₹1,000 for OD/CC limit"
                                        } else {
                                            "Direct OD/CC entry • Total Composite Bank Finance = TL + OD/CC"
                                        },
                                        testTagName = "composite_od_input",
                                        modifier = Modifier.onFocusChanged { isCompositeOdFocused = it.isFocused }
                                    )

                                    Slider(
                                        value = input.termLoanSplitPct.coerceIn(10.0, 90.0).toFloat(),
                                        onValueChange = { v ->
                                            focusManager.clearFocus()
                                            viewModel.updateCompositeSplitPct(v.roundToInt().toDouble())
                                        },
                                        valueRange = 10f..90f,
                                        modifier = Modifier.testTag("loan_split_slider")
                                    )
                                }
                            }
                        }

                        if (input.loanType == LoanType.OD_CC || input.loanType == LoanType.BOTH) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "OD/CC Max Bank Finance: ${FormatUtils.formatInr(report.meansOfFinance.proposedOdCcLimit)} (full demanded limit) • Auto WC Margin: ${FormatUtils.formatInr(report.projectCost.workingCapitalMargin)} (excluded from limit) • Interest modeled on ${FormatUtils.formatPercent(input.odUtilizationPct, 0)} utilization (${FormatUtils.formatInr(report.meansOfFinance.assumedOdCcUtilized)}).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                    }

                    // 6. Loan Tenure / Projection Period (Default 5 Years, customizable 2 to 10 Years)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "6. Loan Tenure & Report Period *",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = if (input.loanTenureYears == FinancialDefaultSetup.DEFAULT_PROJECTION_YEARS) {
                                        "${input.loanTenureYears} Years (Default)"
                                    } else {
                                        "${input.loanTenureYears} Years"
                                    },
                                    style = LedgerNumberStyle,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LoanTenureQuickOptions.forEach { yrs ->
                                val selected = input.loanTenureYears == yrs
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.updateLoanTenureYears(yrs) },
                                    label = {
                                        Text(
                                            text = if (yrs == FinancialDefaultSetup.DEFAULT_PROJECTION_YEARS) "${yrs}Y (Default)" else "${yrs} Yrs",
                                            style = LedgerNumberStyle
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier.testTag("loan_tenure_chip_$yrs")
                                )
                            }
                        }

                        Slider(
                            value = input.loanTenureYears.toFloat(),
                            onValueChange = { v -> viewModel.updateLoanTenureYears(v.roundToInt()) },
                            valueRange = FinancialDefaultSetup.MIN_LOAN_TENURE_YEARS.toFloat()..FinancialDefaultSetup.MAX_LOAN_TENURE_YEARS.toFloat(),
                            steps = FinancialDefaultSetup.MAX_LOAN_TENURE_YEARS - FinancialDefaultSetup.MIN_LOAN_TENURE_YEARS - 1,
                            modifier = Modifier.testTag("loan_tenure_slider")
                        )

                        Text(
                            text = "Select 2 to 10 years (5 years default). All Report schedules, P&L, Balance Sheet, Cash Flow & CMA 1–6 data automatically adjust to ${input.loanTenureYears} years.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // 7. Interest Rate TextField + Default Industry Rate / Manual Toggle
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "7. Interest Rate (% p.a.) *",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = input.useDefaultInterestRate,
                                onClick = { viewModel.updateInput { it.copy(useDefaultInterestRate = true) } },
                                leadingIcon = if (input.useDefaultInterestRate) {
                                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                label = { Text("Default Industry Rate") },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("rate_mode_default")
                            )
                            FilterChip(
                                selected = !input.useDefaultInterestRate,
                                onClick = { viewModel.updateInput { it.copy(useDefaultInterestRate = false) } },
                                leadingIcon = if (!input.useDefaultInterestRate) {
                                    { Icon(Icons.Default.Percent, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                label = { Text("Enter Manually") },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("rate_mode_manual")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (input.loanType != LoanType.OD_CC) {
                                NumericInputField(
                                    label = if (input.loanType == LoanType.BOTH) "Term Loan Rate (%)" else "Interest Rate (%)",
                                    valueText = tlRateText,
                                    onValueChange = { txt ->
                                        tlRateText = txt
                                        txt.toDoubleOrNull()?.let { r ->
                                            viewModel.updateInput {
                                                it.copy(
                                                    useDefaultInterestRate = false,
                                                    manualInterestRate = r.coerceIn(1.0, 36.0)
                                                )
                                            }
                                        }
                                    },
                                    suffix = "% p.a.",
                                    supportingText = if (input.useDefaultInterestRate) {
                                        "${template.name} default estimate (edit to override)"
                                    } else {
                                        "Manual modeling rate"
                                    },
                                    testTagName = "manual_tl_rate_input",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (input.loanType != LoanType.TERM_LOAN) {
                                NumericInputField(
                                    label = if (input.loanType == LoanType.BOTH) "OD/CC Rate (%)" else "OD/CC Interest Rate (%)",
                                    valueText = odRateText,
                                    onValueChange = { txt ->
                                        odRateText = txt
                                        txt.toDoubleOrNull()?.let { r ->
                                            viewModel.updateInput {
                                                it.copy(
                                                    useDefaultInterestRate = false,
                                                    manualOdInterestRate = r.coerceIn(1.0, 36.0)
                                                )
                                            }
                                        }
                                    },
                                    suffix = "% p.a.",
                                    supportingText = if (input.useDefaultInterestRate) {
                                        "${template.name} OD/CC default (edit to override)"
                                    } else {
                                        "Manual OD/CC rate"
                                    },
                                    testTagName = "manual_od_rate_input",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Text(
                            text = "Note: Default industry rates are indicative estimates for financial modeling, not guaranteed bank rates.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Interactive EMI Calculator Quick Launcher
        item(key = "emi_calculator_launcher") {
            EmiQuickLauncherCard(
                report = report,
                onOpenCalculator = { showEmiCalculator = true }
            )
        }

        // PMEGP / CMEGP Subsidy & 3-Year TDR Lock-In
        item(key = "subsidy_preset_section") {
            SubsidyPresetCard(
                input = input,
                subsidyBreakdown = report.subsidyBreakdown,
                onSelectScheme = { scheme, cat -> viewModel.applySubsidyPreset(scheme, cat) }
            )
        }

        // 2-Year Historical Actual / Provisional Financials
        item(key = "historical_actuals_section") {
            HistoricalActualsCard(
                input = input,
                snapshots = report.historicalYears,
                resetVersion = state.defaultSetupVersion,
                onToggle = { enabled -> viewModel.toggleHistoricalYears(enabled) },
                onUpdateYear = { idx, transform -> viewModel.updateHistoricalYear(idx, transform) },
                onResetPrefill = { viewModel.resetHistoricalYearsToAutoPrefill() }
            )
        }

        // Unit-Wise Sales Capacity & Product Pricing Schedule
        item(key = "product_pricing_section") {
            ProductPricingScheduleCard(
                items = input.productPricingItems,
                currentYear1Sales = report.pnlYears.firstOrNull()?.grossSales ?: 0.0,
                onSeedDefaults = { viewModel.seedDefaultProductPricing() },
                onAddItem = { name, unit, cap, util, price ->
                    viewModel.addProductPricingItem(name, unit, cap, util, price)
                },
                onRemoveItem = { id -> viewModel.removeProductPricingItem(id) }
            )
        }

        // Custom Fixed Asset Schedule with Separate WDV Depreciation Rates
        item(key = "fixed_asset_schedule_section") {
            FixedAssetScheduleCard(
                items = input.customFixedAssets,
                scheduleRows = report.fixedAssetSchedule,
                onSeedDefaults = { viewModel.seedDefaultFixedAssets() },
                onAddItem = { name, cat, cost, rate ->
                    viewModel.addFixedAssetItem(name, cat, cost, rate)
                },
                onRemoveItem = { id -> viewModel.removeFixedAssetItem(id) },
                onClearCustom = { viewModel.clearCustomFixedAssets() }
            )
        }

        // Compact 12-Section PDF Customization Toggles
        item(key = "pdf_section_toggles") {
            PdfSectionToggleCard(
                disabledSections = input.disabledPdfSections,
                onToggleSection = { id -> viewModel.togglePdfSection(id) },
                onResetAll = { viewModel.resetPdfSectionsToAll() }
            )
        }

        // Collapsible Advanced Settings (Lazily composed only when expanded)
        item(key = "advanced_settings_card") {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAdvancedSettings = !showAdvancedSettings }
                            .padding(16.dp)
                            .testTag("advanced_settings_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Advanced Settings",
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Column {
                                Text(
                                    text = "Advanced Financial Assumptions",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Tenure ${input.loanTenureYears}Y • Moratorium ${input.moratoriumMonths}M • Margin ${input.promoterContributionPct.toInt()}% • ${input.mpbfMethod.displayName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Icon(
                            imageVector = if (showAdvancedSettings) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (showAdvancedSettings) "Collapse" else "Expand"
                        )
                    }

                    AnimatedVisibility(
                        visible = showAdvancedSettings,
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        AdvancedSettingsContent(
                            state = state,
                            viewModel = viewModel
                        )
                    }
                }
            }
        }

        // One-Tap Bankability Auto-Tuner Banner
        item(key = "bankability_autotune_section") {
            BankabilityAutoTuneBanner(
                report = report,
                onAutoTune = { viewModel.autoTuneForBankability() }
            )
        }

        // Live Audit & Reconciliation Status
        item(key = "audit_banner") {
            ValidationAuditBanner(findings = report.validationFindings)
        }

        // Live Executive KPI Preview Grid
        item(key = "kpi_grid") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiMetricTile(
                        label = "Project Outlay",
                        value = FormatUtils.formatInrCompact(report.projectCost.totalProjectCost),
                        subtitle = "Margin ${FormatUtils.formatPercent(report.meansOfFinance.promoterContributionPct)}",
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    KpiMetricTile(
                        label = "Yr 1 Est. Sales",
                        value = FormatUtils.formatInrCompact(report.pnlYears.first().grossSales),
                        subtitle = "PAT ${FormatUtils.formatInrCompact(report.pnlYears.first().profitAfterTax)}",
                        accentColor = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiMetricTile(
                        label = "Avg DSCR",
                        value = report.averageDscr?.let { FormatUtils.formatRatio(it) } ?: "N/A",
                        subtitle = if (report.averageDscr != null) "Target ≥ 1.50x" else "OD/CC Facility",
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                    KpiMetricTile(
                        label = "Avg Current Ratio",
                        value = FormatUtils.formatRatio(report.averageCurrentRatio),
                        subtitle = "TOL/TNW ${FormatUtils.formatRatio(report.averageTolTnw)}",
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Primary CTA Row
        item(key = "cta_buttons") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onOpenReport,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("generate_report_button")
                ) {
                    Text(
                        text = "View Compact 12-Section Project Report",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                }

                OutlinedButton(
                    onClick = onOpenCma,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("open_cma_quick_button")
                ) {
                    Text("Open CMA Ratios Dashboard & Schedules")
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showCoverPageEditor) {
        CoverPageEditorDialog(
            input = input,
            report = report,
            currentCoverOverride = state.sectionOverrides["cover"],
            onSave = { updatedInput, customNote ->
                viewModel.saveCoverOrApplicantDetails(
                    updatedInput = updatedInput,
                    sectionId = "cover",
                    customNote = customNote,
                    feedbackMessage = "Cover page details updated"
                )
                showCoverPageEditor = false
            },
            onDismiss = { showCoverPageEditor = false }
        )
    }

    if (showApplicantEditor) {
        ApplicantDetailsEditorDialog(
            input = input,
            currentApplicantNote = state.sectionOverrides["applicant"],
            onSave = { updatedInput, customNote ->
                viewModel.saveCoverOrApplicantDetails(
                    updatedInput = updatedInput,
                    sectionId = "applicant",
                    customNote = customNote,
                    feedbackMessage = "Applicant & KYC details updated"
                )
                showApplicantEditor = false
            },
            onDismiss = { showApplicantEditor = false }
        )
    }

    if (showProjectDetailsEditor) {
        ProjectDetailsEditorDialog(
            current = input.projectDetails,
            onSave = { updated ->
                viewModel.saveProjectDetails(updated)
                showProjectDetailsEditor = false
            },
            onDismiss = { showProjectDetailsEditor = false }
        )
    }

    if (showEmiCalculator) {
        EmiCalculatorDialog(
            report = report,
            onApplyToProject = { principal, rate, tenure, moratorium ->
                viewModel.applyEmiCalculatorToProject(
                    principal = principal,
                    annualRatePct = rate,
                    tenureYears = tenure,
                    moratoriumMonths = moratorium
                )
            },
            onDismiss = { showEmiCalculator = false }
        )
    }
}

@Composable
private fun HeroHeaderBanner(
    businessName: String,
    industryName: String,
    loanDisplay: String,
    loanTypeLabel: String
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(132.dp)
            .clip(RoundedCornerShape(18.dp))
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_report_banner_1796228198133),
            contentDescription = "Banking ledger banner",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xE6091E36),
                            Color(0xB30D2B4E),
                            Color(0x550D6E52)
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color(0x33F2CA63),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(0.5.dp, Color(0x88F2CA63)),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Text(
                        text = "Bank Project Reports | CMA Data | Financial Projections",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFDE68A),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "$loanDisplay • $loanTypeLabel",
                    style = LedgerNumberStyle,
                    color = Color.White,
                    maxLines = 1
                )
            }
            Column {
                Text(
                    text = "Project Report Pro",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )
                Text(
                    text = "$businessName  •  $industryName",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFD6E4F5),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
