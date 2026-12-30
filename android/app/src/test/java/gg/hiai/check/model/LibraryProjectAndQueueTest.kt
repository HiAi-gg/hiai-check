package gg.hiai.check.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryProjectAndQueueTest {
    private fun sampleSeries(
        id: String,
        name: String,
        project: String,
        updatedAtMs: Long,
        isVideo: Boolean,
        status: String = "New",
    ): MediaSeries {
        val asset = MediaAsset(
            id = "a-$id",
            fileName = if (isVideo) "$name.mp4" else "$name.png",
            mimeType = if (isVideo) "video/mp4" else "image/png",
            sizeBytes = 1000L,
            sha256 = "hash-$id",
            localPath = "/data/$id",
            isVideo = isVideo,
            width = 1080,
            height = 1920,
        )
        return MediaSeries(
            id = id,
            name = name,
            versions = listOf(MediaVersion(slides = listOf(asset), status = status)),
            updatedAtMs = updatedAtMs,
            project = project,
        )
    }

    @Test
    fun `encode and decode library snapshot preserves projects and handles legacy json`() {
        val s1 = sampleSeries("1", "Reel A", "Client Alpha", 100L, isVideo = true)
        val s2 = sampleSeries("2", "Carousel B", "", 200L, isVideo = false)
        val encoded = ModelJson.encodeLibrary(listOf(s1, s2), listOf("Client Alpha", "Empty Campaign"))
        val decoded = ModelJson.decodeLibrarySnapshot(encoded)

        assertEquals(2, decoded.items.size)
        assertEquals("Client Alpha", decoded.items[0].project)
        assertEquals("", decoded.items[1].project)
        assertEquals(listOf("Client Alpha", "Empty Campaign"), decoded.projects)

        // Legacy index.json without "projects" or "project" field must still decode cleanly.
        val legacy = """{"schema":"hiai-check.library/1","items":[{"id":"x","name":"Old","activeIndex":0,"revision":1,"versions":[{"id":"v1","slides":[{"id":"a1","fileName":"old.png","mimeType":"image/png","sizeBytes":10,"sha256":"abc","localPath":"/x","isVideo":false,"width":1080,"height":1080,"durationSec":0,"audioTracks":0,"rows":[]}],"language":"en","copy":{"en":{"title":"","description":"","tags":"","comment":"","alt":{}}},"profile":"Original","custom":1,"notes":[],"status":"New","rights":"Unverified","position":0}]}]}"""
        val legacySnap = ModelJson.decodeLibrarySnapshot(legacy)
        assertEquals(1, legacySnap.items.size)
        assertEquals("", legacySnap.items[0].project)
        assertTrue(legacySnap.projects.isEmpty())
    }

    @Test
    fun `sortItems and groupByProject organize videos and carousels deterministically`() {
        val s1 = sampleSeries("1", "Zebra", "Beta", 100L, isVideo = false, status = "Accepted")
        val s2 = sampleSeries("2", "Alpha", "", 300L, isVideo = true, status = "New")
        val s3 = sampleSeries("3", "Middle", "Alpha", 200L, isVideo = true, status = "Reviewed")
        val items = listOf(s1, s2, s3)

        assertEquals(listOf("Middle", "Zebra", "Alpha"), LibraryOrganizer.sortItems(items, LibrarySort.PROJECT).map { it.name })
        assertEquals(listOf("Alpha", "Middle", "Zebra"), LibraryOrganizer.sortItems(items, LibrarySort.NEWEST).map { it.name })
        assertEquals(listOf("Alpha", "Middle", "Zebra"), LibraryOrganizer.sortItems(items, LibrarySort.NAME).map { it.name })
        assertEquals(listOf("Alpha", "Middle", "Zebra"), LibraryOrganizer.sortItems(items, LibrarySort.STATUS).map { it.name })
        assertEquals(listOf("Alpha", "Middle", "Zebra"), LibraryOrganizer.sortItems(items, LibrarySort.TYPE).map { it.name })

        val grouped = LibraryOrganizer.groupByProject(items)
        assertEquals(listOf("Alpha", "Beta", ""), grouped.map { it.first })
        assertEquals(1, grouped[0].second.size)
        assertEquals(1, grouped[1].second.size)
        assertEquals(1, grouped[2].second.size)
    }

    @Test
    fun `normalizeProjectName trims and collapses whitespace`() {
        assertEquals("Spring Campaign", LibraryOrganizer.normalizeProjectName("  Spring   Campaign  "))
        assertEquals("", LibraryOrganizer.normalizeProjectName("   "))
    }
}
