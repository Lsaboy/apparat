package com.omniforge.apparat.feature.pdf

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.omniforge.apparat.R
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.omniforge.apparat.core.jobs.ToolJobs
import com.omniforge.apparat.core.jobs.retained
import com.omniforge.apparat.core.model.ProcessState
import com.omniforge.apparat.core.theme.*
import com.omniforge.apparat.core.ui.*
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.engine.image.BitmapDecoder
import com.omniforge.apparat.engine.pdf.PdfEngine
import com.omniforge.apparat.engine.pdf.SIGN_DEFAULT_WIDTH
import com.omniforge.apparat.engine.pdf.SIGN_MAX_WIDTH
import com.omniforge.apparat.engine.pdf.SIGN_MIN_WIDTH
import com.omniforge.apparat.engine.pdf.SignPlacement
import com.omniforge.apparat.engine.pdf.SignatureStore
import com.omniforge.apparat.engine.pdf.cleanSignaturePhoto
import com.omniforge.apparat.engine.pdf.placeSignature
import com.omniforge.apparat.engine.pdf.signBoxToPdf
import com.omniforge.apparat.engine.pdf.signDateFontSize
import com.omniforge.apparat.engine.pdf.signDateLabel
import com.omniforge.apparat.engine.pdf.signDateOrigin
import com.omniforge.apparat.engine.pdf.signDateTextWidth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/** Nav route; also the key for this tool's background job and retained state. */
private const val JOB_KEY = "pdf_sign"

/** Signature photos are decoded this large: plenty for a signature, quick to clean up. */
private const val PHOTO_MAX_SIDE = 1200

