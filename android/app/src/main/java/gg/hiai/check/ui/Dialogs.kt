package gg.hiai.check.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gg.hiai.check.BuildConfig
import gg.hiai.check.ui.theme.CheckBorder
import gg.hiai.check.ui.theme.CheckLime
import gg.hiai.check.ui.theme.CheckLimeInk
import gg.hiai.check.ui.theme.CheckSoft
import gg.hiai.check.ui.theme.CheckSurface
import gg.hiai.check.ui.theme.CheckText
import gg.hiai.check.ui.theme.CheckWarn

@Composable
fun ExportDialog(
    state: CheckUiState,
    onToggleIncludeOriginals: (Boolean) -> Unit,
    onExportOriginal: () -> Unit,
    onExportCover: () -> Unit,
    onExportText: () -> Unit,
    onExportJson: () -> Unit,
    onSaveZip: () -> Unit,
    onShareZip: () -> Unit,
    onDismiss: () -> Unit,
) {
    val v = state.currentVersion ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CheckSurface,
        title = { Text("Export · ${v.language}", color = CheckText, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Private notes stay on this device. Original files may contain location or camera metadata.",
                    color = CheckSoft,
                    fontSize = 13.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onExportOriginal,
                        border = BorderStroke(1.dp, CheckBorder),
                        modifier = Modifier.weight(1f),
                    ) { Text("Original", color = CheckText, fontSize = 12.sp) }
                    if (v.coverPath != null) {
                        OutlinedButton(
                            onClick = onExportCover,
                            border = BorderStroke(1.dp, CheckBorder),
                            modifier = Modifier.weight(1f),
                        ) { Text("Cover", color = CheckText, fontSize = 12.sp) }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onExportText,
                        border = BorderStroke(1.dp, CheckBorder),
                        modifier = Modifier.weight(1f),
                    ) { Text("Text", color = CheckText, fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = onExportJson,
                        border = BorderStroke(1.dp, CheckBorder),
                        modifier = Modifier.weight(1f),
                    ) { Text("JSON", color = CheckText, fontSize = 12.sp) }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { onToggleIncludeOriginals(!state.includeOriginals) },
                ) {
                    Checkbox(
                        checked = state.includeOriginals,
                        onCheckedChange = onToggleIncludeOriginals,
                        colors = CheckboxDefaults.colors(checkedColor = CheckLime, checkmarkColor = CheckLimeInk),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Include originals in check/1 ZIP", color = CheckText, fontSize = 13.sp)
                }
                Text(
                    "No connected destination. A review status is never a publication approval.",
                    color = CheckWarn,
                    fontSize = 12.sp,
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onShareZip,
                    border = BorderStroke(1.dp, CheckBorder),
                    shape = RoundedCornerShape(9.dp),
                ) {
                    Text("Share ZIP", color = CheckText, fontSize = 13.sp)
                }
                Button(
                    onClick = onSaveZip,
                    colors = ButtonDefaults.buttonColors(containerColor = CheckLime, contentColor = CheckLimeInk),
                    shape = RoundedCornerShape(9.dp),
                ) {
                    Text("Save ZIP", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = CheckSoft)
            }
        },
    )
}

@Composable
fun HelpDialog(onDismiss: () -> Unit) {
    var showLicenses by rememberSaveable { mutableStateOf(false) }
    if (showLicenses) {
        LicenseDialog { showLicenses = false }
        return
    }
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CheckSurface,
        title = { Text("On this device", color = CheckText, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "HiAi-Check ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) runs 100% locally with zero internet permissions, no accounts, and no telemetry.",
                    color = CheckText,
                    fontSize = 13.sp,
                )
                Text(
                    "Video checks sample up to 96 frames using Android hardware decoding and scan the primary audio track via MediaCodec for peak levels. For full-track integrated loudness (LUFS), import a check.full/1 report from the open-source CLI.",
                    color = CheckSoft,
                    fontSize = 13.sp,
                )
                Text(
                    "Framing profiles and safe-zone overlays are editorial guides. Always inspect crops and text placement manually. Keep backups of originals before uninstalling.",
                    color = CheckSoft,
                    fontSize = 13.sp,
                )
                OutlinedButton(onClick = { showLicenses = true }) {
                    Text("Open-source licenses", color = CheckLime)
                }
                Spacer(Modifier.height(2.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Privacy policy",
                        color = CheckLime,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://hiai.gg/check/privacy")))
                            }
                        },
                    )
                    Text(
                        "Terms",
                        color = CheckLime,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://hiai.gg/check/terms")))
                            }
                        },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = CheckLime, contentColor = CheckLimeInk),
            ) {
                Text("Close", fontWeight = FontWeight.Bold)
            }
        },
    )
}

