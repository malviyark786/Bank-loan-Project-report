package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.loyalty.LoyaltyMembershipRecord
import com.example.loyalty.MembershipSettingsRecord
import com.example.loyalty.MembershipStatus
import com.example.ui.screens.MembershipStatusBadge
import com.example.ui.theme.LedgerNumberStyle

@Composable
fun AdminLoyaltyTab(
    settings: MembershipSettingsRecord,
    memberships: List<LoyaltyMembershipRecord>,
    onSaveSettings: (MembershipSettingsRecord) -> Unit,
    onChangeStatus: (LoyaltyMembershipRecord, MembershipStatus, String) -> Unit,
    onEvaluateRenewal: (LoyaltyMembershipRecord) -> Unit
) {
    var taxRateText by remember(settings.taxRatePct) { mutableStateOf(settings.taxRatePct.toString()) }
    var applyDiscountToTaxes by remember(settings.applyDiscountToTaxes) { mutableStateOf(settings.applyDiscountToTaxes) }
    var allowCouponStacking by remember(settings.allowCouponStacking) { mutableStateOf(settings.allowCouponStacking) }
    var referralRewardText by remember(settings.referralRewardInr) { mutableStateOf(settings.referralRewardInr.toLong().toString()) }
    var supportEmail by remember(settings.supportEmail) { mutableStateOf(settings.supportEmail) }
    var supportPhone by remember(settings.supportPhone) { mutableStateOf(settings.supportPhone) }
    var searchQuery by remember { mutableStateOf("") }

    var actionMember by remember { mutableStateOf<LoyaltyMembershipRecord?>(null) }
    var actionTargetStatus by remember { mutableStateOf(MembershipStatus.SUSPENDED) }

    val filteredMembers = remember(memberships, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) memberships
        else memberships.filter {
            it.userEmail.lowercase().contains(q) ||
                it.membershipId.lowercase().contains(q) ||
                it.userId.lowercase().contains(q)
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_loyalty_tab")
    ) {
        item(key = "loyalty_settings_card") {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.WorkspacePremium, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Loyalty Tax, Coupon & Support Policy", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NumericInputField(
                            label = "GST / Tax Rate (%)",
                            valueText = taxRateText,
                            onValueChange = { taxRateText = it },
                            testTagName = "admin_loyalty_tax_rate",
                            modifier = Modifier.weight(1f)
                        )
                        NumericInputField(
                            label = "Referral Reward (₹)",
                            valueText = referralRewardText,
                            onValueChange = { referralRewardText = it },
                            testTagName = "admin_loyalty_ref_reward",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Apply Discount to Taxes", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Keep OFF so discount applies to report fee only", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = applyDiscountToTaxes, onCheckedChange = { applyDiscountToTaxes = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Allow Stacking with Promo Coupons", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Keep OFF to block incompatible coupons", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = allowCouponStacking, onCheckedChange = { allowCouponStacking = it })
                    }
                    OutlinedTextField(
                        value = supportEmail,
                        onValueChange = { supportEmail = it },
                        label = { Text("Dispute Support Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = supportPhone,
                        onValueChange = { supportPhone = it },
                        label = { Text("Dispute Support Phone") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            onSaveSettings(
                                settings.copy(
                                    taxRatePct = taxRateText.toDoubleOrNull()?.coerceIn(0.0, 50.0) ?: settings.taxRatePct,
                                    applyDiscountToTaxes = applyDiscountToTaxes,
                                    allowCouponStacking = allowCouponStacking,
                                    referralRewardInr = referralRewardText.toDoubleOrNull()?.coerceIn(0.0, 50000.0) ?: settings.referralRewardInr,
                                    supportEmail = supportEmail.trim(),
                                    supportPhone = supportPhone.trim()
                                )
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("admin_save_loyalty_settings_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save Loyalty Settings")
                    }
                }
            }
        }

        item(key = "loyalty_members_header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Registered Loyalty Members (${filteredMembers.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search by Email or Membership ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (filteredMembers.isEmpty()) {
            item(key = "loyalty_members_empty") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No customer loyalty records found yet. Memberships automatically appear as customers generate paid live reports.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(filteredMembers, key = { it.userId }) { m ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(m.userEmail.ifBlank { m.userId }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(m.membershipId.ifBlank { "Not Yet Activated" }, style = LedgerNumberStyle, color = MaterialTheme.colorScheme.primary)
                            }
                            MembershipStatusBadge(status = m.statusEnum)
                        }
                        Text(
                            text = "Active Discount: ${m.currentDiscountPct}% • Year Reports: ${m.annualEligibleReportCount} • Lifetime: ${m.lifetimeEligibleReportCount}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (m.statusReason.isNotBlank()) {
                            Text("Note: ${m.statusReason}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (m.statusEnum == MembershipStatus.ACTIVE) {
                                OutlinedButton(
                                    onClick = {
                                        actionMember = m
                                        actionTargetStatus = MembershipStatus.SUSPENDED
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Suspend", style = MaterialTheme.typography.labelSmall, color = Color(0xFFB45309))
                                }
                                OutlinedButton(
                                    onClick = {
                                        actionMember = m
                                        actionTargetStatus = MembershipStatus.REVOKED
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Revoke", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                }
                                OutlinedButton(
                                    onClick = { onEvaluateRenewal(m) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Check Renewal", style = MaterialTheme.typography.labelSmall)
                                }
                            } else if (m.statusEnum == MembershipStatus.SUSPENDED || m.statusEnum == MembershipStatus.REVOKED) {
                                Button(
                                    onClick = {
                                        actionMember = m
                                        actionTargetStatus = MembershipStatus.ACTIVE
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Reinstate Membership", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    actionMember?.let { target ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { actionMember = null },
            title = { Text("${actionTargetStatus.label} Membership") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Account: ${target.userEmail.ifBlank { target.userId }} (${target.membershipId.ifBlank { "No ID" }})",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (actionTargetStatus == MembershipStatus.ACTIVE) {
                            "Reinstating restores active loyalty discounts immediately."
                        } else {
                            "Future loyalty discounts will stop immediately. All past paid reports and transactions are preserved."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Mandatory Reason (min 5 chars)") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onChangeStatus(target, actionTargetStatus, reason.trim())
                        actionMember = null
                    },
                    enabled = reason.trim().length >= 5
                ) {
                    Text("Confirm")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { actionMember = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
