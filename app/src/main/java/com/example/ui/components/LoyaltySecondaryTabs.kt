package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.FormatUtils
import com.example.loyalty.LoyaltyMembershipEngine
import com.example.loyalty.LoyaltyNotificationType
import com.example.loyalty.MembershipHistoryRecord
import com.example.loyalty.MembershipNotificationRecord
import com.example.loyalty.MembershipSettingsRecord
import com.example.loyalty.ReferralStatus
import com.example.loyalty.ReferralTransactionRecord
import com.example.loyalty.ReportTransactionRecord
import com.example.loyalty.UserAccountRecord
import com.example.ui.theme.LedgerNumberStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val EmeraldAccent = Color(0xFF0E7A53)
private val EmeraldSoftBg = Color(0xFFECFDF5)
private val BlueSoftBg = Color(0xFFEFF6FF)
private val BlueAccent = Color(0xFF1D4ED8)

@Composable
fun LoyaltyReferralsTab(
    userAccount: UserAccountRecord?,
    referrals: List<ReferralTransactionRecord>,
    settings: MembershipSettingsRecord,
    isRedeeming: Boolean,
    onRedeemReferralCode: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val referralCode = userAccount?.referralCode.orEmpty()
    val referralLink = remember(referralCode) {
        if (referralCode.isNotBlank()) LoyaltyMembershipEngine.buildReferralLink(referralCode) else ""
    }
    var redeemInput by remember { mutableStateOf("") }
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }

    val registeredCount = referrals.size
    val paidReferralsCount = referrals.count { it.statusEnum == ReferralStatus.PAID_REWARDED }
    val rewardBalance = userAccount?.referralRewardBalanceInr ?: 0.0

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("loyalty_referrals_tab")
    ) {
        item(key = "ref_code_card") {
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.CardGiftcard, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Your Unique Referral Code",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Earn ${FormatUtils.formatInr(settings.referralRewardInr, false)} reward per referred user's first paid report",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BlueSoftBg,
                        border = BorderStroke(1.dp, Color(0xFFBFDBFE)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = referralCode.ifBlank { "Generating code..." },
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("loyalty_user_referral_code")
                            )
                            if (referralLink.isNotBlank()) {
                                Text(
                                    text = referralLink,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (referralCode.isNotBlank()) {
                                    copyToClipboard(context, "Referral Code", referralCode)
                                    onShowMessage("Referral code $referralCode copied")
                                }
                            },
                            enabled = referralCode.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("copy_referral_code_button")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Code")
                        }
                        OutlinedButton(
                            onClick = {
                                if (referralLink.isNotBlank()) {
                                    copyToClipboard(context, "Referral Link", referralLink)
                                    onShowMessage("Referral link copied")
                                }
                            },
                            enabled = referralLink.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("copy_referral_link_button")
                        ) {
                            Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Link")
                        }
                    }

                    Button(
                        onClick = {
                            if (referralCode.isNotBlank()) {
                                val shareText = "Generate bank-ready Loan Project Reports & CMA with Project Pro! Use my referral code $referralCode or join via $referralLink"
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Project Pro Referral Invitation")
                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(intent, "Share Referral Code"))
                                }
                            }
                        },
                        enabled = referralCode.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldAccent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("share_referral_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Share Referral Code")
                    }
                }
            }
        }

        item(key = "ref_kpis") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KpiMetricTile(
                    label = "Registered",
                    value = registeredCount.toString(),
                    subtitle = "Referrals",
                    accentColor = BlueAccent,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricTile(
                    label = "Paid",
                    value = paidReferralsCount.toString(),
                    subtitle = "Successful",
                    accentColor = EmeraldAccent,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricTile(
                    label = "Reward Bal.",
                    value = FormatUtils.formatInr(rewardBalance, false),
                    subtitle = "Separate Ledger",
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1.2f)
                )
            }
        }

        item(key = "ref_isolation_note") {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = EmeraldSoftBg,
                border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = EmeraldAccent, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Referral rewards are tracked separately from report-generation loyalty milestones. Referral activity never counts toward annual report slabs. Self-referrals and duplicate accounts are automatically blocked by the backend.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF065F46)
                    )
                }
            }
        }

        if (userAccount?.referredByCode.isNullOrBlank()) {
            item(key = "ref_redeem_card") {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Have a Referral Code?",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = redeemInput,
                                onValueChange = { redeemInput = it.uppercase().take(24) },
                                label = { Text("Enter Code (e.g. PP8K2A9C)") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("redeem_referral_code_input")
                            )
                            Button(
                                onClick = {
                                    onRedeemReferralCode(redeemInput.trim())
                                },
                                enabled = !isRedeeming && redeemInput.trim().length >= 5,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("apply_referral_code_button")
                            ) {
                                Text(if (isRedeeming) "..." else "Apply")
                            }
                        }
                    }
                }
            }
        } else {
            item(key = "ref_already_applied") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Referred using code: ${userAccount?.referredByCode}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        item(key = "ref_list_header") {
            Text(
                text = "Referral Tracking (${referrals.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }

        if (referrals.isEmpty()) {
            item(key = "ref_empty") {
                LoyaltyEmptyCard(
                    title = "No referrals tracked yet",
                    subtitle = "Share your unique referral code above with fellow entrepreneurs or consultants to start earning referral rewards."
                )
            }
        } else {
            items(referrals, key = { it.refTxnId }) { item ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = item.referredEmail.ifBlank { item.referredUid },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${item.statusEnum.label} • ${item.createdAt?.toDate()?.let { dateFmt.format(it) } ?: "Recent"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = if (item.rewardAmountInr > 0) "+${FormatUtils.formatInr(item.rewardAmountInr, false)}" else "Pending",
                            style = LedgerNumberStyle,
                            fontWeight = FontWeight.Bold,
                            color = if (item.statusEnum == ReferralStatus.PAID_REWARDED) EmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
fun LoyaltyHistoryTab(
    history: List<MembershipHistoryRecord>,
    transactions: List<ReportTransactionRecord>
) {
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("loyalty_history_tab")
    ) {
        item(key = "hist_title") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = "Membership History (${history.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (history.isEmpty()) {
            item(key = "hist_empty") {
                LoyaltyEmptyCard(
                    title = "No membership milestones recorded yet",
                    subtitle = "Your activation, annual renewals, discount slab upgrades, and status events are archived permanently here."
                )
            }
        } else {
            items(history, key = { it.historyId }) { evt ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = evt.eventEnum.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = evt.createdAt?.toDate()?.let { dateFmt.format(it) } ?: "Recorded",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "Status: ${evt.previousStatus} → ${evt.newStatus} • Discount: ${evt.previousDiscountPct}% → ${evt.newDiscountPct}%",
                            style = LedgerNumberStyle,
                            color = EmeraldAccent
                        )
                        if (evt.reason.isNotBlank()) {
                            Text(evt.reason, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            text = "Cycle Reports: ${evt.cycleReportCount} • Lifetime: ${evt.lifetimeReportCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item(key = "txn_divider") {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        item(key = "txn_title") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Receipt, contentDescription = null, tint = EmeraldAccent)
                Text(
                    text = "Report Transactions & Discounts (${transactions.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (transactions.isEmpty()) {
            item(key = "txn_empty") {
                LoyaltyEmptyCard(
                    title = "No loyalty report transactions yet",
                    subtitle = "Paid report transactions with applied loyalty discounts and eligibility status will appear here."
                )
            }
        } else {
            items(transactions, key = { it.transactionId }) { tx ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = tx.businessName.ifBlank { tx.reportPackage },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = FormatUtils.formatInr(tx.finalPayableInr),
                                style = LedgerNumberStyle,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = "Original: ${FormatUtils.formatInr(tx.originalPriceInr)} • Discount (${tx.discountPct}%): -${FormatUtils.formatInr(tx.discountAmountInr)} • Tax: ${FormatUtils.formatInr(tx.taxAmountInr)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (tx.countedForMembership) "Counted for Loyalty ✓" else "Excluded (${tx.gatewayMode} / ${tx.paymentStatus})",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (tx.countedForMembership) EmeraldAccent else Color(0xFFB45309)
                            )
                            if (tx.membershipId.isNotBlank()) {
                                Text(
                                    text = tx.membershipId,
                                    style = LedgerNumberStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
fun LoyaltyNotificationsTab(
    notifications: List<MembershipNotificationRecord>,
    onMarkRead: (String) -> Unit,
    onMarkAllRead: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    val unreadCount = remember(notifications) { notifications.count { !it.readFlag } }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("loyalty_notifications_tab")
    ) {
        item(key = "notif_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Membership Alerts ($unreadCount unread)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (unreadCount > 0) {
                    TextButton(
                        onClick = onMarkAllRead,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("mark_all_notifications_read_button")
                    ) {
                        Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Mark all read")
                    }
                }
            }
        }

        if (notifications.isEmpty()) {
            item(key = "notif_empty") {
                LoyaltyEmptyCard(
                    title = "No membership alerts yet",
                    subtitle = "You'll receive notifications here for activation, report milestones, 20-report milestone, slab upgrades, renewals, expiry reminders, and status updates."
                )
            }
        } else {
            items(notifications, key = { it.notifId }) { notif ->
                val isCritical = notif.typeEnum == LoyaltyNotificationType.MEMBERSHIP_REVOKED ||
                    notif.typeEnum == LoyaltyNotificationType.MEMBERSHIP_SUSPENDED ||
                    notif.typeEnum == LoyaltyNotificationType.MEMBERSHIP_EXPIRED
                val badgeBg = when {
                    isCritical -> Color(0xFFFEE2E2)
                    notif.typeEnum == LoyaltyNotificationType.EXPIRY_APPROACHING -> Color(0xFFFEF3C7)
                    else -> EmeraldSoftBg
                }
                val badgeFg = when {
                    isCritical -> Color(0xFF991B1B)
                    notif.typeEnum == LoyaltyNotificationType.EXPIRY_APPROACHING -> Color(0xFF92400E)
                    else -> EmeraldAccent
                }

                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (notif.readFlag) MaterialTheme.colorScheme.surface else BlueSoftBg.copy(alpha = 0.65f)
                    ),
                    border = BorderStroke(
                        width = if (notif.readFlag) 1.dp else 1.5.dp,
                        color = if (notif.readFlag) MaterialTheme.colorScheme.outlineVariant else Color(0xFF93C5FD)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { if (!notif.readFlag) onMarkRead(notif.notifId) }
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(shape = RoundedCornerShape(6.dp), color = badgeBg) {
                                Text(
                                    text = notif.typeEnum.badgeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = badgeFg,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (notif.readFlag) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = "Read", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                                } else {
                                    Icon(Icons.Default.NotificationsNone, contentDescription = "Unread", tint = BlueAccent, modifier = Modifier.size(14.dp))
                                }
                                Text(
                                    text = notif.createdAt?.toDate()?.let { dateFmt.format(it) } ?: "Just now",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = notif.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = notif.message,
                            style = MaterialTheme.typography.bodySmall,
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
private fun LoyaltyEmptyCard(title: String, subtitle: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
