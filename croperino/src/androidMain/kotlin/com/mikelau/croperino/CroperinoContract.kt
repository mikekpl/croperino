package com.mikelau.croperino

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import java.io.File

/** Input for [CroperinoContract]. `source = null` shows the camera / gallery chooser. */
public data class CroperinoRequest(
    val source: ImageSource? = null,
    val options: CropOptions = CropOptions(),
)

/**
 * For View-based (non-Compose) apps. Returns a `content://` [Uri] of the cropped image (in the
 * app's cache, readable by your app), or `null` when the user cancelled or an error occurred.
 *
 * ```
 * private val crop = registerForActivityResult(CroperinoContract()) { uri ->
 *     uri?.let(imageView::setImageURI)
 * }
 * crop.launch(CroperinoRequest(ImageSource.Camera, CropOptions(aspectRatio = AspectRatio.Square)))
 * ```
 * Copy the file somewhere permanent if you need to keep it; old files in the cache folder are pruned.
 */
public class CroperinoContract : ActivityResultContract<CroperinoRequest, Uri?>() {
    override fun createIntent(context: Context, input: CroperinoRequest): Intent =
        Intent(context, CroperinoActivity::class.java).apply {
            putExtra(EXTRA_SOURCE, input.source?.name)
            putExtras(input.options.toBundle())
        }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null

    internal companion object {
        const val EXTRA_SOURCE = "croperino.source"
    }
}

/** Transparent host activity used by [CroperinoContract]. */
public class CroperinoActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val extras = intent.extras ?: Bundle()
        val options = cropOptionsFromBundle(extras)
        val source = extras.getString(CroperinoContract.EXTRA_SOURCE)?.let { ImageSource.valueOf(it) }

        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                val croperino = rememberCroperino(options) { result -> deliver(result) }
                var launched by rememberSaveable { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    if (!launched) {
                        launched = true
                        if (source == null) croperino.launchChooser() else croperino.launch(source)
                    }
                }
            }
        }
    }

    private fun deliver(result: CroperinoResult) {
        if (result is CroperinoResult.Success) {
            val uri = runCatching {
                val image = result.image
                val uri = CameraFiles.create(this, prefix = "crop_", extension = image.fileExtension)
                val file = File(CameraFiles.directory(this), uri.lastPathSegment ?: error("Bad uri"))
                file.writeBytes(image.bytes)
                uri
            }.getOrNull()
            if (uri != null) {
                setResult(
                    RESULT_OK,
                    Intent().setDataAndType(uri, result.image.mimeType).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                )
            } else {
                setResult(RESULT_CANCELED)
            }
        } else {
            setResult(RESULT_CANCELED)
        }
        finish()
    }
}

// ---- CropOptions <-> Bundle -----------------------------------------------------------------

private const val P = "croperino.options."

internal fun CropOptions.toBundle(): Bundle = Bundle().apply {
    putIntArray(P + "ratio", intArrayOf(aspectRatio.x, aspectRatio.y))
    putString(P + "ratioLabel", aspectRatio.label)
    putIntArray(P + "presetsX", aspectRatioPresets.map { it.x }.toIntArray())
    putIntArray(P + "presetsY", aspectRatioPresets.map { it.y }.toIntArray())
    putStringArray(P + "presetsLabel", aspectRatioPresets.map { it.label }.toTypedArray())
    putBoolean(P + "lock", lockAspectRatio)
    putString(P + "shape", shape.name)
    putString(P + "format", outputFormat?.name)
    putInt(P + "quality", jpegQuality)
    putInt(P + "maxOutput", maxOutputSize)
    putInt(P + "maxDecode", maxDecodeSize)
    putBoolean(P + "grid", showGrid)
    putBoolean(P + "rotate", allowRotation)
    putBoolean(P + "flip", allowFlip)
    putFloat(P + "zoom", maxZoom)
    putBoolean(P + "permissions", handlePermissions)
}

internal fun cropOptionsFromBundle(b: Bundle): CropOptions {
    val d = CropOptions()
    if (!b.containsKey(P + "ratio")) return d
    val ratio = b.getIntArray(P + "ratio")!!
    val xs = b.getIntArray(P + "presetsX") ?: IntArray(0)
    val ys = b.getIntArray(P + "presetsY") ?: IntArray(0)
    val labels = b.getStringArray(P + "presetsLabel") ?: emptyArray()
    return CropOptions(
        aspectRatio = AspectRatio(ratio[0], ratio[1], b.getString(P + "ratioLabel") ?: AspectRatio(ratio[0], ratio[1]).label),
        aspectRatioPresets = xs.indices.map { AspectRatio(xs[it], ys[it], labels.getOrNull(it) ?: AspectRatio(xs[it], ys[it]).label) },
        lockAspectRatio = b.getBoolean(P + "lock", d.lockAspectRatio),
        shape = b.getString(P + "shape")?.let { CropShape.valueOf(it) } ?: d.shape,
        outputFormat = b.getString(P + "format")?.let { ImageFormat.valueOf(it) },
        jpegQuality = b.getInt(P + "quality", d.jpegQuality),
        maxOutputSize = b.getInt(P + "maxOutput", d.maxOutputSize),
        maxDecodeSize = b.getInt(P + "maxDecode", d.maxDecodeSize),
        showGrid = b.getBoolean(P + "grid", d.showGrid),
        allowRotation = b.getBoolean(P + "rotate", d.allowRotation),
        allowFlip = b.getBoolean(P + "flip", d.allowFlip),
        maxZoom = b.getFloat(P + "zoom", d.maxZoom),
        handlePermissions = b.getBoolean(P + "permissions", d.handlePermissions),
    )
}
