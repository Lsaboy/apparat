package com.omniforge.apparat.feature.image

import androidx.compose.ui.res.stringResource
import com.omniforge.apparat.R
import androidx.compose.foundation.BorderStroke
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.omniforge.apparat.core.jobs.ToolJobs
import com.omniforge.apparat.core.jobs.retained
import com.omniforge.apparat.core.model.ProcessState
import com.omniforge.apparat.core.theme.*
import com.omniforge.apparat.core.ui.*
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.engine.image.BitmapDecoder
import com.omniforge.apparat.engine.image.DocScan
import com.omniforge.apparat.engine.image.ImageEngine
import com.omniforge.apparat.engine.image.PageEdges
import com.omniforge.apparat.engine.image.ScanMode
import com.omniforge.apparat.engine.image.ScanPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/** Nav route; also the key for this tool's background job and retained state. */
private const val JOB_KEY = "document_scan"

/** Longest side of the photo shown for cropping; the scan itself uses the full photo. */
private const val CROP_PREVIEW_SIZE = 1600

@Composable
fun DocumentScanScreen(
    initialUri: Uri? = null,
    onNavigateToTool: ((String, Uri) -> Unit)? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    var selectedUri by retained(JOB_KEY, "selectedUri") { mutableStateOf<Uri?>(null) }
    var fileName by retained(JOB_KEY, "fileName") { mutableStateOf<String?>(null) }
    var fileSize by retained(JOB_KEY, "fileSize") { mutableStateOf<Long?>(null) }

    var corners by retained(JOB_KEY, "corners") { mutableStateOf(DocScan.FULL_PAGE) }
    // Kept with the corners so that turning the phone doesn't search again and undo a drag.
    var detected by retained(JOB_KEY, "detected") { mutableStateOf<List<ScanPoint>?>(null) }
    var detectedFor by retained(JOB_KEY, "detectedFor") { mutableStateOf<Uri?>(null) }
    var mode by retained(JOB_KEY, "mode") { mutableStateOf(ScanMode.BLACK_WHITE) }
    var strength by retained(JOB_KEY, "strength") { mutableFloatStateOf(0.5f) }
    var lastHandledInitialUri by retained(JOB_KEY, "lastHandledInitialUri") { mutableStateOf<Uri?>(null) }
    var pendingShareUri by retained(JOB_KEY, "pendingShareUri") { mutableStateOf<Uri?>(null) }
    var processState by retained(JOB_KEY, "processState") { mutableStateOf<ProcessState>(ProcessState.Idle) }
    // The camera app may outlive this process, so the path it's writing to has to survive too.
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }

    fun select(uri: Uri, name: String? = FileUtils.getFileName(context, uri)) {
        selectedUri = uri
        fileName = name
        fileSize = FileUtils.getFileSize(context, uri)
        corners = detected?.takeIf { uri == detectedFor } ?: DocScan.FULL_PAGE
        pendingShareUri = null
        processState = ProcessState.Idle
    }

    LaunchedEffect(initialUri) {
        if (initialUri == null) return@LaunchedEffect
        if (initialUri != lastHandledInitialUri) {
            if (ToolJobs.isRunning(JOB_KEY)) {
                pendingShareUri = initialUri
            } else {
                lastHandledInitialUri = initialUri
                select(initialUri)
            }
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { select(it) }
    }

    val camera = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { taken ->
        val file = cameraPath?.let(::File) ?: return@rememberLauncherForActivityResult
        if (taken && file.length() > 0) {
            // Only the newest photo is kept; older ones were either scanned or abandoned.
            if (!ToolJobs.isRunning(JOB_KEY)) file.parentFile?.listFiles()?.filter { it != file }?.forEach { it.delete() }
            select(FileUtils.getContentUri(context, file), file.name)
        } else {
            file.delete()
        }
    }
    val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }

    // A smaller copy of the photo to drag the corners on. It goes through the same decoder as the
    // scan, so it's turned the same way and the corners line up.
    var cropPhoto by remember { mutableStateOf<ImageBitmap?>(null) }
    var cropFailed by remember { mutableStateOf(false) }
    LaunchedEffect(selectedUri) {
        cropPhoto = null
        cropFailed = false
        val uri = selectedUri ?: return@LaunchedEffect
        val decoded = withContext(Dispatchers.IO) {
            runCatching { BitmapDecoder.decode(context, uri, maxDimension = CROP_PREVIEW_SIZE) }.getOrNull()
        }
        cropPhoto = decoded?.asImageBitmap()
        cropFailed = decoded == null
        if (decoded == null || uri == detectedFor) return@LaunchedEffect
        val found = withContext(Dispatchers.Default) { findPage(decoded) }
        detected = found
        detectedFor = uri
        // Whoever got a corner moved before the search finished keeps their crop.
        if (found != null && corners == DocScan.FULL_PAGE) corners = found
    }

    val quadIsValid = DocScan.isValidQuad(corners)

    ToolScaffold(
        title = stringResource(R.string.tool_document_scan),
        categoryName = stringResource(R.string.category_image),
        accentColor = AccentImage,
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
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.incoming_shared_photo, pendingName ?: ""),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.scan_job_running),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    ToolJobs.cancel(JOB_KEY)
                                    lastHandledInitialUri = pendingUri
                                    select(pendingUri, pendingName)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentImage, contentColor = onPrimaryForAccent(AccentImage))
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

            FileSelectionCard(
                fileName = fileName,
                fileSize = fileSize,
                placeholderText = stringResource(R.string.scan_select),
                icon = Icons.Default.Image,
                accentColor = AccentImage,
                onClick = { picker.launch(arrayOf("image/*")) }
            )

            if (hasCamera) {
                OutlinedButton(
                    onClick = {
                        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
                        val file = File(dir, "scan_${System.currentTimeMillis()}.jpg")
                        cameraPath = file.path
                        try {
                            camera.launch(FileUtils.getContentUri(context, file))
                        } catch (e: ActivityNotFoundException) {
                            Toast.makeText(context, context.getString(R.string.scan_no_camera), Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, AccentImage)
                ) {
                    Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = AccentImage)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.scan_take_photo), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                }
            }

            LargePhotoNotice(selectedUri, maxPixels = 16_000_000L)

            if (selectedUri != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Until the search for this photo finishes, what's in `detected` belongs to the last one.
                    val found = detected?.takeIf { detectedFor == selectedUri }
                    val startingCorners = found ?: DocScan.FULL_PAGE
                    Text(
                        text = stringResource(
                            when {
                                found != null && corners == found -> R.string.scan_edges_found
                                detectedFor == selectedUri && detected == null && corners == DocScan.FULL_PAGE -> R.string.scan_edges_not_found
                                else -> R.string.scan_crop_hint
                            }
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    // Reset goes back to the page we found; from there, the other way out is the whole photo.
                    val wholePhotoNext = corners == startingCorners && corners != DocScan.FULL_PAGE
                    val canPress = wholePhotoNext || corners != startingCorners
                    TextButton(
                        onClick = { corners = if (wholePhotoNext) DocScan.FULL_PAGE else startingCorners },
                        enabled = canPress
                    ) {
                        Text(
                            stringResource(if (wholePhotoNext) R.string.scan_whole_photo else R.string.scan_reset_corners),
                            color = if (canPress) AccentImage else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                val photo = cropPhoto
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        // The cropper keeps its own margin, for the half of each handle off the photo.
                        .padding(if (photo != null) 0.dp else 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        photo != null -> CornerCropper(
                            photo = photo,
                            corners = corners,
                            valid = quadIsValid,
                            onCornersChange = {
                                corners = it
                                if (processState !is ProcessState.Processing) processState = ProcessState.Idle
                            }
                        )
                        cropFailed -> Text(
                            stringResource(R.string.scan_preview_failed),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(vertical = 48.dp)
                        )
                        else -> CircularProgressIndicator(color = AccentImage, modifier = Modifier.padding(vertical = 48.dp))
                    }
                }

                if (!quadIsValid) {
                    Text(
                        text = stringResource(R.string.scan_bad_corners),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            Card(
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.scan_style),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            ScanMode.BLACK_WHITE to R.string.scan_mode_bw,
                            ScanMode.GRAY to R.string.scan_mode_gray,
                            ScanMode.COLOR to R.string.scan_mode_color
                        ).forEach { (m, label) ->
                            FilterChip(
                                selected = mode == m,
                                onClick = {
                                    mode = m
                                    if (processState !is ProcessState.Processing) processState = ProcessState.Idle
                                },
                                label = { Text(stringResource(label), fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentImage,
                                    selectedLabelColor = onPrimaryForAccent(AccentImage)
                                )
                            )
                        }
                    }
                    Text(
                        text = stringResource(
                            when (mode) {
                                ScanMode.BLACK_WHITE -> R.string.scan_mode_bw_hint
                                ScanMode.GRAY -> R.string.scan_mode_gray_hint
                                ScanMode.COLOR -> R.string.scan_mode_color_hint
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.scan_strength, (strength * 100).roundToInt()),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Slider(
                        value = strength,
                        onValueChange = { strength = it },
                        valueRange = 0f..1f,
                        steps = 9,
                        colors = SliderDefaults.colors(
                            activeTickColor = Color.Transparent,
                            inactiveTickColor = Color.Transparent,
                            thumbColor = AccentImage,
                            activeTrackColor = AccentImage,
                            inactiveTrackColor = MaterialTheme.colorScheme.outline
                        )
                    )
                }
            }

            Button(
                onClick = {
                    val uri = selectedUri ?: return@Button
                    val scanCorners = corners
                    val scanMode = mode
                    val scanStrength = strength
                    ToolJobs.launch(context, JOB_KEY, context.getString(R.string.tool_document_scan)) { appContext ->
                        val message = appContext.getString(R.string.scan_progress)
                        processState = ProcessState.Processing(0f, message)
                        val result = ImageEngine.scanDocument(
                            context = appContext,
                            inputUri = uri,
                            corners = scanCorners,
                            mode = scanMode,
                            strength = scanStrength,
                            onProgress = { processState = ProcessState.Processing(it, message) }
                        )
                        result.fold(
                            onSuccess = { outputFile ->
                                processState = ProcessState.Success(
                                    outputFile = outputFile,
                                    message = appContext.getString(R.string.scan_done)
                                )
                            },
                            onFailure = { err ->
                                processState = ProcessState.Error(err.localizedMessage ?: appContext.getString(R.string.scan_failed))
                            }
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentImage, contentColor = onPrimaryForAccent(AccentImage)),
                enabled = selectedUri != null && quadIsValid && processState !is ProcessState.Processing
            ) {
                Icon(imageVector = Icons.Default.DocumentScanner, contentDescription = null, tint = LocalContentColor.current)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.scan_button), color = LocalContentColor.current, fontWeight = FontWeight.Bold)
            }

            ProcessStateView(state = processState, accentColor = AccentImage)

            if (processState is ProcessState.Success) {
                val success = processState as ProcessState.Success
                // The crop preview fills most of the screen above the button, so the result lands
                // below the fold; scroll it up so the scan doesn't look like it did nothing.
                val resultView = remember { BringIntoViewRequester() }
                var scrolledTo by rememberSaveable { mutableStateOf<String?>(null) }
                LaunchedEffect(success.outputFile) {
                    if (scrolledTo != success.outputFile.path) {
                        resultView.bringIntoView()
                        scrolledTo = success.outputFile.path
                    }
                }
                Box(Modifier.bringIntoViewRequester(resultView)) {
                    ResultCard(
                        outputFile = success.outputFile,
                        originalSize = fileSize,
                        message = success.message,
                        saveMimeType = FileUtils.mimeForFile(success.outputFile),
                        saveName = remember(success.outputFile) { FileUtils.outputName(fileName, "scan", "_scanned", success.outputFile) },
                        onShare = {
                            FileUtils.shareFile(context, success.outputFile, FileUtils.mimeForFile(success.outputFile))
                        },
                        chainActions = if (onNavigateToTool != null) {
                            listOf(
                                ToolChainAction(
                                    label = stringResource(R.string.tool_images_to_pdf),
                                    icon = Icons.Default.PictureAsPdf,
                                    onClick = {
                                        val uri = FileUtils.getContentUri(context, success.outputFile)
                                        onNavigateToTool("images_to_pdf", uri)
                                    }
                                ),
                                ToolChainAction(
                                    label = stringResource(R.string.tool_image_shrink_short),
                                    icon = Icons.Default.Compress,
                                    onClick = {
                                        val uri = FileUtils.getContentUri(context, success.outputFile)
                                        onNavigateToTool("image_shrink", uri)
                                    }
                                )
                            )
                        } else emptyList()
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

/** The page in [photo], or null if there's no clear one (or the bitmap's pixels can't be read). */
private fun findPage(photo: Bitmap): List<ScanPoint>? = runCatching {
    val scale = PageEdges.WORK_SIZE.toFloat() / maxOf(photo.width, photo.height)
    val small = Bitmap.createScaledBitmap(
        photo,
        (photo.width * scale).roundToInt().coerceAtLeast(1),
        (photo.height * scale).roundToInt().coerceAtLeast(1),
        true
    )
    val pixels = IntArray(small.width * small.height)
    small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
    PageEdges.find(pixels, small.width, small.height)
}.getOrNull()

/**
 * [photo] with the four [corners] drawn over it. Each corner can be dragged; while one is held, a
 * magnifier away from the finger shows exactly where it sits.
 */
@Composable
private fun CornerCropper(
    photo: ImageBitmap,
    corners: List<ScanPoint>,
    valid: Boolean,
    onCornersChange: (List<ScanPoint>) -> Unit
) {
    val density = LocalDensity.current
    val latestCorners by rememberUpdatedState(corners)
    var active by remember { mutableStateOf<Int?>(null) }
    val lineColor = if (valid) AccentImage else MaterialTheme.colorScheme.error
    val magnifierBackground = MaterialTheme.colorScheme.surface

    // Corners sit on the photo's edges, so half of each handle hangs off it: the touch area takes in
    // this margin too, or a handle grabbed by its outer half would scroll the page instead.
    val margin = 24.dp
    BoxWithConstraints(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val marginPx = with(density) { margin.toPx() }
        val maxW = constraints.maxWidth - 2 * marginPx
        val maxH = with(density) { 440.dp.toPx() }
        val scale = minOf(maxW / photo.width, maxH / photo.height)
        val shown = Size(photo.width * scale, photo.height * scale)

        Box(
            modifier = Modifier
                .pointerInput(photo, shown) {
                    val grabRadius = 40.dp.toPx()
                    val origin = Offset(marginPx, marginPx)
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val points = latestCorners.map { origin + Offset(it.x * shown.width, it.y * shown.height) }
                        val nearest = points.indices.minByOrNull { (points[it] - down.position).getDistance() }
                            ?: return@awaitEachGesture
                        if ((points[nearest] - down.position).getDistance() > grabRadius) return@awaitEachGesture
                        // Not grabbing near a corner leaves the touch to the page scroll.
                        down.consume()
                        val grabOffset = points[nearest] - down.position
                        active = nearest
                        drag(down.id) { change ->
                            change.consume()
                            val p = change.position + grabOffset - origin
                            val moved = ScanPoint(
                                (p.x / shown.width).coerceIn(0f, 1f),
                                (p.y / shown.height).coerceIn(0f, 1f)
                            )
                            onCornersChange(latestCorners.toMutableList().also { it[nearest] = moved })
                        }
                        active = null
                    }
                }
                .padding(margin)
                .size(with(density) { shown.width.toDp() }, with(density) { shown.height.toDp() })
        ) {
            Image(
                bitmap = photo,
                contentDescription = stringResource(R.string.scan_preview),
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                val points = corners.map { Offset(it.x * size.width, it.y * size.height) }
                val quad = Path().apply {
                    moveTo(points[0].x, points[0].y)
                    for (i in 1..3) lineTo(points[i].x, points[i].y)
                    close()
                }
                // Dim everything that will be cut away.
                val outside = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(androidx.compose.ui.geometry.Rect(Offset.Zero, size))
                    addPath(quad)
                }
                drawPath(outside, Color.Black.copy(alpha = 0.45f))
                drawPath(quad, lineColor, style = Stroke(width = 2.dp.toPx()))

                points.forEachIndexed { i, p ->
                    val r = if (i == active) 13.dp.toPx() else 10.dp.toPx()
                    drawCircle(Color.White, radius = r, center = p)
                    drawCircle(lineColor, radius = r, center = p, style = Stroke(width = 3.dp.toPx()))
                }

                val held = active ?: return@Canvas
                val corner = points[held]
                val radius = 56.dp.toPx()
                val gap = 44.dp.toPx()
                val zoom = 3f
                // Above the finger when there's room. Otherwise beside it, towards the middle of
                // the photo: below would be under the finger.
                val above = corner.y - gap - 2 * radius >= -16.dp.toPx()
                val centre = if (above) {
                    Offset(corner.x.coerceIn(radius, size.width - radius), corner.y - gap - radius)
                } else {
                    val side = if (corner.x < size.width / 2) 1f else -1f
                    Offset(
                        corner.x + side * (gap + radius),
                        corner.y.coerceIn(radius, maxOf(radius, size.height - radius))
                    )
                }
                val circle = Path().apply {
                    addOval(androidx.compose.ui.geometry.Rect(centre, radius))
                }
                clipPath(circle) {
                    drawRect(magnifierBackground)
                    withTransform({
                        translate(centre.x - corner.x * zoom, centre.y - corner.y * zoom)
                        scale(zoom, zoom, pivot = Offset.Zero)
                    }) {
                        drawImage(
                            photo,
                            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                        )
                        drawPath(quad, lineColor, style = Stroke(width = 2.dp.toPx() / zoom))
                    }
                    val arm = 10.dp.toPx()
                    val crossWidth = 1.5.dp.toPx()
                    drawLine(lineColor, centre - Offset(arm, 0f), centre + Offset(arm, 0f), crossWidth)
                    drawLine(lineColor, centre - Offset(0f, arm), centre + Offset(0f, arm), crossWidth)
                }
                drawCircle(Color.White, radius = radius, center = centre, style = Stroke(width = 3.dp.toPx()))
                drawCircle(lineColor, radius = radius + 1.5.dp.toPx(), center = centre, style = Stroke(width = 1.dp.toPx()))
            }
        }
    }
}
