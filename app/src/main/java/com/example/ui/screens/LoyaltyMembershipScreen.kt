package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.loyalty.LoyaltyMembershipEngine
import com.example.loyalty.MembershipProgressSummary
import com.example.loyalty.MembershipStatus
import com.example.loyalty.SlabMilestoneProgress
import com.example.ui.components.KpiMetricTile
import com.example.ui.components.LoyaltyHistoryTab
import com.example.ui.components.LoyaltyNotificationsTab
import com.example.ui.components.LoyaltyReferralsTab
import com.example.ui.theme.LedgerNumberStyle
import com.example.viewmodel.LoanReportUiState
import com.example.viewmodel.LoanReportViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val FinancialBlueDark = Color(0xFF0F2C59)
private val FinancialBlueMid = Color(0xFF1A4B8C)
private val EmeraldGreen = Color(0xFF0E7A53)
private val EmeraldBg = Color(0xFFECFDF5)
private val AmberBg = Color(0xFFFEF3C7)
private val AmberInk = Color(0xFF92400E)
private val CrimsonBg = Color(0xFFFEE2E2)
private val CrimsonInk = Color(0xFF991B1B)

@Composable
fun LoyaltyMembershipScreen(
    state: LoanReportUiState,
    viewModel: LoanReportViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var selectedTab by remember { mutableIntStateOf(0) }
    val unreadNotifs = remember(state.loyaltyNotifications) {
        state.loyaltyNotifications.count { !it.readFlag }
    }
    val tabs = remember(unreadNotifs) {
        listOf(
            "Dashboard",
            "Referrals",
            "History",
            if (unreadNotifs > 0) "Alerts ($unreadNotifs)" else "Alerts"
        )
    }

    val summary = remember(state.loyaltyMembership) {
        LoyaltyMembershipEngine.buildProgressSummary(state.loyaltyMembership)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("loyalty_membership_screen")
    ) {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("loyalty_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Home"
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.membershipSettings.programName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Annual performance discounts • 20% to 32% off",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    MembershipStatusBadge(status = summary.status)
                    Spacer(Modifier.width(8.dp))
                }

                ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
                    tabs.forEachIndexed { idx, label ->
                        Tab(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            text = { Text(label) },
                            modifier = Modifier.testTag("loyalty_tab_$idx")
                        )
                    }
                }
            }
        }

        when (selectedTab) {
            0 -> LoyaltyOverviewTab(
                state = state,
                summary = summary,
                onCopySupport = { msg -> viewModel.showStatusToast(msg) }
            )
            1 -> LoyaltyReferralsTab(
                userAccount = state.userAccount,
                referrals = state.myReferrals,
                settings = state.membershipSettings,
                isRedeeming = state.isRedeemingReferral,
                onRedeemReferralCode = { code -> viewModel.redeemReferralCode(code) },
                onShowMessage = { msg -> viewModel.showStatusToast(msg) }
            )
            2 -> LoyaltyHistoryTab(
                history = state.loyaltyHistory,
                transactions = state.loyaltyReportTransactions
            )
            3 -> LoyaltyNotificationsTab(
                notifications = state.loyaltyNotifications,
                onMarkRead = { id -> viewModel.markLoyaltyNotificationRead(id) },
                onMarkAllRead = { viewModel.markAllLoyaltyNotificationsRead() }
            )
        }
    }
}

