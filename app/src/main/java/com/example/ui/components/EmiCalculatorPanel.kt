package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.engine.EmiAmortizationYear
import com.example.engine.EmiCalculationResult
import com.example.engine.EmiCalculatorEngine
import com.example.engine.FormatUtils
import com.example.model.ProjectReportOutput
import com.example.ui.theme.LedgerNumberStyle
import kotlin.math.max
import kotlin.math.round
import kotlin.math.roundToInt

private val MoratoriumOptions = listOf(0, 3, 6, 12)

/**
 * Compact launcher card for InputScreen that previews current monthly EMI
 * and opens the simple EMI Calculator dialog.
 */
@Composable
fun EmiQuickLauncherCard(
    report: ProjectReportOutput,
    onOpenCalculator: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activePrincipal = remember(report.input.loanAmountRequired) {
        report.input.loanAmountRequired.coerceAtLeast(10_000.0)
    }
    val previewEmi = remember(
        activePrincipal,
        report.effectiveTermLoanRate,
        report.input.loanTenureYears,
        report.input.moratoriumMonths
    ) {
        EmiCalculatorEngine.calculate(
            principal = activePrincipal,
            annualRatePct = report.effectiveTermLoanRate,
            tenureYears = report.input.loanTenureYears,
            moratoriumMonths = report.input.moratoriumMonths
        )
    }

    Surface(
        onClick = onOpenCalculator,
        modifier = modifier
            .fillMaxWidth()
            .testTag("emi_launcher_card"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        imageVector = Icons.Filled.Calculate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(20.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "EMI Calculator",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${FormatUtils.formatInr(previewEmi.monthlyEmi)}/mo • ${FormatUtils.formatPercent(previewEmi.annualRatePct)} • ${previewEmi.tenureYears} Yrs",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onOpenCalculator,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("open_emi_calculator_btn")
            ) {
                Text("Calculate")
            }
        }
    }
}

/**
 * Clean modal dialog wrapper around [EmiCalculatorPanel] for quick access from InputScreen.
 */
