@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.perustasi.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.get
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.useContents
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFRelease
import platform.CoreGraphics.CGDataProviderCopyData
import platform.CoreGraphics.CGImageGetBytesPerRow
import platform.CoreGraphics.CGImageGetDataProvider
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.create
import platform.UIKit.UIApplication
import platform.UIKit.UIGraphicsBeginImageContextWithOptions
import platform.UIKit.UIGraphicsEndImageContext
import platform.UIKit.UIGraphicsGetImageFromCurrentImageContext
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

private fun NSData.toByteArray(): ByteArray {
    val n = length.toInt()
    val r = ByteArray(n)
    if (n > 0) r.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return r
}

actual fun decodeImage(bytes: ByteArray, maxSide: Int): DecodedImage? {
    val img = UIImage.imageWithData(bytes.toNSData()) ?: return null
    var sw = 0.0
    var sh = 0.0
    img.size.useContents { sw = width; sh = height }
    if (sw <= 0 || sh <= 0) return null
    val s = min(1.0, maxSide / max(sw, sh))
    val w = max(1, (sw * s).roundToInt())
    val h = max(1, (sh * s).roundToInt())
    UIGraphicsBeginImageContextWithOptions(CGSizeMake(w.toDouble(), h.toDouble()), true, 1.0)
    img.drawInRect(CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble()))
    val out = UIGraphicsGetImageFromCurrentImageContext()
    UIGraphicsEndImageContext()
    val cg = out?.CGImage ?: return null
    val data = CGDataProviderCopyData(CGImageGetDataProvider(cg)) ?: return null
    val ptr = CFDataGetBytePtr(data)
    if (ptr == null) { CFRelease(data); return null }
    val bpr = CGImageGetBytesPerRow(cg).toInt()
    val px = IntArray(w * h)
    for (y in 0 until h) {
        var o = y * bpr
        for (x in 0 until w) {
            val b = ptr[o].toInt()
            val g = ptr[o + 1].toInt()
            val r = ptr[o + 2].toInt()
            px[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            o += 4
        }
    }
    CFRelease(data)
    return DecodedImage(px, w, h)
}

actual fun argbToImageBitmap(px: IntArray, w: Int, h: Int): ImageBitmap {
    val bytes = ByteArray(w * h * 4)
    for (i in px.indices) {
        val p = px[i]
        bytes[i * 4] = p.toByte()
        bytes[i * 4 + 1] = (p shr 8).toByte()
        bytes[i * 4 + 2] = (p shr 16).toByte()
        bytes[i * 4 + 3] = (p shr 24).toByte()
    }
    val bmp = Bitmap()
    bmp.installPixels(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.PREMUL), bytes, w * 4)
    return Image.makeFromBitmap(bmp).toComposeImageBitmap()
}

private class PickerDelegate(val onImage: (ByteArray) -> Unit) : NSObject(),
    UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
    override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
        val img = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
        picker.dismissViewControllerAnimated(true, null)
        val data = img?.let { UIImageJPEGRepresentation(it, 0.92) }
        if (data != null) onImage(data.toByteArray())
    }

    override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
        picker.dismissViewControllerAnimated(true, null)
    }
}

private fun topViewController(): UIViewController? {
    var vc = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (vc?.presentedViewController != null) vc = vc.presentedViewController
    return vc
}

private fun present(source: UIImagePickerControllerSourceType, delegate: PickerDelegate) {
    if (!UIImagePickerController.isSourceTypeAvailable(source)) return
    val picker = UIImagePickerController()
    picker.sourceType = source
    picker.delegate = delegate
    topViewController()?.presentViewController(picker, true, null)
}

@Composable
actual fun rememberImagePicker(onImage: (ByteArray) -> Unit): ImagePicker {
    val cb = rememberUpdatedState(onImage)
    val delegate = remember { PickerDelegate { bytes -> cb.value(bytes) } }
    return remember {
        ImagePicker(
            camera = { present(UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera, delegate) },
            gallery = { present(UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypePhotoLibrary, delegate) }
        )
    }
}
