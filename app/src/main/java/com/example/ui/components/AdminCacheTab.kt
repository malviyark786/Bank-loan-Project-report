package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.CalculationCacheSnapshot
import com.example.jobs.CalculationCacheStatsRecord
import com.example.ui.theme.LedgerNumberStyle
import java.util.Locale

/**
 * Admin-only Calculation Engine & Cache Performance Console.
 * Customers never see cache telemetry or server internals; only Admins can inspect
 * hit/miss ratios, version tags, and trigger manual cache invalidation.
 */
@Composable
fun AdminCacheTab(
    localStats: CalculationCacheSnapshot,
    remoteStats: CalculationCacheStatsRecord?,
    isClearing: Boolean,
    onRefresh: () -> Unit,
    onClearCache: (bumpConfigVersion: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingClearBumpVersion by remember { mutableStateOf<Boolean?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("admin_cache_tab"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Security & Isolation Banner
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFFEFF6FF),
            border = BorderStroke(1.dp, Color(0xFF93C5FD)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(Icons.Default.Security, contentDescription = null, tint = Color(0xFF1D4ED8))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "PII-Free Shared Calculation Cache",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1E3A8A)
                    )
                    Text(
                        text = "Only anonymized numeric financial projections are cached. Customer names, firm details, KYC, bank names, and formatted PDFs are never stored in shared cache entries.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF1E40AF)
                    )
                }
            }
        }

        // Engine & Config Versions Card
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Calculation Engine Versions",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                KeyValueRow("Engine Version", localStats.engineVersion)
                KeyValueRow("Config Version", localStats.configVersion)
                KeyValueRow("Active Entries", "${localStats.activeEntries} / ${localStats.maxEntries}")
                if (remoteStats != null && remoteStats.clearedByEmail.isNotBlank()) {
                    KeyValueRow("Last Cleared By", remoteStats.clearedByEmail)
                }
            }
        }

        // Live Cache Performance Metrics
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = "Cache Telemetry",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    OutlinedButton(
                        onClick = onRefresh,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("admin_refresh_cache_stats_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Refresh")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    KpiMetricTile(
                        label = "Hit Rate",
                        value = String.format(Locale.US, "%.1f%%", localStats.hitRatePct),
                        accentColor = Color(0xFF15803D),
                        modifier = Modifier.weight(1f)
                    )
                    KpiMetricTile(
                        label = "Cache Hits",
                        value = localStats.hits.toString(),
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    KpiMetricTile(
                        label = "Coalesced",
                        value = localStats.coalescedHits.toString(),
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                KeyValueRow("Cache Misses (Computed)", localStats.misses.toString())
                KeyValueRow("LRU Evictions", localStats.evictions.toString())
                KeyValueRow("TTL / Version Expirations", localStats.expirations.toString())
                KeyValueRow("Manual Clears", localStats.manualClears.toString())

                if (remoteStats != null) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = "Synced Backend / Distributed Cache",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    KeyValueRow("Distributed Hit Rate", String.format(Locale.US, "%.1f%%", remoteStats.hitRatePct))
                    KeyValueRow("Backend Hits / Misses", "${remoteStats.hits} / ${remoteStats.misses}")
                    KeyValueRow("Backend Active Entries", remoteStats.activeEntries.toString())
                    KeyValueRow("Backend Config Version", remoteStats.configVersion)
                }
            }
        }

        // Manual Cache Invalidation Controls
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Cache Maintenance",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Use manual clear after updating accounting assumptions or when forcing a full recalculation cycle.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = { pendingClearBumpVersion = false },
                    enabled = !isClearing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("admin_clear_cache_button")
                ) {
                    Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isClearing) "Clearing Cache..." else "Clear Calculation Cache")
                }
                Button(
                    onClick = { pendingClearBumpVersion = true },
                    enabled = !isClearing,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("admin_clear_bump_version_button")
                ) {
                    Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Clear Cache & Bump Config Version")
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }

    pendingClearBumpVersion?.let { bumpVersion ->
        AlertDialog(
            onDismissRequest = { pendingClearBumpVersion = null },
            title = {
                Text(
                    if (bumpVersion) "Clear Cache & Bump Config Version?" else "Clear Calculation Cache?"
                )
            },
            text = {
                Text(
                    if (bumpVersion) {
                        "This clears all cached financial calculations and increments the active config version so every subsequent report recalculates fresh."
                    } else {
                        "This removes all cached numeric calculation entries. Existing customer reports and history are unaffected."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingClearBumpVersion = null
                        onClearCache(bumpVersion)
                    },
                    modifier = Modifier.testTag("confirm_clear_cache_button")
                ) {
                    Text("Confirm Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingClearBumpVersion = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun KeyValueRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = LedgerNumberStyle,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
