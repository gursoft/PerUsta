package com.perustasi.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

class DecodedImage(val px: IntArray, val w: Int, val h: Int)

/** JPEG/PNG baytlarını (EXIF yönü uygulanmış) ARGB piksellere çevirir; uzun kenar maxSide'a küçültülür. */
expect fun decodeImage(bytes: ByteArray, maxSide: Int): DecodedImage?

expect fun argbToImageBitmap(px: IntArray, w: Int, h: Int): ImageBitmap

class ImagePicker(val camera: () -> Unit, val gallery: () -> Unit)

@Composable
expect fun rememberImagePicker(onImage: (ByteArray) -> Unit): ImagePicker
