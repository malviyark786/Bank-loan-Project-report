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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Factory
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.IndustryTemplateLibrary
import com.example.engine.FormatUtils
import com.example.model.LoanType
import com.example.model.MpbfMethod
import com.example.ui.components.KpiMetricTile
import com.example.ui.components.NumericInputField
import com.example.ui.components.ValidationAuditBanner
import com.example.ui.theme.LedgerNumberStyle
import com.example.viewmodel.LoanReportUiState
import com.example.viewmodel.LoanReportViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InputScreen(
    state: LoanReportUiState,
    viewModel: LoanReportViewModel,
    onOpenReport: () -> Unit,
    onOpenCma: () -> Unit,
    modifier: Modifier = Modifier
) {
    val input = state.input
    val report = state.report
    val template = report.template

    var industryMenuExpanded by remember { mutableStateOf(false) }
    var showApplicantExtras by remember { mutableStateOf(false) }
    var showAdvancedSettings by remember { mutableStateOf(false) }

    // Keep text fields responsive without cursor jumps and refresh when switching saved reports
    var loanAmountText by remember(state.activeReportId) {
        mutableStateOf(input.loanAmountRequired.toLong().toString())
    }
    var tlRateText by remember(state.activeReportId) {
        mutableStateOf(FormatUtils.formatDecimal(report.effectiveTermLoanRate))
    }
    var odRateText by remember(state.activeReportId) {
        mutableStateOf(FormatUtils.formatDecimal(report.effectiveOdRate))
    }
    androidx.compose.runtime.LaunchedEffect(input.loanAmountRequired) {
        val currentParsed = loanAmountText.toDoubleOrNull()
        if (currentParsed == null || kotlin.math.abs(currentParsed - input.loanAmountRequired) > 0.5) {
            loanAmountText = input.loanAmountRequired.toLong().toString()
        }
    }
    androidx.compose.runtime.LaunchedEffect(state.activeReportId, input.industryId, input.useDefaultInterestRate, state.customIndustryRates) {
        if (input.useDefaultInterestRate) {
            tlRateText = FormatUtils.formatDecimal(report.effectiveTermLoanRate)
            odRateText = FormatUtils.formatDecimal(report.effectiveOdRate)
        }
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Editorial Banking Hero Banner
        HeroHeaderBanner(
            businessName = input.applicantBusinessName.ifBlank { "New Bank Loan Project" },
            industryName = template.name,
            loanDisplay = FormatUtils.formatInrCompact(input.loanAmountRequired),
            loanTypeLabel = input.loanType.shortLabel
        )

        // Core Single-Page Form Card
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
                            text = "Quick Loan Project Setup",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Enter 5 core inputs — financials & CMA 1–6 calculate automatically",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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

                // Optional Applicant Details toggle (Proprietor, Address, Mobile, Constitution)
                TextButton(
                    onClick = { showApplicantExtras = !showApplicantExtras },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier.testTag("toggle_applicant_details")
                ) {
                    Text(
                        text = if (showApplicantExtras) "Hide Applicant KYC Details" else "+ Add Proprietor, Constitution, Address & Contact (Optional)",
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                AnimatedVisibility(visible = showApplicantExtras) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = input.proprietorName,
                            onValueChange = { v -> viewModel.updateInput { it.copy(proprietorName = v) } },
                            label = { Text("Proprietor / Promoter Name") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("proprietor_name_input")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Proprietorship", "Partnership", "Pvt Ltd / LLP").forEach { kind ->
                                FilterChip(
                                    selected = input.constitution == kind,
                                    onClick = { viewModel.updateInput { it.copy(constitution = kind) } },
                                    label = { Text(kind, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = input.businessAddress,
                            onValueChange = { v -> viewModel.updateInput { it.copy(businessAddress = v) } },
                            label = { Text("Business Premises Address") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = input.mobileNumber,
                            onValueChange = { v -> viewModel.updateInput { it.copy(mobileNumber = v) } },
                            label = { Text("Applicant Contact Mobile") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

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

                // 3. Loan Amount Required
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumericInputField(
                        label = "3. Loan Amount Required (₹)",
                        valueText = loanAmountText,
                        onValueChange = { txt ->
                            loanAmountText = txt
                            txt.toDoubleOrNull()?.let { amt ->
                                if (amt >= 10_000.0) {
                                    viewModel.updateInput { it.copy(loanAmountRequired = amt) }
                                }
                            }
                        },
                        prefix = "₹ ",
                        supportingText = "MSME / Govt. Scheme reports generally up to ₹20,00,000 (${FormatUtils.formatInr(input.loanAmountRequired)})",
                        testTagName = "loan_amount_input"
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            2_00_000.0 to "₹2 L",
                            5_00_000.0 to "₹5 L",
                            10_00_000.0 to "₹10 L",
                            15_00_000.0 to "₹15 L",
                            20_00_000.0 to "₹20 L"
                        ).forEach { (amt, label) ->
                            val selected = input.loanAmountRequired == amt
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    loanAmountText = amt.toLong().toString()
                                    viewModel.updateInput { it.copy(loanAmountRequired = amt) }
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

                // 4. Loan Type RadioButtons (Term Loan, OD/CC, Both)
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.selectableGroup()
                ) {
                    Text(
                        text = "4. Loan Type *",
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
                                    onClick = { viewModel.updateInput { it.copy(loanType = lt) } },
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
                                RadioButton(
                                    selected = selected,
                                    onClick = null
                                )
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

                    // Split slider when BOTH TL and OD/CC selected
                    AnimatedVisibility(visible = input.loanType == LoanType.BOTH) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Term Loan (${input.termLoanSplitPct.roundToInt()}%): ${FormatUtils.formatInr(report.meansOfFinance.proposedTermLoan)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = "OD/CC (${(100 - input.termLoanSplitPct).roundToInt()}%): ${FormatUtils.formatInr(report.meansOfFinance.proposedOdCcLimit)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                                Slider(
                                    value = input.termLoanSplitPct.toFloat(),
                                    onValueChange = { v ->
                                        viewModel.updateInput { it.copy(termLoanSplitPct = v.roundToInt().toDouble()) }
                                    },
                                    valueRange = 20f..85f,
                                    steps = 12,
                                    modifier = Modifier.testTag("loan_split_slider")
                                )
                            }
                        }
                    }

                    // Clear OD/CC Sanctioned vs Utilized distinction notice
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
                                    text = "OD/CC Sanctioned Limit: ${FormatUtils.formatInr(report.meansOfFinance.proposedOdCcLimit)} • Interest modeled on ${FormatUtils.formatPercent(input.odUtilizationPct, 0)} utilization (${FormatUtils.formatInr(report.meansOfFinance.assumedOdCcUtilized)}). Editable in Advanced Settings.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }
                }

                // 5. Interest Rate TextField + Default Industry Rate / Manual Toggle
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "5. Interest Rate (% p.a.) *",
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

        // Collapsible Advanced Settings (Hidden by Default)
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
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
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

        // Live Audit & Reconciliation Status
        ValidationAuditBanner(findings = report.validationFindings)

        // Live Executive KPI Preview Grid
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

        // Primary CTA Row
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
                text = "View & Edit 22-Section Project Report",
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
            Text("Inspect CMA 1–6 & Financial Ratios")
        }

        Spacer(Modifier.height(16.dp))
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
                    border = BorderStroke(0.5.dp, Color(0x88F2CA63))
                ) {
                    Text(
                        text = "BANK LOAN & CMA GENERATOR",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFDE68A),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = "$loanDisplay • $loanTypeLabel",
                    style = LedgerNumberStyle,
                    color = Color.White
                )
            }
            Column {
                Text(
                    text = "LoanReport Pro",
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

@Composable
private fun AdvancedSettingsContent(
    state: LoanReportUiState,
    viewModel: LoanReportViewModel
) {
    val input = state.input
    val report = state.report

    var tenureText by remember(input.industryId) { mutableStateOf(input.loanTenureYears.toString()) }
    var moratoriumText by remember(input.industryId) { mutableStateOf(input.moratoriumMonths.toString()) }
    var promoterPctText by remember(input.industryId) { mutableStateOf(input.promoterContributionPct.toInt().toString()) }
    var customProjCostText by remember(input.industryId) {
        mutableStateOf(input.customProjectCostOverride?.toLong()?.toString() ?: "")
    }
    var customWcText by remember(input.industryId) {
        mutableStateOf(input.customWorkingCapitalOverride?.toLong()?.toString() ?: "")
    }
    var customSalesText by remember(input.industryId) {
        mutableStateOf(input.estimatedYear1SalesOverride?.toLong()?.toString() ?: "")
    }
    var rawMatText by remember(input.industryId) { mutableStateOf(input.rawMaterialPctOfSales.toString()) }
    var staffText by remember(input.industryId) { mutableStateOf(input.staffSalaryPctOfSales.toString()) }
    var powerText by remember(input.industryId) { mutableStateOf(input.powerUtilitiesPctOfSales.toString()) }
    var rentText by remember(input.industryId) { mutableStateOf(input.rentAdminPctOfSales.toString()) }
    var sellingText by remember(input.industryId) { mutableStateOf(input.sellingMiscPctOfSales.toString()) }
    var invDaysText by remember(input.industryId) { mutableStateOf(input.inventoryDays.toInt().toString()) }
    var recDaysText by remember(input.industryId) { mutableStateOf(input.receivableDays.toInt().toString()) }
    var payDaysText by remember(input.industryId) { mutableStateOf(input.payableDays.toInt().toString()) }
    var odUtilText by remember(input.industryId) { mutableStateOf(input.odUtilizationPct.toInt().toString()) }
    var cap1Text by remember(input.industryId) { mutableStateOf(input.capacityYear1Pct.toInt().toString()) }
    var cap5Text by remember(input.industryId) { mutableStateOf(input.capacityYear5Pct.toInt().toString()) }
    var exTlBalText by remember { mutableStateOf(if (input.existingLoan.existingTermLoanBalance > 0) input.existingLoan.existingTermLoanBalance.toLong().toString() else "") }
    var exOdLimText by remember { mutableStateOf(if (input.existingLoan.existingOdLimit > 0) input.existingLoan.existingOdLimit.toLong().toString() else "") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Loan & Capital Structure", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            TextButton(onClick = { viewModel.resetAdvancedToIndustryDefaults() }) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reset Defaults")
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumericInputField(
                label = "Tenure (Yrs)",
                valueText = tenureText,
                onValueChange = { t ->
                    tenureText = t
                    t.toIntOrNull()?.let { yrs ->
                        viewModel.updateInput { it.copy(loanTenureYears = yrs.coerceIn(1, 10)) }
                    }
                },
                testTagName = "adv_tenure_input",
                modifier = Modifier.weight(1f)
            )
            NumericInputField(
                label = "Moratorium (M)",
                valueText = moratoriumText,
                onValueChange = { t ->
                    moratoriumText = t
                    t.toIntOrNull()?.let { m ->
                        viewModel.updateInput { it.copy(moratoriumMonths = m.coerceIn(0, 24)) }
                    }
                },
                testTagName = "adv_moratorium_input",
                modifier = Modifier.weight(1f)
            )
            NumericInputField(
                label = "Margin (%)",
                valueText = promoterPctText,
                onValueChange = { t ->
                    promoterPctText = t
                    t.toDoubleOrNull()?.let { p ->
                        viewModel.updateInput { it.copy(promoterContributionPct = p.coerceIn(5.0, 75.0)) }
                    }
                },
                testTagName = "adv_margin_input",
                modifier = Modifier.weight(1f)
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumericInputField(
                label = "Project Cost Override",
                valueText = customProjCostText,
                onValueChange = { t ->
                    customProjCostText = t
                    viewModel.updateInput { it.copy(customProjectCostOverride = t.toDoubleOrNull()) }
                },
                prefix = "₹",
                supportingText = "Auto: ${FormatUtils.formatInrCompact(report.projectCost.totalProjectCost)}",
                testTagName = "adv_project_cost_input",
                modifier = Modifier.weight(1f)
            )
            NumericInputField(
                label = "Working Capital Req.",
                valueText = customWcText,
                onValueChange = { t ->
                    customWcText = t
                    viewModel.updateInput { it.copy(customWorkingCapitalOverride = t.toDoubleOrNull()) }
                },
                prefix = "₹",
                supportingText = "Auto: ${FormatUtils.formatInrCompact(report.projectCost.estimatedTotalWorkingCapital)}",
                testTagName = "adv_wc_override_input",
                modifier = Modifier.weight(1f)
            )
        }

        Text("Sales & Capacity Utilization", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumericInputField(
                label = "Est. Yr 1 Sales (Optional)",
                valueText = customSalesText,
                onValueChange = { t ->
                    customSalesText = t
                    viewModel.updateInput { it.copy(estimatedYear1SalesOverride = t.toDoubleOrNull()) }
                },
                prefix = "₹",
                supportingText = "Auto: ${FormatUtils.formatInrCompact(report.pnlYears.first().grossSales)}",
                testTagName = "adv_sales_override_input",
                modifier = Modifier.weight(1.4f)
            )
            NumericInputField(
                label = "Yr1 Cap%",
                valueText = cap1Text,
                onValueChange = { t ->
                    cap1Text = t
                    t.toDoubleOrNull()?.let { c1 ->
                        val c5 = input.capacityYear5Pct.coerceAtLeast(c1)
                        val step = (c5 - c1) / 4.0
                        viewModel.updateInput {
                            it.copy(
                                capacityYear1Pct = c1.coerceIn(10.0, 100.0),
                                capacityYear2Pct = (c1 + step).coerceIn(10.0, 100.0),
                                capacityYear3Pct = (c1 + step * 2).coerceIn(10.0, 100.0),
                                capacityYear4Pct = (c1 + step * 3).coerceIn(10.0, 100.0)
                            )
                        }
                    }
                },
                testTagName = "adv_cap1_input",
                modifier = Modifier.weight(0.8f)
            )
            NumericInputField(
                label = "Yr5 Cap%",
                valueText = cap5Text,
                onValueChange = { t ->
                    cap5Text = t
                    t.toDoubleOrNull()?.let { c5 ->
                        val c1 = input.capacityYear1Pct.coerceAtMost(c5)
                        val step = (c5 - c1) / 4.0
                        viewModel.updateInput {
                            it.copy(
                                capacityYear2Pct = (c1 + step).coerceIn(10.0, 100.0),
                                capacityYear3Pct = (c1 + step * 2).coerceIn(10.0, 100.0),
                                capacityYear4Pct = (c1 + step * 3).coerceIn(10.0, 100.0),
                                capacityYear5Pct = c5.coerceIn(10.0, 100.0)
                            )
                        }
                    }
                },
                testTagName = "adv_cap5_input",
                modifier = Modifier.weight(0.8f)
            )
        }

        Text("Operating Expenses (% of Sales)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumericInputField(
                label = "COGS / RM %",
                valueText = rawMatText,
                onValueChange = { t ->
                    rawMatText = t
                    t.toDoubleOrNull()?.let { v -> viewModel.updateInput { it.copy(rawMaterialPctOfSales = v.coerceIn(0.0, 90.0)) } }
                },
                testTagName = "adv_rm_pct",
                modifier = Modifier.weight(1f)
            )
            NumericInputField(
                label = "Staff %",
                valueText = staffText,
                onValueChange = { t ->
                    staffText = t
                    t.toDoubleOrNull()?.let { v -> viewModel.updateInput { it.copy(staffSalaryPctOfSales = v.coerceIn(0.0, 60.0)) } }
                },
                testTagName = "adv_staff_pct",
                modifier = Modifier.weight(1f)
            )
            NumericInputField(
                label = "Power %",
                valueText = powerText,
                onValueChange = { t ->
                    powerText = t
                    t.toDoubleOrNull()?.let { v -> viewModel.updateInput { it.copy(powerUtilitiesPctOfSales = v.coerceIn(0.0, 30.0)) } }
                },
                testTagName = "adv_power_pct",
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumericInputField(
                label = "Rent/Admin %",
                valueText = rentText,
                onValueChange = { t ->
                    rentText = t
                    t.toDoubleOrNull()?.let { v -> viewModel.updateInput { it.copy(rentAdminPctOfSales = v.coerceIn(0.0, 40.0)) } }
                },
                testTagName = "adv_rent_pct",
                modifier = Modifier.weight(1f)
            )
            NumericInputField(
                label = "Selling/Misc %",
                valueText = sellingText,
                onValueChange = { t ->
                    sellingText = t
                    t.toDoubleOrNull()?.let { v -> viewModel.updateInput { it.copy(sellingMiscPctOfSales = v.coerceIn(0.0, 25.0)) } }
                },
                testTagName = "adv_selling_pct",
                modifier = Modifier.weight(1f)
            )
            NumericInputField(
                label = "OD Util %",
                valueText = odUtilText,
                onValueChange = { t ->
                    odUtilText = t
                    t.toDoubleOrNull()?.let { v -> viewModel.updateInput { it.copy(odUtilizationPct = v.coerceIn(10.0, 100.0)) } }
                },
                testTagName = "adv_od_util_pct",
                modifier = Modifier.weight(1f)
            )
        }

        Text("Working Capital Cycle & MPBF Method", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumericInputField(
                label = "Stock Days",
                valueText = invDaysText,
                onValueChange = { t ->
                    invDaysText = t
                    t.toDoubleOrNull()?.let { v -> viewModel.updateInput { it.copy(inventoryDays = v.coerceIn(0.0, 180.0)) } }
                },
                testTagName = "adv_inv_days",
                modifier = Modifier.weight(1f)
            )
            NumericInputField(
                label = "Debtor Days",
                valueText = recDaysText,
                onValueChange = { t ->
                    recDaysText = t
                    t.toDoubleOrNull()?.let { v -> viewModel.updateInput { it.copy(receivableDays = v.coerceIn(0.0, 180.0)) } }
                },
                testTagName = "adv_rec_days",
                modifier = Modifier.weight(1f)
            )
            NumericInputField(
                label = "Creditor Days",
                valueText = payDaysText,
                onValueChange = { t ->
                    payDaysText = t
                    t.toDoubleOrNull()?.let { v -> viewModel.updateInput { it.copy(payableDays = v.coerceIn(0.0, 180.0)) } }
                },
                testTagName = "adv_pay_days",
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MpbfMethod.entries.forEach { method ->
                FilterChip(
                    selected = input.mpbfMethod == method,
                    onClick = { viewModel.updateMpbfMethod(method) },
                    label = { Text(method.displayName, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        // Existing Loan Section
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Existing Bank Loans (if any)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text("Included in CMA 1, P&L Interest & Balance Sheet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = input.existingLoan.hasExistingLoan,
                onCheckedChange = { checked ->
                    viewModel.updateInput { it.copy(existingLoan = it.existingLoan.copy(hasExistingLoan = checked)) }
                },
                modifier = Modifier.testTag("existing_loan_switch")
            )
        }

        AnimatedVisibility(visible = input.existingLoan.hasExistingLoan) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input.existingLoan.bankName,
                    onValueChange = { b ->
                        viewModel.updateInput { it.copy(existingLoan = it.existingLoan.copy(bankName = b)) }
                    },
                    label = { Text("Existing Bank / Lender Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NumericInputField(
                        label = "Existing TL Balance",
                        valueText = exTlBalText,
                        onValueChange = { t ->
                            exTlBalText = t
                            viewModel.updateInput {
                                it.copy(existingLoan = it.existingLoan.copy(existingTermLoanBalance = t.toDoubleOrNull() ?: 0.0))
                            }
                        },
                        prefix = "₹",
                        testTagName = "adv_existing_tl_input",
                        modifier = Modifier.weight(1f)
                    )
                    NumericInputField(
                        label = "Existing OD Limit",
                        valueText = exOdLimText,
                        onValueChange = { t ->
                            exOdLimText = t
                            viewModel.updateInput {
                                it.copy(existingLoan = it.existingLoan.copy(existingOdLimit = t.toDoubleOrNull() ?: 0.0))
                            }
                        },
                        prefix = "₹",
                        testTagName = "adv_existing_od_input",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
