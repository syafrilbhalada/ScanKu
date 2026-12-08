package com.scanku.app.processing

import android.graphics.BitmapFactory
import com.scanku.app.data.OcrLang
import com.scanku.app.data.PageSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

data class PdfOptions(
    val pageSize: PageSize = PageSize.A4,
    val marginPt: Int = 0,
    val quality: Int = 85,
    /** Jalankan OCR dan sisipkan lapisan teks tak terlihat agar PDF dapat dicari/disalin. */
    val searchableLang: OcrLang? = null,
    val pageNumbers: Boolean = false
)

/**
 * Penulis PDF sendiri: JPEG disematkan langsung (DCTDecode) sehingga ukuran file kecil,
 * tanpa watermark, tanpa batas halaman.
 */
object PdfExporter {

    suspend fun export(
        title: String,
        imagePaths: List<String>,
        out: File,
        options: PdfOptions,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): File = withContext(Dispatchers.IO) {
        val n = imagePaths.size
        require(n > 0) { "Tidak ada halaman untuk diekspor" }

        BufferedOutputStream(FileOutputStream(out)).use { os ->
            val w = Writer(os)
            w.header()
            val totalObjects = 4 + 3 * n

            w.obj(
                3,
                "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"
            )

            for (i in 0 until n) {
                val path = imagePaths[i]
                val jpeg = prepareJpeg(path, options.quality)
                    ?: throw IllegalStateException("Gambar halaman ${i + 1} tidak dapat dibaca")
                val (bytes, iw, ih) = jpeg

                val (pw, ph) = pageDims(options.pageSize, iw, ih)
                val m = options.marginPt.toFloat()
                val s = min((pw - 2 * m) / iw, (ph - 2 * m) / ih)
                val dw = iw * s
                val dh = ih * s
                val dx = (pw - dw) / 2f
                val dy = (ph - dh) / 2f

                val imgObj = 5 + 3 * i
                val contObj = 6 + 3 * i
                val pageObj = 7 + 3 * i

                w.stream(
                    imgObj,
                    "/Type /XObject /Subtype /Image /Width $iw /Height $ih " +
                        "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode",
                    bytes
                )

                val sb = StringBuilder()
                sb.append("q\n${f(dw)} 0 0 ${f(dh)} ${f(dx)} ${f(dy)} cm\n/Im0 Do\nQ\n")

                val lang = options.searchableLang
                if (lang != null) {
                    runCatching {
                        val bmp = BitmapUtils.decodeFile(path, 2000)
                        if (bmp != null) {
                            val res = OcrEngine.recognize(bmp, lang)
                            bmp.recycle()
                            appendTextLayer(sb, res.lines, dx, dy, dw, dh)
                        }
                    }
                }

                if (options.pageNumbers) {
                    val label = (i + 1).toString()
                    sb.append(
                        "q 0.35 g BT /F1 9 Tf 1 0 0 1 ${f(pw / 2f - 2.5f * label.length)} 18 Tm " +
                            "(${literal(label)}) Tj ET Q\n"
                    )
                }
                w.stream(contObj, "", sb.toString().toByteArray(Charsets.ISO_8859_1))

                w.obj(
                    pageObj,
                    "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${f(pw)} ${f(ph)}] " +
                        "/Resources << /XObject << /Im0 $imgObj 0 R >> /Font << /F1 3 0 R >> >> " +
                        "/Contents $contObj 0 R >>"
                )
                onProgress(i + 1, n)
            }

            val kids = (0 until n).joinToString(" ") { "${7 + 3 * it} 0 R" }
            w.obj(2, "<< /Type /Pages /Count $n /Kids [$kids] >>")
            w.obj(1, "<< /Type /Catalog /Pages 2 0 R >>")
            w.obj(4, "<< /Title ${hexString(title)} /Producer (ScanKu) >>")
            w.finish(rootObj = 1, infoObj = 4, objectCount = totalObjects)
        }
        out
    }

    // ───────────── Lapisan teks tak terlihat ─────────────

