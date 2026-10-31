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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omniforge.apparat.core.jobs.ToolJobs
import com.omniforge.apparat.core.jobs.retained
import com.omniforge.apparat.core.model.ProcessState
import com.omniforge.apparat.core.theme.*
import com.omniforge.apparat.core.ui.*
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.engine.pdf.PdfEngine
import com.omniforge.apparat.engine.pdf.newPasswordProblem

/** Nav route; also the key for this tool's background job and retained state. */
private const val JOB_KEY = "pdf_protect"

@Composable
fun PdfProtectScreen(
    initialUri: Uri? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    var lastHandledInitialUri by retained(JOB_KEY, "lastHandledInitialUri") { mutableStateOf<Uri?>(initialUri) }
    var pendingShareUri by retained(JOB_KEY, "pendingShareUri") { mutableStateOf<Uri?>(null) }

    var selectedUri by retained(JOB_KEY, "selectedUri") { mutableStateOf(initialUri) }
    var fileName by retained(JOB_KEY, "fileName") { mutableStateOf(initialUri?.let { FileUtils.getFileName(context, it) }) }
    var fileSize by retained(JOB_KEY, "fileSize") { mutableStateOf(initialUri?.let { FileUtils.getFileSize(context, it) }) }

    // Verified current password for selectedUri ("" = none); null until PdfPasswordGate has checked.
    var currentPassword by retained(JOB_KEY, "currentPassword") { mutableStateOf<String?>(null) }
    var pageCount by retained(JOB_KEY, "pageCount") { mutableStateOf<Int?>(null) }

    var newPassword by retained(JOB_KEY, "newPassword") { mutableStateOf("") }
    var confirmPassword by retained(JOB_KEY, "confirmPassword") { mutableStateOf("") }
    var isPasswordVisible by retained(JOB_KEY, "isPasswordVisible") { mutableStateOf(false) }
    // Only show "don't match" once the user has typed into the confirm field.
    var confirmTouched by retained(JOB_KEY, "confirmTouched") { mutableStateOf(false) }
    var allowPrinting by retained(JOB_KEY, "allowPrinting") { mutableStateOf(true) }
    var allowCopying by retained(JOB_KEY, "allowCopying") { mutableStateOf(true) }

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

    val passwordProblem = newPasswordProblem(newPassword, confirmPassword)
    val showMismatch = confirmTouched && newPassword.length >= 4 && confirmPassword != newPassword

    ToolScaffold(
        title = stringResource(R.string.tool_pdf_protect_short),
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
                placeholderText = stringResource(R.string.protect_select),
                icon = Icons.Default.PictureAsPdf,
                accentColor = AccentPdf,
                onClick = { filePicker.launch(arrayOf("application/pdf")) }
            )

            if (!currentPassword.isNullOrEmpty()) {
                Text(
                    text = stringResource(R.string.protect_has_password),
                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }

            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AccentPdf,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                cursorColor = AccentPdf
            )
            val transformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation()

            OutlinedTextField(
                value = newPassword,
                onValueChange = { newPassword = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.protect_new_password), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                singleLine = true,
                visualTransformation = transformation,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                trailingIcon = {
                    IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                        Icon(
                            imageVector = if (isPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = if (isPasswordVisible) stringResource(R.string.hide_password) else stringResource(R.string.show_password),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                supportingText = {
                    if (newPassword.isNotEmpty() && newPassword.length < 4) Text(stringResource(R.string.protect_min_chars))
                },
                isError = newPassword.isNotEmpty() && newPassword.length < 4,
                colors = fieldColors,
                shape = RoundedCornerShape(8.dp)
            )

            OutlinedTextField(
                value = confirmPassword,
                onValueChange = {
                    confirmPassword = it
                    confirmTouched = true
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.protect_type_again), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                singleLine = true,
                visualTransformation = transformation,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                supportingText = { if (showMismatch) Text(stringResource(R.string.protect_mismatch)) },
                isError = showMismatch,
                colors = fieldColors,
                shape = RoundedCornerShape(8.dp)
            )

            Card(
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    PermissionRow(
                        title = stringResource(R.string.protect_allow_print),
                        checked = allowPrinting,
                        onCheckedChange = { allowPrinting = it }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    PermissionRow(
                        title = stringResource(R.string.protect_allow_copy),
                        checked = allowCopying,
                        onCheckedChange = { allowCopying = it }
                    )
                    Text(
                        text = stringResource(R.string.protect_perm_note),
                        style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.Info, contentDescription = null, tint = InfoTint, modifier = Modifier.size(18.dp))
                Text(
                    text = stringResource(R.string.protect_write_down),
                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }

            Button(
                onClick = {
                    val uri = selectedUri ?: return@Button
                    val password = newPassword
                    val oldPassword = currentPassword ?: ""
                    val printing = allowPrinting
                    val copying = allowCopying
                    ToolJobs.launch(context, JOB_KEY, context.getString(R.string.tool_pdf_protect_short)) { appContext ->
                        processState = ProcessState.Processing(0.5f, appContext.getString(R.string.protect_encrypting))
                        val result = PdfEngine.addPassword(
                            appContext, uri, password,
                            allowPrinting = printing,
                            allowCopying = copying,
                            currentPassword = oldPassword
                        )
                        result.fold(
                            onSuccess = { outputFile ->
                                processState = ProcessState.Success(
                                    outputFile = outputFile,
                                    message = appContext.getString(R.string.protect_done)
                                )
                            },
                            onFailure = { err ->
                                processState = ProcessState.Error(err.localizedMessage ?: appContext.getString(R.string.protect_failed))
                            }
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentPdf, contentColor = onPrimaryForAccent(AccentPdf)),
                enabled = selectedUri != null && currentPassword != null && passwordProblem == null &&
                    processState !is ProcessState.Processing
            ) {
                Icon(imageVector = Icons.Default.Lock, contentDescription = null, tint = LocalContentColor.current)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.tool_pdf_protect_short), color = LocalContentColor.current, fontWeight = FontWeight.Bold)
            }

            ProcessStateView(state = processState, accentColor = AccentPdf)

            if (processState is ProcessState.Success) {
                val success = processState as ProcessState.Success
                ResultCard(
                    outputFile = success.outputFile,
                    originalSize = null, // encryption barely changes the size
                    message = success.message,
                    saveMimeType = FileUtils.mimeForFile(success.outputFile),
                    saveName = remember(success.outputFile) { FileUtils.outputName(fileName, "document", "_protected", success.outputFile) },
                    onShare = {
                        FileUtils.shareFile(context, success.outputFile, FileUtils.mimeForFile(success.outputFile))
                    }
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PermissionRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.weight(1f)
        )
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
