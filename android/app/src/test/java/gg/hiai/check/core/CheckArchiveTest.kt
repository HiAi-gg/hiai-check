package gg.hiai.check.core

import gg.hiai.check.model.CopyFields
import gg.hiai.check.model.MediaAsset
import gg.hiai.check.model.MediaVersion
import gg.hiai.check.model.ReviewNote
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class CheckArchiveTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `pack and unpack round-trips check_1 STORED zip and excludes private notes`() = runBlocking {
        val media1 = tempFolder.newFile("s1.png").apply { writeBytes(ByteArray(128) { it.toByte() }) }
        val media2 = tempFolder.newFile("s2.png").apply { writeBytes(ByteArray(256) { (255 - it).toByte() }) }
        val cover = tempFolder.newFile("cover.jpg").apply { writeBytes("fake-jpeg".toByteArray()) }

        val a1 = MediaAsset(
            id = "a1",
            fileName = "s1.png",
            mimeType = "image/png",
            sizeBytes = media1.length(),
            sha256 = CheckArchive.sha256Hex(media1),
            localPath = media1.absolutePath,
            isVideo = false,
            width = 1080,
            height = 1350,
        )
        val a2 = MediaAsset(
            id = "a2",
            fileName = "s2.png",
            mimeType = "image/png",
            sizeBytes = media2.length(),
            sha256 = CheckArchive.sha256Hex(media2),
            localPath = media2.absolutePath,
            isVideo = false,
            width = 1080,
            height = 1350,
        )
        val version = MediaVersion(
            slides = listOf(a1, a2),
            language = "en",
            copyByLang = mapOf(
                "en" to CopyFields(
                    title = "Launch deck",
                    description = "Two-slide review",
                    tags = "#hiai",
                    comment = "First comment",
                    altBySlideId = mapOf("a1" to "Slide one", "a2" to "Slide two"),
                ),
            ),
            profile = "Instagram portrait · 4:5",
            coverPath = cover.absolutePath,
            notes = listOf(
                ReviewNote(slideId = "a1", text = "SECRET PRIVATE NOTE", shared = false),
            ),
        )

        val zipFile = tempFolder.newFile("out.zip")
        FileOutputStream(zipFile).use { fos ->
            CheckArchive.pack(version, includeOriginals = true, out = fos, feedback = listOf(2 to "Check contrast"))
        }

        // Verify every ZIP entry uses ZipEntry.STORED (method 0) and private notes are absent.
        ZipFile(zipFile).use { zf ->
            val entries = zf.entries().toList()
            assertTrue(entries.all { it.method == ZipEntry.STORED })
            val manifestText = zf.getInputStream(zf.getEntry("manifest.json")).bufferedReader().readText()
            assertFalse(manifestText.contains("SECRET PRIVATE NOTE"))
            val manifest = JSONObject(manifestText)
            assertEquals("check/1", manifest.getString("schema"))
            assertTrue(manifest.getBoolean("include"))
        }

        val extractDir = tempFolder.newFolder("extract")
        val restored = CheckArchive.unpack(zipFile, extractDir) { file, name, mime ->
            MediaAsset(
                fileName = name,
                mimeType = mime,
                sizeBytes = file.length(),
                sha256 = CheckArchive.sha256Hex(file),
                localPath = file.absolutePath,
                isVideo = false,
                width = 1080,
                height = 1350,
            )
        }

        assertEquals(2, restored.slides.size)
        assertEquals("Launch deck", restored.currentCopy().title)
        assertEquals("Slide one", restored.currentCopy().altBySlideId[restored.slides[0].id])
        assertEquals("Slide two", restored.currentCopy().altBySlideId[restored.slides[1].id])
        assertEquals(1, restored.notes.size)
        assertEquals("Agent", restored.notes[0].author)
        assertEquals("Check contrast", restored.notes[0].text)
        assertTrue(restored.coverPath != null)
    }

    @Test
    fun `unpack rejects deflated entries`() = runBlocking {
        val badZip = tempFolder.newFile("deflated.zip")
        ZipOutputStream(FileOutputStream(badZip)).use { zos ->
            val entry = ZipEntry("manifest.json").apply { method = ZipEntry.DEFLATED }
            zos.putNextEntry(entry)
            zos.write("{}".toByteArray())
            zos.closeEntry()
        }
        val res = runCatching {
            CheckArchive.unpack(badZip, tempFolder.newFolder("ext2")) { f, n, m ->
                MediaAsset(
                    fileName = n,
                    mimeType = m,
                    sizeBytes = f.length(),
                    sha256 = "",
                    localPath = f.absolutePath,
                    isVideo = false,
                )
            }
        }
        assertTrue(res.isFailure)
    }
}
