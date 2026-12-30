package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.AppConstants
import com.example.data.MaterialFileType
import com.example.util.FileTools
import com.example.util.ResumableUploadEngine
import com.example.viewmodel.ViewerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun MaterialViewerDialog(
    state: ViewerState,
    onDismiss: () -> Unit,
    onDownload: (File?) -> Unit,
    onOpenExternal: (File?) -> Unit
) {
    val context = LocalContext.current
    val material = state.material
    val parsedType = MaterialFileType.safeValueOf(material.fileType)
    val isHugeImage = parsedType.isImage && material.fileSizeBytes > AppConstants.MAX_IN_APP_IMAGE_DECODE_BYTES
    val isExternalOnlyFormat = parsedType == MaterialFileType.ZIP || parsedType.isOfficeDoc || isHugeImage

    var fullScreen by remember { mutableStateOf(false) }
    var showMetadata by remember { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    var pageIndex by remember { mutableIntStateOf(0) }
    var pageCount by remember { mutableIntStateOf(0) }
    var currentBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var renderError by remember { mutableStateOf<String?>(null) }

    var pdfPfd by remember { mutableStateOf<ParcelFileDescriptor?>(null) }
    var pdfRenderer by remember { mutableStateOf<PdfRenderer?>(null) }

    BackHandler {
        if (fullScreen) fullScreen = false else onDismiss()
    }

    // Prepare PDF or Image directly from streamed temp file on disk (no full-file ByteArray in RAM)
    LaunchedEffect(state.tempFile, parsedType) {
        val file = state.tempFile ?: return@LaunchedEffect
        if (!file.exists() || isExternalOnlyFormat) return@LaunchedEffect
        renderError = null
        currentBitmap = null
        if (parsedType.isImage) {
            val bmp = withContext(Dispatchers.IO) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                var sample = 1
                while (bounds.outWidth / sample > 2400 || bounds.outHeight / sample > 2400) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeFile(file.absolutePath, opts)
            }
            if (bmp == null) renderError = "Could not decode image file."
            else currentBitmap = bmp
        } else if (parsedType.isPdf) {
            try {
                try { pdfRenderer?.close() } catch (_: Exception) {}
                try { pdfPfd?.close() } catch (_: Exception) {}
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                pdfPfd = pfd
                val renderer = PdfRenderer(pfd)
                pdfRenderer = renderer
                pageCount = renderer.pageCount
                pageIndex = 0
            } catch (e: Exception) {
                try { file.delete() } catch (_: Exception) {}
                val rawMsg = e.localizedMessage.orEmpty()
                renderError = when {
                    rawMsg.contains("password", ignoreCase = true) ->
                        "This PDF is password-protected and cannot be previewed in-app. Open it externally or in your browser."
                    rawMsg.contains("PDF format", ignoreCase = true) || rawMsg.contains("corrupted", ignoreCase = true) ->
                        "This file is not a valid PDF (it may be restricted on Google Drive or not a PDF). Make sure sharing is set to 'Anyone with the link', or open it in your browser."
                    else -> rawMsg.ifBlank { "Unable to render PDF document." }
                }
            }
        }
    }

    // Render active PDF page
    LaunchedEffect(pdfRenderer, pageIndex) {
        val renderer = pdfRenderer ?: return@LaunchedEffect
        if (pageCount <= 0) return@LaunchedEffect
        val safeIdx = pageIndex.coerceIn(0, pageCount - 1)
        val bmp = withContext(Dispatchers.IO) {
            try {
                renderer.openPage(safeIdx).use { page ->
                    val targetW = (page.width * 2).coerceIn(800, 2000)
                    val targetH = ((targetW.toFloat() / page.width) * page.height).toInt().coerceIn(800, 2800)
                    val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            } catch (_: Exception) {
                null
            }
        }
        if (bmp != null) {
            currentBitmap = bmp
            scale = 1f
            offsetX = 0f
            offsetY = 0f
        } else {
            renderError = "Failed to render page ${safeIdx + 1}."
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try { pdfRenderer?.close() } catch (_: Exception) {}
            try { pdfPfd?.close() } catch (_: Exception) {}
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(if (fullScreen) Color(0xFF0E131B) else MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            // Top bar
            AnimatedVisibility(visible = !fullScreen) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss, modifier = Modifier.testTag("viewer_close_button")) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close viewer")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = material.title,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Sem ${material.semester} • ${material.subject} • ${FileTools.formatFileSize(material.fileSizeBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { showMetadata = !showMetadata }) {
                            Icon(Icons.Rounded.Info, contentDescription = "Document details")
                        }
                        IconButton(onClick = { fullScreen = true }, modifier = Modifier.testTag("viewer_fullscreen_button")) {
                            Icon(Icons.Rounded.Fullscreen, contentDescription = "Full screen")
                        }
                    }
                }
            }

            // Optional metadata panel
            AnimatedVisibility(visible = showMetadata && !fullScreen) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("File: ${material.fileName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        Text("Category: ${material.category}", style = MaterialTheme.typography.bodySmall)
                        Text("Uploaded: ${material.uploadDateLabel.ifBlank { FileTools.formatTimestamp(material.createdAt) }}", style = MaterialTheme.typography.bodySmall)
                        Text("Size: ${FileTools.formatFileSize(material.fileSizeBytes)} • Format: ${material.fileType}", style = MaterialTheme.typography.bodySmall)
                        if (material.description.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(material.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // Content Canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(if (fullScreen) Color(0xFF0E131B) else MaterialTheme.colorScheme.surfaceVariant)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4.5f)
                            scale = newScale
                            if (newScale > 1f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                when {
                    state.isLoading -> {
                        val pct = ResumableUploadEngine.calculateProgressPercent(state.downloadedBytes, state.totalBytes)
                        Column(
                            modifier = Modifier.padding(horizontal = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(12.dp))
                            Text("Loading ${material.fileType}…", style = MaterialTheme.typography.bodyMedium)
                            if (state.totalBytes > 0L && state.downloadedBytes > 0L) {
                                Spacer(Modifier.height(10.dp))
                                LinearProgressIndicator(
                                    progress = { (state.downloadedBytes.toFloat() / state.totalBytes.toFloat()).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "${ResumableUploadEngine.formatMegabytes(state.downloadedBytes)} / ${ResumableUploadEngine.formatMegabytes(state.totalBytes)} ($pct%)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    state.error != null -> {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                state.error,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (material.externalUrl.startsWith("https://", ignoreCase = true)) {
                                    Button(
                                        onClick = { FileTools.openSafeWebUrl(context, material.externalUrl) },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Open in Browser")
                                    }
                                }
                                OutlinedButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.height(48.dp)
                                ) { Text("Close") }
                            }
                        }
                    }
                    isExternalOnlyFormat -> {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                if (parsedType == MaterialFileType.ZIP) Icons.Rounded.FolderZip else Icons.Rounded.Description,
                                contentDescription = null,
                                modifier = Modifier.size(64.dp),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(material.fileName, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(6.dp))
                            val label = when {
                                parsedType == MaterialFileType.ZIP -> "ZIP archive ready to download"
                                parsedType.isOfficeDoc -> "${material.fileType} document — open in Word/PowerPoint or download"
                                else -> "High-resolution image (${FileTools.formatFileSize(material.fileSizeBytes)}) — open externally or download"
                            }
                            Text(
                                "$label (${FileTools.formatFileSize(material.fileSizeBytes)}).",
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (parsedType != MaterialFileType.ZIP) {
                                    OutlinedButton(onClick = { onOpenExternal(state.tempFile) }) {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Open App")
                                    }
                                }
                                Button(onClick = { onDownload(state.tempFile) }) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Download ${material.fileType}")
                                }
                            }
                        }
                    }
                    renderError != null -> {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                renderError!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (material.externalUrl.startsWith("https://", ignoreCase = true)) {
                                    Button(
                                        onClick = { FileTools.openSafeWebUrl(context, material.externalUrl) },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Open in Browser")
                                    }
                                }
                                OutlinedButton(
                                    onClick = { onOpenExternal(state.tempFile) },
                                    modifier = Modifier.height(48.dp)
                                ) { Text("Open Externally") }
                            }
                        }
                    }
                    currentBitmap != null -> {
                        Image(
                            bitmap = currentBitmap!!.asImageBitmap(),
                            contentDescription = material.title,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(8.dp)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = offsetX
                                    translationY = offsetY
                                }
                        )
                    }
                    else -> {
                        CircularProgressIndicator()
                    }
                }

                // Exit fullscreen floating chip
                if (fullScreen) {
                    IconButton(
                        onClick = { fullScreen = false },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    ) {
                        Icon(Icons.Rounded.FullscreenExit, contentDescription = "Exit full screen", tint = Color.White)
                    }
                }
            }

            // Bottom Control Bar
            AnimatedVisibility(visible = !fullScreen) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 4.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (parsedType.isPdf && pageCount > 0) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { if (pageIndex > 0) pageIndex-- },
                                        enabled = pageIndex > 0
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = "Previous page")
                                    }
                                    Text(
                                        text = "Page ${pageIndex + 1} / $pageCount",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    IconButton(
                                        onClick = { if (pageIndex < pageCount - 1) pageIndex++ },
                                        enabled = pageIndex < pageCount - 1
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = "Next page")
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { scale = (scale - 0.5f).coerceAtLeast(1f); if (scale == 1f) { offsetX = 0f; offsetY = 0f } }) {
                                        Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out")
                                    }
                                    Text("${(scale * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                                    IconButton(onClick = { scale = (scale + 0.5f).coerceAtMost(4f) }) {
                                        Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in")
                                    }
                                }
                            }
                        } else if (parsedType.isImage) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { scale = (scale - 0.5f).coerceAtLeast(1f); if (scale == 1f) { offsetX = 0f; offsetY = 0f } }) {
                                    Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out")
                                }
                                Text("${(scale * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                                IconButton(onClick = { scale = (scale + 0.5f).coerceAtMost(4.5f) }) {
                                    Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in")
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onOpenExternal(state.tempFile) },
                                enabled = state.tempFile != null || isExternalOnlyFormat,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open Externally", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Button(
                                onClick = { onDownload(state.tempFile) },
                                enabled = state.tempFile != null || isExternalOnlyFormat,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("viewer_download_button")
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Download")
                            }
                        }
                    }
                }
            }
        }
    }
}
