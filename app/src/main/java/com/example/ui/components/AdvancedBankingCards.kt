package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.BankabilityAutoTuner
import com.example.engine.FormatUtils
import com.example.model.CompactPdfSection
import com.example.model.HistoricalYearInput
import com.example.model.HistoricalYearSnapshot
import com.example.model.ProjectInput
import com.example.model.ProjectReportOutput
import com.example.model.SubsidyBeneficiaryCategory
import com.example.model.SubsidyBreakdown
import com.example.model.SubsidySchemeType
import com.example.ui.theme.LedgerNumberStyle
import kotlin.math.ceil
import kotlin.math.max

/**
 * One-tap Bankability Auto-Tuner Banner.
 * Shows current credit-norm health (DSCR, Current Ratio, TOL/TNW) and lets the user
 * optimize tenure, moratorium, working capital days, and overheads in 1 tap.
 */
@Composable
fun BankabilityAutoTuneBanner(
    report: ProjectReportOutput,
    onAutoTune: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isOptimal = remember(report) { BankabilityAutoTuner.isReportOptimal(report) }
    val containerColor = if (isOptimal) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
    }
    val borderColor = if (isOptimal) {
        MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.50f)
    }
    val accentColor = if (isOptimal) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.tertiary
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .testTag("bankability_autotune_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (isOptimal) Icons.Default.CheckCircle else Icons.Default.AutoFixHigh,
                contentDescription = if (isOptimal) "Bank-ready credit ratios" else "Auto-tune bankability",
                tint = accentColor,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isOptimal) "Bank-Ready Ratios Verified" else "Boost Bank Approval Ratios",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val dscrTxt = report.averageDscr?.let { "DSCR ${FormatUtils.formatRatio(it)}" } ?: "WC Facility"
                val crTxt = "CR ${FormatUtils.formatRatio(report.averageCurrentRatio)}"
                val tolTxt = "TOL/TNW ${FormatUtils.formatRatio(report.averageTolTnw)}"
                Text(
                    text = if (isOptimal) {
                        "$dscrTxt • $crTxt • $tolTxt — meets MSME bank norms"
                    } else {
                        "$dscrTxt • $crTxt • $tolTxt — auto-tune tenure, WC & margin"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!isOptimal) {
                Button(
                    onClick = onAutoTune,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.testTag("auto_tune_bankability_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoFixHigh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Auto-Tune", maxLines = 1)
                }
            }
        }
    }
}

/**
 * PMEGP / CMEGP Subsidy & 3-Year TDR Margin Lock-In Selector Card.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubsidyPresetCard(
    input: ProjectInput,
    subsidyBreakdown: SubsidyBreakdown?,
    onSelectScheme: (SubsidySchemeType, SubsidyBeneficiaryCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeConfig = input.subsidyConfig
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("subsidy_preset_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AccountBalance,
                    contentDescription = "Government Subsidy",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PMEGP / CMEGP Subsidy & 3-Yr Lock-In",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Auto-sets 15%–35% margin money subsidy, 5%–10% promoter margin & zero-interest TDR offset",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SubsidySchemeType.entries.forEach { scheme ->
                    val selected = activeConfig.scheme == scheme
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectScheme(scheme, activeConfig.category) },
                        label = { Text(scheme.displayName) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.testTag("subsidy_scheme_${scheme.name.lowercase()}")
                    )
                }
            }

            AnimatedVisibility(
                visible = activeConfig.isActive,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Beneficiary Category & Location Preset",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SubsidyBeneficiaryCategory.entries.forEach { cat ->
                            val selected = activeConfig.category == cat
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectScheme(activeConfig.scheme, cat) },
                                label = { Text(cat.shortLabel) },
                                modifier = Modifier.testTag("subsidy_cat_${cat.name.lowercase()}")
                            )
                        }
                    }

                    if (subsidyBreakdown != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.30f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${subsidyBreakdown.scheme.displayName} Subsidy (${subsidyBreakdown.subsidyPct.toInt()}%)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = FormatUtils.formatInr(subsidyBreakdown.subsidyAmount),
                                        style = LedgerNumberStyle,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "3-Yr TDR Interest Saved",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = FormatUtils.formatInr(subsidyBreakdown.interestSavedDuringLockIn),
                                        style = LedgerNumberStyle,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Net Loan After Yr-3 Adjustment",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = FormatUtils.formatInr(subsidyBreakdown.effectiveNetLoanAfterAdjustment),
                                        style = LedgerNumberStyle,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Text(
                                    text = subsidyBreakdown.schemeCeilingNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 2-Year Historical Actual / Provisional Financials Card (auto-prefilled with editable overrides).
 */
