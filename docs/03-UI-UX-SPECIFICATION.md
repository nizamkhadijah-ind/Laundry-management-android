# 03 — UI/UX Specification

**Status:** Baseline UI/UX MVP. Detail layar dan wireflow mengacu pada `SCREEN_INVENTORY_AND_WIREFLOW.md` dan `UI_UX_SPECIFICATION.md`.

## 1. Prinsip Desain
- Modern professional, jelas, konsisten, dan tidak ramai.
- Tablet-first adaptive layout, tetap dapat digunakan pada layar Android yang lebih kecil.
- Prioritaskan tugas harian: cari pelanggan, buat order, pantau produksi, terima pembayaran, dan serah-terima.
- Tampilkan status dan tindakan berikutnya secara eksplisit.
- Hindari navigasi dalam yang tidak perlu dan form panjang tanpa alasan.
- Bahasa antarmuka Indonesia; format Rupiah dan angka mengikuti lokal Indonesia.

## 2. Struktur Navigasi Utama
Navigasi utama MVP mengelompokkan:
1. Dashboard/ringkasan.
2. Order.
3. Pelanggan/CRM.
4. Produksi dan QC.
5. Keuangan.
6. Stok.
7. Laporan.
8. Pengaturan/akun/backup (sesuai hak akses).

Menu dan tindakan harus disaring berdasarkan permission. Menyembunyikan menu bukan pengganti pemeriksaan permission pada lapisan domain/data.

## 3. Alur Utama
### 3.1 Order
Pilih atau buat pelanggan → pilih layanan/item → masukkan berat/jumlah → periksa harga dan override bila diperlukan → tentukan catatan/estimasi → simpan order → tampilkan nomor order dan opsi nota.

### 3.2 Produksi
Daftar pekerjaan → detail order → tahapan SOP sesuai preset → catat insiden bila ada → QC opsional → status siap → serah-terima.

### 3.3 Pembayaran
Buka order → lihat ringkasan tagihan dan pembayaran terdahulu → masukkan satu atau beberapa komponen metode → tunai mencatat tender/kembalian; non-tunai menunggu verifikasi → konfirmasi → tampilkan bukti pembayaran. Jangan menampilkan pembayaran PENDING sebagai lunas.

### 3.4 Pelanggan
Cari berdasarkan nomor anggota/nama/telepon bila tersedia → tampilkan riwayat order dan saldo/posisi piutang/deposit/kredit secara terpisah.

### 3.5 Keuangan
Tampilkan saldo dan ringkasan berdasarkan akun/ledger. Bedakan uang masuk aktual, pemakaian deposit/kredit, refund, pengeluaran, transfer, dan penyesuaian.

## 4. Form dan Validasi
- Gunakan label yang jelas, satuan eksplisit, dan nilai awal yang aman.
- Berat menerima input desimal lokal (mis. 2,5 kg) dan disimpan dalam representasi presisi yang disepakati.
- Nilai uang ditampilkan sebagai Rupiah; jangan memakai floating point untuk perhitungan uang.
- Override harga, refund, reversal, write-off, dan penyesuaian wajib meminta alasan yang relevan.
- Cegah double tap selama penyimpanan, tetapi tetap gunakan idempotensi di lapisan transaksi.
- Validasi harus menjelaskan cara memperbaiki input, bukan hanya menampilkan kode error.

## 5. Status dan Umpan Balik
- Bedakan status order, produksi, QC, pembayaran, settlement, dan refund.
- PENDING non-tunai harus terlihat jelas dan tidak ditampilkan sebagai penerimaan final.
- Tampilkan indikator offline/sinkronisasi tanpa menghalangi transaksi lokal.
- Saat gagal menyimpan, pertahankan input aman bila memungkinkan dan jelaskan apakah transaksi tersimpan atau tidak.
- Berikan konfirmasi untuk tindakan destruktif/sensitif; tidak ada penghapusan ledger diam-diam.

## 6. Nota, PDF, WhatsApp, dan Printer
- Sediakan preview order receipt dan payment receipt yang berbeda.
- Template dapat dikonfigurasi Owner dan memiliki versi.
- Dokumen lama memakai snapshot historis.
- Kegagalan share/print tidak boleh memicu transaksi pembayaran ulang.
- WhatsApp hanya membuka intent; status terkirim tidak boleh diasumsikan.

## 7. Aksesibilitas dan Perangkat
- Target uji utama: Lenovo Idea Tab TB336FU, RAM 4 GB, Android.
- Kontrol sentuh memiliki area yang memadai.
- Teks penting terbaca pada orientasi dan kepadatan layar berbeda.
- Hindari animasi berat, layar berlapis berlebihan, dan pemuatan daftar tanpa batas.
- Uji dengan keyboard virtual, rotasi layar, dan kondisi memori terbatas.

## 8. Kriteria Penerimaan UI
- Pengguna dapat menyelesaikan alur order dan pembayaran tanpa kebingungan status.
- Kesalahan input dan kegagalan operasi memiliki pesan yang dapat ditindaklanjuti.
- Hak akses UI sesuai role, dengan validasi otoritatif di domain.
- Tidak terjadi duplikasi saat tombol ditekan berulang.
- Layout tetap usable pada perangkat sasaran.
