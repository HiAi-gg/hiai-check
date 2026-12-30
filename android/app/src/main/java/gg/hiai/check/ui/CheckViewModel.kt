package gg.hiai.check.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import gg.hiai.check.core.CheckArchive
import gg.hiai.check.core.InspectionRules
import gg.hiai.check.core.MediaAnalyzer
import gg.hiai.check.data.LibraryRepository
import gg.hiai.check.model.CheckQueueItem
import gg.hiai.check.model.CopyFields
import gg.hiai.check.model.LibraryOrganizer
import gg.hiai.check.model.LibrarySort
import gg.hiai.check.model.MediaAsset
import gg.hiai.check.model.MediaSeries
import gg.hiai.check.model.MediaVersion
import gg.hiai.check.model.ModelJson
import gg.hiai.check.model.QueueItemKind
import gg.hiai.check.model.QueueItemStatus
import gg.hiai.check.model.ReviewNote
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

private data class QueuedImportTask(
    val queueId: String,
    val uris: List<Uri>,
    val mode: ImportMode,
    val targetSeriesId: String?,
    val targetSlideIndex: Int,
    val targetProject: String,
    val isSample: Boolean = false,
)

data class CheckUiState(
    val ready: Boolean = false,
    val items: List<MediaSeries> = emptyList(),
    val projects: List<String> = emptyList(),
    val selectedProject: String? = null, // null = All, "" = Unsorted, otherwise project name
    val sortBy: LibrarySort = LibrarySort.PROJECT,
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
    val queue: List<CheckQueueItem> = emptyList(),
    val queueExpanded: Boolean = true,
    val exportStatus: String? = null,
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

    fun allProjects(): List<String> = LibraryOrganizer.allProjects(items, projects)

    fun filteredItems(): List<MediaSeries> {
        val q = query.trim().lowercase()
        val matched = items.filter { s ->
            val matchesProject = when (selectedProject) {
                null -> true
                "" -> s.project.isEmpty()
                else -> s.project.equals(selectedProject, ignoreCase = true)
            }
            val w = s.activeVersion
            val matchesFilter = when (filter) {
                "" -> true
                "Findings" -> w.slides.any { InspectionRules.computeFindings(w, it).isNotEmpty() }
                "Videos" -> s.isVideo
                "Carousels" -> !s.isVideo
                else -> w.status == filter
            }
            val matchesQuery = q.isEmpty() || buildString {
                append(s.name).append(' ').append(s.project).append(' ')
                w.copyByLang.values.forEach { c ->
                    append(c.title).append(' ').append(c.description).append(' ').append(c.tags).append(' ')
                }
            }.lowercase().contains(q)
            matchesProject && matchesFilter && matchesQuery
        }
        return LibraryOrganizer.sortItems(matched, sortBy)
    }
}

class CheckViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    val analyzer = MediaAnalyzer(appContext)
    private val repo = LibraryRepository(appContext)

    private val _state = MutableStateFlow(CheckUiState())
    val state: StateFlow<CheckUiState> = _state.asStateFlow()

    private val pendingTasks = ArrayDeque<QueuedImportTask>()
    private var queueWorkerJob: Job? = null
    private var activeTaskJob: Job? = null
    private var activeTaskQueueId: String? = null

    init {
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.IO) { repo.loadSnapshot() }
            _state.update {
                it.copy(
                    ready = true,
                    items = snapshot.items,
                    projects = snapshot.projects,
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
    fun setSortBy(sort: LibrarySort) = _state.update { it.copy(sortBy = sort) }
    fun selectProjectFilter(project: String?) = _state.update { it.copy(selectedProject = project) }
    fun toggleGrid() = _state.update { it.copy(gridView = !it.gridView) }
    fun toggleQueueExpanded() = _state.update { it.copy(queueExpanded = !it.queueExpanded) }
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

    /**
     * Non-blocking: works even while videos/carousels are being checked in the queue.
     */
    fun selectSeries(seriesId: String, versionIndex: Int? = null, slideIndex: Int = 0) {
        _state.update { st ->
            val target = st.items.find { it.id == seriesId } ?: return@update st
            val nextIdx = (versionIndex ?: target.activeIndex).coerceIn(0, target.versions.lastIndex)
            val updatedItems = if (target.activeIndex != nextIdx) {
                st.items.map {
                    if (it.id == seriesId) it.copy(activeIndex = nextIdx, revision = it.revision + 1) else it
                }
            } else st.items
            if (updatedItems !== st.items) persistAsync(updatedItems, st.projects)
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
            val ordered = st.filteredItems().ifEmpty { st.items }
            val idx = ordered.indexOfFirst { it.id == s.id }
            val adj = ordered.getOrNull(idx + delta)
            if (adj != null) selectSeries(adj.id)
        }
    }

    // ---- Project management ----

    fun createProject(rawName: String): String? {
        val clean = LibraryOrganizer.normalizeProjectName(rawName)
        if (clean.isEmpty()) return null
        _state.update { st ->
            val all = LibraryOrganizer.allProjects(st.items, st.projects + clean)
            persistAsync(st.items, all)
            st.copy(projects = all, infoText = "Project \"$clean\" ready.")
        }
        return clean
    }

    fun renameProject(oldName: String, rawNewName: String) {
        val clean = LibraryOrganizer.normalizeProjectName(rawNewName)
        if (clean.isEmpty() || oldName.equals(clean, ignoreCase = false)) return
        _state.update { st ->
            val updatedItems = st.items.map {
                if (it.project.equals(oldName, ignoreCase = true)) it.copy(project = clean, revision = it.revision + 1)
                else it
            }
            val updatedProjects = LibraryOrganizer.allProjects(
                updatedItems,
                st.projects.map { if (it.equals(oldName, ignoreCase = true)) clean else it },
            )
            persistAsync(updatedItems, updatedProjects)
            val updatedFilter = if (st.selectedProject?.equals(oldName, ignoreCase = true) == true) clean else st.selectedProject
            st.copy(
                items = updatedItems,
                projects = updatedProjects,
                selectedProject = updatedFilter,
                infoText = "Renamed to \"$clean\".",
            )
        }
    }

    fun deleteProject(name: String) {
        _state.update { st ->
            val updatedItems = st.items.map {
                if (it.project.equals(name, ignoreCase = true)) it.copy(project = "", revision = it.revision + 1)
                else it
            }
            val updatedProjects = st.projects.filterNot { it.equals(name, ignoreCase = true) }
            persistAsync(updatedItems, updatedProjects)
            val updatedFilter = if (st.selectedProject?.equals(name, ignoreCase = true) == true) null else st.selectedProject
            st.copy(
                items = updatedItems,
                projects = updatedProjects,
                selectedProject = updatedFilter,
                infoText = "Removed project \"$name\". Items moved to Unsorted.",
            )
        }
    }

    fun assignSeriesProject(seriesId: String, rawProject: String) {
        val clean = LibraryOrganizer.normalizeProjectName(rawProject)
        _state.update { st ->
            val updatedItems = st.items.map {
                if (it.id == seriesId) it.copy(project = clean, revision = it.revision + 1) else it
            }
            val updatedProjects = if (clean.isNotEmpty()) {
                LibraryOrganizer.allProjects(updatedItems, st.projects + clean)
            } else st.projects
            persistAsync(updatedItems, updatedProjects)
            st.copy(
                items = updatedItems,
                projects = updatedProjects,
                infoText = if (clean.isEmpty()) "Moved to Unsorted." else "Moved to \"$clean\".",
            )
        }
    }

    // ---- Non-blocking Check Queue ----

    fun importUris(uris: List<Uri>, mode: ImportMode = ImportMode.ADD) {
        if (uris.isEmpty()) return
        if (uris.size > CheckArchive.MAX_SLIDES) {
            _state.update { it.copy(errorText = "Choose up to ${CheckArchive.MAX_SLIDES} files at a time.") }
            return
        }
        val st = _state.value
        val defaultProject = st.selectedProject?.takeIf { it.isNotEmpty() }.orEmpty()

        viewModelScope.launch {
            val tasksToEnqueue = mutableListOf<QueuedImportTask>()
            val queueEntries = mutableListOf<CheckQueueItem>()

            withContext(Dispatchers.IO) {
                if (mode == ImportMode.ADD) {
                    val photoUris = mutableListOf<Uri>()
                    val photoNames = mutableListOf<String>()
                    for (uri in uris) {
                        val name = analyzer.resolveDisplayName(uri)
                        val mime = analyzer.resolveMimeType(uri, name)
                        when {
                            name.lowercase().endsWith(".zip") || mime == "application/zip" -> {
                                val id = UUID.randomUUID().toString()
                                queueEntries += CheckQueueItem(id = id, title = name, kind = QueueItemKind.ZIP, project = defaultProject)
                                tasksToEnqueue += QueuedImportTask(id, listOf(uri), mode, null, 0, defaultProject)
                            }
                            mime.startsWith("video/") || name.lowercase().matches(Regex(".*\\.(mp4|mov|webm|mkv|avi|m4v|3gp)$")) -> {
                                val id = UUID.randomUUID().toString()
                                queueEntries += CheckQueueItem(id = id, title = name, kind = QueueItemKind.VIDEO, project = defaultProject)
                                tasksToEnqueue += QueuedImportTask(id, listOf(uri), mode, null, 0, defaultProject)
                            }
                            else -> {
                                photoUris += uri
                                photoNames += name
                            }
                        }
                    }
                    if (photoUris.isNotEmpty()) {
                        val id = UUID.randomUUID().toString()
                        val isCarousel = photoUris.size > 1
                        val title = if (isCarousel) "${photoNames.first()} (+${photoUris.size - 1})" else photoNames.first()
                        queueEntries += CheckQueueItem(
                            id = id,
                            title = title,
                            kind = if (isCarousel) QueueItemKind.CAROUSEL else QueueItemKind.PHOTO,
                            project = defaultProject,
                        )
                        tasksToEnqueue += QueuedImportTask(id, photoUris, mode, null, 0, defaultProject)
                    }
                } else {
                    val firstName = analyzer.resolveDisplayName(uris.first())
                    val firstMime = analyzer.resolveMimeType(uris.first(), firstName)
                    val kind = when {
                        firstName.lowercase().endsWith(".zip") || firstMime == "application/zip" -> QueueItemKind.ZIP
                        firstMime.startsWith("video/") -> QueueItemKind.VIDEO
                        uris.size > 1 -> QueueItemKind.CAROUSEL
                        else -> QueueItemKind.PHOTO
                    }
                    val id = UUID.randomUUID().toString()
                    queueEntries += CheckQueueItem(
                        id = id,
                        title = if (uris.size > 1) "$firstName (+${uris.size - 1})" else firstName,
                        kind = kind,
                        project = st.currentSeries?.project.orEmpty(),
                    )
                    tasksToEnqueue += QueuedImportTask(
                        queueId = id,
                        uris = uris,
                        mode = mode,
                        targetSeriesId = st.selectedSeriesId,
                        targetSlideIndex = st.slideIndex,
                        targetProject = st.currentSeries?.project.orEmpty(),
                    )
                }
            }

            if (tasksToEnqueue.isEmpty()) return@launch
            synchronized(pendingTasks) {
                pendingTasks.addAll(tasksToEnqueue)
            }
            _state.update { cur ->
                cur.copy(
                    queue = cur.queue + queueEntries,
                    queueExpanded = true,
                    errorText = null,
                )
            }
            ensureQueueWorkerRunning()
        }
    }

    fun loadSampleCarousel() {
        val st = _state.value
        val defaultProject = st.selectedProject?.takeIf { it.isNotEmpty() }.orEmpty()
        val id = UUID.randomUUID().toString()
        val entry = CheckQueueItem(
            id = id,
            title = "Sample carousel (2 slides)",
            kind = QueueItemKind.CAROUSEL,
            project = defaultProject,
        )
        synchronized(pendingTasks) {
            pendingTasks.addLast(QueuedImportTask(id, emptyList(), ImportMode.ADD, null, 0, defaultProject, isSample = true))
        }
        _state.update { cur -> cur.copy(queue = cur.queue + entry, queueExpanded = true, errorText = null) }
        ensureQueueWorkerRunning()
    }

    fun cancelQueueItem(queueId: String) {
        val removedFromPending = synchronized(pendingTasks) {
            val it = pendingTasks.iterator()
            var removed = false
            while (it.hasNext()) {
                if (it.next().queueId == queueId) {
                    it.remove()
                    removed = true
                }
            }
            removed
        }
        if (removedFromPending) {
            updateQueueItem(queueId) { it.copy(status = QueueItemStatus.CANCELLED, stage = "Cancelled") }
        } else if (activeTaskQueueId == queueId) {
            activeTaskJob?.cancel()
        }
    }

    fun clearFinishedQueue() {
        _state.update { st ->
            st.copy(
                queue = st.queue.filter {
                    it.status == QueueItemStatus.QUEUED || it.status == QueueItemStatus.CHECKING
                },
            )
        }
    }

    private fun ensureQueueWorkerRunning() {
        if (queueWorkerJob?.isActive == true) return
        queueWorkerJob = viewModelScope.launch {
            while (true) {
                val task = synchronized(pendingTasks) { pendingTasks.removeFirstOrNull() } ?: break
                activeTaskQueueId = task.queueId
                val job = launch { processQueuedTask(task) }
                activeTaskJob = job
                job.join()
                activeTaskJob = null
                activeTaskQueueId = null
            }
        }
    }

    private suspend fun processQueuedTask(task: QueuedImportTask) {
        updateQueueItem(task.queueId) { it.copy(status = QueueItemStatus.CHECKING, progress = 2, stage = "Starting…") }
        try {
            val createdVersions: List<MediaVersion> = withContext(Dispatchers.IO) {
                if (task.isSample) {
                    updateQueueItem(task.queueId) { it.copy(progress = 20, stage = "Generating sample slides…") }
                    val files = analyzer.createSampleCarousel()
                    try {
                        val assets = files.mapIndexed { idx, (file, name) ->
                            analyzer.ingestAndAnalyzeFile(file, name, "image/png") { pct, stage ->
                                val scaled = 20 + (pct * 0.4 + idx * 35).toInt().coerceAtMost(75)
                                updateQueueItem(task.queueId) { it.copy(progress = scaled, stage = stage) }
                            }
                        }
                        listOf(MediaVersion(slides = assets))
                    } finally {
                        files.forEach { it.first.delete() }
                    }
                } else {
                    val versions = mutableListOf<MediaVersion>()
                    val photos = mutableListOf<MediaAsset>()
                    val total = task.uris.size.coerceAtLeast(1)
                    task.uris.forEachIndexed { idx, uri ->
                        val base = (idx * 100) / total
                        val span = (100 / total).coerceAtLeast(1)
                        val displayName = analyzer.resolveDisplayName(uri)
                        val mime = analyzer.resolveMimeType(uri, displayName)
                        if (displayName.lowercase().endsWith(".zip") || mime == "application/zip") {
                            updateQueueItem(task.queueId) { it.copy(progress = base + 5, stage = "Unpacking $displayName…") }
                            val tmpZip = analyzer.copyUriToTemp(uri, "pkg")
                            val extractDir = File(appContext.cacheDir, "unzip_${UUID.randomUUID()}")
                            try {
                                val restored = CheckArchive.unpack(tmpZip, extractDir) { file, name, entryMime ->
                                    analyzer.ingestAndAnalyzeFile(file, name, entryMime) { pct, stage ->
                                        updateQueueItem(task.queueId) {
                                            it.copy(progress = (base + (pct * span) / 100).coerceIn(1, 99), stage = stage)
                                        }
                                    }
                                }
                                versions += restored
                            } finally {
                                tmpZip.delete()
                                extractDir.deleteRecursively()
                            }
                        } else {
                            val asset = analyzer.ingestAndAnalyzeUri(uri) { pct, stage ->
                                updateQueueItem(task.queueId) {
                                    it.copy(progress = (base + (pct * span) / 100).coerceIn(1, 99), stage = stage)
                                }
                            }
                            if (asset.isVideo) versions += MediaVersion(slides = listOf(asset))
                            else photos += asset
                        }
                    }
                    if (photos.isNotEmpty()) versions += MediaVersion(slides = photos)
                    versions
                }
            }
            val resultId = applyImportedVersions(createdVersions, task)
            updateQueueItem(task.queueId) {
                it.copy(
                    status = QueueItemStatus.DONE,
                    progress = 100,
                    stage = "Ready",
                    resultSeriesId = resultId,
                )
            }
        } catch (_: CancellationException) {
            updateQueueItem(task.queueId) { it.copy(status = QueueItemStatus.CANCELLED, stage = "Cancelled") }
        } catch (e: Throwable) {
            updateQueueItem(task.queueId) {
                it.copy(
                    status = QueueItemStatus.ERROR,
                    stage = "Failed",
                    error = e.message ?: "Could not inspect file.",
                )
            }
        }
    }

    private fun updateQueueItem(id: String, transform: (CheckQueueItem) -> CheckQueueItem) {
        _state.update { st ->
            st.copy(queue = st.queue.map { if (it.id == id) transform(it) else it })
        }
    }

    private fun applyImportedVersions(next: List<MediaVersion>, task: QueuedImportTask): String? {
        if (next.isEmpty()) return null
        var createdId: String? = null
        _state.update { st ->
            val targetSeries = task.targetSeriesId?.let { tid -> st.items.find { it.id == tid } }
            val targetVersion = targetSeries?.activeVersion
            if (task.mode == ImportMode.ADD || targetSeries == null || targetVersion == null) {
                val added = next.map {
                    MediaSeries(
                        name = it.slides.first().fileName,
                        versions = listOf(it),
                        project = task.targetProject,
                    )
                }
                val first = added.last()
                createdId = first.id
                val updated = added.reversed() + st.items
                val updatedProjects = if (task.targetProject.isNotEmpty()) {
                    LibraryOrganizer.allProjects(updated, st.projects + task.targetProject)
                } else st.projects
                persistAsync(updated, updatedProjects)
                // Do not yank the user away if they are already reviewing another file.
                val autoOpen = st.selectedSeriesId == null && (task.isSample || st.queue.size <= 1)
                st.copy(
                    items = updated,
                    projects = updatedProjects,
                    selectedSeriesId = if (autoOpen) first.id else st.selectedSeriesId,
                    slideIndex = if (autoOpen) 0 else st.slideIndex,
                    inspectorTab = if (autoOpen) "Check" else st.inspectorTab,
                    comparePrevious = if (autoOpen) false else st.comparePrevious,
                    cropPreview = if (autoOpen) false else st.cropPreview,
                    zoom = if (autoOpen) 1f else st.zoom,
                    infoText = if (!autoOpen) "Ready: ${first.name}" else st.infoText,
                )
            } else {
                if (next.size != 1) {
                    return@update st.copy(errorText = "Choose one video or one photo set.")
                }
                createdId = targetSeries.id
                if (task.mode == ImportMode.VERSION) {
                    addVersionToSeries(st, targetSeries.id, next.first(), 0)
                } else {
                    val currentAsset = targetVersion.slides.getOrNull(task.targetSlideIndex)
                    if (next.first().slides.any { it.isVideo } || currentAsset?.isVideo == true) {
                        return@update st.copy(errorText = "Choose photos for a slide edit.")
                    }
                    val list = targetVersion.slides.toMutableList()
                    val at = if (task.mode == ImportMode.REPLACE) task.targetSlideIndex else list.size
                    if (task.mode == ImportMode.REPLACE && at in list.indices) list.removeAt(at)
                    list.addAll(at.coerceAtMost(list.size), next.first().slides)
                    if (list.size > CheckArchive.MAX_SLIDES) {
                        return@update st.copy(errorText = "A carousel can contain at most 100 files.")
                    }
                    addVersionToSeries(st, targetSeries.id, targetVersion.derive(list), at.coerceAtMost(list.lastIndex))
                }
            }
        }
        return createdId
    }

    private fun addVersionToSeries(st: CheckUiState, seriesId: String, next: MediaVersion, targetSlide: Int): CheckUiState {
        val target = st.items.find { it.id == seriesId } ?: return st
        val updatedSeries = target.copy(
            versions = target.versions + next,
            activeIndex = target.versions.size,
            revision = target.revision + 1,
            updatedAtMs = System.currentTimeMillis(),
        )
        val updatedItems = st.items.map { if (it.id == seriesId) updatedSeries else it }
        persistAsync(updatedItems, st.projects)
        val isActive = st.selectedSeriesId == seriesId
        return st.copy(
            items = updatedItems,
            slideIndex = if (isActive) targetSlide.coerceIn(0, next.slides.lastIndex.coerceAtLeast(0)) else st.slideIndex,
            comparePrevious = if (isActive) false else st.comparePrevious,
            cropPreview = if (isActive) false else st.cropPreview,
            zoom = if (isActive) 1f else st.zoom,
        )
    }

    fun moveSlide(toIndex: Int) {
        _state.update { st ->
            val current = st.currentSeries ?: return@update st
            val v = current.activeVersion
            if (toIndex !in v.slides.indices || toIndex == st.slideIndex) return@update st
            val list = v.slides.toMutableList()
            val moved = list.removeAt(st.slideIndex)
            list.add(toIndex, moved)
            addVersionToSeries(st, current.id, v.derive(list), toIndex)
        }
    }

    // ---- Custom Cover & Frame Capture (independent of queue) ----

    fun setCustomCoverFromUri(uri: Uri) {
        val currentSeriesId = _state.value.selectedSeriesId ?: return
        viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) { analyzer.importCustomCover(uri) }
                updateSeriesActiveVersion(currentSeriesId, markDirty = true) { it.copy(coverPath = file.absolutePath) }
                _state.update { it.copy(infoText = "Custom cover added.") }
            } catch (e: Throwable) {
                _state.update { it.copy(errorText = e.message ?: "Could not add cover image.") }
            }
        }
    }

    fun clearCover() {
        val currentSeriesId = _state.value.selectedSeriesId ?: return
        updateSeriesActiveVersion(currentSeriesId, markDirty = true) { it.copy(coverPath = null) }
        _state.update { it.copy(infoText = "Cover removed.") }
    }

    fun captureCoverOrCrop(saveAsVersion: Boolean) {
        val st = _state.value
        val current = st.currentSeries ?: return
        val v = current.activeVersion
        val a = st.currentAsset ?: return
        val pos = st.videoPositionSec
        val targetRatio = if (st.cropPreview) v.effectiveRatio() else 0.0
        val zoom = st.zoom
        val slideIdx = st.slideIndex
        viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    analyzer.captureFrameOrCrop(a, pos, targetRatio, zoom)
                }
                if (saveAsVersion && !a.isVideo) {
                    val croppedAsset = withContext(Dispatchers.IO) {
                        analyzer.ingestAndAnalyzeFile(file, "crop.jpg", "image/jpeg") { _, _ -> }
                    }
                    file.delete()
                    _state.update { cur ->
                        val target = cur.items.find { it.id == current.id } ?: return@update cur
                        val curV = target.activeVersion
                        val list = curV.slides.toMutableList()
                        if (slideIdx !in list.indices) return@update cur
                        list[slideIdx] = croppedAsset
                        addVersionToSeries(cur, current.id, curV.derive(list), slideIdx)
                    }
                    _state.update { it.copy(infoText = "Crop saved as new version.") }
                } else {
                    updateSeriesActiveVersion(current.id, markDirty = true) { it.copy(coverPath = file.absolutePath) }
                    _state.update { it.copy(infoText = "Cover captured from current frame.") }
                }
            } catch (e: Throwable) {
                _state.update { it.copy(errorText = e.message ?: "Could not capture frame.") }
            }
        }
    }

    fun importFullReport(uri: Uri) {
        val a = _state.value.currentAsset ?: return
        val seriesId = _state.value.selectedSeriesId ?: return
        if (!a.isVideo) return
        viewModelScope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    val text = analyzer.readTextSmall(uri)
                    InspectionRules.parseFullDecodeReport(text, a.sha256, a.durationSec)
                }
                updateSeriesActiveVersion(seriesId, markDirty = false) { v ->
                    v.copy(slides = v.slides.map { s -> if (s.id == a.id) s.copy(full = report) else s })
                }
                _state.update { it.copy(infoText = "Full decode report imported.") }
            } catch (e: Throwable) {
                _state.update { it.copy(errorText = e.message ?: "Invalid report JSON.") }
            }
        }
    }

    fun updateProfile(profile: String) = updateActiveVersion(markDirty = true) { it.copy(profile = profile) }

    fun updateCustomRatio(raw: String) {
        val value = raw.toDoubleOrNull() ?: return
        if (value in 0.05..20.0) updateActiveVersion(markDirty = true) { it.copy(customRatio = value) }
    }

    fun updateRights(rights: String) = updateActiveVersion(markDirty = true) { it.copy(rights = rights) }
    fun updateStatus(status: String) = updateActiveVersion(markDirty = false) { it.copy(status = status) }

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
            val projects = st.projects
            viewModelScope.launch(Dispatchers.IO) {
                repo.save(updated, projects)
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
        val v = _state.value.currentVersion
        viewModelScope.launch {
            _state.update { it.copy(exportStatus = "Saving ${defaultFileName(payload)}…", showExport = false) }
            try {
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(destUri)?.use { out ->
                        when (payload) {
                            is PendingExport.ZipPackage -> {
                                requireNotNull(v) { "No active version to export." }
                                CheckArchive.pack(v, payload.includeOriginals, out)
                            }
                            is PendingExport.SingleFile -> payload.file.inputStream().use { it.copyTo(out) }
                            is PendingExport.BytesPayload -> out.write(payload.bytes)
                        }
                    } ?: error("Cannot write destination file.")
                }
                _state.update { it.copy(infoText = "Saved ${defaultFileName(payload)}.") }
            } catch (e: Throwable) {
                _state.update { it.copy(errorText = e.message ?: "Export failed.") }
            } finally {
                _state.update { it.copy(exportStatus = null) }
            }
        }
    }

    suspend fun buildShareableZip(): File {
        val st = _state.value
        val v = st.currentVersion ?: error("No active version.")
        return withContext(Dispatchers.IO) {
            val dir = analyzer.cleanupExportsDir()
            val out = File(dir, "check-${System.currentTimeMillis()}.zip")
            FileOutputStream(out).use { fos -> CheckArchive.pack(v, st.includeOriginals, fos) }
            out
        }
    }

    private fun defaultFileName(p: PendingExport): String = when (p) {
        is PendingExport.ZipPackage -> "check.zip"
        is PendingExport.SingleFile -> p.displayName
        is PendingExport.BytesPayload -> p.displayName
    }

    private fun updateActiveVersion(markDirty: Boolean, transform: (MediaVersion) -> MediaVersion) {
        val id = _state.value.selectedSeriesId ?: return
        updateSeriesActiveVersion(id, markDirty, transform)
    }

    private fun updateSeriesActiveVersion(
        seriesId: String,
        markDirty: Boolean,
        transform: (MediaVersion) -> MediaVersion,
    ) {
        _state.update { st ->
            val current = st.items.find { it.id == seriesId } ?: return@update st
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
            val updatedItems = st.items.map { if (it.id == seriesId) updatedSeries else it }
            persistAsync(updatedItems, st.projects)
            st.copy(items = updatedItems)
        }
    }

    private fun persistAsync(items: List<MediaSeries>, projects: List<String>) {
        _state.update { it.copy(storageLabel = "Saving…") }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repo.save(items, projects) }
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