@Composable
fun EmiCalculatorDialog(
    report: ProjectReportOutput,
    onApplyToProject: (principal: Double, annualRatePct: Double, tenureYears: Int, moratoriumMonths: Int) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.9f)
                .widthIn(max = 600.dp)
                .testTag("emi_calculator_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, top = 8.dp, end = 6.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "EMI Calculator",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("emi_dialog_close_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Close EMI calculator"
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    EmiCalculatorPanel(
                        report = report,
                        onApplyToProject = { p, r, y, m ->
                            onApplyToProject(p, r, y, m)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}

/**
 * Simple, clean EMI Calculator panel with live Monthly EMI summary,
 * 3 primary controls (Loan Amount, Interest Rate, Tenure) + optional Moratorium,
 * collapsible yearly schedule, and 1-tap Apply to Project.
 */
@Composable
fun EmiCalculatorPanel(
    report: ProjectReportOutput,
    onApplyToProject: (principal: Double, annualRatePct: Double, tenureYears: Int, moratoriumMonths: Int) -> Unit,
    modifier: Modifier = Modifier,
    presetVersion: Int = 0,
    presetPrincipal: Double? = null,
    presetRatePct: Double? = null,
    presetTenureYears: Int? = null,
    presetMoratoriumMonths: Int? = null,
    onApplyAndGenerateReport: ((principal: Double, annualRatePct: Double, tenureYears: Int, moratoriumMonths: Int) -> Unit)? = null
) {
    val seedPrincipal = (presetPrincipal ?: report.input.loanAmountRequired).coerceAtLeast(10_000.0)
    val seedRate = (presetRatePct ?: report.effectiveTermLoanRate).coerceIn(1.0, 36.0)
    val seedTenure = (presetTenureYears ?: report.input.loanTenureYears).coerceIn(1, 20)
    val seedMoratorium = (presetMoratoriumMonths ?: report.input.moratoriumMonths).coerceIn(0, 12)

    var principal by remember(seedPrincipal, presetVersion) { mutableDoubleStateOf(seedPrincipal) }
    var principalText by remember(seedPrincipal, presetVersion) { mutableStateOf(seedPrincipal.toLong().toString()) }

    var annualRate by remember(seedRate, presetVersion) { mutableDoubleStateOf(seedRate) }
    var rateText by remember(seedRate, presetVersion) { mutableStateOf(FormatUtils.formatDecimal(seedRate)) }

    var tenureYears by remember(seedTenure, presetVersion) { mutableIntStateOf(seedTenure) }
    var moratoriumMonths by remember(seedMoratorium, presetVersion) { mutableIntStateOf(seedMoratorium) }
    var showSchedule by remember { mutableStateOf(false) }

    val result = remember(principal, annualRate, tenureYears, moratoriumMonths) {
        EmiCalculatorEngine.calculate(
            principal = principal,
            annualRatePct = annualRate,
            tenureYears = tenureYears,
            moratoriumMonths = moratoriumMonths
        )
    }

    val sliderMaxPrincipal = remember(principal) {
        max(1_00_00_000.0, ((principal / 50_00_000.0).toInt() + 1) * 50_00_000.0).toFloat()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 720.dp)
            .testTag("emi_calculator_panel"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Clean Live Monthly EMI Result Card
        SimpleEmiSummaryCard(result = result)

        // 2. Clean Loan Inputs Card (Amount, Rate, Tenure, optional Moratorium)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Loan Amount
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(
                        value = principalText,
                        onValueChange = { raw ->
                            val cleaned = raw.filter { it.isDigit() }
                            principalText = cleaned
                            val parsed = cleaned.toDoubleOrNull()
                            if (parsed != null && parsed >= 10_000.0) {
                                principal = parsed.coerceAtMost(50_00_00_000.0)
                            }
                        },
                        label = { Text("Loan Amount") },
                        prefix = { Text("₹ ") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("emi_principal_input")
                    )
                    Slider(
                        value = principal.toFloat().coerceIn(50_000f, sliderMaxPrincipal),
                        onValueChange = { v ->
                            val snapped = (round(v / 50_000f) * 50_000.0).coerceAtLeast(50_000.0)
                            principal = snapped
                            principalText = snapped.toLong().toString()
                        },
                        valueRange = 50_000f..sliderMaxPrincipal,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("emi_principal_slider")
                    )
                }

                // Interest Rate
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(
                        value = rateText,
                        onValueChange = { raw ->
                            val cleaned = raw.filter { it.isDigit() || it == '.' }
                            if (cleaned.count { it == '.' } <= 1) {
                                rateText = cleaned
                                val parsed = cleaned.toDoubleOrNull()
                                if (parsed != null && parsed in 0.0..36.0) {
                                    annualRate = parsed
                                }
                            }
                        },
                        label = { Text("Interest Rate (% p.a.)") },
                        suffix = { Text("%") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("emi_rate_input")
                    )
                    Slider(
                        value = annualRate.toFloat().coerceIn(5f, 24f),
                        onValueChange = { v ->
                            val snapped = (round(v * 4.0) / 4.0).coerceIn(5.0, 24.0)
                            annualRate = snapped
                            rateText = FormatUtils.formatDecimal(snapped)
                        },
                        valueRange = 5f..24f,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.secondary,
                            activeTrackColor = MaterialTheme.colorScheme.secondary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("emi_rate_slider")
                    )
                }

                // Loan Tenure
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Loan Tenure",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "$tenureYears ${if (tenureYears == 1) "Year" else "Years"} (${tenureYears * 12} mo)",
                            style = LedgerNumberStyle,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = tenureYears.toFloat(),
                        onValueChange = { v ->
                            val nextYears = v.roundToInt().coerceIn(1, 20)
                            tenureYears = nextYears
                            val maxMor = max(0, nextYears * 12 - 6).coerceAtMost(12)
                            if (moratoriumMonths > maxMor) moratoriumMonths = maxMor
                        },
                        valueRange = 1f..20f,
                        steps = 18,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("emi_tenure_slider")
                    )
                }

                // Optional Moratorium (single compact row)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Moratorium",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MoratoriumOptions.forEach { m ->
                            val enabled = m <= max(0, tenureYears * 12 - 6)
                            FilterChip(
                                selected = moratoriumMonths == m,
                                enabled = enabled,
                                onClick = { moratoriumMonths = m },
                                label = { Text(if (m == 0) "None" else "${m}M", style = MaterialTheme.typography.labelMedium) },
                                modifier = Modifier.testTag("emi_moratorium_chip_$m")
                            )
                        }
                    }
                }
            }
        }

        // 3. Collapsible Yearly Breakdown (collapsed by default for simplicity)
        SimpleYearlyScheduleCard(
            yearlyRows = result.yearlySchedule,
            expanded = showSchedule,
            onToggleExpand = { showSchedule = !showSchedule }
        )

        // 4. Clean Action Buttons
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = { onApplyToProject(principal, annualRate, tenureYears, moratoriumMonths) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("emi_apply_to_project_btn")
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Apply to Project", fontWeight = FontWeight.Bold)
            }

            if (onApplyAndGenerateReport != null) {
                TextButton(
                    onClick = { onApplyAndGenerateReport(principal, annualRate, tenureYears, moratoriumMonths) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("emi_apply_and_open_report_btn")
                ) {
                    Text("Apply & Open Report")
                }
            }
        }
    }
}

