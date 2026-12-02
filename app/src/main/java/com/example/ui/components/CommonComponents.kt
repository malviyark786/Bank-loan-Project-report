package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.model.ValidationFinding
import com.example.model.ValidationSeverity
import com.example.ui.theme.AuditPassBg
import com.example.ui.theme.AuditPassFg
import com.example.ui.theme.AuditWarnBg
import com.example.ui.theme.AuditWarnFg
import com.example.ui.theme.LedgerKpiStyle
import com.example.ui.theme.LedgerNumberStyle

@Composable
fun BankingLedgerTable(
    headers: List<String>,
    rows: List<List<String>>,
    colWidths: List<Dp>,
    rightAlignCols: Set<Int> = emptySet(),
    boldRows: Set<Int> = emptySet(),
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.horizontalScroll(scrollState)) {
            // Header row
            Row(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(vertical = 10.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                headers.forEachIndexed { idx, header ->
                    val w = colWidths.getOrElse(idx) { 100.dp }
                    Text(
                        text = header,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimary,
                        textAlign = if (idx in rightAlignCols) TextAlign.End else TextAlign.Start,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .width(w)
                            .padding(horizontal = 6.dp)
                    )
                }
            }

            rows.forEachIndexed { rIdx, row ->
                val isBold = rIdx in boldRows
                val rowBg = when {
                    isBold -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    rIdx % 2 == 1 -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                    else -> Color.Transparent
                }
                Row(
                    modifier = Modifier
                        .background(rowBg)
                        .padding(vertical = 8.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    row.forEachIndexed { cIdx, cell ->
                        val w = colWidths.getOrElse(cIdx) { 100.dp }
                        val isRight = cIdx in rightAlignCols
                        Text(
                            text = cell,
                            style = if (isRight) {
                                LedgerNumberStyle.copy(
                                    fontWeight = if (isBold) FontWeight.Bold else FontWeight.Medium
                                )
                            } else {
                                MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            color = if (isBold) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            textAlign = if (isRight) TextAlign.End else TextAlign.Start,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .width(w)
                                .padding(horizontal = 6.dp)
                        )
                    }
                }
                if (rIdx < rows.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                }
            }
        }
    }
}

@Composable
fun KpiMetricTile(
    label: String,
    value: String,
    subtitle: String? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(width = 3.dp, height = 14.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accentColor)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = value,
                style = LedgerKpiStyle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun ValidationAuditBanner(
    findings: List<ValidationFinding>,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val hasErrors = findings.any { it.severity == ValidationSeverity.ERROR }
    val warnCount = findings.count { it.severity == ValidationSeverity.WARNING }
    val bgColor = when {
        hasErrors -> MaterialTheme.colorScheme.errorContainer
        warnCount > 0 -> AuditWarnBg
        else -> AuditPassBg
    }
    val fgColor = when {
        hasErrors -> MaterialTheme.colorScheme.onErrorContainer
        warnCount > 0 -> AuditWarnFg
        else -> AuditPassFg
    }
    val icon = when {
        hasErrors -> Icons.Default.Error
        warnCount > 0 -> Icons.Default.Warning
        else -> Icons.Default.CheckCircle
    }
    val summaryTitle = when {
        hasErrors -> "Reconciliation Alert — Action Needed"
        warnCount > 0 -> "Statements Reconciled • $warnCount Modeling Advisory"
        else -> "All Statements & CMA 1–6 Reconciled (0.00 Variance)"
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("validation_audit_banner"),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        shape = RoundedCornerShape(12.dp),
        onClick = { expanded = !expanded }
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = summaryTitle,
                    tint = fgColor,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summaryTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = fgColor
                    )
                    Text(
                        text = if (expanded) "Tap to collapse audit checks" else "Tap to inspect ${findings.size} accounting & ratio checks",
                        style = MaterialTheme.typography.labelSmall,
                        color = fgColor.copy(alpha = 0.85f)
                    )
                }
            }
            if (expanded) {
                Spacer(Modifier.height(10.dp))
                findings.forEach { finding ->
                    val itemColor = when (finding.severity) {
                        ValidationSeverity.PASS -> AuditPassFg
                        ValidationSeverity.WARNING -> AuditWarnFg
                        ValidationSeverity.ERROR -> MaterialTheme.colorScheme.error
                    }
                    Row(
                        modifier = Modifier.padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = when (finding.severity) {
                                ValidationSeverity.PASS -> Icons.Default.CheckCircle
                                ValidationSeverity.WARNING -> Icons.Default.Warning
                                ValidationSeverity.ERROR -> Icons.Default.Error
                            },
                            contentDescription = finding.severity.name,
                            tint = itemColor,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(15.dp)
                        )
                        Column {
                            Text(
                                text = finding.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = itemColor
                            )
                            Text(
                                text = finding.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NumericInputField(
    label: String,
    valueText: String,
    onValueChange: (String) -> Unit,
    prefix: String? = null,
    suffix: String? = null,
    supportingText: String? = null,
    testTagName: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = valueText,
        onValueChange = { raw ->
            val filtered = raw.filter { it.isDigit() || it == '.' }
            if (filtered.count { it == '.' } <= 1) {
                onValueChange(filtered)
            }
        },
        label = { Text(label) },
        prefix = prefix?.let { { Text(it, style = LedgerNumberStyle) } },
        suffix = suffix?.let { { Text(it, style = MaterialTheme.typography.labelMedium) } },
        supportingText = supportingText?.let { { Text(it, style = MaterialTheme.typography.labelSmall) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        textStyle = LedgerNumberStyle,
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTagName)
    )
}

@Composable
fun SignaturePadDialog(
    onDismiss: () -> Unit,
    onSave: (Bitmap) -> Unit
) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize(600, 240)) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Draw Consultant Signature",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Sign inside the white box below. Your signature will appear on exported PDF reports.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    currentStroke = listOf(offset)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    currentStroke = currentStroke + change.position
                                },
                                onDragEnd = {
                                    if (currentStroke.size > 1) {
                                        strokes.add(currentStroke)
                                    }
                                    currentStroke = emptyList()
                                }
                            )
                        }
                        .testTag("signature_canvas")
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val all = strokes + listOf(currentStroke)
                        all.forEach { pts ->
                            if (pts.size > 1) {
                                val path = Path().apply {
                                    moveTo(pts.first().x, pts.first().y)
                                    pts.drop(1).forEach { lineTo(it.x, it.y) }
                                }
                                drawPath(
                                    path = path,
                                    color = Color(0xFF0D2B4E),
                                    style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            strokes.clear()
                            currentStroke = emptyList()
                        },
                        modifier = Modifier.testTag("signature_clear_button")
                    ) {
                        Text("Clear")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onDismiss) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                val w = canvasSize.width.coerceAtLeast(300)
                                val h = canvasSize.height.coerceAtLeast(150)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                val c = AndroidCanvas(bmp)
                                c.drawColor(AndroidColor.TRANSPARENT)
                                val p = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                    color = AndroidColor.parseColor("#0D2B4E")
                                    style = AndroidPaint.Style.STROKE
                                    strokeWidth = 6f
                                    strokeCap = AndroidPaint.Cap.ROUND
                                    strokeJoin = AndroidPaint.Join.ROUND
                                }
                                strokes.forEach { pts ->
                                    if (pts.size > 1) {
                                        val ap = AndroidPath().apply {
                                            moveTo(pts.first().x, pts.first().y)
                                            pts.drop(1).forEach { lineTo(it.x, it.y) }
                                        }
                                        c.drawPath(ap, p)
                                    }
                                }
                                onSave(bmp)
                            },
                            enabled = strokes.isNotEmpty(),
                            modifier = Modifier.testTag("signature_save_button")
                        ) {
                            Text("Save")
                        }
                    }
                }
            }
        }
    }
}
