@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.scanku.app.ui

import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.scanku.app.data.AppSettings
import com.scanku.app.data.DocType
import com.scanku.app.data.PageEntity
import com.scanku.app.data.PageSize
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import androidx.compose.material.icons.filled.Check

private enum class PdfTarget { SHARE, SAVE, PRINT, OPEN }
private enum class TextTarget { TXT, DOCX }

@Composable
fun DocScreen(vm: MainViewModel, nav: NavHostController, docId: Long) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val container = vm.container
    val export = container.exportManager

    val docFlow = remember(docId) { vm.document(docId) }
    val pagesFlow = remember(docId) { vm.pages(docId) }
    val docTagsFlow = remember(docId) { vm.tagsForDoc(docId) }
    val doc by docFlow.collectAsStateWithLifecycle(initialValue = null)
    val pages by pagesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val docTags by docTagsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val allTags by vm.tags.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    val pagerState = rememberPagerState { pages.size }
    val current = pagerState.currentPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val page: PageEntity? = pages.getOrNull(current)

    var menu by remember { mutableStateOf(false) }
    var shareSheet by remember { mutableStateOf(false) }
    var renameDialog by remember { mutableStateOf(false) }
    var tagDialog by remember { mutableStateOf(false) }
    var folderDialog by remember { mutableStateOf(false) }
    var deleteDocDialog by remember { mutableStateOf(false) }
    var deletePageDialog by remember { mutableStateOf(false) }
    var pdfDialogFor by remember { mutableStateOf<PdfTarget?>(null) }
    var pendingSave by remember { mutableStateOf<File?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val f = pendingSave
        if (uri != null && f != null) {
            scope.launch {
                runCatching { export.copyToUri(f, uri) }
                    .onSuccess { ctx.toast("PDF tersimpan") }
                    .onFailure { ctx.toast("Gagal menyimpan: ${it.message}") }
            }
        }
        pendingSave = null
    }

    fun runPdf(target: PdfTarget, s: AppSettings, searchable: Boolean, numbers: Boolean) {
        val d = doc ?: return
        val list = pages
        scope.launch {
            vm.busy.value = "Membuat PDF…"
            try {
                val file = export.exportPdf(d.title, list, s, searchable, numbers) { done, total ->
                    vm.busy.value = "Membuat PDF… $done/$total"
                }
                vm.busy.value = null
                when (target) {
                    PdfTarget.SHARE -> ctx.startActivity(export.shareIntent(listOf(file), "application/pdf"))
                    PdfTarget.SAVE -> {
                        pendingSave = file
                        saveLauncher.launch("${export.safeName(d.title)}.pdf")
                    }
                    PdfTarget.OPEN -> runCatching {
                        ctx.startActivity(export.viewIntent(file, "application/pdf"))
                    }.onFailure { ctx.toast("Tidak ada aplikasi pembuka PDF") }
                    PdfTarget.PRINT -> {
                        val pm = (ctx.findActivity() ?: ctx).getSystemService(Context.PRINT_SERVICE) as PrintManager
                        pm.print(d.title, PdfPrintAdapter(file), null)
                    }
                }
            } catch (e: Exception) {
                vm.busy.value = null
                ctx.toast("Gagal membuat PDF: ${e.message}")
            }
        }
    }

    fun runText(target: TextTarget) {
        val d = doc ?: return
        val list = pages
        scope.launch {
            vm.busy.value = "Mengenali teks…"
            try {
                val texts = list.mapIndexed { i, p ->
                    vm.busy.value = "Mengenali teks… ${i + 1}/${list.size}"
                    container.ocrService.ensurePage(p.id)
                }
                val file = if (target == TextTarget.TXT) {
                    export.exportText(d.title, texts.joinToString("\n\n"))
                } else {
                    export.exportDocx(d.title, texts)
                }
                vm.busy.value = null
                val mime = if (target == TextTarget.TXT) "text/plain"
                else "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                ctx.startActivity(export.shareIntent(listOf(file), mime))
            } catch (e: Exception) {
                vm.busy.value = null
                ctx.toast("Gagal: ${e.message}")
            }
        }
    }

    fun runImages(zip: Boolean, onlyCurrent: Boolean) {
        val d = doc ?: return
        val list = if (onlyCurrent) listOfNotNull(page) else pages
        scope.launch {
            vm.busy.value = "Menyiapkan gambar…"
            try {
                if (zip) {
                    val f = export.exportZip(d.title, list)
                    ctx.startActivity(export.shareIntent(listOf(f), "application/zip"))
                } else {
                    val files = export.exportImages(d.title, list)
                    ctx.startActivity(export.shareIntent(files, "image/jpeg"))
                }
            } catch (e: Exception) {
                ctx.toast("Gagal: ${e.message}")
            } finally {
                vm.busy.value = null
            }
        }
    }

    fun saveToGallery() {
        val d = doc ?: return
        val p = page ?: return
        scope.launch {
            val ok = export.saveImageToGallery(File(p.finalPath), "${export.safeName(d.title)}_${current + 1}")
            ctx.toast(if (ok) "Tersimpan di Galeri (Pictures/ScanKu)" else "Tidak dapat menyimpan; gunakan Bagikan.")
        }
    }

    // ───── Tampilan ─────
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column(Modifier.clickable { renameDialog = true }) {
                    Text(doc?.title ?: "", maxLines = 1, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (pages.isEmpty()) "" else "Halaman ${current + 1} dari ${pages.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            navigationIcon = {
                IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") }
            },
            actions = {
                val fav = doc?.isFavorite == true
                IconButton(onClick = { vm.setFavorite(docId, !fav) }) {
                    Icon(
                        if (fav) Icons.Default.Star else Icons.Default.StarBorder, "Favorit",
                        tint = if (fav) androidx.compose.ui.graphics.Color(0xFFF9AB00) else MaterialTheme.colorScheme.onSurface
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Menu") }
                    DropdownMenu(menu, { menu = false }) {
                        @Composable
                        fun item(label: String, onClick: () -> Unit) {
                            DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; onClick() })
                        }
                        item("Ubah nama") { renameDialog = true }
                        item("Tambah halaman (kamera)") {
                            vm.startSession(DocType.from(doc?.type), targetDocId = docId)
                            nav.navigate(Routes.CAMERA)
                        }
                        item("Atur halaman (urutkan, pisah)") { nav.navigate(Routes.pages(docId)) }
                        item("Tag") { tagDialog = true }
                        item("Pindahkan ke folder") { folderDialog = true }
                        item(if (doc?.isLocked == true) "Buka kunci dokumen" else "Kunci dokumen") {
                            val locking = doc?.isLocked != true
                            if (locking && !BiometricHelper.canAuthenticate(ctx)) {
                                ctx.toast("Aktifkan kunci layar (PIN/pola/sidik jari) di pengaturan perangkat dulu.")
                            } else {
                                vm.setLocked(docId, locking)
                                ctx.toast(if (locking) "Dokumen dikunci" else "Kunci dibuka")
                            }
                        }
                        item("Simpan halaman ke Galeri") { saveToGallery() }
                        item("Cetak") { pdfDialogFor = PdfTarget.PRINT }
                        item("Gandakan dokumen") { vm.duplicate(docId) }
                        item("Hapus halaman ini") {
                            if (pages.size <= 1) ctx.toast("Dokumen harus punya minimal 1 halaman. Hapus dokumennya saja.")
                            else deletePageDialog = true
                        }
                        item("Hapus dokumen") { deleteDocDialog = true }
                    }
                }
            }
        )

        if (pages.isEmpty()) {
            EmptyState("Dokumen ini belum punya halaman.")
        } else {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                key = { pages.getOrNull(it)?.id ?: it }
            ) { i ->
                val p = pages.getOrNull(i)
                if (p != null) ZoomableImage(p.finalPath)
            }
        }

        if (docTags.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                docTags.forEach { t ->
                    FilterChip(
                        selected = true, onClick = { tagDialog = true },
                        label = { Text(t.name) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Label, null, Modifier.size(16.dp)) }
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            ToolButton(Icons.Default.Crop, "Edit") {
                page?.let {
                    vm.beginEditPage(it)
                    nav.navigate(Routes.REVIEW)
                }
            }
            ToolButton(Icons.Default.Brush, "Anotasi") { page?.let { nav.navigate(Routes.annotate(it.id)) } }
            ToolButton(Icons.Default.TextFields, "Teks") { page?.let { nav.navigate(Routes.ocr(it.id)) } }
            ToolButton(Icons.Default.ViewModule, "Halaman") { nav.navigate(Routes.pages(docId)) }
            ToolButton(Icons.Default.Share, "Bagikan") { shareSheet = true }
        }
    }

    // ───── Lembar bagikan ─────
    if (shareSheet) {
        ModalBottomSheet(onDismissRequest = { shareSheet = false }) {
            Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
                Text(
                    "Bagikan / Ekspor", Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.titleMedium
                )
                @Composable
                fun row(label: String, sub: String, onClick: () -> Unit) {
                    Column(
                        Modifier.fillMaxWidth().clickable { shareSheet = false; onClick() }
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                        Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                row("Bagikan PDF", "Atur ukuran kertas & kualitas") { pdfDialogFor = PdfTarget.SHARE }
                row("Simpan PDF ke perangkat", "Pilih lokasi penyimpanan") { pdfDialogFor = PdfTarget.SAVE }
                row("Buka PDF", "Lihat dengan aplikasi PDF") { pdfDialogFor = PdfTarget.OPEN }
                row("Cetak", "Kirim ke printer") { pdfDialogFor = PdfTarget.PRINT }
                row("Halaman ini (JPG)", "Gambar halaman yang sedang dibuka") { runImages(zip = false, onlyCurrent = true) }
                row("Semua halaman (JPG)", "Satu gambar per halaman") { runImages(zip = false, onlyCurrent = false) }
                row("ZIP gambar", "Semua halaman dalam satu berkas") { runImages(zip = true, onlyCurrent = false) }
                row("Teks (TXT)", "Hasil OCR seluruh halaman") { runText(TextTarget.TXT) }
                row("Word (DOCX)", "Hasil OCR seluruh halaman") { runText(TextTarget.DOCX) }
            }
        }
    }

    pdfDialogFor?.let { target ->
        settings?.let { s ->
            PdfOptionsDialog(
                initial = s,
                onDismiss = { pdfDialogFor = null },
                onConfirm = { ns, searchable, numbers ->
                    pdfDialogFor = null
                    runPdf(target, ns, searchable, numbers)
                }
            )
        }
    }

    if (renameDialog) {
        TextInputDialog(
            title = "Ubah nama dokumen", label = "Judul", initial = doc?.title ?: "",
            onDismiss = { renameDialog = false },
            onConfirm = { vm.rename(docId, it); renameDialog = false }
        )
    }
    if (tagDialog) {
        TagDialog(
            allTags = allTags.map { it.id to it.name },
            assigned = docTags.map { it.id }.toSet(),
            onToggle = { id, on -> vm.setTagAssigned(docId, id, on) },
            onCreate = { vm.createTagAndAssign(docId, it) },
            onDismiss = { tagDialog = false }
        )
    }
    if (folderDialog) {
        FolderPickerDialog(
            folders = folders,
            onDismiss = { folderDialog = false },
            onPick = { vm.moveToFolder(listOf(docId), it); folderDialog = false },
            onCreate = { name ->
                folderDialog = false
                vm.createFolder(name) { vm.moveToFolder(listOf(docId), it) }
            }
        )
    }
    if (deleteDocDialog) {
        ConfirmDialog(
            title = "Hapus dokumen?",
            text = "Dokumen dipindahkan ke Tempat Sampah dan dihapus permanen setelah 30 hari.",
            confirmText = "Hapus",
            onDismiss = { deleteDocDialog = false },
            onConfirm = {
                deleteDocDialog = false
                vm.trash(listOf(docId))
                nav.popBackStack()
            }
        )
    }
    if (deletePageDialog && page != null) {
        ConfirmDialog(
            title = "Hapus halaman ${current + 1}?",
            text = "Halaman ini akan dihapus permanen.",
            confirmText = "Hapus",
            onDismiss = { deletePageDialog = false },
            onConfirm = { vm.deletePage(page.id); deletePageDialog = false }
        )
    }
}

