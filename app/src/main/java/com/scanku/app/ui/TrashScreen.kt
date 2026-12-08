@file:OptIn(ExperimentalMaterial3Api::class)

package com.scanku.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Arrangement
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.scanku.app.data.DocumentListItem

@Composable
fun TrashScreen(vm: MainViewModel, nav: NavHostController) {
    val items by vm.trashed.collectAsStateWithLifecycle()
    var emptyDialog by remember { mutableStateOf(false) }
    var deleteItem by remember { mutableStateOf<DocumentListItem?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Tempat Sampah") },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") }
                },
                actions = {
                    if (items.isNotEmpty()) {
                        IconButton(onClick = { emptyDialog = true }) { Icon(Icons.Default.DeleteForever, "Kosongkan") }
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                "Dokumen di sini dihapus permanen otomatis setelah 30 hari.",
                Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (items.isEmpty()) {
                EmptyState("Tempat sampah kosong.")
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items, key = { it.id }) { d ->
                        Card(Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                ThumbImage(
                                    d.coverThumb,
                                    Modifier.width(48.dp).height(60.dp).clip(RoundedCornerShape(6.dp))
                                )
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(d.title, maxLines = 1, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${d.pageCount} halaman", style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { vm.restore(d.id) }) { Icon(Icons.Default.Restore, "Pulihkan") }
                                IconButton(onClick = { deleteItem = d }) { Icon(Icons.Default.DeleteForever, "Hapus permanen") }
                            }
                        }
                    }
                }
            }
        }
    }

    if (emptyDialog) {
        ConfirmDialog(
            title = "Kosongkan tempat sampah?", text = "Semua dokumen di sini dihapus permanen.",
            confirmText = "Kosongkan",
            onDismiss = { emptyDialog = false },
            onConfirm = { vm.emptyTrash(); emptyDialog = false }
        )
    }
    deleteItem?.let { d ->
        ConfirmDialog(
            title = "Hapus permanen?", text = "“${d.title}” tidak dapat dipulihkan lagi.",
            confirmText = "Hapus",
            onDismiss = { deleteItem = null },
            onConfirm = { vm.deleteForever(d.id); deleteItem = null }
        )
    }
}
