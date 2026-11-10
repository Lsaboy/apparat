package com.omniforge.apparat.feature.image

import androidx.compose.ui.res.stringResource
import com.omniforge.apparat.R
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omniforge.apparat.core.jobs.ToolJobs
import com.omniforge.apparat.core.jobs.retained
import com.omniforge.apparat.core.model.ProcessState
import com.omniforge.apparat.core.theme.*
import com.omniforge.apparat.core.ui.*
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.core.util.SaveItem
import com.omniforge.apparat.engine.image.BATCH_SHRINK_MAX_PHOTOS
import com.omniforge.apparat.engine.image.ImageEngine
import com.omniforge.apparat.engine.image.batchShrinkSaveNames
import com.omniforge.apparat.engine.image.batchShrinkSummary
import java.io.File

/** Nav route; also the key for this tool's background job and retained state. */
private const val JOB_KEY = "image_batch_shrink"

private const val MIN_TARGET_KB = 5
private const val MAX_TARGET_KB = 20000
private val TARGET_KB_PRESETS = listOf(20, 50, 100, 200, 500)

/** Largest side kept when decoding; the size search shrinks further only if it must. */
private const val TARGET_MODE_MAX_DIMENSION = 4096

/** How one photo of the batch came out. [file] is null when it couldn't be read. */
private data class BatchShrinkResult(
    val name: String,
    val originalBytes: Long,
    val file: File?,
    val fits: Boolean,
    val error: String? = null
)

