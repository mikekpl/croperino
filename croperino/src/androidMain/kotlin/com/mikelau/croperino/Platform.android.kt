package com.mikelau.croperino

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.math.max

/** FileProvider subclass so the manifest entry never collides with the host app's own provider. */
public class CroperinoFileProvider : FileProvider()

// ---------------------------------------------------------------------------------------------
// Picker
// ---------------------------------------------------------------------------------------------

@Composable
internal actual fun rememberPlatformImagePicker(
    maxDecodeSize: Int,
    scope: CoroutineScope?,
    onResult: (PickResult) -> Unit,
): ImagePickerLauncher {
    val context = LocalContext.current.applicationContext
    val currentOnResult by rememberUpdatedState(onResult)
    val currentMaxSize by rememberUpdatedState(maxDecodeSize)
    val localScope = rememberCoroutineScope()
    val decodeScope = scope ?: localScope
    // Survives process death while the camera app is in front.
    var pendingCameraUri by rememberSaveable { mutableStateOf<String?>(null) }

    fun decode(uri: Uri, deleteAfter: Boolean) {
        decodeScope.launch {
            val result = withContext(Dispatchers.IO) {
                val decoded = runCatching { AndroidImageDecoder.decode(context, uri, currentMaxSize) }
                if (deleteAfter) CameraFiles.delete(context, uri)
                decoded
            }
            currentOnResult(
                result.fold(
                    onSuccess = { PickResult.Success(it) },
                    onFailure = { PickResult.Failure(CroperinoError.DecodeFailed(it)) },
                ),
            )
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) currentOnResult(PickResult.Cancelled) else decode(uri, deleteAfter = false)
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val uri = pendingCameraUri?.toUri()
        pendingCameraUri = null
        if (saved && uri != null) {
            decode(uri, deleteAfter = true)
        } else {
            uri?.let { CameraFiles.delete(context, it) }
            currentOnResult(PickResult.Cancelled)
        }
    }

    return remember(galleryLauncher, cameraLauncher, context) {
        ImagePickerLauncher { source ->
            when (source) {
                ImageSource.Gallery -> try {
                    galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                } catch (e: ActivityNotFoundException) {
                    currentOnResult(PickResult.Failure(CroperinoError.DecodeFailed(e)))
                }

                ImageSource.Camera -> {
                    val uri = try {
                        CameraFiles.create(context)
                    } catch (e: Exception) {
                        currentOnResult(PickResult.Failure(CroperinoError.CameraUnavailable()))
                        return@ImagePickerLauncher
                    }
                    pendingCameraUri = uri.toString()
                    try {
                        cameraLauncher.launch(uri)
                    } catch (e: ActivityNotFoundException) {
                        pendingCameraUri = null
                        currentOnResult(PickResult.Failure(CroperinoError.CameraUnavailable()))
                    } catch (e: SecurityException) {
                        // App declares CAMERA but it isn't granted.
                        pendingCameraUri = null
                        currentOnResult(PickResult.Failure(CroperinoError.CameraPermissionDenied(permanently = false)))
                    }
                }
            }
        }
    }
}

internal object CameraFiles {
    private const val DIR = "croperino"
    private const val MAX_AGE_MS = 24L * 60 * 60 * 1000

    fun authority(context: Context): String = "${context.packageName}.croperino.fileprovider"

    fun directory(context: Context): File = File(context.cacheDir, DIR).apply { mkdirs() }

    fun create(context: Context, prefix: String = "camera_", extension: String = "jpg"): Uri {
        val dir = directory(context)
        // Clean up leftovers from sessions that never finished.
        val now = System.currentTimeMillis()
        dir.listFiles()?.filter { now - it.lastModified() > MAX_AGE_MS }?.forEach { it.delete() }
        val file = File(dir, "$prefix$now.$extension")
        return FileProvider.getUriForFile(context, authority(context), file)
    }

    fun delete(context: Context, uri: Uri) {
        runCatching { context.contentResolver.delete(uri, null, null) }
    }
}

internal object AndroidImageDecoder {

