package gg.hiai.check.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import gg.hiai.check.core.CheckArchive
import gg.hiai.check.core.InspectionRules
import gg.hiai.check.core.MediaAnalyzer
import gg.hiai.check.data.LibraryRepository
import gg.hiai.check.model.CopyFields
import gg.hiai.check.model.MediaAsset
import gg.hiai.check.model.MediaSeries
import gg.hiai.check.model.MediaVersion
import gg.hiai.check.model.ModelJson
import gg.hiai.check.model.ReviewNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

enum class ImportMode { ADD, VERSION, REPLACE, APPEND }

sealed class PendingExport {
    data class ZipPackage(val includeOriginals: Boolean) : PendingExport()
    data class SingleFile(val file: File, val mime: String, val displayName: String) : PendingExport()
    data class BytesPayload(val bytes: ByteArray, val mime: String, val displayName: String) : PendingExport()
}

data class CheckUiState(
    val ready: Boolean = false,
    val items: List<MediaSeries> = emptyList(),
    val selectedSeriesId: String? = null,
    val slideIndex: Int = 0,
    val comparePrevious: Boolean = false,
    val safeZone: Boolean = false,
    val cropPreview: Boolean = false,
    val zoom: Float = 1f,
    val loopVideo: Boolean = false,
    val playNext: Boolean = false,
    val inspectorTab: String = "Check",
    val query: String = "",
    val filter: String = "",
    val gridView: Boolean = false,
    val storageLabel: String = "On this device",
    val busyText: String? = null,
    val errorText: String? = null,
    val infoText: String? = null,
    val showHelp: Boolean = false,
    val showExport: Boolean = false,
    val includeOriginals: Boolean = true,
    val videoPositionSec: Double = 0.0,
) {
    val currentSeries: MediaSeries? get() = items.find { it.id == selectedSeriesId }
    val currentVersion: MediaVersion? get() = currentSeries?.activeVersion
    val currentAsset: MediaAsset? get() = currentVersion?.slides?.getOrNull(slideIndex)
    val previousVersion: MediaVersion?
        get() = currentSeries?.let { s ->
            if (comparePrevious && s.activeIndex > 0) s.versions.getOrNull(s.activeIndex - 1) else null
        }

    fun filteredItems(): List<MediaSeries> = items.filter { s ->
        val w = s.activeVersion
        val matchesFilter = when (filter) {
            "" -> true
            "Findings" -> w.slides.any { InspectionRules.computeFindings(w, it).isNotEmpty() }
            else -> w.status == filter
        }
        val q = query.trim().lowercase()
        val matchesQuery = q.isEmpty() || buildString {
            append(s.name).append(' ')
            w.copyByLang.values.forEach { c ->
                append(c.title).append(' ').append(c.description).append(' ').append(c.tags).append(' ')
            }
        }.lowercase().contains(q)
        matchesFilter && matchesQuery
    }
}

class CheckViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    val analyzer = MediaAnalyzer(appContext)
    private val repo = LibraryRepository(appContext)

    private val _state = MutableStateFlow(CheckUiState())
    val state: StateFlow<CheckUiState> = _state.asStateFlow()

    private var activeJob: Job? = null

    init {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { repo.load() }
            _state.update {
                it.copy(
                    ready = true,
                    items = loaded,
                    storageLabel = "On this device",
                )
            }
        }
    }

    fun dismissError() = _state.update { it.copy(errorText = null) }
    fun dismissInfo() = _state.update { it.copy(infoText = null) }
    fun setShowHelp(show: Boolean) = _state.update { it.copy(showHelp = show) }
    fun setShowExport(show: Boolean) = _state.update { it.copy(showExport = show) }
    fun setIncludeOriginals(value: Boolean) = _state.update { it.copy(includeOriginals = value) }
    fun setQuery(q: String) = _state.update { it.copy(query = q) }
    fun setFilter(f: String) = _state.update { it.copy(filter = f) }
    fun toggleGrid() = _state.update { it.copy(gridView = !it.gridView) }
    fun setInspectorTab(tab: String) = _state.update { it.copy(inspectorTab = tab) }
    fun setSafeZone(v: Boolean) = _state.update { it.copy(safeZone = v) }
    fun setCropPreview(v: Boolean) = _state.update { it.copy(cropPreview = v, zoom = if (!v) 1f else it.zoom) }
    fun setZoom(z: Float) = _state.update { it.copy(zoom = z.coerceIn(1f, 3f)) }
    fun setLoopVideo(v: Boolean) = _state.update { it.copy(loopVideo = v) }
    fun setPlayNext(v: Boolean) = _state.update { it.copy(playNext = v) }
    fun toggleCompare() = _state.update { it.copy(comparePrevious = !it.comparePrevious) }

    fun setVideoPosition(sec: Double) {
        _state.update { it.copy(videoPositionSec = sec.coerceAtLeast(0.0)) }
    }

    fun cancelBusy() {
        activeJob?.cancel()
        activeJob = null
        _state.update { it.copy(busyText = null) }
    }

    fun backToLibrary() {
        _state.update {
            it.copy(
                selectedSeriesId = null,
                slideIndex = 0,
                comparePrevious = false,
                cropPreview = false,
                zoom = 1f,
                errorText = null,
            )
        }
    }

    fun selectSeries(seriesId: String, versionIndex: Int? = null, slideIndex: Int = 0) {
        if (activeJob != null) return
        _state.update { st ->
            val target = st.items.find { it.id == seriesId } ?: return@update st
            val nextIdx = (versionIndex ?: target.activeIndex).coerceIn(0, target.versions.lastIndex)
            val updatedItems = if (target.activeIndex != nextIdx) {
                st.items.map {
                    if (it.id == seriesId) it.copy(activeIndex = nextIdx, revision = it.revision + 1) else it
                }
            } else st.items
            if (updatedItems !== st.items) persistAsync(updatedItems)
            st.copy(
                items = updatedItems,
                selectedSeriesId = seriesId,
                slideIndex = slideIndex.coerceIn(0, target.versions[nextIdx].slides.lastIndex.coerceAtLeast(0)),
                comparePrevious = false,
                cropPreview = false,
                zoom = 1f,
                inspectorTab = "Check",
                errorText = null,
                videoPositionSec = target.versions[nextIdx].positionSec,
            )
        }
    }

    fun selectSlide(index: Int) {
        _state.update { st ->
            val v = st.currentVersion ?: return@update st
            if (index !in v.slides.indices) return@update st
            st.copy(slideIndex = index, zoom = 1f, cropPreview = false)
        }
    }

    fun stepSlide(delta: Int) {
        val st = _state.value
        val s = st.currentSeries ?: return
        val v = s.activeVersion
        val next = st.slideIndex + delta
        if (next in v.slides.indices) {
            selectSlide(next)
        } else {
            val idx = st.items.indexOfFirst { it.id == s.id }
            val adj = st.items.getOrNull(idx + delta)
            if (adj != null) selectSeries(adj.id)
        }
    }

    fun importUris(uris: List<Uri>, mode: ImportMode = ImportMode.ADD) {
        if (activeJob != null || uris.isEmpty()) return
        if (uris.size > CheckArchive.MAX_SLIDES) {
            _state.update { it.copy(errorText = "Choose up to ${CheckArchive.MAX_SLIDES} files at a time.") }
            return
        }
        activeJob = viewModelScope.launch {
            _state.update { it.copy(busyText = "Preparing media…", errorText = null) }
            try {
                val createdVersions = mutableListOf<MediaVersion>()
                val photos = mutableListOf<MediaAsset>()
                withContext(Dispatchers.IO) {
                    for (uri in uris) {
                        ensureActive()
                        val displayName = analyzer.resolveDisplayName(uri)
                        val mime = analyzer.resolveMimeType(uri, displayName)
                        if (displayName.lowercase().endsWith(".zip") || mime == "application/zip") {
                            _state.update { it.copy(busyText = "Unpacking $displayName…") }
                            val tmpZip = analyzer.copyUriToTemp(uri, "pkg")
                            val extractDir = File(appContext.cacheDir, "unzip_${UUID.randomUUID()}")
                            try {
                                val restored = CheckArchive.unpack(tmpZip, extractDir) { file, name, entryMime ->
                                    analyzer.ingestAndAnalyzeFile(file, name, entryMime) { msg ->
                                        _state.update { it.copy(busyText = msg) }
                                    }
                                }
                                createdVersions += restored
                            } finally {
                                tmpZip.delete()
                                extractDir.deleteRecursively()
                            }
                        } else {
                            val asset = analyzer.ingestAndAnalyzeUri(uri) { msg ->
                                _state.update { it.copy(busyText = msg) }
                            }
                            if (asset.isVideo) createdVersions += MediaVersion(slides = listOf(asset))
                            else photos += asset
                        }
                    }
                    if (photos.isNotEmpty()) createdVersions += MediaVersion(slides = photos)
                }
                applyImportedVersions(createdVersions, mode)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(errorText = e.message ?: "Failed to read selected files.") }
            } finally {
                activeJob = null
                _state.update { it.copy(busyText = null) }
            }
        }
    }

    fun loadSampleCarousel() {
        if (activeJob != null) return
        activeJob = viewModelScope.launch {
            _state.update { it.copy(busyText = "Generating sample carousel…", errorText = null) }
            try {
                val version = withContext(Dispatchers.IO) {
                    val files = analyzer.createSampleCarousel()
                    try {
                        val assets = files.map { (file, name) ->
                            analyzer.ingestAndAnalyzeFile(file, name, "image/png") { msg ->
                                _state.update { it.copy(busyText = msg) }
                            }
                        }
                        MediaVersion(slides = assets)
                    } finally {
                        files.forEach { it.first.delete() }
                    }
                }
                applyImportedVersions(listOf(version), ImportMode.ADD)
            } catch (e: Throwable) {
                _state.update { it.copy(errorText = e.message ?: "Could not create sample carousel.") }
            } finally {
                activeJob = null
                _state.update { it.copy(busyText = null) }
            }
        }
    }

    private fun applyImportedVersions(next: List<MediaVersion>, mode: ImportMode) {
        if (next.isEmpty()) return
        _state.update { st ->
            val current = st.currentSeries
            val v = current?.activeVersion
            if (mode == ImportMode.ADD || current == null || v == null) {
                val added = next.map { MediaSeries(name = it.slides.first().fileName, versions = listOf(it)) }
                val updated = added.reversed() + st.items
                persistAsync(updated)
                val first = added.last()
                st.copy(
                    items = updated,
                    selectedSeriesId = first.id,
                    slideIndex = 0,
                    inspectorTab = "Check",
                    comparePrevious = false,
                    cropPreview = false,
                    zoom = 1f,
                )
            } else {
                if (next.size != 1) {
                    return@update st.copy(errorText = "Choose one video or one photo set.")
                }
                if (mode == ImportMode.VERSION) {
                    addVersionToCurrent(st, next.first(), 0)
                } else {
                    val currentAsset = v.slides.getOrNull(st.slideIndex)
                    if (next.first().slides.any { it.isVideo } || currentAsset?.isVideo == true) {
                        return@update st.copy(errorText = "Choose photos for a slide edit.")
                    }
                    val list = v.slides.toMutableList()
                    val at = if (mode == ImportMode.REPLACE) st.slideIndex else list.size
                    if (mode == ImportMode.REPLACE && at in list.indices) list.removeAt(at)
                    list.addAll(at.coerceAtMost(list.size), next.first().slides)
                    if (list.size > CheckArchive.MAX_SLIDES) {
                        return@update st.copy(errorText = "A carousel can contain at most 100 files.")
                    }
                    addVersionToCurrent(st, v.derive(list), at.coerceAtMost(list.lastIndex))
                }
            }
        }
    }

    private fun addVersionToCurrent(st: CheckUiState, next: MediaVersion, targetSlide: Int): CheckUiState {
        val current = st.currentSeries ?: return st
        val updatedSeries = current.copy(
            versions = current.versions + next,
            activeIndex = current.versions.size,
            revision = current.revision + 1,
            updatedAtMs = System.currentTimeMillis(),
        )
        val updatedItems = st.items.map { if (it.id == current.id) updatedSeries else it }
        persistAsync(updatedItems)
        return st.copy(
            items = updatedItems,
            slideIndex = targetSlide.coerceIn(0, next.slides.lastIndex.coerceAtLeast(0)),
            comparePrevious = false,
            cropPreview = false,
            zoom = 1f,
        )
    }

    fun moveSlide(toIndex: Int) {
        _state.update { st ->
            val v = st.currentVersion ?: return@update st
            if (toIndex !in v.slides.indices || toIndex == st.slideIndex) return@update st
            val list = v.slides.toMutableList()
            val moved = list.removeAt(st.slideIndex)
            list.add(toIndex, moved)
            addVersionToCurrent(st, v.derive(list), toIndex)
        }
    }

    fun captureCoverOrCrop(saveAsVersion: Boolean) {
        val st = _state.value
        val v = st.currentVersion ?: return
        val a = st.currentAsset ?: return
        if (activeJob != null) return
        activeJob = viewModelScope.launch {
            _state.update { it.copy(busyText = if (saveAsVersion) "Saving crop…" else "Capturing cover…") }
            try {
                val targetRatio = if (st.cropPreview) v.effectiveRatio() else 0.0
                val file = withContext(Dispatchers.IO) {
                    analyzer.captureFrameOrCrop(a, st.videoPositionSec, targetRatio, st.zoom)
                }
                if (saveAsVersion && !a.isVideo) {
                    val croppedAsset = withContext(Dispatchers.IO) {
                        analyzer.ingestAndAnalyzeFile(file, "crop.jpg", "image/jpeg") {}
                    }
                    file.delete()
                    _state.update { cur ->
                        val curV = cur.currentVersion ?: return@update cur
                        val list = curV.slides.toMutableList()
                        if (cur.slideIndex !in list.indices) return@update cur
                        list[cur.slideIndex] = croppedAsset
                        addVersionToCurrent(cur, curV.derive(list), cur.slideIndex)
                    }
                } else {
                    updateActiveVersion(markDirty = true) { it.copy(coverPath = file.absolutePath) }
                    _state.update { it.copy(infoText = "Cover saved.") }
                }
            } catch (e: Throwable) {
                _state.update { it.copy(errorText = e.message ?: "Could not capture frame.") }
            } finally {
                activeJob = null
                _state.update { it.copy(busyText = null) }
            }
        }
    }

    fun importFullReport(uri: Uri) {
        val a = _state.value.currentAsset ?: return
        if (!a.isVideo) return
        viewModelScope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    val text = analyzer.readTextSmall(uri)
                    InspectionRules.parseFullDecodeReport(text, a.sha256, a.durationSec)
                }
                updateActiveVersion(markDirty = false) { v ->
                    v.copy(
                        slides = v.slides.map { s -> if (s.id == a.id) s.copy(full = report) else s },
                    )
                }
                _state.update { it.copy(infoText = "Full decode report imported.") }
            } catch (e: Throwable) {
                _state.update { it.copy(errorText = e.message ?: "Invalid report JSON.") }
            }
        }
    }

    fun updateProfile(profile: String) {
        updateActiveVersion(markDirty = true) { it.copy(profile = profile) }
    }

    fun updateCustomRatio(raw: String) {
        val value = raw.toDoubleOrNull() ?: return
        if (value in 0.05..20.0) {
            updateActiveVersion(markDirty = true) { it.copy(customRatio = value) }
        }
    }

    fun updateRights(rights: String) {
        updateActiveVersion(markDirty = true) { it.copy(rights = rights) }
    }

    fun updateStatus(status: String) {
        updateActiveVersion(markDirty = false) { it.copy(status = status) }
    }

    fun saveVideoPlaybackPosition(sec: Double) {
        updateActiveVersion(markDirty = false) { it.copy(positionSec = sec.coerceAtLeast(0.0)) }
    }

    fun selectLanguage(lang: String) {
        updateActiveVersion(markDirty = true) { v ->
            val map = v.copyByLang.toMutableMap()
            if (lang !in map) map[lang] = CopyFields()
            v.copy(language = lang, copyByLang = map)
        }
    }

    fun addLanguage(raw: String) {
        val code = raw.trim()
        if (code.isEmpty()) return
        val tag = runCatching { Locale.forLanguageTag(code).toLanguageTag() }.getOrDefault("")
        if (tag.isEmpty() || tag == "und") {
            _state.update { it.copy(errorText = "Choose a valid locale code such as en or pt-BR.") }
            return
        }
        selectLanguage(tag)
    }

    fun updateCopy(transform: (CopyFields) -> CopyFields) {
        updateActiveVersion(markDirty = true) { v ->
            val updated = transform(v.currentCopy())
            val map = v.copyByLang.toMutableMap()
            map[v.language] = updated
            v.copy(copyByLang = map)
        }
    }

    fun addNote(text: String, atPlayhead: Boolean, endSecRaw: String, shared: Boolean) {
        val trimmed = text.trim()
        val st = _state.value
        val a = st.currentAsset ?: return
        if (trimmed.isEmpty()) return
        val at = if (atPlayhead && a.isVideo) st.videoPositionSec else null
        val endParsed = endSecRaw.toDoubleOrNull()
        val end = if (at != null && endParsed != null && endParsed > at) endParsed else null
        val note = ReviewNote(
            slideId = a.id,
            author = "You",
            text = trimmed,
            atSec = at,
            endSec = end,
            shared = shared,
        )
        updateActiveVersion(markDirty = false) { v -> v.copy(notes = v.notes + note) }
    }

    fun toggleNoteDone(noteId: String) {
        updateActiveVersion(markDirty = false) { v ->
            v.copy(notes = v.notes.map { if (it.id == noteId) it.copy(done = !it.done) else it })
        }
    }

    fun removeSeries(seriesId: String) {
        _state.update { st ->
            val updated = st.items.filterNot { it.id == seriesId }
            viewModelScope.launch(Dispatchers.IO) {
                repo.save(updated)
                repo.pruneOrphanedFiles(updated)
            }
            st.copy(
                items = updated,
                selectedSeriesId = if (st.selectedSeriesId == seriesId) null else st.selectedSeriesId,
                slideIndex = if (st.selectedSeriesId == seriesId) 0 else st.slideIndex,
            )
        }
    }

    fun writeExportToUri(destUri: Uri, payload: PendingExport) {
        val st = _state.value
        val v = st.currentVersion
        viewModelScope.launch {
            _state.update { it.copy(busyText = "Saving ${defaultFileName(payload)}…", showExport = false) }
            try {
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(destUri)?.use { out ->
                        when (payload) {
                            is PendingExport.ZipPackage -> {
                                requireNotNull(v) { "No active version to export." }
                                CheckArchive.pack(v, payload.includeOriginals, out)
                            }
                            is PendingExport.SingleFile -> {
                                payload.file.inputStream().use { it.copyTo(out) }
                            }
                            is PendingExport.BytesPayload -> {
                                out.write(payload.bytes)
                            }
                        }
                    } ?: error("Cannot write destination file.")
                }
                _state.update { it.copy(infoText = "Saved ${defaultFileName(payload)}.") }
            } catch (e: Throwable) {
                _state.update { it.copy(errorText = e.message ?: "Export failed.") }
            } finally {
                _state.update { it.copy(busyText = null) }
            }
        }
    }

    suspend fun buildShareableZip(): File {
        val st = _state.value
        val v = st.currentVersion ?: error("No active version.")
        return withContext(Dispatchers.IO) {
            val dir = analyzer.cleanupExportsDir()
            val out = File(dir, "check-${System.currentTimeMillis()}.zip")
            FileOutputStream(out).use { fos ->
                CheckArchive.pack(v, st.includeOriginals, fos)
            }
            out
        }
    }

    private fun defaultFileName(p: PendingExport): String = when (p) {
        is PendingExport.ZipPackage -> "check.zip"
        is PendingExport.SingleFile -> p.displayName
        is PendingExport.BytesPayload -> p.displayName
    }

    private fun updateActiveVersion(markDirty: Boolean, transform: (MediaVersion) -> MediaVersion) {
        _state.update { st ->
            val current = st.currentSeries ?: return@update st
            val updatedVersion = transform(current.activeVersion).let {
                if (markDirty) it.copy(status = "New") else it
            }
            val versions = current.versions.toMutableList()
            versions[current.activeIndex] = updatedVersion
            val updatedSeries = current.copy(
                versions = versions,
                revision = current.revision + 1,
                updatedAtMs = System.currentTimeMillis(),
            )
            val updatedItems = st.items.map { if (it.id == current.id) updatedSeries else it }
            persistAsync(updatedItems)
            st.copy(items = updatedItems)
        }
    }

    private fun persistAsync(items: List<MediaSeries>) {
        _state.update { it.copy(storageLabel = "Saving…") }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repo.save(items) }
                .onSuccess { _state.update { st -> st.copy(storageLabel = "Saved on this device") } }
                .onFailure { err ->
                    _state.update { st ->
                        st.copy(storageLabel = "Unsaved changes", errorText = err.message ?: "Storage error.")
                    }
                }
        }
    }

    fun buildTextBytes(): ByteArray? = _state.value.currentVersion?.let {
        ModelJson.textCopy(it).toByteArray(Charsets.UTF_8)
    }

    fun buildReportBytes(): ByteArray? = _state.value.currentVersion?.let {
        ModelJson.buildReportJson(it).toByteArray(Charsets.UTF_8)
    }

    fun buildSharedNotesBytes(): ByteArray? = _state.value.currentVersion?.let {
        ModelJson.buildSharedNotesJson(it).toByteArray(Charsets.UTF_8)
    }
}