/** Gambar dengan cubit-untuk-zoom & ketuk dua kali; geser satu jari tetap berpindah halaman saat tidak di-zoom. */
@Composable
fun ZoomableImage(path: String) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    fun clamp(o: Offset, s: Float): Offset {
        val mx = (s - 1f) * size.width / 2f
        val my = (s - 1f) * size.height / 2f
        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
    }

    Box(
        Modifier.fillMaxSize().clipToBounds().padding(8.dp)
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.size > 1 || scale > 1f) {
                            val z = event.calculateZoom()
                            val pan = event.calculatePan()
                            scale = (scale * z).coerceIn(1f, 5f)
                            offset = if (scale <= 1f) Offset.Zero else clamp(offset + pan, scale)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) {
                        scale = 1f
                        offset = Offset.Zero
                    } else {
                        scale = 2.5f
                    }
                })
            },
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = File(path),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer(
                scaleX = scale, scaleY = scale,
                translationX = offset.x, translationY = offset.y
            )
        )
    }
}

@Composable
private fun PdfOptionsDialog(
    initial: AppSettings,
    onDismiss: () -> Unit,
    onConfirm: (AppSettings, searchable: Boolean, pageNumbers: Boolean) -> Unit
) {
    var size by remember { mutableStateOf(initial.pageSize) }
    var quality by remember { mutableFloatStateOf(initial.pdfQuality.toFloat()) }
    var margin by remember { mutableFloatStateOf(initial.pdfMargin.toFloat()) }
    var searchable by remember { mutableStateOf(initial.searchableMinPdf) }
    var numbers by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Opsi PDF") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Ukuran kertas", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PageSize.values().forEach { ps ->
                        FilterChip(selected = size == ps, onClick = { size = ps }, label = { Text(ps.label) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Kualitas gambar: ${quality.toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(value = quality, onValueChange = { quality = it }, valueRange = 30f..100f)
                Text("Margin: ${margin.toInt()} pt", style = MaterialTheme.typography.labelMedium)
                Slider(value = margin, onValueChange = { margin = it }, valueRange = 0f..72f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("PDF dapat dicari (OCR)")
                        Text(
                            "Teks bisa dicari & disalin; proses lebih lama",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = searchable, onCheckedChange = { searchable = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Nomor halaman", Modifier.weight(1f))
                    Switch(checked = numbers, onCheckedChange = { numbers = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm(
                    initial.copy(pageSize = size, pdfQuality = quality.toInt(), pdfMargin = margin.toInt()),
                    searchable, numbers
                )
            }) { Text("Lanjut") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun TagDialog(
    allTags: List<Pair<Long, String>>,
    assigned: Set<Long>,
    onToggle: (Long, Boolean) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newTag by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tag dokumen") },
        text = {
            Column {
                LazyColumn(Modifier.height(200.dp)) {
                    items(allTags) { (id, name) ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onToggle(id, id !in assigned) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = id in assigned, onCheckedChange = { onToggle(id, it) })
                            Text(name)
                        }
                    }
                }
                OutlinedTextField(
                    value = newTag, onValueChange = { newTag = it },
                    label = { Text("Tag baru") }, singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = {
                            if (newTag.isNotBlank()) {
                                onCreate(newTag.trim())
                                newTag = ""
                            }
                        }) { Icon(Icons.Default.Check, "Tambah") }
                    }
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Selesai") } }
    )
}

/** Adapter cetak untuk berkas PDF yang sudah jadi. */
private class PdfPrintAdapter(private val file: File) : PrintDocumentAdapter() {
    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes?,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        callback.onLayoutFinished(
            PrintDocumentInfo.Builder(file.name)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                .build(),
            true
        )
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback
    ) {
        try {
            FileInputStream(file).use { input ->
                FileOutputStream(destination.fileDescriptor).use { output -> input.copyTo(output) }
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.message)
        }
    }
}