@Composable
fun ImageBatchShrinkScreen(
    initialUris: List<Uri> = emptyList(),
    shareToken: Long = 0L,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    var selectedUris by retained(JOB_KEY, "selectedUris") { mutableStateOf<List<Uri>>(emptyList()) }
    var lastShareToken by retained(JOB_KEY, "lastShareToken") { mutableStateOf(0L) }
    var targetKbText by retained(JOB_KEY, "targetKbText") { mutableStateOf("100") }
    val targetKb = targetKbText.toIntOrNull()?.takeIf { it in MIN_TARGET_KB..MAX_TARGET_KB }
    var stripExif by retained(JOB_KEY, "stripExif") { mutableStateOf(true) }
    var results by retained(JOB_KEY, "results") { mutableStateOf<List<BatchShrinkResult>>(emptyList()) }
    var processState by retained(JOB_KEY, "processState") { mutableStateOf<ProcessState>(ProcessState.Idle) }

    fun addPhotos(uris: List<Uri>) {
        val merged = (selectedUris + uris).distinct()
        if (merged.size > BATCH_SHRINK_MAX_PHOTOS) {
            Toast.makeText(context, context.getString(R.string.batch_max_toast, BATCH_SHRINK_MAX_PHOTOS), Toast.LENGTH_SHORT).show()
        }
        selectedUris = merged.take(BATCH_SHRINK_MAX_PHOTOS)
        results = emptyList()
        processState = ProcessState.Idle
    }

    // Photos shared from the gallery are added to the list (once per share).
    LaunchedEffect(shareToken) {
        if (initialUris.isNotEmpty() && shareToken != lastShareToken && !ToolJobs.isRunning(JOB_KEY)) {
            lastShareToken = shareToken
            addPhotos(initialUris)
        }
    }

    val multiPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) addPhotos(uris)
    }

    val busy = processState is ProcessState.Processing

    ToolScaffold(
        title = stringResource(R.string.tool_image_batch_shrink),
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

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !busy) { multiPicker.launch(arrayOf("image/*")) },
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, if (selectedUris.isNotEmpty()) AccentImage else MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.AddPhotoAlternate,
                        contentDescription = null,
                        tint = AccentImage,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(
                            text = if (selectedUris.isEmpty()) stringResource(R.string.batch_select) else stringResource(R.string.add_more_photos),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        )
                        Text(
                            text = if (selectedUris.isEmpty()) stringResource(R.string.batch_pick_hint, BATCH_SHRINK_MAX_PHOTOS)
                            else stringResource(R.string.selected_tap_add_more, selectedUris.size),
                            style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                    }
                }
            }

            if (selectedUris.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    selectedUris.forEach { uri ->
                        key(uri) {
                            val name = remember(uri) { FileUtils.getFileName(context, uri) }
                            val size = remember(uri) { FileUtils.getFileSize(context, uri) }
                            PhotoRow(
                                name = name,
                                detail = FileUtils.formatFileSize(size),
                                canRemove = !busy,
                                onRemove = {
                                    selectedUris = selectedUris - uri
                                    results = emptyList()
                                    processState = ProcessState.Idle
                                }
                            )
                        }
                    }
                    if (selectedUris.size > 1) {
                        TextButton(
                            onClick = { selectedUris = emptyList(); results = emptyList(); processState = ProcessState.Idle },
                            enabled = !busy
                        ) {
                            Text(stringResource(R.string.clear_all), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.batch_target),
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
                                onClick = { targetKbText = kb.toString(); results = emptyList(); processState = ProcessState.Idle },
                                enabled = !busy,
                                label = { Text("$kb KB", fontSize = 12.sp) },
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
                        onValueChange = {
                            targetKbText = it.filter(Char::isDigit).take(5)
                            results = emptyList()
                            processState = ProcessState.Idle
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                        label = { Text(stringResource(R.string.shrink_custom_kb)) },
                        singleLine = true,
                        isError = targetKb == null,
                        supportingText = {
                            Text(
                                if (targetKb == null) stringResource(R.string.batch_size_range, MIN_TARGET_KB, MAX_TARGET_KB)
                                else stringResource(R.string.batch_keeps_resolution),
                                color = if (targetKb == null) ErrorRed else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(8.dp)
                    )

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
                            enabled = !busy,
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
                    val limitKb = targetKb ?: return@Button
                    val uris = selectedUris
                    if (uris.isEmpty()) return@Button
                    results = emptyList()
                    ToolJobs.launch(context, JOB_KEY, context.getString(R.string.tool_image_batch_shrink)) { appContext ->
                        val done = mutableListOf<BatchShrinkResult>()
                        uris.forEachIndexed { index, uri ->
                            processState = ProcessState.Processing(index.toFloat() / uris.size, appContext.getString(R.string.batch_progress, index + 1, uris.size))
                            val name = FileUtils.getFileName(appContext, uri)
                            val originalBytes = FileUtils.getFileSize(appContext, uri)
                            val result = ImageEngine.shrinkToTargetKb(
                                context = appContext,
                                inputUri = uri,
                                targetKb = limitKb,
                                maxDimension = TARGET_MODE_MAX_DIMENSION,
                                stripExif = stripExif
                            )
                            done += result.fold(
                                onSuccess = { file -> BatchShrinkResult(name, originalBytes, file, fits = file.length() <= limitKb * 1000L) },
                                onFailure = { err ->
                                    if (err is kotlinx.coroutines.CancellationException) throw err
                                    BatchShrinkResult(name, originalBytes, null, fits = false, error = err.localizedMessage ?: appContext.getString(R.string.batch_unreadable))
                                }
                            )
                        }
                        results = done.toList()
                        val firstFile = done.firstNotNullOfOrNull { it.file }
                        val summary = batchShrinkSummary(
                            fitCount = done.count { it.fits },
                            overCount = done.count { it.file != null && !it.fits },
                            failedCount = done.count { it.file == null },
                            limitKb = limitKb
                        )
                        processState = if (firstFile != null) {
                            ProcessState.Success(outputFile = firstFile, message = summary)
                        } else {
                            ProcessState.Error(summary)
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentImage, contentColor = onPrimaryForAccent(AccentImage)),
                enabled = selectedUris.isNotEmpty() && targetKb != null && !busy
            ) {
                Icon(imageVector = Icons.Default.Compress, contentDescription = null, tint = LocalContentColor.current)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (selectedUris.size > 1) stringResource(R.string.batch_shrink_n, selectedUris.size) else stringResource(R.string.tool_image_shrink_short),
                    color = LocalContentColor.current,
                    fontWeight = FontWeight.Bold
                )
            }

            ProcessStateView(state = processState, accentColor = AccentImage)

            val produced = results.filter { it.file != null }
            if (results.isNotEmpty() && processState !is ProcessState.Processing) {
                Card(
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        results.forEach { r ->
                            ResultRow(r)
                        }
                        if (produced.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            val saveNames = remember(results) { batchShrinkSaveNames(produced.map { it.name }) }
                            SaveAllButtons(
                                items = remember(results) {
                                    produced.mapIndexed { i, r -> SaveItem(r.file!!, "image/jpeg", saveNames[i]) }
                                },
                                noun = if (produced.size == 1) stringResource(R.string.noun_photo) else stringResource(R.string.noun_photos)
                            )
                            OutlinedButton(
                                onClick = { FileUtils.shareFiles(context, produced.mapNotNull { it.file }, "image/jpeg") },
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
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

/** One picked photo with a remove button; also used by Image Convert. */
@Composable
internal fun PhotoRow(name: String, detail: String, canRemove: Boolean, onRemove: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 2.dp, bottom = 2.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
            )
            IconButton(onClick = onRemove, enabled = canRemove) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.remove_item, name))
            }
        }
    }
}

@Composable
private fun ResultRow(r: BatchShrinkResult) {
    val (detail, color) = when {
        r.file == null -> (r.error ?: stringResource(R.string.batch_unreadable)) to ErrorRed
        r.fits -> "${FileUtils.formatFileSize(r.originalBytes)} → ${FileUtils.formatFileSize(r.file.length())}" to accentText(SuccessGreen)
        else -> stringResource(R.string.batch_still_size, FileUtils.formatFileSize(r.file.length())) to ErrorRed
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
