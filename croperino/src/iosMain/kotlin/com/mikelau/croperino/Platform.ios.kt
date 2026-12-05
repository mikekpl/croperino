@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.mikelau.croperino

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.uikit.LocalUIViewController
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusDenied
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVAuthorizationStatusRestricted
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetAlphaInfo
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIAdaptivePresentationControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePNGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UIPresentationController
import platform.UIKit.presentationController
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------
// Picker
// ---------------------------------------------------------------------------------------------

@Composable
internal actual fun rememberPlatformImagePicker(
    maxDecodeSize: Int,
    scope: CoroutineScope?,
    onResult: (PickResult) -> Unit,
): ImagePickerLauncher {
    val hostController = LocalUIViewController.current
    val currentOnResult by rememberUpdatedState(onResult)
    val currentMaxSize by rememberUpdatedState(maxDecodeSize)
    val localScope = rememberCoroutineScope()
    val workScope = scope ?: localScope
    // Delegates are weak references in UIKit; keep them alive here.
    val delegates = remember { DelegateHolder() }

    return remember(hostController) {
        ImagePickerLauncher { source ->
            val deliver: (PickResult) -> Unit = { result -> workScope.launch(Dispatchers.Main) { currentOnResult(result) } }
            val decodeAndDeliver: (suspend () -> UIImage?) -> Unit = { load ->
                workScope.launch {
                    val result = withContext(Dispatchers.Default) {
                        runCatching { load()?.let { IosImageDecoder.toImageBitmap(it, currentMaxSize) } }
                    }
                    currentOnResult(
                        result.fold(
                            onSuccess = { if (it == null) PickResult.Failure(CroperinoError.DecodeFailed()) else PickResult.Success(it) },
                            onFailure = { PickResult.Failure(CroperinoError.DecodeFailed(it)) },
                        ),
                    )
                }
            }
            val presenter = hostController.topMostPresented()
            when (source) {
                ImageSource.Gallery -> {
                    val configuration = PHPickerConfiguration().apply {
                        setFilter(PHPickerFilter.imagesFilter)
                        setSelectionLimit(1)
                    }
                    val picker = PHPickerViewController(configuration = configuration)
                    val delegate = GalleryDelegate(
                        onPicked = { result ->
                            delegates.release()
                            if (result == null) {
                                deliver(PickResult.Cancelled)
                            } else {
                                decodeAndDeliver { result.loadImage() }
                            }
                        },
                    )
                    delegates.gallery = delegate
                    picker.delegate = delegate
                    picker.presentationController?.delegate = delegate
                    presenter.presentViewController(picker, animated = true, completion = null)
                }

                ImageSource.Camera -> {
                    cameraConfigurationError()?.let { return@ImagePickerLauncher deliver(PickResult.Failure(it)) }
                    if (!isCameraSupported()) return@ImagePickerLauncher deliver(PickResult.Failure(CroperinoError.CameraUnavailable()))
                    val picker = UIImagePickerController().apply {
                        sourceType = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
                    }
                    val delegate = CameraDelegate(
                        onPicked = { image ->
                            delegates.release()
                            if (image == null) deliver(PickResult.Cancelled) else decodeAndDeliver { image }
                        },
                    )
                    delegates.camera = delegate
                    picker.delegate = delegate
                    presenter.presentViewController(picker, animated = true, completion = null)
                }
            }
        }
    }
}

private class DelegateHolder {
    var gallery: GalleryDelegate? = null
    var camera: CameraDelegate? = null
    fun release() {
        gallery = null
        camera = null
    }
}

private class GalleryDelegate(private val onPicked: (PHPickerResult?) -> Unit) :
    NSObject(), PHPickerViewControllerDelegateProtocol, UIAdaptivePresentationControllerDelegateProtocol {
    private var finished = false

    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        if (finished) return
        finished = true
        picker.dismissViewControllerAnimated(true, completion = null)
        onPicked(didFinishPicking.firstOrNull() as? PHPickerResult)
    }

    /** Swipe-to-dismiss of the sheet. */
    override fun presentationControllerDidDismiss(presentationController: UIPresentationController) {
        if (finished) return
        finished = true
        onPicked(null)
    }
}

private class CameraDelegate(private val onPicked: (UIImage?) -> Unit) :
    NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {

    override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
        val image = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
        picker.dismissViewControllerAnimated(true, completion = null)
        onPicked(image)
    }

    override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
        picker.dismissViewControllerAnimated(true, completion = null)
        onPicked(null)
    }
}