@Composable
private fun SimpleEmiSummaryCard(result: EmiCalculationResult) {
    val principalWeight = (result.principalSharePct / 100.0).toFloat().coerceIn(0.05f, 0.95f)
    val interestWeight = (1f - principalWeight).coerceAtLeast(0.05f)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("emi_hero_summary_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Monthly EMI",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = FormatUtils.formatInr(result.monthlyEmi),
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("emi_monthly_value")
                )
                if (result.moratoriumMonths > 0) {
                    Text(
                        text = "${result.repaymentMonths} EMIs • Grace interest ${FormatUtils.formatInr(result.moratoriumMonthlyInterest)}/mo",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Simple Principal vs Interest split bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(principalWeight)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.primary)
                )
                Box(
                    modifier = Modifier
                        .weight(interestWeight)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.tertiary)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SummaryStat(
                    label = "Principal (${FormatUtils.formatPercent(result.principalSharePct, 0)})",
                    value = FormatUtils.formatInrCompact(result.principal),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                SummaryStat(
                    label = "Interest (${FormatUtils.formatPercent(result.interestSharePct, 0)})",
                    value = FormatUtils.formatInrCompact(result.totalInterest),
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f)
                )
                SummaryStat(
                    label = "Total Payable",
                    value = FormatUtils.formatInrCompact(result.totalPayable),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SummaryStat(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = LedgerNumberStyle,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SimpleYearlyScheduleCard(
    yearlyRows: List<EmiAmortizationYear>,
    expanded: Boolean,
    onToggleExpand: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("emi_schedule_toggle"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Yearly Repayment Schedule (${yearlyRows.size} Yrs)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse schedule" else "Expand schedule",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Yr", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.6f))
                        Text("Principal", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.weight(1.1f))
                        Text("Interest", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.weight(1.1f))
                        Text("Balance", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.weight(1.1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    yearlyRows.forEach { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Y${row.year}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(0.6f)
                            )
                            Text(
                                text = FormatUtils.formatInrCompact(row.principalPaid),
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(1.1f)
                            )
                            Text(
                                text = FormatUtils.formatInrCompact(row.interestPaid),
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(1.1f)
                            )
                            Text(
                                text = FormatUtils.formatInrCompact(row.closingBalance),
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.End,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1.1f)
                            )
                        }
                    }
                }
            }
        }
    }
}
