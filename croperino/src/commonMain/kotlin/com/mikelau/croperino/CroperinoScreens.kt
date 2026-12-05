package com.mikelau.croperino

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * Full-screen crop UI: top bar with cancel / confirm, the [ImageCropper], aspect ratio
 * presets and rotate / flip / reset tools. [rememberCroperino] shows this for you.
 *
 * @param isProcessing shows a progress indicator instead of the confirm button.
 */
@Composable
public fun CroperinoCropScreen(
    state: CropState,
    onCancel: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    colors: CroperinoColors = CroperinoDefaults.colors(),
    strings: CroperinoStrings = CroperinoStrings(),
    isProcessing: Boolean = false,
) {
    val options = state.options
    Column(
        modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        // Top bar
        Row(
            Modifier.fillMaxWidth().background(colors.toolbar).padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolButton(CroperinoIcons.Close, strings.cancel, colors, enabled = !isProcessing, onClick = onCancel)
            Text(
                strings.title,
                modifier = Modifier.weight(1f),
                color = colors.onToolbar,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
            )
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (isProcessing) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = colors.accent, strokeWidth = 2.5.dp)
                } else {
                    IconButton(
                        onClick = onDone,
                        colors = IconButtonDefaults.iconButtonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                        modifier = Modifier.size(40.dp),
                    ) { Icon(CroperinoIcons.Check, contentDescription = strings.done) }
                }
            }
        }

        ImageCropper(
            state = state,
            colors = colors,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )

        // Bottom tools
        Column(Modifier.fillMaxWidth().background(colors.toolbar).padding(vertical = 8.dp)) {
            val presets = if (options.isAspectRatioLocked) emptyList() else options.aspectRatioPresets
            if (presets.size > 1) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    presets.forEach { ratio ->
                        RatioChip(ratio.label, selected = ratio == state.aspectRatio, colors = colors, enabled = !isProcessing) {
                            state.updateAspectRatio(ratio)
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (options.allowRotation) {
                    ToolButton(CroperinoIcons.RotateLeft, strings.rotateLeft, colors, !isProcessing) { state.rotateCounterClockwise() }
                    ToolButton(CroperinoIcons.RotateRight, strings.rotateRight, colors, !isProcessing) { state.rotateClockwise() }
                }
                if (options.allowFlip) {
                    ToolButton(CroperinoIcons.Flip, strings.flip, colors, !isProcessing) { state.flipHorizontally() }
                }
                ToolButton(CroperinoIcons.Reset, strings.reset, colors, !isProcessing && state.isModified) { state.reset() }
            }
        }
    }
}

@Composable
private fun ToolButton(icon: ImageVector, label: String, colors: CroperinoColors, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = colors.onToolbar,
            disabledContentColor = colors.onToolbar.copy(alpha = 0.35f),
        ),
    ) { Icon(icon, contentDescription = label) }
}

@Composable
private fun RatioChip(label: String, selected: Boolean, colors: CroperinoColors, enabled: Boolean, onClick: () -> Unit) {
    val bg = if (selected) colors.accent else colors.onToolbar.copy(alpha = 0.1f)
    val fg = if (selected) colors.onAccent else colors.onToolbar
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) { Text(label, color = fg, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) }
}

/** Bottom sheet that lets the user choose between the camera and the photo gallery. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun CroperinoSourceChooser(
    onSourceSelected: (ImageSource) -> Unit,
    onDismissRequest: () -> Unit,
    strings: CroperinoStrings = CroperinoStrings(),
    showCamera: Boolean = true,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun select(source: ImageSource) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onSourceSelected(source) }
    }
    ModalBottomSheet(onDismissRequest = onDismissRequest, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(
                strings.chooserTitle,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            if (showCamera) ChooserRow(CroperinoIcons.Camera, strings.camera) { select(ImageSource.Camera) }
            ChooserRow(CroperinoIcons.Gallery, strings.gallery) { select(ImageSource.Gallery) }
        }
    }
}

@Composable
private fun ChooserRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer) }
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Shown when the camera permission is permanently denied; offers a shortcut to the app's settings. */
@Composable
internal fun PermissionSettingsDialog(strings: CroperinoStrings, onOpenSettings: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.permissionTitle) },
        text = { Text(strings.permissionMessage) },
        confirmButton = { TextButton(onClick = onOpenSettings) { Text(strings.openSettings) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } },
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
