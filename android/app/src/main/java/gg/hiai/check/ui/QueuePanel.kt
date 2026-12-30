package gg.hiai.check.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gg.hiai.check.model.CheckQueueItem
import gg.hiai.check.model.QueueItemKind
import gg.hiai.check.model.QueueItemStatus
import gg.hiai.check.ui.theme.CheckBorder
import gg.hiai.check.ui.theme.CheckControl
import gg.hiai.check.ui.theme.CheckLime
import gg.hiai.check.ui.theme.CheckLine
import gg.hiai.check.ui.theme.CheckSoft
import gg.hiai.check.ui.theme.CheckSurface
import gg.hiai.check.ui.theme.CheckText
import gg.hiai.check.ui.theme.CheckWarn

@Composable
fun QueuePanel(
    queue: List<CheckQueueItem>,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onCancelItem: (String) -> Unit,
    onOpenResult: (String) -> Unit,
    onClearFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (queue.isEmpty()) return

    val active = queue.firstOrNull { it.status == QueueItemStatus.CHECKING }
    val pendingCount = queue.count { it.status == QueueItemStatus.QUEUED }
    val doneCount = queue.count { it.status == QueueItemStatus.DONE }
    val failedCount = queue.count { it.status == QueueItemStatus.ERROR || it.status == QueueItemStatus.CANCELLED }
    val hasFinished = doneCount > 0 || failedCount > 0

    val summary = when {
        active != null -> {
            val extra = if (pendingCount > 0) " · +$pendingCount queued" else ""
            "Checking ${active.title} · ${active.progress}%$extra"
        }
        pendingCount > 0 -> "$pendingCount queued"
        else -> buildString {
            if (doneCount > 0) append("$doneCount ready")
            if (doneCount > 0 && failedCount > 0) append(" · ")
            if (failedCount > 0) append("$failedCount stopped")
        }.ifEmpty { "Queue finished" }
    }

    Surface(
        color = CheckSurface,
        border = BorderStroke(1.dp, if (active != null) CheckLime.copy(alpha = 0.7f) else CheckLine),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleExpanded() }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = when {
                        active != null -> Icons.Outlined.Videocam
                        failedCount > 0 && doneCount == 0 -> Icons.Outlined.ErrorOutline
                        pendingCount == 0 -> Icons.Outlined.CheckCircle
                        else -> Icons.Outlined.Schedule
                    },
                    contentDescription = null,
                    tint = if (active != null || (pendingCount == 0 && doneCount > 0)) CheckLime else CheckWarn,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = summary,
                        color = CheckText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (active != null) {
                        Text(
                            text = active.stage + " · You can keep reviewing other files",
                            color = CheckSoft,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (hasFinished && !expanded) {
                    TextButton(
                        onClick = onClearFinished,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text("Clear", color = CheckSoft, fontSize = 11.sp)
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Collapse queue" else "Expand queue",
                    tint = CheckSoft,
                    modifier = Modifier.size(20.dp),
                )
            }

            if (active != null) {
                LinearProgressIndicator(
                    progress = { (active.progress / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = CheckLime,
                    trackColor = CheckControl,
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    HorizontalDivider(color = CheckLine)
                    queue.forEach { item ->
                        QueueItemRow(
                            item = item,
                            onCancel = { onCancelItem(item.id) },
                            onOpen = { item.resultSeriesId?.let(onOpenResult) },
                        )
                        HorizontalDivider(color = CheckLine.copy(alpha = 0.5f))
                    }
                    if (hasFinished) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = onClearFinished) {
                                Text("Clear finished", color = CheckSoft, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueItemRow(
    item: CheckQueueItem,
    onCancel: () -> Unit,
    onOpen: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = when (item.kind) {
                QueueItemKind.VIDEO -> Icons.Outlined.Videocam
                QueueItemKind.ZIP -> Icons.Outlined.FolderZip
                QueueItemKind.PHOTO, QueueItemKind.CAROUSEL -> Icons.Outlined.Collections
            },
            contentDescription = null,
            tint = when (item.status) {
                QueueItemStatus.DONE, QueueItemStatus.CHECKING -> CheckLime
                QueueItemStatus.ERROR -> CheckWarn
                else -> CheckSoft
            },
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = item.title,
                    color = CheckText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.project.isNotEmpty()) {
                    Surface(
                        color = CheckControl,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, CheckBorder),
                    ) {
                        Text(
                            text = item.project,
                            color = CheckSoft,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = when (item.status) {
                    QueueItemStatus.QUEUED -> "Queued"
                    QueueItemStatus.CHECKING -> "${item.stage} (${item.progress}%)"
                    QueueItemStatus.DONE -> "Ready"
                    QueueItemStatus.ERROR -> item.error ?: "Failed"
                    QueueItemStatus.CANCELLED -> "Cancelled"
                },
                color = when (item.status) {
                    QueueItemStatus.DONE -> CheckLime
                    QueueItemStatus.ERROR -> CheckWarn
                    else -> CheckSoft
                },
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.status == QueueItemStatus.CHECKING) {
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { (item.progress / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = CheckLime,
                    trackColor = CheckControl,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        when (item.status) {
            QueueItemStatus.QUEUED, QueueItemStatus.CHECKING -> {
                IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Cancel", tint = CheckWarn, modifier = Modifier.size(18.dp))
                }
            }
            QueueItemStatus.DONE -> {
                if (item.resultSeriesId != null) {
                    OutlinedButton(
                        onClick = onOpen,
                        border = BorderStroke(1.dp, CheckLime),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text("Open", color = CheckLime, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            else -> Unit
        }
    }
}
