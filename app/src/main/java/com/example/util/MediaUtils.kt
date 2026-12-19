package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import kotlin.math.max

object MediaUtils {

    private const val CAMERA_CACHE_DIR = "camera"
    private const val STALE_CAMERA_FILE_MAX_AGE_MS = 60 * 60 * 1000L

    fun createCameraPhotoUri(context: Context): Uri {
        cleanupStaleCameraFiles(context)
        val dir = File(context.cacheDir, CAMERA_CACHE_DIR).apply { mkdirs() }
        val file = File(dir, "meal_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun deleteCameraFileForUri(context: Context, uri: Uri?) {
        if (uri == null) return
        val fileName = uri.lastPathSegment ?: return
        if (!fileName.startsWith("meal_") || !fileName.endsWith(".jpg")) return
        val file = File(File(context.cacheDir, CAMERA_CACHE_DIR), File(fileName).name)
        runCatching {
            if (file.exists()) file.delete()
        }
    }

    fun cleanupStaleCameraFiles(context: Context, maxAgeMs: Long = STALE_CAMERA_FILE_MAX_AGE_MS) {
        val dir = File(context.cacheDir, CAMERA_CACHE_DIR)
        if (!dir.exists() || !dir.isDirectory) return
        val cutoff = System.currentTimeMillis() - maxAgeMs
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.startsWith("meal_") && file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }

    /**
     * Decodes a gallery or camera image URI, fixes EXIF orientation, downscales client-side
     * to max 800px on the longest edge, compresses to JPEG (82%), and returns both the scaled
     * Bitmap for preview and its Base64 payload for Gemini.
     */
    suspend fun prepareMealImage(context: Context, uri: Uri, maxDimension: Int = 800): Result<Pair<Bitmap, String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                val rotationDegrees = resolver.openInputStream(uri)?.use {
                    readExifRotationDegrees(it)
                } ?: 0

                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }

