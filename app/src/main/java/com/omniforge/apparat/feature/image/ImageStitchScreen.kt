package com.omniforge.apparat.feature.image

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omniforge.apparat.core.jobs.ToolJobs
import com.omniforge.apparat.core.jobs.retained
import com.omniforge.apparat.core.model.ProcessState
import com.omniforge.apparat.core.theme.AccentImage
import com.omniforge.apparat.core.ui.*
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.engine.image.ImageOutputFormat
import com.omniforge.apparat.engine.image.ImageStitcher
import com.omniforge.apparat.engine.image.StitchBackground
import com.omniforge.apparat.engine.image.StitchLayout

private const val JOB_KEY = "image_stitch"

private enum class StitchSpacingOption(val label: String, val px: Int) {
    NONE("None", 0),
    TIGHT("8 px", 8),
    GAP("24 px", 24)
}

@Composable
fun ImageStitchScreen(
    initialUris: List<Uri> = emptyList(),
    shareToken: Long = 0L,
    onNavigateToTool: ((route: String, uri: Uri) -> Unit)? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    var selectedUris by retained(JOB_KEY, "selectedUris") { mutableStateOf<List<Uri>>(initialUris) }
    var lastShareToken by retained(JOB_KEY, "lastShareToken") { mutableStateOf(shareToken) }
    var layout by retained(JOB_KEY, "layout") { mutableStateOf(StitchLayout.VERTICAL) }
    var spacing by retained(JOB_KEY, "spacing") { mutableStateOf(StitchSpacingOption.NONE) }
    var background by retained(JOB_KEY, "background") { mutableStateOf(StitchBackground.WHITE) }
    var outputFormat by retained(JOB_KEY, "outputFormat") { mutableStateOf(ImageOutputFormat.JPEG) }
    var processState by retained(JOB_KEY, "processState") { mutableStateOf<ProcessState>(ProcessState.Idle) }

    LaunchedEffect(shareToken) {
        if (initialUris.isNotEmpty() && shareToken != 0L && shareToken != lastShareToken) {
            lastShareToken = shareToken
            selectedUris = (selectedUris + initialUris).distinct()
            processState = ProcessState.Idle
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            selectedUris = (selectedUris + uris).distinct()
            processState = ProcessState.Idle
        }
    }

    ToolScaffold(
        title = "Stitch Images",
        categoryName = "Photo & Image",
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
                        text = "Pick 2 or more screenshots or photos, arrange their order, and combine them vertically, side-by-side, or in a 2×2 grid.",
                        style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !busy) { picker.launch(arrayOf("image/*")) },
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, if (selectedUris.isNotEmpty()) AccentImage else MaterialTheme.colorScheme.outline)
            ) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, tint = AccentImage, modifier = Modifier.size(32.dp))
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (selectedUris.isEmpty()) "Add Images to Stitch" else "${selectedUris.size} images selected",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = "Tap to pick photos or screenshots",
                            style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                    }
                    if (selectedUris.isNotEmpty() && !busy) {
                        TextButton(onClick = {
                            selectedUris = emptyList()
                            processState = ProcessState.Idle
                        }) {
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
                        Text(
                            text = "ORDER (${selectedUris.size})",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                        selectedUris.forEachIndexed { idx, uri ->
                            val name = remember(uri) { FileUtils.getFileName(context, uri) }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${idx + 1}.",
                                    style = MaterialTheme.typography.labelMedium.copy(color = AccentImage, fontWeight = FontWeight.Bold),
                                    modifier = Modifier.width(24.dp)
                                )
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        if (idx > 0) {
                                            selectedUris = selectedUris.toMutableList().apply {
                                                val item = removeAt(idx)
                                                add(idx - 1, item)
                                            }
                                        }
                                    },
                                    enabled = !busy && idx > 0,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = {
                                        if (idx < selectedUris.lastIndex) {
                                            selectedUris = selectedUris.toMutableList().apply {
                                                val item = removeAt(idx)
                                                add(idx + 1, item)
                                            }
                                        }
                                    },
                                    enabled = !busy && idx < selectedUris.lastIndex,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = {
                                        selectedUris = selectedUris.toMutableList().apply { removeAt(idx) }
                                    },
                                    enabled = !busy,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Layout options
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "LAYOUT",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    BraunSegmentedControl(
                        options = StitchLayout.entries,
                        selectedOption = layout,
                        onOptionSelected = { layout = it },
                        labelForOption = { it.label }
                    )

                    Text(
                        "SPACING",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    BraunSegmentedControl(
                        options = StitchSpacingOption.entries,
                        selectedOption = spacing,
                        onOptionSelected = { spacing = it },
                        labelForOption = { it.label }
                    )

                    Text(
                        "BACKGROUND",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StitchBackground.entries.forEach { bg ->
                            val selected = background == bg
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    background = bg
                                    if (bg == StitchBackground.TRANSPARENT) {
                                        outputFormat = ImageOutputFormat.PNG
                                    }
                                },
                                label = { Text(bg.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                shape = RoundedCornerShape(4.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentImage.copy(alpha = 0.15f),
                                    selectedLabelColor = AccentImage
                                ),
                                border = BorderStroke(1.dp, if (selected) AccentImage else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                            )
                        }
                    }

                    if (background != StitchBackground.TRANSPARENT) {
                        Text(
                            "OUTPUT FORMAT",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                        BraunSegmentedControl(
                            options = listOf(ImageOutputFormat.JPEG, ImageOutputFormat.PNG),
                            selectedOption = outputFormat,
                            onOptionSelected = { outputFormat = it },
                            labelForOption = { it.name }
                        )
                    }
                }
            }

            Button(
                onClick = {
                    val uris = selectedUris
                    val currentLayout = layout
                    val currentSpacing = spacing.px
                    val currentBg = background
                    val currentFmt = if (currentBg == StitchBackground.TRANSPARENT) ImageOutputFormat.PNG else outputFormat
                    ToolJobs.launch(context, JOB_KEY, "Stitch Images") { appContext ->
                        processState = ProcessState.Processing(0f, "Preparing images...")
                        val res = ImageStitcher.stitch(
                            context = appContext,
                            uris = uris,
                            layout = currentLayout,
                            spacingPx = currentSpacing,
                            background = currentBg,
                            outputFormat = currentFmt,
                            onProgress = { p, msg -> processState = ProcessState.Processing(p, msg) }
                        )
                        res.fold(
                            onSuccess = { out ->
                                processState = ProcessState.Success(
                                    out,
                                    "Stitched ${uris.size} images (${FileUtils.formatFileSize(out.length())})"
                                )
                            },
                            onFailure = { err ->
                                processState = ProcessState.Error(err.localizedMessage ?: "Failed to stitch images")
                            }
                        )
                    }
                },
                enabled = selectedUris.size >= 2 && !busy,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentImage, contentColor = MaterialTheme.colorScheme.onPrimary),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(Icons.Default.ViewModule, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (selectedUris.size < 2) "Select at least 2 images" else "Stitch ${selectedUris.size} Images",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }

            val success = processState as? ProcessState.Success
            if (success != null) {
                val outFmt = if (background == StitchBackground.TRANSPARENT) ImageOutputFormat.PNG else outputFormat
                ResultCard(
                    outputFile = success.outputFile,
                    message = success.message,
                    saveMimeType = outFmt.mimeType,
                    saveName = "stitched${outFmt.extension}",
                    onShare = { FileUtils.shareFile(context, success.outputFile, outFmt.mimeType) },
                    onOpenFile = { FileUtils.openFile(context, success.outputFile, outFmt.mimeType) },
                    chainActions = if (onNavigateToTool != null) {
                        val outUri = FileUtils.getContentUri(context, success.outputFile)
                        listOf(
                            ToolChainAction("Shrink Image", Icons.Default.Compress) {
                                onNavigateToTool("image_shrink", outUri)
                            },
                            ToolChainAction("Photos to PDF", Icons.Default.PictureAsPdf) {
                                onNavigateToTool("images_to_pdf", outUri)
                            },
                            ToolChainAction("Strip EXIF", Icons.Default.Security) {
                                onNavigateToTool("exif_strip", outUri)
                            }
                        )
                    } else emptyList()
                )
            } else {
                ProcessStateView(state = processState, accentColor = AccentImage)
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
