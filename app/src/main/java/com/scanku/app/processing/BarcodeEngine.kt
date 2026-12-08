package com.scanku.app.processing

import android.graphics.Bitmap
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.tasks.await

data class BarcodeResult(val value: String, val format: String, val type: String)

/** Pemindai QR & barcode (semua format) secara offline. */
object BarcodeEngine {

    private val scanner by lazy {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS).build()
        )
    }

    suspend fun scan(bitmap: Bitmap): List<BarcodeResult> = scan(InputImage.fromBitmap(bitmap, 0))

    suspend fun scan(image: InputImage): List<BarcodeResult> =
        scanner.process(image).await().mapNotNull { b ->
            val v = b.rawValue ?: return@mapNotNull null
            BarcodeResult(v, formatName(b.format), typeName(b.valueType))
        }

    private fun formatName(f: Int) = when (f) {
        Barcode.FORMAT_QR_CODE -> "QR Code"
        Barcode.FORMAT_EAN_13 -> "EAN-13"
        Barcode.FORMAT_EAN_8 -> "EAN-8"
        Barcode.FORMAT_UPC_A -> "UPC-A"
        Barcode.FORMAT_UPC_E -> "UPC-E"
        Barcode.FORMAT_CODE_128 -> "Code 128"
        Barcode.FORMAT_CODE_39 -> "Code 39"
        Barcode.FORMAT_CODE_93 -> "Code 93"
        Barcode.FORMAT_CODABAR -> "Codabar"
        Barcode.FORMAT_ITF -> "ITF"
        Barcode.FORMAT_PDF417 -> "PDF417"
        Barcode.FORMAT_DATA_MATRIX -> "Data Matrix"
        Barcode.FORMAT_AZTEC -> "Aztec"
        else -> "Barcode"
    }

    private fun typeName(t: Int) = when (t) {
        Barcode.TYPE_URL -> "Tautan"
        Barcode.TYPE_WIFI -> "Wi-Fi"
        Barcode.TYPE_EMAIL -> "Email"
        Barcode.TYPE_PHONE -> "Telepon"
        Barcode.TYPE_SMS -> "SMS"
        Barcode.TYPE_CONTACT_INFO -> "Kontak"
        Barcode.TYPE_GEO -> "Lokasi"
        Barcode.TYPE_CALENDAR_EVENT -> "Acara"
        Barcode.TYPE_PRODUCT -> "Produk"
        Barcode.TYPE_ISBN -> "ISBN"
        else -> "Teks"
    }
}
