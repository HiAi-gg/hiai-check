package gg.hiai.check.core

import gg.hiai.check.model.CopyFields
import gg.hiai.check.model.MediaAsset
import gg.hiai.check.model.MediaVersion
import gg.hiai.check.model.ModelJson
import gg.hiai.check.model.ReviewNote
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Streaming check/1 ZIP reader/writer strictly compatible with oss/video-check/src/pack.ts.
 * All entries use ZipEntry.STORED (method 0) so the web/CLI unpacker accepts them directly.
 */
object CheckArchive {
    const val LIMIT_BYTES = 512L * 1024L * 1024L
    const val MAX_SLIDES = 100
    const val MAX_ENTRIES = 106
    private val ALLOWED_ENTRY_REGEX = Regex(
        "^(media/\\d+\\.[a-z0-9]+|cover\\.jpg|report\\.json|manifest\\.json|copy\\.txt)$",
        RegexOption.IGNORE_CASE,
    )
    private val LANGUAGE_REGEX = Regex("^[a-z]{2,3}(-[a-z0-9]{2,8})*$", RegexOption.IGNORE_CASE)
    private val EXT_REGEX = Regex("\\.([a-z0-9]{1,6})$", RegexOption.IGNORE_CASE)

    fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(1024 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().toHex()
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    fun crc32(file: File): Long {
        val crc = CRC32()
        val buf = ByteArray(1024 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                crc.update(buf, 0, n)
            }
        }
        return crc.value
    }

    fun crc32(bytes: ByteArray): Long {
        val crc = CRC32()
        crc.update(bytes)
        return crc.value
    }

