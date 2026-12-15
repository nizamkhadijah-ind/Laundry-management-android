# 06 — Integration, Import/Export & Sync Contract

**Status:** Kontrak integrasi MVP dan batas pengembangan. Sinkronisasi server bukan prasyarat operasional MVP.

## 1. Prinsip Integrasi
- Aplikasi harus tetap berfungsi offline untuk transaksi inti.
- Integrasi eksternal tidak boleh mengubah status transaksi tanpa hasil yang terverifikasi.
- Setiap operasi yang dapat diulang harus aman terhadap retry dan duplikasi.
- Kegagalan layanan eksternal tidak boleh menggagalkan atau menggandakan transaksi lokal yang sudah tersimpan.

## 2. WhatsApp
- WhatsApp digunakan melalui intent/share untuk mengirim nota, pengingat, atau pesan administrasi.
- Membuka intent tidak membuktikan pesan terkirim.
- Aplikasi tidak boleh mengubah status pesan menjadi SENT hanya karena WhatsApp terbuka.
- Template pesan dapat dikonfigurasi Owner; kegagalan share tidak boleh membuat pembayaran baru.

## 3. PDF dan Bluetooth Printer
- Nota dapat ditampilkan digital, diekspor/disimpan sebagai PDF, dibagikan, dan dicetak ke printer Bluetooth yang kompatibel.
- Order receipt dan payment receipt dibedakan.
- Kegagalan render, share, atau print tidak boleh mengulang transaksi keuangan.
- Reprint harus memakai snapshot historis, bukan membuat dokumen/receipt transaksi baru.
- Kompatibilitas printer perlu diuji pada perangkat dan model printer nyata; jangan mengasumsikan seluruh printer Bluetooth kompatibel.

## 4. Impor dan Ekspor
- Impor pelanggan: XLSX dan CSV.
- Ekspor data: XLSX dan CSV.
- Laporan: PDF.
- Validasi impor harus mendeteksi baris invalid, duplikasi, format kolom salah, dan konflik identifier; tampilkan ringkasan sebelum commit.
- Proses impor besar harus bertahap dan dapat gagal tanpa merusak data yang sudah ada.

## 5. Backup dan Restore
- Backup lokal wajib terenkripsi.
- Restore memvalidasi format, versi skema, integritas, dan kelengkapan file sebelum mengganti data aktif.
- Kegagalan restore tidak boleh meninggalkan database setengah tertimpa.
- Backup/restore harus diuji termasuk file rusak, password salah, ruang penyimpanan kurang, dan aplikasi ditutup paksa.
- Ketika kredit aplikasi habis, backup dan migrasi tetap diizinkan selama grace period.

## 6. Sinkronisasi Masa Depan
- WorkManager dapat menjalankan sinkronisasi latar belakang.
- Pola outbox/idempotency dipersiapkan agar transaksi offline dapat disinkronkan secara aman.
- Setiap event memiliki identitas stabil; retry tidak membuat transaksi duplikat.
- Konflik harus eksplisit dan dapat direkonsiliasi; jangan melakukan last-write-wins untuk ledger atau transaksi keuangan.
- Server PostgreSQL menjadi otoritas untuk kebijakan pusat/akses sesuai domain, bukan pengganti catatan transaksi lokal saat offline.
- Tidak ada FK lintas SQLite dan PostgreSQL.

## 7. Kontrak API
Kontrak endpoint, payload, autentikasi, versi, dan error mapping rinci berada pada `API_SYNC_CONTRACT.md`. Jangan mengarang endpoint baru atau mengubah payload existing tanpa keputusan dan pembaruan kontrak.

## 8. Penanganan Error
- Network timeout: simpan transaksi lokal jika valid, tandai sync pending.
- HTTP/auth error: jangan retry tanpa batas; tampilkan status yang dapat ditindaklanjuti.
- Conflict: simpan bukti lokal dan tandai perlu rekonsiliasi.
- File/permission error: pertahankan data transaksi, berikan opsi coba lagi.
- Share/print error: transaksi sumber tetap satu dan tidak diulang.

## 9. Status Verifikasi
Integrasi WhatsApp, PDF, Bluetooth, impor/ekspor, backup/restore, dan sinkronisasi harus dibuktikan pada perangkat fisik dan/atau layanan nyata. Dokumen ini bukan bukti integrasi telah diuji.
