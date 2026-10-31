package com.omniforge.apparat.feature.image

import android.content.res.Resources
import androidx.compose.ui.res.stringResource
import com.omniforge.apparat.R
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omniforge.apparat.core.jobs.ToolJobs
import com.omniforge.apparat.core.jobs.retained
import com.omniforge.apparat.core.model.ProcessState
import com.omniforge.apparat.core.theme.*
import com.omniforge.apparat.core.ui.*
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.engine.image.BUILT_IN_PORTAL_PRESETS
import com.omniforge.apparat.engine.image.BitmapDecoder
import com.omniforge.apparat.engine.image.ImageEngine
import com.omniforge.apparat.engine.image.PORTAL_MAX_KB
import com.omniforge.apparat.engine.image.PORTAL_MAX_SIDE_PX
import com.omniforge.apparat.engine.image.PORTAL_MIN_SIDE_PX
import com.omniforge.apparat.engine.image.PortalPreset
import com.omniforge.apparat.engine.image.PortalPresetStore
import com.omniforge.apparat.engine.image.fitCrop
import com.omniforge.apparat.engine.image.portalPresetError
import com.omniforge.apparat.engine.image.portalSlug
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Nav route; also the key for this tool's background job and retained state. */
private const val JOB_KEY = "portal_photo"

/** Longest side of the on-screen preview; the real crop is taken from a bigger decode. */
private const val PREVIEW_MAX_DIMENSION = 1440

private const val MIN_FRAME_SCALE = 0.2f

