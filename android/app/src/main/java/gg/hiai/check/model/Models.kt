package gg.hiai.check.model

import java.util.UUID

object FramingProfiles {
    val ratios: LinkedHashMap<String, Double> = linkedMapOf(
        "Original" to 0.0,
        "Instagram Reels · 9:16" to 9.0 / 16.0,
        "YouTube · 16:9" to 16.0 / 9.0,
        "Instagram portrait · 4:5" to 0.8,
        "TikTok · 9:16" to 9.0 / 16.0,
        "Square · 1:1" to 1.0,
        "Grid · 3:4" to 0.75,
        "Custom" to 0.0,
    )

    val names: List<String> get() = ratios.keys.toList()
}

data class FrameReading(
    val timeSec: Double,
    val light: Double,
    val change: Double,
    val dark: Boolean,
)

data class Finding(
    val label: String,
    val detail: String,
    val timeSec: Double? = null,
)

data class FullReportEvent(
    val timeSec: Double,
    val label: String,
)

data class FullReport(
    val summary: String,
    val events: List<FullReportEvent>,
)

data class MediaAsset(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val localPath: String,
    val isVideo: Boolean,
    val width: Int = 0,
    val height: Int = 0,
    val durationSec: Double = 0.0,
    val peak: Double? = null,
    val videoCodec: String? = null,
    val fps: Double? = null,
    val bitrateBps: Long? = null,
    val audioTracks: Int = 0,
    val rows: List<FrameReading> = emptyList(),
    val error: String? = null,
    val full: FullReport? = null,
)

data class CopyFields(
    val title: String = "",
    val description: String = "",
    val tags: String = "",
    val comment: String = "",
    val altBySlideId: Map<String, String> = emptyMap(),
)

data class ReviewNote(
    val id: String = UUID.randomUUID().toString(),
    val slideId: String,
    val author: String = "You",
    val text: String,
    val atSec: Double? = null,
    val endSec: Double? = null,
    val done: Boolean = false,
    val shared: Boolean = false,
)

data class MediaVersion(
    val id: String = UUID.randomUUID().toString(),
    val slides: List<MediaAsset>,
    val language: String = "en",
    val copyByLang: Map<String, CopyFields> = mapOf("en" to CopyFields()),
    val profile: String = "Original",
    val customRatio: Double = 1.0,
    val notes: List<ReviewNote> = emptyList(),
    val status: String = "New",
    val rights: String = "Unverified",
    val coverPath: String? = null,
    val positionSec: Double = 0.0,
    val reviewedIso: String? = null,
) {
    fun currentCopy(): CopyFields = copyByLang[language] ?: CopyFields()

    fun effectiveRatio(): Double =
        if (profile == "Custom") customRatio.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        else FramingProfiles.ratios[profile] ?: 0.0

    fun derive(newSlides: List<MediaAsset>): MediaVersion {
        val keepIds = newSlides.map { it.id }.toSet()
        val copied = copyByLang.mapValues { (_, c) ->
            c.copy(altBySlideId = c.altBySlideId.filterKeys { it in keepIds })
        }
        return MediaVersion(
            slides = newSlides,
            language = language,
            copyByLang = copied.ifEmpty { mapOf(language to CopyFields()) },
            profile = profile,
            customRatio = customRatio,
            status = "New",
            rights = rights,
            coverPath = coverPath,
        )
    }
}

enum class LibrarySort(val label: String) {
    PROJECT("By project"),
    NEWEST("Newest"),
    NAME("Name"),
    STATUS("Status"),
    TYPE("Type"),
}

enum class QueueItemKind { VIDEO, PHOTO, CAROUSEL, ZIP }

enum class QueueItemStatus { QUEUED, CHECKING, DONE, ERROR, CANCELLED }

data class CheckQueueItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val kind: QueueItemKind,
    val project: String = "",
    val status: QueueItemStatus = QueueItemStatus.QUEUED,
    val progress: Int = 0,
    val stage: String = "Queued",
    val resultSeriesId: String? = null,
    val error: String? = null,
)

data class MediaSeries(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val versions: List<MediaVersion>,
    val activeIndex: Int = 0,
    val revision: Int = 0,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val project: String = "",
) {
    val activeVersion: MediaVersion
        get() = versions.getOrElse(activeIndex) { versions.first() }

    val isVideo: Boolean
        get() = activeVersion.slides.firstOrNull()?.isVideo == true
}

data class LibrarySnapshot(
    val items: List<MediaSeries>,
    val projects: List<String> = emptyList(),
)

object LibraryOrganizer {
    fun normalizeProjectName(raw: String): String = raw.trim().replace(Regex("\\s+"), " ").take(48)

    fun allProjects(items: List<MediaSeries>, explicit: List<String>): List<String> =
        (explicit + items.map { it.project })
            .map(::normalizeProjectName)
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .sortedWith(String.CASE_INSENSITIVE_ORDER)

    fun sortItems(items: List<MediaSeries>, sort: LibrarySort): List<MediaSeries> = when (sort) {
        LibrarySort.PROJECT -> items.sortedWith(
            compareBy<MediaSeries> { it.project.isEmpty() }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.project }
                .thenByDescending { it.updatedAtMs },
        )
        LibrarySort.NEWEST -> items.sortedByDescending { it.updatedAtMs }
        LibrarySort.NAME -> items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        LibrarySort.STATUS -> items.sortedWith(
            compareBy<MediaSeries> { ReviewStatuses.all.indexOf(it.activeVersion.status).let { idx -> if (idx < 0) 99 else idx } }
                .thenByDescending { it.updatedAtMs },
        )
        LibrarySort.TYPE -> items.sortedWith(
            compareBy<MediaSeries> { if (it.isVideo) 0 else 1 }
                .thenByDescending { it.updatedAtMs },
        )
    }

    fun groupByProject(items: List<MediaSeries>): List<Pair<String, List<MediaSeries>>> {
        val grouped = linkedMapOf<String, MutableList<MediaSeries>>()
        for (item in items) {
            val key = normalizeProjectName(item.project)
            grouped.getOrPut(key) { mutableListOf() }.add(item)
        }
        return grouped.entries
            .sortedWith(
                compareBy<Map.Entry<String, MutableList<MediaSeries>>> { it.key.isEmpty() }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.key },
            )
            .map { it.key to it.value }
    }
}

object ReviewStatuses {
    val all = listOf("New", "Reviewed", "Needs changes", "Accepted")
}

object RightsOptions {
    val all = listOf("Unverified", "Rights cleared", "Restricted")
}

val MEDIA_ALLOWED_IMAGE_TYPES = setOf("image/jpeg", "image/png", "image/gif", "image/webp")
const val MEDIA_UPLOAD_MAX_BYTES = 10L * 1024L * 1024L

fun formatTimestamp(seconds: Double): String {
    val safe = if (seconds.isFinite() && seconds >= 0.0) seconds else 0.0
    val mins = (safe / 60.0).toInt()
    val secs = safe % 60.0
    val wholeSecs = secs.toInt()
    val hundredths = ((secs - wholeSecs) * 100.0).toInt().coerceIn(0, 99)
    return "%d:%02d.%02d".format(mins, wholeSecs, hundredths)
}

fun formatMiB(bytes: Long): String = "%.2f MiB".format(bytes / 1048576.0)
