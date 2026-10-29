package com.omniforge.apparat.feature.pdf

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
        mutableStateOf<ProcessState>(if (initialUri != null) ProcessState.Processing(0f, "Opening PDF...") else ProcessState.Idle)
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
                processState = ProcessState.Processing(0f, "Opening PDF...")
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
            processState = ProcessState.Processing(0f, "Opening PDF...")
        }
    }

    ToolScaffold(
        title = "Compress PDF",
        categoryName = "PDF Tools",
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
                            text = "Incoming shared file: $pendingName",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "A job is currently running on another file. Switch to this new file or dismiss it.",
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
                                    processState = ProcessState.Processing(0f, "Opening PDF...")
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentPdf, contentColor = onPrimaryForAccent(AccentPdf))
                            ) {
                                Text("Switch to New File", color = LocalContentColor.current, fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    lastHandledInitialUri = pendingUri
                                    pendingShareUri = null
                                }
                            ) {
                                Text("Dismiss", fontSize = 12.sp)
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
                    "$pageCount ${if (pageCount == 1) "page" else "pages"} • ${FileUtils.formatFileSize(fileSize!!)}"
                pageCount != null -> "$pageCount ${if (pageCount == 1) "page" else "pages"}"
                fileSize != null && fileSize!! > 0 -> FileUtils.formatFileSize(fileSize!!)
                else -> null
            }

            FileSelectionCard(
                fileName = fileName,
                fileSize = fileSize,
                fileDetails = details,
                placeholderText = "Select PDF to Compress",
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
                    label = { Text("Image quality", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentPdf,
                        selectedLabelColor = onPrimaryForAccent(AccentPdf)
                    )
                )
                FilterChip(
                    selected = targetMode,
                    onClick = { targetMode = true },
                    label = { Text("Target file size", fontSize = 12.sp) },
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
                            text = "Shrink to under",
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
                            label = { Text("Custom limit (KB)") },
                            singleLine = true,
                            isError = targetKb == null,
                            supportingText = {
                                Text(
                                    when {
                                        targetKb == null -> "Enter a size in KB (1000 KB = 1 MB)"
                                        alreadyUnderTarget -> "This PDF is already under ${pdfTargetLabel(targetKb)}. Nothing to shrink."
                                        else -> "Shrinks the images inside step by step. If that isn't enough, pages are saved as pictures, which makes text unselectable."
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
                        text = "Image quality: ${(compressionLevel * 100).toInt()}% (lower = smaller file)",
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
                        text = "Photos and colour scans inside the PDF are re-saved at about 150 DPI. Text, black-and-white scans and transparent images stay as they are.",
                        style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                }
            }
            }

            Button(
                onClick = {
                    val uri = selectedUri ?: return@Button
                    val limitKb = if (targetMode) targetKb ?: return@Button else null
                    ToolJobs.launch(context, JOB_KEY, "Compress PDF") { appContext ->
                        if (limitKb != null) {
                            processState = ProcessState.Processing(0.4f, "Shrinking images...")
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
                                    val message = pdfTargetMessage(origBytes, newBytes, limitKb, target.fits, target.rasterized, hadPassword)
                                    processState = when {
                                        !pdfTargetSavingWorthKeeping(origBytes, newBytes) -> {
                                            target.file.delete()
                                            ProcessState.Error(
                                                "Couldn't get under ${pdfTargetLabel(limitKb)}. Nothing came out meaningfully smaller than the original (${FileUtils.formatFileSize(origBytes)})."
                                            )
                                        }
                                        // Only a copy that fits, with its text intact, replaces the original.
                                        saveMode == SaveMode.OVERWRITE_ORIGINAL && target.fits && !target.rasterized ->
                                            if (FileUtils.overwriteOriginal(appContext, uri, target.file)) {
                                                ProcessState.Success(outputFile = target.file, message = "Original PDF overwritten in-place! $message")
                                            } else {
                                                ProcessState.Success(outputFile = target.file, message = "$message Original is read-only — tap Save below to save a copy.")
                                            }
                                        saveMode == SaveMode.OVERWRITE_ORIGINAL ->
                                            ProcessState.Success(target.file, "$message The original was left as it is; tap Save below to keep this copy.", warning = !target.fits)
                                        else -> ProcessState.Success(target.file, message, warning = !target.fits)
                                    }
                                },
                                onFailure = { err ->
                                    processState = ProcessState.Error(err.localizedMessage ?: "Failed to compress PDF")
                                }
                            )
                            return@launch
                        }
                        processState = ProcessState.Processing(0.4f, "Compressing PDF streams...")
                        val result = PdfEngine.compressPdf(appContext, uri, compressionLevel, password = pdfPassword ?: "")
                        result.fold(
                            onSuccess = { outputFile ->
                                val origBytes = if ((fileSize ?: 0L) > 0L) fileSize!! else {
                                    runCatching { appContext.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } }.getOrNull() ?: 0L
                                }
                                val newBytes = outputFile.length()

                                val passwordSuffix = if (!pdfPassword.isNullOrEmpty()) " (Original password kept)" else ""

                                if (origBytes > 0L && newBytes >= origBytes) {
                                    processState = ProcessState.Success(
                                        outputFile = outputFile,
                                        message = "PDF is already optimized (${FileUtils.formatFileSize(newBytes)}) — could not reduce size further.$passwordSuffix"
                                    )
                                } else if (saveMode == SaveMode.OVERWRITE_ORIGINAL) {
                                    val overwritten = FileUtils.overwriteOriginal(appContext, uri, outputFile)
                                    if (overwritten) {
                                        processState = ProcessState.Success(
                                            outputFile = outputFile,
                                            message = "Original PDF overwritten in-place!$passwordSuffix"
                                        )
                                    } else {
                                        processState = ProcessState.Success(
                                            outputFile = outputFile,
                                            message = "Compressed! (Original is read-only — tap Save below to save copy)$passwordSuffix"
                                        )
                                    }
                                } else {
                                    processState = ProcessState.Success(
                                        outputFile = outputFile,
                                        message = "PDF compressed successfully!$passwordSuffix"
                                    )
                                }
                            },
                            onFailure = { err ->
                                processState = ProcessState.Error(err.localizedMessage ?: "Failed to compress PDF")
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
                Text(if (targetMode && targetKb != null) "Compress to under ${pdfTargetLabel(targetKb)}" else "Compress PDF", color = LocalContentColor.current, fontWeight = FontWeight.Bold)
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
