package com.omniforge.apparat.feature.image

import androidx.compose.ui.res.stringResource
import com.omniforge.apparat.R
import androidx.compose.foundation.BorderStroke
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.omniforge.apparat.core.jobs.ToolJobs
import com.omniforge.apparat.core.jobs.retained
import com.omniforge.apparat.core.model.ProcessState
import com.omniforge.apparat.core.settings.AppSettings
import com.omniforge.apparat.core.settings.SaveMode
import com.omniforge.apparat.core.theme.*
import com.omniforge.apparat.core.ui.*
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.engine.image.ImageEngine
import com.omniforge.apparat.engine.image.ImageOutputFormat
import androidx.compose.material.icons.filled.Info
import androidx.compose.ui.unit.sp
import com.omniforge.apparat.engine.image.BitmapDecoder
import kotlinx.coroutines.launch

/** Nav route; also the key for this tool's background job and retained state. */
private const val JOB_KEY = "image_shrink"

private const val MIN_TARGET_KB = 5
private const val MAX_TARGET_KB = 20000
private val TARGET_KB_PRESETS = listOf(20, 50, 100, 200, 500)

/** Largest side kept when decoding for a size target; the search shrinks further only if it must. */
private const val TARGET_MODE_MAX_DIMENSION = 4096

@Composable
fun ImageShrinkScreen(
    initialUri: Uri? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var lastHandledInitialUri by retained(JOB_KEY, "lastHandledInitialUri") { mutableStateOf<Uri?>(initialUri) }
    var pendingShareUri by retained(JOB_KEY, "pendingShareUri") { mutableStateOf<Uri?>(null) }

    var selectedUri by retained(JOB_KEY, "selectedUri") { mutableStateOf(initialUri) }
    var fileName by retained(JOB_KEY, "fileName") { mutableStateOf(initialUri?.let { FileUtils.getFileName(context, it) }) }
    var fileSize by retained(JOB_KEY, "fileSize") { mutableStateOf(initialUri?.let { FileUtils.getFileSize(context, it) }) }

    var outputFormat by retained(JOB_KEY, "outputFormat") { mutableStateOf(ImageOutputFormat.JPEG) }
    var saveMode by retained(JOB_KEY, "saveMode") { mutableStateOf(AppSettings(context).defaultSaveMode) }

    var quality by retained(JOB_KEY, "quality") { mutableFloatStateOf(75f) }
    var maxDimension by retained(JOB_KEY, "maxDimension") { mutableFloatStateOf(1920f) }
    var stripExif by retained(JOB_KEY, "stripExif") { mutableStateOf(true) }

    // "Target size" mode: shrink to under N KB (portal upload limits) instead of picking sliders.
    var targetMode by retained(JOB_KEY, "targetMode") { mutableStateOf(false) }
    var targetKbText by retained(JOB_KEY, "targetKbText") { mutableStateOf("100") }
    val targetKb = targetKbText.toIntOrNull()?.takeIf { it in MIN_TARGET_KB..MAX_TARGET_KB }

    var processState by retained(JOB_KEY, "processState") { mutableStateOf<ProcessState>(ProcessState.Idle) }

    LaunchedEffect(initialUri) {
        if (initialUri != null && initialUri != lastHandledInitialUri) {
            if (ToolJobs.isRunning(JOB_KEY)) {
                pendingShareUri = initialUri
            } else {
                selectedUri = initialUri
                fileName = FileUtils.getFileName(context, initialUri)
                fileSize = FileUtils.getFileSize(context, initialUri)
                lastHandledInitialUri = initialUri
                pendingShareUri = null
                processState = ProcessState.Idle
            }
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            selectedUri = it
            fileName = FileUtils.getFileName(context, it)
            fileSize = FileUtils.getFileSize(context, it)
            pendingShareUri = null
            processState = ProcessState.Idle
        }
    }

    val isAnimated = remember(selectedUri) {
        selectedUri?.let { runCatching { BitmapDecoder.isAnimated(context, it) }.getOrDefault(false) } ?: false
    }

    // Target-size output is always JPEG (the only format whose size the quality slider controls).
    val effectiveFormat = if (targetMode) ImageOutputFormat.JPEG else outputFormat

    val isFormatMismatch = selectedUri != null && !FileUtils.isImageFormatMatching(context, selectedUri!!, effectiveFormat)
    val allowOverwrite = !isFormatMismatch
    val disallowedReason = if (isFormatMismatch) {
        val inputExt = fileName?.substringAfterLast('.', "")?.uppercase() ?: stringResource(R.string.original_word)
        stringResource(R.string.cannot_modify_format, inputExt, effectiveFormat.name)
    } else null

    ToolScaffold(
        title = stringResource(R.string.tool_image_shrink),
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
                                    selectedUri = pendingUri
                                    fileName = pendingName
                                    fileSize = FileUtils.getFileSize(context, pendingUri)
                                    lastHandledInitialUri = pendingUri
                                    pendingShareUri = null
                                    processState = ProcessState.Idle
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
                placeholderText = stringResource(R.string.shrink_select),
                icon = Icons.Default.Image,
                accentColor = AccentImage,
                onClick = { picker.launch(arrayOf("image/*")) }
            )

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
                            text = stringResource(R.string.shrink_animated_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Mode: manual sliders, or "make it under N KB"
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !targetMode,
                    onClick = { targetMode = false },
                    label = { Text(stringResource(R.string.shrink_manual), fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentImage,
                        selectedLabelColor = onPrimaryForAccent(AccentImage)
                    )
                )
                FilterChip(
                    selected = targetMode,
                    onClick = { targetMode = true },
                    label = { Text(stringResource(R.string.shrink_target_mode), fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentImage,
                        selectedLabelColor = onPrimaryForAccent(AccentImage)
                    )
                )
            }

            if (!targetMode) {
            // Quick Presets
            val presets = listOf(
                Triple(stringResource(R.string.shrink_preset_compact), 1000f, Pair(70f, ImageOutputFormat.JPEG)),
                Triple(stringResource(R.string.shrink_preset_chat), 1600f, Pair(80f, ImageOutputFormat.WEBP)),
                Triple(stringResource(R.string.shrink_preset_email), 1920f, Pair(85f, ImageOutputFormat.JPEG)),
                Triple(stringResource(R.string.shrink_preset_max), 3840f, Pair(95f, ImageOutputFormat.JPEG))
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.shrink_quick_presets),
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
                    AssistChip(
                        onClick = { targetMode = true; if (targetKb == null) targetKbText = "100" },
                        label = { Text(stringResource(R.string.shrink_portal_hint), fontSize = 12.sp) }
                    )
                    presets.forEach { (name, dim, settings) ->
                        val (q, fmt) = settings
                        val isSelected = maxDimension == dim && quality == q && outputFormat == fmt
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                maxDimension = dim
                                quality = q
                                outputFormat = fmt
                            },
                            label = { Text(name, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentImage,
                                selectedLabelColor = onPrimaryForAccent(AccentImage)
                            )
                        )
                    }
                }
            }

            // Format Selection Row
            FormatSelectorRow(
                title = stringResource(R.string.output_format),
                // HEIC is listed only on phones that can encode it (CodecSupport); AVIF has no Android encoder.
                formats = listOf(ImageOutputFormat.JPEG, ImageOutputFormat.WEBP, ImageOutputFormat.PNG, ImageOutputFormat.HEIC)
                    .filter { it in ImageOutputFormat.available() }
                    .map { it.extension.removePrefix(".") },
                selectedFormat = outputFormat.extension.removePrefix("."),
                onFormatSelect = { ext -> outputFormat = ImageOutputFormat.fromExtension(ext) },
                accentColor = AccentImage
            )

            }

            // Save Mode Preference
            SaveModeSelector(
                saveMode = saveMode,
                onSaveModeChange = { saveMode = it },
                accentColor = AccentImage,
                allowOverwrite = allowOverwrite,
                disallowedReason = disallowedReason
            )

            // Compression Settings Card
            Card(
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    if (targetMode) {
                        Text(
                            text = stringResource(R.string.shrink_to_under),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TARGET_KB_PRESETS.forEach { kb ->
                                FilterChip(
                                    selected = targetKb == kb,
                                    onClick = { targetKbText = kb.toString() },
                                    label = { Text(stringResource(R.string.kb_value, kb), fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AccentImage,
                                        selectedLabelColor = onPrimaryForAccent(AccentImage)
                                    )
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = targetKbText,
                            onValueChange = { targetKbText = it.filter(Char::isDigit).take(5) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.shrink_custom_kb)) },
                            singleLine = true,
                            isError = targetKb == null,
                            supportingText = {
                                Text(
                                    if (targetKb == null) stringResource(R.string.shrink_kb_range, MIN_TARGET_KB, MAX_TARGET_KB)
                                    else stringResource(R.string.shrink_target_explain),
                                    color = if (targetKb == null) ErrorRed else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(8.dp)
                        )
                    } else {
                    val isLosslessPng = outputFormat == ImageOutputFormat.PNG
                    val isLosslessWebp = outputFormat == ImageOutputFormat.WEBP && quality >= 100f
                    val qualityLabel = when {
                        isLosslessPng -> stringResource(R.string.quality_lossless_png)
                        isLosslessWebp -> stringResource(R.string.quality_lossless_webp)
                        else -> stringResource(R.string.quality_percent, quality.toInt())
                    }
                    Text(
                        text = qualityLabel,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = if (isLosslessPng) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Slider(
                        value = quality,
                        onValueChange = { quality = it },
                        valueRange = 10f..100f,
                        steps = 17,
                        enabled = !isLosslessPng,
                        colors = SliderDefaults.colors(
                            activeTickColor = androidx.compose.ui.graphics.Color.Transparent,
                            inactiveTickColor = androidx.compose.ui.graphics.Color.Transparent,
                            thumbColor = AccentImage,
                            activeTrackColor = AccentImage,
                            inactiveTrackColor = MaterialTheme.colorScheme.outline
                        )
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = stringResource(R.string.shrink_max_dimension, maxDimension.toInt()),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Slider(
                        value = maxDimension,
                        onValueChange = { maxDimension = it },
                        valueRange = 720f..3840f,
                        steps = 0,
                        colors = SliderDefaults.colors(
                            activeTickColor = androidx.compose.ui.graphics.Color.Transparent,
                            inactiveTickColor = androidx.compose.ui.graphics.Color.Transparent,
                            thumbColor = AccentImage,
                            activeTrackColor = AccentImage,
                            inactiveTrackColor = MaterialTheme.colorScheme.outline
                        )
                    )

                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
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
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = stripExif,
                            onCheckedChange = { stripExif = it },
                            colors = SwitchDefaults.colors(
                                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                                uncheckedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                checkedThumbColor = onPrimaryForAccent(AccentImage),
                                checkedTrackColor = AccentImage
                            )
                        )
                    }
                }
            }

            Button(
                onClick = {
                    val uri = selectedUri ?: return@Button
                    ToolJobs.launch(context, JOB_KEY, context.getString(R.string.tool_image_shrink)) { appContext ->
                        processState = ProcessState.Processing(0.5f, appContext.getString(R.string.shrink_optimizing))
                        val limitKb = if (targetMode) targetKb else null
                        val result = if (limitKb != null) {
                            ImageEngine.shrinkToTargetKb(
                                context = appContext,
                                inputUri = uri,
                                targetKb = limitKb,
                                maxDimension = TARGET_MODE_MAX_DIMENSION,
                                stripExif = stripExif
                            )
                        } else {
                            ImageEngine.shrinkImage(
                                context = appContext,
                                inputUri = uri,
                                quality = quality.toInt(),
                                maxDimension = maxDimension.toInt(),
                                stripExif = stripExif,
                                targetFormat = outputFormat
                            )
                        }
                        result.fold(
                            onSuccess = { outputFile ->
                                val origBytes = if ((fileSize ?: 0L) > 0L) fileSize!! else {
                                    runCatching { appContext.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } }.getOrNull() ?: 0L
                                }
                                val newBytes = outputFile.length()

                                if (limitKb != null && newBytes > limitKb * 1000L) {
                                    processState = ProcessState.Success(
                                        outputFile = outputFile,
                                        message = appContext.getString(R.string.shrink_unreachable, limitKb, FileUtils.formatFileSize(newBytes))
                                    )
                                } else if (origBytes > 0L && newBytes >= origBytes) {
                                    processState = ProcessState.Success(
                                        outputFile = outputFile,
                                        message = if (limitKb != null) {
                                            appContext.getString(R.string.shrink_already_under, limitKb, FileUtils.formatFileSize(origBytes))
                                        } else {
                                            appContext.getString(R.string.shrink_already_optimized, FileUtils.formatFileSize(newBytes))
                                        }
                                    )
                                } else if (saveMode == SaveMode.OVERWRITE_ORIGINAL && allowOverwrite) {
                                    val overwritten = FileUtils.overwriteOriginal(appContext, uri, outputFile)
                                    if (overwritten) {
                                        processState = ProcessState.Success(
                                            outputFile = outputFile,
                                            message = appContext.getString(R.string.shrink_overwritten)
                                        )
                                    } else {
                                        processState = ProcessState.Success(
                                            outputFile = outputFile,
                                            message = appContext.getString(R.string.original_read_only_processed)
                                        )
                                    }
                                } else {
                                    processState = ProcessState.Success(
                                        outputFile = outputFile,
                                        message = if (limitKb != null) {
                                            appContext.getString(R.string.shrink_done_limit, FileUtils.formatFileSize(newBytes), limitKb)
                                        } else {
                                            appContext.getString(R.string.shrink_done)
                                        }
                                    )
                                }
                            },
                            onFailure = { err ->
                                processState = ProcessState.Error(err.localizedMessage ?: appContext.getString(R.string.shrink_failed))
                            }
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentImage, contentColor = onPrimaryForAccent(AccentImage)),
                enabled = selectedUri != null && processState !is ProcessState.Processing && (!targetMode || targetKb != null)
            ) {
                Icon(imageVector = Icons.Default.Compress, contentDescription = null, tint = LocalContentColor.current)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.shrink_button), color = LocalContentColor.current, fontWeight = FontWeight.Bold)
            }

            ProcessStateView(state = processState, accentColor = AccentImage)

            if (processState is ProcessState.Success) {
                val success = processState as ProcessState.Success
                // Describe the file that was actually produced, not the current mode selection.
                val resultFormat = ImageOutputFormat.entries.firstOrNull { success.outputFile.name.endsWith(it.extension) } ?: effectiveFormat
                ResultCard(
                    outputFile = success.outputFile,
                    originalSize = fileSize,
                    message = success.message,
                    saveMimeType = FileUtils.mimeForFile(success.outputFile),
                    saveName = remember(success.outputFile) { FileUtils.outputName(fileName, "photo", "_shrunk", success.outputFile) },
                    onShare = {
                        FileUtils.shareFile(context, success.outputFile, FileUtils.mimeForFile(success.outputFile))
                    }
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