    private fun appendTextLayer(
        sb: StringBuilder,
        lines: List<OcrLine>,
        dx: Float,
        dy: Float,
        dw: Float,
        dh: Float
    ) {
        sb.append("q\n")
        for (l in lines) {
            val text = literal(l.text)
            if (text.isBlank()) continue
            val boxW = (l.right - l.left) * dw
            val boxH = (l.bottom - l.top) * dh
            if (boxW <= 1f || boxH <= 1f) continue
            val fontSize = max(4f, boxH * 0.8f)
            val glyphs = max(1, l.text.length)
            val tz = (boxW / (0.5f * fontSize * glyphs) * 100f).coerceIn(10f, 400f)
            val x = dx + l.left * dw
            val y = dy + (1f - l.bottom) * dh + boxH * 0.2f
            sb.append(
                "BT 3 Tr /F1 ${f(fontSize)} Tf ${f(tz)} Tz 1 0 0 1 ${f(x)} ${f(y)} Tm ($text) Tj ET\n"
            )
        }
        sb.append("Q\n")
    }

    // ───────────── Gambar ─────────────

    private data class Jpeg(val bytes: ByteArray, val w: Int, val h: Int)

    private fun prepareJpeg(path: String, quality: Int): Jpeg? {
        if (quality >= 90) {
            val bytes = File(path).readBytes()
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
            if (o.outWidth <= 0) return null
            return Jpeg(bytes, o.outWidth, o.outHeight)
        }
        val maxSide = when {
            quality < 50 -> 1400
            quality < 70 -> 1800
            else -> 2400
        }
        val bmp = BitmapUtils.decodeFile(path, maxSide) ?: return null
        val bos = ByteArrayOutputStream()
        bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, bos)
        val j = Jpeg(bos.toByteArray(), bmp.width, bmp.height)
        bmp.recycle()
        return j
    }

    private fun pageDims(size: PageSize, iw: Int, ih: Int): Pair<Float, Float> {
        if (size == PageSize.ORIGINAL) return 595f to 595f * ih / iw
        val w = size.widthPt.toFloat()
        val h = size.heightPt.toFloat()
        return if (iw > ih) h to w else w to h
    }

    // ───────────── Format PDF ─────────────

    private fun f(v: Float): String = String.format(Locale.US, "%.2f", v)

    /** String literal PDF (WinAnsi). Karakter di luar Latin-1 diganti '?'. */
    private fun literal(s: String): String {
        val sb = StringBuilder()
        for (ch in s) {
            when {
                ch == '\\' -> sb.append("\\\\")
                ch == '(' -> sb.append("\\(")
                ch == ')' -> sb.append("\\)")
                ch.code in 32..126 -> sb.append(ch)
                ch.code in 160..255 -> sb.append(String.format("\\%03o", ch.code))
                ch == '\t' || ch == '\n' || ch == '\r' -> sb.append(' ')
                else -> sb.append('?')
            }
        }
        val out = sb.toString()
        val unknown = out.count { it == '?' }
        // Lewati baris yang sebagian besar tidak dapat dikodekan (mis. aksara non-Latin).
        return if (out.isNotEmpty() && unknown * 2 > out.length) "" else out
    }

    /** String Unicode PDF dalam bentuk heksadesimal UTF-16BE. */
    private fun hexString(s: String): String {
        val sb = StringBuilder("<FEFF")
        for (ch in s) sb.append(String.format("%04X", ch.code))
        return sb.append(">").toString()
    }

    private class Writer(private val os: OutputStream) {
        private var pos = 0L
        private val offsets = HashMap<Int, Long>()

        private fun raw(b: ByteArray) {
            os.write(b)
            pos += b.size
        }

        private fun raw(s: String) = raw(s.toByteArray(Charsets.ISO_8859_1))

        fun header() {
            raw("%PDF-1.4\n")
            raw(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))
        }

        fun obj(num: Int, body: String) {
            offsets[num] = pos
            raw("$num 0 obj\n$body\nendobj\n")
        }

        fun stream(num: Int, dict: String, data: ByteArray) {
            offsets[num] = pos
            raw("$num 0 obj\n<< $dict /Length ${data.size} >>\nstream\n")
            raw(data)
            raw("\nendstream\nendobj\n")
        }

        fun finish(rootObj: Int, infoObj: Int, objectCount: Int) {
            val xref = pos
            raw("xref\n0 ${objectCount + 1}\n")
            raw("0000000000 65535 f \n")
            for (i in 1..objectCount) {
                raw(String.format(Locale.US, "%010d 00000 n \n", offsets[i] ?: 0L))
            }
            raw(
                "trailer\n<< /Size ${objectCount + 1} /Root $rootObj 0 R /Info $infoObj 0 R >>\n" +
                    "startxref\n$xref\n%%EOF\n"
            )
        }
    }
}
