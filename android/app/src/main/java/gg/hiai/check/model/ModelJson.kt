package gg.hiai.check.model

import gg.hiai.check.core.InspectionRules
import org.json.JSONArray
import org.json.JSONObject

object ModelJson {
    fun encodeLibrary(items: List<MediaSeries>, projects: List<String> = emptyList()): String {
        val arr = JSONArray()
        for (s in items) arr.put(encodeSeries(s))
        val projArr = JSONArray()
        for (p in LibraryOrganizer.allProjects(items, projects)) projArr.put(p)
        return JSONObject()
            .put("schema", "hiai-check.library/1")
            .put("projects", projArr)
            .put("items", arr)
            .toString()
    }

    fun decodeLibrary(raw: String): List<MediaSeries> = decodeLibrarySnapshot(raw).items

    fun decodeLibrarySnapshot(raw: String): LibrarySnapshot {
        val root = JSONObject(raw)
        val arr = root.optJSONArray("items") ?: return LibrarySnapshot(emptyList(), emptyList())
        val items = buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                runCatching { decodeSeries(obj) }.getOrNull()?.let { add(it) }
            }
        }
        val projArr = root.optJSONArray("projects")
        val explicit = buildList {
            if (projArr != null) {
                for (i in 0 until projArr.length()) {
                    val p = projArr.optString(i, "")
                    if (p.isNotBlank()) add(p)
                }
            }
        }
        return LibrarySnapshot(
            items = items,
            projects = LibraryOrganizer.allProjects(items, explicit),
        )
    }

    fun encodeSeries(s: MediaSeries): JSONObject {
        val versions = JSONArray()
        for (v in s.versions) versions.put(encodeVersion(v))
        return JSONObject()
            .put("id", s.id)
            .put("name", s.name)
            .put("activeIndex", s.activeIndex)
            .put("revision", s.revision)
            .put("updatedAtMs", s.updatedAtMs)
            .put("project", s.project)
            .put("versions", versions)
    }

    fun decodeSeries(o: JSONObject): MediaSeries {
        val versionsArr = o.getJSONArray("versions")
        val versions = buildList {
            for (i in 0 until versionsArr.length()) add(decodeVersion(versionsArr.getJSONObject(i)))
        }
        val active = o.optInt("activeIndex", 0).coerceIn(0, (versions.size - 1).coerceAtLeast(0))
        return MediaSeries(
            id = o.getString("id"),
            name = o.getString("name"),
            versions = versions,
            activeIndex = active,
            revision = o.optInt("revision", 0),
            updatedAtMs = o.optLong("updatedAtMs", 0L),
            project = LibraryOrganizer.normalizeProjectName(o.optString("project", "")),
        )
    }

    fun encodeVersion(v: MediaVersion): JSONObject {
        val slides = JSONArray()
        for (a in v.slides) slides.put(encodeAsset(a))
        val copyObj = JSONObject()
        for ((lang, c) in v.copyByLang) {
            val altObj = JSONObject()
            for ((k, valStr) in c.altBySlideId) altObj.put(k, valStr)
            copyObj.put(
                lang,
                JSONObject()
                    .put("title", c.title)
                    .put("description", c.description)
                    .put("tags", c.tags)
                    .put("comment", c.comment)
                    .put("alt", altObj),
            )
        }
        val notes = JSONArray()
        for (n in v.notes) {
            val no = JSONObject()
                .put("id", n.id)
                .put("slide", n.slideId)
                .put("author", n.author)
                .put("text", n.text)
                .put("done", n.done)
                .put("shared", n.shared)
            if (n.atSec != null) no.put("at", n.atSec)
            if (n.endSec != null) no.put("end", n.endSec)
            notes.put(no)
        }
        return JSONObject()
            .put("id", v.id)
            .put("slides", slides)
            .put("language", v.language)
            .put("copy", copyObj)
            .put("profile", v.profile)
            .put("custom", v.customRatio)
            .put("notes", notes)
            .put("status", v.status)
            .put("rights", v.rights)
            .put("position", v.positionSec)
            .apply {
                if (v.coverPath != null) put("coverPath", v.coverPath)
                if (v.reviewedIso != null) put("reviewed", v.reviewedIso)
            }
    }

    fun decodeVersion(o: JSONObject): MediaVersion {
        val slidesArr = o.getJSONArray("slides")
        val slides = buildList {
            for (i in 0 until slidesArr.length()) add(decodeAsset(slidesArr.getJSONObject(i)))
        }
        val copyObj = o.optJSONObject("copy") ?: JSONObject()
        val copyMap = linkedMapOf<String, CopyFields>()
        for (lang in copyObj.keys()) {
            val c = copyObj.getJSONObject(lang)
            val altObj = c.optJSONObject("alt") ?: JSONObject()
            val altMap = linkedMapOf<String, String>()
            for (id in altObj.keys()) altMap[id] = altObj.optString(id, "")
            copyMap[lang] = CopyFields(
                title = c.optString("title", ""),
                description = c.optString("description", ""),
                tags = c.optString("tags", ""),
                comment = c.optString("comment", ""),
                altBySlideId = altMap,
            )
        }
        val lang = o.optString("language", "en")
        if (lang !in copyMap) copyMap[lang] = CopyFields()
        val notesArr = o.optJSONArray("notes") ?: JSONArray()
        val notes = buildList {
            for (i in 0 until notesArr.length()) {
                val n = notesArr.getJSONObject(i)
                add(
                    ReviewNote(
                        id = n.getString("id"),
                        slideId = n.getString("slide"),
                        author = n.optString("author", "You"),
                        text = n.getString("text"),
                        atSec = if (n.has("at") && !n.isNull("at")) n.getDouble("at") else null,
                        endSec = if (n.has("end") && !n.isNull("end")) n.getDouble("end") else null,
                        done = n.optBoolean("done", false),
                        shared = n.optBoolean("shared", false),
                    ),
                )
            }
        }
        return MediaVersion(
            id = o.getString("id"),
            slides = slides,
            language = lang,
            copyByLang = copyMap,
            profile = o.optString("profile", "Original"),
            customRatio = o.optDouble("custom", 1.0),
            notes = notes,
            status = o.optString("status", "New"),
            rights = o.optString("rights", "Unverified"),
            coverPath = if (o.has("coverPath") && !o.isNull("coverPath")) o.getString("coverPath") else null,
            positionSec = o.optDouble("position", 0.0),
            reviewedIso = if (o.has("reviewed") && !o.isNull("reviewed")) o.getString("reviewed") else null,
        )
    }

    private fun encodeAsset(a: MediaAsset): JSONObject {
        val rowsArr = JSONArray()
        for (r in a.rows) {
            val change = if (r.change.isInfinite()) -1.0 else r.change
            rowsArr.put(
                JSONObject()
                    .put("time", r.timeSec)
                    .put("light", r.light)
                    .put("change", change)
                    .put("dark", r.dark),
            )
        }
        return JSONObject()
            .put("id", a.id)
            .put("fileName", a.fileName)
            .put("mimeType", a.mimeType)
            .put("sizeBytes", a.sizeBytes)
            .put("sha256", a.sha256)
            .put("localPath", a.localPath)
            .put("isVideo", a.isVideo)
            .put("width", a.width)
            .put("height", a.height)
            .put("durationSec", a.durationSec)
            .put("audioTracks", a.audioTracks)
            .put("rows", rowsArr)
            .apply {
                if (a.peak != null) put("peak", a.peak)
                if (a.videoCodec != null) put("videoCodec", a.videoCodec)
                if (a.fps != null) put("fps", a.fps)
                if (a.bitrateBps != null) put("bitrateBps", a.bitrateBps)
                if (a.error != null) put("error", a.error)
                if (a.full != null) {
                    val events = JSONArray()
                    for (ev in a.full.events) {
                        events.put(JSONObject().put("time", ev.timeSec).put("label", ev.label))
                    }
                    put("full", JSONObject().put("summary", a.full.summary).put("events", events))
                }
            }
    }

    private fun decodeAsset(o: JSONObject): MediaAsset {
        val rowsArr = o.optJSONArray("rows") ?: JSONArray()
        val rows = buildList {
            for (i in 0 until rowsArr.length()) {
                val r = rowsArr.getJSONObject(i)
                val rawChange = r.optDouble("change", -1.0)
                add(
                    FrameReading(
                        timeSec = r.optDouble("time", 0.0),
                        light = r.optDouble("light", 0.0),
                        change = if (rawChange < 0.0) Double.POSITIVE_INFINITY else rawChange,
                        dark = r.optBoolean("dark", false),
                    ),
                )
            }
        }
        val full = o.optJSONObject("full")?.let { f ->
            val evArr = f.optJSONArray("events") ?: JSONArray()
            val events = buildList {
                for (i in 0 until evArr.length()) {
                    val ev = evArr.getJSONObject(i)
                    add(FullReportEvent(ev.optDouble("time", 0.0), ev.optString("label", "")))
                }
            }
            FullReport(f.optString("summary", ""), events)
        }
        return MediaAsset(
            id = o.getString("id"),
            fileName = o.getString("fileName"),
            mimeType = o.optString("mimeType", "application/octet-stream"),
            sizeBytes = o.optLong("sizeBytes", 0L),
            sha256 = o.getString("sha256"),
            localPath = o.getString("localPath"),
            isVideo = o.optBoolean("isVideo", false),
            width = o.optInt("width", 0),
            height = o.optInt("height", 0),
            durationSec = o.optDouble("durationSec", 0.0),
            peak = if (o.has("peak") && !o.isNull("peak")) o.getDouble("peak") else null,
            videoCodec = if (o.has("videoCodec") && !o.isNull("videoCodec")) o.getString("videoCodec") else null,
            fps = if (o.has("fps") && !o.isNull("fps")) o.getDouble("fps") else null,
            bitrateBps = if (o.has("bitrateBps") && !o.isNull("bitrateBps")) o.getLong("bitrateBps") else null,
            audioTracks = o.optInt("audioTracks", 0),
            rows = rows,
            error = if (o.has("error") && !o.isNull("error")) o.getString("error") else null,
            full = full,
        )
    }

    fun textCopy(v: MediaVersion): String {
        val c = v.currentCopy()
        return buildList {
            add(c.title)
            add(c.description)
            add(c.tags)
            add(c.comment)
            for (s in v.slides) add(c.altBySlideId[s.id].orEmpty())
        }.joinToString("\n\n")
    }

    fun buildReportJson(v: MediaVersion): String {
        val slidesArr = JSONArray()
        for ((i, a) in v.slides.withIndex()) {
            val rowsArr = JSONArray()
            for (r in a.rows) {
                val obj = JSONObject()
                    .put("time", r.timeSec)
                    .put("light", r.light)
                    .put("dark", r.dark)
                if (r.change.isFinite()) obj.put("change", r.change) else obj.put("change", JSONObject.NULL)
                rowsArr.put(obj)
            }
            val findingsArr = JSONArray()
            for (f in InspectionRules.computeFindings(v, a)) {
                val fo = JSONObject().put("label", f.label).put("detail", f.detail)
                if (f.timeSec != null) fo.put("time", f.timeSec)
                findingsArr.put(fo)
            }
            val unchecked = JSONArray()
            if (a.isVideo) {
                if (a.full == null) {
                    unchecked.put("full decode")
                    unchecked.put("LUFS")
                    if (a.videoCodec == null) unchecked.put("codecs")
                    if (a.fps == null) unchecked.put("fps")
                }
                if (a.peak == null) unchecked.put("audio")
            } else {
                unchecked.put("OCR")
                unchecked.put("subject placement")
            }
            val slideObj = JSONObject()
                .put("slide", i + 1)
                .put("sha256", a.sha256)
                .put("bytes", a.sizeBytes)
                .put("type", a.mimeType)
                .put("w", a.width)
                .put("h", a.height)
                .put("duration", a.durationSec)
                .put("peak", a.peak ?: JSONObject.NULL)
                .put("rows", rowsArr)
                .put("findings", findingsArr)
                .put("unchecked", unchecked)
            if (a.full != null) {
                val evArr = JSONArray()
                for (ev in a.full.events) {
                    evArr.put(JSONObject().put("time", ev.timeSec).put("label", ev.label))
                }
                slideObj.put("full", JSONObject().put("summary", a.full.summary).put("events", evArr))
            }
            slidesArr.put(slideObj)
        }
        return JSONObject()
            .put("schema", "check.report/1")
            .put("version", v.id)
            .put("profile", v.profile)
            .put("ratio", v.effectiveRatio())
            .put("mode", "quick")
            .put("slides", slidesArr)
            .toString(2)
    }

    fun buildSharedNotesJson(v: MediaVersion): String {
        val arr = JSONArray()
        for (n in v.notes) {
            if (!n.shared) continue
            val slideIdx = v.slides.indexOfFirst { it.id == n.slideId }
            val obj = JSONObject()
                .put("version", v.id)
                .put("slide", if (slideIdx >= 0) slideIdx + 1 else 1)
                .put("text", n.text)
                .put("done", n.done)
            if (n.atSec != null) obj.put("at", n.atSec)
            if (n.endSec != null) obj.put("end", n.endSec)
            arr.put(obj)
        }
        return arr.toString(2)
    }
}
