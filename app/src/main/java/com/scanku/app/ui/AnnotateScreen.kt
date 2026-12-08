@file:OptIn(ExperimentalMaterial3Api::class)

package com.scanku.app.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.BrandingWatermark
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.scanku.app.processing.AnnotationRenderer
import com.scanku.app.processing.BitmapUtils
import com.scanku.app.processing.Mark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.hypot

private enum class AnnotTool { PEN, HIGHLIGHT, TEXT, MOVE }

private val inkColors = listOf(
    Color(0xFF111111), Color(0xFFD93025), Color(0xFF1A73E8),
    Color(0xFF0B8043), Color(0xFFE37400), Color(0xFFFFEB3B), Color(0xFFFFFFFF)
)

@Composable
fun AnnotateScreen(vm: MainViewModel, nav: NavHostController, pageId: Long) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val container = vm.container

    var base by remember { mutableStateOf<Bitmap?>(null) }
    var existing by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(pageId) {
        withContext(Dispatchers.Default) {
            val p = vm.repo.getPage(pageId) ?: return@withContext
            base = BitmapUtils.decodeFile(p.basePath, 4096)
            existing = p.overlayPath?.let { BitmapUtils.decodeFile(it, 4096) }
        }
    }

    val marks = remember { mutableStateListOf<Mark>() }
    val redo = remember { mutableStateListOf<Mark>() }
    val cur = remember { mutableStateListOf<Float>() }
    var tool by remember { mutableStateOf(AnnotTool.PEN) }
    var color by remember { mutableStateOf(inkColors[2]) }
    var penWidth by remember { mutableFloatStateOf(0.005f) }
    var selected by remember { mutableIntStateOf(-1) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    var textPos by remember { mutableStateOf<Offset?>(null) }
    var showSignPicker by remember { mutableStateOf(false) }
    var showWatermark by remember { mutableStateOf(false) }
    var showClear by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }

    val b = base
    val rect = remember(boxSize, b) { if (b == null) androidx.compose.ui.geometry.Rect.Zero else fitRect(boxSize, b.width, b.height) }

    fun hasChanges() = marks.isNotEmpty()
    BackHandler { if (hasChanges()) showDiscard = true else nav.popBackStack() }

    fun commitStroke() {
        if (cur.size >= 4) {
            val hl = tool == AnnotTool.HIGHLIGHT
            marks.add(
                Mark.Stroke(
                    points = cur.toList(),
                    color = color.toArgb(),
                    width = if (hl) penWidth * 4f else penWidth,
                    alpha = if (hl) 110 else 255
                )
            )
            redo.clear()
        }
        cur.clear()
    }

    fun save() {
        val bm = base ?: return
        if (marks.isEmpty()) {
            nav.popBackStack()
            return
        }
        scope.launch {
            val overlay = withContext(Dispatchers.Default) {
                AnnotationRenderer.appendTo(existing, bm.width, bm.height, marks.toList())
            }
            vm.saveOverlay(pageId, overlay) { nav.popBackStack() }
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF202124))) {
        TopAppBar(
            title = { Text("Anotasi") },
            navigationIcon = {
                IconButton(onClick = { if (hasChanges()) showDiscard = true else nav.popBackStack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali")
                }
            },
            actions = {
                IconButton(
                    enabled = marks.isNotEmpty(),
                    onClick = {
                        redo.add(marks.removeAt(marks.lastIndex))
                        selected = -1
                    }
                ) { Icon(Icons.AutoMirrored.Filled.Undo, "Urungkan") }
                IconButton(
                    enabled = redo.isNotEmpty(),
                    onClick = { marks.add(redo.removeAt(redo.lastIndex)) }
                ) { Icon(Icons.AutoMirrored.Filled.Redo, "Ulangi") }
                TextButton(onClick = { save() }) {
                    Icon(Icons.Default.Check, null)
                    Text("  Simpan")
                }
            }
        )

        Box(Modifier.weight(1f).fillMaxWidth().onSizeChanged { boxSize = it }) {
            if (b == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                Image(
                    bitmap = b.asImageBitmap(), contentDescription = null,
                    modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit
                )
                existing?.let { ov ->
                    Image(
                        bitmap = ov.asImageBitmap(), contentDescription = null,
                        modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit
                    )
                }

                fun nx(x: Float) = ((x - rect.left) / rect.width).coerceIn(0f, 1f)
                fun ny(y: Float) = ((y - rect.top) / rect.height).coerceIn(0f, 1f)

                val gesture: Modifier = when (tool) {
                    AnnotTool.PEN, AnnotTool.HIGHLIGHT -> Modifier.pointerInput(tool, color, penWidth, rect) {
                        detectDragGestures(
                            onDragStart = { o ->
                                cur.clear()
                                cur.add(nx(o.x)); cur.add(ny(o.y))
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                cur.add(nx(change.position.x)); cur.add(ny(change.position.y))
                            },
                            onDragEnd = { commitStroke() },
                            onDragCancel = { commitStroke() }
                        )
                    }

                    AnnotTool.TEXT -> Modifier.pointerInput(rect) {
                        detectTapGestures { o ->
                            if (rect.width > 0f) textPos = Offset(nx(o.x), ny(o.y))
                        }
                    }

                    AnnotTool.MOVE -> Modifier
                        .pointerInput(rect, marks.size) {
                            detectTapGestures { o ->
                                var best = -1
                                var bestD = 0.12f
                                marks.forEachIndexed { i, m ->
                                    val (cx, cy) = when (m) {
                                        is Mark.Label -> m.cx to m.cy
                                        is Mark.Stamp -> m.cx to m.cy
                                        else -> return@forEachIndexed
                                    }
                                    val d = hypot(cx - nx(o.x), cy - ny(o.y))
                                    if (d < bestD) {
                                        bestD = d
                                        best = i
                                    }
                                }
                                selected = best
                            }
                        }
                        .pointerInput(rect, selected) {
                            detectTransformGestures { _, pan, zoom, rot ->
                                val i = selected
                                if (i < 0 || i >= marks.size || rect.width <= 0f) return@detectTransformGestures
                                val dx = pan.x / rect.width
                                val dy = pan.y / rect.height
                                when (val m = marks[i]) {
                                    is Mark.Label -> marks[i] = m.copy(
                                        cx = (m.cx + dx).coerceIn(0f, 1f),
                                        cy = (m.cy + dy).coerceIn(0f, 1f),
                                        size = (m.size * zoom).coerceIn(0.012f, 0.3f),
                                        rotation = m.rotation + rot
                                    )
                                    is Mark.Stamp -> marks[i] = m.copy(
                                        cx = (m.cx + dx).coerceIn(0f, 1f),
                                        cy = (m.cy + dy).coerceIn(0f, 1f),
                                        width = (m.width * zoom).coerceIn(0.05f, 1.2f),
                                        rotation = m.rotation + rot
                                    )
                                    else -> Unit
                                }
                            }
                        }
                }

                Canvas(Modifier.fillMaxSize().then(gesture)) {
                    if (rect.width <= 0f) return@Canvas
                    val live = if (cur.size >= 4) {
                        val hl = tool == AnnotTool.HIGHLIGHT
                        listOf(
                            Mark.Stroke(
                                cur.toList(), color.toArgb(),
                                if (hl) penWidth * 4f else penWidth, if (hl) 110 else 255
                            )
                        )
                    } else emptyList()
                    drawIntoCanvas { c ->
                        val nc = c.nativeCanvas
                        nc.save()
                        nc.translate(rect.left, rect.top)
                        AnnotationRenderer.draw(nc, rect.width.toInt(), rect.height.toInt(), marks.toList() + live)
                        nc.restore()
                    }
                    val sel = marks.getOrNull(selected)
                    val center = when (sel) {
                        is Mark.Label -> Offset(rect.left + sel.cx * rect.width, rect.top + sel.cy * rect.height)
                        is Mark.Stamp -> Offset(rect.left + sel.cx * rect.width, rect.top + sel.cy * rect.height)
                        else -> null
                    }
                    if (center != null) {
                        drawCircle(Color(0xFF1A73E8), 14.dp.toPx(), center, style = Stroke(2.dp.toPx()))
                        drawCircle(Color(0x331A73E8), 14.dp.toPx(), center)
                    }
                }
            }
        }

        // ───── Perkakas ─────
        Column(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding()
        ) {
            if (tool == AnnotTool.PEN || tool == AnnotTool.HIGHLIGHT || tool == AnnotTool.TEXT) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    inkColors.forEach { c ->
                        Box(
                            Modifier.size(30.dp).clip(CircleShape).background(c)
                                .border(
                                    if (c == color) 3.dp else 1.dp,
                                    if (c == color) MaterialTheme.colorScheme.primary else Color.Gray,
                                    CircleShape
                                )
                                .clickable { color = c }
                        )
                    }
                    if (tool != AnnotTool.TEXT) {
                        Slider(
                            value = penWidth, onValueChange = { penWidth = it },
                            valueRange = 0.002f..0.02f, modifier = Modifier.width(140.dp)
                        )
                    }
                }
            }
            if (tool == AnnotTool.MOVE) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Ketuk teks/tanda tangan untuk memilih, lalu geser, cubit, atau putar.",
                        Modifier.weight(1f), style = MaterialTheme.typography.labelSmall
                    )
                    IconButton(
                        enabled = selected in marks.indices,
                        onClick = {
                            marks.removeAt(selected)
                            selected = -1
                        }
                    ) { Icon(Icons.Default.Delete, "Hapus elemen") }
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ToolButton(Icons.Default.Brush, "Pena") { tool = AnnotTool.PEN; color = if (color == inkColors[5]) inkColors[2] else color }
                ToolButton(Icons.Default.Highlight, "Stabilo") { tool = AnnotTool.HIGHLIGHT; color = inkColors[5] }
                ToolButton(Icons.Default.TextFields, "Teks") { tool = AnnotTool.TEXT }
                ToolButton(Icons.Default.Gesture, "Tanda tangan") { showSignPicker = true }
                ToolButton(Icons.Default.OpenWith, "Geser") { tool = AnnotTool.MOVE }
                ToolButton(Icons.Default.BrandingWatermark, "Watermark") { showWatermark = true }
                ToolButton(Icons.Default.DeleteForever, "Bersihkan") { showClear = true }
            }
        }
    }

    // ───── Dialog ─────
    textPos?.let { pos ->
        TextInputDialog(
            title = "Tambah teks", label = "Teks", confirmText = "Tambah",
            onDismiss = { textPos = null },
            onConfirm = { t ->
                marks.add(Mark.Label(t, pos.x, pos.y, 0.04f, color.toArgb()))
                redo.clear()
                selected = marks.lastIndex
                tool = AnnotTool.MOVE
                textPos = null
            }
        )
    }

    if (showSignPicker) {
        SignaturePickerDialog(
            onDismiss = { showSignPicker = false },
            onPick = { file ->
                showSignPicker = false
                val bmp = container.signatureStore.load(file)
                if (bmp == null) {
                    ctx.toast("Tanda tangan tidak dapat dimuat")
                } else {
                    marks.add(Mark.Stamp(bmp, 0.5f, 0.75f, 0.3f))
                    redo.clear()
                    selected = marks.lastIndex
                    tool = AnnotTool.MOVE
                }
            }
        )
    }

    if (showWatermark) {
        WatermarkDialog(
            onDismiss = { showWatermark = false },
            onConfirm = { text, alpha ->
                showWatermark = false
                marks.removeAll { it is Mark.Watermark }
                marks.add(Mark.Watermark(text, 0xFF777777.toInt(), alpha, 0.06f, -30f))
                redo.clear()
            }
        )
    }

    if (showClear) {
        ConfirmDialog(
            title = "Hapus semua anotasi?",
            text = "Seluruh coretan, teks, tanda tangan, dan watermark pada halaman ini akan dihapus.",
            confirmText = "Hapus semua",
            onDismiss = { showClear = false },
            onConfirm = {
                showClear = false
                marks.clear()
                redo.clear()
                vm.saveOverlay(pageId, null) { nav.popBackStack() }
            }
        )
    }

    if (showDiscard) {
        ConfirmDialog(
            title = "Buang anotasi?", text = "Perubahan yang belum disimpan akan hilang.",
            confirmText = "Buang",
            onDismiss = { showDiscard = false },
            onConfirm = { showDiscard = false; nav.popBackStack() }
        )
    }
}

