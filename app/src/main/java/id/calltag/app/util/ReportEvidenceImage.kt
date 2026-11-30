package id.calltag.app.util

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import id.calltag.app.data.local.MAX_REPORT_EVIDENCE_BYTES
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer

internal data class ReportEvidenceImage(val jpeg: ByteArray, val preview: Bitmap)
internal class ReportEvidenceImageException(message: String) : Exception(message)

private const val MAX_SOURCE_BYTES = 16 * 1024 * 1024
private const val MAX_SOURCE_EDGE = 16_384
private const val MAX_SOURCE_PIXELS = 64_000_000L
private const val JPEG_EDGE = 1_280

internal suspend fun prepareReportEvidence(resolver: ContentResolver, uri: Uri): ReportEvidenceImage {
    val source = resolver.openInputStream(uri)?.use { it.readImageSource() }
        ?: error("Gambar tidak bisa dibuka.")
    val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decodeImage(source) else decodeLegacyImage(source)
    try {
        val output = LimitedJpegOutput()
        for (quality in listOf(85, 70, 55, 40, 25)) {
            currentCoroutineContext().ensureActive()
            output.reset()
            if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output) && !output.overflow) {
                val jpeg = output.bytes.toByteArray()
                val preview = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, BitmapFactory.Options().apply {
                    inSampleSize = 2
                }) ?: error("Pratinjau gambar tidak bisa dibuka.")
                return ReportEvidenceImage(jpeg, preview)
            }
        }
        throw ReportEvidenceImageException("Gambar tidak bisa diperkecil hingga 512 KB.")
    } finally {
        bitmap.recycle()
    }
}

private suspend fun InputStream.readImageSource(): ByteArray {
    val buffer = ByteArray(8 * 1024)
    val output = ByteArrayOutputStream()
    while (true) {
        currentCoroutineContext().ensureActive()
        val read = read(buffer)
        if (read == -1) return output.toByteArray()
        if (output.size() + read > MAX_SOURCE_BYTES) {
            throw ReportEvidenceImageException("Pilih gambar berukuran maksimal 16 MB.")
        }
        output.write(buffer, 0, read)
    }
}

private fun checkSourceSize(width: Int, height: Int) {
    if (width !in 1..MAX_SOURCE_EDGE || height !in 1..MAX_SOURCE_EDGE || width.toLong() * height > MAX_SOURCE_PIXELS) {
        throw ReportEvidenceImageException("Ukuran gambar tidak didukung. Pilih gambar yang lebih kecil.")
    }
}

@RequiresApi(Build.VERSION_CODES.P)
private fun decodeImage(source: ByteArray): Bitmap = ImageDecoder.decodeBitmap(
    ImageDecoder.createSource(ByteBuffer.wrap(source))
) { decoder, info, _ ->
    val width = info.size.width
    val height = info.size.height
    checkSourceSize(width, height)
    val longestEdge = maxOf(width, height)
    if (longestEdge > JPEG_EDGE) {
        decoder.setTargetSize(
            (width.toLong() * JPEG_EDGE / longestEdge).toInt().coerceAtLeast(1),
            (height.toLong() * JPEG_EDGE / longestEdge).toInt().coerceAtLeast(1)
        )
    }
    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
}

private fun decodeLegacyImage(source: ByteArray): Bitmap {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(source, 0, source.size, options)
    checkSourceSize(options.outWidth, options.outHeight)
    val longestEdge = maxOf(options.outWidth, options.outHeight)
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (longestEdge / options.inSampleSize > JPEG_EDGE) options.inSampleSize *= 2
    val bitmap = BitmapFactory.decodeByteArray(source, 0, source.size, options) ?: error("Gambar tidak bisa dibuka.")
    val orientation = runCatching {
        ExifInterface(source.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val transformation = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                setRotate(90f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                setRotate(-90f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
        }
    }
    if (transformation.isIdentity) return bitmap
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, transformation, true).also {
        if (it !== bitmap) bitmap.recycle()
    }
}

private class LimitedJpegOutput : OutputStream() {
    val bytes = ByteArrayOutputStream()
    var overflow = false
        private set

    fun reset() {
        bytes.reset()
        overflow = false
    }

    override fun write(value: Int) {
        if (bytes.size() < MAX_REPORT_EVIDENCE_BYTES && !overflow) bytes.write(value) else overflow = true
    }

    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        if (length <= MAX_REPORT_EVIDENCE_BYTES - bytes.size() && !overflow) {
            bytes.write(buffer, offset, length)
        } else {
            overflow = true
        }
    }
}
