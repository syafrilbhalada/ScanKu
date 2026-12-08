@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.scanku.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.scanku.app.data.DocType
import com.scanku.app.data.DocumentListItem
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(vm: MainViewModel, nav: NavHostController) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val selected = remember { mutableStateListOf<Long>() }

    Scaffold(
        bottomBar = {
            if (selected.isEmpty()) {
                NavigationBar {
                    NavigationBarItem(
                        selected = tab == 0, onClick = { tab = 0 },
                        icon = { Icon(Icons.Default.Description, null) }, label = { Text("Dokumen") }
                    )
                    NavigationBarItem(
                        selected = tab == 1, onClick = { tab = 1 },
                        icon = { Icon(Icons.Default.Build, null) }, label = { Text("Alat") }
                    )
                    NavigationBarItem(
                        selected = tab == 2, onClick = { tab = 2 },
                        icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Pengaturan") }
                    )
                }
            }
        },
        floatingActionButton = {
            if (tab == 0 && selected.isEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = {
                        vm.startSession()
                        nav.navigate(Routes.CAMERA)
                    },
                    icon = { Icon(Icons.Default.CameraAlt, null) },
                    text = { Text("Pindai") }
                )
            }
        }
    ) { padding ->
        when (tab) {
            0 -> DocsTab(vm, nav, padding, selected)
            1 -> ToolsTab(vm, nav, padding)
            else -> SettingsTab(vm, nav, padding)
        }
    }
}

// ───────────────────────────── Tab Dokumen ─────────────────────────────

