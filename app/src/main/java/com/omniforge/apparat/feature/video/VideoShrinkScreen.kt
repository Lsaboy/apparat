package com.omniforge.apparat.feature.video

import androidx.compose.ui.res.stringResource
import com.omniforge.apparat.R
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.omniforge.apparat.core.jobs.ToolJobs
import com.omniforge.apparat.core.jobs.retained
import com.omniforge.apparat.core.model.ProcessState
import com.omniforge.apparat.core.settings.AppSettings
import com.omniforge.apparat.core.settings.SaveMode
import com.omniforge.apparat.core.theme.*
import com.omniforge.apparat.core.ui.*
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.engine.video.VideoCodecChoice
import com.omniforge.apparat.engine.video.VideoEngine
import com.omniforge.apparat.engine.video.VideoMetadata
import com.omniforge.apparat.engine.video.VideoShrinkPreset
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** Nav route; also the key for this tool's background job and retained state. */
private const val JOB_KEY = "video_shrink"

private const val BYTES_PER_MB = 1024L * 1024
private const val MIN_TARGET_MB = 1
private const val MAX_TARGET_MB = 4000

/** Gmail's 25 MB limit counts the encoded email, so a file needs to stay near 18 MB to attach. */
private val TARGET_MB_PRESETS = listOf("10 MB" to 10, "WhatsApp 16 MB" to 16, "Gmail 18 MB" to 18, "50 MB" to 50)

