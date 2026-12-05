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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omniforge.apparat.core.jobs.ToolJobs
import com.omniforge.apparat.core.jobs.retained
import com.omniforge.apparat.core.model.ProcessState
import com.omniforge.apparat.core.theme.AccentImage
import com.omniforge.apparat.core.ui.*
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.engine.image.SignatureCleaner
import com.omniforge.apparat.engine.image.SignatureInkColor

private const val JOB_KEY = "signature_cleaner"

private enum class SignatureOutputMode(val label: String, val transparent: Boolean) {
    TRANSPARENT_PNG("Transparent PNG", true),
    WHITE_JPEG("White JPEG", false)
}

@Composable
fun SignatureCleanerScreen(
    initialUri: Uri? = null,
    onNavigateToTool: ((route: String, uri: Uri) -> Unit)? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    var lastHandledInitialUri by retained(JOB_KEY, "lastHandledInitialUri") { mutableStateOf<Uri?>(initialUri) }
    var selectedUri by retained(JOB_KEY, "selectedUri") { mutableStateOf(initialUri) }
    var fileName by retained(JOB_KEY, "fileName") { mutableStateOf(initialUri?.let { FileUtils.getFileName(context, it) }) }
    var fileSize by retained(JOB_KEY, "fileSize") { mutableStateOf(initialUri?.let { FileUtils.getFileSize(context, it) }) }

    var sensitivity by retained(JOB_KEY, "sensitivity") { mutableFloatStateOf(0.55f) }
    var inkColor by retained(JOB_KEY, "inkColor") { mutableStateOf(SignatureInkColor.BLACK) }
    var outputMode by retained(JOB_KEY, "outputMode") { mutableStateOf(SignatureOutputMode.TRANSPARENT_PNG) }
    var autoCrop by retained(JOB_KEY, "autoCrop") { mutableStateOf(true) }
    var targetKb by retained(JOB_KEY, "targetKb") { mutableStateOf<Int?>(null) }
    var processState by retained(JOB_KEY, "processState") { mutableStateOf<ProcessState>(ProcessState.Idle) }

    fun select(uri: Uri) {
        selectedUri = uri
        fileName = FileUtils.getFileName(context, uri)
        fileSize = FileUtils.getFileSize(context, uri)
        processState = ProcessState.Idle
    }

    LaunchedEffect(initialUri) {
        if (initialUri != null && initialUri != lastHandledInitialUri && !ToolJobs.isRunning(JOB_KEY)) {
            lastHandledInitialUri = initialUri
            select(initialUri)
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { select(it) }
    }

    ToolScaffold(
        title = "Signature Cleaner",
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
                        text = "Pick a photo of your signature on paper to strip shadows and export a transparent PNG or white portal JPEG.",
                        style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                }
            }

            FileSelectionCard(
                fileName = fileName,
                fileSize = fileSize,
                placeholderText = "Select Signature Photo",
                icon = Icons.Default.Draw,
                accentColor = AccentImage,
                onClick = { if (!busy) picker.launch(arrayOf("image/*")) }
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "OUTPUT FORMAT",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    BraunSegmentedControl(
                        options = SignatureOutputMode.entries,
                        selectedOption = outputMode,
                        onOptionSelected = { outputMode = it },
                        labelForOption = { it.label }
                    )

                    Text(
                        "INK COLOR",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    BraunSegmentedControl(
                        options = SignatureInkColor.entries,
                        selectedOption = inkColor,
                        onOptionSelected = { inkColor = it },
                        labelForOption = { it.label }
                    )

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "INK SENSITIVITY",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                            Text(
                                "${(sensitivity * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = AccentImage)
                            )
                        }
                        Slider(
                            value = sensitivity,
                            onValueChange = { sensitivity = it },
                            valueRange = 0.1f..0.95f,
                            enabled = !busy,
                            colors = SliderDefaults.colors(
                                thumbColor = AccentImage,
                                activeTrackColor = AccentImage
                            )
                        )
                    }

                    if (!outputMode.transparent) {
                        Text(
                            "PORTAL FILE SIZE LIMIT (OPTIONAL)",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(null to "Auto", 20 to "≤ 20 KB", 50 to "≤ 50 KB", 100 to "≤ 100 KB").forEach { (kb, label) ->
                                val selected = targetKb == kb
                                FilterChip(
                                    selected = selected,
                                    onClick = { targetKb = kb },
                                    label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                    shape = RoundedCornerShape(4.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AccentImage.copy(alpha = 0.15f),
                                        selectedLabelColor = AccentImage
                                    ),
                                    border = BorderStroke(1.dp, if (selected) AccentImage else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = !busy) { autoCrop = !autoCrop }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = autoCrop,
                            onCheckedChange = { autoCrop = it },
                            enabled = !busy,
                            colors = CheckboxDefaults.colors(checkedColor = AccentImage)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Auto-crop whitespace", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                            Text("Trim empty paper margins around the signature", style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val uri = selectedUri ?: return@Button
                    val sens = sensitivity
                    val ink = inkColor
                    val transparent = outputMode.transparent
                    val crop = autoCrop
                    val kb = if (transparent) null else targetKb
                    ToolJobs.launch(context, JOB_KEY, "Signature Cleaner") { appContext ->
                        processState = ProcessState.Processing(0.4f, "Extracting ink...")
                        val res = SignatureCleaner.cleanSignature(
                            context = appContext,
                            uri = uri,
                            sensitivity = sens,
                            inkColor = ink,
                            transparentBg = transparent,
                            autoCrop = crop,
                            targetKb = kb
                        )
                        res.fold(
                            onSuccess = { out ->
                                processState = ProcessState.Success(
                                    out,
                                    "Signature cleaned (${FileUtils.formatFileSize(out.length())})"
                                )
                            },
                            onFailure = { err ->
                                processState = ProcessState.Error(err.localizedMessage ?: "Failed to clean signature")
                            }
                        )
                    }
                },
                enabled = selectedUri != null && !busy,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentImage, contentColor = MaterialTheme.colorScheme.onPrimary),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(Icons.Default.Draw, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Clean Signature", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }

            val success = processState as? ProcessState.Success
            if (success != null) {
                val isPng = outputMode.transparent
                val mime = if (isPng) "image/png" else "image/jpeg"
                val ext = if (isPng) ".png" else ".jpg"
                ResultCard(
                    outputFile = success.outputFile,
                    originalSize = fileSize,
                    message = success.message,
                    saveMimeType = mime,
                    saveName = "signature_clean$ext",
                    onShare = { FileUtils.shareFile(context, success.outputFile, mime) },
                    onOpenFile = { FileUtils.openFile(context, success.outputFile, mime) },
                    chainActions = if (onNavigateToTool != null) {
                        val outUri = FileUtils.getContentUri(context, success.outputFile)
                        listOf(
                            ToolChainAction("Portal Photo Maker", Icons.Default.Badge) {
                                onNavigateToTool("portal_photo", outUri)
                            },
                            ToolChainAction("Shrink Image", Icons.Default.Compress) {
                                onNavigateToTool("image_shrink", outUri)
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
