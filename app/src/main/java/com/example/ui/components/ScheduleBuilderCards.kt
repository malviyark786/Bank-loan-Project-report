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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.FormatUtils
import com.example.model.FixedAssetDepreciationRow
import com.example.model.FixedAssetItem
import com.example.model.ProductPricingItem
import com.example.ui.theme.LedgerNumberStyle

private data class AssetCategoryPreset(val label: String, val wdvRatePct: Double)

private val ASSET_CATEGORY_PRESETS = listOf(
    AssetCategoryPreset("Plant & Machinery", 15.0),
    AssetCategoryPreset("Building / Civil", 10.0),
    AssetCategoryPreset("Furniture & Fixtures", 10.0),
    AssetCategoryPreset("Computers & IT", 40.0),
    AssetCategoryPreset("Vehicles", 15.0)
)

/**
 * Unit-Wise Sales Capacity & Product Pricing Schedule Builder Card.
 * Directly drives Year 1 Gross Sales when populated and prints in PDF & Excel.
 */
@Composable
fun ProductPricingScheduleCard(
    items: List<ProductPricingItem>,
    currentYear1Sales: Double,
    onSeedDefaults: () -> Unit,
    onAddItem: (name: String, unit: String, capacity: Double, utilPct: Double, price: Double) -> Unit,
    onRemoveItem: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var unit by rememberSaveable { mutableStateOf("Units") }
    var capacityText by rememberSaveable { mutableStateOf("") }
    var utilText by rememberSaveable { mutableStateOf("70") }
    var priceText by rememberSaveable { mutableStateOf("") }

    val totalRevenue = items.sumOf { it.year1Revenue }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("product_pricing_schedule_card")
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(16.dp)
                    .testTag("product_pricing_expand_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Inventory2,
                        contentDescription = "Unit-wise product pricing",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Unit-Wise Sales Capacity & Pricing",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (items.isNotEmpty()) {
                                "${items.size} items • Yr 1 Revenue ${FormatUtils.formatInrCompact(totalRevenue)}"
                            } else {
                                "Optional: build Yr 1 Sales (${FormatUtils.formatInrCompact(currentYear1Sales)}) from unit prices"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand"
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
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    if (items.isEmpty()) {
                        OutlinedButton(
                            onClick = onSeedDefaults,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("seed_product_pricing_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Auto-Fill 2 Product Lines from Yr 1 Sales")
                        }
                    } else {
                        items.forEach { item ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${item.annualCapacityUnits.toLong()} ${item.unit}/yr @ ${item.year1UtilizationPct.toInt()}% × ${FormatUtils.formatInr(item.sellingPricePerUnit)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = FormatUtils.formatInrCompact(item.year1Revenue),
                                        style = LedgerNumberStyle,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    IconButton(
                                        onClick = { onRemoveItem(item.id) },
                                        modifier = Modifier.testTag("remove_product_${item.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Remove ${item.name}",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Inline add product row
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Product / Service") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1.4f)
                                .testTag("product_name_input")
                        )
                        OutlinedTextField(
                            value = unit,
                            onValueChange = { unit = it },
                            label = { Text("Unit") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(0.7f)
                                .testTag("product_unit_input")
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = capacityText,
                            onValueChange = { capacityText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("Cap./Yr") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("product_capacity_input")
                        )
                        OutlinedTextField(
                            value = utilText,
                            onValueChange = { utilText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("Util %") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(0.75f)
                                .testTag("product_util_input")
                        )
                        OutlinedTextField(
                            value = priceText,
                            onValueChange = { priceText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("Price (₹)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("product_price_input")
                        )
                    }
                    val canAdd = name.isNotBlank() &&
                        (capacityText.toDoubleOrNull() ?: 0.0) > 0.0 &&
                        (priceText.toDoubleOrNull() ?: 0.0) > 0.0
                    Button(
                        onClick = {
                            onAddItem(
                                name,
                                unit,
                                capacityText.toDoubleOrNull() ?: 0.0,
                                utilText.toDoubleOrNull() ?: 70.0,
                                priceText.toDoubleOrNull() ?: 0.0
                            )
                            name = ""
                            capacityText = ""
                            priceText = ""
                        },
                        enabled = canAdd,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_product_pricing_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Product / Service Line")
                    }
                }
            }
        }
    }
}

/**
 * Custom Fixed Asset Schedule with Separate Income Tax WDV Depreciation Rates (10% / 15% / 40%).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FixedAssetScheduleCard(
    items: List<FixedAssetItem>,
    scheduleRows: List<FixedAssetDepreciationRow>,
    onSeedDefaults: () -> Unit,
    onAddItem: (name: String, category: String, cost: Double, depRatePct: Double) -> Unit,
    onRemoveItem: (String) -> Unit,
    onClearCustom: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf("Plant & Machinery") }
    var costText by rememberSaveable { mutableStateOf("") }
    var rateText by rememberSaveable { mutableStateOf("15") }

    val totalAssetCost = items.sumOf { it.cost }
    val yr1DepTotal = scheduleRows.sumOf { it.yearlyDepreciation.firstOrNull() ?: 0.0 }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("fixed_asset_schedule_card")
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(16.dp)
                    .testTag("fixed_asset_expand_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Build,
                        contentDescription = "Custom Fixed Asset Schedule",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Fixed Asset & WDV Depreciation Schedule",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (items.isNotEmpty()) {
                                "${items.size} assets (${FormatUtils.formatInrCompact(totalAssetCost)}) • Yr 1 Dep ${FormatUtils.formatInrCompact(yr1DepTotal)}"
                            } else {
                                "Set asset-wise WDV rates (Building 10%, P&M 15%, Computers 40%)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand"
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
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    if (items.isEmpty()) {
                        OutlinedButton(
                            onClick = onSeedDefaults,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("seed_fixed_assets_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Auto-Split Current Project Assets (10% / 15% / 40%)")
                        }
                    } else {
                        items.forEach { asset ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = asset.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${asset.category} • ${FormatUtils.formatPercent(asset.depreciationRatePct, 0)} WDV",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = FormatUtils.formatInrCompact(asset.cost),
                                        style = LedgerNumberStyle,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    IconButton(
                                        onClick = { onRemoveItem(asset.id) },
                                        modifier = Modifier.testTag("remove_asset_${asset.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Remove ${asset.name}",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = onClearCustom,
                                modifier = Modifier.testTag("clear_fixed_assets_button")
                            ) {
                                Text("Revert to Standard WDV")
                            }
                        }
                    }

                    Text(
                        text = "Asset Category & Income Tax WDV Preset",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ASSET_CATEGORY_PRESETS.forEach { preset ->
                            FilterChip(
                                selected = selectedCategory == preset.label,
                                onClick = {
                                    selectedCategory = preset.label
                                    rateText = preset.wdvRatePct.toInt().toString()
                                },
                                label = { Text("${preset.label} (${preset.wdvRatePct.toInt()}%)") }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Asset Description") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("asset_name_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = costText,
                            onValueChange = { costText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("Cost (₹)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1.3f)
                                .testTag("asset_cost_input")
                        )
                        OutlinedTextField(
                            value = rateText,
                            onValueChange = { rateText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("WDV Rate %") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(0.9f)
                                .testTag("asset_rate_input")
                        )
                    }
                    val canAdd = name.isNotBlank() && (costText.toDoubleOrNull() ?: 0.0) > 0.0
                    Button(
                        onClick = {
                            onAddItem(
                                name,
                                selectedCategory,
                                costText.toDoubleOrNull() ?: 0.0,
                                rateText.toDoubleOrNull() ?: 15.0
                            )
                            name = ""
                            costText = ""
                        },
                        enabled = canAdd,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_fixed_asset_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Fixed Asset")
                    }
                }
            }
        }
    }
}
