package com.omniforge.apparat.feature.image

import androidx.compose.ui.res.stringResource
import com.omniforge.apparat.R
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.omniforge.apparat.core.jobs.ToolJobs
import com.omniforge.apparat.core.jobs.retained
import com.omniforge.apparat.core.model.ProcessState
import com.omniforge.apparat.core.settings.AppSettings
import com.omniforge.apparat.core.settings.SaveMode
import com.omniforge.apparat.core.theme.*
import com.omniforge.apparat.core.ui.*
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.core.util.SaveItem
import com.omniforge.apparat.engine.image.BATCH_SHRINK_MAX_PHOTOS
import com.omniforge.apparat.engine.image.ImageEngine
import com.omniforge.apparat.engine.image.ImageOutputFormat
import androidx.compose.material.icons.filled.Info
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
import com.omniforge.apparat.engine.image.BitmapDecoder
import com.omniforge.apparat.engine.image.batchSaveNames
import kotlinx.coroutines.launch
import java.io.File

/** Nav route; also the key for this tool's background job and retained state. */
private const val JOB_KEY = "image_convert"

/** How one photo of a several-photo convert came out. [file] is null when it couldn't be converted. */
private data class ConvertResult(
    val name: String,
    val originalBytes: Long,
    val file: File?,
    val error: String? = null
)