@Composable
private fun SignaturePickerDialog(onDismiss: () -> Unit, onPick: (File) -> Unit) {
    val store = rememberContainer().signatureStore
    var files by remember { mutableStateOf(store.list()) }
    var creating by remember { mutableStateOf(false) }

    if (creating) {
        SignatureDialog(
            onDismiss = { creating = false },
            onSaved = { f ->
                creating = false
                files = store.list()
                onPick(f)
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pilih tanda tangan") },
        text = {
            Column {
                if (files.isEmpty()) Text("Belum ada tanda tangan tersimpan.")
                files.take(6).forEach { f ->
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp).height(64.dp)
                            .clip(RoundedCornerShape(8.dp)).background(Color.White)
                            .border(1.dp, Color.LightGray, RoundedCornerShape(8.dp))
                            .clickable { onPick(f) }
                    ) {
                        AsyncImage(
                            model = f, contentDescription = null, contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(6.dp)
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { creating = true }) { Text("Buat baru") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun WatermarkDialog(onDismiss: () -> Unit, onConfirm: (String, Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    var alpha by remember { mutableFloatStateOf(0.25f) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Watermark teks") },
        text = {
            Column {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    label = { Text("Teks watermark (mis. RAHASIA)") }, singleLine = true
                )
                Text("Transparansi", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelMedium)
                Slider(value = alpha, onValueChange = { alpha = it }, valueRange = 0.08f..0.6f)
            }
        },
        confirmButton = {
            TextButton(onClick = { if (text.isNotBlank()) onConfirm(text.trim(), (alpha * 255).toInt()) }) {
                Text("Terapkan")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
