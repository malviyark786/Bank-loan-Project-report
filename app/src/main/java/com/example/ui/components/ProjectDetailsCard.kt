package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.engine.ProjectDetailsBuilder
import com.example.model.ProjectDetailsInput
import com.example.model.ProjectReportOutput

/**
 * Structured 2-page Project Background Details card displaying:
 * Industry Profile & Rationale, Business Overview & Products/Services,
 * Owner & Business Potential, Location Analysis, Market Potential & Feasibility,
 * Profitability Drivers, Competition & Core Competence, and Future Prospects.
 *
 * Auto-populates dynamically for the active industry & financials
 * and can be customized via [ProjectDetailsEditorDialog].
 */
@Composable
fun ProjectDetailsCard(
    report: ProjectReportOutput,
    onEditClick: () -> Unit,
    initiallyExpanded: Boolean = true,
    modifier: Modifier = Modifier
) {
    val narrative = remember(report) { ProjectDetailsBuilder.build(report) }
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    val hasCustom = report.input.projectDetails.hasCustomEntries

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("project_details_card")
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(start = 14.dp, top = 10.dp, end = 6.dp, bottom = 10.dp)
                    .testTag("project_details_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Insights,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Project Background Details",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (hasCustom) {
                                "Customized • Full 2-page background included in PDF"
                            } else {
                                "Full 2-page background for ${report.template.name} • Tap Edit to customize"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onEditClick,
                    modifier = Modifier.testTag("edit_project_details_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit project background details",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse project background details" else "Expand project background details",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    narrative.pillars.forEach { pillar ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("project_detail_pillar_${pillar.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = pillar.badge,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        text = pillar.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Text(
                                    text = pillar.summary,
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
 * Compact launcher banner for InputScreen to view/edit Project Background Details alongside Cover & KYC.
 */
@Composable
fun ProjectDetailsLauncherRow(
    hasCustomEntries: Boolean,
    onEditClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onEditClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("input_project_details_launcher")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.Insights,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = "Project Background Details (2 Pages)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (hasCustomEntries) {
                            "Custom background narrative saved • Tap to edit"
                        } else {
                            "Industry profile, owner, location, feasibility, earnings, competition & outlook"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Default.Edit,
                contentDescription = "Edit project background details",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Modal editor dialog for customizing the editable Project Background narrative pillars.
 * Leaving any field blank automatically uses the smart industry-tailored background text.
 */
@Composable
fun ProjectDetailsEditorDialog(
    current: ProjectDetailsInput,
    onSave: (ProjectDetailsInput) -> Unit,
    onDismiss: () -> Unit
) {
    var whyTaken by remember(current) { mutableStateOf(current.whyTakenAndAdvantage) }
    var feasibility by remember(current) { mutableStateOf(current.marketFeasibility) }
    var profitability by remember(current) { mutableStateOf(current.profitabilityDrivers) }
    var competitors by remember(current) { mutableStateOf(current.competitorsAndCompetence) }
    var future by remember(current) { mutableStateOf(current.futureProspects) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.9f)
                .widthIn(max = 640.dp)
                .testTag("project_details_editor_dialog"),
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Edit Project Background Details",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Leave any box blank to keep auto-generated background text",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("project_details_close_btn")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Close editor")
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = whyTaken,
                        onValueChange = { whyTaken = it },
                        label = { Text("1. Industry Profile, Why Taken & Advantages") },
                        placeholder = { Text("Auto-generated from industry, location & capital structure") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_why_taken")
                    )
                    OutlinedTextField(
                        value = feasibility,
                        onValueChange = { feasibility = it },
                        label = { Text("2. Market Potential & Feasibility") },
                        placeholder = { Text("Auto-generated catchment demand, utilities & break-even feasibility") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_market_feasibility")
                    )
                    OutlinedTextField(
                        value = profitability,
                        onValueChange = { profitability = it },
                        label = { Text("3. Chances & Reasons for Making Money") },
                        placeholder = { Text("Auto-generated margin drivers, repeat demand & PAT growth") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_profitability_drivers")
                    )
                    OutlinedTextField(
                        value = competitors,
                        onValueChange = { competitors = it },
                        label = { Text("4. Competition & Core Competence") },
                        placeholder = { Text("Auto-generated competitor landscape & key competitive edge") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_competitors_competence")
                    )
                    OutlinedTextField(
                        value = future,
                        onValueChange = { future = it },
                        label = { Text("5. Future Prospects & Growth Roadmap") },
                        placeholder = { Text("Auto-generated 3–5 year expansion & industry outlook") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_future_prospects")
                    )

                    TextButton(
                        onClick = {
                            whyTaken = ""
                            feasibility = ""
                            profitability = ""
                            competitors = ""
                            future = ""
                        },
                        modifier = Modifier.testTag("reset_project_details_btn")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reset All to Auto-Generated Text")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            onSave(
                                ProjectDetailsInput(
                                    whyTakenAndAdvantage = whyTaken.trim(),
                                    marketFeasibility = feasibility.trim(),
                                    profitabilityDrivers = profitability.trim(),
                                    competitorsAndCompetence = competitors.trim(),
                                    futureProspects = future.trim()
                                )
                            )
                        },
                        modifier = Modifier
                            .weight(1.4f)
                            .height(48.dp)
                            .testTag("save_project_details_btn")
                    ) {
                        Text("Save Details", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
