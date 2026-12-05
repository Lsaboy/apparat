package com.omniforge.apparat.feature.utilities

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omniforge.apparat.core.jobs.ToolJobs
import com.omniforge.apparat.core.jobs.retained
import com.omniforge.apparat.core.model.ProcessState
import com.omniforge.apparat.core.theme.AccentUtility
import com.omniforge.apparat.core.ui.*
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.engine.common.RedactBox
import com.omniforge.apparat.engine.common.RedactEngine
import com.omniforge.apparat.engine.common.RedactStyle
import com.omniforge.apparat.engine.image.BitmapDecoder
import com.omniforge.apparat.engine.pdf.PdfEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val JOB_KEY = "redact_studio"

@Composable
fun RedactScreen(
    initialUri: Uri? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    var lastHandledInitialUri by retained(JOB_KEY, "lastHandledInitialUri") { mutableStateOf<Uri?>(initialUri) }
    var selectedUri by retained(JOB_KEY, "selectedUri") { mutableStateOf(initialUri) }
    var fileName by retained(JOB_KEY, "fileName") { mutableStateOf(initialUri?.let { FileUtils.getFileName(context, it) }) }
    var fileSize by retained(JOB_KEY, "fileSize") { mutableStateOf(initialUri?.let { FileUtils.getFileSize(context, it) }) }
    var isPdf by retained(JOB_KEY, "isPdf") {
        mutableStateOf(
            initialUri?.let {
                val mime = context.contentResolver.getType(it)
                mime == "application/pdf" || FileUtils.getFileName(context, it).endsWith(".pdf", ignoreCase = true)
            } ?: false
        )
    }

    var inputPassword by retained(JOB_KEY, "inputPassword") { mutableStateOf<String?>(null) }
    var pageCount by retained(JOB_KEY, "pageCount") { mutableIntStateOf(1) }
    var currentPage by retained(JOB_KEY, "currentPage") { mutableIntStateOf(0) }
    var selectedStyle by retained(JOB_KEY, "selectedStyle") { mutableStateOf(RedactStyle.SOLID_BLACK) }
    var boxes by retained(JOB_KEY, "boxes") { mutableStateOf<List<RedactBox>>(emptyList()) }
    var processState by retained(JOB_KEY, "processState") { mutableStateOf<ProcessState>(ProcessState.Idle) }

    var previewFile by remember { mutableStateOf<File?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var aspectRatio by remember { mutableFloatStateOf(0.75f) }

    fun select(uri: Uri) {
        val name = FileUtils.getFileName(context, uri)
        val mime = context.contentResolver.getType(uri)
        val pdf = mime == "application/pdf" || name.endsWith(".pdf", ignoreCase = true)
        selectedUri = uri
        fileName = name
        fileSize = FileUtils.getFileSize(context, uri)
        isPdf = pdf
        inputPassword = null
        pageCount = 1
        currentPage = 0
        boxes = emptyList()
        previewFile?.delete()
        previewFile = null
        previewBitmap = null
        processState = if (pdf) ProcessState.Processing(0f, "Opening PDF...") else ProcessState.Idle
    }

    LaunchedEffect(initialUri) {
        if (initialUri != null && initialUri != lastHandledInitialUri && !ToolJobs.isRunning(JOB_KEY)) {
            lastHandledInitialUri = initialUri
            select(initialUri)
        }
    }

    // Load PDF preview copy once password is resolved
    LaunchedEffect(selectedUri, isPdf, inputPassword) {
        val uri = selectedUri ?: return@LaunchedEffect
        if (!isPdf) return@LaunchedEffect
        val pwd = inputPassword ?: return@LaunchedEffect
        if (previewFile != null) return@LaunchedEffect

        PdfEngine.previewCopy(context.applicationContext, uri, pwd)
            .onSuccess {
                previewFile = it
                processState = ProcessState.Idle
            }
            .onFailure {
                processState = ProcessState.Error(it.localizedMessage ?: "Could not open PDF preview")
            }
    }

    // Render active preview bitmap (image or PDF page)
    LaunchedEffect(selectedUri, isPdf, previewFile, currentPage) {
        val uri = selectedUri ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            if (!isPdf) {
                runCatching {
                    val bmp = BitmapDecoder.decode(context.applicationContext, uri, maxDimension = 1080)
                    withContext(Dispatchers.Main) {
                        previewBitmap = bmp
                        aspectRatio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1)).coerceIn(0.3f, 3f)
                    }
                }
            } else {
                val file = previewFile ?: return@withContext
                runCatching {
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            val count = renderer.pageCount
                            val pageIdx = currentPage.coerceIn(0, (count - 1).coerceAtLeast(0))
                            renderer.openPage(pageIdx).use { page ->
                                val w = 720
                                val h = (w * page.height.toFloat() / page.width).toInt().coerceAtLeast(100)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(AndroidColor.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                withContext(Dispatchers.Main) {
                                    pageCount = count
                                    previewBitmap = bmp
                                    aspectRatio = (page.width.toFloat() / page.height.coerceAtLeast(1)).coerceIn(0.3f, 3f)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { previewFile?.delete() }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { select(it) }
    }

    ToolScaffold(
        title = "Redact & Censor",
        categoryName = "Quick Utilities",
        accentColor = AccentUtility,
        onBack = onBack,
        jobKey = JOB_KEY
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(modifier = Modifier.height(4.dp))
            val busy = processState is ProcessState.Processing

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = com.omniforge.apparat.core.theme.InfoTint, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Drag over sensitive info to draw Blackout, Mosaic, or Whiteout boxes. Redacted PDF pages are flattened into images so hidden text cannot be copied.",
                        style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                }
            }

            FileSelectionCard(
                fileName = fileName,
                fileSize = fileSize,
                placeholderText = "Select Image or PDF to Redact",
                icon = Icons.Default.VisibilityOff,
                accentColor = AccentUtility,
                onClick = { if (!busy) picker.launch(arrayOf("image/*", "application/pdf")) }
            )

            if (isPdf && selectedUri != null) {
                PdfPasswordGate(
                    uri = selectedUri,
                    fileName = fileName,
                    needsCheck = inputPassword == null,
                    accentColor = AccentUtility,
                    onReady = { password, count ->
                        inputPassword = password
                        pageCount = count
                    },
                    onFailed = { msg ->
                        selectedUri = null
                        processState = ProcessState.Error(msg)
                    }
                )
            }

            if (previewBitmap != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "REDACTION STYLE",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                        BraunSegmentedControl(
                            options = RedactStyle.entries,
                            selectedOption = selectedStyle,
                            onOptionSelected = { selectedStyle = it },
                            labelForOption = { it.label }
                        )

                        if (isPdf && pageCount > 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { if (currentPage > 0) currentPage-- },
                                    enabled = currentPage > 0 && !busy
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Previous page")
                                }
                                Text(
                                    "Page ${currentPage + 1} of $pageCount",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                )
                                IconButton(
                                    onClick = { if (currentPage < pageCount - 1) currentPage++ },
                                    enabled = currentPage < pageCount - 1 && !busy
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next page")
                                }
                            }
                        }

                        var canvasSize by remember { mutableStateOf(IntSize.Zero) }
                        var dragStart by remember { mutableStateOf<Offset?>(null) }
                        var dragEnd by remember { mutableStateOf<Offset?>(null) }

                        val currentBmp = previewBitmap
                        if (currentBmp != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(aspectRatio)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White)
                                    .onSizeChanged { canvasSize = it }
                                    .pointerInput(currentPage, selectedStyle, busy) {
                                        if (busy) return@pointerInput
                                        detectDragGestures(
                                            onDragStart = { offset ->
                                                dragStart = offset
                                                dragEnd = offset
                                            },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                dragEnd = change.position
                                            },
                                            onDragEnd = {
                                                val s = dragStart
                                                val e = dragEnd
                                                if (s != null && e != null && canvasSize.width > 0 && canvasSize.height > 0) {
                                                    val norm = RedactEngine.normalizeBounds(
                                                        s.x / canvasSize.width,
                                                        s.y / canvasSize.height,
                                                        e.x / canvasSize.width,
                                                        e.y / canvasSize.height
                                                    )
                                                    if ((norm[2] - norm[0]) > 0.015f && (norm[3] - norm[1]) > 0.015f) {
                                                        boxes = boxes + RedactBox(
                                                            pageIndex = currentPage,
                                                            leftNorm = norm[0],
                                                            topNorm = norm[1],
                                                            rightNorm = norm[2],
                                                            bottomNorm = norm[3],
                                                            style = selectedStyle
                                                        )
                                                    }
                                                }
                                                dragStart = null
                                                dragEnd = null
                                            },
                                            onDragCancel = {
                                                dragStart = null
                                                dragEnd = null
                                            }
                                        )
                                    }
                            ) {
                                Image(
                                    bitmap = currentBmp.asImageBitmap(),
                                    contentDescription = "Document preview",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.FillBounds
                                )
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    boxes.filter { it.pageIndex == currentPage }.forEach { box ->
                                        val left = box.leftNorm * size.width
                                        val top = box.topNorm * size.height
                                        val w = (box.rightNorm - box.leftNorm) * size.width
                                        val h = (box.bottomNorm - box.topNorm) * size.height
                                        val fill = when (box.style) {
                                            RedactStyle.SOLID_BLACK -> Color.Black
                                            RedactStyle.SOLID_WHITE -> Color.White
                                            RedactStyle.MOSAIC -> Color(0xCC333333)
                                        }
                                        drawRect(color = fill, topLeft = Offset(left, top), size = Size(w, h))
                                        drawRect(
                                            color = AccentUtility,
                                            topLeft = Offset(left, top),
                                            size = Size(w, h),
                                            style = Stroke(width = 2.dp.toPx())
                                        )
                                    }

                                    val ds = dragStart
                                    val de = dragEnd
                                    if (ds != null && de != null) {
                                        val l = minOf(ds.x, de.x).coerceIn(0f, size.width)
                                        val t = minOf(ds.y, de.y).coerceIn(0f, size.height)
                                        val r = maxOf(ds.x, de.x).coerceIn(0f, size.width)
                                        val b = maxOf(ds.y, de.y).coerceIn(0f, size.height)
                                        drawRect(
                                            color = AccentUtility.copy(alpha = 0.35f),
                                            topLeft = Offset(l, t),
                                            size = Size(r - l, b - t)
                                        )
                                        drawRect(
                                            color = AccentUtility,
                                            topLeft = Offset(l, t),
                                            size = Size(r - l, b - t),
                                            style = Stroke(width = 2.dp.toPx())
                                        )
                                    }
                                }
                            }
                        }

                        val pageBoxesCount = boxes.count { it.pageIndex == currentPage }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Drag on preview to redact ($pageBoxesCount on this page, ${boxes.size} total)",
                                style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                                modifier = Modifier.weight(1f)
                            )
                            Row {
                                IconButton(
                                    onClick = {
                                        val lastIdx = boxes.indexOfLast { it.pageIndex == currentPage }
                                        if (lastIdx >= 0) {
                                            boxes = boxes.toMutableList().apply { removeAt(lastIdx) }
                                        }
                                    },
                                    enabled = pageBoxesCount > 0 && !busy
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo last box")
                                }
                                IconButton(
                                    onClick = { boxes = boxes.filterNot { it.pageIndex == currentPage } },
                                    enabled = pageBoxesCount > 0 && !busy
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Clear page")
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val uri = selectedUri ?: return@Button
                    val currentBoxes = boxes
                    val pdfMode = isPdf
                    val pwd = inputPassword.orEmpty()
                    ToolJobs.launch(context, JOB_KEY, "Redact & Censor") { appContext ->
                        processState = ProcessState.Processing(0.1f, "Applying redactions...")
                        val res = if (pdfMode) {
                            RedactEngine.redactPdf(
                                context = appContext,
                                uri = uri,
                                password = pwd,
                                boxes = currentBoxes,
                                onProgress = { p, msg -> processState = ProcessState.Processing(p, msg) }
                            )
                        } else {
                            RedactEngine.redactImage(
                                context = appContext,
                                uri = uri,
                                boxes = currentBoxes
                            )
                        }
                        res.fold(
                            onSuccess = { out ->
                                processState = ProcessState.Success(
                                    out,
                                    "Applied ${currentBoxes.size} redaction(s) (${FileUtils.formatFileSize(out.length())})"
                                )
                            },
                            onFailure = { err ->
                                processState = ProcessState.Error(err.localizedMessage ?: "Failed to redact file")
                            }
                        )
                    }
                },
                enabled = selectedUri != null && boxes.isNotEmpty() && !busy && (!isPdf || inputPassword != null),
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentUtility, contentColor = MaterialTheme.colorScheme.onPrimary),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(Icons.Default.VisibilityOff, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (boxes.isEmpty()) "Draw a box to redact" else "Apply ${boxes.size} Redaction(s)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }

            val success = processState as? ProcessState.Success
            if (success != null) {
                val mime = if (isPdf) "application/pdf" else "image/jpeg"
                val ext = if (isPdf) ".pdf" else ".jpg"
                ResultCard(
                    outputFile = success.outputFile,
                    originalSize = fileSize,
                    message = success.message,
                    saveMimeType = mime,
                    saveName = "redacted$ext",
                    onShare = { FileUtils.shareFile(context, success.outputFile, mime) },
                    onOpenFile = { FileUtils.openFile(context, success.outputFile, mime) }
                )
            } else {
                ProcessStateView(state = processState, accentColor = AccentUtility)
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
