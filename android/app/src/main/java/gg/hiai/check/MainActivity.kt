package gg.hiai.check

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.FileProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import gg.hiai.check.ui.ExportDialog
import gg.hiai.check.ui.HelpDialog
import gg.hiai.check.ui.ImportMode
import gg.hiai.check.ui.LibraryScreen
import gg.hiai.check.ui.PendingExport
import gg.hiai.check.ui.ReviewScreen
import gg.hiai.check.ui.CheckViewModel
import gg.hiai.check.ui.theme.HiAiCheckTheme
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    private val vm: CheckViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            handleIncomingShare(intent)
        }

        setContent {
            HiAiCheckTheme {
                val state by vm.state.collectAsState()
                val scope = rememberCoroutineScope()
                var pendingImportMode by remember { mutableStateOf(ImportMode.ADD) }
                var pendingExport by remember { mutableStateOf<PendingExport?>(null) }

                val openMediaLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenMultipleDocuments(),
                ) { uris ->
                    if (uris.isNotEmpty()) {
                        vm.importUris(uris, pendingImportMode)
                    }
                }

                val openSingleImageLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument(),
                ) { uri ->
                    if (uri != null) {
                        vm.importUris(listOf(uri), ImportMode.REPLACE)
                    }
                }

                val openReportLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument(),
                ) { uri ->
                    if (uri != null) vm.importFullReport(uri)
                }

                val pickCoverLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument(),
                ) { uri ->
                    if (uri != null) vm.setCustomCoverFromUri(uri)
                }

                val createDocumentLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
                ) { destUri ->
                    val payload = pendingExport
                    pendingExport = null
                    if (destUri != null && payload != null) {
                        vm.writeExportToUri(destUri, payload)
                    }
                }

                fun launchSave(payload: PendingExport, fileName: String) {
                    pendingExport = payload
                    createDocumentLauncher.launch(fileName)
                }

                BackHandler(enabled = state.selectedSeriesId != null) {
                    vm.backToLibrary()
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding(),
                ) {
                    if (state.selectedSeriesId == null || state.currentVersion == null) {
                        LibraryScreen(
                            state = state,
                            analyzer = vm.analyzer,
                            onChooseFiles = {
                                pendingImportMode = ImportMode.ADD
                                openMediaLauncher.launch(arrayOf("video/*", "image/*", "application/zip"))
                            },
                            onTrySample = { vm.loadSampleCarousel() },
                            onOpenSeries = { vm.selectSeries(it) },
                            onDeleteSeries = { vm.removeSeries(it) },
                            onAssignProject = { sid, proj -> vm.assignSeriesProject(sid, proj) },
                            onSelectProjectFilter = { vm.selectProjectFilter(it) },
                            onCreateProject = { vm.createProject(it) },
                            onRenameProject = { old, next -> vm.renameProject(old, next) },
                            onDeleteProject = { vm.deleteProject(it) },
                            onSortChange = { vm.setSortBy(it) },
                            onQueryChange = { vm.setQuery(it) },
                            onFilterChange = { vm.setFilter(it) },
                            onToggleGrid = { vm.toggleGrid() },
                            onOpenHelp = { vm.setShowHelp(true) },
                            onToggleQueueExpanded = { vm.toggleQueueExpanded() },
                            onCancelQueueItem = { vm.cancelQueueItem(it) },
                            onClearFinishedQueue = { vm.clearFinishedQueue() },
                            onDismissError = { vm.dismissError() },
                            onDismissInfo = { vm.dismissInfo() },
                        )
                    } else {
                        ReviewScreen(
                            state = state,
                            vm = vm,
                            onAddVersion = {
                                pendingImportMode = ImportMode.VERSION
                                openMediaLauncher.launch(arrayOf("video/*", "image/*", "application/zip"))
                            },
                            onReplaceSlide = {
                                openSingleImageLauncher.launch(arrayOf("image/*"))
                            },
                            onAppendSlide = {
                                pendingImportMode = ImportMode.APPEND
                                openMediaLauncher.launch(arrayOf("image/*"))
                            },
                            onPickCover = {
                                pickCoverLauncher.launch(arrayOf("image/*"))
                            },
                            onImportFullReport = {
                                openReportLauncher.launch(arrayOf("application/json", "text/plain"))
                            },
                            onSaveSharedNotes = {
                                val bytes = vm.buildSharedNotesBytes() ?: return@ReviewScreen
                                launchSave(
                                    PendingExport.BytesPayload(bytes, "application/json", "review.json"),
                                    "review.json",
                                )
                            },
                        )
                    }

                    if (state.showHelp) {
                        HelpDialog(onDismiss = { vm.setShowHelp(false) })
                    }

                    if (state.showExport) {
                        ExportDialog(
                            state = state,
                            onToggleIncludeOriginals = { vm.setIncludeOriginals(it) },
                            onExportOriginal = {
                                val a = state.currentAsset ?: return@ExportDialog
                                launchSave(
                                    PendingExport.SingleFile(File(a.localPath), a.mimeType, a.fileName),
                                    a.fileName,
                                )
                            },
                            onExportCover = {
                                val cover = state.currentVersion?.coverPath ?: return@ExportDialog
                                launchSave(
                                    PendingExport.SingleFile(File(cover), "image/jpeg", "cover.jpg"),
                                    "cover.jpg",
                                )
                            },
                            onExportText = {
                                val bytes = vm.buildTextBytes() ?: return@ExportDialog
                                launchSave(
                                    PendingExport.BytesPayload(bytes, "text/plain", "copy.txt"),
                                    "copy.txt",
                                )
                            },
                            onExportJson = {
                                val bytes = vm.buildReportBytes() ?: return@ExportDialog
                                launchSave(
                                    PendingExport.BytesPayload(bytes, "application/json", "report.json"),
                                    "report.json",
                                )
                            },
                            onSaveZip = {
                                launchSave(PendingExport.ZipPackage(state.includeOriginals), "check.zip")
                            },
                            onShareZip = {
                                vm.setShowExport(false)
                                scope.launch {
                                    runCatching {
                                        val zip = vm.buildShareableZip()
                                        val uri = FileProvider.getUriForFile(
                                            this@MainActivity,
                                            "${BuildConfig.APPLICATION_ID}.fileprovider",
                                            zip,
                                        )
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/zip"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        startActivity(Intent.createChooser(share, "Share check/1 ZIP"))
                                    }
                                }
                            },
                            onDismiss = { vm.setShowExport(false) },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShare(intent)
    }

    private fun handleIncomingShare(intent: Intent?) {
        intent ?: return
        val uris = mutableListOf<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val u = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (u != null) uris += u
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                if (list != null) uris += list.take(100)
            }
        }
        if (uris.isNotEmpty()) {
            vm.importUris(uris, ImportMode.ADD)
        }
    }
}
