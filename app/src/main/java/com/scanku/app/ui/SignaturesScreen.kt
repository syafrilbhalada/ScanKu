@file:OptIn(ExperimentalMaterial3Api::class)

package com.scanku.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.scanku.app.processing.SignatureStore
import java.io.File

private val penColors = listOf(Color(0xFF111111), Color(0xFF0B3D91), Color(0xFFB00020))

@Composable
fun SignaturesScreen(nav: NavHostController) {
    val container = rememberContainer()
    val store = container.signatureStore
    var files by remember { mutableStateOf(store.list()) }
    var creating by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<File?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Tanda tangan") },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { creating = true },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Buat baru") }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                "Tanda tangan disimpan hanya di perangkat ini dan dapat ditempel ke dokumen mana pun lewat menu Anotasi.",
                Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (files.isEmpty()) {
                EmptyState("Belum ada tanda tangan.\nKetuk “Buat baru” untuk menggambar.")
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(150.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(files, key = { it.absolutePath }) { f ->
                        Box(
                            Modifier.fillMaxWidth().height(90.dp).clip(RoundedCornerShape(10.dp))
                                .background(Color.White)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                        ) {
                            AsyncImage(
                                model = f, contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().padding(8.dp)
                            )
                            IconButton(
                                onClick = { toDelete = f },
                                modifier = Modifier.align(androidx.compose.ui.Alignment.TopEnd)
                            ) { Icon(Icons.Default.Delete, "Hapus", tint = Color.DarkGray) }
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        SignatureDialog(
            onDismiss = { creating = false },
            onSaved = {
                creating = false
                files = store.list()
            }
        )
    }
    toDelete?.let { f ->
        ConfirmDialog(
            title = "Hapus tanda tangan?", text = "Tanda tangan ini akan dihapus dari perangkat.",
            confirmText = "Hapus",
            onDismiss = { toDelete = null },
            onConfirm = {
                store.delete(f)
                files = store.list()
                toDelete = null
            }
        )
    }
}

/** Kotak gambar tanda tangan; hasilnya disimpan sebagai PNG transparan yang sudah dipangkas. */
@Composable
fun SignatureDialog(onDismiss: () -> Unit, onSaved: (File) -> Unit) {
    val ctx = LocalContext.current
    val store = rememberContainer().signatureStore
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    val current = remember { mutableStateListOf<Offset>() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var color by remember { mutableStateOf(penColors[0]) }
    val strokeColors = remember { mutableStateListOf<Color>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gambar tanda tangan") },
        text = {
            Column {
                Box(
                    Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(10.dp))
                        .background(Color.White)
                        .border(1.dp, Color.LightGray, RoundedCornerShape(10.dp))
                        .onSizeChanged { size = it }
                        .pointerInput(color) {
                            detectDragGestures(
                                onDragStart = { o ->
                                    current.clear()
                                    current.add(o)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    current.add(change.position)
                                },
                                onDragEnd = {
                                    if (current.size >= 2) {
                                        strokes.add(current.toList())
                                        strokeColors.add(color)
                                    }
                                    current.clear()
                                },
                                onDragCancel = { current.clear() }
                            )
                        }
                ) {
                    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                        val w = 4.dp.toPx()
                        fun draw(pts: List<Offset>, c: Color) {
                            if (pts.size < 2) return
                            val p = androidx.compose.ui.graphics.Path()
                            p.moveTo(pts[0].x, pts[0].y)
                            for (i in 1 until pts.size) p.lineTo(pts[i].x, pts[i].y)
                            drawPath(p, c, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                        strokes.forEachIndexed { i, s -> draw(s, strokeColors.getOrElse(i) { penColors[0] }) }
                        draw(current.toList(), color)
                    }
                }
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    penColors.forEach { c ->
                        Box(
                            Modifier.size(30.dp).clip(CircleShape).background(c)
                                .border(if (c == color) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                .clickable { color = c }
                        )
                    }
                }
                Text(
                    "Gambar dengan jari di dalam kotak putih.",
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelSmall
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (strokes.isEmpty() || size.width <= 0) {
                    ctx.toast("Gambar tanda tangan dulu")
                    return@TextButton
                }
                val bmp = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    strokeWidth = 4f * ctx.resources.displayMetrics.density
                }
                strokes.forEachIndexed { i, pts ->
                    paint.color = (strokeColors.getOrElse(i) { penColors[0] }).toArgb()
                    val path = Path()
                    path.moveTo(pts[0].x, pts[0].y)
                    for (k in 1 until pts.size) path.lineTo(pts[k].x, pts[k].y)
                    canvas.drawPath(path, paint)
                }
                val trimmed = SignatureStore.trim(bmp)
                val file = store.save(trimmed)
                if (trimmed !== bmp) trimmed.recycle()
                bmp.recycle()
                onSaved(file)
            }) { Text("Simpan") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    strokes.clear()
                    strokeColors.clear()
                    current.clear()
                }) { Text("Hapus") }
                TextButton(onClick = onDismiss) { Text("Batal") }
            }
        }
    )
}
