# ScanKu — pemindai dokumen Android (gratis penuh)

Kotlin + Jetpack Compose. Tanpa iklan, tanpa watermark, tanpa akun, tanpa server: semua proses di perangkat.

## Cara build
1. Buka folder ini di **Android Studio (Ladybug / 2024.2+)**, tunggu Gradle sync.
2. Run di perangkat/emulator Android 8.0+ (minSdk 26). APK: `Build > Build APK(s)`.

## Fitur
- Kamera (CameraX): fokus ketuk, zoom cubit, flash, garis bantu, mode batch
- Mode: Dokumen, KTP/ID (depan+belakang satu lembar), Struk, Papan Tulis, Kartu Nama, Paspor
- Deteksi tepi otomatis + crop manual (perspektif)
- 11 filter (Magic Color, B/W, Hapus Bayangan, Struk, dll.), kecerahan/kontras, putar
- Impor gambar (galeri / Bagikan ke ScanKu) dan PDF
- OCR offline (Latin, Mandarin, Jepang, Korea, Devanagari), pencarian isi dokumen
- Ekspor: PDF (ukuran kertas, kualitas, margin, nomor halaman, PDF dapat dicari), JPG, ZIP, TXT, DOCX; cetak
- Anotasi: pena, stabilo, teks, tanda tangan tersimpan, watermark
- Kelola: folder, tag, favorit, gabung, pisah/urut halaman, gandakan, tempat sampah 30 hari
- Keamanan: kunci aplikasi & kunci per dokumen (sidik jari/PIN)
- Pemindai & pembuat QR/barcode, tema terang/gelap

## Belum ada
Sinkron cloud, kolaborasi, enkripsi kata sandi pada file PDF, terjemahan, pemisahan halaman buku.

Catatan: kode ditulis tanpa Android SDK di lingkungan penulis, jadi belum pernah dikompilasi.
Bila Gradle melaporkan error kecil (impor/ikon), perbaiki sesuai pesan Android Studio.
