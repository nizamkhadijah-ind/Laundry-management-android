# Arsip Chat — Penyatuan Spesifikasi Produk dan MVP Laundry
Tanggal arsip: 2026-12-08
Sumber: teks chat yang dikirim pengguna dalam percakapan ini.
Status: SUMBER ASLI; dipertahankan sebagai arsip, bukan otomatis menggantikan dokumen lain.

---

```text
Kita langsung masuk ke penyatuan spesifikasi. Saya akan menggunakan seluruh keputusan yang sudah kita sepakati sebagai sumber utama, bukan memulai perancangan dari nol.

Ada satu koreksi penting dari pembahasan sebelumnya: fitur yang sudah disetujui masuk MVP tidak boleh saya pindahkan begitu saja ke Roadmap hanya karena implementasinya lebih kompleks. Kita boleh membangunnya belakangan melalui beberapa milestone, tetapi status ruang lingkup produknya tetap MVP.

### Dokumen Induk Spesifikasi Produk dan MVP Laundry

Penyusunan spesifikasiVersi kerja 1.0

### 1. Pembagian ruang lingkup produk

Kita menggunakan tiga tingkatan berikut.

| Tingkatan | Makna |
|---|---|
| MVP Inti | Fungsi minimum agar laundry dapat beroperasi |
| MVP Lanjutan | Fitur lengkap yang sudah disetujui untuk MVP, tetapi dibangun setelah fondasi stabil |
| Roadmap | Pengembangan setelah MVP, bukan kewajiban rilis pertama |

### 2. Peta modul MVP

A. Fondasi aplikasi — MVP Inti
- Identitas dan profil usaha.
- Onboarding terpandu.
- Login pemilik dan karyawan.
- PIN dan pengelolaan sesi.
- Hak akses individual.
- Navigasi lima menu utama.
- Database lokal.
- Offline-first.
- Audit trail.
- Tema dan bahasa Indonesia.
- Pengaturan usaha.

B. Operasional laundry — MVP Inti
- Pelanggan dan nomor member otomatis.
- Katalog layanan kiloan dan satuan.
- Varian layanan dan tarif.
- Pembuatan pesanan dengan beberapa layanan.
- Perhitungan berat dan harga.
- Diskon dan biaya tambahan.
- Pembayaran dasar, DP, dan pelunasan.
- Produksi dan QC.
- Penyerahan pesanan.
- Pembatalan dan refund dasar.
- Penanganan insiden dasar.
- Nomor pesanan otomatis.
- Nota digital, PDF, dan WhatsApp.
- Pencarian dan riwayat.
- Dashboard operasional.

C. Keuangan — MVP Lanjutan
- Pembayaran lengkap dan alokasi lintas pesanan.
- Piutang dan deposit.
- Saldo titipan.
- Refund dan koreksi lanjutan.
- Berbagai akun kas, bank, dan e-wallet.
- Transfer antar-akun.
- Pengeluaran dan kas kecil.
- Modal, prive, dan pinjaman pemilik.
- Tutup kas.
- Laporan keuangan.

D. Pengelolaan usaha — MVP Lanjutan
- Persediaan dan stok opname.
- Penggunaan bahan.
- Aset dan perawatan.
- Pengelolaan karyawan.
- Penugasan dan pemantauan tugas.
- Checklist operasional.
- Pengingat dan notifikasi.
- Komplain dan pengerjaan ulang lengkap.
- CRM sederhana.
- Pengelolaan dokumen dan bukti transaksi.
- Backup otomatis dan manual.
- Pemulihan data.

E. Pelanggan dan pertumbuhan — MVP Lanjutan
- Keanggotaan laundry.
- Poin dan katalog hadiah.
- Voucher dan referral.
- Promosi.
- Segmentasi pelanggan.
- Analitik pelanggan.
- Penilaian kepuasan.
- Laporan efektivitas promosi.

F. Ekosistem parfum dan layanan pusat — MVP tahap ekosistem
- Registrasi mitra parfum.
- Paket dan lisensi.
- Kredit transaksi.
- Poin mitra parfum.
- Masa tenggang.
- Penukaran kredit dan hadiah.
- Persetujuan pusat.
- Panel administrator web.
- Pengumuman pusat.
- Sinkronisasi dengan server.

Seluruh modul yang sebelumnya telah disetujui sebagai MVP tetap berada dalam cakupan tersebut. Perbedaan kelompok hanya menentukan urutan pembangunan.

### 3. Fitur yang benar-benar masuk Roadmap
- Multi-cabang dan multi-gudang.
- Penggunaan multi-perangkat secara bersamaan.
- Aplikasi atau portal pelanggan terpisah — bahkan sebelumnya sudah diputuskan tidak menjadi bagian Roadmap saat ini.
- Aplikasi komputer atau platform web operasional.
- Sinkronisasi cloud dan integrasi Google Drive.
- Integrasi otomatis bank, QRIS, dan payment gateway.
- Integrasi akuntansi eksternal.
- Absensi biometrik, GPS, dan payroll lengkap.
- Perhitungan pemakaian stok otomatis berdasarkan resep layanan.
- Analitik prediktif dan AI.
- Otomatisasi pemasaran tingkat lanjut.
- Sistem pemasok dan utang pembelian.

### 4. Aturan arsitektur lintas modul
| Area | Ketentuan wajib |
|---|---|
| Data | Setiap usaha memiliki isolasi data |
| Transaksi | Pencatatan atomik dan idempotent |
| Keuangan | Ledger, bukan mengubah saldo langsung |
| Riwayat | Koreksi menambah catatan, bukan menghapus sejarah |
| Harga | Snapshot harga dan aturan transaksi |
| Hak akses | Validasi di logika bisnis |
| Offline | Operasional utama tetap berjalan |
| Sinkronisasi | Antrean, ID unik, dan penanganan konflik |
| Backup | Enkripsi, validasi, dan pemulihan aman |
| File | Metadata di database, file dikelola terpisah |
| Keamanan | Android Keystore dan perlindungan data |
| Kompatibilitas | Database harus dapat berkembang melalui migrasi |

Modul kredit transaksi, poin mitra parfum, poin pelanggan laundry, dan pembayaran pelanggan tidak boleh dicampur menjadi satu jenis saldo. Semuanya memiliki sumber, tujuan, hak, dan aturan koreksi berbeda.

### 5. Urutan implementasi yang lebih realistis
1. Fondasi dan keamanan: database, identitas usaha, pengguna, PIN, hak akses, audit, onboarding.
2. Pelanggan dan katalog layanan: data pelanggan, layanan, varian, tarif, konfigurasi perhitungan.
3. Mesin transaksi pesanan: pembuatan pesanan, kalkulasi, pembayaran dasar, koreksi, pembatalan, refund.
4. Produksi dan penyerahan: tahapan produksi, QC, tugas dasar, insiden, penyerahan.
5. Nota dan pengalaman operasional: pencarian, riwayat, dashboard, nota, WhatsApp, printer.
6. Keuangan lengkap dan pengendalian usaha: akun keuangan, stok, aset, pengeluaran, checklist, laporan, backup.
7. CRM, pelanggan, dan pertumbuhan: keanggotaan, loyalitas, promosi, voucher, referral, komplain lengkap, analitik.
8. Ekosistem parfum dan pusat: lisensi, kredit, poin mitra, persetujuan, panel admin, sinkronisasi.

Urutan ini bukan berarti setiap tahap harus selesai dalam satu kali pengerjaan. Masing-masing akan dipecah lagi menjadi milestone kecil yang bisa dibangun dan diuji di perangkat fisik.

### 6. Tahap selanjutnya: audit konsistensi spesifikasi
Area risiko:
- Pesanan dan pembayaran: perubahan nilai pesanan setelah DP.
- Pembatalan dan produksi: perhitungan pekerjaan yang sudah dilakukan.
- Penyerahan sebagian: hubungan jumlah barang, pembayaran, dan poin.
- Stok dan pengeluaran: mencegah pembelian barang dihitung dua kali.
- Kredit dan poin parfum: kedaluwarsa per lot dan transaksi reversal.
- Backup: pemulihan lintas perangkat menggunakan recovery password.
- Offline dan sinkronisasi: konflik perubahan serta transaksi yang menunggu persetujuan.
- Hak akses: tindakan sensitif dan pengecualian pemilik.
- Snapshot konfigurasi: perubahan harga, aturan, dan template tidak mengubah sejarah.

Spesifikasi belum siap coding hanya karena daftar fiturnya lengkap. Tahap berikutnya adalah audit konsistensi dan ketergantungan antarmodul sebagai dasar ERD, struktur database, aturan transaksi, dan arsitektur Android.
```
