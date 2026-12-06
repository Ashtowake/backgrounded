package dev.backgrounded.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.backgrounded.BuildConfig
import dev.backgrounded.R
import dev.backgrounded.core.security.DeviceCredentialGate
import dev.backgrounded.core.security.SystemAuthentication
import dev.backgrounded.core.wallpaper.LiveWallpaperController
import dev.backgrounded.data.backup.ImageRecoveryResult
import dev.backgrounded.domain.model.DoubleTapMode
import dev.backgrounded.domain.model.GestureAction
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    val viewModel: SettingsViewModel = hiltViewModel()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val missingImages by viewModel.missingImages.collectAsStateWithLifecycle()
    val recoveringImages by viewModel.recoveringImages.collectAsStateWithLifecycle()
    val managedFolders by viewModel.managedFolders.collectAsStateWithLifecycle()
    val unresolvedFiles by viewModel.unresolvedFiles.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var pendingEncryption by remember { mutableStateOf<Boolean?>(null) }
    var pendingPinSetup by remember { mutableStateOf(false) }
    var pendingSystemSetup by remember { mutableStateOf(false) }
    var pendingPinRemoval by remember { mutableStateOf(false) }
    var pendingHideSources by remember { mutableStateOf(false) }
    var pinValue by remember { mutableStateOf("") }
    var pinConfirm by remember { mutableStateOf("") }
    var pinRecovery by remember { mutableStateOf(false) }
    var pinError by remember { mutableStateOf(false) }
    var fullAccessGranted by remember { mutableStateOf(Environment.isExternalStorageManager()) }
    LifecycleResumeEffect(Unit) {
        fullAccessGranted = Environment.isExternalStorageManager()
        onPauseOrDispose { }
    }
    val authenticateSystem: (String, (Boolean) -> Unit) -> Unit = { title, onResult ->
        if (viewModel.prepareSystemKey()) {
            SystemAuthentication.authenticate(context, title, onResult)
        } else {
            scope.launch { snackbarHostState.showSnackbar("Could not prepare system authentication") }
            onResult(false)
        }
    }
    val pinCredentialLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            scope.launch {
                if (result.resultCode == android.app.Activity.RESULT_OK) {
                    val enabled = pendingEncryption
                    val authenticated =
                        if (viewModel.pinConfigured()) {
                            viewModel.recoverPin()
                        } else {
                            viewModel.setupPin(pinValue, true)
                        }
                    if (authenticated && enabled == null) {
                        pendingPinSetup = false
                        pinValue = ""
                        pinConfirm = ""
                        if (pendingSystemSetup) {
                            pendingSystemSetup = false
                            authenticateSystem("Enable system authentication") { success ->
                                if (success && !viewModel.unlockWithSystem()) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            "Could not enable system authentication",
                                        )
                                    }
                                }
                            }
                        }
                    } else if (enabled != null && authenticated) {
                        viewModel.setEncryptHidden(enabled) { success ->
                            if (success) {
                                pendingEncryption = null
                                pinValue = ""
                                pinConfirm = ""
                            } else {
                                pinError = true
                            }
                        }
                    } else {
                        pinError = true
                    }
                }
            }
        }

    val exportLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("application/json"),
        ) { uri ->
            uri?.let {
                viewModel.exportTo(it) { success ->
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            context.getString(if (success) R.string.export_finished else R.string.import_failed),
                        )
                    }
                }
            }
        }

    val diagnosticsExportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            uri?.let {
                viewModel.exportDiagnostics(it) { success ->
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            if (success) "Diagnostics exported" else "Export failed",
                        )
                    }
                }
            }
        }

    val importLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
        ) { uri ->
            uri?.let {
                viewModel.importFrom(it) { success ->
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            if (success && viewModel.missingImages.value > 0) {
                                "Configuration imported; ${viewModel.missingImages.value} images missing. " +
                                    "Choose an original folder to restore them."
                            } else {
                                context.getString(if (success) R.string.import_finished else R.string.import_failed)
                            },
                        )
                    }
                }
            }
        }

    val reportRecovery: (ImageRecoveryResult) -> Unit = { result ->
        scope.launch {
            snackbarHostState.showSnackbar("${result.restored} images restored; ${result.missing} still missing")
        }
    }
    val restoreFolderLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                viewModel.restoreImages(uri, reportRecovery)
            }
        }

    val grantFolderLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null && !viewModel.grantFolder(uri)) {
                scope.launch { snackbarHostState.showSnackbar("Folder write access was not granted") }
            }
        }
    val fullAccessLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            fullAccessGranted = Environment.isExternalStorageManager()
        }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        val launchWallpaperPicker = {
            if (!LiveWallpaperController.launchApply(context)) {
                scope.launch {
                    snackbarHostState.showSnackbar(context.getString(R.string.wallpaper_picker_unavailable))
                }
            }
        }
        val enableSystemAuthentication = {
            if (viewModel.pinConfigured() && !viewModel.pinUnlocked()) {
                pendingSystemSetup = true
            } else {
                authenticateSystem("Enable system authentication") { authenticated ->
                    if (authenticated && !viewModel.unlockWithSystem()) {
                        scope.launch { snackbarHostState.showSnackbar("Could not enable system authentication") }
                    }
                }
            }
        }
        val changeEncryption: (Boolean) -> Unit = { enabled ->
            if (SystemAuthentication.available(context) &&
                (viewModel.systemConfigured() || !viewModel.pinConfigured())
            ) {
                authenticateSystem("Hidden images") { authenticated ->
                    if (authenticated && viewModel.unlockWithSystem()) {
                        viewModel.setEncryptHidden(enabled) { success ->
                            if (!success) {
                                scope.launch { snackbarHostState.showSnackbar("Encryption change failed") }
                            }
                        }
                    } else if (authenticated) {
                        pendingEncryption = enabled
                    }
                }
            } else {
                pendingEncryption = enabled
            }
        }
        val retryRestoration = {
            viewModel.retryRestoration { remaining ->
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (remaining.isEmpty()) {
                            "Restoration checked"
                        } else {
                            "Could not restore: ${remaining.joinToString()}"
                        },
                    )
                }
            }
        }
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            SettingsGroup("Wallpaper") {
                ActionRow(title = stringResource(R.string.set_live_wallpaper), onClick = launchWallpaperPicker)
                SwitchRow(
                    title = "Pause rotation",
                    checked = settings.rotationPaused,
                    onCheckedChange = { viewModel.togglePause() },
                )
                SwitchRow(
                    title = stringResource(R.string.lock_dim_default),
                    checked = settings.lockDimDefault,
                    onCheckedChange = viewModel::setLockDimDefault,
                )
                ChoiceRow(
                    title = "Animation frame rate",
                    options = listOf(30 to "30 FPS", 60 to "60 FPS"),
                    selected = settings.animationFps,
                    onSelect = viewModel::setAnimationFps,
                )
                ActionRow(title = stringResource(R.string.history), onClick = onOpenHistory)
            }

            SettingsGroup(stringResource(R.string.double_tap)) {
                SwitchRow(
                    title = stringResource(R.string.double_tap_enabled),
                    checked = settings.doubleTapEnabled,
                    onCheckedChange = viewModel::setDoubleTapEnabled,
                )
                ChoiceRow(
                    title = stringResource(R.string.double_tap_mode),
                    options =
                        listOf(
                            DoubleTapMode.BACKGROUND to stringResource(R.string.mode_background),
                            DoubleTapMode.ANYWHERE to stringResource(R.string.mode_anywhere),
                        ),
                    selected = settings.doubleTapMode,
                    onSelect = viewModel::setDoubleTapMode,
                    enabled = settings.doubleTapEnabled,
                )
                ChoiceRow(
                    title = stringResource(R.string.double_tap_action),
                    options = GestureAction.entries.map { it to stringResource(actionLabel(it)) },
                    selected = settings.doubleTapAction,
                    onSelect = viewModel::setDoubleTapAction,
                    enabled = settings.doubleTapEnabled,
                )
            }

            SettingsGroup("Hidden albums") {
                SwitchRow(
                    title = "Authenticate on switch",
                    summary = "Required when switching to a hidden album",
                    checked = settings.authenticateHiddenSwitch,
                    onCheckedChange = viewModel::setAuthenticateHiddenSwitch,
                )
                SwitchRow(
                    title = "Encrypt hidden images",
                    checked = settings.encryptHidden,
                    onCheckedChange = changeEncryption,
                )
                SwitchRow(
                    title = "Move originals",
                    summary = "Verified originals of hidden albums move into private storage",
                    checked = settings.hideSourcesSystemwide,
                    onCheckedChange = { if (it) pendingHideSources = true else viewModel.setHideSources(false) },
                )
                if (!viewModel.pinConfigured()) {
                    ActionRow(
                        title = "Add PIN",
                        summary = "Optional alternative to system authentication",
                        onClick = { pendingPinSetup = true },
                    )
                }
                if (viewModel.pinConfigured() && viewModel.systemConfigured()) {
                    ActionRow(title = "Remove PIN", onClick = { pendingPinRemoval = true })
                }
                if (SystemAuthentication.available(context) && !viewModel.systemConfigured()) {
                    ActionRow(title = "Use fingerprint or device credential", onClick = enableSystemAuthentication)
                }
            }

            SettingsGroup("Folders and storage") {
                ActionRow(
                    title = "All files access",
                    summary = "Covers local shared files",
                    value = if (fullAccessGranted) "Granted" else "Not granted",
                    onClick = {
                        val intent =
                            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                                .setData(Uri.parse("package:${context.packageName}"))
                        fullAccessLauncher.launch(intent)
                    },
                )
                ActionRow(
                    title = "Grant folder",
                    summary = "Also supports selected document providers",
                    onClick = { grantFolderLauncher.launch(null) },
                )
                managedFolders.forEach { folder ->
                    val uri = Uri.parse(folder)
                    SettingsRow(
                        title = uri.lastPathSegment ?: folder,
                        summary = if (viewModel.hasFolderWrite(uri)) "Folder granted" else "Grant expired",
                    ) {
                        TextButton(onClick = { viewModel.revokeFolder(uri) }) { Text("Revoke") }
                    }
                }
                ChoiceRow(
                    title = "Linked folder scan interval",
                    options = listOf(0 to "Every rotation", 60 to "1 minute", 300 to "5 minutes", 900 to "15 minutes"),
                    selected = settings.folderScanSeconds,
                    onSelect = viewModel::setFolderScanSeconds,
                    note = "Shorter intervals increase battery consumption.",
                )
                unresolvedFiles.forEach { file ->
                    SettingsRow(
                        title = file.originalName,
                        summary = "Source needs attention",
                        titleColor = MaterialTheme.colorScheme.error,
                    )
                }
                if (unresolvedFiles.isNotEmpty()) {
                    ActionRow(title = "Retry restoration for visible albums", onClick = retryRestoration)
                }
            }

            SettingsGroup("Backup") {
                ActionRow(
                    title = stringResource(R.string.export_config),
                    summary = "Editing settings and file references, not image files. Keep the originals separately.",
                    onClick = { exportLauncher.launch("backgrounded-backup.json") },
                )
                ActionRow(
                    title = stringResource(R.string.import_config),
                    onClick = { importLauncher.launch(arrayOf("application/json")) },
                )
                if (missingImages > 0) {
                    SettingsRow(
                        title = "$missingImages images missing",
                        summary =
                            "Restore originals by matching their content hashes." +
                                if (settings.encryptHidden) " Unhide encrypted albums first." else "",
                        titleColor = MaterialTheme.colorScheme.error,
                    )
                    ActionRow(
                        title = "Restore images from folder",
                        summary = if (recoveringImages) "Matching original images..." else null,
                        enabled = !recoveringImages,
                        onClick = { restoreFolderLauncher.launch(null) },
                    )
                    if (fullAccessGranted || managedFolders.isNotEmpty()) {
                        ActionRow(
                            title = "Scan granted locations",
                            enabled = !recoveringImages,
                            onClick = { viewModel.restoreImages(onResult = reportRecovery) },
                        )
                    }
                }
            }

            SettingsGroup("Advanced") {
                SwitchRow(
                    title = stringResource(R.string.external_control),
                    summary = stringResource(R.string.external_control_summary),
                    checked = settings.externalControlEnabled,
                    onCheckedChange = viewModel::setExternalControl,
                )
                if (BuildConfig.DEBUG) {
                    SwitchRow(
                        title = "Record local debug events",
                        checked = settings.debugDiagnostics,
                        onCheckedChange = viewModel::setDebugDiagnostics,
                    )
                    ActionRow(
                        title = "Export diagnostics",
                        onClick = { diagnosticsExportLauncher.launch("backgrounded-debug.log") },
                    )
                }
            }

            val version =
                remember {
                    runCatching {
                        context.packageManager.getPackageInfo(context.packageName, 0).versionName
                    }.getOrNull().orEmpty()
                }
            SettingsGroup(stringResource(R.string.about)) {
                SettingsRow(title = stringResource(R.string.version), summary = version)
                SettingsRow(
                    title = stringResource(R.string.license),
                    summary = stringResource(R.string.license_value),
                )
                SettingsRow(title = "Permissions", summary = stringResource(R.string.permissions_none))
            }
        }
    }
    if (pendingEncryption != null || pendingPinSetup || pendingSystemSetup) {
        val enabled = pendingEncryption == true
        AlertDialog(
            onDismissRequest = {
                pendingEncryption = null
                pendingPinSetup = false
                pendingSystemSetup = false
            },
            title = {
                Text(
                    if (pendingPinSetup) {
                        "Set hidden-album PIN"
                    } else if (pendingSystemSetup) {
                        "Unlock hidden images"
                    } else if (enabled) {
                        "Encrypt hidden images"
                    } else {
                        "Decrypt hidden images"
                    },
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (pendingPinSetup) {
                            "Set a PIN of at least six digits."
                        } else if (pendingSystemSetup) {
                            "Enter the existing PIN once to enable system authentication."
                        } else {
                            "Enter your hidden-album PIN to change encryption."
                        },
                    )
                    OutlinedTextField(
                        value = pinValue,
                        onValueChange = {
                            pinValue = it.filter(Char::isDigit).take(32)
                            pinError = false
                        },
                        label = { Text("PIN (at least 6 digits)") },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions =
                            androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword,
                            ),
                    )
                    if (!viewModel.pinConfigured()) {
                        OutlinedTextField(
                            value = pinConfirm,
                            onValueChange = { pinConfirm = it.filter(Char::isDigit).take(32) },
                            label = { Text("Confirm PIN") },
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = pinRecovery, onCheckedChange = { pinRecovery = it })
                            Text("Allow device-credential recovery")
                        }
                    }
                    if (pinError) Text("PIN incorrect or encryption failed", color = MaterialTheme.colorScheme.error)
                    if (viewModel.pinConfigured() && viewModel.pinRecoveryEnabled()) {
                        TextButton(onClick = {
                            DeviceCredentialGate.confirmIntent(context, "Recover hidden albums")
                                ?.let(pinCredentialLauncher::launch)
                        }) { Text("Use device credential") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val authenticated =
                            if (viewModel.pinConfigured()) {
                                viewModel.unlockPin(pinValue)
                            } else if (pinValue == pinConfirm) {
                                if (pinRecovery) {
                                    val intent = DeviceCredentialGate.confirmIntent(context, "Enable PIN recovery")
                                    if (intent != null) pinCredentialLauncher.launch(intent) else pinError = true
                                    false
                                } else {
                                    viewModel.setupPin(pinValue, false)
                                }
                            } else {
                                false
                            }
                        if (authenticated) {
                            if (pendingPinSetup) {
                                pendingPinSetup = false
                                pinValue = ""
                                pinConfirm = ""
                            } else if (pendingSystemSetup) {
                                pendingSystemSetup = false
                                pinValue = ""
                                authenticateSystem("Enable system authentication") { success ->
                                    if (success && !viewModel.unlockWithSystem()) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                "Could not enable system authentication",
                                            )
                                        }
                                    }
                                }
                            } else {
                                viewModel.setEncryptHidden(enabled) { success ->
                                    if (success) {
                                        pendingEncryption = null
                                        pinValue = ""
                                        pinConfirm = ""
                                    } else {
                                        pinError = true
                                    }
                                }
                            }
                        } else if (!pinRecovery || viewModel.pinConfigured()) {
                            pinError = true
                        }
                    }
                }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingEncryption = null
                    pendingPinSetup = false
                    pendingSystemSetup = false
                }) {
                    Text("Cancel")
                }
            },
        )
    }
    if (pendingPinRemoval) {
        AlertDialog(
            onDismissRequest = { pendingPinRemoval = false },
            title = { Text("Remove optional PIN") },
            text = { Text("Hidden images will open with fingerprint or device credential.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingPinRemoval = false
                    authenticateSystem("Remove optional PIN") { authenticated ->
                        if (authenticated && (!viewModel.unlockWithSystem() || !viewModel.removePin())) {
                            scope.launch { snackbarHostState.showSnackbar("Could not remove PIN") }
                        }
                    }
                }) { Text("Remove PIN") }
            },
            dismissButton = { TextButton(onClick = { pendingPinRemoval = false }) { Text("Cancel") } },
        )
    }
    if (pendingHideSources) {
        AlertDialog(
            onDismissRequest = { pendingHideSources = false },
            title = { Text("Move source photos") },
            text = {
                Text(
                    "New photos in hidden linked folders are copied, verified, then removed from the " +
                        "selected folder. When hiding an existing album, choose its source folder or full access. " +
                        "For an already hidden album, reveal it and choose Move original photos. " +
                        "Only exact matches in selected folders or local shared storage are moved. " +
                        "Other apps and cloud services may retain copies.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setHideSources(true)
                    pendingHideSources = false
                }) { Text("Enable") }
            },
            dismissButton = { TextButton(onClick = { pendingHideSources = false }) { Text("Cancel") } },
        )
    }
}

private fun actionLabel(action: GestureAction): Int =
    when (action) {
        GestureAction.NEXT -> R.string.action_next
        GestureAction.PREVIOUS -> R.string.action_previous
        GestureAction.NEXT_ALBUM -> R.string.action_next_album
        GestureAction.TOGGLE_PAUSE -> R.string.action_toggle_pause
        GestureAction.OPEN_APP -> R.string.action_open_app
    }
