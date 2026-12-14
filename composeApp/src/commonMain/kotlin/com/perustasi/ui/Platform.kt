package com.perustasi.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

class DecodedImage(val px: IntArray, val w: Int, val h: Int)

/** JPEG/PNG baytlarını (EXIF yönü uygulanmış) ARGB piksellere çevirir; uzun kenar maxSide'a küçültülür. */
expect fun decodeImage(bytes: ByteArray, maxSide: Int): DecodedImage?

expect fun argbToImageBitmap(px: IntArray, w: Int, h: Int): ImageBitmap

/** ARGB pikselleri JPEG'e çevirir (yapay zeka servisine göndermek için). */
expect fun encodeJpeg(px: IntArray, w: Int, h: Int, quality: Int): ByteArray

class HttpResult(val code: Int, val body: String)

/** JSON POST isteği; ağ hatasında istisna fırlatır. */
expect suspend fun httpPost(url: String, headers: Map<String, String>, body: String): HttpResult

/** Basit kalıcı ayar deposu (Android: SharedPreferences, iOS: NSUserDefaults). */
expect object Prefs {
    fun get(key: String): String?
    fun put(key: String, value: String)
}

class ImagePicker(val camera: () -> Unit, val gallery: () -> Unit)

@Composable
expect fun rememberImagePicker(onImage: (ByteArray) -> Unit): ImagePicker
