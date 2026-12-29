package gg.hiai.check.core

import gg.hiai.check.model.FrameReading
import gg.hiai.check.model.MediaAsset
import gg.hiai.check.model.MediaVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InspectionRulesTest {
    private fun photo(
        id: String = "p1",
        hash: String = "aaa",
        w: Int = 1080,
        h: Int = 1350,
        mime: String = "image/jpeg",
        size: Long = 500_000L,
    ) = MediaAsset(
        id = id,
        fileName = "$id.jpg",
        mimeType = mime,
        sizeBytes = size,
        sha256 = hash,
        localPath = "/tmp/$id.jpg",
        isVideo = false,
        width = w,
        height = h,
    )

    @Test
    fun `analyzeFrameLuma detects dark and bright frames and frame delta`() {
        val darkPixels = IntArray(100) { 0xFF000000.toInt() }
        val first = InspectionRules.analyzeFrameLuma(darkPixels, null, 0.0)
        assertTrue(first.reading.dark)
        assertEquals(0.0, first.reading.light, 0.01)
        assertTrue(first.reading.change.isInfinite())

        val whitePixels = IntArray(100) { 0xFFFFFFFF.toInt() }
        val second = InspectionRules.analyzeFrameLuma(whitePixels, first.gray, 0.5)
        assertFalse(second.reading.dark)
        assertEquals(255.0, second.reading.light, 0.01)
        assertEquals(255.0, second.reading.change, 0.01)
    }

    @Test
    fun `computeFindings flags duplicate slides and mixed dimensions`() {
        val s1 = photo("p1", "hash1", 1080, 1350)
        val s2 = photo("p2", "hash1", 1080, 1080)
        val v = MediaVersion(slides = listOf(s1, s2))

        val f2 = InspectionRules.computeFindings(v, s2).map { it.label }
        assertTrue("Duplicate" in f2)
        assertTrue("Different dimensions" in f2)
    }

    @Test
    fun `computeFindings flags video framing, silence, high peak, dark, still and brightness jump`() {
        val rows = listOf(
            FrameReading(0.0, 2.0, Double.POSITIVE_INFINITY, true),
            FrameReading(0.5, 200.0, 198.0, false),
            FrameReading(1.0, 200.0, 0.1, false),
            FrameReading(1.6, 200.0, 0.1, false),
            FrameReading(2.2, 200.0, 0.1, false),
        )
        val clip = MediaAsset(
            id = "v1",
            fileName = "clip.webm",
            mimeType = "video/webm",
            sizeBytes = 10_000_000L,
            sha256 = "deadbeef",
            localPath = "/tmp/clip.webm",
            isVideo = true,
            width = 640,
            height = 360,
            durationSec = 95.0,
            peak = 0.0001,
            rows = rows,
        )
        val v = MediaVersion(slides = listOf(clip), profile = "Instagram Reels · 9:16")
        val labels = InspectionRules.computeFindings(v, clip).map { it.label }.toSet()

        assertTrue("Check framing" in labels)
        assertTrue("Low resolution" in labels)
        assertTrue("Near silence" in labels)
        assertTrue("Near-black image" in labels)
        assertTrue("Possible still section" in labels)
        assertTrue("Long cut" in labels)
        assertTrue("Check playback" in labels)
        assertTrue("Brightness jump" in labels)

        val loud = clip.copy(peak = 1.0)
        assertTrue(InspectionRules.computeFindings(v, loud).any { it.label == "High audio peak" })
    }

    @Test
    fun `parseFullDecodeReport validates schema and sha256`() {
        val json = """
            {
              "schema": "check.full/1",
              "sha256": "abc123",
              "format": { "bit_rate": "4500000" },
              "streams": [
                { "codec_type": "video", "codec_name": "h264", "avg_frame_rate": "30/1" },
                { "codec_type": "audio", "codec_name": "aac" }
              ],
              "events": [ { "seconds": 2.5, "kind": "Black" } ],
              "silences": [ { "start": 4.0 } ],
              "integratedLUFS": -16.2,
              "truePeakDBTP": -1.4
            }
        """.trimIndent()

        val report = InspectionRules.parseFullDecodeReport(json, "abc123", 10.0)
        assertTrue(report.summary.contains("h264"))
        assertTrue(report.summary.contains("-16.2 LUFS"))
        assertEquals(2, report.events.size)

        val bad = runCatching { InspectionRules.parseFullDecodeReport(json, "wrong", 10.0) }
        assertTrue(bad.isFailure)
    }
}
