@file:OptIn(ExperimentalMaterial3Api::class)

package com.scanku.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.scanku.app.data.OcrLang
import com.scanku.app.processing.BitmapUtils
import com.scanku.app.processing.OcrEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** pageId > 0: OCR halaman dokumen; pageId <= 0: OCR gambar lepas dari galeri. */
@Composable
fun OcrScreen(vm: MainViewModel, nav: NavHostController, pageId: Long) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val container = vm.container
    val settings by vm.settings.collectAsStateWithLifecycle()

    var lang by remember { mutableStateOf<OcrLang?>(null) }
    var text by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var runKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(settings) { if (lang == null) lang = settings?.ocrLang }

    LaunchedEffect(pageId, runKey, lang) {
        val l = lang ?: return@LaunchedEffect
        loading = true
        text = withContext(Dispatchers.Default) {
            runCatching {
                if (pageId > 0) {
                    val p = vm.repo.getPage(pageId) ?: return@runCatching ""
                    if (p.ocrDone && runKey == 0 && l == settings?.ocrLang) return@runCatching p.ocrText
                    val bmp = BitmapUtils.decodeFile(p.finalPath, 2400) ?: return@runCatching ""
                    val t = OcrEngine.recognize(bmp, l).text
                    bmp.recycle()
                    vm.repo.setOcr(pageId, t)
                    t
                } else {
                    val path = vm.standaloneOcrPath ?: return@runCatching ""
                    val bmp = BitmapUtils.decodeFile(path, 2400) ?: return@runCatching ""
                    val t = OcrEngine.recognize(bmp, l).text
                    bmp.recycle()
                    t
                }
            }.getOrElse { "" }
        }
        loading = false
    }

    fun shareFile(make: suspend () -> java.io.File, mime: String) {
        scope.launch {
            vm.busy.value = "Menyiapkan berkas…"
            try {
                val f = make()
                ctx.startActivity(container.exportManager.shareIntent(listOf(f), mime))
            } catch (e: Exception) {
                ctx.toast("Gagal: ${e.message}")
            } finally {
                vm.busy.value = null
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Teks hasil OCR") },
            navigationIcon = {
                IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") }
            }
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OcrLang.values().forEach { l ->
                FilterChip(
                    selected = lang == l,
                    onClick = { lang = l },
                    label = { Text(l.label.substringBefore(" (")) }
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp)) {
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                modifier = Modifier.fillMaxSize(),
                placeholder = { Text(if (loading) "" else "Tidak ada teks yang terdeteksi.") }
            )
            if (loading) CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("OCR", text))
                ctx.toast("Teks disalin")
            }) { Text("Salin") }
            OutlinedButton(onClick = {
                val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                ctx.startActivity(Intent.createChooser(i, null))
            }) { Text("Bagikan") }
            OutlinedButton(onClick = {
                shareFile({ container.exportManager.exportText("ScanKu_OCR", text) }, "text/plain")
            }) { Text("TXT") }
            OutlinedButton(onClick = {
                shareFile(
                    { container.exportManager.exportDocx("ScanKu_OCR", listOf(text)) },
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                )
            }) { Text("Word") }
            OutlinedButton(onClick = { runKey++ }) { Text("Ulangi OCR") }
        }
    }
}
