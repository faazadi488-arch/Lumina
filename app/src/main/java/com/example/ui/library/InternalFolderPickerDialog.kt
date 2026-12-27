package com.example.ui.library

import android.Manifest
import android.os.Build
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.engine.DeviceLibraryScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private data class FolderEntry(
    val name: String,
    val path: String,
    val isReadable: Boolean,
)

/**
 * Lightweight internal folder browser designed specifically for huge libraries.
 *
 * Unlike Android's system SAF picker (which queries and renders metadata for every file in a
 * directory and can freeze the device on folders with thousands of EPUBs/images), this picker
 * reads ONLY directory entries on Dispatchers.IO via File.listFiles(File::isDirectory) and stores
 * just the selected folder path string.
 */
@Composable
fun InternalFolderPickerDialog(
    onDismiss: () -> Unit,
    onFolderSelected: (String) -> Unit,
    onUseSystemPickerFallback: (() -> Unit)? = null,
    initialPath: String? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val storageRoot = remember {
        runCatching { Environment.getExternalStorageDirectory().absolutePath }
            .getOrDefault("/storage/emulated/0")
    }

    var hasAccess by remember { mutableStateOf(DeviceLibraryScanner.hasStoragePermission(context)) }
    var currentPath by remember {
        val candidate = initialPath?.takeIf { it.startsWith("/") && File(it).isDirectory }
        mutableStateOf(candidate ?: storageRoot)
    }
    var pathInput by remember { mutableStateOf(currentPath) }
    var showHidden by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var folders by remember { mutableStateOf<List<FolderEntry>>(emptyList()) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableStateOf(0) }

    val legacyPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAccess = granted || DeviceLibraryScanner.hasStoragePermission(context)
        refreshTick++
    }

    // Re-check permission automatically when returning from Android Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val now = DeviceLibraryScanner.hasStoragePermission(context)
                if (now != hasAccess) {
                    hasAccess = now
                    refreshTick++
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Load ONLY subdirectories (never enumerates files!) on IO thread so giant folders never freeze
    LaunchedEffect(currentPath, showHidden, hasAccess, refreshTick) {
        pathInput = currentPath
        errorText = null
        isLoading = true
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(currentPath)
                if (!dir.exists() || !dir.isDirectory) {
                    return@runCatching Result.failure<List<FolderEntry>>(IllegalStateException("Folder does not exist"))
                }
                val subDirs = dir.listFiles { file ->
                    file.isDirectory && (showHidden || !file.name.startsWith('.'))
                }
                if (subDirs == null) {
                    return@runCatching Result.failure<List<FolderEntry>>(IllegalStateException("Access restricted for this folder"))
                }
                val entries = subDirs
                    .map { d -> FolderEntry(name = d.name, path = d.absolutePath, isReadable = d.canRead()) }
                    .sortedBy { it.name.lowercase() }
                Result.success(entries)
            }.getOrElse { Result.failure(it) }
        }
        isLoading = false
        result.onSuccess {
            folders = it
        }.onFailure { err ->
            folders = emptyList()
            errorText = err.message ?: "Unable to read folder"
        }
    }

    val quickShortcuts = remember(storageRoot) {
        listOf(
            "Storage" to storageRoot,
            "Downloads" to "$storageRoot/Download",
            "Documents" to "$storageRoot/Documents",
            "Books" to "$storageRoot/Books",
            "Kindle" to "$storageRoot/Kindle",
            "Lumina" to "$storageRoot/Lumina",
        ).filter { (_, p) -> p == storageRoot || File(p).isDirectory }
    }

    val breadcrumbs = remember(currentPath, storageRoot) {
        val clean = currentPath.trimEnd('/').ifBlank { "/" }
        if (clean.startsWith(storageRoot)) {
            val rel = clean.removePrefix(storageRoot).trim('/')
            val list = mutableListOf("Storage" to storageRoot)
            if (rel.isNotBlank()) {
                var acc = storageRoot
                rel.split('/').filter { it.isNotBlank() }.forEach { seg ->
                    acc = "$acc/$seg"
                    list.add(seg to acc)
                }
            }
            list
        } else {
            val list = mutableListOf("/" to "/")
            var acc = ""
            clean.split('/').filter { it.isNotBlank() }.forEach { seg ->
                acc = "$acc/$seg"
                list.add(seg to acc)
            }
            list
        }
    }

    val canGoUp = remember(currentPath, storageRoot) {
        val parent = File(currentPath).parentFile?.absolutePath
        parent != null && currentPath != "/" && (currentPath != storageRoot)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .heightIn(min = 420.dp, max = 680.dp)
                .testTag("internal_folder_picker_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Editorial Dialog Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 6.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "CHOOSE FOLDER",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "Folder Path Browser",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { refreshTick++ },
                        modifier = Modifier.testTag("folder_picker_refresh_button")
                    ) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = "Refresh folders",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("folder_picker_close_button")
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Close folder picker",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Notice explaining zero-freeze path-only browsing
                Text(
                    "Loads folder names only—never enumerates files while browsing—so folders with thousands of books stay instant.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )

                // Permission prompt if All-Files Access isn't granted yet
                if (!hasAccess) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    "Storage access required to browse folders",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                "Allow access once so Lumina can list folder paths directly without opening Android's slow file manager.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                                            legacyPermLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
                                        } else {
                                            runCatching {
                                                context.startActivity(DeviceLibraryScanner.buildAllFilesAccessIntent(context))
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(4.dp),
                                    modifier = Modifier.testTag("folder_picker_grant_access_button")
                                ) {
                                    Text("Grant Access", maxLines = 1)
                                }
                                if (onUseSystemPickerFallback != null) {
                                    OutlinedButton(
                                        onClick = {
                                            onDismiss()
                                            onUseSystemPickerFallback()
                                        },
                                        shape = RoundedCornerShape(4.dp),
                                        modifier = Modifier.testTag("folder_picker_system_fallback_button")
                                    ) {
                                        Text("System Picker", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                // Direct Path Input Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = pathInput,
                        onValueChange = { pathInput = it },
                        singleLine = true,
                        label = { Text("Folder path") },
                        textStyle = MaterialTheme.typography.bodySmall,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                val target = File(pathInput.trim())
                                if (target.exists() && target.isDirectory) {
                                    currentPath = target.absolutePath
                                } else {
                                    errorText = "Path not found: ${pathInput.trim()}"
                                }
                            }
                        ),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("folder_picker_path_input")
                    )
                    OutlinedButton(
                        onClick = {
                            val target = File(pathInput.trim())
                            if (target.exists() && target.isDirectory) {
                                currentPath = target.absolutePath
                            } else {
                                errorText = "Path not found: ${pathInput.trim()}"
                            }
                        },
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .padding(top = 4.dp)
                            .testTag("folder_picker_go_button")
                    ) {
                        Text("Go")
                    }
                }

                // Quick Directory Shortcuts
                if (quickShortcuts.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        quickShortcuts.forEach { (label, path) ->
                            val isActive = currentPath.trimEnd('/') == path.trimEnd('/')
                            Column(
                                modifier = Modifier
                                    .clickable { currentPath = path }
                                    .padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    label.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1
                                )
                                Spacer(Modifier.height(3.dp))
                                Box(
                                    modifier = Modifier
                                        .width(24.dp)
                                        .height(2.dp)
                                        .background(if (isActive) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent)
                                )
                            }
                        }
                    }
                }

                // Breadcrumb bar + Up button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(start = 6.dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            val parent = File(currentPath).parentFile
                            if (parent != null && parent.isDirectory) {
                                currentPath = parent.absolutePath
                            }
                        },
                        enabled = canGoUp,
                        modifier = Modifier.testTag("folder_picker_up_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Parent folder",
                            tint = if (canGoUp) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        breadcrumbs.forEachIndexed { idx, (label, path) ->
                            val isLast = idx == breadcrumbs.lastIndex
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isLast) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                modifier = Modifier
                                    .clickable { currentPath = path }
                                    .padding(horizontal = 4.dp, vertical = 10.dp)
                            )
                            if (!isLast) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                if (isLoading) {
                    LinearProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                    )
                }

                // Subfolders List (ONLY directories)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = true)
                        .heightIn(min = 180.dp, max = 340.dp)
                ) {
                    if (errorText != null) {
                        item {
                            Text(
                                errorText.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(18.dp)
                            )
                        }
                    } else if (!isLoading && folders.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 36.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(30.dp)
                                )
                                Text(
                                    "No subfolders here",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    "Tap \"Select This Folder\" below to scan books directly in this folder path.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(folders, key = { it.path }) { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .clickable { currentPath = entry.path }
                                    .padding(horizontal = 18.dp, vertical = 10.dp)
                                    .testTag("folder_row_${entry.name}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = if (entry.isReadable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    entry.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Open ${entry.name}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                modifier = Modifier.padding(start = 50.dp, end = 18.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Footer: Show Hidden toggle + Select This Folder action
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${folders.size} subfolder${if (folders.size == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                DeviceLibraryScanner.formatFolderDisplayName(currentPath),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "Hidden",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Switch(
                                checked = showHidden,
                                onCheckedChange = { showHidden = it },
                                modifier = Modifier.testTag("folder_picker_hidden_switch")
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("folder_picker_cancel_button")
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = { onFolderSelected(currentPath) },
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("folder_picker_select_button")
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Select This Folder", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
