package com.scanku.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.scanku.app.data.DocType
import java.io.File

private val cameraModes = listOf(
    DocType.DOCUMENT, DocType.ID_CARD, DocType.RECEIPT,
    DocType.WHITEBOARD, DocType.BUSINESS_CARD, DocType.PASSPORT
)

@Composable
fun CameraScreen(vm: MainViewModel, nav: NavHostController) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val session = vm.session
    val drafts = session.drafts

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasPermission = it }
    LaunchedEffect(Unit) { if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA) }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(30)
    ) { uris ->
        if (uris.isNotEmpty()) vm.addImages(uris) { nav.navigate(Routes.REVIEW) }
    }

    var showDiscard by remember { mutableStateOf(false) }
    BackHandler(enabled = drafts.isNotEmpty()) { showDiscard = true }
    if (showDiscard) {
        ConfirmDialog(
            title = "Buang hasil pindaian?",
            text = "${drafts.size} halaman yang belum disimpan akan dihapus.",
            confirmText = "Buang",
            onDismiss = { showDiscard = false },
            onConfirm = {
                showDiscard = false
                vm.clearSession()
                nav.popBackStack()
            }
        )
    }

    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var processing by remember { mutableStateOf(false) }
    val previewView = remember {
        PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FIT_CENTER }
    }

    // Menyalakan kamera hanya saat izin ada; dilepas saat layar ditutup.
    DisposableEffect(hasPermission, lifecycleOwner) {
        var provider: ProcessCameraProvider? = null
        if (hasPermission) {
            val future = ProcessCameraProvider.getInstance(ctx)
            future.addListener({
                val p = future.get()
                provider = p
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .build()
                runCatching {
                    p.unbindAll()
                    camera = p.bindToLifecycle(
                        lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture
                    )
                    imageCapture = capture
                }
            }, ContextCompat.getMainExecutor(ctx))
        }
        onDispose { provider?.unbindAll() }
    }

    LaunchedEffect(flashMode, imageCapture) { imageCapture?.flashMode = flashMode }

    // Ketuk untuk fokus, cubit untuk zoom.
    DisposableEffect(camera) {
        val cam = camera
        if (cam != null) {
            val detector = ScaleGestureDetector(
                ctx,
                object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    override fun onScale(d: ScaleGestureDetector): Boolean {
                        val z = cam.cameraInfo.zoomState.value?.zoomRatio ?: 1f
                        cam.cameraControl.setZoomRatio(z * d.scaleFactor)
                        return true
                    }
                }
            )
            previewView.setOnTouchListener { v, e ->
                detector.onTouchEvent(e)
                if (e.action == MotionEvent.ACTION_UP && !detector.isInProgress && e.pointerCount == 1) {
                    val point = previewView.meteringPointFactory.createPoint(e.x, e.y)
                    cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
                    v.performClick()
                }
                true
            }
        }
        onDispose { previewView.setOnTouchListener(null) }
    }

    fun afterCapture() {
        val shots = session.docType.cardShots()
        if (shots > 0) {
            if (drafts.size >= shots) nav.navigate(Routes.REVIEW)
        } else if (!session.batch) {
            nav.navigate(Routes.REVIEW)
        }
    }

    fun capture() {
        val cap = imageCapture ?: return
        if (processing) return
        processing = true
        val file = File(ctx.cacheDir, "cap_${System.nanoTime()}.jpg")
        cap.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(ctx),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    vm.addCapturedFile(file) {
                        processing = false
                        afterCapture()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    processing = false
                    ctx.toast("Gagal mengambil foto")
                }
            }
        )
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (!hasPermission) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "ScanKu memerlukan izin kamera untuk memindai dokumen. " +
                        "Anda juga dapat mengimpor gambar dari galeri.",
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("Berikan izin kamera")
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text("Impor dari galeri") }
            }
        } else {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            if (settings?.showGrid == true) GridOverlay()
        }

        // ───── Bilah atas ─────
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                if (drafts.isNotEmpty()) showDiscard = true else nav.popBackStack()
            }) { Icon(Icons.Default.Close, "Tutup", tint = Color.White) }

            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                val shots = session.docType.cardShots()
                val hint = when {
                    shots == 2 -> if (drafts.isEmpty()) "Foto sisi DEPAN" else "Foto sisi BELAKANG"
                    shots == 1 -> "Foto halaman identitas"
                    else -> "${session.docType.label} • ${drafts.size} halaman"
                }
                Text(hint, color = Color.White, style = MaterialTheme.typography.labelLarge)
            }

            IconButton(onClick = {
                flashMode = when (flashMode) {
                    ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
                    ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                    else -> ImageCapture.FLASH_MODE_OFF
                }
            }) {
                Icon(
                    when (flashMode) {
                        ImageCapture.FLASH_MODE_ON -> Icons.Default.FlashOn
                        ImageCapture.FLASH_MODE_AUTO -> Icons.Default.FlashAuto
                        else -> Icons.Default.FlashOff
                    },
                    "Flash", tint = Color.White
                )
            }
            IconButton(onClick = {
                vm.updateSettings { it.copy(showGrid = !it.showGrid) }
            }) {
                Icon(
                    if (settings?.showGrid == true) Icons.Default.GridOn else Icons.Default.GridOff,
                    "Garis bantu", tint = Color.White
                )
            }
        }

        // ───── Bilah bawah ─────
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Color(0x88000000)).navigationBarsPadding().padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(cameraModes) { type ->
                    FilterChip(
                        selected = session.docType == type,
                        onClick = { session.docType = type },
                        label = { Text(type.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            labelColor = Color.White,
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
                item {
                    if (session.docType.cardShots() == 0) {
                        FilterChip(
                            selected = session.batch,
                            onClick = { session.batch = !session.batch },
                            label = { Text("Batch (banyak halaman)") },
                            colors = FilterChipDefaults.filterChipColors(
                                labelColor = Color.White,
                                selectedContainerColor = MaterialTheme.colorScheme.secondary,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondary
                            )
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    colors = IconButtonDefaults.iconButtonColors(containerColor = Color(0x55FFFFFF)),
                    modifier = Modifier.size(52.dp)
                ) { Icon(Icons.Default.PhotoLibrary, "Galeri", tint = Color.White) }

                Box(
                    Modifier.size(76.dp).clip(CircleShape).border(4.dp, Color.White, CircleShape)
                        .padding(6.dp).clip(CircleShape)
                        .background(if (processing) Color.Gray else Color.White)
                        .clickable(enabled = !processing && imageCapture != null) { capture() }
                )

                Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                    if (drafts.isNotEmpty()) {
                        Box(
                            Modifier.size(52.dp).clip(RoundedCornerShape(10.dp))
                                .border(2.dp, Color.White, RoundedCornerShape(10.dp))
                                .clickable { nav.navigate(Routes.REVIEW) }
                        ) {
                            ThumbImage(drafts.last().path, Modifier.fillMaxSize())
                            Box(
                                Modifier.align(Alignment.BottomEnd).background(
                                    MaterialTheme.colorScheme.primary, RoundedCornerShape(topStart = 8.dp)
                                ).padding(horizontal = 6.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    "${drafts.size}",
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GridOverlay() {
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val c = Color(0x66FFFFFF)
        for (i in 1..2) {
            val x = size.width * i / 3f
            val y = size.height * i / 3f
            drawLine(c, Offset(x, 0f), Offset(x, size.height), 1.5f)
            drawLine(c, Offset(0f, y), Offset(size.width, y), 1.5f)
        }
    }
}
