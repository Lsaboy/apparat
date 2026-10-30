package com.omniforge.apparat.feature.video

import androidx.compose.ui.res.stringResource
import com.omniforge.apparat.R
import androidx.compose.foundation.BorderStroke
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.omniforge.apparat.core.jobs.ToolJobs
import com.omniforge.apparat.core.jobs.retained
import com.omniforge.apparat.core.model.ProcessState
import com.omniforge.apparat.core.theme.*
import com.omniforge.apparat.core.ui.*
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.engine.video.VideoEngine
import kotlinx.coroutines.launch

/** Nav route; also the key for this tool's background job and retained state. */
private const val JOB_KEY = "video_caption"

@Composable
fun VideoCaptionScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var videoUri by retained(JOB_KEY, "videoUri") { mutableStateOf<Uri?>(null) }
    var videoName by retained(JOB_KEY, "videoName") { mutableStateOf<String?>(null) }
    var videoSize by retained(JOB_KEY, "videoSize") { mutableStateOf<Long?>(null) }

    var subtitleUri by retained(JOB_KEY, "subtitleUri") { mutableStateOf<Uri?>(null) }
    var subtitleName by retained(JOB_KEY, "subtitleName") { mutableStateOf<String?>(null) }

    var fontSize by retained(JOB_KEY, "fontSize") { mutableFloatStateOf(20f) }
    var processState by retained(JOB_KEY, "processState") { mutableStateOf<ProcessState>(ProcessState.Idle) }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            videoUri = it
            videoName = FileUtils.getFileName(context, it)
            videoSize = FileUtils.getFileSize(context, it)
            processState = ProcessState.Idle
        }
    }

    val subPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            subtitleUri = it
            subtitleName = FileUtils.getFileName(context, it)
            processState = ProcessState.Idle
        }
    }

    ToolScaffold(
        title = stringResource(R.string.tool_video_caption),
        categoryName = stringResource(R.string.category_video),
        accentColor = AccentVideo,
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

            // Select Video
            FileSelectionCard(
                fileName = videoName,
                fileSize = videoSize,
                placeholderText = stringResource(R.string.caption_select_video),
                icon = Icons.Default.VideoFile,
                accentColor = AccentVideo,
                onClick = { videoPicker.launch(arrayOf("video/*")) }
            )

            // Select Subtitle (.srt / .vtt)
            FileSelectionCard(
                fileName = subtitleName,
                fileSize = null,
                placeholderText = stringResource(R.string.caption_select_subs),
                icon = Icons.Default.Subtitles,
                accentColor = AccentVideo,
                onClick = { subPicker.launch(arrayOf("*/*")) }
            )

            // Subtitle Options
            Card(
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.caption_text_size, fontSize.toInt()),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Slider(
                        value = fontSize,
                        onValueChange = { fontSize = it },
                        valueRange = 12f..36f,
                        steps = 11,
                        colors = SliderDefaults.colors(
                            activeTickColor = androidx.compose.ui.graphics.Color.Transparent,
                            inactiveTickColor = androidx.compose.ui.graphics.Color.Transparent,
                            thumbColor = AccentVideo,
                            activeTrackColor = AccentVideo,
                            inactiveTrackColor = MaterialTheme.colorScheme.outline
                        )
                    )
                    Text(
                        text = stringResource(R.string.caption_explain),
                        style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                }
            }

            Button(
                onClick = {
                    val vUri = videoUri ?: return@Button
                    val sUri = subtitleUri ?: return@Button
                    ToolJobs.launch(context, JOB_KEY, context.getString(R.string.tool_video_caption)) { appContext ->
                        processState = ProcessState.Processing(0f, appContext.getString(R.string.caption_burning))
                        val result = VideoEngine.burnSubtitles(
                            context = appContext,
                            videoUri = vUri,
                            subtitleUri = sUri,
                            fontSize = fontSize.toInt(),
                            onProgress = { p, msg ->
                                processState = ProcessState.Processing(p, msg)
                            }
                        )
                        result.fold(
                            onSuccess = { outputFile ->
                                processState = ProcessState.Success(
                                    outputFile = outputFile,
                                    message = appContext.getString(R.string.caption_done)
                                )
                            },
                            onFailure = { err ->
                                processState = ProcessState.Error(err.localizedMessage ?: appContext.getString(R.string.caption_failed))
                            }
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentVideo, contentColor = onPrimaryForAccent(AccentVideo)),
                enabled = videoUri != null && subtitleUri != null && processState !is ProcessState.Processing
            ) {
                Icon(imageVector = Icons.Default.Subtitles, contentDescription = null, tint = LocalContentColor.current)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.caption_button), color = LocalContentColor.current, fontWeight = FontWeight.Bold)
            }

            ProcessStateView(state = processState, accentColor = AccentVideo)

            if (processState is ProcessState.Success) {
                val success = processState as ProcessState.Success
                ResultCard(
                    outputFile = success.outputFile,
                    originalSize = videoSize,
                    message = success.message,
                    saveMimeType = FileUtils.mimeForFile(success.outputFile),
                    saveName = remember(success.outputFile) { FileUtils.outputName(videoName, "video", "_captioned", success.outputFile) },
                    onShare = {
                        FileUtils.shareFile(context, success.outputFile, FileUtils.mimeForFile(success.outputFile))
                    }
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
