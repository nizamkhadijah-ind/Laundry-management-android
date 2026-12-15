# 01 — Product Requirements Document (PRD)

**Produk:** ZAMIRA WASH — Laundry Management Android  
**Status:** Baseline produk kanonis; keputusan bisnis yang belum disepakati ditandai OPEN.  
**Platform MVP:** Android, offline-first.  
**Application ID:** `com.sumberbarokah.zamira`  
**Namespace:** `com.nizamkhadijah.laundrymanagement`  
**Larangan:** Jangan mengubah applicationId atau namespace tanpa keputusan eksplisit pemilik proyek.

## 1. Ringkasan Produk
ZAMIRA WASH adalah aplikasi operasional dan manajemen laundry untuk membantu pemilik dan staf mengelola pelanggan, layanan, order, produksi, pembayaran, keuangan dasar, stok, laporan, dan backup. Produk dirancang offline-first untuk satu lokasi usaha dan satu perangkat utama pada MVP. Sistem harus tetap dapat dikembangkan ke multi-perangkat, multi-cabang, serta kanal web/desktop tanpa mengunci data pada satu platform.

## 2. Masalah yang Diselesaikan
- Pencatatan order, status pengerjaan, dan pembayaran yang tersebar atau manual.
- Sulit melacak order yang sedang diproduksi, kendala QC, dan serah-terima.
- Riwayat pelanggan, piutang, pembayaran parsial, dan arus kas tidak terpusat.
- Risiko kehilangan data dan kesulitan memindahkan data saat perangkat diganti.

## 3. Pengguna dan Peran
- **Owner:** akses penuh, konfigurasi, persetujuan tindakan sensitif, laporan, backup/restore.
- **Cashier:** pekerjaan kasir sesuai izin yang diberikan.
- **Production:** melihat dan memperbarui pekerjaan produksi sesuai izin.
- Owner boleh menjalankan usaha sendiri tanpa akun staf. Izin ditetapkan per pengguna; tindakan sensitif default-deny. Owner dapat mereset PIN staf. Pemulihan akun Owner melalui WhatsApp terdaftar hanya salah satu faktor, bukan satu-satunya kontrol keamanan.

## 4. Sasaran MVP
1. Fondasi Android stabil dan database lokal konsisten.
2. Identitas, role, izin, pelanggan, CRM dasar, dan katalog layanan.
3. Pembuatan serta pengelolaan order laundry.
4. Produksi, tahapan SOP, QC opsional, insiden, dan serah-terima.
5. Keuangan MVP M5-A sampai M5-D: pembayaran, settlement, piutang/deposit/kredit/refund, akun keuangan, pengeluaran, transfer, penyesuaian, modal/pinjaman Owner, dan petty cash.
6. Backup/restore terenkripsi, pengingat, dan laporan dasar.
7. Nota/struk digital, PDF, berbagi WhatsApp, dan cetak Bluetooth yang kompatibel.

## 5. Batas MVP
- Satu lokasi usaha dan satu perangkat utama.
- Tidak ada aplikasi pelanggan.
- Tidak ada multi-cabang atau sinkronisasi multi-perangkat sebagai prasyarat transaksi lokal.
- Tidak ada shift/absensi.
- Tidak ada hutang supplier pada MVP; pembayaran supplier yang memerlukan Domain D20 ditunda ke F6.
- QR pelanggan, fitur lanjutan CRM, dan otomasi kompleks bukan prasyarat MVP.
- OCR, AI generatif, dan fitur yang tidak terkait alur operasional inti tidak termasuk.

## 6. Model Bisnis dan Kredit Aplikasi
- Satu order masuk mengonsumsi satu kredit aplikasi; kredit masuk menambah saldo.
- Masa berlaku kredit 12 bulan sejak diterima.
- Ketika kredit habis, aplikasi tetap dapat dibuka untuk akses data, backup/migrasi, dan penggunaan poin yang diizinkan; transaksi order baru dikunci.
- Masa tenggang setelah kredit habis disediakan untuk backup/migrasi dan penggunaan poin.
- Top-up kredit diperbolehkan. Saldo kredit/poin tidak boleh diedit langsung; koreksi melalui mekanisme beralasan, persetujuan yang sesuai, reversal, dan audit.
- Pelanggan parfum dapat memperoleh fitur/reward sesuai paket; pelanggan umum berlangganan dapat memiliki kredit tanpa penukaran reward parfum. Parameter reward dapat dikonfigurasi kemudian.
- Model produk kimia untuk kafe/restoran adalah arah jangka panjang, bukan cakupan implementasi MVP.

