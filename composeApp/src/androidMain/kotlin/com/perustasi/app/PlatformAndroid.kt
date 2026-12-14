package com.perustasi.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max

actual fun decodeImage(bytes: ByteArray, maxSide: Int): DecodedImage? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
    val orientation = try {
        ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (e: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }
    val m = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
    }
    if (!m.isIdentity) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    val scale = maxSide.toFloat() / max(bmp.width, bmp.height)
    if (scale < 1f) {
        bmp = Bitmap.createScaledBitmap(bmp, max(1, (bmp.width * scale).toInt()), max(1, (bmp.height * scale).toInt()), true)
    }
    val px = IntArray(bmp.width * bmp.height)
    bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
    return DecodedImage(px, bmp.width, bmp.height)
}

actual fun argbToImageBitmap(px: IntArray, w: Int, h: Int): ImageBitmap =
    Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()

actual fun encodeJpeg(px: IntArray, w: Int, h: Int, quality: Int): ByteArray {
    val bmp = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
    return out.toByteArray()
}

actual suspend fun httpPost(url: String, headers: Map<String, String>, body: String): HttpResult = withContext(Dispatchers.IO) {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.requestMethod = "POST"
        c.connectTimeout = 20000
        c.readTimeout = 120000
        c.doOutput = true
        for ((k, v) in headers) c.setRequestProperty(k, v)
        c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else (c.errorStream ?: c.inputStream)
        val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
        HttpResult(code, text)
    } finally {
        c.disconnect()
    }
}

actual object Prefs {
    private var sp: SharedPreferences? = null
    internal var ctx: Context? = null

    fun init(ctx: Context) {
        this.ctx = ctx.applicationContext
        sp = ctx.applicationContext.getSharedPreferences("perusta", Context.MODE_PRIVATE)
    }

    actual fun get(key: String): String? = sp?.getString(key, null)

    actual fun put(key: String, value: String) {
        sp?.edit()?.putString(key, value)?.apply()
    }
}

actual fun nowMillis(): Long = System.currentTimeMillis()

actual fun formatTime(ms: Long): String =
    java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ms))

actual fun shareJpeg(bytes: ByteArray) {
    val ctx = Prefs.ctx ?: return
    try {
        val dir = File(ctx.cacheDir, "images").apply { mkdirs() }
        val f = File(dir, "share.jpg")
        f.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "Paylaş").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        // paylaşım uygulaması yok
    }
}

@Composable
actual fun rememberImagePicker(onImage: (ByteArray) -> Unit): ImagePicker {
    val ctx = LocalContext.current
    val cb = rememberUpdatedState(onImage)
    val photoFile = remember { arrayOfNulls<File>(1) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val bytes = try { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (e: Exception) { null }
            if (bytes != null) cb.value(bytes)
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = photoFile[0]
        if (ok && f != null && f.exists()) cb.value(f.readBytes())
    }
    return remember {
        ImagePicker(
            camera = {
                try {
                    val dir = File(ctx.cacheDir, "images").apply { mkdirs() }
                    val f = File(dir, "scan.jpg")
                    photoFile[0] = f
                    camera.launch(FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f))
                } catch (e: Exception) {
                    // kamera yok: galeri kullanılabilir
                }
            },
            gallery = { gallery.launch("image/*") }
        )
    }
}