@Composable
fun VideoShrinkScreen(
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
    var videoMetadata by retained(JOB_KEY, "videoMetadata") { mutableStateOf<VideoMetadata?>(null) }

    var selectedPreset by retained(JOB_KEY, "selectedPreset") { mutableStateOf(VideoShrinkPreset.DISCORD_FAST) }
    var targetMode by retained(JOB_KEY, "targetMode") { mutableStateOf(false) }
    var targetMbText by retained(JOB_KEY, "targetMbText") { mutableStateOf("16") }
    val targetMb = targetMbText.toIntOrNull()?.takeIf { it in MIN_TARGET_MB..MAX_TARGET_MB }
    val targetBytes = targetMb?.let { it * BYTES_PER_MB }
    val codecs = remember { VideoCodecChoice.availableOnDevice() }
    var selectedCodec by retained(JOB_KEY, "selectedCodec") { mutableStateOf(VideoCodecChoice.H264) }
    var saveMode by retained(JOB_KEY, "saveMode") { mutableStateOf(AppSettings(context).defaultSaveMode) }
    var processState by retained(JOB_KEY, "processState") { mutableStateOf<ProcessState>(ProcessState.Idle) }

    LaunchedEffect(selectedUri) {
        val uri = selectedUri
        videoMetadata = if (uri != null) VideoEngine.getVideoMetadata(context, uri) else null
    }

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

    val currentFileSize = fileSize
    val fileDetails = remember(currentFileSize, videoMetadata) {
        buildList {
            videoMetadata?.let {
                add(it.resolutionFormatted)
                if (it.durationMs > 0) add(it.durationFormatted)
            }
            if (currentFileSize != null && currentFileSize > 0) {
                add(FileUtils.formatFileSize(currentFileSize))
            }
        }.joinToString(" • ").takeIf { it.isNotEmpty() }
    }

    val isFormatMismatch = selectedUri != null && !FileUtils.isVideoMp4(context, selectedUri!!)
    val allowOverwrite = !isFormatMismatch
    val disallowedReason = if (isFormatMismatch) {
        val inputExt = fileName?.substringAfterLast('.', "")?.uppercase() ?: "original"
        context.getString(R.string.cannot_modify_mp4, inputExt)
    } else null

    val alreadyUnderTarget = targetMode && targetBytes != null && (fileSize ?: 0L) in 1..targetBytes

    ToolScaffold(
        title = stringResource(R.string.tool_video_shrink),
        categoryName = stringResource(R.string.category_video),
        accentColor = AccentVideo,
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
                                colors = ButtonDefaults.buttonColors(containerColor = AccentVideo, contentColor = onPrimaryForAccent(AccentVideo))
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
                fileDetails = fileDetails,
                placeholderText = stringResource(R.string.video_shrink_select),
                icon = Icons.Default.VideoFile,
                accentColor = AccentVideo,
                onClick = { picker.launch(arrayOf("video/*")) }
            )

            // Save Mode
            SaveModeSelector(
                saveMode = saveMode,
                onSaveModeChange = { saveMode = it },
                accentColor = AccentVideo,
                allowOverwrite = allowOverwrite,
                disallowedReason = disallowedReason
            )

            // Mode: quality preset, or "make it under N MB"
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !targetMode,
                    onClick = { targetMode = false },
                    label = { Text(stringResource(R.string.quality_preset), fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentVideo,
                        selectedLabelColor = onPrimaryForAccent(AccentVideo)
                    )
                )
                FilterChip(
                    selected = targetMode,
                    onClick = { targetMode = true },
                    label = { Text(stringResource(R.string.target_file_size_mb), fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentVideo,
                        selectedLabelColor = onPrimaryForAccent(AccentVideo)
                    )
                )
            }

            if (targetMode) {
                Card(
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.shrink_to_under),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TARGET_MB_PRESETS.forEach { (name, mb) ->
                                FilterChip(
                                    selected = targetMb == mb,
                                    onClick = { targetMbText = mb.toString() },
                                    label = { Text(name, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AccentVideo,
                                        selectedLabelColor = onPrimaryForAccent(AccentVideo)
                                    )
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = targetMbText,
                            onValueChange = { targetMbText = it.filter(Char::isDigit).take(4) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.video_custom_mb)) },
                            singleLine = true,
                            isError = targetMb == null,
                            supportingText = {
                                Text(
                                    when {
                                        targetMb == null -> stringResource(R.string.video_enter_mb, MIN_TARGET_MB, MAX_TARGET_MB)
                                        alreadyUnderTarget -> stringResource(R.string.video_already_under, targetMb ?: 0)
                                        else -> stringResource(R.string.video_target_explain)
                                    },
                                    color = if (targetMb == null) ErrorRed else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(8.dp)
                        )
                    }
                }
            } else {
            // Preset Selection
            Card(
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.video_preset_title),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    VideoShrinkPreset.entries.forEach { preset ->
                        val isSelected = selectedPreset == preset
                        OutlinedButton(
                            onClick = { selectedPreset = preset },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isSelected) AccentVideo else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (isSelected) onPrimaryForAccent(AccentVideo) else MaterialTheme.colorScheme.onSurface
                            ),
                            border = BorderStroke(1.dp, if (isSelected) AccentVideo else MaterialTheme.colorScheme.outline)
                        ) {
                            Text(
                                text = stringResource(preset.labelRes),
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
            }

            // Codec Selection: only shown when the phone can encode more than H.264 in hardware.
            if (codecs.size > 1) {
                Card(
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.output_codec),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        codecs.forEach { codec ->
                            val isSelected = selectedCodec == codec
                            OutlinedButton(
                                onClick = { selectedCodec = codec },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (isSelected) AccentVideo else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (isSelected) onPrimaryForAccent(AccentVideo) else MaterialTheme.colorScheme.onSurface
                                ),
                                border = BorderStroke(1.dp, if (isSelected) AccentVideo else MaterialTheme.colorScheme.outline)
                            ) {
                                Text(
                                    text = stringResource(codec.labelRes),
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val uri = selectedUri ?: return@Button
                    val codec = selectedCodec.takeIf { it in codecs } ?: VideoCodecChoice.H264
                    ToolJobs.launch(context, JOB_KEY, context.getString(R.string.tool_video_shrink)) { appContext ->
                        processState = ProcessState.Processing(0.2f, appContext.getString(R.string.preparing_video))
                        var usedCodec = codec
                        val limit = if (targetMode) targetBytes else null
                        val result = if (limit != null) {
                            VideoEngine.shrinkToTargetSize(
                                context = appContext,
                                inputUri = uri,
                                targetBytes = limit,
                                codec = codec,
                                onCodecUsed = { usedCodec = it },
                                onProgress = { p, msg -> processState = ProcessState.Processing(p, msg) }
                            )
                        } else {
                            VideoEngine.shrinkVideo(
                                context = appContext,
                                inputUri = uri,
                                preset = selectedPreset,
                                codec = codec,
                                onCodecUsed = { usedCodec = it },
                                onProgress = { p, msg ->
                                    processState = ProcessState.Processing(p, msg)
                                }
                            )
                        }
                        result.fold(
                            onSuccess = { outputFile ->
                                val fallbackNote = if (usedCodec != codec) {
                                    " " + appContext.getString(R.string.video_codec_fallback, codec.shortName)
                                } else ""
                                val origBytes = if ((fileSize ?: 0L) > 0L) fileSize!! else {
                                    runCatching { appContext.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } }.getOrNull() ?: 0L
                                }
                                val newBytes = outputFile.length()

                                if (origBytes > 0L && newBytes >= origBytes) {
                                    processState = ProcessState.Success(
                                        outputFile = outputFile,
                                        message = appContext.getString(R.string.video_already_optimized, FileUtils.formatFileSize(newBytes)) + fallbackNote
                                    )
                                } else if (saveMode == SaveMode.OVERWRITE_ORIGINAL && allowOverwrite) {
                                    val overwritten = FileUtils.overwriteOriginal(appContext, uri, outputFile)
                                    if (overwritten) {
                                        processState = ProcessState.Success(
                                            outputFile = outputFile,
                                            message = appContext.getString(R.string.video_overwritten) + fallbackNote
                                        )
                                    } else {
                                        processState = ProcessState.Success(
                                            outputFile = outputFile,
                                            message = appContext.getString(R.string.original_read_only_processed) + fallbackNote
                                        )
                                    }
                                } else {
                                    val sizeNote = if (limit != null) " " + appContext.getString(R.string.video_now_under, FileUtils.formatFileSize(newBytes), FileUtils.formatFileSize(limit)) else ""
                                    processState = ProcessState.Success(
                                        outputFile = outputFile,
                                        message = appContext.getString(R.string.video_compressed) + sizeNote + fallbackNote
                                    )
                                }
                            },
                            onFailure = { err ->
                                processState = ProcessState.Error(err.localizedMessage ?: appContext.getString(R.string.video_compress_failed))
                            }
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentVideo, contentColor = onPrimaryForAccent(AccentVideo)),
                enabled = selectedUri != null && processState !is ProcessState.Processing &&
                    (!targetMode || (targetBytes != null && !alreadyUnderTarget))
            ) {
                Icon(imageVector = Icons.Default.Compress, contentDescription = null, tint = LocalContentColor.current)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.tool_video_shrink_short), color = LocalContentColor.current, fontWeight = FontWeight.Bold)
            }

            ProcessStateView(state = processState, accentColor = AccentVideo)

            if (processState is ProcessState.Success) {
                val success = processState as ProcessState.Success
                ResultCard(
                    outputFile = success.outputFile,
                    originalSize = fileSize,
                    message = success.message,
                    saveMimeType = FileUtils.mimeForFile(success.outputFile),
                    saveName = remember(success.outputFile) { FileUtils.outputName(fileName, "video", "_shrunk", success.outputFile) },
                    onShare = {
                        FileUtils.shareFile(context, success.outputFile, FileUtils.mimeForFile(success.outputFile))
                    }
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
