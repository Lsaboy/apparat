package com.omniforge.apparat.feature.utilities

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omniforge.apparat.core.jobs.ToolJobs
import com.omniforge.apparat.core.jobs.retained
import com.omniforge.apparat.core.model.ProcessState
import com.omniforge.apparat.core.theme.AccentUtility
import com.omniforge.apparat.core.ui.*
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.core.util.SaveItem
import com.omniforge.apparat.engine.common.ZipEngine
import com.omniforge.apparat.engine.common.ZipInspection
import java.io.File

private const val JOB_KEY = "zip_studio"

private enum class ZipMode(val label: String) {
    CREATE("Create ZIP"),
    EXTRACT("Extract ZIP")
}

@Composable
fun ZipStudioScreen(
    initialUri: Uri? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    var mode by retained(JOB_KEY, "mode") {
        mutableStateOf(
            if (initialUri != null && FileUtils.getFileName(context, initialUri).endsWith(".zip", ignoreCase = true)) {
                ZipMode.EXTRACT
            } else {
                ZipMode.CREATE
            }
        )
    }

    // Create ZIP state
    var selectedUris by retained(JOB_KEY, "selectedUris") {
        mutableStateOf(
            if (initialUri != null && !FileUtils.getFileName(context, initialUri).endsWith(".zip", ignoreCase = true)) {
                listOf(initialUri)
            } else emptyList()
        )
    }
    var createPassword by retained(JOB_KEY, "createPassword") { mutableStateOf("") }
    var showCreatePassword by remember { mutableStateOf(false) }

    // Extract ZIP state
    var extractUri by retained(JOB_KEY, "extractUri") {
        mutableStateOf(
            initialUri?.takeIf { FileUtils.getFileName(context, it).endsWith(".zip", ignoreCase = true) }
        )
    }
    var extractFileName by retained(JOB_KEY, "extractFileName") {
        mutableStateOf(extractUri?.let { FileUtils.getFileName(context, it) })
    }
    var extractFileSize by retained(JOB_KEY, "extractFileSize") {
        mutableStateOf(extractUri?.let { FileUtils.getFileSize(context, it) })
    }
    var inspection by retained(JOB_KEY, "inspection") { mutableStateOf<ZipInspection?>(null) }
    var extractPassword by retained(JOB_KEY, "extractPassword") { mutableStateOf("") }
    var showExtractPassword by remember { mutableStateOf(false) }
    var extractedFiles by retained(JOB_KEY, "extractedFiles") { mutableStateOf<List<File>>(emptyList()) }

    var processState by retained(JOB_KEY, "processState") { mutableStateOf<ProcessState>(ProcessState.Idle) }

    LaunchedEffect(extractUri) {
        val uri = extractUri ?: return@LaunchedEffect
        inspection = null
        ZipEngine.inspectZip(context.applicationContext, uri).onSuccess {
            inspection = it
        }.onFailure { err ->
            processState = ProcessState.Error(err.localizedMessage ?: "Not a valid ZIP archive")
        }
    }

    val multiPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            selectedUris = (selectedUris + uris).distinct()
            processState = ProcessState.Idle
        }
    }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            extractUri = uri
            extractFileName = FileUtils.getFileName(context, uri)
            extractFileSize = FileUtils.getFileSize(context, uri)
            extractedFiles = emptyList()
            extractPassword = ""
            processState = ProcessState.Idle
        }
    }

    ToolScaffold(
        title = "ZIP Studio",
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
                        text = "Create AES-256 password-protected ZIP archives or inspect and extract existing .zip files completely offline.",
                        style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                }
            }

            BraunSegmentedControl(
                options = ZipMode.entries,
                selectedOption = mode,
                onOptionSelected = {
                    if (!busy) {
                        mode = it
                        processState = ProcessState.Idle
                    }
                },
                labelForOption = { it.label }
            )

            if (mode == ZipMode.CREATE) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !busy) { multiPicker.launch(arrayOf("*/*")) },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (selectedUris.isNotEmpty()) AccentUtility else MaterialTheme.colorScheme.outline)
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.FolderZip, contentDescription = null, tint = AccentUtility, modifier = Modifier.size(32.dp))
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (selectedUris.isEmpty()) "Select Files to Zip" else "${selectedUris.size} file(s) selected",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Text(
                                text = "Tap to add documents, photos, or PDFs",
                                style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                        }
                        if (selectedUris.isNotEmpty() && !busy) {
                            TextButton(onClick = { selectedUris = emptyList() }) {
                                Text("Clear", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                if (selectedUris.isNotEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            selectedUris.forEachIndexed { idx, uri ->
                                val name = remember(uri) { FileUtils.getFileName(context, uri) }
                                val size = remember(uri) { FileUtils.getFileSize(context, uri) }
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = FileUtils.formatFileSize(size),
                                        style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    )
                                    IconButton(
                                        onClick = {
                                            selectedUris = selectedUris.toMutableList().apply { removeAt(idx) }
                                        },
                                        enabled = !busy,
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = createPassword,
                    onValueChange = { createPassword = it },
                    label = { Text("Password (optional, AES-256)") },
                    singleLine = true,
                    enabled = !busy,
                    visualTransformation = if (showCreatePassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showCreatePassword = !showCreatePassword }) {
                            Icon(
                                if (showCreatePassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = "Toggle password visibility"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentUtility,
                        focusedLabelColor = AccentUtility
                    )
                )

                Button(
                    onClick = {
                        val uris = selectedUris
                        val pwd = createPassword
                        ToolJobs.launch(context, JOB_KEY, "Create ZIP") { appContext ->
                            processState = ProcessState.Processing(0.1f, "Packing archive...")
                            val res = ZipEngine.createZip(
                                context = appContext,
                                uris = uris,
                                password = pwd,
                                onProgress = { p, msg -> processState = ProcessState.Processing(p, msg) }
                            )
                            res.fold(
                                onSuccess = { out ->
                                    processState = ProcessState.Success(
                                        out,
                                        "Created ZIP with ${uris.size} file(s) (${FileUtils.formatFileSize(out.length())})"
                                    )
                                },
                                onFailure = { err ->
                                    processState = ProcessState.Error(err.localizedMessage ?: "Failed to create ZIP")
                                }
                            )
                        }
                    },
                    enabled = selectedUris.isNotEmpty() && !busy,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentUtility, contentColor = MaterialTheme.colorScheme.onPrimary),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.Archive, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Create ZIP Archive", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }

                val success = processState as? ProcessState.Success
                if (success != null) {
                    ResultCard(
                        outputFile = success.outputFile,
                        message = success.message,
                        saveMimeType = "application/zip",
                        saveName = "archive.zip",
                        onShare = { FileUtils.shareFile(context, success.outputFile, "application/zip") },
                        onOpenFile = { FileUtils.openFile(context, success.outputFile, "application/zip") }
                    )
                } else {
                    ProcessStateView(state = processState, accentColor = AccentUtility)
                }
            } else {
                // EXTRACT MODE
                FileSelectionCard(
                    fileName = extractFileName,
                    fileSize = extractFileSize,
                    placeholderText = "Select .zip Archive",
                    icon = Icons.Default.FolderZip,
                    accentColor = AccentUtility,
                    onClick = { if (!busy) zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) }
                )

                val info = inspection
                if (info != null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val fileCount = info.entries.count { !it.isDirectory }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$fileCount FILE(S) • ${FileUtils.formatFileSize(info.totalUncompressedSize)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = AccentUtility)
                                )
                                if (info.isEncrypted) {
                                    Text(
                                        text = "PASSWORD PROTECTED",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                                    )
                                }
                            }
                            info.entries.filterNot { it.isDirectory }.take(12).forEach { entry ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        text = entry.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = FileUtils.formatFileSize(entry.uncompressedSize),
                                        style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    )
                                }
                            }
                            if (fileCount > 12) {
                                Text(
                                    text = "...and ${fileCount - 12} more",
                                    style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                                )
                            }
                        }
                    }

                    if (info.isEncrypted) {
                        OutlinedTextField(
                            value = extractPassword,
                            onValueChange = { extractPassword = it },
                            label = { Text("Archive Password") },
                            singleLine = true,
                            enabled = !busy,
                            visualTransformation = if (showExtractPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showExtractPassword = !showExtractPassword }) {
                                    Icon(
                                        if (showExtractPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = "Toggle password visibility"
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AccentUtility,
                                focusedLabelColor = AccentUtility
                            )
                        )
                    }
                }

                Button(
                    onClick = {
                        val uri = extractUri ?: return@Button
                        val pwd = extractPassword
                        extractedFiles = emptyList()
                        ToolJobs.launch(context, JOB_KEY, "Extract ZIP") { appContext ->
                            processState = ProcessState.Processing(0.2f, "Extracting...")
                            val res = ZipEngine.extractZip(
                                context = appContext,
                                uri = uri,
                                password = pwd,
                                onProgress = { p, msg -> processState = ProcessState.Processing(p, msg) }
                            )
                            res.fold(
                                onSuccess = { files ->
                                    extractedFiles = files
                                    val first = files.firstOrNull()
                                    if (first != null) {
                                        processState = ProcessState.Success(first, "Extracted ${files.size} file(s)!")
                                    } else {
                                        processState = ProcessState.Error("Archive contained no files.")
                                    }
                                },
                                onFailure = { err ->
                                    processState = ProcessState.Error(err.localizedMessage ?: "Failed to extract ZIP")
                                }
                            )
                        }
                    },
                    enabled = extractUri != null && !busy && (inspection?.isEncrypted != true || extractPassword.isNotEmpty()),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentUtility, contentColor = MaterialTheme.colorScheme.onPrimary),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.Unarchive, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Extract All Files", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }

                if (extractedFiles.isNotEmpty()) {
                    val saveItems = remember(extractedFiles) {
                        extractedFiles.map { file ->
                            SaveItem(file = file, mimeType = FileUtils.mimeForFile(file), name = file.name)
                        }
                    }
                    SaveAllButtons(items = saveItems, noun = "extracted files")
                } else {
                    ProcessStateView(state = processState, accentColor = AccentUtility)
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
