package gg.hiai.check.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import gg.hiai.check.model.FrameReading
import gg.hiai.check.model.MediaAsset
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class MediaAnalyzer(private val context: Context) {
    private val blobsDir = File(context.filesDir, "library/blobs").apply { mkdirs() }
    private val coversDir = File(context.filesDir, "library/covers").apply { mkdirs() }
    private val tempDir = File(context.cacheDir, "imports").apply { mkdirs() }

    private val videoExtRegex = Regex("\\.(mp4|mov|webm|mkv|avi|m4v|3gp)$", RegexOption.IGNORE_CASE)
    private val imageExtRegex = Regex("\\.(jpe?g|png|gif|webp|avif|heic|heif)$", RegexOption.IGNORE_CASE)

    fun resolveDisplayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = c.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "media"
    }

    fun resolveMimeType(uri: Uri, displayName: String): String {
        val reported = context.contentResolver.getType(uri)
        if (!reported.isNullOrBlank() && reported != "application/octet-stream") return reported
        val ext = displayName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "mp4", "m4v" -> "video/mp4"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "avif" -> "image/avif"
            "heic" -> "image/heic"
            "heif" -> "image/heif"
            "zip" -> "application/zip"
            "json" -> "application/json"
            else -> reported ?: "application/octet-stream"
        }
    }

    fun copyUriToTemp(uri: Uri, prefix: String = "in"): File {
        val out = File.createTempFile(prefix, ".tmp", tempDir)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(out).use { fos ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    fos.write(buf, 0, n)
                }
            }
        } ?: error("Cannot open selected file.")
        return out
    }

    suspend fun ingestAndAnalyzeUri(
        uri: Uri,
        onProgress: (percent: Int, stage: String) -> Unit,
    ): MediaAsset {
        val name = resolveDisplayName(uri)
        val mime = resolveMimeType(uri, name)
        val ext = name.substringAfterLast('.', "").lowercase().filter { it.isLetterOrDigit() }.take(6).ifEmpty {
            mime.substringAfter('/', "bin").filter { it.isLetterOrDigit() }.take(6)
        }
        onProgress(2, "Reading $name…")
        val tmp = File.createTempFile("ingest", ".$ext", tempDir)
        val md = MessageDigest.getInstance("SHA-256")
        var size = 0L
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmp).use { fos ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n <= 0) break
                        md.update(buf, 0, n)
                        fos.write(buf, 0, n)
                        size += n
                    }
                }
            } ?: error("Cannot read selected file.")
            val hash = md.digest().joinToString("") { "%02x".format(it) }
            val dest = File(blobsDir, "$hash.$ext")
            if (!dest.isFile || dest.length() != size) {
                tmp.copyTo(dest, overwrite = true)
            }
            onProgress(10, "Inspecting $name…")
            return analyzeLocalFile(dest, name, mime, hash, size, onProgress)
        } finally {
            tmp.delete()
        }
    }

    suspend fun ingestAndAnalyzeFile(
        source: File,
        displayName: String,
        mimeType: String,
        onProgress: (percent: Int, stage: String) -> Unit,
    ): MediaAsset {
        val hash = CheckArchive.sha256Hex(source)
        val ext = displayName.substringAfterLast('.', "").lowercase().filter { it.isLetterOrDigit() }.take(6).ifEmpty {
            mimeType.substringAfter('/', "bin").filter { it.isLetterOrDigit() }.take(6)
        }
        val dest = File(blobsDir, "$hash.$ext")
        if (!dest.isFile || dest.length() != source.length()) {
            source.copyTo(dest, overwrite = true)
        }
        onProgress(10, "Inspecting $displayName…")
        return analyzeLocalFile(dest, displayName, mimeType, hash, dest.length(), onProgress)
    }

    private suspend fun analyzeLocalFile(
        file: File,
        displayName: String,
        mimeType: String,
        sha256: String,
        sizeBytes: Long,
        onProgress: (percent: Int, stage: String) -> Unit,
    ): MediaAsset {
        val isVideo = mimeType.startsWith("video/") || videoExtRegex.containsMatchIn(displayName)
        if (sizeBytes <= 0L) {
            return MediaAsset(
                fileName = displayName,
                mimeType = mimeType,
                sizeBytes = sizeBytes,
                sha256 = sha256,
                localPath = file.absolutePath,
                isVideo = isVideo,
                error = "Empty file",
            )
        }
        return try {
            if (isVideo) {
                analyzeVideo(file, displayName, mimeType, sha256, sizeBytes, onProgress)
            } else {
                if (!mimeType.startsWith("image/") && !imageExtRegex.containsMatchIn(displayName)) {
                    error("Unsupported image type")
                }
                analyzeImage(file, displayName, mimeType, sha256, sizeBytes).also {
                    onProgress(100, "Ready")
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            MediaAsset(
                fileName = displayName,
                mimeType = mimeType,
                sizeBytes = sizeBytes,
                sha256 = sha256,
                localPath = file.absolutePath,
                isVideo = isVideo,
                error = e.message ?: "Cannot decode. Try another format.",
            )
        }
    }

    private fun analyzeImage(
        file: File,
        displayName: String,
        mimeType: String,
        sha256: String,
        sizeBytes: Long,
    ): MediaAsset {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        var w = opts.outWidth
        var h = opts.outHeight
        if (w <= 0 || h <= 0) error("Cannot decode image.")
        val exifOrientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        if (exifOrientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            exifOrientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            exifOrientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            exifOrientation == ExifInterface.ORIENTATION_TRANSVERSE
        ) {
            val tmp = w; w = h; h = tmp
        }
        return MediaAsset(
            fileName = displayName,
            mimeType = opts.outMimeType ?: mimeType,
            sizeBytes = sizeBytes,
            sha256 = sha256,
            localPath = file.absolutePath,
            isVideo = false,
            width = w,
            height = h,
        )
    }

    private suspend fun analyzeVideo(
        file: File,
        displayName: String,
        mimeType: String,
        sha256: String,
        sizeBytes: Long,
        onProgress: (percent: Int, stage: String) -> Unit,
    ): MediaAsset {
        val retriever = MediaMetadataRetriever()
        var videoCodec: String? = null
        var fps: Double? = null
        var audioTracks = 0
        val rows = mutableListOf<FrameReading>()
        val w: Int
        val h: Int
        val durationSec: Double
        val bitrateBps: Long?
        try {
            retriever.setDataSource(file.absolutePath)
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
            if (rotation == 90 || rotation == 270) {
                w = rawH; h = rawW
            } else {
                w = rawW; h = rawH
            }
            durationSec = durationMs / 1000.0
            if (w <= 0 || h <= 0 || durationSec <= 0.0 || !durationSec.isFinite()) {
                error("Unsupported or empty video.")
            }

            // Read codec / FPS / audio track count natively via MediaExtractor.
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file.absolutePath)
                for (t in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(t)
                    val trackMime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (trackMime.startsWith("video/") && videoCodec == null) {
                        videoCodec = trackMime.substringAfter('/')
                        fps = runCatching {
                            when {
                                fmt.containsKey(MediaFormat.KEY_FRAME_RATE) -> {
                                    fmt.getInteger(MediaFormat.KEY_FRAME_RATE).toDouble()
                                }
                                else -> null
                            }
                        }.getOrNull() ?: runCatching {
                            if (fmt.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                                fmt.getFloat(MediaFormat.KEY_FRAME_RATE).toDouble()
                            } else null
                        }.getOrNull()
                    } else if (trackMime.startsWith("audio/")) {
                        audioTracks++
                    }
                }
            } finally {
                extractor.release()
            }

            // Sample up to 96 frames matching the portable Check cadence.
            val count = max(2, min(96, ceil(durationSec * 4.0).toInt() + 1))
            val endMargin = min(0.05, durationSec / 4.0)
            var prevGray: IntArray? = null
            val pixels = IntArray(96 * 54)
            for (i in 0 until count) {
                currentCoroutineContext().ensureActive()
                val targetSec = ((durationSec - endMargin) * i) / (count - 1)
                val targetUs = (targetSec * 1_000_000.0).toLong().coerceAtLeast(0L)
                val rawFrame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(
                        targetUs,
                        MediaMetadataRetriever.OPTION_CLOSEST,
                        96,
                        54,
                    )
                } else {
                    retriever.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST)
                }
                if (rawFrame != null) {
                    val scaled = if (rawFrame.width == 96 && rawFrame.height == 54) rawFrame else {
                        Bitmap.createScaledBitmap(rawFrame, 96, 54, true).also { rawFrame.recycle() }
                    }
                    scaled.getPixels(pixels, 0, 96, 0, 0, 96, 54)
                    scaled.recycle()
                    val analysis = InspectionRules.analyzeFrameLuma(pixels, prevGray, targetSec)
                    prevGray = analysis.gray
                    rows += analysis.reading
                }
                val pct = (10 + (78.0 * (i + 1)) / count).roundToInt().coerceIn(10, 88)
                onProgress(pct, "Checking frames · ${i + 1}/$count")
            }
        } finally {
            retriever.release()
        }

        val peak = if (audioTracks > 0) {
            onProgress(92, "Checking audio peaks…")
            decodeAudioPeak(file)
        } else null
        onProgress(100, "Ready")

        return MediaAsset(
            fileName = displayName,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            sha256 = sha256,
            localPath = file.absolutePath,
            isVideo = true,
            width = w,
            height = h,
            durationSec = durationSec,
            peak = peak,
            videoCodec = videoCodec,
            fps = fps,
            bitrateBps = bitrateBps,
            audioTracks = audioTracks,
            rows = rows,
        )
    }

    /**
     * Streaming hardware audio decoder using MediaExtractor + MediaCodec.
     * Computes full-scale peak [0.0, 1.0] without loading the whole file into memory.
     */
    private suspend fun decodeAudioPeak(file: File): Double? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(file.absolutePath)
            var audioIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioIndex = i
                    format = fmt
                    break
                }
            }
            if (audioIndex < 0 || format == null) return null
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            extractor.selectTrack(audioIndex)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var maxAbs = 0
            var inputDone = false
            var outputDone = false
            val maxSamples = 48_000L * 2 * 600 // Up to 10 min stereo PCM scanned safely
            var scannedSamples = 0L

            while (!outputDone && scannedSamples < maxSamples) {
                currentCoroutineContext().ensureActive()
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx) ?: continue
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        outBuf.order(ByteOrder.LITTLE_ENDIAN)
                        while (outBuf.remaining() >= 2) {
                            val s = outBuf.short.toInt()
                            val a = abs(s)
                            if (a > maxAbs) maxAbs = a
                            scannedSamples++
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                    break
                }
            }
            (maxAbs / 32768.0).coerceIn(0.0, 1.0)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /**
     * Imports a user-picked image as a cover JPEG (orientation-aware, capped at 2048px).
     */
    fun importCustomCover(uri: Uri): File {
        val tmp = copyUriToTemp(uri, "cover")
        try {
            val bmp = decodeOrientedBitmap(tmp, 2048) ?: error("Cannot decode selected cover image.")
            val out = File(coversDir, "${UUID.randomUUID()}.jpg")
            try {
                FileOutputStream(out).use { fos ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 94, fos)
                }
                return out
            } finally {
                bmp.recycle()
            }
        } finally {
            tmp.delete()
        }
    }

    /**
     * Captures a cover JPEG or cropped image from the active asset.
     */
    fun captureFrameOrCrop(
        asset: MediaAsset,
        positionSec: Double,
        targetRatio: Double,
        zoom: Float,
    ): File {
        val sourceBitmap = if (asset.isVideo) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(asset.localPath)
                val us = (positionSec * 1_000_000.0).toLong().coerceAtLeast(0L)
                retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: error("Frame unavailable")
            } finally {
                retriever.release()
            }
        } else {
            decodeOrientedBitmap(File(asset.localPath)) ?: error("Image unavailable")
        }
        try {
            val w = sourceBitmap.width
            val h = sourceBitmap.height
            val r = if (targetRatio > 0.0) targetRatio else w.toDouble() / h.toDouble()
            val z = zoom.coerceIn(1f, 3f).toDouble()
            val sw = (min(w.toDouble(), h * r) / z).roundToInt().coerceIn(1, w)
            val sh = (sw / r).roundToInt().coerceIn(1, h)
            val sx = ((w - sw) / 2).coerceIn(0, w - sw)
            val sy = ((h - sh) / 2).coerceIn(0, h - sh)
            val cropped = Bitmap.createBitmap(sourceBitmap, sx, sy, sw, sh)
            val out = File(coversDir, "${UUID.randomUUID()}.jpg")
            FileOutputStream(out).use { fos ->
                cropped.compress(Bitmap.CompressFormat.JPEG, 94, fos)
            }
            if (cropped !== sourceBitmap) cropped.recycle()
            return out
        } finally {
            sourceBitmap.recycle()
        }
    }

    fun createSampleCarousel(): List<Pair<File, String>> {
        val result = mutableListOf<Pair<File, String>>()
        val specs = listOf(
            Triple("Sample 1.png", 1080 to 1350, Color.parseColor("#264E49")),
            Triple("Sample 2.png", 1080 to 1080, Color.parseColor("#33445D")),
        )
        specs.forEachIndexed { idx, (name, size, bg) ->
            val (w, h) = size
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(bg)
            val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C6FC72") }
            val cx = w / 2f
            val cy = h * 0.39f
            canvas.drawCircle(cx, cy, 240f, circlePaint)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#101418")
                textSize = 188f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val label = "0${idx + 1}"
            val baseline = cy - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(label, cx, baseline, textPaint)

            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#F5F8FA")
                textSize = 42f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("HiAi-Check · $w × $h", cx, h * 0.80f, subPaint)

            val out = File(tempDir, "sample_${idx + 1}_${System.currentTimeMillis()}.png")
            FileOutputStream(out).use { fos -> bmp.compress(Bitmap.CompressFormat.PNG, 100, fos) }
            bmp.recycle()
            result += out to name
        }
        return result
    }

    fun decodeOrientedBitmap(file: File, maxDim: Int = 2048): Bitmap? {
        if (!file.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            else -> return bmp
        }
        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
        if (rotated !== bmp) bmp.recycle()
        return rotated
    }

    fun loadThumbnail(asset: MediaAsset, maxDim: Int = 480): Bitmap? {
        val f = File(asset.localPath)
        if (!f.isFile) return null
        if (!asset.isVideo) return decodeOrientedBitmap(f, maxDim)
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(f.absolutePath)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, maxDim, maxDim)
            } else {
                retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } catch (_: Throwable) {
            null
        } finally {
            retriever.release()
        }
    }

    fun cleanupExportsDir(): File = File(context.cacheDir, "exports").apply {
        mkdirs()
        val cutoff = System.currentTimeMillis() - 60 * 60 * 1000L
        listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
    }

    fun readTextSmall(uri: Uri, maxBytes: Int = 1024 * 1024): String {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = input.readNBytes(maxBytes + 1)
            require(buf.size <= maxBytes) { "Choose a small full decode JSON report (<= 1 MiB)." }
            return String(buf, Charsets.UTF_8)
        } ?: error("Cannot read report file.")
    }
}
