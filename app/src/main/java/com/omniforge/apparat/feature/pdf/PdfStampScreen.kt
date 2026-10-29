package com.omniforge.apparat.feature.pdf

import androidx.compose.foundation.BorderStroke
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omniforge.apparat.core.jobs.ToolJobs
import com.omniforge.apparat.core.jobs.retained
import com.omniforge.apparat.core.model.ProcessState
import com.omniforge.apparat.core.theme.*
import com.omniforge.apparat.core.ui.*
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.engine.pdf.NumberFormat
import com.omniforge.apparat.engine.pdf.NumberPosition
import com.omniforge.apparat.engine.pdf.PageNumberOptions
import com.omniforge.apparat.engine.pdf.PdfEngine
import com.omniforge.apparat.engine.pdf.WatermarkOpacity
import com.omniforge.apparat.engine.pdf.WatermarkOptions
import com.omniforge.apparat.engine.pdf.WatermarkSize
import com.omniforge.apparat.engine.pdf.watermarkProblem

/** Nav route; also the key for this tool's background job and retained state. */
private const val JOB_KEY = "pdf_stamp"

@Composable
fun PdfStampScreen(
    initialUri: Uri? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    var lastHandledInitialUri by retained(JOB_KEY, "lastHandledInitialUri") { mutableStateOf<Uri?>(initialUri) }
    var pendingShareUri by retained(JOB_KEY, "pendingShareUri") { mutableStateOf<Uri?>(null) }

    var selectedUri by retained(JOB_KEY, "selectedUri") { mutableStateOf(initialUri) }
    var fileName by retained(JOB_KEY, "fileName") { mutableStateOf(initialUri?.let { FileUtils.getFileName(context, it) }) }
    var fileSize by retained(JOB_KEY, "fileSize") { mutableStateOf(initialUri?.let { FileUtils.getFileSize(context, it) }) }

    // Verified password for selectedUri ("" = none); null until PdfPasswordGate has checked.
    var currentPassword by retained(JOB_KEY, "currentPassword") { mutableStateOf<String?>(null) }
    var pageCount by retained(JOB_KEY, "pageCount") { mutableStateOf<Int?>(null) }

    var numbersOn by retained(JOB_KEY, "numbersOn") { mutableStateOf(true) }
    var position by retained(JOB_KEY, "position") { mutableStateOf(NumberPosition.BOTTOM_CENTER) }
    var format by retained(JOB_KEY, "format") { mutableStateOf(NumberFormat.PLAIN) }
    var startAtText by retained(JOB_KEY, "startAtText") { mutableStateOf("1") }
    var skipFirst by retained(JOB_KEY, "skipFirst") { mutableStateOf(false) }

    var watermarkOn by retained(JOB_KEY, "watermarkOn") { mutableStateOf(false) }
    var watermarkText by retained(JOB_KEY, "watermarkText") { mutableStateOf("CONFIDENTIAL") }
    var watermarkSize by retained(JOB_KEY, "watermarkSize") { mutableStateOf(WatermarkSize.MEDIUM) }
    var watermarkOpacity by retained(JOB_KEY, "watermarkOpacity") { mutableStateOf(WatermarkOpacity.MEDIUM) }
    var diagonal by retained(JOB_KEY, "diagonal") { mutableStateOf(true) }

    var processState by retained(JOB_KEY, "processState") {
        mutableStateOf<ProcessState>(if (initialUri != null) ProcessState.Processing(0f, "Opening PDF...") else ProcessState.Idle)
    }

    fun selectFile(uri: Uri) {
        selectedUri = uri
        fileName = FileUtils.getFileName(context, uri)
        fileSize = FileUtils.getFileSize(context, uri)
        pendingShareUri = null
        currentPassword = null
        pageCount = null
        processState = ProcessState.Processing(0f, "Opening PDF...")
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

    val startAt = startAtText.toIntOrNull()?.takeIf { it in 0..99_999 }
    val startProblem = if (numbersOn && startAt == null) "Enter a number from 0 to 99999" else null
    val markProblem = if (watermarkOn) watermarkProblem(watermarkText) else null
    // Don't nag about an empty field the user hasn't typed into yet.
    val showMarkProblem = markProblem != null && watermarkText.isNotEmpty()

    ToolScaffold(
        title = "Page Numbers & Watermark",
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
                                    lastHandledInitialUri = pendingUri
                                    selectFile(pendingUri)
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
                    "$pageCount ${if (pageCount == 1) "page" else "pages"} • ${FileUtils.formatFileSize(fileSize!!)}"
                pageCount != null -> "$pageCount ${if (pageCount == 1) "page" else "pages"}"
                fileSize != null && fileSize!! > 0 -> FileUtils.formatFileSize(fileSize!!)
                else -> null
            }

            FileSelectionCard(
                fileName = fileName,
                fileSize = fileSize,
                fileDetails = details,
                placeholderText = "Select PDF",
                icon = Icons.Default.PictureAsPdf,
                accentColor = AccentPdf,
                onClick = { filePicker.launch(arrayOf("application/pdf")) }
            )

            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AccentPdf,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                cursorColor = AccentPdf
            )

            StampSection(title = "Page numbers", checked = numbersOn, onCheckedChange = { numbersOn = it }) {
                SectionLabel("Position")
                // Two rows of three, laid out like the page: top edge, then bottom edge.
                NumberPosition.entries.chunked(3).forEach { row ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (row.first().top) "Top" else "Bottom",
                            style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                            modifier = Modifier.width(52.dp)
                        )
                        row.forEach { option ->
                            FilterChip(
                                selected = position == option,
                                onClick = { position = option },
                                label = {
                                    Text(
                                        option.label.substringAfter(' ').replaceFirstChar { it.uppercase() },
                                        fontSize = 12.sp,
                                        modifier = Modifier.fillMaxWidth(),
                                        textAlign = TextAlign.Center
                                    )
                                },
                                modifier = Modifier.weight(1f),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentPdf,
                                    selectedLabelColor = onPrimaryForAccent(AccentPdf)
                                )
                            )
                        }
                    }
                }

                SectionLabel("Style")
                BraunSegmentedControl(
                    options = NumberFormat.entries,
                    selectedOption = format,
                    onOptionSelected = { format = it },
                    labelForOption = { it.label }
                )

                OutlinedTextField(
                    value = startAtText,
                    onValueChange = { text -> startAtText = text.filter { it.isDigit() }.take(5) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Start at", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    supportingText = {
                        val count = pageCount
                        when {
                            startProblem != null -> Text(startProblem)
                            count != null && startAt != null -> {
                                val first = if (skipFirst && count > 1) startAt + 1 else startAt
                                val last = startAt + count - 1
                                Text(
                                    if (skipFirst && count == 1) "The only page is left blank"
                                    else if (skipFirst) "First page blank, then $first to $last"
                                    else if (count == 1) "The page is numbered $first"
                                    else "Numbers run $first to $last"
                                )
                            }
                        }
                    },
                    isError = startProblem != null,
                    colors = fieldColors,
                    shape = RoundedCornerShape(8.dp)
                )

                SwitchRow(
                    title = "Leave the first page blank",
                    subtitle = "For a cover page. It still counts, so the next page shows the second number.",
                    checked = skipFirst,
                    onCheckedChange = { skipFirst = it }
                )
            }

            StampSection(title = "Watermark", checked = watermarkOn, onCheckedChange = { watermarkOn = it }) {
                OutlinedTextField(
                    value = watermarkText,
                    onValueChange = { watermarkText = it.take(60) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Text", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
                    supportingText = {
                        if (showMarkProblem) Text(markProblem!!) else Text("e.g. CONFIDENTIAL, DRAFT, COPY, or \"For KYC only\"")
                    },
                    isError = showMarkProblem,
                    colors = fieldColors,
                    shape = RoundedCornerShape(8.dp)
                )

                SectionLabel("Size")
                BraunSegmentedControl(
                    options = WatermarkSize.entries,
                    selectedOption = watermarkSize,
                    onOptionSelected = { watermarkSize = it },
                    labelForOption = { it.label }
                )

                SectionLabel("Strength")
                BraunSegmentedControl(
                    options = WatermarkOpacity.entries,
                    selectedOption = watermarkOpacity,
                    onOptionSelected = { watermarkOpacity = it },
                    labelForOption = { it.label }
                )

                SectionLabel("Direction")
                BraunSegmentedControl(
                    options = listOf(true, false),
                    selectedOption = diagonal,
                    onOptionSelected = { diagonal = it },
                    labelForOption = { if (it) "Diagonal" else "Straight" }
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.Info, contentDescription = null, tint = AccentPdf, modifier = Modifier.size(18.dp))
                Text(
                    text = if (!currentPassword.isNullOrEmpty()) {
                        "The new copy won't have a password. Use Protect PDF afterwards to add one back."
                    } else {
                        "Your original file is not changed."
                    },
                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }

            val canRun = selectedUri != null && currentPassword != null && (numbersOn || watermarkOn) &&
                startProblem == null && markProblem == null && processState !is ProcessState.Processing

            Button(
                onClick = {
                    val uri = selectedUri ?: return@Button
                    val password = currentPassword ?: ""
                    val numbers = if (numbersOn) PageNumberOptions(position, format, startAt ?: 1, skipFirst) else null
                    val mark = if (watermarkOn) WatermarkOptions(watermarkText.trim(), watermarkSize, watermarkOpacity, diagonal) else null
                    ToolJobs.launch(context, JOB_KEY, "Page Numbers & Watermark") { appContext ->
                        processState = ProcessState.Processing(0.5f, "Stamping pages...")
                        PdfEngine.stampPdf(appContext, uri, numbers, mark, password).fold(
                            onSuccess = { outputFile ->
                                val what = listOfNotNull(
                                    numbers?.let { "page numbers" },
                                    mark?.let { "a \"${it.text}\" watermark" }
                                ).joinToString(" and ")
                                processState = ProcessState.Success(
                                    outputFile = outputFile,
                                    message = "Added ${what}."
                                )
                            },
                            onFailure = { err ->
                                processState = ProcessState.Error(err.localizedMessage ?: "Failed to stamp the PDF")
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
                Icon(imageVector = Icons.Default.FormatListNumbered, contentDescription = null, tint = LocalContentColor.current)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        numbersOn && watermarkOn -> "Add Numbers & Watermark"
                        watermarkOn -> "Add Watermark"
                        else -> "Add Page Numbers"
                    },
                    color = LocalContentColor.current,
                    fontWeight = FontWeight.Bold
                )
            }

            ProcessStateView(state = processState, accentColor = AccentPdf)

            if (processState is ProcessState.Success) {
                val success = processState as ProcessState.Success
                ResultCard(
                    outputFile = success.outputFile,
                    originalSize = null, // a few bytes of text per page; the size barely moves
                    message = success.message,
                    saveMimeType = FileUtils.mimeForFile(success.outputFile),
                    saveName = remember(success.outputFile) { FileUtils.outputName(fileName, "document", "_stamped", success.outputFile) },
                    onShare = {
                        FileUtils.shareFile(context, success.outputFile, FileUtils.mimeForFile(success.outputFile))
                    }
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

/** A bordered card with an on/off switch in its header; [content] shows only while it's on. */
@Composable
private fun StampSection(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, if (checked) AccentPdf else MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SwitchRow(title = title, checked = checked, onCheckedChange = onCheckedChange, bold = true)
            if (checked) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                content()
                Spacer(modifier = Modifier.height(4.dp))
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
    subtitle: String? = null,
    bold: Boolean = false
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
                style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal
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
