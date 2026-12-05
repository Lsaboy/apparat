package com.omniforge.apparat.feature.settings

import androidx.compose.ui.res.stringResource
import com.omniforge.apparat.R
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.omniforge.apparat.core.model.ALL_TOOLS
import com.omniforge.apparat.core.settings.*
import com.omniforge.apparat.core.theme.*
import com.omniforge.apparat.core.ui.ApparatBentoMark
import com.omniforge.apparat.core.ui.BraunSegmentedControl
import com.omniforge.apparat.core.util.CrashLog
import com.omniforge.apparat.core.util.FileUtils
import com.omniforge.apparat.core.util.OutputSaver
import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomizationScreen(
    appSettings: AppSettings,
    onSettingsChanged: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var currentTheme by remember { mutableStateOf(appSettings.themeStyle) }
    var currentAccentIndex by remember { mutableIntStateOf(appSettings.accentIndex) }
    var currentSaveMode by remember { mutableStateOf(appSettings.defaultSaveMode) }
    var currentLanguage by remember { mutableStateOf(AppLanguage.current(context)) }

    // Default save destination (see OutputSaver)
    var destinationLabel by remember { mutableStateOf(OutputSaver.destination(context).label) }
    var usingPickedFolder by remember { mutableStateOf(appSettings.saveTreeUri != null) }
    var pickedFolderUnavailable by remember { mutableStateOf(OutputSaver.isPickedFolderUnavailable(context)) }
    fun refreshDestination() {
        destinationLabel = OutputSaver.destination(context).label
        usingPickedFolder = appSettings.saveTreeUri != null
        pickedFolderUnavailable = OutputSaver.isPickedFolderUnavailable(context)
    }
    var showLanguageDialog by remember { mutableStateOf(false) }
    // Each language is named in itself, so it can be found from any other.
    fun languageName(tag: String) = AppLanguage.NATIVE_NAMES[tag] ?: context.getString(R.string.settings_language_system)
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameDraft by remember { mutableStateOf("") }
    val pickDefaultFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) {
            val ok = OutputSaver.setDefaultTree(context, tree)
            if (!ok) Toast.makeText(context, context.getString(R.string.settings_folder_unusable), Toast.LENGTH_LONG).show()
            refreshDestination()
        }
    }
    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(stringResource(R.string.settings_language)) },
            text = {
                LazyColumn {
                    items(AppLanguage.TAGS) { tag ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(selected = tag == currentLanguage, role = Role.RadioButton) {
                                    showLanguageDialog = false
                                    if (tag != currentLanguage) {
                                        currentLanguage = tag
                                        AppLanguage.set(context, tag)
                                        // Android 13+ recreates the screen itself.
                                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) (context as? Activity)?.recreate()
                                    }
                                }
                                .padding(vertical = 10.dp)
                        ) {
                            RadioButton(selected = tag == currentLanguage, onClick = null)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(languageName(tag), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showLanguageDialog = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
    if (showRenameDialog) {
        val preview = OutputSaver.sanitizeFolderName(renameDraft)
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text(stringResource(R.string.settings_folder_in_downloads)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = renameDraft,
                        onValueChange = { renameDraft = it.take(80) },
                        singleLine = true,
                        label = { Text(stringResource(R.string.settings_folder_name)) }
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(stringResource(R.string.settings_files_saved_to, preview), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    OutputSaver.useDownloads(context, renameDraft)
                    refreshDestination()
                    showRenameDialog = false
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
    var enabledShortcuts by remember { mutableStateOf(appSettings.enabledShortcuts) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = LabelFont,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = 680.dp)
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
            item { Spacer(modifier = Modifier.height(4.dp)) }

            // 1. APPEARANCE & THEME ENGINE CARD
            item {
                SettingsGroupCard(title = stringResource(R.string.settings_group_theme)) {
                    Text(
                        text = stringResource(R.string.settings_appearance),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = LabelFont,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    // Braun 3-way Mechanical Rocker Switch
                    BraunSegmentedControl(
                        options = listOf(ThemeStyle.SYSTEM, ThemeStyle.LIGHT, ThemeStyle.DARK),
                        selectedOption = currentTheme,
                        onOptionSelected = { selected ->
                            currentTheme = selected
                            appSettings.themeStyle = selected
                            onSettingsChanged()
                        },
                        labelForOption = { mode ->
                            when (mode) {
                                ThemeStyle.SYSTEM -> context.getString(R.string.settings_theme_system)
                                ThemeStyle.LIGHT -> context.getString(R.string.settings_theme_light)
                                ThemeStyle.DARK -> context.getString(R.string.settings_theme_dark)
                            }
                        }
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = when (currentTheme) {
                            ThemeStyle.SYSTEM -> stringResource(R.string.settings_theme_system_desc)
                            ThemeStyle.LIGHT -> stringResource(R.string.settings_theme_light_desc)
                            ThemeStyle.DARK -> stringResource(R.string.settings_theme_dark_desc)
                        },
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = stringResource(R.string.settings_language),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = LabelFont,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showLanguageDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(languageName(currentLanguage), modifier = Modifier.weight(1f))
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Accent Colors
                    Text(
                        text = stringResource(R.string.settings_accent),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = LabelFont,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(AppAccentSwatches) { index, swatch ->
                            val isSelected = currentAccentIndex == index
                            val swatchName = stringResource(swatch.name)
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(swatch.color)
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.outline,
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .semantics {
                                        contentDescription = swatchName
                                        selected = isSelected
                                        role = Role.RadioButton
                                    }
                                    .clickable {
                                        currentAccentIndex = index
                                        appSettings.accentIndex = index
                                        onSettingsChanged()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(onPrimaryForAccent(swatch.color))
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.settings_accent_desc, stringResource(AppAccentSwatches[currentAccentIndex].name)),
                        style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // App Launcher Icon (Bento Caliper Matrix)
                    Text(
                        text = stringResource(R.string.settings_launcher_icon),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = LabelFont,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    var currentIconVariant by remember { mutableStateOf(appSettings.appIconVariant) }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AppSettings.AppIconVariant.values().forEach { variant ->
                            val isSelected = currentIconVariant == variant
                            val isDarkVariant = (variant == AppSettings.AppIconVariant.CHARCOAL)
                            val chassisBg = if (isDarkVariant) Color(0xFF161618) else Color(0xFFF5F3EC)
                            val chassisBorder = if (isDarkVariant) Color(0xFF2E2E34) else Color(0xFFD6D1C4)

                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        currentIconVariant = variant
                                        appSettings.applyIconVariant(context, variant)
                                        Toast.makeText(context, context.getString(R.string.settings_icon_set, context.getString(variant.displayName)), Toast.LENGTH_SHORT).show()
                                    },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(chassisBg)
                                            .border(1.dp, chassisBorder, RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        ApparatBentoMark(
                                            size = 34.dp,
                                            isDark = isDarkVariant,
                                            accentColor = BraunOrange
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = stringResource(variant.displayName),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = LabelFont,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.settings_icon_desc),
                        style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                }
            }

            // 2. OUTPUT DESTINATION & FILE BEHAVIOR
            item {
                SettingsGroupCard(title = stringResource(R.string.settings_group_output)) {
                    Text(
                        text = stringResource(R.string.settings_save_files_to),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = LabelFont,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = destinationLabel,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = LabelFont,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    )
                    if (pickedFolderUnavailable) {
                        Text(
                            text = stringResource(R.string.settings_folder_gone, appSettings.saveFolderName),
                            style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.error)
                        )
                    }
                    Text(
                        text = if (usingPickedFolder) {
                            stringResource(R.string.settings_folder_picked, OutputSaver.DEFAULT_FOLDER)
                        } else {
                            stringResource(R.string.settings_folder_default)
                        },
                        style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    // Dark text with an accent outline: accent-coloured text is too faint on Ivory.
                    val storageButtonColors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
                    val storageButtonBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!usingPickedFolder) {
                            OutlinedButton(onClick = { renameDraft = appSettings.saveFolderName; showRenameDialog = true }, shape = RoundedCornerShape(6.dp), colors = storageButtonColors, border = storageButtonBorder) {
                                Text(stringResource(R.string.settings_rename_folder), fontSize = 12.sp)
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    OutputSaver.useDownloads(context, appSettings.saveFolderName)
                                    refreshDestination()
                                },
                                shape = RoundedCornerShape(6.dp),
                                colors = storageButtonColors,
                                border = storageButtonBorder
                            ) { Text(stringResource(R.string.settings_use_downloads), fontSize = 12.sp) }
                        }
                        OutlinedButton(onClick = { runCatching { pickDefaultFolder.launch(null) } }, shape = RoundedCornerShape(6.dp), colors = storageButtonColors, border = storageButtonBorder) {
                            Text(stringResource(R.string.settings_choose_folder), fontSize = 12.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = stringResource(R.string.settings_original_mode),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = LabelFont,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    SaveMode.entries.forEach { mode ->
                        val isSelected = currentSaveMode == mode
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    currentSaveMode = mode
                                    appSettings.defaultSaveMode = mode
                                    onSettingsChanged()
                                },
                            shape = RoundedCornerShape(6.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = {
                                        currentSaveMode = mode
                                        appSettings.defaultSaveMode = mode
                                        onSettingsChanged()
                                    },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = stringResource(mode.label),
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    )
                                    Text(
                                        text = stringResource(mode.description),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. DIETER RAMS DESIGN PHILOSOPHY
            item {
                SettingsGroupCard(title = stringResource(R.string.settings_group_philosophy)) {
                    Text(
                        text = "“WENIGER, ABER BESSER”",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.settings_philosophy),
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 18.sp
                        )
                    )
                }
            }

            // 4. QUICK ACTIONS & LAUNCHER SHORTCUTS
            item {
                SettingsGroupCard(title = stringResource(R.string.settings_group_shortcuts)) {
                    Text(
                        text = stringResource(R.string.settings_shortcuts_desc),
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                    val chosenCount = ALL_TOOLS.count { it.id in enabledShortcuts }
                    Text(
                        text = stringResource(R.string.settings_chosen_count, chosenCount),
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    ALL_TOOLS.forEach { tool ->
                        val isChecked = enabledShortcuts.contains(tool.id)
                        // Android shows at most 4 launcher shortcuts; don't let a 5th be ticked.
                        val canToggle = isChecked || chosenCount < 4
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = canToggle) {
                                    val updated = if (isChecked) {
                                        enabledShortcuts - tool.id
                                    } else {
                                        enabledShortcuts + tool.id
                                    }
                                    enabledShortcuts = updated
                                    appSettings.enabledShortcuts = updated
                                    appSettings.updateLauncherShortcuts(context)
                                    onSettingsChanged()
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isChecked,
                                enabled = canToggle,
                                onCheckedChange = { checked ->
                                    val updated = if (checked) {
                                        enabledShortcuts + tool.id
                                    } else {
                                        enabledShortcuts - tool.id
                                    }
                                    enabledShortcuts = updated
                                    appSettings.enabledShortcuts = updated
                                    appSettings.updateLauncherShortcuts(context)
                                    onSettingsChanged()
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(tool.title),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                )
                                Text(
                                    text = stringResource(tool.category.displayName),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = tool.category.color,
                                        fontSize = 11.sp
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // 5. CRASH LOG (the app has no internet, so crashes are kept on the phone)
            item {
                var crashLog by remember { mutableStateOf(CrashLog.read(context)) }
                val crashCount = CrashLog.countEntries(crashLog)
                SettingsGroupCard(title = stringResource(R.string.settings_group_crash)) {
                    Text(
                        text = if (crashCount == 0) {
                            stringResource(R.string.settings_no_crashes)
                        } else {
                            val last = CrashLog.lastEntryTime(crashLog)?.let(CrashLog::friendlyTime).orEmpty()
                            if (crashCount == 1) stringResource(R.string.settings_crash_one, last)
                            else stringResource(R.string.settings_crash_many, crashCount, last)
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.settings_crash_desc),
                        style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val logButtonColors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
                    val logButtonBorder = BorderStroke(
                        1.dp,
                        if (crashCount > 0) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { CrashLog.share(context) },
                            enabled = crashCount > 0,
                            shape = RoundedCornerShape(6.dp),
                            colors = logButtonColors,
                            border = logButtonBorder
                        ) { Text(stringResource(R.string.settings_share_crash), fontSize = 12.sp) }
                        OutlinedButton(
                            onClick = {
                                CrashLog.clear(context)
                                crashLog = ""
                            },
                            enabled = crashCount > 0,
                            shape = RoundedCornerShape(6.dp),
                            colors = logButtonColors,
                            border = logButtonBorder
                        ) { Text(stringResource(R.string.clear), fontSize = 12.sp) }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
            }
        }
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = LabelFont,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}