/** Loads the picked asset (HEIC, JPEG, PNG, …) as a UIImage. */
private suspend fun PHPickerResult.loadImage(): UIImage? = suspendCancellableCoroutine { cont ->
    val provider = itemProvider
    if (!provider.hasItemConformingToTypeIdentifier("public.image")) {
        cont.resume(null)
        return@suspendCancellableCoroutine
    }
    provider.loadDataRepresentationForTypeIdentifier("public.image") { data: NSData?, _ ->
        cont.resume(data?.let { UIImage.imageWithData(it) })
    }
}

private fun UIViewController.topMostPresented(): UIViewController {
    var top: UIViewController = this
    while (true) {
        val next = top.presentedViewController ?: break
        if (next.isBeingDismissed()) break
        top = next
    }
    return top
}

private fun isCameraSupported(): Boolean =
    UIImagePickerController.isSourceTypeAvailable(UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera)

internal object IosImageDecoder {
    /** Redraws [image] upright (orientation applied) at most [maxSize] px on its longest side, then hands it to Skia. */
    fun toImageBitmap(image: UIImage, maxSize: Int): ImageBitmap {
        val (pointW, pointH) = image.size.useContents { width to height }
        val pixelW = pointW * image.scale
        val pixelH = pointH * image.scale
        val factor = minOf(1.0, maxSize / max(pixelW, pixelH))
        val targetW = max(1.0, (pixelW * factor).roundToInt().toDouble())
        val targetH = max(1.0, (pixelH * factor).roundToInt().toDouble())
        val opaque = !image.hasAlpha()

        val format = UIGraphicsImageRendererFormat.defaultFormat().apply {
            setScale(1.0)
            setOpaque(opaque)
        }
        val renderer = UIGraphicsImageRenderer(size = CGSizeMake(targetW, targetH), format = format)
        val upright = renderer.imageWithActions { _ ->
            image.drawInRect(CGRectMake(0.0, 0.0, targetW, targetH))
        }
        val data = (if (opaque) UIImageJPEGRepresentation(upright, 0.95) else UIImagePNGRepresentation(upright))
            ?: error("Could not encode picked image")
        return Image.makeFromEncoded(data.toByteArray()).toComposeImageBitmap()
    }

    private fun UIImage.hasAlpha(): Boolean {
        val cg = CGImage ?: return false
        return when (CGImageGetAlphaInfo(cg)) {
            CGImageAlphaInfo.kCGImageAlphaNone,
            CGImageAlphaInfo.kCGImageAlphaNoneSkipFirst,
            CGImageAlphaInfo.kCGImageAlphaNoneSkipLast -> false
            else -> true
        }
    }
}

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val bytes = ByteArray(size)
    if (size > 0) bytes.usePinned { memcpy(it.addressOf(0), this.bytes, length) }
    return bytes
}

// ---------------------------------------------------------------------------------------------
// Permission
// ---------------------------------------------------------------------------------------------

@Composable
public actual fun rememberCameraPermissionState(): CameraPermissionState = remember { IosCameraPermissionState() }

private class IosCameraPermissionState : CameraPermissionState {
    override val isCameraAvailable: Boolean get() = isCameraSupported()

    override val status: PermissionStatus
        get() = when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) {
            AVAuthorizationStatusAuthorized -> PermissionStatus.Granted
            AVAuthorizationStatusNotDetermined -> PermissionStatus.NotDetermined
            AVAuthorizationStatusDenied, AVAuthorizationStatusRestricted -> PermissionStatus.PermanentlyDenied
            else -> PermissionStatus.Denied
        }

    override suspend fun request(): PermissionStatus {
        if (status != PermissionStatus.NotDetermined) return status
        // Requesting without NSCameraUsageDescription terminates the app.
        if (cameraConfigurationError() != null) return PermissionStatus.Denied
        suspendCancellableCoroutine { cont ->
            AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { _ -> cont.resume(Unit) }
        }
        return withContext(Dispatchers.Main) { status }
    }

    override fun openAppSettings() {
        val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
        UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any?>(), completionHandler = null)
    }
}

// ---------------------------------------------------------------------------------------------
// Encoding
// ---------------------------------------------------------------------------------------------

internal actual fun encodeImage(image: ImageBitmap, format: ImageFormat, quality: Int): ByteArray {
    val skiaImage = Image.makeFromBitmap(image.asSkiaBitmap())
    val encoded = if (format == ImageFormat.Png) {
        skiaImage.encodeToData(EncodedImageFormat.PNG)
    } else {
        skiaImage.encodeToData(EncodedImageFormat.JPEG, quality)
    }
    return encoded?.bytes ?: error("Encoding to $format failed")
}

internal actual fun cameraConfigurationError(): CroperinoError? =
    if (NSBundle.mainBundle.objectForInfoDictionaryKey("NSCameraUsageDescription") == null) {
        CroperinoError.MissingCameraUsageDescription()
    } else {
        null
    }
