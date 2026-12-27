package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.FormatUtils
import com.example.model.MpbfMethod
import com.example.viewmodel.LoanReportUiState
import com.example.viewmodel.LoanReportViewModel

@Composable
fun AdvancedSettingsContent(
    state: LoanReportUiState,
    viewModel: LoanReportViewModel
) {
    val input = state.input
    val report = state.report

    val syncKey = Triple(input.industryId, state.activeReportId, state.defaultSetupVersion)
    var tenureText by remember(syncKey) { mutableStateOf(input.loanTenureYears.toString()) }
    LaunchedEffect(input.loanTenureYears) {
        val currentParsed = tenureText.toIntOrNull()
        if (currentParsed != input.loanTenureYears) {
            tenureText = input.loanTenureYears.toString()
        }
    }
    var moratoriumText by remember(syncKey) { mutableStateOf(input.moratoriumMonths.toString()) }
    var promoterPctText by remember(syncKey) { mutableStateOf(input.promoterContributionPct.toInt().toString()) }
    LaunchedEffect(input.promoterContributionPct) {
        val parsed = promoterPctText.toDoubleOrNull()
        if (parsed == null || kotlin.math.abs(parsed - input.promoterContributionPct) > 0.1) {
            promoterPctText = input.promoterContributionPct.toInt().toString()
        }
    }
    var customProjCostText by remember(syncKey) {
        mutableStateOf(input.customProjectCostOverride?.toLong()?.toString() ?: "")
    }
    LaunchedEffect(input.customProjectCostOverride) {
        val overrideVal = input.customProjectCostOverride
        val parsed = customProjCostText.toDoubleOrNull()
        if (overrideVal == null && parsed != null) {
            customProjCostText = ""
        } else if (overrideVal != null && (parsed == null || kotlin.math.abs(parsed - overrideVal) > 1.0)) {
            customProjCostText = overrideVal.toLong().toString()
        }
    }
    var customWcText by remember(syncKey) {
        mutableStateOf(input.customWorkingCapitalOverride?.toLong()?.toString() ?: "")
    }
    var customSalesText by remember(syncKey) {
        mutableStateOf(input.estimatedYear1SalesOverride?.toLong()?.toString() ?: "")
    }
    var rawMatText by remember(syncKey) { mutableStateOf(input.rawMaterialPctOfSales.toString()) }
    var staffText by remember(syncKey) { mutableStateOf(input.staffSalaryPctOfSales.toString()) }
    var powerText by remember(syncKey) { mutableStateOf(input.powerUtilitiesPctOfSales.toString()) }
    var rentText by remember(syncKey) { mutableStateOf(input.rentAdminPctOfSales.toString()) }
    var sellingText by remember(syncKey) { mutableStateOf(input.sellingMiscPctOfSales.toString()) }
    var invDaysText by remember(syncKey) { mutableStateOf(input.inventoryDays.toInt().toString()) }
    var recDaysText by remember(syncKey) { mutableStateOf(input.receivableDays.toInt().toString()) }
    var payDaysText by remember(syncKey) { mutableStateOf(input.payableDays.toInt().toString()) }
    var odUtilText by remember(syncKey) { mutableStateOf(input.odUtilizationPct.toInt().toString()) }
    var cap1Text by remember(syncKey) { mutableStateOf(input.capacityYear1Pct.toInt().toString()) }
    var cap5Text by remember(syncKey) { mutableStateOf(input.capacityYear5Pct.toInt().toString()) }
    var exTlBalText by remember(syncKey) { mutableStateOf(if (input.existingLoan.existingTermLoanBalance > 0) input.existingLoan.existingTermLoanBalance.toLong().toString() else "") }
    var exOdLimText by remember(syncKey) { mutableStateOf(if (input.existingLoan.existingOdLimit > 0) input.existingLoan.existingOdLimit.toLong().toString() else "") }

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
                label = "Tenure (2–10 Yrs)",
                valueText = tenureText,
                onValueChange = { t ->
                    tenureText = t
                    t.toIntOrNull()?.let { yrs ->
                        if (yrs in 2..10) {
                            viewModel.updateLoanTenureYears(yrs)
                        }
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
                        viewModel.updatePromoterMarginPct(p)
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
                    viewModel.updateProjectCostAndSyncLoan(t.toDoubleOrNull())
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
                    if (t.isBlank()) {
                        viewModel.updateInput { it.copy(estimatedYear1SalesOverride = null) }
                    } else {
                        t.toDoubleOrNull()?.let { rev ->
                            if (rev >= 50_000.0) {
                                viewModel.updateInput { it.copy(estimatedYear1SalesOverride = rev) }
                            }
                        }
                    }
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