@Composable
private fun DocsTab(
    vm: MainViewModel,
    nav: NavHostController,
    padding: PaddingValues,
    selected: SnapshotStateList<Long>
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val container = vm.container

    val docs by vm.docs.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val tags by vm.tags.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()

    var gridView by rememberSaveable { mutableStateOf(true) }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }

    var newFolderDialog by remember { mutableStateOf(false) }
    var renameFolderDialog by remember { mutableStateOf(false) }
    var deleteFolderDialog by remember { mutableStateOf(false) }
    var moveDialog by remember { mutableStateOf(false) }
    var deleteDialog by remember { mutableStateOf(false) }

    val sorted = remember(docs, sort) {
        when (sort) {
            1 -> docs.sortedBy { it.title.lowercase() }
            2 -> docs.sortedBy { it.createdAt }
            else -> docs
        }
    }

    fun toggle(id: Long) {
        if (selected.contains(id)) selected.remove(id) else selected.add(id)
    }

    Column(Modifier.fillMaxSize().padding(padding)) {
        // ───── Kepala ─────
        if (selected.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selected.clear() }) { Icon(Icons.Default.Close, "Batal") }
                Text("${selected.size} dipilih", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = {
                    selected.clear()
                    selected.addAll(sorted.map { it.id })
                }) { Icon(Icons.Default.SelectAll, "Pilih semua") }
                IconButton(onClick = {
                    val makeFav = sorted.filter { it.id in selected }.any { !it.isFavorite }
                    selected.forEach { vm.setFavorite(it, makeFav) }
                    selected.clear()
                }) { Icon(Icons.Default.Star, "Favorit") }
                if (selected.size >= 2) {
                    IconButton(onClick = {
                        val ids = selected.toList()
                        selected.clear()
                        vm.mergeDocuments(ids) { nav.navigate(Routes.doc(it)) }
                    }) { Icon(Icons.Default.MergeType, "Gabung") }
                }
                IconButton(onClick = {
                    val ids = selected.toList()
                    scope.launch {
                        vm.busy.value = "Membuat PDF…"
                        try {
                            val s = vm.currentSettings()
                            val files = ids.mapNotNull { id ->
                                val doc = vm.repo.getDocument(id) ?: return@mapNotNull null
                                val pages = vm.repo.getPages(id)
                                if (pages.isEmpty()) null
                                else container.exportManager.exportPdf(
                                    "${doc.title}${if (ids.size > 1) "_$id" else ""}", pages, s
                                )
                            }
                            if (files.isNotEmpty()) {
                                ctx.startActivity(container.exportManager.shareIntent(files, "application/pdf"))
                            }
                        } catch (e: Exception) {
                            ctx.toast("Gagal membuat PDF: ${e.message}")
                        } finally {
                            vm.busy.value = null
                        }
                    }
                }) { Icon(Icons.Default.Share, "Bagikan PDF") }
                IconButton(onClick = { moveDialog = true }) { Icon(Icons.Default.DriveFileMove, "Pindahkan") }
                IconButton(onClick = { deleteDialog = true }) { Icon(Icons.Default.Delete, "Hapus") }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "ScanKu", Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                IconButton(onClick = {
                    searchOpen = !searchOpen
                    if (!searchOpen) vm.query.value = ""
                }) { Icon(Icons.Default.Search, "Cari") }
                IconButton(onClick = { gridView = !gridView }) {
                    Icon(if (gridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.ViewModule, "Tampilan")
                }
                Box {
                    IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Urutkan") }
                    DropdownMenu(sortMenu, { sortMenu = false }) {
                        listOf("Terbaru diubah", "Nama A–Z", "Terlama dibuat").forEachIndexed { i, label ->
                            DropdownMenuItem(
                                text = { Text((if (sort == i) "✓ " else "    ") + label) },
                                onClick = { sort = i; sortMenu = false }
                            )
                        }
                    }
                }
                if (filter is DocFilter.InFolder || filter is DocFilter.WithTag) {
                    Box {
                        IconButton(onClick = { moreMenu = true }) { Icon(Icons.Default.MoreVert, "Lainnya") }
                        DropdownMenu(moreMenu, { moreMenu = false }) {
                            if (filter is DocFilter.InFolder) {
                                DropdownMenuItem(
                                    text = { Text("Ubah nama folder") },
                                    onClick = { moreMenu = false; renameFolderDialog = true }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(if (filter is DocFilter.InFolder) "Hapus folder" else "Hapus tag") },
                                onClick = { moreMenu = false; deleteFolderDialog = true }
                            )
                        }
                    }
                }
            }
            if (searchOpen) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { vm.query.value = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    placeholder = { Text("Cari judul atau isi teks (OCR)…") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Default.Close, "Hapus") }
                        }
                    }
                )
            }
        }

        // ───── Filter folder / tag ─────
        if (selected.isEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = filter == DocFilter.All, onClick = { vm.filter.value = DocFilter.All },
                        label = { Text("Semua") }
                    )
                }
                item {
                    FilterChip(
                        selected = filter == DocFilter.Favorites,
                        onClick = { vm.filter.value = DocFilter.Favorites },
                        label = { Text("Favorit") },
                        leadingIcon = { Icon(Icons.Default.Star, null, Modifier.size(18.dp)) }
                    )
                }
                items(folders) { f ->
                    FilterChip(
                        selected = (filter as? DocFilter.InFolder)?.id == f.id,
                        onClick = { vm.filter.value = DocFilter.InFolder(f.id) },
                        label = { Text(f.name) },
                        leadingIcon = { Icon(Icons.Default.Folder, null, Modifier.size(18.dp)) }
                    )
                }
                items(tags) { t ->
                    FilterChip(
                        selected = (filter as? DocFilter.WithTag)?.id == t.id,
                        onClick = { vm.filter.value = DocFilter.WithTag(t.id) },
                        label = { Text(t.name) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Label, null, Modifier.size(18.dp)) }
                    )
                }
                item {
                    AssistChip(
                        onClick = { newFolderDialog = true },
                        label = { Text("Folder baru") },
                        leadingIcon = { Icon(Icons.Default.CreateNewFolder, null, Modifier.size(18.dp)) }
                    )
                }
            }
        }

        // ───── Daftar dokumen ─────
        if (sorted.isEmpty()) {
            EmptyState(
                if (query.isNotBlank()) "Tidak ada dokumen yang cocok dengan “$query”."
                else "Belum ada dokumen.\nKetuk tombol Pindai untuk mulai memindai."
            )
        } else if (gridView) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(sorted, key = { it.id }) { d ->
                    DocGridCard(
                        d, d.id in selected,
                        onClick = {
                            if (selected.isNotEmpty()) toggle(d.id) else openDocument(nav, ctx, d.id, d.isLocked)
                        },
                        onLong = { toggle(d.id) }
                    )
                }
                item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(1.dp)) }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(sorted, key = { it.id }) { d ->
                    DocListRow(
                        d, d.id in selected,
                        onClick = {
                            if (selected.isNotEmpty()) toggle(d.id) else openDocument(nav, ctx, d.id, d.isLocked)
                        },
                        onLong = { toggle(d.id) }
                    )
                }
            }
        }
    }

    // ───── Dialog ─────
    if (newFolderDialog) {
        TextInputDialog(
            title = "Folder baru", label = "Nama folder", confirmText = "Buat",
            onDismiss = { newFolderDialog = false },
            onConfirm = { name ->
                newFolderDialog = false
                vm.createFolder(name) { vm.filter.value = DocFilter.InFolder(it) }
            }
        )
    }
    val currentFolder = (filter as? DocFilter.InFolder)?.let { f -> folders.firstOrNull { it.id == f.id } }
    if (renameFolderDialog && currentFolder != null) {
        TextInputDialog(
            title = "Ubah nama folder", label = "Nama folder", initial = currentFolder.name,
            onDismiss = { renameFolderDialog = false },
            onConfirm = { vm.renameFolder(currentFolder.id, it); renameFolderDialog = false }
        )
    }
    if (deleteFolderDialog) {
        val f = filter
        ConfirmDialog(
            title = if (f is DocFilter.InFolder) "Hapus folder?" else "Hapus tag?",
            text = if (f is DocFilter.InFolder) "Dokumen di dalamnya tidak dihapus; hanya dikeluarkan dari folder."
            else "Tag akan dilepas dari semua dokumen.",
            confirmText = "Hapus",
            onDismiss = { deleteFolderDialog = false },
            onConfirm = {
                deleteFolderDialog = false
                when (f) {
                    is DocFilter.InFolder -> vm.deleteFolder(f.id)
                    is DocFilter.WithTag -> vm.deleteTag(f.id)
                    else -> Unit
                }
            }
        )
    }
    if (deleteDialog) {
        ConfirmDialog(
            title = "Hapus ${selected.size} dokumen?",
            text = "Dokumen dipindahkan ke Tempat Sampah dan dihapus permanen setelah 30 hari.",
            confirmText = "Hapus",
            onDismiss = { deleteDialog = false },
            onConfirm = {
                vm.trash(selected.toList())
                selected.clear()
                deleteDialog = false
            }
        )
    }
    if (moveDialog) {
        FolderPickerDialog(
            folders = folders,
            onDismiss = { moveDialog = false },
            onPick = { folderId ->
                vm.moveToFolder(selected.toList(), folderId)
                selected.clear()
                moveDialog = false
            },
            onCreate = { name ->
                val ids = selected.toList()
                vm.createFolder(name) { newId -> vm.moveToFolder(ids, newId) }
                selected.clear()
                moveDialog = false
            }
        )
    }
}

