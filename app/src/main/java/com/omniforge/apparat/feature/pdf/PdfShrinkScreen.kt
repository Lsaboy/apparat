package com.omniforge.apparat.feature.pdf

import android.content.Context
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.omniforge.apparat.R
import androidx.compose.foundation.BorderStroke
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import com.omniforge.apparat.engine.pdf.PDF_TARGET_PRESETS_KB
import com.omniforge.apparat.engine.pdf.PdfEngine
import com.omniforge.apparat.engine.pdf.pdfTargetBytes
import com.omniforge.apparat.engine.pdf.PdfTargetWords
import com.omniforge.apparat.engine.pdf.pdfTargetLabel
import com.omniforge.apparat.engine.pdf.pdfTargetMessage
import com.omniforge.apparat.engine.pdf.pdfTargetSavingWorthKeeping
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** Nav route; also the key for this tool's background job and retained state. */
private const val JOB_KEY = "pdf_shrink"

@Composable
fun PdfShrinkScreen(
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

    // Verified password for selectedUri ("" = none needed); null until PdfPasswordGate has checked.
    var pdfPassword by retained(JOB_KEY, "pdfPassword") { mutableStateOf<String?>(null) }
    var pageCount by retained(JOB_KEY, "pageCount") { mutableStateOf<Int?>(null) }

    var compressionLevel by retained(JOB_KEY, "compressionLevel") { mutableFloatStateOf(0.6f) }
    // Target mode: keep shrinking until the file is under a size limit (in KB, 1 KB = 1000 bytes).
    var targetMode by retained(JOB_KEY, "targetMode") { mutableStateOf(false) }
    var targetKbText by retained(JOB_KEY, "targetKbText") { mutableStateOf("1000") }
    val targetKb = targetKbText.toIntOrNull()?.takeIf { it > 0 }
    val alreadyUnderTarget = targetMode && targetKb != null && (fileSize ?: 0L) in 1..pdfTargetBytes(targetKb)
    var saveMode by retained(JOB_KEY, "saveMode") { mutableStateOf(AppSettings(context).defaultSaveMode) }
    var processState by retained(JOB_KEY, "processState") {
        mutableStateOf<ProcessState>(if (initialUri != null) ProcessState.Processing(0f, context.getString(R.string.opening_pdf)) else ProcessState.Idle)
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
                pdfPassword = null
                pageCount = null
                processState = ProcessState.Processing(0f, context.getString(R.string.opening_pdf))
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            selectedUri = it
            fileName = FileUtils.getFileName(context, it)
            fileSize = FileUtils.getFileSize(context, it)
            pendingShareUri = null
            pdfPassword = null
            pageCount = null
            processState = ProcessState.Processing(0f, context.getString(R.string.opening_pdf))
        }
    }

    ToolScaffold(
        title = stringResource(R.string.tool_pdf_shrink),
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
                                    selectedUri = pendingUri
                                    fileName = pendingName
                                    fileSize = FileUtils.getFileSize(context, pendingUri)
                                    lastHandledInitialUri = pendingUri
                                    pendingShareUri = null
                                    pdfPassword = null
                                    pageCount = null
                                    processState = ProcessState.Processing(0f, context.getString(R.string.opening_pdf))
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
                needsCheck = pdfPassword == null,
                accentColor = AccentPdf,
                onReady = { password, count ->
                    pdfPassword = password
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
                placeholderText = stringResource(R.string.pdf_shrink_select),
                icon = Icons.Default.PictureAsPdf,
                accentColor = AccentPdf,
                onClick = { filePicker.launch(arrayOf("application/pdf")) }
            )

            // Save Mode
            SaveModeSelector(
                saveMode = saveMode,
                onSaveModeChange = { saveMode = it },
                accentColor = AccentPdf
            )

            // Mode: image quality, or "make it under N KB"
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !targetMode,
                    onClick = { targetMode = false },
                    label = { Text(stringResource(R.string.image_quality), fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentPdf,
                        selectedLabelColor = onPrimaryForAccent(AccentPdf)
                    )
                )
                FilterChip(
                    selected = targetMode,
                    onClick = { targetMode = true },
                    label = { Text(stringResource(R.string.target_file_size), fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentPdf,
                        selectedLabelColor = onPrimaryForAccent(AccentPdf)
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
                            PDF_TARGET_PRESETS_KB.forEach { kb ->
                                FilterChip(
                                    selected = targetKb == kb,
                                    onClick = { targetKbText = kb.toString() },
                                    label = { Text(pdfTargetLabel(kb), fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AccentPdf,
                                        selectedLabelColor = onPrimaryForAccent(AccentPdf)
                                    )
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = targetKbText,
                            onValueChange = { targetKbText = it.filter(Char::isDigit).take(6) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.pdf_custom_kb)) },
                            singleLine = true,
                            isError = targetKb == null,
                            supportingText = {
                                Text(
                                    when {
                                        targetKb == null -> stringResource(R.string.pdf_enter_kb)
                                        alreadyUnderTarget -> stringResource(R.string.pdf_already_under, pdfTargetLabel(targetKb))
                                        else -> stringResource(R.string.pdf_target_explain)
                                    },
                                    color = if (targetKb == null) ErrorRed else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(8.dp)
                        )
                    }
                }
            } else {
            // Compression slider
            Card(
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.pdf_image_quality_percent, (compressionLevel * 100).toInt()),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Slider(
                        value = compressionLevel,
                        onValueChange = { compressionLevel = it },
                        valueRange = 0.2f..0.9f,
                        steps = 6,
                        colors = SliderDefaults.colors(
                            activeTickColor = androidx.compose.ui.graphics.Color.Transparent,
                            inactiveTickColor = androidx.compose.ui.graphics.Color.Transparent,
                            thumbColor = AccentPdf,
                            activeTrackColor = AccentPdf,
                            inactiveTrackColor = MaterialTheme.colorScheme.outline
                        )
                    )
                    Text(
                        text = stringResource(R.string.pdf_quality_explain),
                        style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                }
            }
            }

            Button(
                onClick = {
                    val uri = selectedUri ?: return@Button
                    val limitKb = if (targetMode) targetKb ?: return@Button else null
                    ToolJobs.launch(context, JOB_KEY, context.getString(R.string.tool_pdf_shrink)) { appContext ->
                        if (limitKb != null) {
                            processState = ProcessState.Processing(0.4f, appContext.getString(R.string.pdf_shrinking_images))
                            val hadPassword = !pdfPassword.isNullOrEmpty()
                            val result = PdfEngine.compressPdfToTarget(appContext, uri, pdfTargetBytes(limitKb), pdfPassword ?: "") { msg ->
                                processState = ProcessState.Processing(0.4f, msg)
                            }
                            result.fold(
                                onSuccess = { target ->
                                    val origBytes = if ((fileSize ?: 0L) > 0L) fileSize!! else {
                                        runCatching { appContext.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } }.getOrNull() ?: 0L
                                    }
                                    val newBytes = target.file.length()
                                    val message = pdfTargetMessage(origBytes, newBytes, limitKb, target.fits, target.rasterized, hadPassword, pdfTargetWords(appContext))
                                    processState = when {
                                        !pdfTargetSavingWorthKeeping(origBytes, newBytes) -> {
                                            target.file.delete()
                                            ProcessState.Error(
                                                appContext.getString(R.string.pdf_no_saving, pdfTargetLabel(limitKb), FileUtils.formatFileSize(origBytes))
                                            )
                                        }
                                        // Only a copy that fits, with its text intact, replaces the original.
                                        saveMode == SaveMode.OVERWRITE_ORIGINAL && target.fits && !target.rasterized ->
                                            if (FileUtils.overwriteOriginal(appContext, uri, target.file)) {
                                                ProcessState.Success(outputFile = target.file, message = appContext.getString(R.string.pdf_overwritten_with, message))
                                            } else {
                                                ProcessState.Success(outputFile = target.file, message = appContext.getString(R.string.pdf_read_only_with, message))
                                            }
                                        saveMode == SaveMode.OVERWRITE_ORIGINAL ->
                                            ProcessState.Success(target.file, appContext.getString(R.string.pdf_original_kept_with, message), warning = !target.fits)
                                        else -> ProcessState.Success(target.file, message, warning = !target.fits)
                                    }
                                },
                                onFailure = { err ->
                                    processState = ProcessState.Error(err.localizedMessage ?: appContext.getString(R.string.pdf_compress_failed))
                                }
                            )
                            return@launch
                        }
                        processState = ProcessState.Processing(0.4f, appContext.getString(R.string.pdf_compressing_streams))
                        val result = PdfEngine.compressPdf(appContext, uri, compressionLevel, password = pdfPassword ?: "")
                        result.fold(
                            onSuccess = { outputFile ->
                                val origBytes = if ((fileSize ?: 0L) > 0L) fileSize!! else {
                                    runCatching { appContext.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } }.getOrNull() ?: 0L
                                }
                                val newBytes = outputFile.length()

                                val passwordSuffix = if (!pdfPassword.isNullOrEmpty()) " " + appContext.getString(R.string.pdf_password_kept_paren) else ""

                                // Under 1% smaller isn't worth calling a compression: the size on the
                                // card would read the same as before.
                                if (origBytes > 0L && newBytes * 100 >= origBytes * 99) {
                                    processState = ProcessState.Success(
                                        outputFile = outputFile,
                                        message = appContext.getString(R.string.pdf_already_optimized, FileUtils.formatFileSize(newBytes)) + passwordSuffix
                                    )
                                } else if (saveMode == SaveMode.OVERWRITE_ORIGINAL) {
                                    val overwritten = FileUtils.overwriteOriginal(appContext, uri, outputFile)
                                    if (overwritten) {
                                        processState = ProcessState.Success(
                                            outputFile = outputFile,
                                            message = appContext.getString(R.string.pdf_overwritten) + passwordSuffix
                                        )
                                    } else {
                                        processState = ProcessState.Success(
                                            outputFile = outputFile,
                                            message = appContext.getString(R.string.original_read_only_processed) + passwordSuffix
                                        )
                                    }
                                } else {
                                    processState = ProcessState.Success(
                                        outputFile = outputFile,
                                        message = appContext.getString(R.string.pdf_compressed) + passwordSuffix
                                    )
                                }
                            },
                            onFailure = { err ->
                                processState = ProcessState.Error(err.localizedMessage ?: appContext.getString(R.string.pdf_compress_failed))
                            }
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentPdf, contentColor = onPrimaryForAccent(AccentPdf)),
                enabled = selectedUri != null && pdfPassword != null && processState !is ProcessState.Processing &&
                    (!targetMode || (targetKb != null && !alreadyUnderTarget))
            ) {
                Icon(imageVector = Icons.Default.Compress, contentDescription = null, tint = LocalContentColor.current)
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (targetMode && targetKb != null) stringResource(R.string.pdf_compress_to, pdfTargetLabel(targetKb)) else stringResource(R.string.tool_pdf_shrink), color = LocalContentColor.current, fontWeight = FontWeight.Bold)
            }

            ProcessStateView(state = processState, accentColor = AccentPdf)

            if (processState is ProcessState.Success) {
                val success = processState as ProcessState.Success
                ResultCard(
                    outputFile = success.outputFile,
                    originalSize = fileSize,
                    message = success.message,
                    saveMimeType = FileUtils.mimeForFile(success.outputFile),
                    saveName = remember(success.outputFile) { FileUtils.outputName(fileName, "document", "_compressed", success.outputFile) },
                    onShare = {
                        FileUtils.shareFile(context, success.outputFile, FileUtils.mimeForFile(success.outputFile))
                    },
                    warning = success.warning
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

private fun pdfTargetWords(context: Context) = PdfTargetWords(
    under = { label, sizes -> context.getString(R.string.pdf_target_under, label, sizes) },
    missed = { label, sizes -> context.getString(R.string.pdf_target_missed, label, sizes) },
    rasterized = context.getString(R.string.pdf_target_rasterized),
    noPassword = context.getString(R.string.pdf_target_no_password),
    passwordKept = context.getString(R.string.pdf_target_password_kept)
)