@Composable
fun HistoricalActualsCard(
    input: ProjectInput,
    snapshots: List<HistoricalYearSnapshot>,
    resetVersion: Int,
    onToggle: (Boolean) -> Unit,
    onUpdateYear: (Int, (HistoricalYearInput) -> HistoricalYearInput) -> Unit,
    onResetPrefill: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("historical_actuals_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = "Historical Financials",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "2-Year Historical Financials",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (input.includeHistoricalYears) {
                                "FY-2 Actual & FY-1 Provisional shown before Year 1 in P&L & CMA"
                            } else {
                                "Enable for existing businesses (auto-prefills past 2 years)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = input.includeHistoricalYears,
                    onCheckedChange = { enabled ->
                        onToggle(enabled)
                        if (enabled) expanded = true
                    },
                    modifier = Modifier.testTag("toggle_historical_years_switch")
                )
            }

            AnimatedVisibility(
                visible = input.includeHistoricalYears,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { expanded = !expanded },
                            modifier = Modifier.testTag("expand_historical_overrides_button")
                        ) {
                            Icon(
                                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (expanded) "Hide Editable Overrides" else "Edit FY-2 & FY-1 Figures")
                        }
                        TextButton(
                            onClick = onResetPrefill,
                            modifier = Modifier.testTag("reset_historical_prefill_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Auto-Prefill")
                        }
                    }

                    if (snapshots.isNotEmpty() && !expanded) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            snapshots.forEach { snap ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = snap.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "Sales ${FormatUtils.formatInrCompact(snap.pnl.grossSales)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "PAT ${FormatUtils.formatInrCompact(snap.pnl.profitAfterTax)} • TNW ${FormatUtils.formatInrCompact(snap.balanceSheet.netWorth)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = expanded) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            input.historicalYearOverrides.forEachIndexed { idx, h ->
                                HistoricalYearEditorBlock(
                                    index = idx,
                                    yearInput = h,
                                    resetVersion = resetVersion,
                                    onUpdate = { transform -> onUpdateYear(idx, transform) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoricalYearEditorBlock(
    index: Int,
    yearInput: HistoricalYearInput,
    resetVersion: Int,
    onUpdate: ((HistoricalYearInput) -> HistoricalYearInput) -> Unit
) {
    var salesText by remember(index, resetVersion) { mutableStateOf(yearInput.grossSales.toLong().toString()) }
    var rmText by remember(index, resetVersion) { mutableStateOf(yearInput.rawMaterialCost.toLong().toString()) }
    var opexText by remember(index, resetVersion) { mutableStateOf(yearInput.operatingExpenses.toLong().toString()) }
    var tnwText by remember(index, resetVersion) { mutableStateOf(yearInput.netWorth.toLong().toString()) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "${yearInput.label} — Editable Override (₹)",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = salesText,
                    onValueChange = { raw ->
                        salesText = raw.filter { it.isDigit() }
                        salesText.toDoubleOrNull()?.let { v -> onUpdate { it.copy(grossSales = v) } }
                    },
                    label = { Text("Gross Sales") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hist_${index}_sales_input")
                )
                OutlinedTextField(
                    value = rmText,
                    onValueChange = { raw ->
                        rmText = raw.filter { it.isDigit() }
                        rmText.toDoubleOrNull()?.let { v -> onUpdate { it.copy(rawMaterialCost = v) } }
                    },
                    label = { Text("RM / COGS") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hist_${index}_rm_input")
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = opexText,
                    onValueChange = { raw ->
                        opexText = raw.filter { it.isDigit() }
                        opexText.toDoubleOrNull()?.let { v -> onUpdate { it.copy(operatingExpenses = v) } }
                    },
                    label = { Text("Operating Exp.") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hist_${index}_opex_input")
                )
                OutlinedTextField(
                    value = tnwText,
                    onValueChange = { raw ->
                        tnwText = raw.filter { it.isDigit() }
                        tnwText.toDoubleOrNull()?.let { v -> onUpdate { it.copy(netWorth = v) } }
                    },
                    label = { Text("Net Worth (TNW)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hist_${index}_tnw_input")
                )
            }
        }
    }
}

/**
 * Compact 12-Section PDF Customization Card.
 * Lets the user toggle optional sections on/off with live estimated page count.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PdfSectionToggleCard(
    disabledSections: Set<String>,
    onToggleSection: (String) -> Unit,
    onResetAll: () -> Unit,
    initiallyExpanded: Boolean = false,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val enabledCount = CompactPdfSection.entries.count { it.isEssential || it.id !in disabledSections }
    val estPages = remember(disabledSections) {
        val raw = CompactPdfSection.entries
            .filter { it.isEssential || it.id !in disabledSections }
            .sumOf { it.estPages }
        max(4, ceil(raw).toInt())
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("pdf_section_toggle_card")
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(14.dp)
                    .testTag("pdf_sections_expand_toggle"),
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
                        contentDescription = "Customize PDF Sections",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Compact PDF Sections ($enabledCount/12)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Est. ~$estPages pages • Toggle optional sections before preview/export",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse PDF sections" else "Expand PDF sections"
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CompactPdfSection.entries.forEach { sec ->
                            val isEnabled = sec.isEssential || sec.id !in disabledSections
                            FilterChip(
                                selected = isEnabled,
                                onClick = { onToggleSection(sec.id) },
                                enabled = !sec.isEssential,
                                label = {
                                    Text(
                                        text = "${sec.number}. ${sec.title}",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag("pdf_sec_chip_${sec.id}")
                            )
                        }
                    }
                    if (disabledSections.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = onResetAll,
                                modifier = Modifier.testTag("reset_pdf_sections_button")
                            ) {
                                Text("Enable All 12 Sections")
                            }
                        }
                    }
                }
            }
        }
    }
}