@Composable
fun PortalPhotoScreen(
    initialUri: Uri? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val store = remember { PortalPresetStore(context) }

    var lastHandledInitialUri by retained(JOB_KEY, "lastHandledInitialUri") { mutableStateOf<Uri?>(initialUri) }
    var pendingShareUri by retained(JOB_KEY, "pendingShareUri") { mutableStateOf<Uri?>(null) }

    var selectedUri by retained(JOB_KEY, "selectedUri") { mutableStateOf(initialUri) }
    var fileName by retained(JOB_KEY, "fileName") { mutableStateOf(initialUri?.let { FileUtils.getFileName(context, it) }) }
    var fileSize by retained(JOB_KEY, "fileSize") { mutableStateOf(initialUri?.let { FileUtils.getFileSize(context, it) }) }

    var customPresets by remember { mutableStateOf(store.load()) }
    val allPresets = BUILT_IN_PORTAL_PRESETS + customPresets
    var presetName by retained(JOB_KEY, "presetName") { mutableStateOf(BUILT_IN_PORTAL_PRESETS.first().name) }
    val preset = allPresets.firstOrNull { it.name == presetName } ?: BUILT_IN_PORTAL_PRESETS.first()

    // The crop frame: its size as a share of the largest frame that fits, and its centre as fractions.
    var frameScale by retained(JOB_KEY, "frameScale") { mutableFloatStateOf(1f) }
    var frameCx by retained(JOB_KEY, "frameCx") { mutableFloatStateOf(0.5f) }
    var frameCy by retained(JOB_KEY, "frameCy") { mutableFloatStateOf(0.5f) }

    var showCustomForm by retained(JOB_KEY, "showCustomForm") { mutableStateOf(false) }
    var customName by retained(JOB_KEY, "customName") { mutableStateOf("") }
    var customW by retained(JOB_KEY, "customW") { mutableStateOf("") }
    var customH by retained(JOB_KEY, "customH") { mutableStateOf("") }
    var customMin by retained(JOB_KEY, "customMin") { mutableStateOf("") }
    var customMax by retained(JOB_KEY, "customMax") { mutableStateOf("") }

    var processState by retained(JOB_KEY, "processState") { mutableStateOf<ProcessState>(ProcessState.Idle) }

    fun selectFile(uri: Uri) {
        selectedUri = uri
        fileName = FileUtils.getFileName(context, uri)
        fileSize = FileUtils.getFileSize(context, uri)
        frameScale = 1f
        frameCx = 0.5f
        frameCy = 0.5f
        pendingShareUri = null
        processState = ProcessState.Idle
    }

    LaunchedEffect(initialUri) {
        if (initialUri != null && initialUri != lastHandledInitialUri) {
            if (ToolJobs.isRunning(JOB_KEY)) {
                pendingShareUri = initialUri
            } else {
                selectFile(initialUri)
                lastHandledInitialUri = initialUri
            }
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { selectFile(it) }
    }

    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(selectedUri) {
        preview = null
        val uri = selectedUri ?: return@LaunchedEffect
        val bitmap = withContext(Dispatchers.IO) {
            runCatching { BitmapDecoder.decode(context, uri, PREVIEW_MAX_DIMENSION) }.getOrNull()
        }
        if (bitmap == null) {
            Toast.makeText(context, context.getString(R.string.portal_cant_open), Toast.LENGTH_SHORT).show()
        } else {
            preview = bitmap.asImageBitmap()
        }
    }

    ToolScaffold(
        title = stringResource(R.string.tool_portal_photo),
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
                                    selectFile(pendingUri)
                                    lastHandledInitialUri = pendingUri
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
                placeholderText = stringResource(R.string.portal_select),
                icon = Icons.Default.Image,
                accentColor = AccentImage,
                onClick = { picker.launch(arrayOf("image/*")) }
            )

            // Preset picker
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.portal_made_for),
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    allPresets.forEach { p ->
                        FilterChip(
                            selected = p.name == preset.name,
                            onClick = {
                                presetName = p.name
                                processState = ProcessState.Idle
                            },
                            label = { Text(presetLabel(context.resources, p), fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentImage,
                                selectedLabelColor = onPrimaryForAccent(AccentImage)
                            )
                        )
                    }
                    AssistChip(
                        onClick = { showCustomForm = true },
                        label = { Text(stringResource(R.string.portal_custom), fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
                Text(
                    text = "${presetLabel(context.resources, preset)}: ${presetSummary(context.resources, preset)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = InfoTint,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (preset.custom) stringResource(R.string.portal_own_preset) else stringResource(R.string.portal_check_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (preset.custom) {
                        TextButton(onClick = {
                            customPresets = customPresets.filterNot { it.name == preset.name }
                            store.save(customPresets)
                            presetName = BUILT_IN_PORTAL_PRESETS.first().name
                        }) {
                            Text(stringResource(R.string.portal_delete_preset), color = ErrorRed, fontSize = 12.sp)
                        }
                    }
                }
            }

            if (showCustomForm) {
                val w = customW.toIntOrNull()
                val h = customH.toIntOrNull()
                val minKb = customMin.toIntOrNull()
                val maxKb = customMax.toIntOrNull()
                val name = customName.trim()
                // A blank form is not a mistake yet: keep the hint until something is typed.
                val untouched = listOf(customName, customW, customH, customMin, customMax).all { it.isBlank() }
                val formError = when {
                    untouched -> null
                    name.isEmpty() -> stringResource(R.string.portal_err_name)
                    BUILT_IN_PORTAL_PRESETS.any { it.name.equals(name, ignoreCase = true) || presetLabel(context.resources, it).equals(name, ignoreCase = true) } -> stringResource(R.string.portal_err_taken)
                    else -> portalPresetError(w, h, minKb, maxKb)?.let { presetErrorText(it) }
                }
                Card(
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.portal_custom_preset),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        OutlinedTextField(
                            value = customName,
                            onValueChange = { customName = it.replace("|", "").replace("\n", "").take(30) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.portal_name_label)) },
                            singleLine = true,
                            shape = RoundedCornerShape(8.dp)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NumberField(customW, { customW = it }, stringResource(R.string.portal_width), Modifier.weight(1f))
                            NumberField(customH, { customH = it }, stringResource(R.string.portal_height), Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NumberField(customMin, { customMin = it }, stringResource(R.string.portal_min_kb), Modifier.weight(1f))
                            NumberField(customMax, { customMax = it }, stringResource(R.string.portal_max_kb), Modifier.weight(1f))
                        }
                        Text(
                            text = formError ?: stringResource(R.string.portal_kb_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (formError != null) ErrorRed else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val saved = PortalPreset(name, w!!, h!!, minKb, maxKb, custom = true)
                                    // Saving under an existing custom name replaces that preset.
                                    customPresets = customPresets.filterNot { it.name.equals(name, ignoreCase = true) } + saved
                                    store.save(customPresets)
                                    presetName = saved.name
                                    showCustomForm = false
                                    customName = ""
                                    customW = ""
                                    customH = ""
                                    customMin = ""
                                    customMax = ""
                                    processState = ProcessState.Idle
                                },
                                enabled = !untouched && formError == null,
                                colors = ButtonDefaults.buttonColors(containerColor = AccentImage, contentColor = onPrimaryForAccent(AccentImage))
                            ) {
                                Text(stringResource(R.string.portal_save_preset), color = LocalContentColor.current, fontSize = 12.sp)
                            }
                            OutlinedButton(onClick = { showCustomForm = false }) {
                                Text(stringResource(R.string.cancel), fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            preview?.let { image ->
                CropFrame(
                    image = image,
                    aspect = preset.aspect,
                    scale = frameScale,
                    cx = frameCx,
                    cy = frameCy,
                    onChange = { s, x, y ->
                        frameScale = s
                        frameCx = x
                        frameCy = y
                    }
                )
                Card(
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.portal_frame_size, (frameScale * 100).toInt()),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                frameScale = 1f
                                frameCx = 0.5f
                                frameCy = 0.5f
                            }) {
                                Text(stringResource(R.string.reset), color = AccentImage, fontSize = 12.sp)
                            }
                        }
                        Slider(
                            value = frameScale,
                            onValueChange = { frameScale = it },
                            valueRange = MIN_FRAME_SCALE..1f,
                            colors = SliderDefaults.colors(
                                activeTickColor = Color.Transparent,
                                inactiveTickColor = Color.Transparent,
                                thumbColor = AccentImage,
                                activeTrackColor = AccentImage,
                                inactiveTrackColor = MaterialTheme.colorScheme.outline
                            )
                        )
                        Text(
                            text = stringResource(R.string.portal_drag_hint, preset.widthPx, preset.heightPx),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Button(
                onClick = {
                    val uri = selectedUri ?: return@Button
                    val image = preview ?: return@Button
                    val chosen = preset
                    val crop = fitCrop(image.width, image.height, chosen.aspect, frameScale, frameCx, frameCy)
                    ToolJobs.launch(context, JOB_KEY, context.getString(R.string.tool_portal_photo)) { appContext ->
                        processState = ProcessState.Processing(0.5f, appContext.getString(R.string.portal_making, presetLabel(appContext.resources, chosen)))
                        ImageEngine.makePortalPhoto(appContext, uri, crop, chosen).fold(
                            onSuccess = { result ->
                                val notes = buildList {
                                    val size = appContext.getString(
                                        R.string.portal_done_size, chosen.widthPx, chosen.heightPx,
                                        FileUtils.formatFileSize(result.bytes), "%,d".format(result.bytes)
                                    )
                                    val limit = kbRangeText(appContext.resources, chosen)
                                    add(if (limit == null) "$size." else appContext.getString(R.string.portal_done_limit, size, limit))
                                    if (result.padded) {
                                        add(appContext.getString(R.string.portal_padded, chosen.minKb))
                                    }
                                    if (result.upscaled) {
                                        add(appContext.getString(R.string.portal_upscaled, chosen.widthPx, chosen.heightPx))
                                    }
                                }
                                processState = ProcessState.Success(outputFile = result.file, message = notes.joinToString(" "))
                            },
                            onFailure = { err ->
                                processState = ProcessState.Error(err.localizedMessage ?: appContext.getString(R.string.portal_failed))
                            }
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentImage, contentColor = onPrimaryForAccent(AccentImage)),
                enabled = preview != null && processState !is ProcessState.Processing
            ) {
                Icon(imageVector = Icons.Default.Badge, contentDescription = null, tint = LocalContentColor.current)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.portal_make, presetLabel(context.resources, preset)), color = LocalContentColor.current, fontWeight = FontWeight.Bold)
            }

            ProcessStateView(state = processState, accentColor = AccentImage)

            if (processState is ProcessState.Success) {
                val success = processState as ProcessState.Success
                // "portal_ibps_photo_<time>.jpg" → "_ibps_photo", so a restored result keeps its name.
                val suffix = remember(success.outputFile) {
                    "_" + success.outputFile.nameWithoutExtension.removePrefix("portal_").substringBeforeLast('_')
                        .ifEmpty { portalSlug(preset.name) }
                }
                ResultCard(
                    outputFile = success.outputFile,
                    message = success.message,
                    saveMimeType = "image/jpeg",
                    saveName = remember(success.outputFile) { FileUtils.outputName(fileName, "photo", suffix, success.outputFile) },
                    onShare = { FileUtils.shareFile(context, success.outputFile, "image/jpeg") }
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit).take(4)) },
        modifier = modifier,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = RoundedCornerShape(8.dp)
    )
}

/**
 * The photo with the crop frame on top: outside the frame is dimmed. One finger moves the frame,
 * two fingers resize it. The Frame size slider does the same for people who can't pinch.
 */
@Composable
private fun CropFrame(
    image: ImageBitmap,
    aspect: Float,
    scale: Float,
    cx: Float,
    cy: Float,
    onChange: (scale: Float, cx: Float, cy: Float) -> Unit
) {
    val crop = fitCrop(image.width, image.height, aspect, scale, cx, cy)
    val currentCrop by rememberUpdatedState(crop)
    val currentScale by rememberUpdatedState(scale)
    val currentOnChange by rememberUpdatedState(onChange)
    val dim = Color.Black.copy(alpha = 0.55f)
    val frameDescription = stringResource(R.string.portal_crop_desc)
    val imageAspect = image.width.toFloat() / image.height

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(320.dp)
            .semantics { contentDescription = frameDescription }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(image, aspect) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        // The image's on-screen size, same fit as the drawing below.
                        val boxAspect = size.width.toFloat() / size.height
                        val shownW = if (imageAspect > boxAspect) size.width.toFloat() else size.height * imageAspect
                        val shownH = shownW / imageAspect
                        val c = currentCrop
                        val newScale = (currentScale / zoom).coerceIn(MIN_FRAME_SCALE, 1f)
                        val moved = fitCrop(
                            image.width, image.height, aspect, newScale,
                            (c.left + c.right) / 2 + pan.x / shownW,
                            (c.top + c.bottom) / 2 + pan.y / shownH
                        )
                        // Store where the frame really ended up, so dragging past an edge doesn't build up.
                        currentOnChange(newScale, (moved.left + moved.right) / 2, (moved.top + moved.bottom) / 2)
                    }
                }
        ) {
            val boxAspect = size.width / size.height
            val shownW = if (imageAspect > boxAspect) size.width else size.height * imageAspect
            val shownH = shownW / imageAspect
            val x0 = (size.width - shownW) / 2
            val y0 = (size.height - shownH) / 2
            drawImage(
                image = image,
                dstOffset = IntOffset(x0.toInt(), y0.toInt()),
                dstSize = IntSize(shownW.toInt(), shownH.toInt())
            )
            val l = x0 + crop.left * shownW
            val t = y0 + crop.top * shownH
            val r = x0 + crop.right * shownW
            val b = y0 + crop.bottom * shownH
            drawRect(dim, topLeft = Offset(x0, y0), size = Size(shownW, t - y0))
            drawRect(dim, topLeft = Offset(x0, b), size = Size(shownW, y0 + shownH - b))
            drawRect(dim, topLeft = Offset(x0, t), size = Size(l - x0, b - t))
            drawRect(dim, topLeft = Offset(r, t), size = Size(x0 + shownW - r, b - t))
            drawRect(
                color = AccentImage,
                topLeft = Offset(l, t),
                size = Size(r - l, b - t),
                style = Stroke(2.dp.toPx())
            )
        }
    }
}