@Composable
private fun LoyaltyOverviewTab(
    state: LoanReportUiState,
    summary: MembershipProgressSummary,
    onCopySupport: (String) -> Unit
) {
    val context = LocalContext.current
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }
    val member = state.loyaltyMembership
    val settings = state.membershipSettings

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("loyalty_overview_tab")
    ) {
        // 1. Suspension / Revocation Banner if applicable
        if (summary.status == MembershipStatus.SUSPENDED || summary.status == MembershipStatus.REVOKED) {
            item(key = "revocation_banner") {
                val isRevoked = summary.status == MembershipStatus.REVOKED
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isRevoked) CrimsonBg else AmberBg,
                    border = BorderStroke(1.dp, if (isRevoked) Color(0xFFFCA5A5) else Color(0xFFFCD34D)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("loyalty_revocation_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.GppBad,
                                contentDescription = null,
                                tint = if (isRevoked) CrimsonInk else AmberInk
                            )
                            Text(
                                text = if (isRevoked) "Membership Revoked" else "Membership Suspended",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isRevoked) CrimsonInk else AmberInk
                            )
                        }
                        if (!member?.statusReason.isNullOrBlank()) {
                            Text(
                                text = "Reason: ${member?.statusReason}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isRevoked) CrimsonInk else AmberInk
                            )
                        }
                        Text(
                            text = "Future membership discounts are stopped immediately. All previously paid reports, invoices, and historical records remain safely preserved.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val supportContact = member?.supportContact?.ifBlank { settings.supportEmail }
                            ?: settings.supportEmail
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Support Contact", supportContact))
                                onCopySupport("Support contact copied: $supportContact")
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("loyalty_copy_support_button")
                        ) {
                            Icon(Icons.Default.SupportAgent, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Dispute Support: $supportContact")
                        }
                    }
                }
            }
        }

        // 2. Hero Membership Card
        item(key = "membership_hero_card") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(FinancialBlueDark, FinancialBlueMid)
                        )
                    )
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WorkspacePremium,
                                    contentDescription = null,
                                    tint = Color(0xFF6EE7B7),
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "PROJECT PRO LOYALTY",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFBFDBFE)
                                )
                            }
                            Text(
                                text = summary.membershipId.ifBlank { "Auto-Unlocks at 5 Paid Reports" },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.testTag("loyalty_membership_id_text")
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White.copy(alpha = 0.14f)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.End
                            ) {
                                Text(
                                    text = "${summary.currentDiscountPct}%",
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF6EE7B7),
                                    modifier = Modifier.testTag("loyalty_current_discount_text")
                                )
                                Text(
                                    text = "Active Discount",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFE0F2FE)
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.16f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Start Date", style = MaterialTheme.typography.labelSmall, color = Color(0xFFBFDBFE))
                            Text(
                                text = if (summary.startDateMs > 0L) dateFmt.format(Date(summary.startDateMs)) else "—",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Expiry Date", style = MaterialTheme.typography.labelSmall, color = Color(0xFFBFDBFE))
                            Text(
                                text = if (summary.expiryDateMs > 0L) dateFmt.format(Date(summary.expiryDateMs)) else "365 days on activation",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Validity Left", style = MaterialTheme.typography.labelSmall, color = Color(0xFFBFDBFE))
                            Text(
                                text = if (summary.status == MembershipStatus.ACTIVE) "${summary.daysRemaining} days" else summary.status.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF6EE7B7)
                            )
                        }
                    }
                }
            }
        }

        // 3. Key Annual Performance Metrics Grid
        item(key = "loyalty_kpis_row_1") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiMetricTile(
                    label = if (summary.status == MembershipStatus.ACTIVE) "Eligible This Year" else "Qualifying Progress",
                    value = if (summary.status == MembershipStatus.ACTIVE) {
                        "${summary.annualEligibleReportCount}"
                    } else {
                        "${summary.qualifyingReportCount} / 5"
                    },
                    subtitle = if (summary.status == MembershipStatus.ACTIVE) {
                        "Paid & non-refunded"
                    } else {
                        "${summary.reportsNeededForQualification} more to activate"
                    },
                    accentColor = FinancialBlueMid,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricTile(
                    label = "Next Renewal",
                    value = if (summary.status == MembershipStatus.ACTIVE && summary.reportsNeededForRenewal == 0) {
                        "Qualified ✓"
                    } else {
                        "${summary.reportsNeededForRenewal} needed"
                    },
                    subtitle = if (summary.status == MembershipStatus.ACTIVE) {
                        "Min 5 reports / year"
                    } else {
                        "Auto-activates at 5"
                    },
                    accentColor = EmeraldGreen,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item(key = "loyalty_kpis_row_2") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiMetricTile(
                    label = "Next Year Slab",
                    value = if (summary.projectedNextYearDiscountPct > 0) {
                        "${summary.projectedNextYearDiscountPct}%"
                    } else if (summary.status == MembershipStatus.ACTIVE) {
                        "Needs 5"
                    } else {
                        "20% Start"
                    },
                    subtitle = summary.nextSlabDiscountPct?.let {
                        "${summary.reportsNeededForNextSlab} more for $it%"
                    } ?: "Maximum 32% reached!",
                    accentColor = EmeraldGreen,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricTile(
                    label = "Lifetime Reports",
                    value = "${summary.lifetimeEligibleReportCount}",
                    subtitle = "Historical eligible total",
                    accentColor = FinancialBlueDark,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 4. Annual Discount Slab Milestones Progress Card (20%, 23%, 26%, 29%, 32%)
        item(key = "loyalty_slabs_card") {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Annual Discount Slab Progress",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Discount earned this year automatically applies for the full next membership year (max 32%).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    summary.slabs.forEach { slabProgress ->
                        SlabMilestoneRow(slabProgress = slabProgress)
                    }
                }
            }
        }

        // 5. Program Benefits & Terms Summary
        item(key = "loyalty_terms_card") {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Program Rules & Fair Use",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = "• Automatic activation after 5 successfully paid reports — no joining fee, certificate, or admin approval required.\n• Valid for 365 days; automatically renews if at least 5 eligible reports are completed during the membership year.\n• Counts only paid, completed, non-refunded live reports (excludes failed, cancelled, refunded, and test transactions).\n• Support: ${settings.supportEmail} (${settings.supportPhone})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (settings.termsSummary.isNotBlank()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = settings.termsSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun SlabMilestoneRow(slabProgress: SlabMilestoneProgress) {
    val slab = slabProgress.slab
    val indicatorColor = when {
        slabProgress.reached -> EmeraldGreen
        slabProgress.isCurrentTarget -> FinancialBlueMid
        else -> MaterialTheme.colorScheme.outline
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    imageVector = if (slabProgress.reached) Icons.Default.CheckCircle else Icons.Default.Verified,
                    contentDescription = null,
                    tint = indicatorColor,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "${slab.discountPct}% Discount",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (slabProgress.reached) EmeraldGreen else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "(${slab.rangeLabel})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = if (slabProgress.reached) "Unlocked" else "${slabProgress.reportsRemaining} more",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = indicatorColor
            )
        }
        LinearProgressIndicator(
            progress = { slabProgress.progressFraction },
            color = indicatorColor,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(4.dp))
        )
    }
}

@Composable
fun MembershipStatusBadge(status: MembershipStatus) {
    val (bg, fg) = when (status) {
        MembershipStatus.ACTIVE -> EmeraldBg to EmeraldGreen
        MembershipStatus.EXPIRED -> AmberBg to AmberInk
        MembershipStatus.SUSPENDED -> AmberBg to AmberInk
        MembershipStatus.REVOKED -> CrimsonBg to CrimsonInk
        MembershipStatus.NOT_QUALIFIED -> Color(0xFFEFF6FF) to FinancialBlueMid
    }
    Surface(shape = RoundedCornerShape(8.dp), color = bg) {
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
