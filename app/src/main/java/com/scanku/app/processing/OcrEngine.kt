package com.scanku.app.processing

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.scanku.app.data.OcrLang
import kotlinx.coroutines.tasks.await

/** Satu baris teks hasil OCR; koordinat dinormalisasi 0..1 terhadap ukuran gambar. */
data class OcrLine(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

data class OcrResult(val text: String, val lines: List<OcrLine>)

/** OCR 100% di perangkat (ML Kit on-device) — tanpa internet, tanpa batas halaman. */
object OcrEngine {

    private val clients = HashMap<OcrLang, TextRecognizer>()

    private fun client(lang: OcrLang): TextRecognizer = synchronized(clients) {
        clients.getOrPut(lang) {
            when (lang) {
                OcrLang.LATIN -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                OcrLang.CHINESE -> TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
                OcrLang.JAPANESE -> TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
                OcrLang.KOREAN -> TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
                OcrLang.DEVANAGARI -> TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
            }
        }
    }

    suspend fun recognize(bitmap: Bitmap, lang: OcrLang): OcrResult {
        val image = InputImage.fromBitmap(bitmap, 0)
        val result = client(lang).process(image).await()
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val lines = result.textBlocks
            .flatMap { it.lines }
            .mapNotNull { line ->
                val b = line.boundingBox ?: return@mapNotNull null
                OcrLine(line.text, b.left / w, b.top / h, b.right / w, b.bottom / h)
            }
        return OcrResult(result.text, lines)
    }
}
