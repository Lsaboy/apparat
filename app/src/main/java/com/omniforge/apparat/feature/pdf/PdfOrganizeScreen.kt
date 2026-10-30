package com.omniforge.apparat.feature.pdf

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.omniforge.apparat.R
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omniforge.apparat.core.jobs.ToolJobs
import com.omniforge.apparat.core.jobs.retained
import com.omniforge.apparat.core.model.ProcessState
import com.omniforge.apparat.core.theme.*
import com.omniforge.apparat.core.ui.*
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.engine.pdf.PageOp
import com.omniforge.apparat.engine.pdf.PageThumbnails
import com.omniforge.apparat.engine.pdf.PdfEngine
import com.omniforge.apparat.engine.pdf.deletePages
import com.omniforge.apparat.engine.pdf.identityOps
import com.omniforge.apparat.engine.pdf.isUnchanged
import com.omniforge.apparat.engine.pdf.movePages
import com.omniforge.apparat.engine.pdf.rotatePages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Nav route; also the key for this tool's background job and retained state. */
private const val JOB_KEY = "pdf_organize"

/** Thumbnails are drawn this wide: sharp in a ~110dp cell without costing much memory. */
private const val THUMB_WIDTH_PX = 280

@Composable
fun PdfOrganizeScreen(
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

    // The pages of the result in order, and the ones picked, by their place in the original.
    var ops by retained(JOB_KEY, "ops") { mutableStateOf<List<PageOp>>(emptyList()) }
    var selected by retained(JOB_KEY, "selected") { mutableStateOf<Set<Int>>(emptySet()) }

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
        ops = emptyList()
        selected = emptySet()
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

    // A password-free copy of the PDF for drawing pages; replaced when the file changes.
    var previewFile by remember { mutableStateOf<File?>(null) }
    LaunchedEffect(selectedUri, currentPassword) {
        previewFile?.delete()
        previewFile = null
        val uri = selectedUri ?: return@LaunchedEffect
        val password = currentPassword ?: return@LaunchedEffect
        previewFile = PdfEngine.previewCopy(context, uri, password).getOrNull()
    }
    DisposableEffect(Unit) {
        onDispose { previewFile?.delete() }
    }

    var thumbnails by remember { mutableStateOf<PageThumbnails?>(null) }
    DisposableEffect(previewFile) {
        val file = previewFile
        val opened = file?.let { runCatching { PageThumbnails(it) }.getOrNull() }
        thumbnails = opened
        onDispose { opened?.close() }
    }

    val count = pageCount ?: 0
    val fileReady = selectedUri != null && currentPassword != null && ops.isNotEmpty()
    val running = processState is ProcessState.Processing
    val changed = fileReady && !isUnchanged(ops, count)

    // Any edit makes the last result out of date.
    fun edit(newOps: List<PageOp>) {
        ops = newOps
        if (processState is ProcessState.Success || processState is ProcessState.Error) processState = ProcessState.Idle
    }

    ToolScaffold(
        title = stringResource(R.string.tool_pdf_organize),
        categoryName = stringResource(R.string.category_pdf),
        accentColor = AccentPdf,
        onBack = onBack,
        jobKey = JOB_KEY
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 96.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                fullWidth("share") {
                    pendingShareUri?.let { pendingUri ->
                        PendingShareCard(
                            pendingUri = pendingUri,
                            onSwitch = {
                                ToolJobs.cancel(JOB_KEY)
                                lastHandledInitialUri = pendingUri
                                selectFile(pendingUri)
                            },
                            onDismiss = {
                                lastHandledInitialUri = pendingUri
                                pendingShareUri = null
                            }
                        )
                    }
                }

                fullWidth("file") {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        PdfPasswordGate(
                            uri = selectedUri,
                            fileName = fileName,
                            needsCheck = currentPassword == null,
                            accentColor = AccentPdf,
                            onReady = { password, pages ->
                                currentPassword = password
                                // A restored screen keeps its edits; a newly opened file starts fresh.
                                if (pageCount != pages || ops.isEmpty()) {
                                    ops = identityOps(pages)
                                    selected = emptySet()
                                }
                                pageCount = pages
                                processState = ProcessState.Idle
                            },
                            onFailed = { message ->
                                selectedUri = null
                                fileName = null
                                fileSize = null
                                pageCount = null
                                ops = emptyList()
                                selected = emptySet()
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
                    }
                }

                if (fileReady) {
                    fullWidth("hint") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.organize_hint),
                                style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                                modifier = Modifier.weight(1f)
                            )
                            val allSelected = selected.size == ops.size
                            TextButton(
                                onClick = { selected = if (allSelected) emptySet() else ops.map { it.sourceIndex }.toSet() },
                                enabled = !running
                            ) {
                                Text(
                                    text = stringResource(if (allSelected) R.string.clear else R.string.select_all),
                                    color = if (running) MaterialTheme.colorScheme.onSurfaceVariant else AccentPdf
                                )
                            }
                        }
                    }

                    itemsIndexed(ops, key = { _, op -> "page_${op.sourceIndex}" }) { index, op ->
                        PageCell(
                            op = op,
                            position = index + 1,
                            pageCount = ops.size,
                            thumbnails = thumbnails,
                            isSelected = op.sourceIndex in selected,
                            enabled = !running,
                            onToggle = {
                                selected = if (op.sourceIndex in selected) selected - op.sourceIndex else selected + op.sourceIndex
                            },
                            modifier = Modifier.animateItem()
                        )
                    }
                }

                fullWidth("footer") {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Info, contentDescription = null, tint = AccentPdf, modifier = Modifier.size(18.dp))
                            Text(
                                text = if (!currentPassword.isNullOrEmpty()) {
                                    stringResource(R.string.no_password_after)
                                } else {
                                    stringResource(R.string.organize_original_unchanged)
                                },
                                style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                        }

                        if (changed && !running) {
                            OutlinedButton(
                                onClick = {
                                    edit(identityOps(count))
                                    selected = emptySet()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.organize_start_over))
                            }
                        }

                        Button(
                            onClick = {
                                val uri = selectedUri ?: return@Button
                                val password = currentPassword ?: ""
                                val plan = ops
                                selected = emptySet()
                                ToolJobs.launch(context, JOB_KEY, context.getString(R.string.tool_pdf_organize)) { appContext ->
                                    processState = ProcessState.Processing(0.5f, appContext.getString(R.string.organizing))
                                    PdfEngine.organizePdf(appContext, uri, plan, password).fold(
                                        onSuccess = { outputFile ->
                                            processState = ProcessState.Success(
                                                outputFile = outputFile,
                                                message = appContext.resources.getQuantityString(R.plurals.organized_pages, plan.size, plan.size)
                                            )
                                        },
                                        onFailure = { err ->
                                            processState = ProcessState.Error(err.localizedMessage ?: appContext.getString(R.string.organize_failed))
                                        }
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentPdf, contentColor = onPrimaryForAccent(AccentPdf)),
                            enabled = changed && !running
                        ) {
                            Icon(imageVector = Icons.Default.Dashboard, contentDescription = null, tint = LocalContentColor.current)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.tool_pdf_organize_short),
                                color = LocalContentColor.current,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        ProcessStateView(state = processState, accentColor = AccentPdf)

                        if (processState is ProcessState.Success) {
                            val success = processState as ProcessState.Success
                            // The button sits above a long page grid, so a new result can land
                            // below the fold; scroll it up so the run doesn't look like it did nothing.
                            val resultView = remember { BringIntoViewRequester() }
                            var scrolledTo by rememberSaveable { mutableStateOf<String?>(null) }
                            LaunchedEffect(success.outputFile) {
                                if (scrolledTo != success.outputFile.path) {
                                    resultView.bringIntoView()
                                    scrolledTo = success.outputFile.path
                                }
                            }
                            Box(Modifier.bringIntoViewRequester(resultView)) {
                                ResultCard(
                                    outputFile = success.outputFile,
                                    originalSize = null, // dropped pages shrink it, which isn't a saving worth showing
                                    message = success.message,
                                    saveMimeType = FileUtils.mimeForFile(success.outputFile),
                                    saveName = remember(success.outputFile) { FileUtils.outputName(fileName, "document", "_organized", success.outputFile) },
                                    onShare = {
                                        FileUtils.shareFile(context, success.outputFile, FileUtils.mimeForFile(success.outputFile))
                                    }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }

            if (selected.isNotEmpty() && fileReady && !running) {
                SelectionBar(
                    selectedCount = selected.size,
                    canDelete = selected.size < ops.size,
                    canMoveEarlier = movePages(ops, selected, -1) != ops,
                    canMoveLater = movePages(ops, selected, 1) != ops,
                    onRotate = { delta -> edit(rotatePages(ops, selected, delta)) },
                    onMove = { step -> edit(movePages(ops, selected, step)) },
                    onDelete = {
                        edit(deletePages(ops, selected))
                        selected = emptySet()
                    }
                )
            }
        }
    }
}

private fun LazyGridScope.fullWidth(key: String, content: @Composable () -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
}

/** A file shared in while a job runs: switch to it or keep going. */
@Composable
private fun PendingShareCard(pendingUri: Uri, onSwitch: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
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
                    onClick = onSwitch,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentPdf, contentColor = onPrimaryForAccent(AccentPdf))
                ) {
                    Text(stringResource(R.string.switch_to_new_file), color = LocalContentColor.current, fontSize = 12.sp)
                }
                OutlinedButton(onClick = onDismiss) {
                    Text(stringResource(R.string.dismiss), fontSize = 12.sp)
                }
            }
        }
    }
}

