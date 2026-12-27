package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PrecisionManufacturing
import androidx.compose.material.icons.filled.UploadFile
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.engine.FormatUtils
import com.example.model.LoanType
import com.example.model.MachineryQuotation
import com.example.ui.theme.LedgerNumberStyle
import kotlin.math.abs

/**
 * Term Loan machinery costing & quotation attachment card.
 *
 * Allows the borrower to:
 * 1. Enter total Cost of Machinery (₹) so the Term Loan amount recalculates automatically
 *    using the promoter margin.
 * 2. Upload one or more machinery quotations (PDF or images) via zero-permission SAF picker,
 *    record vendor name + quoted amount, inspect attachments, or remove them.
 */
@Composable
fun MachineryCostAndQuotationsCard(
    loanType: LoanType,
    machineryCostOverride: Double?,
    derivedLoanAmount: Double,
    promoterContributionPct: Double,
    quotations: List<MachineryQuotation>,
    syncKey: Any,
    onMachineryCostChange: (Double?) -> Unit,
    onUploadQuotationClick: () -> Unit,
    onViewQuotation: (MachineryQuotation) -> Unit,
    onUpdateQuotationDetails: (id: String, vendorName: String, quotedAmount: Double?) -> Unit,
    onRemoveQuotation: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var machineryCostText by remember(syncKey) {
        mutableStateOf(machineryCostOverride?.takeIf { it > 0.0 }?.toLong()?.toString().orEmpty())
    }
    var editingQuotation by remember { mutableStateOf<MachineryQuotation?>(null) }

    LaunchedEffect(machineryCostOverride) {
        val parsed = machineryCostText.toDoubleOrNull()
        if (machineryCostOverride == null && parsed != null) {
            machineryCostText = ""
        } else if (machineryCostOverride != null && (parsed == null || abs(parsed - machineryCostOverride) > 0.5)) {
            machineryCostText = machineryCostOverride.toLong().toString()
        }
    }

    val financingPct = (100.0 - promoterContributionPct).coerceIn(25.0, 95.0)
    val totalQuotedFromFiles = remember(quotations) {
        quotations.mapNotNull { it.quotedAmount }.sum()
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("machinery_cost_quotations_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Icon(
                        imageVector = Icons.Default.PrecisionManufacturing,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(8.dp).size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Machinery Cost & Quotations",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (loanType == LoanType.BOTH) {
                            "Term Loan + OD/CC • Machinery cost auto-updates loan requirement"
                        } else {
                            "Term Loan • Enter machinery cost to auto-calculate loan amount"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Cost of Machinery input
            NumericInputField(
                label = "Cost of Machinery (Optional — Auto-updates Loan)",
                valueText = machineryCostText,
                onValueChange = { txt ->
                    machineryCostText = txt
                    val parsed = txt.toDoubleOrNull()
                    if (txt.isBlank()) {
                        onMachineryCostChange(null)
                    } else if (parsed != null && parsed >= 10_000.0) {
                        onMachineryCostChange(parsed)
                    }
                },
                prefix = "₹ ",
                placeholder = "e.g. 1250000",
                supportingText = if (machineryCostOverride != null && machineryCostOverride > 0.0) {
                    "Machinery ${FormatUtils.formatInr(machineryCostOverride, false)} × ${FormatUtils.formatPercent(financingPct, 0)} bank finance → Loan updated to ${FormatUtils.formatInr(derivedLoanAmount)}"
                } else {
                    "Enter supplier machinery cost to compute loan (${FormatUtils.formatPercent(financingPct, 0)} bank finance, ${FormatUtils.formatPercent(promoterContributionPct, 0)} margin)"
                },
                trailingIcon = if (machineryCostText.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = {
                                machineryCostText = ""
                                onMachineryCostChange(null)
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear machinery cost"
                            )
                        }
                    }
                } else null,
                testTagName = "machinery_cost_input"
            )

            if (machineryCostOverride != null && machineryCostOverride > 0.0) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Promoter Margin (${FormatUtils.formatPercent(promoterContributionPct, 0)})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = FormatUtils.formatInr((machineryCostOverride - derivedLoanAmount).coerceAtLeast(0.0)),
                                style = LedgerNumberStyle,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Updated Loan Amount",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = FormatUtils.formatInr(derivedLoanAmount),
                                style = LedgerNumberStyle.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Upload Quotations Section
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.AttachFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (quotations.isEmpty()) {
                            "Machinery Quotations (PDF / Image)"
                        } else {
                            "Machinery Quotations (${quotations.size} attached)"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                OutlinedButton(
                    onClick = onUploadQuotationClick,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("upload_machinery_quotation_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.UploadFile,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Upload")
                }
            }

            if (quotations.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onUploadQuotationClick() }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.UploadFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Attach supplier machinery quotation PDFs or photos for bank appraisal. Tap Upload to select files.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    quotations.forEach { quote ->
                        QuotationAttachmentRow(
                            quotation = quote,
                            onView = { onViewQuotation(quote) },
                            onEdit = { editingQuotation = quote },
                            onRemove = { onRemoveQuotation(quote.id) }
                        )
                    }
                    if (totalQuotedFromFiles > 0.0) {
                        Text(
                            text = "Total quoted across attached files: ${FormatUtils.formatInr(totalQuotedFromFiles)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }
    }

    editingQuotation?.let { quote ->
        QuotationMetadataDialog(
            quotation = quote,
            onSave = { vendor, amount ->
                onUpdateQuotationDetails(quote.id, vendor, amount)
                editingQuotation = null
            },
            onDismiss = { editingQuotation = null }
        )
    }
}

@Composable
private fun QuotationAttachmentRow(
    quotation: MachineryQuotation,
    onView: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit
) {
    val isPdf = quotation.mimeType.contains("pdf", ignoreCase = true) ||
        quotation.fileName.endsWith(".pdf", ignoreCase = true)
    val isImage = quotation.mimeType.startsWith("image/", ignoreCase = true)
    val icon = when {
        isPdf -> Icons.Default.PictureAsPdf
        isImage -> Icons.Default.Image
        else -> Icons.Default.Description
    }
    val sizeLabel = formatBytesCompact(quotation.fileSizeBytes)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onView() }
            .testTag("quotation_row_${quotation.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = quotation.fileName,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = buildString {
                    append(sizeLabel)
                    if (quotation.vendorName.isNotBlank()) {
                        append(" • ")
                        append(quotation.vendorName)
                    }
                    if (quotation.quotedAmount != null && quotation.quotedAmount > 0.0) {
                        append(" • ")
                        append(FormatUtils.formatInr(quotation.quotedAmount))
                    } else {
                        append(" • Tap edit to add quote ₹")
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onEdit,
                modifier = Modifier.testTag("edit_quotation_${quotation.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "Edit quotation amount and supplier",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.testTag("remove_quotation_${quotation.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Remove quotation",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun QuotationMetadataDialog(
    quotation: MachineryQuotation,
    onSave: (vendorName: String, quotedAmount: Double?) -> Unit,
    onDismiss: () -> Unit
) {
    var vendorText by remember(quotation.id) { mutableStateOf(quotation.vendorName) }
    var amountText by remember(quotation.id) {
        mutableStateOf(quotation.quotedAmount?.toLong()?.toString().orEmpty())
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Quotation Details",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = quotation.fileName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                OutlinedTextField(
                    value = vendorText,
                    onValueChange = { vendorText = it },
                    label = { Text("Supplier / Machinery Vendor") },
                    placeholder = { Text("e.g. Bharat Precision Machines Pvt Ltd") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quotation_vendor_input")
                )
                NumericInputField(
                    label = "Quoted Machinery Amount (₹)",
                    valueText = amountText,
                    onValueChange = { amountText = it },
                    prefix = "₹ ",
                    placeholder = "e.g. 850000",
                    supportingText = "Saving updates total machinery cost & loan amount automatically",
                    testTagName = "quotation_amount_input"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onSave(vendorText, amountText.toDoubleOrNull()) },
                        modifier = Modifier.testTag("quotation_save_button")
                    ) {
                        Text("Save & Sync Loan")
                    }
                }
            }
        }
    }
}

private fun formatBytesCompact(bytes: Long): String {
    if (bytes <= 0L) return "Attached"
    return when {
        bytes >= 1_048_576L -> "${FormatUtils.formatDecimal(bytes / 1_048_576.0)} MB"
        bytes >= 1_024L -> "${bytes / 1_024L} KB"
        else -> "$bytes B"
    }
}