@Composable
fun FolderPickerDialog(
    folders: List<com.scanku.app.data.FolderEntity>,
    onDismiss: () -> Unit,
    onPick: (Long?) -> Unit,
    onCreate: (String) -> Unit
) {
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        TextInputDialog(
            title = "Folder baru", label = "Nama folder", confirmText = "Buat",
            onDismiss = { creating = false },
            onConfirm = { onCreate(it) }
        )
        return
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pindahkan ke folder") },
        text = {
            LazyColumn {
                item {
                    TextButton(onClick = { onPick(null) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Tanpa folder", Modifier.fillMaxWidth())
                    }
                }
                items(folders) { f ->
                    TextButton(onClick = { onPick(f.id) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Folder, null)
                        Text("  ${f.name}", Modifier.fillMaxWidth())
                    }
                }
                item {
                    TextButton(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.CreateNewFolder, null)
                        Text("  Folder baru…", Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
fun EmptyState(message: String) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Default.Description, null, Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.outline
        )
        Spacer(Modifier.height(12.dp))
        Text(
            message, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DocGridCard(d: DocumentListItem, selected: Boolean, onClick: () -> Unit, onLong: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth()
            .then(
                if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                else Modifier
            )
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLong),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    ) {
        Box {
            DocThumb(d, Modifier.fillMaxWidth().aspectRatio(0.78f))
            DocBadges(d, selected, Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        Column(Modifier.padding(10.dp)) {
            Text(d.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text(
                "${d.pageCount} hlm • ${formatDate(d.updatedAt)}",
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DocListRow(d: DocumentListItem, selected: Boolean, onClick: () -> Unit, onLong: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth()
            .then(
                if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                else Modifier
            )
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLong),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    ) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            DocThumb(d, Modifier.width(56.dp).height(72.dp).clip(RoundedCornerShape(6.dp)))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(d.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${d.pageCount} halaman • ${formatDate(d.updatedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            DocBadges(d, selected, Modifier)
        }
    }
}

@Composable
private fun DocThumb(d: DocumentListItem, modifier: Modifier) {
    if (d.isLocked) {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Lock, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.outline)
        }
    } else if (d.coverThumb == null) {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Description, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.outline)
        }
    } else {
        ThumbImage(d.coverThumb, modifier.background(androidx.compose.ui.graphics.Color.White))
    }
}

@Composable
private fun DocBadges(d: DocumentListItem, selected: Boolean, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (d.isFavorite) Icon(Icons.Default.Star, null, Modifier.size(18.dp), tint = androidx.compose.ui.graphics.Color(0xFFF9AB00))
        if (d.isLocked) Icon(Icons.Default.Lock, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.outline)
        if (selected) Icon(Icons.Default.CheckCircle, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

// ───────────────────────────── Tab Alat ─────────────────────────────

private data class Tool(val title: String, val subtitle: String, val icon: ImageVector, val action: () -> Unit)

@Composable
private fun ToolsTab(vm: MainViewModel, nav: NavHostController, padding: PaddingValues) {
    val ctx = LocalContext.current

    val imagesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        if (uris.isNotEmpty()) {
            vm.startSession()
            vm.addImages(uris) { nav.navigate(Routes.REVIEW) }
        }
    }
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            vm.importPdf(uri) { id ->
                if (id > 0) nav.navigate(Routes.doc(id))
                else ctx.toast("PDF tidak dapat dibuka (mungkin dilindungi kata sandi).")
            }
        }
    }
    val ocrLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.prepareStandaloneOcr(uri) { nav.navigate(Routes.ocr(-1)) }
    }

    fun scan(type: DocType) {
        vm.startSession(type)
        nav.navigate(Routes.CAMERA)
    }

    val tools = listOf(
        Tool("Pindai Dokumen", "Foto + potong otomatis", Icons.Default.CameraAlt) { scan(DocType.DOCUMENT) },
        Tool("KTP / Kartu ID", "Depan & belakang satu lembar", Icons.Default.Badge) { scan(DocType.ID_CARD) },
        Tool("Struk", "Filter khusus struk", Icons.Default.Receipt) { scan(DocType.RECEIPT) },
        Tool("Papan Tulis", "Warna jelas, tanpa bayangan", Icons.Default.Edit) { scan(DocType.WHITEBOARD) },
        Tool("Kartu Nama", "Dua sisi satu lembar", Icons.Default.Contacts) { scan(DocType.BUSINESS_CARD) },
        Tool("Paspor", "Halaman identitas", Icons.Default.Book) { scan(DocType.PASSPORT) },
        Tool("Impor Gambar", "Dari galeri → PDF", Icons.Default.PhotoLibrary) {
            imagesLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        Tool("Impor PDF", "Edit, anotasi, OCR", Icons.Default.PictureAsPdf) {
            pdfLauncher.launch(arrayOf("application/pdf"))
        },
        Tool("Gambar ke Teks", "OCR offline", Icons.Default.TextFields) {
            ocrLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        Tool("QR & Barcode", "Pindai & buat QR", Icons.Default.QrCodeScanner) { nav.navigate(Routes.QR) },
        Tool("Tanda Tangan", "Buat & simpan", Icons.Default.Gesture) { nav.navigate(Routes.SIGNATURES) },
        Tool("Tempat Sampah", "Pulihkan dokumen", Icons.Default.DeleteForever) { nav.navigate(Routes.TRASH) }
    )

    Column(Modifier.fillMaxSize().padding(padding)) {
        Text(
            "Alat", Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
            style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary
        )
        Text(
            "Semua fitur gratis — tanpa watermark, tanpa batas halaman, tanpa akun.",
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(tools) { t ->
                Card(
                    Modifier.fillMaxWidth().clickable(onClick = t.action),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Icon(t.icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(t.title, style = MaterialTheme.typography.titleSmall)
                        Text(
                            t.subtitle, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
