package gg.hiai.check.core

import gg.hiai.check.model.Finding
import gg.hiai.check.model.FrameReading
import gg.hiai.check.model.FullReport
import gg.hiai.check.model.FullReportEvent
import gg.hiai.check.model.MEDIA_ALLOWED_IMAGE_TYPES
import gg.hiai.check.model.MEDIA_UPLOAD_MAX_BYTES
import gg.hiai.check.model.MediaAsset
import gg.hiai.check.model.MediaVersion
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

data class FrameAnalysis(
    val gray: IntArray,
    val reading: FrameReading,
)

object InspectionRules {
    /**
     * Exact parity with oss/video-check/src/inspect.ts frame().
     * pixelsArgb is Android Bitmap.getPixels() output (0xAARRGGBB).
     */
    fun analyzeFrameLuma(
        pixelsArgb: IntArray,
        previousGray: IntArray?,
        timeSec: Double,
    ): FrameAnalysis {
        val n = pixelsArgb.size
        if (n == 0) {
            return FrameAnalysis(
                gray = IntArray(0),
                reading = FrameReading(timeSec, 0.0, Double.POSITIVE_INFINITY, false),
            )
        }
        val gray = IntArray(n)
        var sum = 0L
        var diff = 0L
        var blacks = 0
        for (i in 0 until n) {
            val px = pixelsArgb[i]
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val value = (0.2126 * r + 0.7152 * g + 0.0722 * b).roundToInt().coerceIn(0, 255)
            gray[i] = value
            if (value < 14) blacks++
            sum += value
            if (previousGray != null && i < previousGray.size) {
                diff += abs(previousGray[i] - value)
            }
        }
        val change = if (previousGray != null) diff.toDouble() / n else Double.POSITIVE_INFINITY
        return FrameAnalysis(
            gray = gray,
            reading = FrameReading(
                timeSec = timeSec,
                light = sum.toDouble() / n,
                change = change,
                dark = blacks.toDouble() / n >= 0.98,
            ),
        )
    }

    /**
     * Exact parity with oss/video-check/src/inspect.ts issues() + model.ts findings().
     */
    fun computeFindings(version: MediaVersion, asset: MediaAsset): List<Finding> {
        if (asset.error != null) {
            return listOf(Finding("Decode error", asset.error))
        }
        val out = mutableListOf<Finding>()
        val targetRatio = version.effectiveRatio()
        val w = asset.width
        val h = asset.height

        if (w > 0 && h > 0 && targetRatio > 0.0 && abs((w.toDouble() / h.toDouble()) / targetRatio - 1.0) > 0.02) {
            out += Finding("Check framing", "Preview the centre crop or adjust your source.")
        }
        if (w > 0 && h > 0 && minOf(w, h) < 720) {
            out += Finding("Low resolution", "The shorter side is under 720 pixels.")
        }
        val peak = asset.peak
        if (peak != null && peak < 0.001) {
            out += Finding("Near silence", "Decoded audio peaks below −60 dBFS. Check if silence is intentional.")
        }
        if (peak != null && peak >= 0.999) {
            out += Finding("High audio peak", "Samples reach full scale. Listen for possible distortion.")
        }

        val rows = asset.rows
        var i = 0
        while (i < rows.size) {
            val first = i
            if (rows[i].dark) {
                while (i < rows.size && rows[i].dark) i++
                out += Finding(
                    label = "Near-black image",
                    detail = "${i - first} dark sample(s). Check transitions and fades.",
                    timeSec = rows[first].timeSec,
                )
            } else if (rows[i].change < 0.65) {
                while (i < rows.size && !rows[i].dark && rows[i].change < 0.65) i++
                val startIdx = maxOf(0, first - 1)
                if (i - first >= 3 && rows[i - 1].timeSec - rows[startIdx].timeSec >= 1.0) {
                    out += Finding(
                        label = "Possible still section",
                        detail = "Very little change across successive samples. Check for an unintended hold.",
                        timeSec = rows[startIdx].timeSec,
                    )
                }
            } else {
                i++
            }
        }

        val firstSlide = version.slides.firstOrNull()
        if (!asset.isVideo) {
            val dupIndex = version.slides.indexOfFirst { it.id != asset.id && it.sha256 == asset.sha256 }
            if (dupIndex >= 0) {
                out += Finding("Duplicate", "Same bytes as slide ${dupIndex + 1}. Check the order.")
            }
            if (firstSlide != null && (asset.width != firstSlide.width || asset.height != firstSlide.height)) {
                out += Finding("Different dimensions", "Match the first slide or check the crop.")
            }
            if (asset.mimeType !in MEDIA_ALLOWED_IMAGE_TYPES || asset.sizeBytes > MEDIA_UPLOAD_MAX_BYTES) {
                out += Finding(
                    "Check image compatibility",
                    "For the SDK image upload use JPEG, PNG, GIF or WebP up to 10 MiB.",
                )
            }
        } else {
            if (version.profile.contains("Reels") && asset.durationSec > 90.0) {
                out += Finding("Long cut", "Consider a shorter edit for the vertical feed.")
            }
            if (version.profile != "Original" && asset.mimeType != "video/mp4") {
                out += Finding("Check playback", "Consider an MP4 compatibility copy.")
            }
            for (idx in 1 until rows.size) {
                if (abs(rows[idx].light - rows[idx - 1].light) > 120.0) {
                    out += Finding("Brightness jump", "Check the cut or flash.", rows[idx].timeSec)
                }
            }
        }
        return out
    }

