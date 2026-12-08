@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.scanku.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.compose.material.icons.filled.Close

/** Mengurutkan ulang, memisahkan, dan menghapus halaman dalam satu dokumen. */
@Composable
fun PageManagerScreen(vm: MainViewModel, nav: NavHostController, docId: Long) {
    val ctx = LocalContext.current
    val pagesFlow = remember(docId) { vm.pages(docId) }
    val docFlow = remember(docId) { vm.document(docId) }
    val pages by pagesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val doc by docFlow.collectAsStateWithLifecycle(initialValue = null)
    val selected = remember { mutableStateListOf<Long>() }

    var splitDialog by remember { mutableStateOf(false) }
    var deleteDialog by remember { mutableStateOf(false) }

    fun move(delta: Int) {
        val id = selected.singleOrNull() ?: return
        val idx = pages.indexOfFirst { it.id == id }
        val to = idx + delta
        if (idx < 0 || to !in pages.indices) return
        val ids = pages.map { it.id }.toMutableList()
        ids.add(to, ids.removeAt(idx))
        vm.reorderPages(docId, ids)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(if (selected.isEmpty()) "Atur halaman" else "${selected.size} dipilih")
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (selected.isNotEmpty()) selected.clear() else nav.popBackStack()
                    }) {
                        Icon(
                            if (selected.isNotEmpty()) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack,
                            "Kembali"
                        )
                    }
                },
                actions = {
                    if (selected.size == 1) {
                        IconButton(onClick = { move(-1) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geser maju") }
                        IconButton(onClick = { move(1) }) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "Geser mundur") }
                    }
                    if (selected.isNotEmpty()) {
                        IconButton(onClick = { splitDialog = true }) { Icon(Icons.Default.ContentCut, "Pisahkan") }
                        IconButton(onClick = {
                            if (selected.size >= pages.size) {
                                ctx.toast("Dokumen harus menyisakan minimal 1 halaman.")
                            } else deleteDialog = true
                        }) { Icon(Icons.Default.Delete, "Hapus") }
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                "Ketuk halaman untuk memilih. Pilih satu halaman lalu gunakan panah untuk mengubah urutan, " +
                    "atau pilih beberapa untuk dipisahkan menjadi dokumen baru.",
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LazyVerticalGrid(
                columns = GridCells.Adaptive(108.dp),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(pages, key = { _, p -> p.id }) { i, p ->
                    val sel = p.id in selected
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(0.72f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White)
                            .then(
                                if (sel) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                                else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                            )
                            .combinedClickable(
                                onClick = { if (sel) selected.remove(p.id) else selected.add(p.id) },
                                onLongClick = { if (!sel) selected.add(p.id) }
                            )
                    ) {
                        ThumbImage(p.thumbPath, Modifier.fillMaxSize())
                        Box(
                            Modifier.align(Alignment.BottomStart)
                                .background(Color(0xAA000000), RoundedCornerShape(topEnd = 8.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) { Text("${i + 1}", color = Color.White, style = MaterialTheme.typography.labelMedium) }
                        if (sel) {
                            Icon(
                                Icons.Default.CheckCircle, null,
                                Modifier.align(Alignment.TopEnd).padding(4.dp).size(24.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }

    if (splitDialog) {
        TextInputDialog(
            title = "Pisahkan ke dokumen baru", label = "Judul dokumen baru",
            initial = "${doc?.title ?: "Dokumen"} (bagian)", confirmText = "Pisahkan",
            onDismiss = { splitDialog = false },
            onConfirm = { title ->
                splitDialog = false
                val ids = pages.filter { it.id in selected }.map { it.id }
                selected.clear()
                vm.splitPages(ids, title) { nav.navigate(Routes.doc(it)) { popUpTo(Routes.HOME) } }
            }
        )
    }
    if (deleteDialog) {
        ConfirmDialog(
            title = "Hapus ${selected.size} halaman?",
            text = "Halaman terpilih akan dihapus permanen.",
            confirmText = "Hapus",
            onDismiss = { deleteDialog = false },
            onConfirm = {
                deleteDialog = false
                vm.deletePages(selected.toList())
                selected.clear()
            }
        )
    }
}
