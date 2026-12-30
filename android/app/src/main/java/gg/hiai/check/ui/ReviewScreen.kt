package gg.hiai.check.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import gg.hiai.check.core.InspectionRules
import gg.hiai.check.core.MediaAnalyzer
import gg.hiai.check.model.FramingProfiles
import gg.hiai.check.model.MediaAsset
import gg.hiai.check.model.MediaVersion
import gg.hiai.check.model.ReviewStatuses
import gg.hiai.check.model.RightsOptions
import gg.hiai.check.model.formatMiB
import gg.hiai.check.model.formatTimestamp
import gg.hiai.check.ui.theme.CheckBarFlag
import gg.hiai.check.ui.theme.CheckBarOk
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.log10

@Composable
fun ReviewScreen(
    state: CheckUiState,
    vm: CheckViewModel,
    onAddVersion: () -> Unit,
    onReplaceSlide: () -> Unit,
    onAppendSlide: () -> Unit,
    onPickCover: () -> Unit,
    onImportFullReport: () -> Unit,
    onSaveSharedNotes: () -> Unit,
) {
    val series = state.currentSeries ?: return
    val version = state.currentVersion ?: return
    val asset = state.currentAsset ?: return
    val findings = remember(version, asset) { InspectionRules.computeFindings(version, asset) }
    val copy = version.currentCopy()
    val context = LocalContext.current

    var seekTargetSec by remember(asset.id) { mutableStateOf<Double?>(null) }
    var versionMenuOpen by remember { mutableStateOf(false) }
    var profileMenuOpen by remember { mutableStateOf(false) }
    var langMenuOpen by remember { mutableStateOf(false) }
    var rightsMenuOpen by remember { mutableStateOf(false) }
    var statusMenuOpen by remember { mutableStateOf(false) }
    var showProjectAssign by remember { mutableStateOf(false) }

    var noteDraft by remember(asset.id) { mutableStateOf("") }
    var noteTimed by remember(asset.id) { mutableStateOf(true) }
    var noteEnd by remember(asset.id) { mutableStateOf("") }
    var noteShared by remember(asset.id) { mutableStateOf(false) }
    var newLocale by remember { mutableStateOf("") }
    var customRatioDraft by remember(version.customRatio) { mutableStateOf(version.customRatio.toString()) }

    val displayRatio = remember(asset, version, state.cropPreview) {
        val target = if (state.cropPreview) version.effectiveRatio() else 0.0
        when {
            target > 0.0 -> target.toFloat()
            asset.width > 0 && asset.height > 0 -> asset.width.toFloat() / asset.height.toFloat()
            else -> 1f
        }.coerceIn(0.4f, 2.5f)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CheckBg),
    ) {
        // Top navigation bar
        Surface(color = CheckSurface, border = BorderStroke(1.dp, CheckLine), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { vm.backToLibrary() },
                        border = BorderStroke(1.dp, CheckBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null, tint = CheckText, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Library", color = CheckText, fontSize = 13.sp)
                    }
                    Text(
                        text = series.name,
                        color = CheckText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box {
                        OutlinedButton(
                            onClick = { versionMenuOpen = true },
                            border = BorderStroke(1.dp, CheckBorder),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text("v${series.activeIndex + 1} · ${version.status}", color = CheckText, fontSize = 12.sp)
                        }
                        DropdownMenu(
                            expanded = versionMenuOpen,
                            onDismissRequest = { versionMenuOpen = false },
                            containerColor = CheckSurface,
                        ) {
                            series.versions.forEachIndexed { i, ver ->
                                DropdownMenuItem(
                                    text = { Text("v${i + 1} · ${ver.status}", color = CheckText) },
                                    onClick = {
                                        versionMenuOpen = false
                                        vm.selectSeries(series.id, i, 0)
                                    },
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = onAddVersion,
                        border = BorderStroke(1.dp, CheckBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, tint = CheckText, modifier = Modifier.size(16.dp))
                        Text("Version", color = CheckText, fontSize = 12.sp)
                    }
                    if (series.activeIndex > 0) {
                        OutlinedButton(
                            onClick = { vm.toggleCompare() },
                            colors = if (state.comparePrevious) ButtonDefaults.outlinedButtonColors(
                                containerColor = CheckLime,
                                contentColor = CheckLimeInk,
                            ) else ButtonDefaults.outlinedButtonColors(contentColor = CheckText),
                            border = BorderStroke(1.dp, if (state.comparePrevious) CheckLime else CheckBorder),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text("Compare", fontSize = 12.sp, fontWeight = if (state.comparePrevious) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                    OutlinedButton(
                        onClick = { showProjectAssign = true },
                        border = BorderStroke(1.dp, if (series.project.isNotEmpty()) CheckLime else CheckBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = series.project.ifEmpty { "+ Project" },
                            color = if (series.project.isNotEmpty()) CheckLime else CheckSoft,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (state.errorText != null) AlertBanner(state.errorText, CheckWarn) { vm.dismissError() }
        if (state.infoText != null) AlertBanner(state.infoText, CheckLime) { vm.dismissInfo() }
        if (state.exportStatus != null) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = CheckLime,
                trackColor = CheckControl,
            )
        }
        QueuePanel(
            queue = state.queue,
            expanded = state.queueExpanded,
            onToggleExpanded = { vm.toggleQueueExpanded() },
            onCancelItem = { vm.cancelQueueItem(it) },
            onOpenResult = { vm.selectSeries(it) },
            onClearFinished = { vm.clearFinishedQueue() },
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Stage (video or swipeable photo carousel)
            item {
                val prev = state.previousVersion
                Surface(
                    color = Color(0xFF050708),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CheckLine),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (prev != null) {
                        val oldAsset = prev.slides.getOrNull(state.slideIndex) ?: prev.slides.first()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                AssetThumbnail(
                                    asset = oldAsset,
                                    coverPath = null,
                                    analyzer = vm.analyzer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(displayRatio)
                                        .clip(RoundedCornerShape(8.dp)),
                                )
                                Text("Previous", color = CheckSoft, fontSize = 12.sp)
                            }
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                AssetThumbnail(
                                    asset = asset,
                                    coverPath = null,
                                    analyzer = vm.analyzer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(displayRatio)
                                        .clip(RoundedCornerShape(8.dp)),
                                )
                                Text("Current · v${series.activeIndex + 1}", color = CheckLime, fontSize = 12.sp)
                            }
                        }
                    } else if (asset.isVideo) {
                        VideoStage(
                            asset = asset,
                            ratio = displayRatio,
                            safeZone = state.safeZone,
                            loop = state.loopVideo,
                            seekTargetSec = seekTargetSec,
                            onSeekConsumed = { seekTargetSec = null },
                            initialPosSec = version.positionSec,
                            onPosition = { vm.setVideoPosition(it) },
                            onPause = { vm.saveVideoPlaybackPosition(it) },
                            onEnded = { if (state.playNext) vm.stepSlide(1) },
                        )
                    } else {
                        val pagerState = rememberPagerState(
                            initialPage = state.slideIndex.coerceIn(0, version.slides.lastIndex),
                            pageCount = { version.slides.size },
                        )
                        LaunchedEffect(state.slideIndex) {
                            if (pagerState.currentPage != state.slideIndex && state.slideIndex in version.slides.indices) {
                                pagerState.animateScrollToPage(state.slideIndex)
                            }
                        }
                        LaunchedEffect(pagerState.currentPage) {
                            if (pagerState.currentPage != state.slideIndex) {
                                vm.selectSlide(pagerState.currentPage)
                            }
                        }
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(360.dp),
                        ) { pageIdx ->
                            val slide = version.slides[pageIdx]
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(6.dp)
                                        .aspectRatio(displayRatio)
                                        .clip(RoundedCornerShape(8.dp)),
                                ) {
                                    FullImagePreview(
                                        file = File(slide.localPath),
                                        analyzer = vm.analyzer,
                                        zoom = if (pageIdx == state.slideIndex) state.zoom else 1f,
                                    )
                                    if (state.safeZone) SafeZoneOverlay()
                                }
                            }
                        }
                    }
                }
            }

            // Video timeline or photo strip
            item {
                if (asset.isVideo) {
                    if (asset.rows.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(CheckSurface)
                                .border(1.dp, CheckLine, RoundedCornerShape(8.dp))
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            val flagTimes = findings.mapNotNull { it.timeSec }.toSet()
                            asset.rows.forEach { row ->
                                val isFlag = row.dark || flagTimes.any { kotlin.math.abs(it - row.timeSec) < 0.01 }
                                val hFrac = ((10f + row.light.toFloat() / 7f) / 48f).coerceIn(0.18f, 1f)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize(1f)
                                        .clickable { seekTargetSec = row.timeSec },
                                    contentAlignment = Alignment.BottomCenter,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .fillMaxSize(hFrac)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(if (isFlag) CheckBarFlag else CheckBarOk),
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        LabeledCheck("Repeat", state.loopVideo) { vm.setLoopVideo(it) }
                        LabeledCheck("Play next", state.playNext) { vm.setPlayNext(it) }
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = formatTimestamp(state.videoPositionSec),
                            color = CheckSoft,
                            fontSize = 12.sp,
                        )
                    }
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        itemsIndexed(version.slides) { idx, slide ->
                            val slideFlags = InspectionRules.computeFindings(version, slide).size
                            val selected = idx == state.slideIndex
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) CheckLime else CheckControl)
                                    .border(1.dp, if (selected) CheckLime else CheckBorder, RoundedCornerShape(10.dp))
                                    .clickable { vm.selectSlide(idx) }
                                    .padding(4.dp),
                            ) {
                                AssetThumbnail(
                                    asset = slide,
                                    coverPath = null,
                                    analyzer = vm.analyzer,
                                    modifier = Modifier
                                        .size(width = 58.dp, height = 70.dp)
                                        .clip(RoundedCornerShape(6.dp)),
                                )
                                Text(
                                    text = "${idx + 1}" + if (slideFlags > 0) " ⚠" else "",
                                    color = if (selected) CheckLimeInk else CheckText,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        item {
                            SmallActionBtn("← Move", enabled = state.slideIndex > 0) {
                                vm.moveSlide(state.slideIndex - 1)
                            }
                        }
                        item {
                            SmallActionBtn("Make first", enabled = state.slideIndex > 0) {
                                vm.moveSlide(0)
                            }
                        }
                        item {
                            SmallActionBtn("Move →", enabled = state.slideIndex < version.slides.lastIndex) {
                                vm.moveSlide(state.slideIndex + 1)
                            }
                        }
                        item { SmallActionBtn("Replace") { onReplaceSlide() } }
                        item { SmallActionBtn("+ Slide") { onAppendSlide() } }
                    }
                }
            }

            // Cover, Safe Zone, Crop controls
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CheckSurface),
                    border = BorderStroke(1.dp, CheckLine),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val coverPath = version.coverPath
                            if (coverPath != null) {
                                var coverBmp by remember(coverPath) { mutableStateOf<Bitmap?>(null) }
                                LaunchedEffect(coverPath) {
                                    coverBmp = withContext(Dispatchers.IO) {
                                        vm.analyzer.decodeOrientedBitmap(File(coverPath), 160)
                                    }
                                }
                                coverBmp?.let {
                                    Image(
                                        bitmap = it.asImageBitmap(),
                                        contentDescription = "Cover",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(width = 48.dp, height = 48.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(1.dp, CheckLime, RoundedCornerShape(8.dp)),
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(width = 48.dp, height = 48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(CheckControl)
                                        .border(1.dp, CheckBorder, RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("No\ncover", color = CheckSoft, fontSize = 9.sp, lineHeight = 10.sp)
                                }
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = if (coverPath != null) "Cover set" else "Cover image",
                                    color = CheckText,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    item { SmallActionBtn("Add cover", onClick = onPickCover) }
                                    item {
                                        SmallActionBtn(if (asset.isVideo) "Frame as cover" else "Use slide") {
                                            vm.captureCoverOrCrop(saveAsVersion = false)
                                        }
                                    }
                                    if (coverPath != null) {
                                        item { SmallActionBtn("Remove") { vm.clearCover() } }
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            LabeledCheck("Safe zone", state.safeZone) { vm.setSafeZone(it) }
                            LabeledCheck("Crop", state.cropPreview) { vm.setCropPreview(it) }
                        }
                        if (!asset.isVideo && state.cropPreview) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Slider(
                                    value = state.zoom,
                                    onValueChange = { vm.setZoom(it) },
                                    valueRange = 1f..3f,
                                    modifier = Modifier.weight(1f),
                                    colors = SliderDefaults.colors(
                                        thumbColor = CheckLime,
                                        activeTrackColor = CheckLime,
                                    ),
                                )
                                SmallActionBtn("Save crop as v${series.versions.size + 1}") {
                                    vm.captureCoverOrCrop(saveAsVersion = true)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            TextButton(onClick = { vm.stepSlide(-1) }) {
                                Text("← Back", color = CheckSoft, fontSize = 13.sp)
                            }
                            Text(
                                text = (if (asset.isVideo) formatTimestamp(asset.durationSec)
                                else "Slide ${state.slideIndex + 1} / ${version.slides.size}") + " · ${version.language}",
                                color = CheckSoft,
                                fontSize = 12.sp,
                            )
                            TextButton(onClick = { vm.stepSlide(1) }) {
                                Text("Next →", color = CheckSoft, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            // Inspector tabs
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CheckSurface),
                    border = BorderStroke(1.dp, CheckLine),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, CheckLine, RoundedCornerShape(10.dp))
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf("Check", "Notes", "Copy").forEach { tab ->
                                val active = state.inspectorTab == tab
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (active) CheckLime else Color.Transparent)
                                        .clickable { vm.setInspectorTab(tab) }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = tab,
                                        color = if (active) CheckLimeInk else CheckText,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 14.sp,
                                    )
                                }
                            }
                        }

                        when (state.inspectorTab) {
                            "Check" -> {
                                Box {
                                    OutlinedButton(
                                        onClick = { profileMenuOpen = true },
                                        modifier = Modifier.fillMaxWidth(),
                                        border = BorderStroke(1.dp, CheckBorder),
                                    ) {
                                        Text("Profile: ${version.profile}", color = CheckText, fontSize = 14.sp)
                                    }
                                    DropdownMenu(
                                        expanded = profileMenuOpen,
                                        onDismissRequest = { profileMenuOpen = false },
                                        containerColor = CheckSurface,
                                    ) {
                                        FramingProfiles.names.forEach { p ->
                                            DropdownMenuItem(
                                                text = { Text(p, color = CheckText) },
                                                onClick = {
                                                    profileMenuOpen = false
                                                    vm.updateProfile(p)
                                                },
                                            )
                                        }
                                    }
                                }
                                if (version.profile == "Custom") {
                                    OutlinedTextField(
                                        value = customRatioDraft,
                                        onValueChange = {
                                            customRatioDraft = it
                                            vm.updateCustomRatio(it)
                                        },
                                        label = { Text("Width ÷ height", color = CheckSoft) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = darkFieldColors(),
                                    )
                                }
                                val orientation = when {
                                    asset.width == asset.height -> "Square"
                                    asset.width > asset.height -> "Landscape"
                                    else -> "Portrait"
                                }
                                val techLine = buildString {
                                    append("${asset.width} × ${asset.height} · $orientation · ${formatMiB(asset.sizeBytes)} · ${asset.mimeType}")
                                    if (asset.videoCodec != null) append(" · ${asset.videoCodec}")
                                    if (asset.fps != null) append(" · %.1f fps".format(asset.fps))
                                }
                                Text(techLine, color = CheckSoft, fontSize = 13.sp)

                                if (asset.isVideo) {
                                    OutlinedButton(
                                        onClick = onImportFullReport,
                                        modifier = Modifier.fillMaxWidth(),
                                        border = BorderStroke(1.dp, CheckBorder),
                                    ) {
                                        Text("Import FFmpeg report (check.full/1)", color = CheckText, fontSize = 13.sp)
                                    }
                                    asset.full?.let { full ->
                                        Text("Full decode · imported", color = CheckLime, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(full.summary, color = CheckSoft, fontSize = 12.sp)
                                        full.events.take(20).forEach { ev ->
                                            SmallActionBtn("▶ ${formatTimestamp(ev.timeSec)} · ${ev.label}") {
                                                seekTargetSec = ev.timeSec
                                            }
                                        }
                                    }
                                }

                                Text("Quick findings", color = CheckText, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                if (findings.isEmpty()) {
                                    Text("✓ No flags in quick checks", color = CheckLime, fontSize = 14.sp)
                                } else {
                                    findings.forEach { f ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(BorderStroke(1.dp, CheckLine), RoundedCornerShape(8.dp))
                                                .padding(10.dp),
                                        ) {
                                            Text("⚠ ${f.label}", color = CheckWarn, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                            Text(f.detail, color = CheckSoft, fontSize = 13.sp)
                                            f.timeSec?.let { t ->
                                                Spacer(Modifier.height(4.dp))
                                                SmallActionBtn("▶ ${formatTimestamp(t)}") { seekTargetSec = t }
                                            }
                                        }
                                    }
                                }

                                val peakText = when (val pk = asset.peak) {
                                    null -> "unchecked"
                                    0.0 -> "silent"
                                    else -> "%.1f dBFS".format(20.0 * log10(pk))
                                }
                                Text(
                                    text = if (asset.isVideo) {
                                        "${asset.rows.size} frame samples · Peak $peakText. Integrated loudness (LUFS) requires FFmpeg CLI."
                                    } else {
                                        "Image decode and exact duplicates. Check text and subject placement manually. OCR unavailable."
                                    },
                                    color = CheckSoft,
                                    fontSize = 12.sp,
                                )
                            }

                            "Notes" -> {
                                Text("Review · ${asset.fileName}", color = CheckText, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                val slideNotes = version.notes.filter { it.slideId == asset.id }
                                if (slideNotes.isEmpty()) {
                                    Text("No notes on this slide yet.", color = CheckSoft, fontSize = 13.sp)
                                } else {
                                    slideNotes.forEach { n ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(1.dp, CheckLine, RoundedCornerShape(8.dp))
                                                .padding(10.dp),
                                        ) {
                                            Text(
                                                "${n.author} · ${if (n.shared) "Shared copy" else "Private"}",
                                                color = if (n.shared) CheckLime else CheckSoft,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Text(n.text, color = CheckText, fontSize = 14.sp)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                n.atSec?.let { t ->
                                                    val label = formatTimestamp(t) + (n.endSec?.let { " – ${formatTimestamp(it)}" } ?: "")
                                                    SmallActionBtn(label) { seekTargetSec = t }
                                                }
                                                SmallActionBtn(if (n.done) "Reopen" else "Resolve") {
                                                    vm.toggleNoteDone(n.id)
                                                }
                                            }
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = noteDraft,
                                    onValueChange = { noteDraft = it },
                                    placeholder = { Text("Add a private note", color = CheckSoft) },
                                    modifier = Modifier.fillMaxWidth(),
                                    minLines = 3,
                                    colors = darkFieldColors(),
                                )
                                if (asset.isVideo) {
                                    LabeledCheck("At playhead (${formatTimestamp(state.videoPositionSec)})", noteTimed) {
                                        noteTimed = it
                                    }
                                    if (noteTimed) {
                                        OutlinedTextField(
                                            value = noteEnd,
                                            onValueChange = { noteEnd = it },
                                            placeholder = { Text("Optional end (seconds)", color = CheckSoft) },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = darkFieldColors(),
                                        )
                                    }
                                }
                                LabeledCheck("Include in review file", noteShared) { noteShared = it }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            vm.addNote(noteDraft, noteTimed, noteEnd, noteShared)
                                            noteDraft = ""
                                            noteEnd = ""
                                            noteShared = false
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = CheckLime, contentColor = CheckLimeInk),
                                    ) {
                                        Text("Add note", fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(onClick = onSaveSharedNotes, border = BorderStroke(1.dp, CheckBorder)) {
                                        Text("Save shared notes", color = CheckText, fontSize = 13.sp)
                                    }
                                }
                            }

                            "Copy" -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box {
                                        OutlinedButton(
                                            onClick = { langMenuOpen = true },
                                            border = BorderStroke(1.dp, CheckBorder),
                                        ) {
                                            Text("Lang: ${version.language}", color = CheckText, fontSize = 13.sp)
                                        }
                                        DropdownMenu(
                                            expanded = langMenuOpen,
                                            onDismissRequest = { langMenuOpen = false },
                                            containerColor = CheckSurface,
                                        ) {
                                            version.copyByLang.keys.forEach { l ->
                                                DropdownMenuItem(
                                                    text = { Text(l, color = CheckText) },
                                                    onClick = {
                                                        langMenuOpen = false
                                                        vm.selectLanguage(l)
                                                    },
                                                )
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = newLocale,
                                        onValueChange = { newLocale = it },
                                        placeholder = { Text("pt-BR", color = CheckSoft) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                        colors = darkFieldColors(),
                                    )
                                    SmallActionBtn("Add") {
                                        vm.addLanguage(newLocale)
                                        newLocale = ""
                                    }
                                }
                                OutlinedTextField(
                                    value = copy.title,
                                    onValueChange = { val t = it; vm.updateCopy { c -> c.copy(title = t) } },
                                    label = { Text("Title", color = CheckSoft) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = darkFieldColors(),
                                )
                                OutlinedTextField(
                                    value = copy.description,
                                    onValueChange = { val d = it; vm.updateCopy { c -> c.copy(description = d) } },
                                    label = { Text("Description", color = CheckSoft) },
                                    minLines = 3,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = darkFieldColors(),
                                )
                                OutlinedTextField(
                                    value = copy.tags,
                                    onValueChange = { val t = it; vm.updateCopy { c -> c.copy(tags = t) } },
                                    label = { Text("Hashtags", color = CheckSoft) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = darkFieldColors(),
                                )
                                SmallActionBtn("Copy caption") {
                                    copyToClipboard(context, "Caption", "${copy.description}\n${copy.tags}")
                                }
                                OutlinedTextField(
                                    value = copy.comment,
                                    onValueChange = { val cm = it; vm.updateCopy { c -> c.copy(comment = cm) } },
                                    label = { Text("First comment", color = CheckSoft) },
                                    minLines = 2,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = darkFieldColors(),
                                )
                                SmallActionBtn("Copy comment") {
                                    copyToClipboard(context, "First comment", copy.comment)
                                }
                                OutlinedTextField(
                                    value = copy.altBySlideId[asset.id].orEmpty(),
                                    onValueChange = { val alt = it; vm.updateCopy { c -> c.copy(altBySlideId = c.altBySlideId + (asset.id to alt)) } },
                                    label = { Text("Alt · ${state.slideIndex + 1}", color = CheckSoft) },
                                    minLines = 2,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = darkFieldColors(),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Persistent bottom review bar
        Surface(
            color = CheckSurface,
            border = BorderStroke(1.dp, CheckLine),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.weight(1f)) {
                    OutlinedButton(
                        onClick = { rightsMenuOpen = true },
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, CheckBorder),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    ) {
                        Text(version.rights, color = CheckText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(
                        expanded = rightsMenuOpen,
                        onDismissRequest = { rightsMenuOpen = false },
                        containerColor = CheckSurface,
                    ) {
                        RightsOptions.all.forEach { opt ->
                            DropdownMenuItem(
                                text = { Text(opt, color = CheckText) },
                                onClick = { rightsMenuOpen = false; vm.updateRights(opt) },
                            )
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    OutlinedButton(
                        onClick = { statusMenuOpen = true },
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, CheckBorder),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    ) {
                        Text(version.status, color = CheckText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(
                        expanded = statusMenuOpen,
                        onDismissRequest = { statusMenuOpen = false },
                        containerColor = CheckSurface,
                    ) {
                        ReviewStatuses.all.forEach { opt ->
                            DropdownMenuItem(
                                text = { Text(opt, color = CheckText) },
                                onClick = { statusMenuOpen = false; vm.updateStatus(opt) },
                            )
                        }
                    }
                }
                Button(
                    onClick = { vm.setShowExport(true) },
                    colors = ButtonDefaults.buttonColors(containerColor = CheckLime, contentColor = CheckLimeInk),
                    shape = RoundedCornerShape(9.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Icon(Icons.Outlined.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Export", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }

    if (showProjectAssign) {
        ProjectAssignDialog(
            currentProject = series.project,
            projects = state.allProjects(),
            title = "Project for \"${series.name}\"",
            onSelect = { proj -> vm.assignSeriesProject(series.id, proj) },
            onDismiss = { showProjectAssign = false },
        )
    }
}

@Composable
private fun VideoStage(
    asset: MediaAsset,
    ratio: Float,
    safeZone: Boolean,
    loop: Boolean,
    seekTargetSec: Double?,
    onSeekConsumed: () -> Unit,
    initialPosSec: Double,
    onPosition: (Double) -> Unit,
    onPause: (Double) -> Unit,
    onEnded: () -> Unit,
) {
    val context = LocalContext.current
    val player = remember(asset.id) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(File(asset.localPath))))
            prepare()
            if (initialPosSec > 0.0) seekTo((initialPosSec * 1000.0).toLong())
        }
    }
    LaunchedEffect(loop) {
        player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }
    LaunchedEffect(seekTargetSec) {
        if (seekTargetSec != null) {
            player.pause()
            player.seekTo((seekTargetSec * 1000.0).toLong().coerceAtLeast(0L))
            onPosition(seekTargetSec)
            onSeekConsumed()
        }
    }
    LaunchedEffect(player) {
        while (true) {
            onPosition(player.currentPosition / 1000.0)
            delay(250)
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) onPause(player.currentPosition / 1000.0)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) onEnded()
            }
        }
        player.addListener(listener)
        onDispose {
            onPause(player.currentPosition / 1000.0)
            player.removeListener(listener)
            player.release()
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(ratio.coerceIn(0.56f, 2.2f)),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        if (safeZone) SafeZoneOverlay()
    }
}

@Composable
private fun FullImagePreview(file: File, analyzer: MediaAnalyzer, zoom: Float) {
    var bmp by remember(file.absolutePath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file.absolutePath) {
        bmp = withContext(Dispatchers.IO) { analyzer.decodeOrientedBitmap(file, 1600) }
    }
    val current = bmp
    if (current != null) {
        Image(
            bitmap = current.asImageBitmap(),
            contentDescription = file.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                },
        )
    }
}

@Composable
private fun SafeZoneOverlay() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, top = 28.dp, end = 28.dp, bottom = 48.dp)
            .border(1.5.dp, CheckLime.copy(alpha = 0.85f), RoundedCornerShape(4.dp)),
    )
}

@Composable
private fun LabeledCheck(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clickable { onToggle(!checked) },
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onToggle,
            colors = CheckboxDefaults.colors(
                checkedColor = CheckLime,
                checkmarkColor = CheckLimeInk,
                uncheckedColor = CheckSoft,
            ),
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(label, color = CheckText, fontSize = 12.sp)
    }
}

@Composable
private fun SmallActionBtn(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        border = BorderStroke(1.dp, CheckBorder),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(label, color = if (enabled) CheckText else CheckSoft, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun darkFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = CheckLime,
    unfocusedBorderColor = CheckBorder,
    focusedTextColor = CheckText,
    unfocusedTextColor = CheckText,
    focusedContainerColor = CheckControl,
    unfocusedContainerColor = CheckControl,
    focusedLabelColor = CheckLime,
    unfocusedLabelColor = CheckSoft,
)

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