@Composable
private fun LicenseDialog(onBack: () -> Unit) {
    val entries = remember {
        linkedMapOf(
            "NOTICE.txt" to "Credits and notices",
            "MIT.txt" to "HiAi-Check · MIT",
            "components.txt" to "Android dependencies",
            "Apache-2.0.txt" to "Apache License 2.0",
            "BSL-1.0.txt" to "Boost Software License 1.0",
        )
    }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val back: () -> Unit = { if (selected == null) onBack() else selected = null }
    val file = selected
    val assets = LocalContext.current.assets
    AlertDialog(
        onDismissRequest = back,
        containerColor = CheckSurface,
        title = {
            Text(
                file?.let { entries[it] } ?: "Open-source licenses",
                color = CheckText,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            if (file == null) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    entries.forEach { (name, label) ->
                        TextButton(onClick = { selected = name }, modifier = Modifier.fillMaxWidth()) {
                            Text(label, color = CheckLime)
                        }
                    }
                }
            } else {
                val content = remember(assets, file) {
                    assets.open("licenses/$file").bufferedReader().use { it.readText() }
                }
                Text(
                    content, modifier = Modifier.verticalScroll(rememberScrollState()),
                    color = CheckText, fontSize = 14.sp, lineHeight = 20.sp,
                )
            }
        },
                confirmButton = {
            TextButton(onClick = back) { Text("Back", color = CheckLime) }
        },
    )
}

@Composable
fun ProjectAssignDialog(
    currentProject: String,
    projects: List<String>,
    title: String = "Assign project",
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CheckSurface,
        title = { Text(title, color = CheckText, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    onClick = { onSelect(""); onDismiss() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (currentProject.isEmpty()) "✓ Unsorted (no project)" else "Unsorted (no project)",
                        color = if (currentProject.isEmpty()) CheckLime else CheckText,
                    )
                }
                projects.forEach { proj ->
                    val selected = proj.equals(currentProject, ignoreCase = true)
                    TextButton(
                        onClick = { onSelect(proj); onDismiss() },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (selected) "✓ $proj" else proj,
                            color = if (selected) CheckLime else CheckText,
                        )
                    }
                }
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("New project name", color = CheckSoft) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CheckLime,
                        unfocusedBorderColor = CheckBorder,
                        focusedTextColor = CheckText,
                        unfocusedTextColor = CheckText,
                    ),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = newName.trim()
                    if (trimmed.isNotEmpty()) onSelect(trimmed)
                    onDismiss()
                },
                enabled = newName.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = CheckLime, contentColor = CheckLimeInk),
            ) {
                Text("Create & move", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = CheckSoft) }
        },
    )
}

@Composable
fun ProjectNameDialog(
    title: String,
    initialValue: String = "",
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by rememberSaveable { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CheckSurface,
        title = { Text(title, color = CheckText, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                placeholder = { Text("Client or campaign name", color = CheckSoft) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CheckLime,
                    unfocusedBorderColor = CheckBorder,
                    focusedTextColor = CheckText,
                    unfocusedTextColor = CheckText,
                ),
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = value.trim()
                    if (trimmed.isNotEmpty()) onConfirm(trimmed)
                    onDismiss()
                },
                enabled = value.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = CheckLime, contentColor = CheckLimeInk),
            ) {
                Text(confirmLabel, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = CheckSoft) }
        },
    )
}
