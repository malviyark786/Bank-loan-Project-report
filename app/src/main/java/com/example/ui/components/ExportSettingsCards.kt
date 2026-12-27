package com.example.ui.components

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.IndustryTemplateLibrary
import com.example.engine.FormatUtils
import com.example.model.ConsultantProfile
import com.example.ui.theme.LedgerNumberStyle
import com.example.viewmodel.LoanReportUiState
import com.example.viewmodel.LoanReportViewModel
import java.io.File

@Composable
fun AccountAdminCard(
    state: LoanReportUiState,
    onOpenAdmin: () -> Unit,
    onOpenLoyalty: () -> Unit = {},
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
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

            OutlinedButton(
                onClick = onOpenLoyalty,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("account_open_loyalty_button")
            ) {
                Icon(Icons.Default.WorkspacePremium, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Project Pro Loyalty Membership & Referrals")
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
                    Text("Open Admin Panel")
                }
            }
        }
    }
}

@Composable
fun ConsultantBrandingCard(
    profile: ConsultantProfile,
    onPickLogo: () -> Unit,
    onRemoveLogo: () -> Unit,
    onOpenSignaturePad: () -> Unit,
    onClearSignature: () -> Unit,
    onSaveProfile: (ConsultantProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    var consultantName by remember(profile.consultantName) { mutableStateOf(profile.consultantName) }
    var firmName by remember(profile.firmName) { mutableStateOf(profile.firmName) }
    var qualification by remember(profile.qualification) { mutableStateOf(profile.qualification) }
    var phone by remember(profile.phone) { mutableStateOf(profile.phone) }
    var email by remember(profile.email) { mutableStateOf(profile.email) }
    var address by remember(profile.officeAddress) { mutableStateOf(profile.officeAddress) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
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
                        text = "Displayed on PDF Cover Page & Report Footer",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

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
                        TextButton(onClick = onRemoveLogo) {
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
                            .clickable { onOpenSignaturePad() }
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
                        TextButton(onClick = onClearSignature) {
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
                label = { Text("Consultancy / Advisory Firm Name") },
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
                    onSaveProfile(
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
}

@Composable
fun IndustryDefaultRatesCard(
    state: LoanReportUiState,
    viewModel: LoanReportViewModel,
    modifier: Modifier = Modifier
) {
    var showRateConfig by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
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
                        Text(
                            "Customize indicative TL & OD/CC rates across all 17 templates",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = if (showRateConfig) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (showRateConfig) "Collapse rates" else "Expand rates"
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
                        Text(
                            "Indicative modeling rates (editable)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
