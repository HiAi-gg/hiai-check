package gg.hiai.check.data

import android.content.Context
import gg.hiai.check.model.LibrarySnapshot
import gg.hiai.check.model.MediaSeries
import gg.hiai.check.model.ModelJson
import java.io.File

class LibraryRepository(context: Context) {
    private val dir = File(context.filesDir, "library").apply { mkdirs() }
    private val indexFile = File(dir, "index.json")
    private val blobsDir = File(dir, "blobs").apply { mkdirs() }
    private val coversDir = File(dir, "covers").apply { mkdirs() }

    @Synchronized
    fun loadSnapshot(): LibrarySnapshot {
        if (!indexFile.isFile) return LibrarySnapshot(emptyList(), emptyList())
        return runCatching {
            ModelJson.decodeLibrarySnapshot(indexFile.readText(Charsets.UTF_8))
        }.getOrDefault(LibrarySnapshot(emptyList(), emptyList()))
    }

    @Synchronized
    fun load(): List<MediaSeries> = loadSnapshot().items

    @Synchronized
    fun save(items: List<MediaSeries>, projects: List<String> = emptyList()) {
        val tmp = File(dir, "index.json.tmp")
        tmp.writeText(ModelJson.encodeLibrary(items, projects), Charsets.UTF_8)
        if (!tmp.renameTo(indexFile)) {
            indexFile.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
            tmp.delete()
        }
    }

    @Synchronized
    fun pruneOrphanedFiles(items: List<MediaSeries>) {
        val referenced = mutableSetOf<String>()
        for (s in items) {
            for (v in s.versions) {
                v.coverPath?.let { referenced += File(it).canonicalPath }
                for (a in v.slides) referenced += File(a.localPath).canonicalPath
            }
        }
        blobsDir.listFiles()?.forEach { f ->
            if (f.isFile && runCatching { f.canonicalPath }.getOrNull() !in referenced) f.delete()
        }
        coversDir.listFiles()?.forEach { f ->
            if (f.isFile && runCatching { f.canonicalPath }.getOrNull() !in referenced) f.delete()
        }
    }
}