## 7. Cakupan Operasional
- Berat kilo dicatat presisi; input lokal memakai format Indonesia (contoh 2,5 kg).
- Harga katalog menjadi default, tetapi perubahan harga manual dimungkinkan dengan alasan dan audit.
- Nomor telepon pelanggan opsional. Nomor anggota tidak dibuat otomatis: pelanggan boleh tanpa nomor anggota, dan hanya Owner aktif yang boleh menetapkan atau mengganti nomor secara manual. Nomor anggota unik per business; perubahan wajib menyimpan audit aktor, waktu, nilai lama/baru, dan alasan (DEC-139).
- Pembayaran mendukung DP, parsial, cicilan, pelunasan, dan kombinasi metode dalam satu settlement.
- Metode non-tunai harus dikonfirmasi manual sebelum dianggap diterima.
- M4/initial MVP hanya menyediakan preset SOP Medium. Owner dapat mengaktifkan/menonaktifkan stage pre-handover yang tersedia untuk order baru; preset Simple dan Detailed tidak ditampilkan, tidak dapat dipilih, dan ditunda ke milestone workflow lanjutan (DEC-153). QC opsional: Lulus/Tidak Lulus dengan catatan masalah.
- Stok mendukung masuk, keluar, minimum, dan penyesuaian dengan alasan.
- CRM dasar; impor pelanggan XLSX/CSV; ekspor XLSX/CSV dan laporan PDF.

## 8. Laporan
Laporan MVP mencakup operasional, keuangan, dan pelanggan. Angka keuangan harus bersumber dari transaksi/ledger yang sah, bukan hasil edit saldo manual.

## 9. Lokalisasi dan UX
Bahasa Indonesia, Rupiah (IDR), format angka lokal, tampilan modern-profesional, responsif untuk tablet, dan tidak membebani perangkat Android RAM 4 GB.

## 10. Kriteria Keberhasilan Produk
- Alur order sampai serah-terima dapat diselesaikan tanpa koneksi internet.
- Pembayaran dan status order tetap konsisten setelah restart/force close.
- Tidak ada duplikasi transaksi akibat retry/double tap.
- Data historis, nota, dan audit tidak berubah karena perubahan konfigurasi baru.
- Backup dapat diverifikasi dan dipulihkan pada perangkat pengujian.
- Alur utama dapat digunakan pada perangkat fisik sasaran.

## 11. Dokumen Acuan Terperinci
Dokumen ini adalah ringkasan kebutuhan produk. Detail yang lebih presisi berada pada:
- `MVP_SCOPE_AND_ACCEPTANCE.md`, `PRODUCT_SPECIFICATION.md`, `BUSINESS_RULES.md`
- `SCREEN_INVENTORY_AND_WIREFLOW.md`, `UI_UX_SPECIFICATION.md`
- `IMPLEMENTATION_ROADMAP.md`, `DECISION_REGISTER.md`
- `MASTER_TABLE_INVENTORY.md`, `ERD_INDUK_FINAL.md`, `DATA_DICTIONARY_FINAL.md`, `DATABASE_PHYSICAL_SPECIFICATION.md`
- `TEST_STRATEGY_ACCEPTANCE_MATRIX.md`, `VERIFICATION_MATRIX_AND_PLAN.md`

## 12. Status dan Batas Klaim
Kebutuhan bisnis yang tercantum sebagai keputusan eksplisit dianggap baseline. Spesifikasi teknis yang telah ditulis belum otomatis terbukti berjalan. Status runtime, migrasi, keamanan, performa, dan backup tetap **NOT VERIFIED** sampai pengujian menghasilkan bukti.
