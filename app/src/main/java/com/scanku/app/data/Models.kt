package com.scanku.app.data

/** Jenis dokumen yang dipindai (mengatur preset kamera & pasca-proses). */
enum class DocType(val label: String) {
    DOCUMENT("Dokumen"),
    ID_CARD("KTP / Kartu ID"),
    BOOK("Buku"),
    RECEIPT("Struk"),
    WHITEBOARD("Papan Tulis"),
    BUSINESS_CARD("Kartu Nama"),
    PASSPORT("Paspor"),
    OTHER("Lainnya");

    companion object {
        fun from(name: String?): DocType =
            runCatching { valueOf(name ?: "") }.getOrDefault(DOCUMENT)
    }
}

/** Filter pemindaian. Semua gratis, tanpa watermark. */
enum class ScanFilter(val label: String) {
    ORIGINAL("Asli"),
    AUTO("Otomatis"),
    MAGIC("Magic Color"),
    BW("Hitam Putih"),
    GRAYSCALE("Abu-abu"),
    LIGHTEN("Cerahkan"),
    SHARPEN("Pertajam"),
    NO_SHADOW("Hapus Bayangan"),
    RECEIPT("Struk"),
    SEPIA("Sepia"),
    INVERT("Negatif");

    companion object {
        fun from(name: String?): ScanFilter =
            runCatching { valueOf(name ?: "") }.getOrDefault(AUTO)
    }
}

/**
 * Empat sudut dokumen dalam koordinat ternormalisasi (0..1) terhadap gambar asli.
 * Urutan: kiri-atas, kanan-atas, kanan-bawah, kiri-bawah.
 */
data class Quad(val v: List<Float>) {
    init {
        require(v.size == 8) { "Quad membutuhkan 8 nilai" }
    }

    fun serialize(): String = v.joinToString(",")

    fun isFull(): Boolean = v == FULL.v

    companion object {
        val FULL = Quad(listOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f))

        fun parse(s: String?): Quad? {
            if (s.isNullOrBlank()) return null
            val parts = s.split(",").mapNotNull { it.trim().toFloatOrNull() }
            return if (parts.size == 8) Quad(parts) else null
        }
    }
}

/** Parameter pengeditan non-destruktif untuk satu halaman. */
data class EditParams(
    val filter: ScanFilter = ScanFilter.AUTO,
    val rotation: Int = 0,          // 0, 90, 180, 270
    val brightness: Float = 0f,     // -1..1
    val contrast: Float = 1f,       // 0.5..2
    val quad: Quad = Quad.FULL
)

enum class PageSize(val label: String, val widthPt: Int, val heightPt: Int) {
    A4("A4", 595, 842),
    A5("A5", 420, 595),
    LETTER("Letter", 612, 792),
    LEGAL("Legal", 612, 1008),
    ORIGINAL("Sesuai ukuran gambar", 0, 0)
}

enum class OcrLang(val label: String) {
    LATIN("Latin (Indonesia, Inggris, dll.)"),
    CHINESE("Mandarin"),
    JAPANESE("Jepang"),
    KOREAN("Korea"),
    DEVANAGARI("Devanagari (Hindi)")
}

enum class ThemeMode(val label: String) {
    SYSTEM("Ikuti sistem"),
    LIGHT("Terang"),
    DARK("Gelap")
}

data class AppSettings(
    val defaultFilter: ScanFilter = ScanFilter.AUTO,
    val pageSize: PageSize = PageSize.A4,
    val pdfQuality: Int = 85,
    val pdfMargin: Int = 0,
    val ocrLang: OcrLang = OcrLang.LATIN,
    val autoOcr: Boolean = true,
    val autoCrop: Boolean = true,
    val showGrid: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val appLock: Boolean = false,
    val docPrefix: String = "Scan",
    val searchableMinPdf: Boolean = true
)
