package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.view.WindowManager
import androidx.core.graphics.createBitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.example.billing.PricingConfig
import com.example.billing.ReportPackageTier
import com.example.engine.FormatUtils
import com.example.export.PdfDocumentType
import com.example.viewmodel.LoanReportUiState
import com.example.viewmodel.WatermarkedPreviewState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Strictly view-only, in-app watermarked PDF previewer.
 *
 * Security guarantees:
 * - Applies WindowManager.LayoutParams.FLAG_SECURE directly to the Dialog's own Window so
 *   screenshots and screen recordings are blocked while inspecting any watermarked PDF.
 * - Renders pages strictly in-app using [PdfRenderer] from a private app cache file that is
 *   deleted as soon as the preview closes.
 * - Exposes ZERO download, save, print, share, or external-app intents.
 * - Allows switching between Full Project Report PDF and CMA Analytics PDF so customers can
 *   inspect all generated watermarked reports before unlocking clean downloads via payment.
 */
@Composable
fun WatermarkedPdfPreviewDialog(
    previewState: WatermarkedPreviewState,
    pricing: PricingConfig,
    isCurrentDocUnlocked: Boolean,
    canPreviewCma: Boolean = false,
    canPreviewSummary: Boolean = false,
    onSwitchDocumentType: (PdfDocumentType) -> Unit,
    onPayAndUnlock: (ReportPackageTier) -> Unit,
    onDismiss: () -> Unit
) {
    val targetTier = when (previewState.documentType) {
        PdfDocumentType.STANDARD_LOAN_REPORT -> ReportPackageTier.NONE
        PdfDocumentType.FULL_PROJECT_REPORT -> ReportPackageTier.WITH_CMA
        PdfDocumentType.CMA_ANALYSIS -> ReportPackageTier.WITH_CMA
        PdfDocumentType.FINANCIAL_PROJECTION_SUMMARY -> ReportPackageTier.WITH_CMA
    }
    val unlockPriceFormatted = remember(pricing, targetTier) {
        FormatUtils.formatInr(pricing.priceForPackage(targetTier), false)
    }

    val isUnlockedPreview = LoanReportUiState.FREE_FOR_ALL_MODE || isCurrentDocUnlocked
    var highResZoom by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        // Apply FLAG_SECURE while inspecting locked/watermarked Premium preview.
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(dialogWindow, isUnlockedPreview) {
            if (!isUnlockedPreview) {
                dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            onDispose {
                dialogWindow?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("watermarked_pdf_preview_dialog"),
            color = Color(0xFF0F172A)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top Header Bar (No download / share / print buttons)
                Surface(
                    color = Color(0xFF132238),
                    tonalElevation = 4.dp
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PictureAsPdf,
                                contentDescription = null,
                                tint = Color(0xFFF59E0B),
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = previewState.documentType.displayTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = when {
                                        isUnlockedPreview && previewState.pageCount > 0 ->
                                            "Clean PDF Preview • ${previewState.pageCount} pages"
                                        isUnlockedPreview ->
                                            "Clean PDF Preview • Unlocked"
                                        previewState.pageCount > 0 ->
                                            "Watermarked Preview • ${previewState.pageCount} pages • View Only"
                                        else ->
                                            "Watermarked Preview • View Only"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isUnlockedPreview) Color(0xFF34D399) else Color(0xFFFCD34D)
                                )
                            }
                            IconButton(
                                onClick = { highResZoom = !highResZoom },
                                modifier = Modifier.testTag("pdf_preview_zoom_toggle")
                            ) {
                                Icon(
                                    imageVector = if (highResZoom) Icons.Default.ZoomOut else Icons.Default.ZoomIn,
                                    contentDescription = if (highResZoom) "Standard Zoom" else "High Detail Zoom",
                                    tint = Color.White
                                )
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("pdf_preview_close_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close PDF Preview",
                                    tint = Color.White
                                )
                            }
                        }

                        // Before payment, ONLY the watermarked Project Report can be previewed.
                        // CMA Analytics & Executive Summary are locked and route to payment unlock.
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = previewState.documentType == PdfDocumentType.FULL_PROJECT_REPORT,
                                onClick = {
                                    if (previewState.documentType != PdfDocumentType.FULL_PROJECT_REPORT) {
                                        onSwitchDocumentType(PdfDocumentType.FULL_PROJECT_REPORT)
                                    }
                                },
                                label = {
                                    Text(
                                        text = if (isUnlockedPreview) "Premium Report + CMA" else "Premium + CMA (Watermarked)",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = Color(0xFF1E293B),
                                    labelColor = Color(0xFFCBD5E1),
                                    selectedContainerColor = Color(0xFFF59E0B),
                                    selectedLabelColor = Color(0xFF0F172A)
                                ),
                                modifier = Modifier.testTag("preview_switch_project_report_pdf")
                            )
                            FilterChip(
                                selected = previewState.documentType == PdfDocumentType.CMA_ANALYSIS,
                                onClick = {
                                    if (!canPreviewCma) {
                                        onPayAndUnlock(ReportPackageTier.WITH_CMA)
                                    } else if (previewState.documentType != PdfDocumentType.CMA_ANALYSIS) {
                                        onSwitchDocumentType(PdfDocumentType.CMA_ANALYSIS)
                                    }
                                },
                                leadingIcon = if (!canPreviewCma) {
                                    {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = "Locked until payment",
                                            tint = Color(0xFFFCD34D),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                } else null,
                                label = {
                                    Text(
                                        text = if (canPreviewCma) "CMA Analytics" else "CMA (After Payment)",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = Color(0xFF1E293B),
                                    labelColor = if (canPreviewCma) Color(0xFFCBD5E1) else Color(0xFF94A3B8),
                                    selectedContainerColor = Color(0xFFF59E0B),
                                    selectedLabelColor = Color(0xFF0F172A)
                                ),
                                modifier = Modifier.testTag("preview_switch_cma_pdf")
                            )
                            FilterChip(
                                selected = previewState.documentType == PdfDocumentType.FINANCIAL_PROJECTION_SUMMARY,
                                onClick = {
                                    if (!canPreviewSummary) {
                                        onPayAndUnlock(ReportPackageTier.BASIC)
                                    } else if (previewState.documentType != PdfDocumentType.FINANCIAL_PROJECTION_SUMMARY) {
                                        onSwitchDocumentType(PdfDocumentType.FINANCIAL_PROJECTION_SUMMARY)
                                    }
                                },
                                leadingIcon = if (!canPreviewSummary) {
                                    {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = "Locked until payment",
                                            tint = Color(0xFFFCD34D),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                } else null,
                                label = {
                                    Text(
                                        text = if (canPreviewSummary) "Executive Summary" else "Summary (After Payment)",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = Color(0xFF1E293B),
                                    labelColor = if (canPreviewSummary) Color(0xFFCBD5E1) else Color(0xFF94A3B8),
                                    selectedContainerColor = Color(0xFFF59E0B),
                                    selectedLabelColor = Color(0xFF0F172A)
                                ),
                                modifier = Modifier.testTag("preview_switch_summary_pdf")
                            )
                        }

                        // Anti-screenshot & No-download Security Strip (shown while Premium is locked)
                        if (!isUnlockedPreview) {
                            Surface(
                                color = Color(0xFF78350F).copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Security,
                                        contentDescription = null,
                                        tint = Color(0xFFFDE68A),
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Watermarked view-only preview. Screenshots, downloading & sharing are blocked until payment.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFFEF3C7)
                                    )
                                }
                            }
                        }
                    }
                }

                // PDF Page Stream Body
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color(0xFF1E293B)),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        previewState.isLoading -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(24.dp)
                            ) {
                                CircularProgressIndicator(color = Color(0xFFF59E0B))
                                Text(
                                    text = if (isUnlockedPreview) "Rendering PDF pages..." else "Rendering watermarked PDF pages...",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White
                                )
                                Text(
                                    text = if (isUnlockedPreview) {
                                        "Preparing all tables, financial charts & schedules for preview."
                                    } else {
                                        "Preparing all tables, financial charts & schedules for secure view-only preview."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF94A3B8)
                                )
                            }
                        }

                        previewState.errorMessage != null -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PictureAsPdf,
                                    contentDescription = null,
                                    tint = Color(0xFFF87171),
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = previewState.errorMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White
                                )
                                Button(
                                    onClick = { onSwitchDocumentType(previewState.documentType) }
                                ) {
                                    Text("Retry Preview")
                                }
                            }
                        }

                        previewState.previewFile != null -> {
                            PdfRendererPageList(
                                pdfFile = previewState.previewFile,
                                expectedPageCount = previewState.pageCount,
                                initialFirstPageBitmap = previewState.firstPageBitmap,
                                highDetail = highResZoom,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                // Bottom Conversion Bar
                Surface(
                    color = Color(0xFF132238),
                    tonalElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HorizontalDivider(color = Color(0xFF334155))
                        if (isCurrentDocUnlocked) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Visibility,
                                        contentDescription = null,
                                        tint = Color(0xFF34D399),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Premium Unlocked! Close preview to download or share your clean unwatermarked PDF.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFD1FAE5)
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Button(
                                    onClick = onDismiss,
                                    modifier = Modifier.testTag("pdf_preview_done_button")
                                ) {
                                    Text("Done")
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = Color(0xFFFCD34D),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Satisfied with the report layout? Unlock clean, watermark-free PDF download.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFE2E8F0)
                                )
                            }
                            Button(
                                onClick = { onPayAndUnlock(targetTier) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFF59E0B),
                                    contentColor = Color(0xFF0F172A)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("pdf_preview_pay_unlock_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Payment,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Pay $unlockPriceFormatted & Unlock Clean Download",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class CachedPdfPage(
    val imageBitmap: ImageBitmap,
    val sizeKb: Int
)

private val PdfCloseScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private class ManagedPdfRenderer(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer
) {
    private val mutex = Mutex()
    @Volatile
    private var isClosed = false

    val pageCount: Int = renderer.pageCount

    // Bounded 24 MB LRU cache keeps recent pages instant while preventing OOM on long reports
    private val pageCache = object : LruCache<String, CachedPdfPage>(24 * 1024) {
        override fun sizeOf(key: String, value: CachedPdfPage): Int = value.sizeKb
    }

    private fun cacheKey(pageIndex: Int, highDetail: Boolean): String =
        if (highDetail) "${pageIndex}_hi" else "${pageIndex}_std"

    fun seedPage0(imageBitmap: ImageBitmap, sizeKb: Int) {
        if (isClosed) return
        val key = cacheKey(0, highDetail = false)
        if (pageCache.get(key) == null) {
            pageCache.put(key, CachedPdfPage(imageBitmap, sizeKb.coerceAtLeast(1)))
        }
    }

    fun getCachedPage(pageIndex: Int, highDetail: Boolean): ImageBitmap? {
        if (isClosed) return null
        return pageCache.get(cacheKey(pageIndex, highDetail))?.imageBitmap
    }

    suspend fun renderPage(pageIndex: Int, highDetail: Boolean): ImageBitmap? {
        if (isClosed) return null
        val key = cacheKey(pageIndex, highDetail)
        pageCache.get(key)?.let { return it.imageBitmap }

        return withContext(Dispatchers.IO) {
            mutex.withLock {
                if (isClosed) return@withLock null
                pageCache.get(key)?.let { return@withLock it.imageBitmap }

                runCatching {
                    renderer.openPage(pageIndex).use { page ->
                        // Standard mode uses fast 480px width (~35% fewer pixels for Pdfium rasterization);
                        // High-Detail Zoom renders crisp 2x (~1200px) when toggled on.
                        val targetWidth = if (highDetail) {
                            (page.width * 2.0f).toInt().coerceIn(595, 1200)
                        } else {
                            480
                        }
                        val targetHeight = (page.height * (targetWidth.toFloat() / page.width.toFloat())).toInt().coerceAtLeast(1)
                        // Opaque white PDF pages need no alpha channel: RGB_565 halves RAM and doubles LRU page capacity
                        val bmp = createBitmap(targetWidth, targetHeight, Bitmap.Config.RGB_565)
                        val canvas = Canvas(bmp)
                        canvas.drawColor(AndroidColor.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val sizeKb = (bmp.allocationByteCount / 1024).coerceAtLeast(1)
                        val imageBitmap = bmp.asImageBitmap()
                        pageCache.put(key, CachedPdfPage(imageBitmap, sizeKb))
                        imageBitmap
                    }
                }.getOrNull()
            }
        }
    }

    suspend fun prefetchPage(pageIndex: Int, highDetail: Boolean) {
        if (isClosed || pageIndex < 0 || pageIndex >= pageCount) return
        if (pageCache.get(cacheKey(pageIndex, highDetail)) != null) return
        renderPage(pageIndex, highDetail)
    }

    fun closeAsync() {
        if (isClosed) return
        isClosed = true
        pageCache.evictAll()
        PdfCloseScope.launch {
            mutex.withLock {
                runCatching { renderer.close() }
                runCatching { pfd.close() }
            }
        }
    }
}

@Composable
private fun PdfRendererPageList(
    pdfFile: File,
    expectedPageCount: Int,
    initialFirstPageBitmap: Bitmap?,
    highDetail: Boolean,
    modifier: Modifier = Modifier
) {
    val preRenderedPage0 = remember(pdfFile.absolutePath, initialFirstPageBitmap) {
        initialFirstPageBitmap?.asImageBitmap()
    }
    val preRenderedPage0Kb = remember(initialFirstPageBitmap) {
        ((initialFirstPageBitmap?.allocationByteCount ?: 0) / 1024).coerceAtLeast(1)
    }

    var managed by remember(pdfFile.absolutePath, pdfFile.lastModified()) {
        mutableStateOf<ManagedPdfRenderer?>(null)
    }
    var isOpening by remember(pdfFile.absolutePath, pdfFile.lastModified()) {
        mutableStateOf(preRenderedPage0 == null)
    }

    LaunchedEffect(pdfFile.absolutePath, pdfFile.lastModified()) {
        if (preRenderedPage0 == null) {
            isOpening = true
        }
        val opened = withContext(Dispatchers.IO) {
            runCatching {
                val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                ManagedPdfRenderer(pfd, renderer).also { mgr ->
                    if (preRenderedPage0 != null) {
                        mgr.seedPage0(preRenderedPage0, preRenderedPage0Kb)
                    }
                }
            }.getOrNull()
        }
        if (opened != null) {
            // Only block on Page 0 render if we don't already have the pre-rendered cover bitmap
            if (preRenderedPage0 == null && opened.pageCount > 0) {
                opened.renderPage(0, highDetail)
            }
            managed = opened
            isOpening = false
            // Immediately warm Page 1 in background so scrolling off cover is instant
            if (opened.pageCount > 1) {
                opened.prefetchPage(1, highDetail)
            }
        } else {
            isOpening = false
        }
    }

    DisposableEffect(managed) {
        val toClose = managed
        onDispose {
            toClose?.closeAsync()
        }
    }

    val activeRenderer = managed
    if (activeRenderer == null && isOpening && preRenderedPage0 == null) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color(0xFFF59E0B))
        }
        return
    }

    val totalPages = activeRenderer?.pageCount ?: expectedPageCount
    if (totalPages <= 0 || (activeRenderer == null && !isOpening && preRenderedPage0 == null)) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text(
                text = "Unable to open PDF pages for preview.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier.testTag("watermarked_pdf_pages_list"),
        contentPadding = PaddingValues(horizontal = if (highDetail) 6.dp else 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(count = totalPages, key = { idx -> "${pdfFile.name}_$idx" }) { pageIndex ->
            PdfPreviewPageCard(
                managed = activeRenderer,
                pageIndex = pageIndex,
                totalPages = totalPages,
                highDetail = highDetail,
                fallbackPage0Image = if (pageIndex == 0 && !highDetail) preRenderedPage0 else null
            )
        }
    }
}

@Composable
private fun PdfPreviewPageCard(
    managed: ManagedPdfRenderer?,
    pageIndex: Int,
    totalPages: Int,
    highDetail: Boolean,
    fallbackPage0Image: ImageBitmap? = null
) {
    var pageImage by remember(managed, pageIndex, highDetail, fallbackPage0Image) {
        mutableStateOf(managed?.getCachedPage(pageIndex, highDetail) ?: fallbackPage0Image)
    }

    LaunchedEffect(managed, pageIndex, highDetail) {
        val mgr = managed ?: return@LaunchedEffect
        if (pageImage == null) {
            pageImage = mgr.renderPage(pageIndex, highDetail)
        }
        // Delay speculative prefetch briefly so visible pages during fast scroll render first
        if (pageIndex + 1 < totalPages) {
            delay(80L)
            mgr.prefetchPage(pageIndex + 1, highDetail)
        }
    }

    Card(
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Color(0xFF475569)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            val img = pageImage
            if (img != null) {
                Image(
                    bitmap = img,
                    contentDescription = "Watermarked PDF Preview Page ${pageIndex + 1} of $totalPages",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(595f / 842f)
                        .background(Color(0xFFF8FAFC)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Surface(
                color = Color(0xFF0F172A),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Page ${pageIndex + 1} of $totalPages",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFE2E8F0),
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (LoanReportUiState.FREE_FOR_ALL_MODE) {
                            "CLEAN PDF PREVIEW • FREE ACCESS"
                        } else {
                            "WATERMARKED PREVIEW • NO DOWNLOAD"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (LoanReportUiState.FREE_FOR_ALL_MODE) Color(0xFF34D399) else Color(0xFFFCD34D)
                    )
                }
            }
        }
    }
}