                val origW = boundsOpts.outWidth.coerceAtLeast(1)
                val origH = boundsOpts.outHeight.coerceAtLeast(1)
                var sampleSize = 1
                while (max(origW / sampleSize, origH / sampleSize) > maxDimension * 2) {
                    sampleSize *= 2
                }

                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val decoded = resolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, decodeOpts)
                } ?: throw IllegalStateException("مقدرتش أفتح الصورة")

                val oriented = if (rotationDegrees != 0) {
                    val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
                    Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                        if (it != decoded) decoded.recycle()
                    }
                } else {
                    decoded
                }

                val longest = max(oriented.width, oriented.height)
                val scaled = if (longest > maxDimension) {
                    val ratio = maxDimension.toFloat() / longest.toFloat()
                    val newW = (oriented.width * ratio).toInt().coerceAtLeast(1)
                    val newH = (oriented.height * ratio).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(oriented, newW, newH, true).also {
                        if (it != oriented) oriented.recycle()
                    }
                } else {
                    oriented
                }

                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
                val base64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                scaled to base64
            }
        }

    /**
     * Lightweight JPEG APP1 EXIF Orientation tag (0x0112) reader.
     * Returns 0, 90, 180, or 270 degrees without requiring external libraries.
     */
    fun readExifRotationDegrees(input: InputStream): Int {
        return runCatching {
            val header = ByteArray(64 * 1024)
            var totalRead = 0
            while (totalRead < header.size) {
                val n = input.read(header, totalRead, header.size - totalRead)
                if (n <= 0) break
                totalRead += n
            }
            parseExifOrientationDegrees(header, totalRead)
        }.getOrDefault(0)
    }

    internal fun parseExifOrientationDegrees(data: ByteArray, length: Int = data.size): Int {
        if (length < 12) return 0
        // JPEG SOI marker: 0xFF 0xD8
        if ((data[0].toInt() and 0xFF) != 0xFF || (data[1].toInt() and 0xFF) != 0xD8) return 0

        var offset = 2
        while (offset + 4 <= length) {
            if ((data[offset].toInt() and 0xFF) != 0xFF) break
            while (offset < length && (data[offset].toInt() and 0xFF) == 0xFF) offset++
            if (offset >= length) break

            val marker = data[offset].toInt() and 0xFF
            offset++
            if (marker == 0xD9 || marker == 0xDA) break // EOI or SOS
            if (offset + 2 > length) break

            val segLen = ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
            if (segLen < 2 || offset + segLen > length) break

            // APP1 marker (0xE1) starting with "Exif\0\0"
            if (marker == 0xE1 && segLen >= 16) {
                val exifStart = offset + 2
                val isExif = data[exifStart] == 'E'.code.toByte() &&
                    data[exifStart + 1] == 'x'.code.toByte() &&
                    data[exifStart + 2] == 'i'.code.toByte() &&
                    data[exifStart + 3] == 'f'.code.toByte() &&
                    data[exifStart + 4] == 0.toByte() &&
                    data[exifStart + 5] == 0.toByte()
                if (isExif) {
                    val tiffStart = exifStart + 6
                    val tiffEnd = offset + segLen
                    if (tiffStart + 8 <= tiffEnd) {
                        val littleEndian = data[tiffStart] == 'I'.code.toByte() && data[tiffStart + 1] == 'I'.code.toByte()
                        val bigEndian = data[tiffStart] == 'M'.code.toByte() && data[tiffStart + 1] == 'M'.code.toByte()
                        if (!littleEndian && !bigEndian) return 0

                        fun readU16(pos: Int): Int = if (littleEndian) {
                            (data[pos].toInt() and 0xFF) or ((data[pos + 1].toInt() and 0xFF) shl 8)
                        } else {
                            ((data[pos].toInt() and 0xFF) shl 8) or (data[pos + 1].toInt() and 0xFF)
                        }

                        fun readU32(pos: Int): Int = if (littleEndian) {
                            (data[pos].toInt() and 0xFF) or
                                ((data[pos + 1].toInt() and 0xFF) shl 8) or
                                ((data[pos + 2].toInt() and 0xFF) shl 16) or
                                ((data[pos + 3].toInt() and 0xFF) shl 24)
                        } else {
                            ((data[pos].toInt() and 0xFF) shl 24) or
                                ((data[pos + 1].toInt() and 0xFF) shl 16) or
                                ((data[pos + 2].toInt() and 0xFF) shl 8) or
                                (data[pos + 3].toInt() and 0xFF)
                        }

                        val ifdOffset = readU32(tiffStart + 4)
                        val ifdPos = tiffStart + ifdOffset
                        if (ifdOffset < 8 || ifdPos + 2 > tiffEnd) return 0

                        val entryCount = readU16(ifdPos)
                        var entryPos = ifdPos + 2
                        for (i in 0 until entryCount) {
                            if (entryPos + 12 > tiffEnd) break
                            val tag = readU16(entryPos)
                            if (tag == 0x0112) {
                                val orientation = readU16(entryPos + 8)
                                return when (orientation) {
                                    3 -> 180
                                    6 -> 90
                                    8 -> 270
                                    else -> 0
                                }
                            }
                            entryPos += 12
                        }
                    }
                    return 0
                }
            }
            offset += segLen
        }
        return 0
    }
}

class VoiceNoteRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null

    fun startRecording(): Result<Unit> = runCatching {
        stopAndReleaseQuietly()
        val file = File(context.cacheDir, "voice_meal_${System.currentTimeMillis()}.m4a")
        outputFile = file
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        try {
            rec.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(16000)
                setAudioEncodingBitRate(48000)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
        } catch (e: Exception) {
            // BUG-10: free the microphone and remove the empty file if setup fails.
            runCatching { rec.release() }
            runCatching { file.delete() }
            outputFile = null
            throw e
        }
        recorder = rec
    }

    fun stopAndReadBase64(): Result<String> = runCatching {
        val rec = recorder ?: throw IllegalStateException("التسجيل لم يبدأ")
        val file = outputFile
        try {
            try {
                rec.stop()
            } catch (_: RuntimeException) {
                // MediaRecorder.stop() throws when almost nothing was recorded.
                throw IllegalStateException("التسجيل قصير جداً — جرب تتكلم تاني")
            } finally {
                runCatching { rec.release() }
                recorder = null
            }
            if (file == null) throw IllegalStateException("ملف الصوت غير موجود")
            val bytes = file.readBytes()
            if (bytes.size < 512) {
                throw IllegalStateException("التسجيل قصير جداً — جرب تتكلم تاني")
            }
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } finally {
            // BUG-10: always remove the temp audio file, on success or failure.
            runCatching { file?.delete() }
            outputFile = null
        }
    }

    fun cancel() {
        stopAndReleaseQuietly()
        outputFile?.delete()
        outputFile = null
    }

    private fun stopAndReleaseQuietly() {
        try {
            recorder?.stop()
        } catch (_: Exception) {
        }
        try {
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
    }
}