@Composable
fun PdfSignScreen(
    initialUri: Uri? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { SignatureStore(context) }

    var lastHandledInitialUri by retained(JOB_KEY, "lastHandledInitialUri") { mutableStateOf<Uri?>(initialUri) }
    var pendingShareUri by retained(JOB_KEY, "pendingShareUri") { mutableStateOf<Uri?>(null) }

    var selectedUri by retained(JOB_KEY, "selectedUri") { mutableStateOf(initialUri) }
    var fileName by retained(JOB_KEY, "fileName") { mutableStateOf(initialUri?.let { FileUtils.getFileName(context, it) }) }
    var fileSize by retained(JOB_KEY, "fileSize") { mutableStateOf(initialUri?.let { FileUtils.getFileSize(context, it) }) }

    // Verified password for selectedUri ("" = none); null until PdfPasswordGate has checked.
    var currentPassword by retained(JOB_KEY, "currentPassword") { mutableStateOf<String?>(null) }
    var pageCount by retained(JOB_KEY, "pageCount") { mutableStateOf<Int?>(null) }

    var pageIndex by retained(JOB_KEY, "pageIndex") { mutableStateOf(0) }
    var centerX by retained(JOB_KEY, "centerX") { mutableStateOf(0.7f) }
    var centerY by retained(JOB_KEY, "centerY") { mutableStateOf(0.85f) }
    var widthFraction by retained(JOB_KEY, "widthFraction") { mutableStateOf(SIGN_DEFAULT_WIDTH) }
    var everyPage by retained(JOB_KEY, "everyPage") { mutableStateOf(false) }
    var addDate by retained(JOB_KEY, "addDate") { mutableStateOf(false) }
    // Bumped whenever the saved signature changes, so it's read again.
    var signatureVersion by retained(JOB_KEY, "signatureVersion") { mutableStateOf(0) }

    var processState by retained(JOB_KEY, "processState") {
        mutableStateOf<ProcessState>(if (initialUri != null) ProcessState.Processing(0f, context.getString(R.string.opening_pdf)) else ProcessState.Idle)
    }

    var signature by remember { mutableStateOf<ImageBitmap?>(null) }
    var showPad by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var signatureBusy by remember { mutableStateOf(false) }

    LaunchedEffect(signatureVersion) {
        signature = withContext(Dispatchers.IO) { runCatching { store.load() }.getOrNull() }?.asImageBitmap()
    }

    fun selectFile(uri: Uri) {
        selectedUri = uri
        fileName = FileUtils.getFileName(context, uri)
        fileSize = FileUtils.getFileSize(context, uri)
        pendingShareUri = null
        currentPassword = null
        pageCount = null
        pageIndex = 0
        processState = ProcessState.Processing(0f, context.getString(R.string.opening_pdf))
    }

    LaunchedEffect(initialUri) {
        if (initialUri != null && initialUri != lastHandledInitialUri) {
            if (ToolJobs.isRunning(JOB_KEY)) {
                pendingShareUri = initialUri
            } else {
                lastHandledInitialUri = initialUri
                selectFile(initialUri)
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? -> uri?.let { selectFile(it) } }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        signatureBusy = true
        scope.launch {
            val problem = withContext(Dispatchers.IO) {
                try {
                    val bitmap = BitmapDecoder.decode(context, uri, PHOTO_MAX_SIDE)
                    val w = bitmap.width
                    val h = bitmap.height
                    val argb = IntArray(w * h)
                    bitmap.getPixels(argb, 0, w, 0, 0, w, h)
                    bitmap.recycle()
                    val cleaned = cleanSignaturePhoto(argb, w, h)
                        ?: return@withContext context.getString(R.string.sign_no_signature_in_photo)
                    store.save(cleaned)
                    null
                } catch (e: IllegalArgumentException) {
                    e.localizedMessage ?: context.getString(R.string.cant_open_photo)
                } catch (e: Exception) {
                    context.getString(R.string.cant_open_photo)
                }
            }
            signatureBusy = false
            if (problem != null) {
                Toast.makeText(context, problem, Toast.LENGTH_LONG).show()
            } else {
                signatureVersion++
            }
        }
    }

    // A password-free copy of the PDF for drawing pages; replaced when the file changes.
    var previewFile by remember { mutableStateOf<File?>(null) }
    LaunchedEffect(selectedUri, currentPassword) {
        previewFile?.delete()
        previewFile = null
        val uri = selectedUri ?: return@LaunchedEffect
        val password = currentPassword ?: return@LaunchedEffect
        previewFile = PdfEngine.previewCopy(context, uri, password).getOrNull()
    }
    DisposableEffect(Unit) {
        onDispose { previewFile?.delete() }
    }

    val safeIndex = pageIndex.coerceIn(0, ((pageCount ?: 1) - 1).coerceAtLeast(0))
    var page by remember { mutableStateOf<PdfEngine.PagePreview?>(null) }
    var pageFailed by remember { mutableStateOf(false) }
    LaunchedEffect(previewFile, safeIndex) {
        pageFailed = false
        val file = previewFile
        if (file == null) {
            page = null
            return@LaunchedEffect
        }
        // The old bitmap isn't recycled here: it may still be on screen until the new one lands.
        val result = PdfEngine.renderPage(file, safeIndex, 1000)
        page = result.getOrNull()
        pageFailed = result.isFailure
    }

    val fileReady = selectedUri != null && currentPassword != null

    ToolScaffold(
        title = stringResource(R.string.tool_pdf_sign),
        categoryName = stringResource(R.string.category_pdf),
        accentColor = AccentPdf,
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

            pendingShareUri?.let { pendingUri ->
                val pendingName = remember(pendingUri) { FileUtils.getFileName(context, pendingUri) }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.incoming_shared_file, pendingName),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.job_running_switch),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    ToolJobs.cancel(JOB_KEY)
                                    lastHandledInitialUri = pendingUri
                                    selectFile(pendingUri)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentPdf, contentColor = onPrimaryForAccent(AccentPdf))
                            ) {
                                Text(stringResource(R.string.switch_to_new_file), color = LocalContentColor.current, fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    lastHandledInitialUri = pendingUri
                                    pendingShareUri = null
                                }
                            ) {
                                Text(stringResource(R.string.dismiss), fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            PdfPasswordGate(
                uri = selectedUri,
                fileName = fileName,
                needsCheck = currentPassword == null,
                accentColor = AccentPdf,
                onReady = { password, count ->
                    currentPassword = password
                    pageCount = count
                    processState = ProcessState.Idle
                },
                onFailed = { message ->
                    selectedUri = null
                    fileName = null
                    fileSize = null
                    pageCount = null
                    processState = ProcessState.Error(message)
                }
            )

            val details = when {
                pageCount != null && fileSize != null && fileSize!! > 0 ->
                    pluralStringResource(R.plurals.pages_count, pageCount!!, pageCount!!) + " • " + FileUtils.formatFileSize(fileSize!!)
                pageCount != null -> pluralStringResource(R.plurals.pages_count, pageCount!!, pageCount!!)
                fileSize != null && fileSize!! > 0 -> FileUtils.formatFileSize(fileSize!!)
                else -> null
            }

            FileSelectionCard(
                fileName = fileName,
                fileSize = fileSize,
                fileDetails = details,
                placeholderText = stringResource(R.string.select_pdf),
                icon = Icons.Default.PictureAsPdf,
                accentColor = AccentPdf,
                onClick = { filePicker.launch(arrayOf("application/pdf")) }
            )

            SignatureCard(
                signature = signature,
                busy = signatureBusy,
                onDraw = { showPad = true },
                onPhoto = { photoPicker.launch(arrayOf("image/*")) },
                onRemove = { confirmRemove = true }
            )

            val sig = signature
            val shown = page
            if (fileReady && sig != null) {
                val count = pageCount ?: 1
                Card(
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SectionLabel(stringResource(R.string.sign_where))
                        if (count > 1) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { pageIndex = (safeIndex - 1).coerceAtLeast(0) },
                                    enabled = safeIndex > 0
                                ) {
                                    Icon(Icons.Default.ChevronLeft, contentDescription = stringResource(R.string.previous_page))
                                }
                                Text(
                                    text = stringResource(R.string.page_x_of_y, safeIndex + 1, count),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                                IconButton(
                                    onClick = { pageIndex = (safeIndex + 1).coerceAtMost(count - 1) },
                                    enabled = safeIndex < count - 1
                                ) {
                                    Icon(Icons.Default.ChevronRight, contentDescription = stringResource(R.string.next_page))
                                }
                            }
                        }

                        when {
                            shown != null -> PagePlacement(
                                page = shown,
                                signature = sig,
                                centerX = centerX,
                                centerY = centerY,
                                widthFraction = widthFraction,
                                dateText = if (addDate) signDateLabel() else null,
                                onMove = { x, y, w ->
                                    centerX = x
                                    centerY = y
                                    widthFraction = w
                                }
                            )
                            pageFailed -> Text(
                                text = stringResource(R.string.sign_preview_failed),
                                style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                            else -> Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(200.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = AccentPdf)
                            }
                        }

                        Text(
                            text = stringResource(R.string.sign_move_hint),
                            style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.size),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.width(48.dp)
                            )
                            Slider(
                                value = widthFraction,
                                onValueChange = { widthFraction = it },
                                valueRange = SIGN_MIN_WIDTH..SIGN_MAX_WIDTH,
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { contentDescription = context.getString(R.string.sign_size_desc) },
                                colors = SliderDefaults.colors(
                                    activeTickColor = Color.Transparent,
                                    inactiveTickColor = Color.Transparent,
                                    thumbColor = AccentPdf,
                                    activeTrackColor = AccentPdf
                                )
                            )
                        }

                        if (count > 1) {
                            val everyPageLabel = stringResource(R.string.every_page)
                            val thisPageLabel = stringResource(R.string.this_page)
                            SectionLabel(stringResource(R.string.sign_section))
                            BraunSegmentedControl(
                                options = listOf(false, true),
                                selectedOption = everyPage,
                                onOptionSelected = { everyPage = it },
                                labelForOption = { if (it) everyPageLabel else thisPageLabel }
                            )
                        }

                        SwitchRow(
                            title = stringResource(R.string.sign_add_date),
                            subtitle = signDateLabel(),
                            checked = addDate,
                            onCheckedChange = { addDate = it }
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.Info, contentDescription = null, tint = AccentPdf, modifier = Modifier.size(18.dp))
                Text(
                    text = if (!currentPassword.isNullOrEmpty()) {
                        stringResource(R.string.no_password_after)
                    } else {
                        stringResource(R.string.sign_original_unchanged)
                    },
                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }

            val canRun = fileReady && signature != null && !signatureBusy && processState !is ProcessState.Processing

            Button(
                onClick = {
                    val uri = selectedUri ?: return@Button
                    val password = currentPassword ?: ""
                    val count = pageCount ?: 1
                    val all = everyPage && count > 1
                    val placement = SignPlacement(safeIndex, centerX, centerY, widthFraction, all)
                    val date = if (addDate) signDateLabel() else null
                    ToolJobs.launch(context, JOB_KEY, context.getString(R.string.tool_pdf_sign)) { appContext ->
                        processState = ProcessState.Processing(0.5f, appContext.getString(R.string.signing))
                        PdfEngine.signPdf(appContext, uri, SignatureStore(appContext).file, placement, date, password).fold(
                            onSuccess = { outputFile ->
                                processState = ProcessState.Success(
                                    outputFile = outputFile,
                                    message = if (all) appContext.getString(R.string.signed_all_pages, count) else appContext.getString(R.string.signed_page, placement.pageIndex + 1)
                                )
                            },
                            onFailure = { err ->
                                processState = ProcessState.Error(err.localizedMessage ?: appContext.getString(R.string.sign_failed))
                            }
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentPdf, contentColor = onPrimaryForAccent(AccentPdf)),
                enabled = canRun
            ) {
                Icon(imageVector = Icons.Default.Draw, contentDescription = null, tint = LocalContentColor.current)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.tool_pdf_sign),
                    color = LocalContentColor.current,
                    fontWeight = FontWeight.Bold
                )
            }

            ProcessStateView(state = processState, accentColor = AccentPdf)

            if (processState is ProcessState.Success) {
                val success = processState as ProcessState.Success
                ResultCard(
                    outputFile = success.outputFile,
                    originalSize = null, // one small image; the size barely moves
                    message = success.message,
                    saveMimeType = FileUtils.mimeForFile(success.outputFile),
                    saveName = remember(success.outputFile) { FileUtils.outputName(fileName, "document", "_signed", success.outputFile) },
                    onShare = {
                        FileUtils.shareFile(context, success.outputFile, FileUtils.mimeForFile(success.outputFile))
                    }
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showPad) {
        SignaturePadDialog(
            onDismiss = { showPad = false },
            onDone = { pixels ->
                showPad = false
                signatureBusy = true
                scope.launch {
                    val saved = withContext(Dispatchers.IO) { runCatching { store.save(pixels) }.isSuccess }
                    signatureBusy = false
                    if (saved) {
                        signatureVersion++
                    } else {
                        Toast.makeText(context, context.getString(R.string.sign_save_failed), Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.sign_remove_title)) },
            text = { Text(stringResource(R.string.sign_remove_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    scope.launch {
                        withContext(Dispatchers.IO) { store.delete() }
                        signatureVersion++
                    }
                }) { Text(stringResource(R.string.remove), color = ErrorRed) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false }) {
                    Text(stringResource(R.string.cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }
}

/** The saved signature, or how to add one. */
@Composable
private fun SignatureCard(
    signature: ImageBitmap?,
    busy: Boolean,
    onDraw: () -> Unit,
    onPhoto: () -> Unit,
    onRemove: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, if (signature != null) AccentPdf else MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionLabel(stringResource(R.string.sign_yours))
            if (signature != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // White like paper, so blue or black ink reads the same in the dark theme.
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(72.dp)
                            .background(Color.White, RoundedCornerShape(6.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = signature,
                            contentDescription = stringResource(R.string.sign_saved_desc),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    IconButton(onClick = onRemove, enabled = !busy) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.sign_remove))
                    }
                }
                Text(
                    text = stringResource(R.string.sign_saved_note),
                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                )
            } else {
                Text(
                    text = stringResource(R.string.sign_how),
                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }
            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = AccentPdf)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onDraw,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Default.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(if (signature != null) R.string.sign_draw_again else R.string.sign_draw), fontSize = 13.sp)
                }
                OutlinedButton(
                    onClick = onPhoto,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.sign_use_photo), fontSize = 13.sp)
                }
            }
        }
    }
}