    /** Decodes [uri] with its longest side ≤ [maxSize] and EXIF orientation applied. */
    fun decode(context: Context, uri: Uri, maxSize: Int): ImageBitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        (resolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString()))
            .use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Unsupported image: $uri")

        // Power-of-two subsampling first (cheap, bounds memory), exact scaling below.
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSize) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var bitmap = (resolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString()))
            .use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Could not decode $uri")

        val orientation = runCatching {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> { matrix.setRotate(180f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(-90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
        }
        val longest = max(bitmap.width, bitmap.height)
        if (longest > maxSize) {
            val s = maxSize.toFloat() / longest
            matrix.postScale(s, s)
        }
        if (!matrix.isIdentity) {
            val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (transformed !== bitmap) bitmap.recycle()
            bitmap = transformed
        }
        return bitmap.asImageBitmap()
    }
}

// ---------------------------------------------------------------------------------------------
// Permission
// ---------------------------------------------------------------------------------------------

@Composable
public actual fun rememberCameraPermissionState(): CameraPermissionState {
    val context = LocalContext.current
    val holder = remember { DeferredHolder() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        holder.deferred?.complete(granted)
        holder.deferred = null
    }
    return remember(context, launcher) { AndroidCameraPermissionState(context, launcher, holder) }
}

internal class DeferredHolder {
    var deferred: CompletableDeferred<Boolean>? = null
}

private class AndroidCameraPermissionState(
    private val context: Context,
    private val launcher: ActivityResultLauncher<String>,
    private val holder: DeferredHolder,
) : CameraPermissionState {
    private val activity: Activity? = context.findActivity()
    private val prefs = context.getSharedPreferences("com.mikelau.croperino", Context.MODE_PRIVATE)

    /** The camera intent only needs the permission when the app's manifest declares it. */
    private val required: Boolean by lazy { declaresPermission(context, Manifest.permission.CAMERA) }

    override val isCameraAvailable: Boolean by lazy {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) &&
            Intent(MediaStore.ACTION_IMAGE_CAPTURE).resolveActivity(context.packageManager) != null
    }

    private val granted: Boolean
        get() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private val showRationale: Boolean
        get() = activity?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA) } ?: false

    private var requestedBefore: Boolean
        get() = prefs.getBoolean(KEY_REQUESTED, false)
        set(value) = prefs.edit().putBoolean(KEY_REQUESTED, value).apply()

    override val status: PermissionStatus
        get() = when {
            !required || granted -> PermissionStatus.Granted
            showRationale -> PermissionStatus.Denied
            requestedBefore -> PermissionStatus.PermanentlyDenied
            else -> PermissionStatus.NotDetermined
        }

    override suspend fun request(): PermissionStatus {
        if (!required || granted) return PermissionStatus.Granted
        val rationaleBefore = showRationale
        val askedBefore = requestedBefore
        val deferred = CompletableDeferred<Boolean>()
        holder.deferred?.cancel()
        holder.deferred = deferred
        launcher.launch(Manifest.permission.CAMERA)
        val result = deferred.await()
        requestedBefore = true
        if (result) return PermissionStatus.Granted
        return when {
            showRationale -> PermissionStatus.Denied
            // First ever request dismissed without answering: not permanent yet.
            !rationaleBefore && !askedBefore -> PermissionStatus.Denied
            else -> PermissionStatus.PermanentlyDenied
        }
    }

    override fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        if (activity == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        (activity ?: context).startActivity(intent)
    }

    private companion object {
        const val KEY_REQUESTED = "camera_permission_requested"
    }
}

internal fun declaresPermission(context: Context, permission: String): Boolean = runCatching {
    val pm = context.packageManager
    val info = if (Build.VERSION.SDK_INT >= 33) {
        pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
    } else {
        @Suppress("DEPRECATION")
        pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
    }
    info.requestedPermissions?.contains(permission) == true
}.getOrDefault(false)

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

// ---------------------------------------------------------------------------------------------
// Encoding
// ---------------------------------------------------------------------------------------------

internal actual fun encodeImage(image: ImageBitmap, format: ImageFormat, quality: Int): ByteArray =
    ByteArrayOutputStream().use { out ->
        val compressFormat = if (format == ImageFormat.Png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        check(image.asAndroidBitmap().compress(compressFormat, quality, out)) { "Bitmap.compress failed" }
        out.toByteArray()
    }

internal actual fun cameraConfigurationError(): CroperinoError? = null
