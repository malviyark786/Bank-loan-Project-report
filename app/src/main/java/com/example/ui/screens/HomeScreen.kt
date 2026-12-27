package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Factory
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.IndustryTemplateLibrary
import com.example.engine.EmiCalculatorEngine
import com.example.engine.FormatUtils
import com.example.model.LoanType
import com.example.model.MachineryQuotation
import com.example.model.SubsidyBeneficiaryCategory
import com.example.model.SubsidySchemeType
import com.example.ui.components.MachineryCostAndQuotationsCard
import com.example.ui.components.NumericInputField
import com.example.ui.theme.LedgerNumberStyle
import com.example.viewmodel.LoanReportUiState
import com.example.viewmodel.LoanReportViewModel
import kotlin.math.abs
import kotlin.math.roundToInt

private val HomeQuickIndustryIds = listOf(
    "manufacturing",
    "trading",
    "retail",
    "service",
    "food_processing",
    "dairy",
    "bakery",
    "garments"
)

private val HomeSchemePresets = listOf(
    "MSME General",
    "PMMY Mudra",
    "PMEGP",
    "CGTMSE",
    "Stand-Up India",
    "CMEGP"
)

private val HomeProjectCostPresets = listOf(
    5_00_000.0 to "₹5 L",
    10_00_000.0 to "₹10 L",
    12_50_000.0 to "₹12.5 L",
    15_00_000.0 to "₹15 L",
    25_00_000.0 to "₹25 L"
)

private val HomeLoanAmountPresets = listOf(
    2_00_000.0 to "₹2 L",
    5_00_000.0 to "₹5 L",
    10_00_000.0 to "₹10 L",
    15_00_000.0 to "₹15 L",
    25_00_000.0 to "₹25 L"
)

private val HomeMarginPresets = listOf(10.0, 15.0, 20.0, 25.0, 30.0)

private val HomeTenureOptions = listOf(2, 3, 4, 5, 6, 7, 8, 9, 10)

private val HomeInterestRatePresets = listOf(9.5, 10.5, 11.25, 12.0, 13.0)

