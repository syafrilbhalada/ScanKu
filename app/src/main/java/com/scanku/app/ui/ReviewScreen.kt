@file:OptIn(ExperimentalMaterial3Api::class)

package com.scanku.app.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.scanku.app.data.Quad
import com.scanku.app.data.ScanFilter
import com.scanku.app.processing.BitmapUtils
import com.scanku.app.processing.DocumentDetector
import com.scanku.app.processing.ImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

@Composable
fun ReviewScreen(vm: MainViewModel, nav: NavHostController) {
    val session = vm.session
    val drafts = session.drafts
    if (drafts.isEmpty()) {
        LaunchedEffect(Unit) { nav.popBackStack() }
        return
    }
    val editing = drafts.first().pageId != null
    val pagerState = rememberPagerState { drafts.size }
    val current = pagerState.currentPage.coerceIn(0, drafts.lastIndex)
    val params = drafts[current].params
    var showAdjust by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }

    BackHandler { showDiscard = true }
    if (showDiscard) {
        ConfirmDialog(
            title = if (editing) "Batalkan perubahan?" else "Buang hasil pindaian?",
            text = if (editing) "Perubahan pada halaman ini tidak akan disimpan."
            else "${drafts.size} halaman yang belum disimpan akan dihapus.",
            confirmText = if (editing) "Batalkan" else "Buang",
            onDismiss = { showDiscard = false },
            onConfirm = {
                showDiscard = false
                vm.clearSession()
                nav.popBackStack(Routes.HOME, inclusive = false)
            }
        )
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
        TopAppBar(
            title = { Text("Pratinjau  ${current + 1}/${drafts.size}") },
            navigationIcon = {
                IconButton(onClick = { showDiscard = true }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali")
                }
            },
            actions = {
                TextButton(onClick = {
                    vm.finishSession { docId ->
                        if (editing) {
                            nav.popBackStack()
                        } else {
                            nav.navigate(Routes.doc(docId)) { popUpTo(Routes.HOME) }
                        }
                    }
                }) {
                    Icon(Icons.Default.Check, null)
                    Text("  Simpan")
                }
            }
        )

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            pageSpacing = 12.dp,
            key = { drafts.getOrNull(it)?.id ?: it }
        ) { page ->
            val d = drafts.getOrNull(page)
            if (d != null) DraftPreview(d, Modifier.fillMaxSize())
        }

        Column(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding()
        ) {
            if (showAdjust) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text("Kecerahan", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = params.brightness,
                        onValueChange = { v -> vm.updateDraft(current) { it.copy(brightness = v) } },
                        valueRange = -0.5f..0.5f
                    )
                    Text("Kontras", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = params.contrast,
                        onValueChange = { v -> vm.updateDraft(current) { it.copy(contrast = v) } },
                        valueRange = 0.6f..1.8f
                    )
                }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ScanFilter.values().toList()) { f ->
                    FilterChip(
                        selected = params.filter == f,
                        onClick = { vm.updateDraft(current) { it.copy(filter = f) } },
                        label = { Text(f.label) }
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ToolButton(Icons.Default.Crop, "Potong") { nav.navigate(Routes.crop(current)) }
                ToolButton(Icons.Default.RotateRight, "Putar") {
                    vm.updateDraft(current) { it.copy(rotation = (it.rotation + 90) % 360) }
                }
                ToolButton(Icons.Default.Tune, "Atur") { showAdjust = !showAdjust }
                if (drafts.size > 1) {
                    ToolButton(Icons.Default.AutoAwesome, "Filter ke semua") {
                        vm.applyFilterToAll(params.filter)
                    }
                }
                if (!editing) {
                    ToolButton(Icons.Default.Add, "Tambah") { nav.popBackStack() }
                    ToolButton(Icons.Default.Delete, "Hapus") { vm.removeDraft(current) }
                }
            }
        }
    }
}

@Composable
fun ToolButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        Modifier.clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

