@file:OptIn(ExperimentalMaterial3Api::class)

package com.scanku.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.scanku.app.data.OcrLang
import com.scanku.app.data.PageSize
import com.scanku.app.data.ScanFilter
import com.scanku.app.data.ThemeMode

@Composable
fun SettingsTab(vm: MainViewModel, nav: NavHostController, padding: PaddingValues) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val st = s ?: return
    var prefixDialog by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Text(
                "Pengaturan", Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp),
                style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary
            )
        }
        item { Header("Tampilan") }
        item {
            OptionRow("Tema", st.theme.label, ThemeMode.values().map { it.label to it }) { v ->
                vm.updateSettings { it.copy(theme = v) }
            }
        }
        item { Header("Pemindaian") }
        item {
            OptionRow("Filter bawaan", st.defaultFilter.label, ScanFilter.values().map { it.label to it }) { v ->
                vm.updateSettings { it.copy(defaultFilter = v) }
            }
        }
        item {
            SwitchRow("Potong otomatis", "Deteksi tepi dokumen setelah memotret", st.autoCrop) { v ->
                vm.updateSettings { it.copy(autoCrop = v) }
            }
        }
        item {
            SwitchRow("Garis bantu kamera", "Tampilkan grid 3×3", st.showGrid) { v ->
                vm.updateSettings { it.copy(showGrid = v) }
            }
        }
        item {
            ClickRow("Awalan nama dokumen", st.docPrefix) { prefixDialog = true }
        }
        item { Header("OCR (pengenalan teks)") }
        item {
            OptionRow("Bahasa OCR", st.ocrLang.label, OcrLang.values().map { it.label to it }) { v ->
                vm.updateSettings { it.copy(ocrLang = v) }
            }
        }
        item {
            SwitchRow("OCR otomatis", "Aktifkan agar isi dokumen bisa dicari", st.autoOcr) { v ->
                vm.updateSettings { it.copy(autoOcr = v) }
            }
        }
        item { Header("PDF") }
        item {
            OptionRow("Ukuran kertas", st.pageSize.label, PageSize.values().map { it.label to it }) { v ->
                vm.updateSettings { it.copy(pageSize = v) }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text("Kualitas gambar: ${st.pdfQuality}%")
                Slider(
                    value = st.pdfQuality.toFloat(),
                    onValueChange = { v -> vm.updateSettings { it.copy(pdfQuality = v.toInt()) } },
                    valueRange = 30f..100f
                )
                Text("Margin halaman: ${st.pdfMargin} pt")
                Slider(
                    value = st.pdfMargin.toFloat(),
                    onValueChange = { v -> vm.updateSettings { it.copy(pdfMargin = v.toInt()) } },
                    valueRange = 0f..72f
                )
            }
        }
        item {
            SwitchRow("PDF dapat dicari", "Sisipkan lapisan teks OCR di PDF", st.searchableMinPdf) { v ->
                vm.updateSettings { it.copy(searchableMinPdf = v) }
            }
        }
        item { Header("Keamanan") }
        item {
            SwitchRow("Kunci aplikasi", "Minta sidik jari / PIN saat membuka ScanKu", st.appLock) { v ->
                if (!v) {
                    vm.updateSettings { it.copy(appLock = false) }
                } else {
                    val act = ctx.findActivity()
                    if (act == null) return@SwitchRow
                    BiometricHelper.authenticate(
                        act, "Aktifkan kunci aplikasi",
                        onSuccess = { vm.updateSettings { it.copy(appLock = true) } },
                        onFailure = { msg -> if (msg.isNotBlank()) ctx.toast(msg) }
                    )
                }
            }
        }
        item { Header("Lainnya") }
        item { ClickRow("Tempat Sampah", "Pulihkan dokumen yang dihapus") { nav.navigate(Routes.TRASH) } }
        item {
            Column(Modifier.padding(16.dp)) {
                Text("ScanKu 1.0.0", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Semua fitur gratis, tanpa iklan, tanpa watermark, tanpa akun. " +
                        "Seluruh pemrosesan (OCR, deteksi tepi, PDF) berjalan di perangkat; dokumen tidak diunggah ke mana pun.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (prefixDialog) {
        TextInputDialog(
            title = "Awalan nama dokumen", label = "Awalan", initial = st.docPrefix,
            onDismiss = { prefixDialog = false },
            onConfirm = { v -> vm.updateSettings { it.copy(docPrefix = v) }; prefixDialog = false }
        )
    }
}

@Composable
private fun Header(text: String) {
    Column {
        HorizontalDivider()
        Text(
            text, Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ClickRow(title: String, value: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(title)
        Text(value, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun <T> OptionRow(title: String, current: String, options: List<Pair<String, T>>, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        ClickRow(title, current) { open = true }
        DropdownMenu(open, { open = false }) {
            options.forEach { (label, value) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { open = false; onPick(value) })
            }
        }
    }
}
