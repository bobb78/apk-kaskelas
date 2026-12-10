# Riwayat Perubahan (Changelog)

Semua rilis penting **Kas Kelas** didokumentasikan di sini.

## [3.0.1] - 2026-12-10 (versionCode 8) — Audit & Hardening
### Keamanan & Konfigurasi
- Menetapkan `android:allowBackup="false"` dan `android:usesCleartextTraffic="false"` pada `AndroidManifest.xml`.
- Mengecualikan database SQLite, berkas internal (`filesDir`), dan `SharedPreferences` dari Google Auto Backup (`backup_rules.xml`) maupun Device Transfer (`data_extraction_rules.xml`) untuk mencegah pemulihan skema lebih baru ke APK lama atau pemulihan DB tanpa lampiran foto nota.
- Meminimalkan `file_paths.xml` agar hanya mengekspos direktori cache `exports/` dan `camera/` melalui `FileProvider`.
- Menjaga kompatibilitas penuh R8 (`proguard-rules.pro`) untuk serialisasi JSON, enkripsi `.zip`, Google Drive API, widget, dan modul diagnostik.

### Konsistensi Hitung & Performa
- Menyatukan seluruh perhitungan saldo, pemasukan, pengeluaran, grafik bulanan, laporan PDF, poster PNG, HTML baca-saja, CSV/XLSX, widget, dan pratinjau backup ke satu fungsi domain (`KasDomainCalculator`) dengan aritmetika `Long` murni (tanpa `Double`) dan pemformatan Rupiah independen dari locale sistem.
- Menambahkan indeks komposit Room pada `transactions(kelasId, deletedAt, dateMillis)` dan `audit_log(kelasId, timestampMillis)` melalui migrasi eksplisit `v6 -> v7`.
- Mengoptimalkan penulisan arsip `.zip` & pembersihan cache ekspor dengan penulisan atomik (`.tmp` + `fsync` + `rename`) serta pengabaian berkas `.tmp`.
- Menambahkan generator beban tinggi khusus `debug` (`DebugDummyDataGenerator`) untuk benchmark 5.000 transaksi, 60 anggota, dan 500 foto nota.

### Ketahanan & Diagnostik Lokal
- Menangani error ruang penyimpanan penuh (`ENOSPC`) dengan pesan Bahasa Indonesia yang ramah serta toleran terhadap foto nota/TTD rusak atau 0-byte.
- Mempertahankan status formulir transaksi, pilihan lampiran foto, tab aktif, dan dialog/lembar kerja saat rotasi layar atau rekonstruksi aktivitas (`rememberSaveable`).
- Menambahkan tombol **Diagnostik** di halaman Pengaturan untuk melihat versi aplikasi, versi skema Room & SQLite `user_version`, jumlah baris seluruh 14 tabel, dan maksimal 50 catatan error terakhir dengan redaksi PII ketat (tanpa nama siswa/pembayar, nominal `Rp`, nomor WA, email, atau token akses), lengkap dengan **Bagikan Teks Diagnostik**.

## [3.0.0] - 2026-12-08 (versionCode 7) — Multi-Kelas & Laporan Baca-Saja
- Dukungan multi-kelas & tahun ajaran (`KelasEntity`, `ClassSettingsEntity`, `MemberEntity`) beserta `saldoAwal`, pengarsipan kelas, pindah kelas dari bilah atas, dan wizard tutup tahun ajaran.
- Pembangkitan laporan HTML mandiri baca-saja untuk dibagikan ke wali kelas/kepala sekolah.
- Migrasi eksplisit `v5 -> v6` dengan tetap menerima impor backup `v2.x`.

## [2.4.0] - 2026-12-05 (versionCode 6) — Kwitansi, Tagihan WA Personal, Pengingat, Ekspor & Widget
- Penerbitan kwitansi PNG + PDF A5 (`KK/YYYY/XXXX`) lengkap dengan terbilang Bahasa Indonesia dan TTD digital.
- Penyimpanan terpisah nomor WA wali untuk tagihan personal tanpa bocor ke ekspor laporan PDF/PNG/CSV/XLSX.
- Pengingat terjadwal via `WorkManager`, widget saldo 2x1 & ringkasan 4x2 (Glance), serta ekspor CSV/XLSX.

## [2.3.0] - 2026-12-03 (versionCode 5) — Audit & Akurasi Kas
- Log audit *append-only* (`audit_log`), layar Riwayat Perubahan, Tong Sampah (*soft delete* + pulihkan + *purge* 30 hari), kas opname & kunci tutup buku, serta dukungan 5 minggu (M1–M5) & libur/pengecualian matriks.

## [2.2.0] - 2026-12-01 (versionCode 4) — Keamanan Data & Update
- Penghapusan seluruh fallback destruktif Room; migrasi eksplisit + snapshot `pre_migration/`.
- Arsip backup `.zip` dengan checksum SHA-256, lampiran foto nota, dan opsi enkripsi AES-256.

## [2.1.0] — Rilis Awal
- Pencatatan transaksi kas, foto nota, matriks iuran M1–M4, target dana, laporan PDF/PNG, backup JSON/Google Drive, dan tema terang/gelap.