/**
 * Streamlined Quick-Start Home Screen.
 *
 * Captures essential project loan parameters (Name, Firm Name, Loan Amount, Scheme, Tenure,
 * Interest Rate, and Term Loan Machinery Cost + Quotations) and lets the user either:
 * - Directly generate & view the report (auto-saved),
 * - Generate & jump straight to Saved Loans, or
 * - Customize every financial assumption in the detailed Input screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: LoanReportUiState,
    viewModel: LoanReportViewModel,
    onGenerateReport: () -> Unit,
    onOpenSavedReports: () -> Unit = {},
    onOpenLoyalty: () -> Unit = {},
    onUploadQuotation: () -> Unit,
    onViewQuotation: (MachineryQuotation) -> Unit,
    modifier: Modifier = Modifier
) {
    val input = state.input
    val report = state.report
    val template = report.template
    val focusManager = LocalFocusManager.current
    var industryMenuExpanded by remember { mutableStateOf(false) }
    val isTermLoanCase = input.loanType != LoanType.OD_CC
    val effectiveRatePct = if (input.loanType == LoanType.OD_CC) {
        report.effectiveOdRate
    } else {
        report.effectiveTermLoanRate
    }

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
    var interestRateText by remember(state.activeReportId, state.defaultSetupVersion) {
        mutableStateOf(FormatUtils.formatDecimal(effectiveRatePct))
    }

    var isProjectCostFocused by remember { mutableStateOf(false) }
    var isLoanAmountFocused by remember { mutableStateOf(false) }
    var isCompositeTlFocused by remember { mutableStateOf(false) }
    var isCompositeOdFocused by remember { mutableStateOf(false) }
    var isInterestRateFocused by remember { mutableStateOf(false) }

    // Only sync text fields when unfocused so typing, backspacing, or clearing never snaps back.
    LaunchedEffect(
        isProjectCostFocused,
        input.customProjectCostOverride,
        input.promoterContributionPct,
        input.loanType,
        input.machineryCostOverride,
        report.projectCost.totalProjectCost
    ) {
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
    LaunchedEffect(isInterestRateFocused, effectiveRatePct, input.useDefaultInterestRate, input.loanType) {
        if (isInterestRateFocused || report.input != input) return@LaunchedEffect
        if (input.useDefaultInterestRate) {
            interestRateText = FormatUtils.formatDecimal(effectiveRatePct)
        } else {
            val parsed = interestRateText.toDoubleOrNull()
            if (parsed == null || abs(parsed - effectiveRatePct) > 0.01) {
                interestRateText = FormatUtils.formatDecimal(effectiveRatePct)
            }
        }
    }

    val liveEmiPrincipal = when (input.loanType) {
        LoanType.OD_CC -> 0.0
        LoanType.TERM_LOAN -> input.loanAmountRequired
        LoanType.BOTH -> report.meansOfFinance.proposedTermLoan
    }
    val liveEmiSummary = remember(
        input.loanType,
        liveEmiPrincipal,
        report.effectiveTermLoanRate,
        input.loanTenureYears,
        input.moratoriumMonths
    ) {
        if (input.loanType == LoanType.OD_CC || liveEmiPrincipal <= 0.0) {
            null
        } else {
            EmiCalculatorEngine.calculate(
                principal = liveEmiPrincipal,
                annualRatePct = report.effectiveTermLoanRate,
                tenureYears = input.loanTenureYears,
                moratoriumMonths = input.moratoriumMonths
            )
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("quick_home_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 0. Fast Workspace Bar: Saved Reports, Save Draft & New Proposal
        item(key = "home_quick_workspace_bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onOpenSavedReports,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .heightIn(min = 48.dp)
                        .testTag("home_saved_reports_button")
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (state.myReports.isEmpty()) "Saved Reports" else "Saved (${state.myReports.size})",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = { viewModel.saveCurrentReport(markAsUnpaidReady = false) },
                    enabled = !state.isSavingDraft,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(0.85f)
                        .heightIn(min = 48.dp)
                        .testTag("home_save_draft_button")
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
                Button(
                    onClick = { viewModel.startNewReport() },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(0.85f)
                        .heightIn(min = 48.dp)
                        .testTag("home_new_proposal_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }

        // 0b. Project Pro Loyalty Membership Quick-Access Strip
        item(key = "home_loyalty_strip") {
            val member = state.loyaltyMembership
            val status = member?.statusEnum ?: com.example.loyalty.MembershipStatus.NOT_QUALIFIED
            val unreadAlerts = remember(state.loyaltyNotifications) {
                state.loyaltyNotifications.count { !it.readFlag }
            }
            Surface(
                onClick = onOpenLoyalty,
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    if (status == com.example.loyalty.MembershipStatus.ACTIVE) Color(0xFF0E7A53) else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .testTag("home_loyalty_membership_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.WorkspacePremium,
                        contentDescription = null,
                        tint = if (status == com.example.loyalty.MembershipStatus.ACTIVE) Color(0xFF0E7A53) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (status == com.example.loyalty.MembershipStatus.ACTIVE) {
                                "Loyalty Member • ${member?.currentDiscountPct ?: 20}% Off Active"
                            } else {
                                "Project Pro Loyalty Membership"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when (status) {
                                com.example.loyalty.MembershipStatus.ACTIVE ->
                                    "${member?.annualEligibleReportCount ?: 0} reports this year • ID: ${member?.membershipId.orEmpty()}"
                                com.example.loyalty.MembershipStatus.SUSPENDED,
                                com.example.loyalty.MembershipStatus.REVOKED ->
                                    "Status: ${status.label} • Tap for details & support"
                                else ->
                                    "${member?.qualifyingReportCount ?: 0}/5 paid reports to unlock 20%–32% annual discounts"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (unreadAlerts > 0) {
                        Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFF0E7A53)) {
                            Text(
                                text = "$unreadAlerts",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Open Loyalty Membership Dashboard",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // 1. Editorial Quick-Start Hero Banner
        item(key = "home_hero") {
            QuickHomeHeroCard(
                firmName = input.applicantBusinessName.ifBlank { "Project Report Pro" },
                industryName = template.name,
                schemeName = input.loanSchemeName.ifBlank { "MSME General" },
                loanAmount = input.loanAmountRequired,
                tenureYears = input.loanTenureYears,
                interestRatePct = effectiveRatePct,
                monthlyEmi = liveEmiSummary?.monthlyEmi ?: 0.0,
                isOdOnly = input.loanType == LoanType.OD_CC
            )
        }

        // 2. Common Borrower, Firm & Industry Details Card
        item(key = "home_identity_card") {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SectionHeadingRow(
                        icon = Icons.Default.Business,
                        title = "Applicant, Firm & Industry Type",
                        subtitle = "Tailors project report narrative, ratios, location & competition analysis"
                    )

                    OutlinedTextField(
                        value = input.proprietorName,
                        onValueChange = { name -> viewModel.updateInput { it.copy(proprietorName = name) } },
                        label = { Text("Your Name (Applicant / Proprietor)") },
                        placeholder = { Text("e.g. Rajesh Kumar Sharma") },
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_applicant_name_input")
                    )

                    OutlinedTextField(
                        value = input.applicantBusinessName,
                        onValueChange = { firm -> viewModel.updateInput { it.copy(applicantBusinessName = firm) } },
                        label = { Text("Name of the Firm / Business") },
                        placeholder = { Text("e.g. Shree Ganesh Agro Industries") },
                        leadingIcon = { Icon(Icons.Default.Business, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_firm_name_input")
                    )

                    // Industry / Business Type Dropdown (all 17 bank-ready industry templates)
                    ExposedDropdownMenuBox(
                        expanded = industryMenuExpanded,
                        onExpandedChange = { industryMenuExpanded = it },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = template.name,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Industry / Business Type") },
                            supportingText = {
                                Text(
                                    text = "${template.category} • Default ${FormatUtils.formatPercent(report.effectiveTermLoanRate, 2)} • ${template.defaultTenureYears} Yr Tenure",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Factory,
                                    contentDescription = "Industry Type",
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
                                .testTag("home_industry_selector")
                        )

                        ExposedDropdownMenu(
                            expanded = industryMenuExpanded,
                            onDismissRequest = { industryMenuExpanded = false },
                            modifier = Modifier.heightIn(max = 340.dp)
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
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = "${tpl.category} • TL ${FormatUtils.formatPercent(rates.first, 2)} | OD ${FormatUtils.formatPercent(rates.second, 2)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = "Selected",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        industryMenuExpanded = false
                                        viewModel.selectIndustry(tpl.id)
                                    },
                                    modifier = Modifier.testTag("home_industry_option_${tpl.id}")
                                )
                            }
                        }
                    }

                    // Quick-select chips for popular industry categories
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HomeQuickIndustryIds.forEach { id ->
                            val tpl = IndustryTemplateLibrary.findById(id)
                            val selected = input.industryId == tpl.id
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.selectIndustry(tpl.id) },
                                label = { Text(tpl.name, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier.testTag("home_industry_chip_${tpl.id}")
                            )
                        }
                    }

                    // Business Stage Toggle (New Unit vs Existing Business with 2-Year History)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Business Stage",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = !input.includeHistoricalYears,
                                onClick = { viewModel.setBusinessStageAndHistory("New Unit", false) },
                                label = {
                                    Text(
                                        text = "New Unit",
                                        style = MaterialTheme.typography.labelMedium,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_stage_new_unit")
                            )
                            FilterChip(
                                selected = input.includeHistoricalYears,
                                onClick = { viewModel.setBusinessStageAndHistory("Existing / Expansion", true) },
                                label = {
                                    Text(
                                        text = "Existing (2-Yr History)",
                                        style = MaterialTheme.typography.labelMedium,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_stage_existing_business")
                            )
                        }
                    }
                }
            }
        }

        // 3. Loan Scheme & Facility Type Card
        item(key = "home_scheme_card") {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SectionHeadingRow(
                        icon = Icons.Default.AccountBalance,
                        title = "Loan Scheme & Facility",
                        subtitle = "Select the government or bank loan scheme you are applying under"
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HomeSchemePresets.forEach { scheme ->
                            val selected = input.loanSchemeName.equals(scheme, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    when {
                                        scheme.equals("PMEGP", ignoreCase = true) ->
                                            viewModel.applySubsidyPreset(SubsidySchemeType.PMEGP)
                                        scheme.equals("CMEGP", ignoreCase = true) ->
                                            viewModel.applySubsidyPreset(SubsidySchemeType.CMEGP)
                                        else -> {
                                            if (input.subsidyConfig.isActive) {
                                                viewModel.applySubsidyPreset(SubsidySchemeType.NONE)
                                            }
                                            viewModel.updateInput { it.copy(loanSchemeName = scheme) }
                                        }
                                    }
                                },
                                label = { Text(scheme, style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.testTag("home_scheme_chip_${scheme.lowercase().replace(" ", "_")}")
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = input.subsidyConfig.isActive,
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "${input.subsidyConfig.scheme.displayName} Subsidy Preset (3-Yr TDR Lock-In)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SubsidyBeneficiaryCategory.entries.forEach { cat ->
                                    FilterChip(
                                        selected = input.subsidyConfig.category == cat,
                                        onClick = { viewModel.applySubsidyPreset(input.subsidyConfig.scheme, cat) },
                                        label = { Text(cat.shortLabel, style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.testTag("home_subsidy_cat_${cat.name.lowercase()}")
                                    )
                                }
                            }
                            report.subsidyBreakdown?.let { sb ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Subsidy ${FormatUtils.formatInrCompact(sb.subsidyAmount)} (${sb.subsidyPct.toInt()}%) • Promoter Margin ${sb.promoterMarginPct.toInt()}% • 3-Yr Int. Saved ${FormatUtils.formatInrCompact(sb.interestSavedDuringLockIn)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = input.loanSchemeName,
                        onValueChange = { scheme -> viewModel.updateInput { it.copy(loanSchemeName = scheme) } },
                        label = { Text("Loan Scheme Name") },
                        placeholder = { Text("e.g. PMEGP, PMMY Mudra, CGTMSE") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_scheme_input")
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Facility Type",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LoanType.entries.forEach { type ->
                                val selected = input.loanType == type
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.updateLoanType(type) },
                                    label = {
                                        Text(
                                            text = type.shortLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.secondary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onSecondary
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("home_loan_type_${type.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Term Loan Machinery Cost & Quotation Upload (Animated visibility for Term Loan / Both)
        item(key = "home_machinery_card") {
            AnimatedVisibility(
                visible = isTermLoanCase,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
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

        // 5. Loan Amount, Tenure & Interest Rate Card
        item(key = "home_loan_terms_card") {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    SectionHeadingRow(
                        icon = Icons.Default.CalendarMonth,
                        title = if (input.loanType == LoanType.OD_CC) {
                            "Working Capital Limit, Tenure & Rate"
                        } else {
                            "Project Cost, Loan Amount, Tenure & Rate"
                        },
                        subtitle = if (input.loanType == LoanType.OD_CC) {
                            "Full demanded limit financed by bank • Promoter margin auto-included on top"
                        } else {
                            "Project Cost includes promoter margin • Term Loan = Project Cost − Margin"
                        }
                    )

                    // Project Cost (Inclusive of Margin) — shown for Term Loan & Combined
                    if (isTermLoanCase) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            NumericInputField(
                                label = "Total Project Cost — Incl. Margin (₹)",
                                valueText = projectCostText,
                                onValueChange = { txt ->
                                    projectCostText = txt
                                    val parsed = txt.toDoubleOrNull()
                                    if (parsed != null && parsed >= 10_000.0) {
                                        viewModel.updateProjectCostAndSyncLoan(parsed)
                                    }
                                },
                                prefix = "₹ ",
                                placeholder = "1250000",
                                supportingText = "Includes ${FormatUtils.formatPercent(input.promoterContributionPct, 0)} Promoter Margin (${FormatUtils.formatInr(report.meansOfFinance.promoterContribution)}) • Loan = Project Cost − Margin",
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
                                testTagName = "home_project_cost_input",
                                modifier = Modifier.onFocusChanged { isProjectCostFocused = it.isFocused }
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HomeProjectCostPresets.forEach { (amt, label) ->
                                    val selected = abs(report.projectCost.totalProjectCost - amt) < 5.0
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            focusManager.clearFocus()
                                            projectCostText = amt.toLong().toString()
                                            viewModel.updateProjectCostAndSyncLoan(amt)
                                        },
                                        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                        modifier = Modifier.testTag("home_project_cost_preset_${amt.toLong()}")
                                    )
                                }
                            }
                        }
                    }

                    // Promoter Margin % Selector
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (input.loanType == LoanType.OD_CC) {
                                    "Promoter WC Margin % (Auto-Included)"
                                } else {
                                    "Promoter Margin % (Deducted from Project Cost)"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(10.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = FormatUtils.formatPercent(input.promoterContributionPct, 0),
                                    style = LedgerNumberStyle.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HomeMarginPresets.forEach { pct ->
                                val selected = abs(input.promoterContributionPct - pct) < 0.1
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        focusManager.clearFocus()
                                        viewModel.updatePromoterMarginPct(pct)
                                    },
                                    label = {
                                        Text(
                                            text = "${pct.toInt()}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.secondary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onSecondary
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("home_margin_preset_${pct.toInt()}")
                                )
                            }
                        }
                    }

                    // Loan Amount / Working Capital Limit Required
                    val parsedHomeLoan = loanAmountText.toDoubleOrNull()
                    val homeLoanInvalid = loanAmountText.isNotBlank() && (parsedHomeLoan == null || parsedHomeLoan < 10_000.0)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumericInputField(
                            label = when (input.loanType) {
                                LoanType.OD_CC -> "Working Capital Limit Required (₹)"
                                LoanType.TERM_LOAN -> "Term Loan Amount — Project Cost Minus Margin (₹)"
                                LoanType.BOTH -> "Total Composite Bank Loan & Limit (₹)"
                            },
                            valueText = loanAmountText,
                            onValueChange = { txt ->
                                loanAmountText = txt
                                val parsed = txt.toDoubleOrNull()
                                if (parsed != null && parsed >= 10_000.0) {
                                    viewModel.updateLoanAmountDirectly(parsed)
                                }
                            },
                            prefix = "₹ ",
                            placeholder = "1000000",
                            isError = homeLoanInvalid,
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
                                homeLoanInvalid -> "Enter at least ₹10,000 for valid bank loan modeling"
                                input.loanType == LoanType.OD_CC -> "Full bank limit: ${FormatUtils.formatInr(report.meansOfFinance.proposedOdCcLimit)} (Margin ${FormatUtils.formatInr(report.projectCost.workingCapitalMargin)} auto-added on top)"
                                input.loanType == LoanType.TERM_LOAN -> "Editable Loan: ${FormatUtils.formatInr(report.meansOfFinance.proposedTermLoan)} (${FormatUtils.formatInrCompact(report.projectCost.totalProjectCost)} − ${FormatUtils.formatInrCompact(report.meansOfFinance.promoterContribution)} margin)"
                                else -> "Term Loan: ${FormatUtils.formatInrCompact(report.meansOfFinance.proposedTermLoan)} + OD/CC Limit: ${FormatUtils.formatInrCompact(report.meansOfFinance.proposedOdCcLimit)}"
                            },
                            testTagName = "home_loan_amount_input",
                            modifier = Modifier.onFocusChanged { isLoanAmountFocused = it.isFocused }
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HomeLoanAmountPresets.forEach { (amt, label) ->
                                val selected = abs(input.loanAmountRequired - amt) < 1.0
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        focusManager.clearFocus()
                                        loanAmountText = amt.toLong().toString()
                                        viewModel.updateLoanAmountDirectly(amt)
                                    },
                                    label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                    modifier = Modifier.testTag("home_loan_preset_${amt.toLong()}")
                                )
                            }
                        }
                    }

                    // Composite Loan Editable Term Loan (TL) & OD/CC Breakdown
                    AnimatedVisibility(
                        visible = input.loanType == LoanType.BOTH,
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        val parsedTl = compositeTlText.toDoubleOrNull()
                        val tlInvalid = compositeTlText.isNotBlank() && (parsedTl == null || parsedTl < 1_000.0)
                        val parsedOd = compositeOdText.toDoubleOrNull()
                        val odInvalid = compositeOdText.isNotBlank() && (parsedOd == null || parsedOd < 1_000.0)
                        val tlPctDisplay = input.termLoanSplitPct.roundToInt()
                        val odPctDisplay = (100 - tlPctDisplay).coerceIn(1, 99)

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_composite_split_card")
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
                                        text = "Composite Loan Split (Editable TL & OD/CC)",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "TL $tlPctDisplay% / OD $odPctDisplay%",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                NumericInputField(
                                    label = "Term Loan (TL) Amount (₹)",
                                    valueText = compositeTlText,
                                    onValueChange = { txt ->
                                        compositeTlText = txt
                                        val parsed = txt.toDoubleOrNull()
                                        if (parsed != null && parsed >= 1_000.0) {
                                            viewModel.updateCompositeTermLoanAmount(parsed)
                                        }
                                    },
                                    prefix = "₹ ",
                                    placeholder = "700000",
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
                                        "Enter at least ₹1,000 for Term Loan component"
                                    } else {
                                        "Edit exact Term Loan (TL) • OD/CC auto-balances or expands total"
                                    },
                                    testTagName = "home_composite_tl_input",
                                    modifier = Modifier.onFocusChanged { isCompositeTlFocused = it.isFocused }
                                )

                                NumericInputField(
                                    label = "OD / CC Working Capital Limit (₹)",
                                    valueText = compositeOdText,
                                    onValueChange = { txt ->
                                        compositeOdText = txt
                                        val parsed = txt.toDoubleOrNull()
                                        if (parsed != null && parsed >= 1_000.0) {
                                            viewModel.updateCompositeOdCcAmount(parsed)
                                        }
                                    },
                                    prefix = "₹ ",
                                    placeholder = "300000",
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
                                        "Edit exact OD/CC limit • Total Bank Finance = TL + OD/CC"
                                    },
                                    testTagName = "home_composite_od_input",
                                    modifier = Modifier.onFocusChanged { isCompositeOdFocused = it.isFocused }
                                )

                                Slider(
                                    value = input.termLoanSplitPct.coerceIn(10.0, 90.0).toFloat(),
                                    onValueChange = { v ->
                                        focusManager.clearFocus()
                                        viewModel.updateCompositeSplitPct(v.roundToInt().toDouble())
                                    },
                                    valueRange = 10f..90f,
                                    modifier = Modifier.testTag("home_composite_split_slider")
                                )
                            }
                        }
                    }

                    // Live Capital Structure Math Card (Term Loan vs Working Capital Limit)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_capital_breakdown_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (input.loanType == LoanType.OD_CC) {
                                Text(
                                    text = "Working Capital Limit Structure (Margin Excluded from Limit)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                BreakdownRow(
                                    label = "Max Bank Finance (Demanded Limit)",
                                    value = FormatUtils.formatInr(report.meansOfFinance.proposedOdCcLimit),
                                    emphasized = true
                                )
                                BreakdownRow(
                                    label = "+ Auto Promoter WC Margin (${FormatUtils.formatPercent(input.promoterContributionPct, 0)})",
                                    value = FormatUtils.formatInr(report.projectCost.workingCapitalMargin),
                                    emphasized = false
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                BreakdownRow(
                                    label = "= Total Working Capital Requirement",
                                    value = FormatUtils.formatInr(report.projectCost.estimatedTotalWorkingCapital),
                                    emphasized = true
                                )
                            } else {
                                Text(
                                    text = if (input.loanType == LoanType.TERM_LOAN) {
                                        "Term Loan Structure (Loan = Project Cost − Margin)"
                                    } else {
                                        "Composite Facility Structure (TL + OD/CC Limit)"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                BreakdownRow(
                                    label = "Total Project Cost (Incl. Margin)",
                                    value = FormatUtils.formatInr(report.projectCost.totalProjectCost),
                                    emphasized = false
                                )
                                BreakdownRow(
                                    label = "− Promoter Margin (${FormatUtils.formatPercent(report.meansOfFinance.promoterContributionPct, 1)})",
                                    value = FormatUtils.formatInr(report.meansOfFinance.promoterContribution),
                                    emphasized = false
                                )
                                if (input.loanType == LoanType.BOTH) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    BreakdownRow(
                                        label = "Proposed Term Loan (TL)",
                                        value = FormatUtils.formatInr(report.meansOfFinance.proposedTermLoan),
                                        emphasized = false
                                    )
                                    BreakdownRow(
                                        label = "Proposed OD / CC Limit",
                                        value = FormatUtils.formatInr(report.meansOfFinance.proposedOdCcLimit),
                                        emphasized = false
                                    )
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                BreakdownRow(
                                    label = if (input.loanType == LoanType.TERM_LOAN) "= Proposed Term Loan" else "= Total Bank Finance",
                                    value = FormatUtils.formatInr(report.meansOfFinance.totalBankExposure),
                                    emphasized = true
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Loan Tenure (2 to 10 years, 5Y default)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Loan Tenure (Years)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "${input.loanTenureYears} Years (${input.loanTenureYears * 12} Months)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            HomeTenureOptions.forEach { yrs ->
                                val selected = input.loanTenureYears == yrs
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.updateLoanTenureYears(yrs, showFeedback = false) },
                                    label = {
                                        Text(
                                            text = if (yrs == 5) "5 Yrs (Default)" else "$yrs Yrs",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier.testTag("home_tenure_chip_$yrs")
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Interest Rate (% p.a.)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumericInputField(
                            label = "Interest Rate (% p.a.)",
                            valueText = interestRateText,
                            onValueChange = { txt ->
                                interestRateText = txt
                                val parsed = txt.toDoubleOrNull()
                                if (parsed != null && parsed in 1.0..36.0) {
                                    viewModel.updateInput {
                                        it.copy(
                                            useDefaultInterestRate = false,
                                            manualInterestRate = parsed,
                                            manualOdInterestRate = parsed
                                        )
                                    }
                                }
                            },
                            suffix = "% p.a.",
                            placeholder = "11.25",
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Percent,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            supportingText = "Effective rate applied: ${FormatUtils.formatPercent(effectiveRatePct, 2)} p.a.",
                            testTagName = "home_interest_rate_input",
                            modifier = Modifier.onFocusChanged { isInterestRateFocused = it.isFocused }
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HomeInterestRatePresets.forEach { rate ->
                                val selected = abs(effectiveRatePct - rate) < 0.05
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        interestRateText = FormatUtils.formatDecimal(rate)
                                        viewModel.updateInput {
                                            it.copy(
                                                useDefaultInterestRate = false,
                                                manualInterestRate = rate,
                                                manualOdInterestRate = rate
                                            )
                                        }
                                    },
                                    label = { Text("${FormatUtils.formatPercent(rate, 2)}", style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("home_rate_preset_${(rate * 100).toInt()}")
                                )
                            }
                        }
                    }

                    // Live Financial Preview Strip
                    val boldLedgerStyle = remember { LedgerNumberStyle.copy(fontWeight = FontWeight.Bold) }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.Start
                            ) {
                                Text(
                                    text = if (input.loanType == LoanType.OD_CC) "EST. MONTHLY INT." else "EST. MONTHLY EMI",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (input.loanType == LoanType.OD_CC) {
                                        FormatUtils.formatInr(
                                            (report.meansOfFinance.assumedOdCcUtilized * report.effectiveOdRate / 100.0) / 12.0
                                        )
                                    } else {
                                        FormatUtils.formatInr(liveEmiSummary?.monthlyEmi ?: 0.0)
                                    },
                                    style = boldLedgerStyle,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "PROJECT COST",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = FormatUtils.formatInrCompact(report.projectCost.totalProjectCost),
                                    style = boldLedgerStyle,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.End
                            ) {
                                Text(
                                    text = "AVG DSCR",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = report.averageDscr?.let { FormatUtils.formatRatio(it) } ?: "OD/CC",
                                    style = boldLedgerStyle,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. Action Deck: Generate & View Project Report
        item(key = "home_action_deck") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onGenerateReport,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("home_generate_report_button")
                ) {
                    Text(
                        text = "Generate & View Project Report",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                }

                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun QuickHomeHeroCard(
    firmName: String,
    industryName: String,
    schemeName: String,
    loanAmount: Double,
    tenureYears: Int,
    interestRatePct: Double,
    monthlyEmi: Double,
    isOdOnly: Boolean
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(164.dp)
            .clip(RoundedCornerShape(20.dp))
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_report_banner_1796228198133),
            contentDescription = "Project Report Pro financial desk backdrop",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xEE081B33),
                            Color(0xCC0D2B4E),
                            Color(0x990D6E52)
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
                horizontalArrangement = Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color(0x33F2CA63),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(0.5.dp, Color(0x99F2CA63))
                ) {
                    Text(
                        text = "${industryName.uppercase()} • $schemeName",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFDE68A),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = firmName,
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Bank Project Reports | CMA Data | Financial Projections",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFDE68A),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isOdOnly) {
                        "${FormatUtils.formatInrCompact(loanAmount)} OD/CC • ${tenureYears}Y Projection • ${FormatUtils.formatPercent(interestRatePct, 2)} p.a."
                    } else {
                        "${FormatUtils.formatInrCompact(loanAmount)} Loan • ${tenureYears} Yrs @ ${FormatUtils.formatPercent(interestRatePct, 2)} • EMI ${FormatUtils.formatInr(monthlyEmi)}/mo"
                    },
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
private fun SectionHeadingRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .padding(8.dp)
                    .size(20.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BreakdownRow(
    label: String,
    value: String,
    emphasized: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = if (emphasized) {
                MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
            } else {
                MaterialTheme.typography.bodySmall
            },
            color = if (emphasized) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            style = LedgerNumberStyle.copy(
                fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (emphasized) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        )
    }
}