    /**
     * Writes a complete check/1 STORED ZIP to [out].
     */
    fun pack(
        version: MediaVersion,
        includeOriginals: Boolean,
        out: OutputStream,
        feedback: List<Pair<Int, String>>? = null,
    ) {
        val copy = version.currentCopy()
        val fileEntries = linkedMapOf<String, File>()
        val byteEntries = linkedMapOf<String, ByteArray>()
        val checksums = linkedMapOf<String, String>()
        val assetsArr = JSONArray()

        for ((index, slide) in version.slides.withIndex()) {
            val ext = EXT_REGEX.find(slide.fileName)?.groupValues?.get(1) ?: "bin"
            val entryPath = "media/${(index + 1).toString().padStart(3, '0')}.$ext"
            if (includeOriginals) {
                val f = File(slide.localPath)
                require(f.isFile) { "Missing local media file: ${slide.fileName}" }
                val actualHash = sha256Hex(f)
                require(actualHash == slide.sha256) { "Source changed: ${slide.fileName}" }
                fileEntries[entryPath] = f
                checksums[entryPath] = actualHash
            }
            assetsArr.put(
                JSONObject()
                    .put("path", entryPath)
                    .put("sha256", slide.sha256)
                    .put("bytes", slide.sizeBytes)
                    .put("mime", slide.mimeType)
                    .put("width", slide.width)
                    .put("height", slide.height)
                    .put("alt", copy.altBySlideId[slide.id].orEmpty()),
            )
        }

        val coverFile = version.coverPath?.let(::File)?.takeIf { it.isFile }
        if (coverFile != null) {
            fileEntries["cover.jpg"] = coverFile
            checksums["cover.jpg"] = sha256Hex(coverFile)
        }

        val copyBytes = ModelJson.textCopy(version).toByteArray(Charsets.UTF_8)
        byteEntries["copy.txt"] = copyBytes
        checksums["copy.txt"] = sha256Hex(copyBytes)

        val reportBytes = ModelJson.buildReportJson(version).toByteArray(Charsets.UTF_8)
        byteEntries["report.json"] = reportBytes
        checksums["report.json"] = sha256Hex(reportBytes)

        val checksumObj = JSONObject()
        for ((k, v) in checksums) checksumObj.put(k, v)

        val manifestObj = JSONObject()
            .put("schema", "check/1")
            .put("version", version.id)
            .put("profile", version.profile)
            .put("custom", version.customRatio)
            .put("language", version.language)
            .put("title", copy.title)
            .put("description", copy.description)
            .put("tags", copy.tags)
            .put("comment", copy.comment)
            .put("assets", assetsArr)
            .put("checksums", checksumObj)
            .put("include", includeOriginals)

        if (!feedback.isNullOrEmpty()) {
            val fbArr = JSONArray()
            for ((slideNum, text) in feedback) {
                fbArr.put(JSONObject().put("slide", slideNum).put("text", text))
            }
            manifestObj.put("feedback", fbArr)
        }

        byteEntries["manifest.json"] = manifestObj.toString(2).toByteArray(Charsets.UTF_8)

        val totalSize = fileEntries.values.sumOf { it.length() } + byteEntries.values.sumOf { it.size.toLong() }
        require(totalSize <= (1L shl 31)) { "Use individual exports above 2 GiB." }

        ZipOutputStream(BufferedOutputStream(out)).use { zos ->
            val buf = ByteArray(1024 * 1024)
            for ((path, file) in fileEntries) {
                val entry = ZipEntry(path).apply {
                    method = ZipEntry.STORED
                    size = file.length()
                    compressedSize = file.length()
                    crc = crc32(file)
                }
                zos.putNextEntry(entry)
                FileInputStream(file).use { input ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        zos.write(buf, 0, n)
                    }
                }
                zos.closeEntry()
            }
            for ((path, data) in byteEntries) {
                val entry = ZipEntry(path).apply {
                    method = ZipEntry.STORED
                    size = data.size.toLong()
                    compressedSize = data.size.toLong()
                    crc = crc32(data)
                }
                zos.putNextEntry(entry)
                zos.write(data)
                zos.closeEntry()
            }
        }
    }

    /**
     * Unpacks a complete check/1 ZIP, validates every entry, and invokes [analyzeAsset] for each media item.
     */
    suspend fun unpack(
        zipFile: File,
        tempDir: File,
        analyzeAsset: suspend (file: File, displayName: String, mimeType: String) -> MediaAsset,
    ): MediaVersion {
        require(zipFile.length() <= LIMIT_BYTES) {
            "Restore packages up to 512 MiB. Choose the original files for larger projects."
        }
        tempDir.mkdirs()
        val seen = linkedSetOf<String>()
        var total = 0L

        ZipFile(zipFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val e = entries.nextElement()
                require(
                    e.method == ZipEntry.STORED &&
                        !seen.contains(e.name) &&
                        seen.size <= MAX_ENTRIES &&
                        ALLOWED_ENTRY_REGEX.matches(e.name),
                ) { "Unsupported ZIP entry: ${e.name}" }
                total += e.size.coerceAtLeast(0L)
                require(total <= LIMIT_BYTES) { "ZIP exceeds 512 MiB limit." }
                seen.add(e.name)
            }

            val manifestEntry = zip.getEntry("manifest.json")
                ?: throw IllegalArgumentException("Missing manifest")
            require(manifestEntry.size <= (1L shl 20)) { "Manifest too large" }
            val manifestBytes = zip.getInputStream(manifestEntry).use { it.readBytes() }
            val manifest = JSONObject(String(manifestBytes, Charsets.UTF_8))

            val schema = manifest.optString("schema")
            val include = manifest.optBoolean("include", false)
            val assetsArr = manifest.optJSONArray("assets")
            val language = manifest.optString("language")
            require(
                schema == "check/1" &&
                    include &&
                    assetsArr != null &&
                    assetsArr.length() in 1..MAX_SLIDES &&
                    LANGUAGE_REGEX.matches(language),
            ) { "Expected a complete Check package" }

            val checksums = manifest.optJSONObject("checksums")
                ?: throw IllegalArgumentException("Missing checksums")

            val extracted = linkedMapOf<String, File>()
            val buf = ByteArray(1024 * 1024)
            for (name in seen) {
                if (name == "manifest.json") continue
                val entry = zip.getEntry(name) ?: throw IllegalArgumentException("Missing entry: $name")
                val target = File(tempDir, name.replace('/', '_'))
                FileOutputStream(target).use { out ->
                    zip.getInputStream(entry).use { input ->
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                        }
                    }
                }
                val expectedHash = checksums.optString(name)
                val actualHash = sha256Hex(target)
                require(expectedHash.isNotEmpty() && actualHash == expectedHash) {
                    "Checksum mismatch for $name"
                }
                extracted[name] = target
            }

            val slides = mutableListOf<MediaAsset>()
            val altMap = linkedMapOf<String, String>()
            for (i in 0 until assetsArr.length()) {
                val a = assetsArr.getJSONObject(i)
                val path = a.getString("path")
                val expectedSha = a.getString("sha256")
                val expectedBytes = a.getLong("bytes")
                val mime = a.optString("mime", "application/octet-stream")
                val file = extracted[path]
                require(
                    file != null &&
                        path.startsWith("media/") &&
                        file.length() == expectedBytes &&
                        checksums.optString(path) == expectedSha,
                ) { "Media mismatch for $path" }
                val asset = analyzeAsset(file, path.substringAfter('/'), mime)
                require(asset.error == null && asset.sha256 == expectedSha) {
                    "Media mismatch for $path"
                }
                slides += asset
                altMap[asset.id] = a.optString("alt", "")
            }

            val coverPath = extracted["cover.jpg"]?.absolutePath
            val notes = mutableListOf<ReviewNote>()
            val fbArr = manifest.optJSONArray("feedback")
            if (fbArr != null) {
                for (i in 0 until fbArr.length()) {
                    val item = fbArr.optJSONObject(i) ?: continue
                    val slideIdx = (item.optInt("slide", 1) - 1).coerceIn(0, slides.lastIndex)
                    notes += ReviewNote(
                        id = UUID.randomUUID().toString(),
                        slideId = slides[slideIdx].id,
                        author = "Agent",
                        text = item.optString("text", ""),
                        shared = true,
                        done = false,
                    )
                }
            }

            val copy = CopyFields(
                title = manifest.optString("title", ""),
                description = manifest.optString("description", ""),
                tags = manifest.optString("tags", ""),
                comment = manifest.optString("comment", ""),
                altBySlideId = altMap,
            )
            return MediaVersion(
                id = UUID.randomUUID().toString(),
                slides = slides,
                language = language,
                copyByLang = mapOf(language to copy),
                profile = manifest.optString("profile", "Original").ifEmpty { "Original" },
                customRatio = manifest.optDouble("custom", 1.0),
                notes = notes,
                coverPath = coverPath,
            )
        }
    }

    private fun ByteArray.toHex(): String {
        val chars = CharArray(size * 2)
        val digits = "0123456789abcdef"
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            chars[i * 2] = digits[v ushr 4]
            chars[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(chars)
    }
}
