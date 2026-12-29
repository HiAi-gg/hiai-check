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
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
    onQueryChange: (String) -> Unit,
    onFilterChange: (String) -> Unit,
    onToggleGrid: () -> Unit,
    onOpenHelp: () -> Unit,
    onCancelBusy: () -> Unit,
    onDismissError: () -> Unit,
    onDismissInfo: () -> Unit,
) {
    var pendingDelete by remember { mutableStateOf<MediaSeries?>(null) }
    val filtered = state.filteredItems()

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

        if (state.errorText != null) {
            AlertBanner(state.errorText, CheckWarn, onDismissError)
        }
        if (state.infoText != null) {
            AlertBanner(state.infoText, CheckLime, onDismissInfo)
        }
        if (state.busyText != null) {
            Surface(
                color = CheckSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, CheckLine),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = state.busyText,
                            color = CheckText,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onCancelBusy) {
                            Text("Cancel", color = CheckWarn)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = CheckLime,
                        trackColor = CheckControl,
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Hero drop/import card
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CheckSurface)
                        .border(1.5.dp, Color(0xFF566872), RoundedCornerShape(16.dp))
                        .padding(horizontal = 24.dp, vertical = 34.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Outlined.Collections,
                            contentDescription = null,
                            tint = CheckLime,
                            modifier = Modifier.size(64.dp),
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Check your media",
                            color = CheckText,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Pick a video, photo, carousel or check/1 ZIP. Zero internet permissions.",
                            color = CheckSoft,
                            fontSize = 15.sp,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(20.dp))
                        Button(
                            onClick = onChooseFiles,
                            enabled = state.ready && state.busyText == null,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CheckLime,
                                contentColor = CheckLimeInk,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
                        ) {
                            Text("Choose files", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = onTrySample,
                            enabled = state.ready && state.busyText == null,
                        ) {
                            Text("Try sample carousel", color = CheckSoft, fontSize = 14.sp)
                        }
                    }
                }
            }

            // Library section header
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
                            if (state.items.isNotEmpty()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = onToggleGrid) {
                                        Icon(
                                            imageVector = if (state.gridView) Icons.Outlined.ViewList else Icons.Outlined.GridView,
                                            contentDescription = "Toggle layout",
                                            tint = CheckSoft,
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = onChooseFiles,
                                        border = BorderStroke(1.dp, CheckBorder),
                                        shape = RoundedCornerShape(9.dp),
                                    ) {
                                        Text("+ Files", color = CheckText, fontSize = 13.sp)
                                    }
                                }
                            }
                        }

                        if (state.items.isEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "No media yet. Everything stays locally inside this app.",
                                color = CheckSoft,
                                fontSize = 14.sp,
                            )
                        } else {
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = state.query,
                                onValueChange = onQueryChange,
                                placeholder = { Text("Find media, captions or tags", color = CheckSoft) },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Search, contentDescription = null, tint = CheckSoft)
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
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
                            Spacer(Modifier.height(8.dp))
                            val filters = listOf("", "Findings", "New", "Reviewed", "Needs changes", "Accepted")
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(filters) { f ->
                                    val selected = state.filter == f
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onFilterChange(f) },
                                        label = {
                                            Text(
                                                text = if (f.isEmpty()) "All" else f,
                                                fontSize = 12.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = CheckLime,
                                            selectedLabelColor = CheckLimeInk,
                                            containerColor = CheckControl,
                                            labelColor = CheckText,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (state.gridView && filtered.isNotEmpty()) {
                val rows = filtered.chunked(2)
                items(rows) { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (series in pair) {
                            LibraryGridCard(
                                series = series,
                                analyzer = analyzer,
                                onOpen = { onOpenSeries(series.id) },
                                onDelete = { pendingDelete = series },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            } else {
                items(filtered, key = { it.id }) { series ->
                    LibraryListRow(
                        series = series,
                        analyzer = analyzer,
                        onOpen = { onOpenSeries(series.id) },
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
                    onClick = {
                        onDeleteSeries(target.id)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CheckWarn, contentColor = CheckLimeInk),
                ) {
                    Text("Remove", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel", color = CheckSoft)
                }
            },
        )
    }
}

@Composable
private fun LibraryListRow(
    series: MediaSeries,
    analyzer: MediaAnalyzer,
    onOpen: () -> Unit,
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
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "v${series.activeIndex + 1} · ${v.status}",
                    color = CheckSoft,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Remove", tint = CheckSoft, modifier = Modifier.size(18.dp))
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
