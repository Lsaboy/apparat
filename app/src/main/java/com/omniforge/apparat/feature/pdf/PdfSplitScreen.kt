package com.omniforge.apparat.feature.pdf

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.omniforge.apparat.R
import android.content.res.Resources
import android.net.Uri
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omniforge.apparat.core.jobs.ToolJobs
import com.omniforge.apparat.core.jobs.retained
import com.omniforge.apparat.core.model.ProcessState
import com.omniforge.apparat.core.theme.*
import com.omniforge.apparat.core.ui.*
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.core.util.SaveItem
import com.omniforge.apparat.engine.pdf.PdfEngine
import kotlinx.coroutines.launch
import java.io.File

enum class SplitMode(@StringRes val label: Int) {
    CUSTOM_RANGES(R.string.split_mode_ranges),
    EVERY_N_PAGES(R.string.split_mode_every),
    SINGLE_RANGE(R.string.split_mode_extract)
}

/** Nav route; also the key for this tool's background job and retained state. */
private const val JOB_KEY = "pdf_split"

@Composable
fun PdfSplitScreen(
    initialUri: Uri? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var lastHandledInitialUri by retained(JOB_KEY, "lastHandledInitialUri") { mutableStateOf<Uri?>(initialUri) }
    var pendingShareUri by retained(JOB_KEY, "pendingShareUri") { mutableStateOf<Uri?>(null) }

    var selectedUri by retained(JOB_KEY, "selectedUri") { mutableStateOf<Uri?>(initialUri) }
    var fileName by retained(JOB_KEY, "fileName") { mutableStateOf<String?>(initialUri?.let { FileUtils.getFileName(context, it) }) }
    var fileSize by retained(JOB_KEY, "fileSize") { mutableStateOf<Long?>(initialUri?.let { FileUtils.getFileSize(context, it) }) }

    var splitMode by retained(JOB_KEY, "splitMode") { mutableStateOf(SplitMode.CUSTOM_RANGES) }
    var customRangesText by retained(JOB_KEY, "customRangesText") { mutableStateOf("") }
    var intervalPagesText by retained(JOB_KEY, "intervalPagesText") { mutableStateOf("1") }
    var startPageText by retained(JOB_KEY, "startPageText") { mutableStateOf("1") }
    var endPageText by retained(JOB_KEY, "endPageText") { mutableStateOf("3") }

    var generatedFiles by retained(JOB_KEY, "generatedFiles") { mutableStateOf<List<File>>(emptyList()) }
    // The ranges generatedFiles was made from: changing them hides the card, so old parts can't be saved as new ones.
    var generatedRanges by retained(JOB_KEY, "generatedRanges") { mutableStateOf<List<IntRange>>(emptyList()) }
    var processState by retained(JOB_KEY, "processState") { mutableStateOf<ProcessState>(ProcessState.Idle) }
    // Verified password for selectedUri ("" = none needed); null until PdfPasswordGate has checked.
    var pdfPassword by retained(JOB_KEY, "pdfPassword") { mutableStateOf<String?>(null) }
    var pageCount by retained(JOB_KEY, "pageCount") { mutableStateOf<Int?>(null) }

    LaunchedEffect(initialUri) {
        if (initialUri != null && initialUri != lastHandledInitialUri) {
            if (ToolJobs.isRunning(JOB_KEY)) {
                pendingShareUri = initialUri
            } else {
                lastHandledInitialUri = initialUri
                pendingShareUri = null
                selectedUri = initialUri
                fileName = FileUtils.getFileName(context, initialUri)
                fileSize = FileUtils.getFileSize(context, initialUri)
                pdfPassword = null
                pageCount = null
                processState = ProcessState.Processing(0f, context.getString(R.string.opening_pdf))
                generatedFiles = emptyList()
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
            generatedFiles = emptyList()
        }
    }

    val focusManager = LocalFocusManager.current

    val currentValidation = when (splitMode) {
        SplitMode.CUSTOM_RANGES -> validateCustomRanges(customRangesText, pageCount)
        SplitMode.EVERY_N_PAGES -> validateEveryN(intervalPagesText, pageCount)
        SplitMode.SINGLE_RANGE -> validateSingleRange(startPageText, endPageText, pageCount)
    }

    ToolScaffold(
        title = stringResource(R.string.tool_pdf_split),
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

            // Pending share-in warning card
            if (pendingShareUri != null) {
                val pendingUri = pendingShareUri!!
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
                                    generatedFiles = emptyList()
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
                    // Start from ranges that fit this document instead of a fixed example.
                    customRangesText = defaultRangesFor(count)
                    startPageText = "1"
                    endPageText = count.toString()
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
                placeholderText = stringResource(R.string.split_select),
                icon = Icons.Default.PictureAsPdf,
                accentColor = AccentPdf,
                onClick = { filePicker.launch(arrayOf("application/pdf")) }
            )

            // Split Mode Selector
            Card(
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.split_strategy),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SplitMode.entries.forEach { mode ->
                            val isSelected = splitMode == mode
                            OutlinedButton(
                                onClick = { splitMode = mode },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (isSelected) AccentPdf else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (isSelected) onPrimaryForAccent(AccentPdf) else MaterialTheme.colorScheme.onSurface
                                ),
                                border = BorderStroke(1.dp, if (isSelected) AccentPdf else MaterialTheme.colorScheme.outline)
                            ) {
                                Text(
                                    text = stringResource(mode.label),
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    when (splitMode) {
                        SplitMode.CUSTOM_RANGES -> {
                            OutlinedTextField(
                                value = customRangesText,
                                onValueChange = { customRangesText = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text(stringResource(R.string.split_ranges_label), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                                placeholder = { Text("e.g. 1-2, 3-5, 6-10", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                                isError = pageCount != null && currentValidation is RangeValidation.Invalid,
                                shape = RoundedCornerShape(8.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant, // red is reserved for invalid input
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    errorBorderColor = ErrorRed
                                )
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            when (val shown = currentValidation.takeIf { pageCount != null }) {
                                null -> Text(
                                    text = stringResource(R.string.split_pick_to_check),
                                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                )
                                is RangeValidation.Invalid -> {
                                    Text(
                                        text = shown.errorMessage(LocalContext.current.resources.asStrings()),
                                        style = MaterialTheme.typography.bodySmall.copy(color = ErrorRed, fontSize = 11.sp)
                                    )
                                }
                                is RangeValidation.Valid -> {
                                    Text(
                                        text = if (pageCount != null) shown.previewText(LocalContext.current.resources.asStrings()) else stringResource(R.string.split_ranges_desc),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = if (pageCount != null) accentText(SuccessGreen) else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 11.sp
                                        )
                                    )
                                }
                            }
                        }
                        SplitMode.EVERY_N_PAGES -> {
                            OutlinedTextField(
                                value = intervalPagesText,
                                onValueChange = { intervalPagesText = it.filter { c -> c.isDigit() } },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text(stringResource(R.string.split_every_label), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                                placeholder = { Text(stringResource(R.string.split_every_hint), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                isError = pageCount != null && currentValidation is RangeValidation.Invalid,
                                shape = RoundedCornerShape(8.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant, // red is reserved for invalid input
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                    errorBorderColor = ErrorRed
                                )
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            when (val shown = currentValidation.takeIf { pageCount != null }) {
                                null -> Text(
                                    text = stringResource(R.string.split_pick_to_check),
                                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                )
                                is RangeValidation.Invalid -> {
                                    Text(
                                        text = shown.errorMessage(LocalContext.current.resources.asStrings()),
                                        style = MaterialTheme.typography.bodySmall.copy(color = ErrorRed, fontSize = 11.sp)
                                    )
                                }
                                is RangeValidation.Valid -> {
                                    Text(
                                        text = if (pageCount != null) shown.previewText(LocalContext.current.resources.asStrings()) else stringResource(R.string.split_every_desc),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = if (pageCount != null) accentText(SuccessGreen) else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 11.sp
                                        )
                                    )
                                }
                            }
                        }
                        SplitMode.SINGLE_RANGE -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                OutlinedTextField(
                                    value = startPageText,
                                    onValueChange = { startPageText = it.filter { c -> c.isDigit() } },
                                    modifier = Modifier.weight(1f),
                                    label = { Text(stringResource(R.string.start_page), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    isError = pageCount != null && currentValidation is RangeValidation.Invalid,
                                    shape = RoundedCornerShape(8.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant, // red is reserved for invalid input
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                        errorBorderColor = ErrorRed
                                    )
                                )

                                OutlinedTextField(
                                    value = endPageText,
                                    onValueChange = { endPageText = it.filter { c -> c.isDigit() } },
                                    modifier = Modifier.weight(1f),
                                    label = { Text(stringResource(R.string.end_page), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    isError = pageCount != null && currentValidation is RangeValidation.Invalid,
                                    shape = RoundedCornerShape(8.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant, // red is reserved for invalid input
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                        errorBorderColor = ErrorRed
                                    )
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            when (val shown = currentValidation.takeIf { pageCount != null }) {
                                null -> Text(
                                    text = stringResource(R.string.split_pick_to_check),
                                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                )
                                is RangeValidation.Invalid -> {
                                    Text(
                                        text = shown.errorMessage(LocalContext.current.resources.asStrings()),
                                        style = MaterialTheme.typography.bodySmall.copy(color = ErrorRed, fontSize = 11.sp)
                                    )
                                }
                                is RangeValidation.Valid -> {
                                    Text(
                                        text = shown.previewText(LocalContext.current.resources.asStrings()),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = if (pageCount != null) accentText(SuccessGreen) else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 11.sp
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val uri = selectedUri ?: return@Button
                    val validRanges = (currentValidation as? RangeValidation.Valid)?.ranges ?: emptyList()
                    if (validRanges.isEmpty()) {
                        processState = ProcessState.Error(context.getString(R.string.split_enter_valid))
                        return@Button
                    }
                    focusManager.clearFocus()
                    generatedRanges = validRanges

                    ToolJobs.launch(context, JOB_KEY, context.getString(R.string.tool_pdf_split)) { appContext ->
                        processState = ProcessState.Processing(0.3f, appContext.getString(R.string.split_splitting))
                        val result = PdfEngine.multiSplitPdf(appContext, uri, validRanges, password = pdfPassword ?: "")
                        result.fold(
                            onSuccess = { files ->
                                generatedFiles = files
                                if (files.isNotEmpty()) {
                                    val done = appContext.resources.getQuantityString(R.plurals.split_done, files.size, files.size)
                                    val msg = if (!pdfPassword.isNullOrEmpty()) {
                                        appContext.getString(R.string.split_done_no_password, done)
                                    } else {
                                        done
                                    }
                                    processState = ProcessState.Success(
                                        outputFile = files.first(),
                                        message = msg
                                    )
                                } else {
                                    processState = ProcessState.Error(appContext.getString(R.string.split_no_files))
                                }
                            },
                            onFailure = { err ->
                                processState = ProcessState.Error(err.localizedMessage ?: appContext.getString(R.string.split_failed))
                            }
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentPdf, contentColor = onPrimaryForAccent(AccentPdf)),
                enabled = selectedUri != null && pdfPassword != null && pageCount != null && currentValidation is RangeValidation.Valid && processState !is ProcessState.Processing
            ) {
                Icon(imageVector = Icons.AutoMirrored.Filled.CallSplit, contentDescription = null, tint = LocalContentColor.current)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.split_action), color = LocalContentColor.current, fontWeight = FontWeight.Bold)
            }

            ProcessStateView(state = processState, accentColor = AccentPdf)

            if (generatedFiles.isNotEmpty() && (currentValidation as? RangeValidation.Valid)?.ranges == generatedRanges) {
                Card(
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = pluralStringResource(R.plurals.split_files_made, generatedFiles.size, generatedFiles.size),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = accentText(SuccessGreen)
                            )
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        SaveAllButtons(
                            items = remember(generatedFiles) {
                                generatedFiles.mapIndexed { idx, f -> SaveItem(f, "application/pdf", splitPartName(fileName, f, idx)) }
                            },
                            noun = if (generatedFiles.size == 1) stringResource(R.string.noun_pdf) else stringResource(R.string.noun_pdfs)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { FileUtils.shareFiles(context, generatedFiles, "application/pdf") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(if (generatedFiles.size == 1) stringResource(R.string.share) else stringResource(R.string.share_all, generatedFiles.size), color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

/** Where a [Phrase] gets its text: [Resources] on screen, the English strings.xml in unit tests. */
interface Strings {
    fun get(@StringRes id: Int, vararg args: Any): String
    fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String
}

fun Resources.asStrings(): Strings = object : Strings {
    override fun get(id: Int, vararg args: Any) = getString(id, *args)
    override fun plural(id: Int, count: Int, vararg args: Any) = getQuantityString(id, count, *args)
}

/** Text looked up when it's shown, so the checks below stay testable without Android resources. */
typealias Phrase = (Strings) -> String

private fun phrase(@StringRes id: Int, vararg args: Any): Phrase = { it.get(id, *args) }

private fun pages(n: Int): Phrase = { it.plural(R.plurals.pages_count, n, n) }

sealed interface RangeValidation {
    data class Valid(val ranges: List<IntRange>, val previewText: Phrase) : RangeValidation
    data class Invalid(val errorMessage: Phrase) : RangeValidation
}

internal fun validateCustomRanges(text: String, totalPages: Int?): RangeValidation {
    val tokens = text.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    if (tokens.isEmpty()) {
        return RangeValidation.Invalid(phrase(R.string.split_err_need_range))
    }
    val ranges = mutableListOf<IntRange>()
    for (token in tokens) {
        if (token.contains("-")) {
            val parts = token.split("-").map { it.trim() }
            if (parts.size != 2) {
                return RangeValidation.Invalid(phrase(R.string.split_err_bad_range, token))
            }
            val s = parts[0].toIntOrNull()
                ?: return RangeValidation.Invalid(phrase(R.string.split_err_bad_number_in, parts[0], token))
            val e = parts[1].toIntOrNull()
                ?: return RangeValidation.Invalid(phrase(R.string.split_err_bad_number_in, parts[1], token))
            if (s < 1) {
                return RangeValidation.Invalid(phrase(R.string.split_err_pages_min))
            }
            if (s > e) {
                return RangeValidation.Invalid(phrase(R.string.split_err_range_order, token, s, e))
            }
            if (totalPages != null && (s > totalPages || e > totalPages)) {
                return RangeValidation.Invalid { it.get(R.string.split_err_range_too_long, token, pages(totalPages)(it)) }
            }
            ranges.add(s..e)
        } else {
            val p = token.toIntOrNull()
                ?: return RangeValidation.Invalid(phrase(R.string.split_err_bad_page, token))
            if (p < 1) {
                return RangeValidation.Invalid(phrase(R.string.split_err_page_min))
            }
            if (totalPages != null && p > totalPages) {
                return RangeValidation.Invalid { it.get(R.string.split_err_page_too_far, p, pages(totalPages)(it)) }
            }
            ranges.add(p..p)
        }
    }
    val count = ranges.size
    return RangeValidation.Valid(ranges) { it.plural(R.plurals.split_will_create, count, count) }
}

internal fun validateEveryN(intervalText: String, totalPages: Int?): RangeValidation {
    val n = intervalText.toIntOrNull()
    if (n == null || n < 1) {
        return RangeValidation.Invalid(phrase(R.string.split_err_interval))
    }
    val count = if (totalPages != null && totalPages > 0) {
        (totalPages + n - 1) / n
    } else {
        null
    }
    val preview: Phrase = if (count != null) {
        { it.plural(R.plurals.split_will_create, count, count) }
    } else {
        { it.get(R.string.split_chunks_of, pages(n)(it)) }
    }
    val ranges = if (totalPages != null && totalPages > 0) {
        PdfEngine.computeEveryNChunks(totalPages, n)
    } else {
        emptyList()
    }
    return RangeValidation.Valid(ranges, preview)
}

internal fun validateSingleRange(startText: String, endText: String, totalPages: Int?): RangeValidation {
    val s = startText.toIntOrNull()
        ?: return RangeValidation.Invalid(phrase(R.string.split_err_start))
    val e = endText.toIntOrNull()
        ?: return RangeValidation.Invalid(phrase(R.string.split_err_end))
    if (s < 1) {
        return RangeValidation.Invalid(phrase(R.string.split_err_start_min))
    }
    if (e < 1) {
        return RangeValidation.Invalid(phrase(R.string.split_err_end_min))
    }
    if (s > e) {
        return RangeValidation.Invalid(phrase(R.string.split_err_start_after_end, s, e))
    }
    if (totalPages != null && (s > totalPages || e > totalPages)) {
        return RangeValidation.Invalid { it.get(R.string.split_err_exceeds, pages(totalPages)(it)) }
    }
    val pageCount = e - s + 1
    return RangeValidation.Valid(listOf(s..e)) { it.get(R.string.split_extracts, s, e, pages(pageCount)(it)) }
}

/** "report_pages_1-3.pdf" from the engine's part file name (part_<n>_p<first>_p<last>_<time>.pdf). */
internal fun splitPartName(originalName: String?, part: File, index: Int): String {
    val base = originalName?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "document"
    val m = Regex("""^part_\d+_p(\d+)_p(\d+)_""").find(part.name)
    val pages = when {
        m == null -> "part_${index + 1}"
        m.groupValues[1] == m.groupValues[2] -> "page_${m.groupValues[1]}"
        else -> "pages_${m.groupValues[1]}-${m.groupValues[2]}"
    }
    return "${base}_$pages.pdf"
}

/** A starting point that fits the document: "1" for one page, otherwise two halves ("1-5, 6-10"). */
internal fun defaultRangesFor(pageCount: Int): String = when {
    pageCount <= 1 -> "1"
    pageCount == 2 -> "1, 2"
    else -> (pageCount / 2).let { half ->
        val first = if (half == 1) "1" else "1-$half"
        val second = if (half + 1 == pageCount) "$pageCount" else "${half + 1}-$pageCount"
        "$first, $second"
    }
}
