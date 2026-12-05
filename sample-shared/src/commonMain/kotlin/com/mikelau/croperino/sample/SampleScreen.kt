package com.mikelau.croperino.sample

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.mikelau.croperino.AspectRatio
import com.mikelau.croperino.CropOptions
import com.mikelau.croperino.CropShape
import com.mikelau.croperino.CroperinoResult
import com.mikelau.croperino.ImageSource
import com.mikelau.croperino.rememberCameraPermissionState
import com.mikelau.croperino.rememberCroperino
import kotlinx.coroutines.launch

private val Teal = Color(0xFF2FBCA1)

@Composable
fun SampleTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme()) darkColorScheme(primary = Teal) else lightColorScheme(primary = Color(0xFF006666))
    MaterialTheme(colorScheme = scheme, content = content)
}

/**
 * Sample screen shared by Android (`MainActivity`) and iOS (`MainViewController`).
 * [platformExtras] lets a platform add its own demo (Android shows the Activity-based contract).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SampleScreen(platformExtras: @Composable (onImage: (ImageBitmap, String) -> Unit) -> Unit = {}) {
    var shape by remember { mutableStateOf(CropShape.Rectangle) }
    var ratio by remember { mutableStateOf(AspectRatio.Free) }
    var lockRatio by remember { mutableStateOf(false) }
    var limitOutput by remember { mutableStateOf(false) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var status by remember { mutableStateOf("Pick a photo to start") }

    val options = CropOptions(
        aspectRatio = ratio,
        lockAspectRatio = lockRatio,
        shape = shape,
        maxOutputSize = if (limitOutput) 1080 else 0,
    )

    val croperino = rememberCroperino(options) { result ->
        status = when (result) {
            is CroperinoResult.Success -> {
                image = result.image.imageBitmap
                "${result.image.width} × ${result.image.height} px · ${result.image.bytes.size / 1024} KB ${result.image.format}"
            }
            CroperinoResult.Cancelled -> "Cancelled"
            is CroperinoResult.Failure -> "Error: ${result.error.message}"
        }
    }
    val permission = rememberCameraPermissionState()
    val scope = rememberCoroutineScope()
    var permissionStatus by remember { mutableStateOf(permission.status) }

    Scaffold { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Croperino", style = MaterialTheme.typography.headlineMedium)

            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val current = image
                if (current != null) {
                    Image(current, contentDescription = "Cropped image", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(8.dp))
                } else {
                    Text("No image yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(status, style = MaterialTheme.typography.bodyMedium)

            Button(onClick = { croperino.launchChooser() }, modifier = Modifier.fillMaxWidth()) { Text("Camera or gallery…") }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { croperino.launch(ImageSource.Camera) }, modifier = Modifier.weight(1f)) { Text("Camera") }
                OutlinedButton(onClick = { croperino.launch(ImageSource.Gallery) }, modifier = Modifier.weight(1f)) { Text("Gallery") }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Shape", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CropShape.entries.forEach { s ->
                            FilterChip(selected = shape == s, onClick = { shape = s }, label = { Text(s.name) })
                        }
                    }
                    Text("Initial aspect ratio", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AspectRatio.Defaults.forEach { r ->
                            FilterChip(selected = ratio == r, onClick = { ratio = r }, label = { Text(r.label) })
                        }
                    }
                    SwitchRow("Lock aspect ratio", lockRatio) { lockRatio = it }
                    SwitchRow("Limit output to 1080 px", limitOutput) { limitOutput = it }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Camera permission", style = MaterialTheme.typography.titleSmall)
                    Text("Camera available: ${permission.isCameraAvailable} · Status: $permissionStatus")
                    Row {
                        TextButton(onClick = { scope.launch { permissionStatus = permission.request() } }) { Text("Request") }
                        TextButton(onClick = { permission.openAppSettings() }) { Text("Open settings") }
                        TextButton(onClick = { permissionStatus = permission.status }) { Text("Refresh") }
                    }
                }
            }

            platformExtras { bitmap, message ->
                image = bitmap
                status = message
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
