package com.mikelau.croperino

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * Starts a crop session: source chooser → camera / gallery (permission handled) → crop screen → result.
 * Obtain one with [rememberCroperino].
 */
@Stable
public class CroperinoLauncher internal constructor(
    private val start: (ImageSource?) -> Unit,
    private val active: () -> Boolean,
) {
    /** Opens the camera or the gallery directly. */
    public fun launch(source: ImageSource): Unit = start(source)

    /** Shows a bottom sheet letting the user choose between camera and gallery. */
    public fun launchChooser(): Unit = start(null)

    /** `true` while a session is in progress; [launch] calls are ignored meanwhile. */
    public val isActive: Boolean get() = active()
}

/**
 * Remembers a [CroperinoLauncher]. The chooser, permission dialog and crop screen are shown by
 * this function itself, so call it unconditionally from the screen that launches it.
 *
 * ```
 * val croperino = rememberCroperino(CropOptions(aspectRatio = AspectRatio.Square)) { result ->
 *     if (result is CroperinoResult.Success) avatar = result.image.imageBitmap
 * }
 * Button(onClick = { croperino.launchChooser() }) { Text("Change photo") }
 * ```
 *
 * The session survives Android configuration changes.
 */
@Composable
public fun rememberCroperino(
    options: CropOptions = CropOptions(),
    colors: CroperinoColors = CroperinoDefaults.colors(),
    strings: CroperinoStrings = CroperinoStrings(),
    onResult: (CroperinoResult) -> Unit,
): CroperinoLauncher {
    val key = rememberSaveable { "croperino-" + Random.nextLong().toString(36) }
    val session = viewModel(key = key) { CroperinoSession() }
    val currentOnResult by rememberUpdatedState(onResult)
    val currentOptions by rememberUpdatedState(options)
    val permission = rememberCameraPermissionState()
    val picker = rememberPlatformImagePicker(options.maxDecodeSize, session.viewModelScope, session::onPicked)
    val scope = rememberCoroutineScope()

    LaunchedEffect(session.pendingResult) {
        session.pendingResult?.let {
            session.pendingResult = null
            currentOnResult(it)
        }
    }

    fun startSource(source: ImageSource) {
        if (source == ImageSource.Gallery) {
            session.stage = Stage.Picking
            picker.launch(ImageSource.Gallery)
            return
        }
        cameraConfigurationError()?.let { return session.finish(CroperinoResult.Failure(it)) }
        if (!permission.isCameraAvailable) return session.finish(CroperinoResult.Failure(CroperinoError.CameraUnavailable()))
        if (!session.options.handlePermissions) {
            session.stage = Stage.Picking
            picker.launch(ImageSource.Camera)
            return
        }
        session.stage = Stage.RequestingPermission
        scope.launch {
            try {
                val status = when (val current = permission.status) {
                    PermissionStatus.Granted, PermissionStatus.PermanentlyDenied -> current
                    else -> permission.request()
                }
                when (status) {
                    PermissionStatus.Granted -> {
                        session.stage = Stage.Picking
                        picker.launch(ImageSource.Camera)
                    }
                    PermissionStatus.PermanentlyDenied -> session.stage = Stage.PermissionSettings
                    else -> session.finish(CroperinoResult.Failure(CroperinoError.CameraPermissionDenied(permanently = false)))
                }
            } finally {
                // Composition left mid-request (e.g. rotation): don't stay stuck.
                if (session.stage == Stage.RequestingPermission) session.stage = Stage.Idle
            }
        }
    }

    when (val stage = session.stage) {
        Stage.Choosing -> CroperinoSourceChooser(
            onSourceSelected = { session.stage = Stage.Idle; startSource(it) },
            onDismissRequest = { session.finish(CroperinoResult.Cancelled) },
            strings = strings,
            showCamera = permission.isCameraAvailable && cameraConfigurationError() == null,
        )
        Stage.PermissionSettings -> PermissionSettingsDialog(
            strings = strings,
            onOpenSettings = {
                permission.openAppSettings()
                session.finish(CroperinoResult.Failure(CroperinoError.CameraPermissionDenied(permanently = true)))
            },
            onDismiss = { session.finish(CroperinoResult.Failure(CroperinoError.CameraPermissionDenied(permanently = true))) },
        )
        is Stage.Cropping -> Dialog(
            onDismissRequest = { if (!stage.processing) session.finish(CroperinoResult.Cancelled) },
            properties = DialogProperties(
                dismissOnBackPress = !stage.processing,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
            ),
        ) {
            CroperinoCropScreen(
                state = stage.state,
                onCancel = { session.finish(CroperinoResult.Cancelled) },
                onDone = { session.confirm(stage.state) },
                colors = colors,
                strings = strings,
                isProcessing = stage.processing,
                modifier = Modifier,
            )
        }
        else -> Unit
    }

    return remember(session) {
        CroperinoLauncher(
            start = { source ->
                if (session.stage == Stage.Idle) {
                    session.options = currentOptions
                    if (source == null) session.stage = Stage.Choosing else startSource(source)
                }
            },
            active = { session.stage != Stage.Idle },
        )
    }
}

internal sealed interface Stage {
    data object Idle : Stage
    data object Choosing : Stage
    data object RequestingPermission : Stage
    data object PermissionSettings : Stage
    data object Picking : Stage
    data class Cropping(val state: CropState, val processing: Boolean = false) : Stage
}

/** Holds the session across Android configuration changes. */
internal class CroperinoSession : ViewModel() {
    var stage: Stage by mutableStateOf(Stage.Idle)
    var pendingResult: CroperinoResult? by mutableStateOf(null)
    var options: CropOptions = CropOptions()

    fun finish(result: CroperinoResult) {
        stage = Stage.Idle
        pendingResult = result
    }

    fun onPicked(result: PickResult) {
        when (result) {
            is PickResult.Success -> stage = Stage.Cropping(CropState(result.image, options))
            PickResult.Cancelled -> finish(CroperinoResult.Cancelled)
            is PickResult.Failure -> finish(CroperinoResult.Failure(result.error))
        }
    }

    fun confirm(state: CropState) {
        val current = stage
        if (current !is Stage.Cropping || current.processing) return
        stage = current.copy(processing = true)
        val opts = state.options
        viewModelScope.launch {
            val result = try {
                val bitmap = state.crop()
                val format = opts.effectiveFormat
                val bytes = withContext(Dispatchers.Default) { encodeImage(bitmap, format, opts.jpegQuality) }
                CroperinoResult.Success(CroppedImage(bitmap, bytes, format))
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                CroperinoResult.Failure(CroperinoError.CropFailed(t))
            }
            finish(result)
        }
    }
}