@Composable
fun ImageConvertScreen(
    initialUri: Uri? = null,
    onNavigateToTool: ((route: String, uri: Uri) -> Unit)? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var lastHandledInitialUri by retained(JOB_KEY, "lastHandledInitialUri") { mutableStateOf<Uri?>(initialUri) }
    var pendingShareUri by retained(JOB_KEY, "pendingShareUri") { mutableStateOf<Uri?>(null) }

    var selectedUris by retained(JOB_KEY, "selectedUris") { mutableStateOf(listOfNotNull(initialUri)) }
    // Overwriting, the format check and the single result card apply when one photo is picked.
    val selectedUri = selectedUris.singleOrNull()
    var fileName by retained(JOB_KEY, "fileName") { mutableStateOf(initialUri?.let { FileUtils.getFileName(context, it) }) }
    var fileSize by retained(JOB_KEY, "fileSize") { mutableStateOf(initialUri?.let { FileUtils.getFileSize(context, it) }) }
    var targetFormat by retained(JOB_KEY, "targetFormat") { mutableStateOf(ImageOutputFormat.PNG) }
    var saveMode by retained(JOB_KEY, "saveMode") { mutableStateOf(AppSettings(context).defaultSaveMode) }
    var quality by retained(JOB_KEY, "quality") { mutableFloatStateOf(90f) }
    var stripExif by retained(JOB_KEY, "stripExif") { mutableStateOf(true) }
    var results by retained(JOB_KEY, "results") { mutableStateOf<List<ConvertResult>>(emptyList()) }
    var processState by retained(JOB_KEY, "processState") { mutableStateOf<ProcessState>(ProcessState.Idle) }

    fun setPhotos(uris: List<Uri>) {
        val distinct = uris.distinct()
        if (distinct.size > BATCH_SHRINK_MAX_PHOTOS) {
            Toast.makeText(context, context.getString(R.string.batch_max_toast, BATCH_SHRINK_MAX_PHOTOS), Toast.LENGTH_SHORT).show()
        }
        selectedUris = distinct.take(BATCH_SHRINK_MAX_PHOTOS)
        val single = selectedUris.singleOrNull()
        fileName = single?.let { FileUtils.getFileName(context, it) }
        fileSize = single?.let { FileUtils.getFileSize(context, it) }
        pendingShareUri = null
        results = emptyList()
        processState = ProcessState.Idle
    }

    LaunchedEffect(initialUri) {
        if (initialUri != null && initialUri != lastHandledInitialUri) {
            if (ToolJobs.isRunning(JOB_KEY)) {
                pendingShareUri = initialUri
            } else {
                setPhotos(listOf(initialUri))
                lastHandledInitialUri = initialUri
            }
        }
    }

    // Picking replaces the photos; "Add more" appends to them.
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) setPhotos(uris)
    }
    val addPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) setPhotos(selectedUris + uris)
    }
    val busy = processState is ProcessState.Processing

    val isAnimated = remember(selectedUri) {
        selectedUri?.let { runCatching { BitmapDecoder.isAnimated(context, it) }.getOrDefault(false) } ?: false
    }

    val isFormatMismatch = selectedUri != null && !FileUtils.isImageFormatMatching(context, selectedUri!!, targetFormat)
    val allowOverwrite = !isFormatMismatch
    val disallowedReason = if (isFormatMismatch) {
        val inputExt = fileName?.substringAfterLast('.', "")?.uppercase() ?: "original"
        stringResource(R.string.cannot_modify_format, inputExt, targetFormat.name)
    } else null

    ToolScaffold(
        title = stringResource(R.string.tool_image_convert),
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
                                    setPhotos(listOf(pendingUri))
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

            if (selectedUris.size <= 1) {
                FileSelectionCard(
                    fileName = fileName,
                    fileSize = fileSize,
                    placeholderText = stringResource(R.string.imgconv_photo_select),
                    icon = Icons.Default.Image,
                    accentColor = AccentImage,
                    onClick = { if (!busy) picker.launch(arrayOf("image/*")) }
                )
                if (selectedUri != null) {
                    TextButton(onClick = { addPicker.launch(arrayOf("image/*")) }, enabled = !busy) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, tint = AccentImage, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.add_more_photos), color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            } else {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !busy) { addPicker.launch(arrayOf("image/*")) },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, AccentImage)
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AddPhotoAlternate,
                            contentDescription = null,
                            tint = AccentImage,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.add_more_photos),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            )
                            Text(
                                text = stringResource(R.string.selected_tap_add_more, selectedUris.size),
                                style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    selectedUris.forEach { uri ->
                        key(uri) {
                            val name = remember(uri) { FileUtils.getFileName(context, uri) }
                            val size = remember(uri) { FileUtils.getFileSize(context, uri) }
                            PhotoRow(
                                name = name,
                                detail = FileUtils.formatFileSize(size),
                                canRemove = !busy,
                                onRemove = { setPhotos(selectedUris - uri) }
                            )
                        }
                    }
                    TextButton(onClick = { setPhotos(emptyList()) }, enabled = !busy) {
                        Text(stringResource(R.string.clear_all), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            LargePhotoNotice(selectedUri)

            if (isAnimated) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = InfoTint,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.imgconv_animated_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Format Selection
            FormatSelectorRow(
                title = stringResource(R.string.imgconv_target_format),
                // HEIC is listed only on phones that can encode it (CodecSupport); AVIF has no Android encoder.
                formats = listOf(ImageOutputFormat.PNG, ImageOutputFormat.JPEG, ImageOutputFormat.WEBP, ImageOutputFormat.HEIC)
                    .filter { it in ImageOutputFormat.available() }
                    .map { it.extension.removePrefix(".") },
                selectedFormat = targetFormat.extension.removePrefix("."),
                onFormatSelect = { ext -> targetFormat = ImageOutputFormat.fromExtension(ext) },
                accentColor = AccentImage
            )

            // Save Mode (several photos are always saved as copies)
            if (selectedUris.size <= 1) {
                SaveModeSelector(
                    saveMode = saveMode,
                    onSaveModeChange = { saveMode = it },
                    accentColor = AccentImage,
                    allowOverwrite = allowOverwrite,
                    disallowedReason = disallowedReason
                )
            }

            if (targetFormat != ImageOutputFormat.PNG) {
                Card(
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        val isLosslessWebp = targetFormat == ImageOutputFormat.WEBP && quality >= 100f
                        val qualityLabel = if (isLosslessWebp) stringResource(R.string.imgconv_quality_lossless) else stringResource(R.string.imgconv_quality, quality.toInt())
                        Text(
                            text = qualityLabel,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        Slider(
                            value = quality,
                            onValueChange = { quality = it },
                            valueRange = 10f..100f,
                            colors = SliderDefaults.colors(
                            activeTickColor = androidx.compose.ui.graphics.Color.Transparent,
                            inactiveTickColor = androidx.compose.ui.graphics.Color.Transparent,
                                thumbColor = AccentImage,
                                activeTrackColor = AccentImage,
                                inactiveTrackColor = MaterialTheme.colorScheme.outline
                            )
                        )
                    }
                }
            }

            // HEIC is written without EXIF, so there is nothing to keep.
            if (targetFormat != ImageOutputFormat.HEIC) {
                Card(
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    // Checked by default: location and camera details are removed unless unticked.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = stripExif, enabled = !busy, role = Role.Checkbox, onValueChange = { stripExif = it })
                            .padding(start = 4.dp, top = 8.dp, bottom = 8.dp, end = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = stripExif,
                            onCheckedChange = null,
                            enabled = !busy,
                            colors = CheckboxDefaults.colors(
                                checkedColor = AccentImage,
                                checkmarkColor = onPrimaryForAccent(AccentImage)
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.strip_exif_title),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            )
                            Text(
                                text = stringResource(R.string.strip_exif_desc),
                                style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    if (selectedUris.size > 1) {
                        val uris = selectedUris
                        val format = targetFormat
                        val q = quality.toInt()
                        val strip = stripExif
                        results = emptyList()
                        ToolJobs.launch(context, JOB_KEY, context.getString(R.string.tool_image_convert)) { appContext ->
                            val done = mutableListOf<ConvertResult>()
                            var reduced = false
                            uris.forEachIndexed { index, uri ->
                                processState = ProcessState.Processing(index.toFloat() / uris.size, appContext.getString(R.string.imgconv_progress, index + 1, uris.size))
                                val name = FileUtils.getFileName(appContext, uri)
                                val originalBytes = FileUtils.getFileSize(appContext, uri)
                                val result = ImageEngine.convertFormat(
                                    context = appContext,
                                    inputUri = uri,
                                    targetFormat = format,
                                    quality = q,
                                    stripExif = strip,
                                    onReducedResolution = { reduced = true }
                                )
                                done += result.fold(
                                    onSuccess = { file -> ConvertResult(name, originalBytes, file) },
                                    onFailure = { err ->
                                        if (err is kotlinx.coroutines.CancellationException) throw err
                                        ConvertResult(name, originalBytes, null, err.localizedMessage ?: appContext.getString(R.string.batch_unreadable))
                                    }
                                )
                            }
                            results = done.toList()
                            val converted = done.count { it.file != null }
                            val firstFile = done.firstNotNullOfOrNull { it.file }
                            processState = if (firstFile == null) {
                                ProcessState.Error(appContext.getString(R.string.imgconv_failed))
                            } else {
                                val summary = if (converted == done.size) appContext.getString(R.string.imgconv_done_n, converted, format.name)
                                else appContext.getString(R.string.imgconv_done_partial, converted, done.size, format.name)
                                ProcessState.Success(outputFile = firstFile, message = withNote(appContext, summary, reduced))
                            }
                        }
                        return@Button
                    }
                    val uri = selectedUri ?: return@Button
                    ToolJobs.launch(context, JOB_KEY, context.getString(R.string.tool_image_convert)) { appContext ->
                        processState = ProcessState.Processing(0.5f, appContext.getString(R.string.imgconv_converting))
                        var reduced = false
                        val result = ImageEngine.convertFormat(
                            context = appContext,
                            inputUri = uri,
                            targetFormat = targetFormat,
                            quality = quality.toInt(),
                            stripExif = stripExif,
                            onReducedResolution = { reduced = true }
                        )
                        result.fold(
                            onSuccess = { outputFile ->
                                if (saveMode == SaveMode.OVERWRITE_ORIGINAL && allowOverwrite) {
                                    val overwritten = FileUtils.overwriteOriginal(appContext, uri, outputFile)
                                    if (overwritten) {
                                        processState = ProcessState.Success(
                                            outputFile = outputFile,
                                            message = withNote(appContext, appContext.getString(R.string.imgconv_done_overwrite), reduced)
                                        )
                                    } else {
                                        processState = ProcessState.Success(
                                            outputFile = outputFile,
                                            message = withNote(appContext, appContext.getString(R.string.imgconv_done_read_only), reduced)
                                        )
                                    }
                                } else {
                                    processState = ProcessState.Success(
                                        outputFile = outputFile,
                                        message = withNote(appContext, appContext.getString(R.string.imgconv_done, targetFormat.name), reduced)
                                    )
                                }
                            },
                            onFailure = { err ->
                                processState = ProcessState.Error(err.localizedMessage ?: appContext.getString(R.string.imgconv_failed))
                            }
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentImage, contentColor = onPrimaryForAccent(AccentImage)),
                enabled = selectedUris.isNotEmpty() && !busy
            ) {
                Icon(imageVector = Icons.Default.Transform, contentDescription = null, tint = LocalContentColor.current)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (selectedUris.size > 1) stringResource(R.string.imgconv_button_n, selectedUris.size, targetFormat.name)
                    else stringResource(R.string.imgconv_button, targetFormat.name),
                    color = LocalContentColor.current,
                    fontWeight = FontWeight.Bold
                )
            }

            ProcessStateView(state = processState, accentColor = AccentImage)

            val produced = results.filter { it.file != null }
            if (results.isNotEmpty() && !busy) {
                Card(
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        results.forEach { r -> ConvertResultRow(r) }
                        if (produced.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            val extension = produced.first().file!!.extension
                            val saveNames = remember(results) { batchSaveNames(produced.map { it.name }, "_converted", extension) }
                            SaveAllButtons(
                                items = remember(results) {
                                    produced.mapIndexed { i, r -> SaveItem(r.file!!, FileUtils.mimeForFile(r.file), saveNames[i]) }
                                },
                                noun = if (produced.size == 1) stringResource(R.string.noun_photo) else stringResource(R.string.noun_photos)
                            )
                            OutlinedButton(
                                onClick = { FileUtils.shareFiles(context, produced.mapNotNull { it.file }, FileUtils.mimeForFile(produced.first().file!!)) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    if (produced.size == 1) stringResource(R.string.share) else stringResource(R.string.share_all, produced.size),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            } else if (processState is ProcessState.Success && results.isEmpty()) {
                val success = processState as ProcessState.Success
                ResultCard(
                    outputFile = success.outputFile,
                    originalSize = fileSize,
                    message = success.message,
                    saveMimeType = FileUtils.mimeForFile(success.outputFile),
                    saveName = remember(success.outputFile) { FileUtils.outputName(fileName, "photo", "_converted", success.outputFile) },
                    onShare = {
                        FileUtils.shareFile(context, success.outputFile, FileUtils.mimeForFile(success.outputFile))
                    },
                    chainActions = if (onNavigateToTool != null) {
                        listOf(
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

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ConvertResultRow(r: ConvertResult) {
    val (detail, color) = if (r.file == null) {
        (r.error ?: stringResource(R.string.batch_unreadable)) to ErrorRed
    } else {
        "${FileUtils.formatFileSize(r.originalBytes)} → ${FileUtils.formatFileSize(r.file.length())}" to accentText(SuccessGreen)
    }
    Column {
        Text(
            text = r.name,
            style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(text = detail, style = MaterialTheme.typography.bodySmall.copy(color = color, fontWeight = FontWeight.SemiBold))
    }
}

private fun withNote(context: android.content.Context, message: String, reduced: Boolean): String =
    if (reduced) "$message ${context.getString(R.string.reduced_resolution_note)}" else message
