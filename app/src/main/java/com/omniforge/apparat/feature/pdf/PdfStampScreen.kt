package com.omniforge.apparat.feature.pdf

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.omniforge.apparat.R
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
import com.omniforge.apparat.engine.pdf.PageNumberSize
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
    var numberSize by retained(JOB_KEY, "numberSize") { mutableStateOf(PageNumberSize.MEDIUM) }
    var startAtText by retained(JOB_KEY, "startAtText") { mutableStateOf("1") }
    var skipFirst by retained(JOB_KEY, "skipFirst") { mutableStateOf(false) }

    var watermarkOn by retained(JOB_KEY, "watermarkOn") { mutableStateOf(false) }
    var watermarkText by retained(JOB_KEY, "watermarkText") { mutableStateOf("CONFIDENTIAL") }
    var watermarkSize by retained(JOB_KEY, "watermarkSize") { mutableStateOf(WatermarkSize.MEDIUM) }
    var watermarkOpacity by retained(JOB_KEY, "watermarkOpacity") { mutableStateOf(WatermarkOpacity.MEDIUM) }
    var diagonal by retained(JOB_KEY, "diagonal") { mutableStateOf(true) }

    var processState by retained(JOB_KEY, "processState") {
        mutableStateOf<ProcessState>(if (initialUri != null) ProcessState.Processing(0f, context.getString(R.string.opening_pdf)) else ProcessState.Idle)
    }

    fun selectFile(uri: Uri) {
        selectedUri = uri
        fileName = FileUtils.getFileName(context, uri)
        fileSize = FileUtils.getFileSize(context, uri)
        pendingShareUri = null
        currentPassword = null
        pageCount = null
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

    val startAt = startAtText.toIntOrNull()?.takeIf { it in 0..99_999 }
    val startProblem = if (numbersOn && startAt == null) stringResource(R.string.stamp_start_problem) else null
    // The engine's reasons are English; show the same ones in the app's language.
    val markProblem = if (watermarkOn) watermarkProblem(watermarkText)?.let { problem ->
        val trimmed = watermarkText.trim()
        when {
            trimmed.isEmpty() -> stringResource(R.string.watermark_empty)
            trimmed.length > 60 -> stringResource(R.string.watermark_too_long)
            else -> stringResource(R.string.watermark_bad_chars, problem.substringAfter("Can't use: "))
        }
    } else null
    // Don't nag about an empty field the user hasn't typed into yet.
    val showMarkProblem = markProblem != null && watermarkText.isNotEmpty()

    ToolScaffold(
        title = stringResource(R.string.tool_pdf_stamp),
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

            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AccentPdf,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                cursorColor = AccentPdf
            )

            StampSection(title = stringResource(R.string.stamp_page_numbers), checked = numbersOn, onCheckedChange = { numbersOn = it }) {
                SectionLabel(stringResource(R.string.position))
                // Two rows of three, laid out like the page: top edge, then bottom edge.
                NumberPosition.entries.chunked(3).forEach { row ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(if (row.first().top) R.string.top else R.string.bottom),
                            style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                            modifier = Modifier.width(52.dp)
                        )
                        row.forEach { option ->
                            FilterChip(
                                selected = position == option,
                                onClick = { position = option },
                                label = {
                                    Text(
                                        stringResource(
                                            when (option.hAlign) {
                                                -1 -> R.string.left
                                                0 -> R.string.centre
                                                else -> R.string.right
                                            }
                                        ),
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

                val pageOfLabel = stringResource(R.string.page_x_of_y, 1, 10)
                SectionLabel(stringResource(R.string.style))
                BraunSegmentedControl(
                    options = NumberFormat.entries,
                    selectedOption = format,
                    onOptionSelected = { format = it },
                    labelForOption = { if (it == NumberFormat.PAGE_OF) pageOfLabel else it.label }
                )

                val numberSizeLabels = PageNumberSize.entries.associateWith {
                    stringResource(
                        when (it) {
                            PageNumberSize.SMALL -> R.string.small
                            PageNumberSize.MEDIUM -> R.string.medium
                            PageNumberSize.LARGE -> R.string.large
                        }
                    )
                }
                SectionLabel(stringResource(R.string.size))
                BraunSegmentedControl(
                    options = PageNumberSize.entries,
                    selectedOption = numberSize,
                    onOptionSelected = { numberSize = it },
                    labelForOption = { numberSizeLabels.getValue(it) }
                )

                OutlinedTextField(
                    value = startAtText,
                    onValueChange = { text -> startAtText = text.filter { it.isDigit() }.take(5) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.stamp_start_at), color = MaterialTheme.colorScheme.onSurfaceVariant) },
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
                                    if (skipFirst && count == 1) stringResource(R.string.stamp_only_page_blank)
                                    else if (skipFirst) stringResource(R.string.stamp_first_blank_then, first, last)
                                    else if (count == 1) stringResource(R.string.stamp_page_numbered, first)
                                    else stringResource(R.string.stamp_numbers_run, first, last)
                                )
                            }
                        }
                    },
                    isError = startProblem != null,
                    colors = fieldColors,
                    shape = RoundedCornerShape(8.dp)
                )

                SwitchRow(
                    title = stringResource(R.string.stamp_skip_first),
                    subtitle = stringResource(R.string.stamp_skip_first_desc),
                    checked = skipFirst,
                    onCheckedChange = { skipFirst = it }
                )
            }

            StampSection(title = stringResource(R.string.watermark), checked = watermarkOn, onCheckedChange = { watermarkOn = it }) {
                OutlinedTextField(
                    value = watermarkText,
                    onValueChange = { watermarkText = it.take(60) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.text), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
                    supportingText = {
                        if (showMarkProblem) Text(markProblem!!) else Text(stringResource(R.string.watermark_hint))
                    },
                    isError = showMarkProblem,
                    colors = fieldColors,
                    shape = RoundedCornerShape(8.dp)
                )

                val sizeLabels = WatermarkSize.entries.associateWith {
                    stringResource(
                        when (it) {
                            WatermarkSize.SMALL -> R.string.small
                            WatermarkSize.MEDIUM -> R.string.medium
                            WatermarkSize.LARGE -> R.string.large
                        }
                    )
                }
                val strengthLabels = WatermarkOpacity.entries.associateWith {
                    stringResource(
                        when (it) {
                            WatermarkOpacity.LIGHT -> R.string.light
                            WatermarkOpacity.MEDIUM -> R.string.medium
                            WatermarkOpacity.STRONG -> R.string.strong
                        }
                    )
                }
                val diagonalLabel = stringResource(R.string.diagonal)
                val straightLabel = stringResource(R.string.straight)

                SectionLabel(stringResource(R.string.size))
                BraunSegmentedControl(
                    options = WatermarkSize.entries,
                    selectedOption = watermarkSize,
                    onOptionSelected = { watermarkSize = it },
                    labelForOption = { sizeLabels.getValue(it) }
                )

                SectionLabel(stringResource(R.string.strength))
                BraunSegmentedControl(
                    options = WatermarkOpacity.entries,
                    selectedOption = watermarkOpacity,
                    onOptionSelected = { watermarkOpacity = it },
                    labelForOption = { strengthLabels.getValue(it) }
                )

                SectionLabel(stringResource(R.string.direction))
                BraunSegmentedControl(
                    options = listOf(true, false),
                    selectedOption = diagonal,
                    onOptionSelected = { diagonal = it },
                    labelForOption = { if (it) diagonalLabel else straightLabel }
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.Info, contentDescription = null, tint = InfoTint, modifier = Modifier.size(18.dp))
                Text(
                    text = if (!currentPassword.isNullOrEmpty()) {
                        stringResource(R.string.no_password_after)
                    } else {
                        stringResource(R.string.original_unchanged)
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
                    val numbers = if (numbersOn) PageNumberOptions(position, format, startAt ?: 1, skipFirst, numberSize) else null
                    val mark = if (watermarkOn) WatermarkOptions(watermarkText.trim(), watermarkSize, watermarkOpacity, diagonal) else null
                    ToolJobs.launch(context, JOB_KEY, context.getString(R.string.tool_pdf_stamp)) { appContext ->
                        processState = ProcessState.Processing(0.5f, appContext.getString(R.string.stamping))
                        PdfEngine.stampPdf(appContext, uri, numbers, mark, password).fold(
                            onSuccess = { outputFile ->
                                val message = when {
                                    numbers != null && mark != null -> appContext.getString(R.string.stamp_added_both, mark.text)
                                    mark != null -> appContext.getString(R.string.stamp_added_watermark, mark.text)
                                    else -> appContext.getString(R.string.stamp_added_numbers)
                                }
                                processState = ProcessState.Success(
                                    outputFile = outputFile,
                                    message = message
                                )
                            },
                            onFailure = { err ->
                                processState = ProcessState.Error(err.localizedMessage ?: appContext.getString(R.string.stamp_failed))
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
                        numbersOn && watermarkOn -> stringResource(R.string.stamp_add_both)
                        watermarkOn -> stringResource(R.string.stamp_add_watermark)
                        else -> stringResource(R.string.stamp_add_numbers)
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