/** Menampilkan hasil render (crop + filter) sebuah draft pada resolusi pratinjau. */
@Composable
fun DraftPreview(d: Draft, modifier: Modifier = Modifier) {
    val image by produceState<ImageBitmap?>(null, d.path, d.params) {
        value = withContext(Dispatchers.Default) {
            val src = BitmapUtils.decodeFile(d.path, 1400) ?: return@withContext null
            val out = ImageProcessor.render(src, d.params)
            if (out !== src) src.recycle()
            out.asImageBitmap()
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val img = image
        if (img == null) {
            CircularProgressIndicator()
        } else {
            Image(
                bitmap = img,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        }
    }
}

/** Area gambar yang tampil (ContentScale.Fit) di dalam kotak berukuran [box]. */
internal fun fitRect(box: IntSize, imgW: Int, imgH: Int): Rect {
    if (box.width <= 0 || box.height <= 0 || imgW <= 0 || imgH <= 0) return Rect.Zero
    val s = min(box.width.toFloat() / imgW, box.height.toFloat() / imgH)
    val w = imgW * s
    val h = imgH * s
    val l = (box.width - w) / 2f
    val t = (box.height - h) / 2f
    return Rect(l, t, l + w, t + h)
}

@Composable
fun CropScreen(vm: MainViewModel, nav: NavHostController, index: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val draft = vm.session.drafts.getOrNull(index)
    if (draft == null) {
        LaunchedEffect(Unit) { nav.popBackStack() }
        return
    }

    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(draft.path) {
        bmp = withContext(Dispatchers.Default) { BitmapUtils.decodeFile(draft.path, 1600) }
    }
    var quad by remember { mutableStateOf(draft.params.quad.v) }
    var activeIdx by remember { mutableIntStateOf(-1) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val b = bmp
    val rect = remember(boxSize, b) { if (b == null) Rect.Zero else fitRect(boxSize, b.width, b.height) }

    val primary = MaterialTheme.colorScheme.primary
    val loupeImage = remember(b) { b?.asImageBitmap() }

    Column(Modifier.fillMaxSize().background(Color(0xFF202124))) {
        TopAppBar(
            title = { Text("Atur tepi dokumen") },
            navigationIcon = {
                IconButton(onClick = { nav.popBackStack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali")
                }
            },
            actions = {
                TextButton(onClick = {
                    if (polygonArea(quad) < 0.02f) {
                        ctx.toast("Area potong terlalu kecil")
                    } else {
                        vm.updateDraft(index) { it.copy(quad = Quad(quad)) }
                        nav.popBackStack()
                    }
                }) {
                    Icon(Icons.Default.Check, null)
                    Text("  Selesai")
                }
            }
        )

        Box(
            Modifier.weight(1f).fillMaxWidth().onSizeChanged { boxSize = it }
        ) {
            if (b != null) {
                Image(
                    bitmap = b.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
                Canvas(
                    Modifier.fillMaxSize().pointerInput(rect) {
                        var active = -1
                        val grab = 56.dp.toPx()
                        detectDragGestures(
                            onDragStart = { o ->
                                var best = -1
                                var bestD = grab
                                for (i in 0 until 4) {
                                    val px = rect.left + quad[2 * i] * rect.width
                                    val py = rect.top + quad[2 * i + 1] * rect.height
                                    val dist = hypot(o.x - px, o.y - py)
                                    if (dist < bestD) {
                                        bestD = dist
                                        best = i
                                    }
                                }
                                active = best
                                activeIdx = best
                            },
                            onDragEnd = { active = -1; activeIdx = -1 },
                            onDragCancel = { active = -1; activeIdx = -1 },
                            onDrag = { change, amount ->
                                if (active >= 0 && rect.width > 0f && rect.height > 0f) {
                                    change.consume()
                                    val nx = (quad[2 * active] + amount.x / rect.width).coerceIn(0f, 1f)
                                    val ny = (quad[2 * active + 1] + amount.y / rect.height).coerceIn(0f, 1f)
                                    quad = quad.toMutableList().also {
                                        it[2 * active] = nx
                                        it[2 * active + 1] = ny
                                    }
                                }
                            }
                        )
                    }
                ) {
                    if (rect.width <= 0f) return@Canvas
                    val pts = List(4) { i ->
                        Offset(rect.left + quad[2 * i] * rect.width, rect.top + quad[2 * i + 1] * rect.height)
                    }
                    val poly = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        for (i in 1..3) lineTo(pts[i].x, pts[i].y)
                        close()
                    }
                    val dim = Path().apply {
                        fillType = PathFillType.EvenOdd
                        addRect(Rect(Offset.Zero, Size(size.width, size.height)))
                        addPath(poly)
                    }
                    drawPath(dim, Color(0x99000000))
                    drawPath(poly, primary, style = Stroke(width = 3.dp.toPx()))
                    pts.forEach {
                        drawCircle(Color.White, 12.dp.toPx(), it)
                        drawCircle(primary, 12.dp.toPx(), it, style = Stroke(width = 3.dp.toPx()))
                    }

                    // Kaca pembesar: tampil saat sudut digeser agar penempatannya presisi.
                    val ai = activeIdx
                    if (ai in 0..3) {
                        val img = loupeImage
                        val r = 58.dp.toPx()
                        val zoom = 3.5f
                        val margin = 16.dp.toPx()
                        val c = if (pts[ai].x < size.width / 2f) Offset(size.width - r - margin, r + margin)
                        else Offset(r + margin, r + margin)
                        val circle = Path().apply { addOval(Rect(c.x - r, c.y - r, c.x + r, c.y + r)) }
                        drawCircle(Color.Black, r + 3.dp.toPx(), c)
                        clipPath(circle) {
                            drawRect(Color(0xFF303134), topLeft = Offset(c.x - r, c.y - r), size = Size(2 * r, 2 * r))
                            if (img != null) {
                                val sx = quad[2 * ai] * img.width
                                val sy = quad[2 * ai + 1] * img.height
                                val k2 = zoom * rect.width / img.width
                                withTransform({
                                    translate(c.x, c.y)
                                    scale(k2, k2, Offset.Zero)
                                    translate(-sx, -sy)
                                }) { drawImage(img) }
                            }
                        }
                        drawCircle(Color.White, r, c, style = Stroke(width = 2.dp.toPx()))
                        drawLine(primary, Offset(c.x - r * 0.35f, c.y), Offset(c.x + r * 0.35f, c.y), 1.5.dp.toPx())
                        drawLine(primary, Offset(c.x, c.y - r * 0.35f), Offset(c.x, c.y + r * 0.35f), 1.5.dp.toPx())
                    }
                }
            } else {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
        }

        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                .navigationBarsPadding().padding(8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            TextButton(onClick = {
                val src = bmp ?: return@TextButton
                scope.launch {
                    val q = withContext(Dispatchers.Default) { DocumentDetector.detect(src) }
                    if (q != null) quad = q.v else ctx.toast("Tepi dokumen tidak terdeteksi")
                }
            }) { Text("Deteksi otomatis") }
            TextButton(onClick = { quad = Quad.FULL.v }) { Text("Seluruh gambar") }
        }
    }
}

private fun polygonArea(q: List<Float>): Float {
    var a = 0f
    for (i in 0 until 4) {
        val j = (i + 1) % 4
        a += q[2 * i] * q[2 * j + 1] - q[2 * j] * q[2 * i + 1]
    }
    return abs(a) / 2f
}