    /**
     * Parses a check.full/1 JSON report produced by `bun deep.ts`.
     */
    fun parseFullDecodeReport(
        rawJson: String,
        expectedSha256: String,
        durationSec: Double,
    ): FullReport {
        val data = JSONObject(rawJson)
        val schema = data.optString("schema")
        val sha = data.optString("sha256")
        val streams = data.optJSONArray("streams")
        val eventsArr = data.optJSONArray("events")
        val silencesArr = data.optJSONArray("silences")
        require(
            schema == "check.full/1" &&
                sha == expectedSha256 &&
                streams != null &&
                eventsArr != null &&
                silencesArr != null,
        ) { "Full report does not match this video." }

        var videoStream: JSONObject? = null
        var audioCount = 0
        for (idx in 0 until streams.length()) {
            val s = streams.optJSONObject(idx) ?: continue
            when (s.optString("codec_type")) {
                "video" -> if (videoStream == null) videoStream = s
                "audio" -> audioCount++
            }
        }
        requireNotNull(videoStream) { "Missing video track." }

        val format = data.optJSONObject("format")
        val lufs = if (data.has("integratedLUFS") && !data.isNull("integratedLUFS")) {
            data.get("integratedLUFS").toString()
        } else "—"
        val dbtp = if (data.has("truePeakDBTP") && !data.isNull("truePeakDBTP")) {
            data.get("truePeakDBTP").toString()
        } else "—"

        val summary = listOf(
            videoStream.optString("codec_name", "unknown"),
            "${videoStream.optString("avg_frame_rate", "?")} fps",
            "${format?.optString("bit_rate", "?") ?: "?"} bps",
            "$audioCount audio tracks",
            "$lufs LUFS",
            "$dbtp dBTP",
        ).joinToString(" · ")

        val combined = JSONArray()
        for (idx in 0 until eventsArr.length()) combined.put(eventsArr.get(idx))
        for (idx in 0 until silencesArr.length()) {
            val s = silencesArr.optJSONObject(idx) ?: continue
            combined.put(JSONObject().put("seconds", s.optDouble("start", -1.0)).put("kind", "Silence"))
        }

        val events = buildList {
            val limit = minOf(combined.length(), 750)
            for (idx in 0 until limit) {
                val item = combined.optJSONObject(idx) ?: continue
                val sec = item.optDouble("seconds", Double.NaN)
                if (sec.isFinite() && sec >= 0.0 && sec <= durationSec) {
                    add(FullReportEvent(sec, item.optString("kind", "Event")))
                }
            }
        }
        return FullReport(summary = summary, events = events)
    }
}