/** A preset's name in the app's language. [PortalPreset.name] stays English: it also names the saved file. */
private fun presetLabel(res: Resources, preset: PortalPreset): String {
    if (preset.custom) return preset.name
    val portal = preset.name.substringBefore(' ')
    return when (preset.name.substringAfter(' ', "")) {
        "photo" -> res.getString(R.string.portal_preset_photo, portal)
        "signature" -> res.getString(R.string.portal_preset_signature, portal)
        "thumb" -> res.getString(R.string.portal_preset_thumb, portal)
        "declaration" -> res.getString(R.string.portal_preset_declaration, portal)
        else -> res.getString(R.string.portal_preset_passport)
    }
}

/** The preset's size and KB range in the app's language; the engine's own summary stays English. */
private fun presetSummary(res: Resources, preset: PortalPreset): String =
    "${preset.widthPx} × ${preset.heightPx} px" + (kbRangeText(res, preset)?.let { " · $it" } ?: "")

private fun kbRangeText(res: Resources, preset: PortalPreset): String? {
    val min = preset.minKb
    val max = preset.maxKb
    return when {
        min != null && max != null -> res.getString(R.string.portal_kb_range, min, max)
        max != null -> res.getString(R.string.portal_kb_under, max)
        min != null -> res.getString(R.string.portal_kb_over, min)
        else -> null
    }
}

/** [portalPresetError]'s English message, shown in the app's language. */
@Composable
private fun presetErrorText(error: String): String = when {
    error.startsWith("Width") -> stringResource(R.string.portal_err_sides, PORTAL_MIN_SIDE_PX, PORTAL_MAX_SIDE_PX)
    error.startsWith("Sizes") -> stringResource(R.string.portal_err_kb, PORTAL_MAX_KB)
    else -> stringResource(R.string.portal_err_min_max)
}