/** One page in the grid, turned as it will be saved. Tapping picks it. */
@Composable
private fun PageCell(
    op: PageOp,
    position: Int,
    pageCount: Int,
    thumbnails: PageThumbnails?,
    isSelected: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bitmap by produceState<Bitmap?>(null, thumbnails, op.sourceIndex) {
        value = thumbnails?.get(op.sourceIndex, THUMB_WIDTH_PX)
    }
    val description = stringResource(R.string.organize_page_desc, op.sourceIndex + 1, position, pageCount)
    val shape = RoundedCornerShape(8.dp)

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) AccentPdf else MaterialTheme.colorScheme.outline,
                shape = shape
            )
            .clickable(enabled = enabled, role = Role.Checkbox, onClick = onToggle)
            .semantics {
                contentDescription = description
                selected = isSelected
            },
        contentAlignment = Alignment.Center
    ) {
        val shown = bitmap
        if (shown == null) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = AccentPdf)
        } else {
            // A square cell fits the page whichever way it's turned.
            Image(
                bitmap = remember(shown) { shown.asImageBitmap() },
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp)
                    .rotate(op.rotation.toFloat())
            )
        }
        if (isSelected) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(AccentPdf.copy(alpha = 0.12f))
            )
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = AccentPdf,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(20.dp)
                    .background(Color.White, CircleShape)
            )
        }
        // The page's number in the original file, so it can be found again after a move.
        Text(
            text = (op.sourceIndex + 1).toString(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (isSelected) onPrimaryForAccent(AccentPdf) else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(4.dp)
                .background(
                    if (isSelected) AccentPdf else MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(4.dp)
                )
                .border(1.dp, if (isSelected) AccentPdf else MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
                .padding(horizontal = 6.dp, vertical = 1.dp)
        )
    }
}

/** What can be done to the picked pages. */
@Composable
private fun SelectionBar(
    selectedCount: Int,
    canDelete: Boolean,
    canMoveEarlier: Boolean,
    canMoveLater: Boolean,
    onRotate: (Int) -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Text(
                text = pluralStringResource(R.plurals.organize_selected, selectedCount, selectedCount),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, top = 2.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                BarAction(Icons.Default.RotateLeft, stringResource(R.string.rotate_left)) { onRotate(-90) }
                BarAction(Icons.Default.RotateRight, stringResource(R.string.rotate_right)) { onRotate(90) }
                BarAction(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.move_earlier), enabled = canMoveEarlier) { onMove(-1) }
                BarAction(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.move_later), enabled = canMoveLater) { onMove(1) }
                BarAction(Icons.Default.Delete, stringResource(R.string.delete_pages), enabled = canDelete, tint = ErrorRed, onClick = onDelete)
            }
        }
    }
}

@Composable
private fun BarAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .widthIn(min = 56.dp)
    ) {
        val color = if (enabled) tint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1
        )
    }
}