/**
 * The page with the signature on it. Dragging the signature moves it, a pinch resizes it and a
 * tap puts it where you tapped; a drag elsewhere on the page scrolls the screen. The page is kept
 * to about 400dp high.
 */
@Composable
private fun PagePlacement(
    page: PdfEngine.PagePreview,
    signature: ImageBitmap,
    centerX: Float,
    centerY: Float,
    widthFraction: Float,
    dateText: String?,
    onMove: (Float, Float, Float) -> Unit
) {
    val density = LocalDensity.current
    val pageAspect = page.widthPt / page.heightPt
    val previewDesc = stringResource(R.string.sign_preview_desc)
    val sigAspect = signature.width.toFloat() / signature.height
    // Read inside the gesture handlers, which outlive a single composition.
    val latest by rememberUpdatedState(Triple(centerX, centerY, widthFraction))
    val latestMove by rememberUpdatedState(onMove)

    BoxWithConstraints(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val boxW = min(maxWidth, 400.dp * pageAspect)
        val boxH = boxW / pageAspect
        val wPx = with(density) { boxW.toPx() }
        val hPx = with(density) { boxH.toPx() }
        val box = placeSignature(wPx, hPx, sigAspect, widthFraction, centerX, centerY)

        Box(
            modifier = Modifier
                .size(boxW, boxH)
                .border(1.dp, MaterialTheme.colorScheme.outline)
                .pointerInput(wPx, hPx, sigAspect) {
                    detectTapGestures { tap ->
                        val (_, _, w) = latest
                        val moved = placeSignature(wPx, hPx, sigAspect, w, tap.x / wPx, tap.y / hPx)
                        latestMove(moved.centerX, moved.centerY, w)
                    }
                }
                .pointerInput(wPx, hPx, sigAspect) {
                    // One finger moves the signature only when it starts on it, so a drag on the
                    // rest of the page still scrolls the screen. Two fingers pinch it anywhere.
                    val grab = 16.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val (x0, y0, w0) = latest
                        val start = placeSignature(wPx, hPx, sigAspect, w0, x0, y0)
                        var active = down.position.x in (start.left * wPx - grab)..(start.right * wPx + grab) &&
                            down.position.y in (start.top * hPx - grab)..(start.bottom * hPx + grab)
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.any { it.isConsumed }) break
                            if (event.changes.count { it.pressed } > 1) active = true
                            if (active) {
                                val pan = event.calculatePan()
                                val zoom = event.calculateZoom()
                                if (pan != Offset.Zero || zoom != 1f) {
                                    val (x, y, w) = latest
                                    val newW = (w * zoom).coerceIn(SIGN_MIN_WIDTH, SIGN_MAX_WIDTH)
                                    // Store the clamped centre, so dragging past an edge doesn't build up.
                                    val moved = placeSignature(wPx, hPx, sigAspect, newW, x + pan.x / wPx, y + pan.y / hPx)
                                    latestMove(moved.centerX, moved.centerY, newW)
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .semantics { contentDescription = previewDesc }
        ) {
            Image(
                bitmap = page.bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
            val leftPx = box.left * wPx
            val topPx = box.top * hPx
            Image(
                bitmap = signature,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                    .size(
                        with(density) { ((box.right - box.left) * wPx).toDp() },
                        with(density) { ((box.bottom - box.top) * hPx).toDp() }
                    )
                    .border(1.dp, AccentPdf)
            )
            if (dateText != null) {
                // Same maths as the PDF, in points, then scaled to the preview.
                val rect = signBoxToPdf(box, page.widthPt, page.heightPt)
                val fontSize = signDateFontSize(rect.width)
                val (x, y) = signDateOrigin(rect, signDateTextWidth(fontSize), fontSize, page.widthPt, page.heightPt)
                val scale = wPx / page.widthPt
                val fontPx = fontSize * scale
                Text(
                    text = dateText,
                    style = TextStyle(
                        color = Color(0xFF262626),
                        fontSize = with(density) { fontPx.toSp() },
                        lineHeight = with(density) { fontPx.toSp() }
                    ),
                    maxLines = 1,
                    softWrap = false,
                    // The PDF gives the baseline; a line box's top sits about one font size above it.
                    modifier = Modifier.offset {
                        IntOffset((x * scale).roundToInt(), ((page.heightPt - y) * scale - fontPx * 0.9f).roundToInt())
                    }
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
    )
}

@Composable
private fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface)
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                uncheckedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                checkedThumbColor = onPrimaryForAccent(AccentPdf),
                checkedTrackColor = AccentPdf
            )
        )
    }
}
