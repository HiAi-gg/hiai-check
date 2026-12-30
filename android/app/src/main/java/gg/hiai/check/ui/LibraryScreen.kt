package gg.hiai.check.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gg.hiai.check.core.InspectionRules
import gg.hiai.check.core.MediaAnalyzer
import gg.hiai.check.model.LibraryOrganizer
import gg.hiai.check.model.LibrarySort
import gg.hiai.check.model.MediaAsset
import gg.hiai.check.model.MediaSeries
import gg.hiai.check.ui.theme.CheckBg
import gg.hiai.check.ui.theme.CheckBorder
import gg.hiai.check.ui.theme.CheckControl
import gg.hiai.check.ui.theme.CheckLime
import gg.hiai.check.ui.theme.CheckLimeInk
import gg.hiai.check.ui.theme.CheckLine
import gg.hiai.check.ui.theme.CheckSoft
import gg.hiai.check.ui.theme.CheckSurface
import gg.hiai.check.ui.theme.CheckText
import gg.hiai.check.ui.theme.CheckWarn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun LibraryScreen(
    state: CheckUiState,
    analyzer: MediaAnalyzer,
    onChooseFiles: () -> Unit,
    onTrySample: () -> Unit,
    onOpenSeries: (String) -> Unit,
    onDeleteSeries: (String) -> Unit,
    onAssignProject: (String, String) -> Unit,
    onSelectProjectFilter: (String?) -> Unit,
    onCreateProject: (String) -> Unit,
    onRenameProject: (String, String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onSortChange: (LibrarySort) -> Unit,
    onQueryChange: (String) -> Unit,
    onFilterChange: (String) -> Unit,
    onToggleGrid: () -> Unit,
    onOpenHelp: () -> Unit,
    onToggleQueueExpanded: () -> Unit,
    onCancelQueueItem: (String) -> Unit,
    onClearFinishedQueue: () -> Unit,
    onDismissError: () -> Unit,
    onDismissInfo: () -> Unit,
) {
    var pendingDelete by remember { mutableStateOf<MediaSeries?>(null) }
    var assignTarget by remember { mutableStateOf<MediaSeries?>(null) }
    var showCreateProject by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var deleteProjectTarget by remember { mutableStateOf<String?>(null) }
    var sortMenuOpen by remember { mutableStateOf(false) }

    val filtered = state.filteredItems()
    val projects = state.allProjects()
    val showGrouped = state.sortBy == LibrarySort.PROJECT && state.selectedProject == null && filtered.isNotEmpty()
    val grouped = remember(filtered, showGrouped) {
        if (showGrouped) LibraryOrganizer.groupByProject(filtered) else emptyList()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CheckBg),
    ) {
        // Header bar
        Surface(
            color = CheckSurface,
            border = BorderStroke(1.dp, CheckLine),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckBox,
                    contentDescription = null,
                    tint = CheckLime,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "HiAi-Check",
                    color = CheckText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onOpenHelp() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = "Offline status",
                        tint = CheckSoft,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = state.storageLabel,
                        color = CheckSoft,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onOpenHelp) {
                    Icon(Icons.Outlined.Info, contentDescription = "Help", tint = CheckSoft)
                }
            }
        }

        if (state.errorText != null) AlertBanner(state.errorText, CheckWarn, onDismissError)
        if (state.infoText != null) AlertBanner(state.infoText, CheckLime, onDismissInfo)
        if (state.exportStatus != null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = CheckLime, trackColor = CheckControl)
        }

        // Persistent visual queue panel (non-blocking)
        QueuePanel(
            queue = state.queue,
            expanded = state.queueExpanded,
            onToggleExpanded = onToggleQueueExpanded,
            onCancelItem = onCancelQueueItem,
            onOpenResult = onOpenSeries,
            onClearFinished = onClearFinishedQueue,
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Hero drop/import card — stays enabled even while queue is checking!
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CheckSurface)
                        .border(1.5.dp, Color(0xFF566872), RoundedCornerShape(16.dp))
                        .padding(horizontal = 24.dp, vertical = if (state.items.isEmpty()) 30.dp else 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Outlined.Collections,
                            contentDescription = null,
                            tint = CheckLime,
                            modifier = Modifier.size(if (state.items.isEmpty()) 58.dp else 40.dp),
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Check your media",
                            color = CheckText,
                            fontSize = if (state.items.isEmpty()) 24.sp else 20.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Queue multiple videos, photos, carousels or check/1 ZIPs. Zero internet permissions.",
                            color = CheckSoft,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = onChooseFiles,
                            enabled = state.ready,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CheckLime,
                                contentColor = CheckLimeInk,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 26.dp, vertical = 12.dp),
                        ) {
                            Text("Choose files", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                        Spacer(Modifier.height(4.dp))
                        TextButton(
                            onClick = onTrySample,
                            enabled = state.ready,
                        ) {
                            Text("Try sample carousel", color = CheckSoft, fontSize = 13.sp)
                        }
                    }
                }
            }

            // Projects & Library controls
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CheckSurface),
                    border = BorderStroke(1.dp, CheckLine),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Folder,
                                    contentDescription = null,
                                    tint = CheckLime,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Local library (${state.items.size})",
                                    color = CheckText,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 16.sp,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { showCreateProject = true }) {
                                    Icon(Icons.Outlined.CreateNewFolder, contentDescription = "New project", tint = CheckLime)
                                }
                                if (state.items.isNotEmpty()) {
                                    IconButton(onClick = onToggleGrid) {
                                        Icon(
                                            imageVector = if (state.gridView) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                                            contentDescription = "Toggle layout",
                                            tint = CheckSoft,
                                        )
                                    }
                                }
                            }
                        }

                        // Project chips
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 4.dp),
                        ) {
                            item {
                                FilterChip(
                                    selected = state.selectedProject == null,
                                    onClick = { onSelectProjectFilter(null) },
                                    label = { Text("All (${state.items.size})", fontSize = 12.sp) },
                                    colors = chipColors(),
                                )
                            }
                            val unsortedCount = state.items.count { it.project.isEmpty() }
                            if (projects.isNotEmpty() || unsortedCount > 0) {
                                item {
                                    FilterChip(
                                        selected = state.selectedProject == "",
                                        onClick = { onSelectProjectFilter("") },
                                        label = { Text("Unsorted ($unsortedCount)", fontSize = 12.sp) },
                                        colors = chipColors(),
                                    )
                                }
                            }
                            items(projects) { proj ->
                                val count = state.items.count { it.project.equals(proj, ignoreCase = true) }
                                FilterChip(
                                    selected = state.selectedProject?.equals(proj, ignoreCase = true) == true,
                                    onClick = { onSelectProjectFilter(proj) },
                                    label = { Text("$proj ($count)", fontSize = 12.sp) },
                                    colors = chipColors(),
                                )
                            }
                            item {
                                OutlinedButton(
                                    onClick = { showCreateProject = true },
                                    border = BorderStroke(1.dp, CheckBorder),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text("+ Project", color = CheckLime, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        // Rename/delete actions when viewing a specific named project
                        val activeProj = state.selectedProject?.takeIf { it.isNotEmpty() }
                        if (activeProj != null) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 4.dp),
                            ) {
                                TextButton(onClick = { renameTarget = activeProj }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = null, tint = CheckSoft, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Rename", color = CheckSoft, fontSize = 12.sp)
                                }
                                TextButton(onClick = { deleteProjectTarget = activeProj }) {
                                    Icon(Icons.Outlined.Delete, contentDescription = null, tint = CheckWarn, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Remove project", color = CheckWarn, fontSize = 12.sp)
                                }
                            }
                        }

                        if (state.items.isEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "No media yet. Everything stays locally inside this app.",
                                color = CheckSoft,
                                fontSize = 14.sp,
                            )
                        } else {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = state.query,
                                    onValueChange = onQueryChange,
                                    placeholder = { Text("Find media, project or tags", color = CheckSoft, fontSize = 13.sp) },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Search, contentDescription = null, tint = CheckSoft)
                                    },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = CheckLime,
                                        unfocusedBorderColor = CheckBorder,
                                        focusedTextColor = CheckText,
                                        unfocusedTextColor = CheckText,
                                        focusedContainerColor = CheckControl,
                                        unfocusedContainerColor = CheckControl,
                                    ),
                                )
                                Box {
                                    OutlinedButton(
                                        onClick = { sortMenuOpen = true },
                                        border = BorderStroke(1.dp, CheckBorder),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                                    ) {
                                        Text(state.sortBy.label, color = CheckText, fontSize = 12.sp, maxLines = 1)
                                    }
                                    DropdownMenu(
                                        expanded = sortMenuOpen,
                                        onDismissRequest = { sortMenuOpen = false },
                                        containerColor = CheckSurface,
                                    ) {
                                        LibrarySort.entries.forEach { s ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        if (s == state.sortBy) "✓ ${s.label}" else s.label,
                                                        color = if (s == state.sortBy) CheckLime else CheckText,
                                                    )
                                                },
                                                onClick = {
                                                    sortMenuOpen = false
                                                    onSortChange(s)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            val filters = listOf("", "Videos", "Carousels", "Findings", "New", "Reviewed", "Needs changes", "Accepted")
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(filters) { f ->
                                    FilterChip(
                                        selected = state.filter == f,
                                        onClick = { onFilterChange(f) },
                                        label = { Text(if (f.isEmpty()) "All" else f, fontSize = 12.sp) },
                                        colors = chipColors(),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showGrouped) {
                grouped.forEach { (projectKey, groupItems) ->
                    item(key = "header:$projectKey") {
                        val videos = groupItems.count { it.isVideo }
                        val carousels = groupItems.size - videos
                        val counts = buildList {
                            if (videos > 0) add("$videos video(s)")
                            if (carousels > 0) add("$carousels carousel(s)")
                        }.joinToString(" · ")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, start = 4.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FolderOpen,
                                contentDescription = null,
                                tint = if (projectKey.isEmpty()) CheckSoft else CheckLime,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = projectKey.ifEmpty { "Unsorted" },
                                color = CheckText,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text(counts, color = CheckSoft, fontSize = 12.sp)
                        }
                    }
                    if (state.gridView) {
                        val rows = groupItems.chunked(2)
                        items(rows) { pair ->
                            GridRow(pair, analyzer, onOpenSeries, { pendingDelete = it }, { assignTarget = it })
                        }
                    } else {
                        items(groupItems, key = { it.id }) { series ->
                            LibraryListRow(
                                series = series,
                                analyzer = analyzer,
                                onOpen = { onOpenSeries(series.id) },
                                onAssignProject = { assignTarget = series },
                                onDelete = { pendingDelete = series },
                            )
                        }
                    }
                }
            } else if (state.gridView && filtered.isNotEmpty()) {
                val rows = filtered.chunked(2)
                items(rows) { pair ->
                    GridRow(pair, analyzer, onOpenSeries, { pendingDelete = it }, { assignTarget = it })
                }
            } else {
                items(filtered, key = { it.id }) { series ->
                    LibraryListRow(
                        series = series,
                        analyzer = analyzer,
                        onOpen = { onOpenSeries(series.id) },
                        onAssignProject = { assignTarget = series },
                        onDelete = { pendingDelete = series },
                    )
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = CheckSurface,
            title = { Text("Remove local project?", color = CheckText) },
            text = {
                Text(
                    "Remove all local versions of \"${target.name}\"? Your original files stay on disk.",
                    color = CheckSoft,
                )
            },
            confirmButton = {
                Button(
                    onClick = { onDeleteSeries(target.id); pendingDelete = null },
                    colors = ButtonDefaults.buttonColors(containerColor = CheckWarn, contentColor = CheckLimeInk),
                ) { Text("Remove", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel", color = CheckSoft) }
            },
        )
    }

    assignTarget?.let { target ->
        ProjectAssignDialog(
            currentProject = target.project,
            projects = projects,
            title = "Move \"${target.name}\"",
            onSelect = { proj -> onAssignProject(target.id, proj) },
            onDismiss = { assignTarget = null },
        )
    }

    if (showCreateProject) {
        ProjectNameDialog(
            title = "New project",
            confirmLabel = "Create",
            onConfirm = { name -> onCreateProject(name) },
            onDismiss = { showCreateProject = false },
        )
    }

    renameTarget?.let { oldName ->
        ProjectNameDialog(
            title = "Rename project",
            initialValue = oldName,
            confirmLabel = "Save",
            onConfirm = { next -> onRenameProject(oldName, next) },
            onDismiss = { renameTarget = null },
        )
    }

    deleteProjectTarget?.let { proj ->
        AlertDialog(
            onDismissRequest = { deleteProjectTarget = null },
            containerColor = CheckSurface,
            title = { Text("Remove project \"$proj\"?", color = CheckText) },
            text = { Text("Media items stay in your library and move to Unsorted.", color = CheckSoft) },
            confirmButton = {
                Button(
                    onClick = { onDeleteProject(proj); deleteProjectTarget = null },
                    colors = ButtonDefaults.buttonColors(containerColor = CheckWarn, contentColor = CheckLimeInk),
                ) { Text("Remove", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { deleteProjectTarget = null }) { Text("Cancel", color = CheckSoft) }
            },
        )
    }
}

@Composable
private fun GridRow(
    pair: List<MediaSeries>,
    analyzer: MediaAnalyzer,
    onOpenSeries: (String) -> Unit,
    onDelete: (MediaSeries) -> Unit,
    onAssignProject: (MediaSeries) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (series in pair) {
            LibraryGridCard(
                series = series,
                analyzer = analyzer,
                onOpen = { onOpenSeries(series.id) },
                onAssignProject = { onAssignProject(series) },
                onDelete = { onDelete(series) },
                modifier = Modifier.weight(1f),
            )
        }
        if (pair.size == 1) Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = CheckLime,
    selectedLabelColor = CheckLimeInk,
    containerColor = CheckControl,
    labelColor = CheckText,
)

@Composable
private fun LibraryListRow(
    series: MediaSeries,
    analyzer: MediaAnalyzer,
    onOpen: () -> Unit,
    onAssignProject: () -> Unit,
    onDelete: () -> Unit,
) {
    val v = series.activeVersion
    val first = v.slides.first()
    val flags = remember(v) { v.slides.sumOf { InspectionRules.computeFindings(v, it).size } }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen() },
        colors = CardDefaults.cardColors(containerColor = CheckSurface),
        border = BorderStroke(1.dp, CheckLine),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AssetThumbnail(
                asset = first,
                coverPath = v.coverPath,
                analyzer = analyzer,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(CheckControl),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = series.name,
                    color = CheckText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                val kind = if (first.isVideo) "Video" else "${v.slides.size} photo(s)"
                Text(
                    text = "$kind · v${series.activeIndex + 1} · ${v.status}" + if (flags > 0) " · ⚠ $flags" else "",
                    color = if (flags > 0) CheckWarn else CheckSoft,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Surface(
                    color = CheckControl,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, CheckBorder),
                    modifier = Modifier.clickable { onAssignProject() },
                ) {
                    Text(
                        text = series.project.ifEmpty { "+ Project" },
                        color = if (series.project.isEmpty()) CheckSoft else CheckLime,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.Delete, contentDescription = "Remove", tint = CheckSoft)
            }
        }
    }
}

@Composable
private fun LibraryGridCard(
    series: MediaSeries,
    analyzer: MediaAnalyzer,
    onOpen: () -> Unit,
    onAssignProject: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val v = series.activeVersion
    val first = v.slides.first()
    Card(
        modifier = modifier.clickable { onOpen() },
        colors = CardDefaults.cardColors(containerColor = CheckSurface),
        border = BorderStroke(1.dp, CheckLine),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(Modifier.padding(8.dp)) {
            AssetThumbnail(
                asset = first,
                coverPath = v.coverPath,
                analyzer = analyzer,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(CheckControl),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = series.name,
                color = CheckText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "v${series.activeIndex + 1} · ${v.status}",
                color = CheckSoft,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    color = CheckControl,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, CheckBorder),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clickable { onAssignProject() },
                ) {
                    Text(
                        text = series.project.ifEmpty { "+ Project" },
                        color = if (series.project.isEmpty()) CheckSoft else CheckLime,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Remove", tint = CheckSoft, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
fun AssetThumbnail(
    asset: MediaAsset,
    coverPath: String?,
    analyzer: MediaAnalyzer,
    modifier: Modifier = Modifier,
) {
    var bmp by remember(asset.id, coverPath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(asset.id, coverPath) {
        bmp = withContext(Dispatchers.IO) {
            val cover = coverPath?.let(::File)?.takeIf { it.isFile }
            if (cover != null) analyzer.decodeOrientedBitmap(cover, 480)
            else analyzer.loadThumbnail(asset, 480)
        }
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        val current = bmp
        if (current != null) {
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = asset.fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.Collections,
                contentDescription = null,
                tint = CheckSoft,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
fun AlertBanner(text: String, accent: Color, onDismiss: () -> Unit) {
    Surface(
        color = CheckSurface,
        border = BorderStroke(1.dp, accent),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = text, color = accent, fontSize = 13.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = onDismiss) {
                Text("Dismiss", color = CheckText, fontSize = 12.sp)
            }
        }
    }
}
