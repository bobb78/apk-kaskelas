# Kas Kelas

Aplikasi manajemen keuangan dan uang kas kelas berbasis Android, dibangun dengan **Kotlin**, **Jetpack Compose**, **Material Design 3**, dan **Room Database**.

---

## 📱 Download & Pasang APK
Pengguna Android dapat langsung mengunduh file APK siap pasang dari halaman [Releases](../../releases):
1. Buka tab **Releases** di repositori GitHub ini.
2. Unduh file `.apk` (misalnya `KasKelas-v3.0.1.apk`) pada bagian **Assets** rilis terbaru.
3. Buka file APK di HP Android Anda dan pilih **Pasang (Install)** (izinkan *Install unknown apps* jika diminta).

---

## ✨ Fitur Utama
- 🏫 **Multi-Kelas & Tahun Ajaran**: Kelola beberapa kelas/semester sekaligus beserta `Saldo Awal`, profil kelas, pengaturan iuran per kelas, pengarsipan kelas, dan tutup buku tahun ajaran.
- 💵 **Dashboard Saldo Real-Time & Pencatatan Transaksi**: Total saldo, pemasukan, pengeluaran, pencarian, filter jenis & kategori, foto bukti nota internal, serta hapus lunak (*Tong Sampah*) dengan tombol Undo dan pembersihan otomatis 30 hari.
- 👥 **Anggota Kelas, Matriks Iuran M1–M5 & Tagihan WA**: Impor massal CSV/teks, swipe/1-ketuk bayar iuran mingguan (M1–M5), dukungan minggu libur & pengecualian siswa, serta tagihan grup atau personal ke nomor WA wali (nomor WA disimpan terpisah dan tidak pernah diekspor ke PDF/PNG/CSV/XLSX).
- 🧾 **Kwitansi Resmi A5 & Terbilang**: Cetak/bagikan kwitansi PNG + PDF A5 (`KK/YYYY/XXXX`) otomatis dengan terbilang Bahasa Indonesia dan tanda tangan digital Bendahara & Ketua Kelas.
- 📊 **Grafik Arus Kas, Laporan & Ekspor Lengkap**: Grafik bulanan, rincian kategori, ekspor PDF + TTD + lampiran foto nota, Poster Ringkasan PNG, laporan HTML baca-saja untuk wali kelas, serta ekspor CSV/XLSX.
- 🧮 **Audit & Akurasi Kas**: Log audit *append-only* (*Riwayat Perubahan*), Kas Opname (perhitungan fisik vs sistem), serta Kunci Buku periode.
- ☁️ **Backup `.zip` Terenkripsi & Google Drive**: Cadangan arsip `.zip` berisi `data.json`, foto nota, dan TTD dengan verifikasi SHA-256 serta opsi enkripsi password AES-256, baik di penyimpanan lokal maupun Google Drive.
- 🧩 **Widget Beranda & Pengingat**: Widget layar utama (2×1 saldo & 4×2 ringkasan + daftar belum lunas) serta pengingat rutin lokal.
- 🩺 **Diagnostik Lokal (Pengaturan → Diagnostik)**: Informasi versi aplikasi, versi skema Room/SQLite, jumlah baris 14 tabel, dan maksimal 50 catatan error terakhir dengan redaksi PII ketat.
- 🌗 **Mode Terang & Mode Gelap**: Tombol ganti tema langsung di bar atas.

---

## 🛡️ Kebijakan Auto Backup Android (`allowBackup=false`)
Aplikasi ini secara sadar **menonaktifkan Google Auto Backup dan Device-to-Device Transfer** untuk database SQLite, berkas internal (`filesDir`), dan `SharedPreferences` (`android:allowBackup="false"`, ditambah aturan `<exclude>` eksplisit pada `res/xml/backup_rules.xml` dan `res/xml/data_extraction_rules.xml`).

**Alasan teknis & keselamatan data:**
1. **Mencegah crash loop lintas versi skema Room**: Jika Google Auto Backup memulihkan database berskema lebih baru (misalnya `v7`) ke pemasangan APK versi lebih lama, Room akan menolak membuka database karena `user_version` lebih tinggi dari versi yang didukung.
2. **Menjaga keutuhan berkas foto nota & tanda tangan**: Database Room menyimpan referensi path file internal (`filesDir/receipts/` dan `filesDir/signatures/`). Pemulihan parsial dari cloud backup OS berisiko menyinkronkan SQLite tanpa seluruh berkas media pendampingnya.

Untuk pindah HP atau pemulihan data lintas perangkat, gunakan fitur resmi **Backup `.zip` + Foto Nota** (lokal atau Google Drive) di layar Pengaturan/Backup yang memverifikasi checksum dan mengembalikan database + seluruh foto secara atomik.

---

## 🛠️ Cara Build APK dari Source
```bash
# 1. Siapkan debug keystore (khusus build lokal/pengujian)
base64 -d debug.keystore.base64 > debug.keystore

# 2. Jalankan unit test & Robolectric
./gradlew :app:testDebugUnitTest

# 3. Build APK siap pasang (debug) atau verifikasi R8 (release)
./gradlew :app:assembleDebug
./gradlew :app:minifyReleaseWithR8
```
File APK debug hasil build tersedia di `app/build/outputs/apk/debug/app-debug.apk`.
