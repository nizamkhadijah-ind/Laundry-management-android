# Baseline Proyek — Laundry Management Android

**Status dokumen:** baseline awal hasil konsolidasi pembahasan.  
**Status implementasi:** belum dimulai.  
**Repository:** `nizamkhadijah-ind/Laundry-management-android`.

> Dokumen ini merekam keputusan yang telah disepakati. Ini bukan DDL final, bukan bukti implementasi, dan bukan persetujuan untuk membangun seluruh roadmap sekaligus. Detail yang belum diputuskan ditandai sebagai terbuka.

## 1. Tujuan produk

Aplikasi Android untuk membantu usaha laundry mengelola pelanggan, layanan, pesanan, proses produksi, serah terima, pembayaran, dan kegiatan operasional. Produk dirancang offline-first dengan pengembangan bertahap.

Aplikasi ditujukan untuk:
1. Laundry umum yang berlangganan perangkat lunak.
2. Laundry mitra program pembelian parfum/chemical yang memperoleh hak penggunaan dan manfaat program berdasarkan ketentuan terpisah.

Model untuk usaha selain laundry merupakan kemungkinan ekspansi jangka panjang, bukan ruang lingkup implementasi sekarang.

## 2. Prinsip pengembangan

- MVP dahulu; fitur roadmap tidak dibangun sebelum kebutuhan dan dependensinya siap.
- Setiap milestone harus dapat diuji pada perangkat Android fisik.
- Repository GitHub adalah sumber utama kode dan dokumentasi proyek.
- Google AI Studio menjadi penulis kode utama; perubahan harus ditinjau melalui diff dan bukti build/test.
- Jangan menyatakan build atau test lulus tanpa hasil aktual.
- Pertahankan data historis dan hindari migration destruktif.
- Hindari over-engineering, terutama untuk target perangkat Android dengan RAM 4 GB.

## 3. Model bisnis

### 3.1 Pelanggan perangkat lunak umum
- Membayar langganan aplikasi.
- Kapasitas transaksi tidak dibatasi oleh kredit parfum.
- Dapat memperoleh poin apresiasi penggunaan, tetapi poin ini tidak dapat ditukar dengan hadiah khusus program mitra parfum.
- Paket dan add-on menentukan akses fitur; bukan pengembangan kode khusus untuk setiap pelanggan.

### 3.2 Laundry mitra parfum
- Hak penggunaan aplikasi terkait program pembelian parfum.
- Kredit transaksi diberikan berdasarkan volume pembelian sesuai aturan program.
- Satu pesanan baru yang berhasil disimpan mengonsumsi satu kredit.
- Kredit dan poin merupakan saldo/ledger yang berbeda.
- Kredit per lot memiliki masa berlaku 12 bulan sejak pemberian lot.
- Ketika kredit habis, pembuatan pesanan baru dikunci; fitur lain dan akses data tetap tersedia sesuai masa tenggang dan kebijakan program.
- Pengembalian kredit memerlukan alasan dan persetujuan pusat; saldo tidak boleh diedit langsung.
- Poin mitra diberikan satu kali setelah seluruh pesanan diserahkan kepada pelanggan, bukan saat pesanan dibuat atau dibayar.
- Penukaran kredit menjadi parfum dan pemberian poin atas penukaran tersebut memerlukan pengamanan ekonomi, batas, dan aturan anti-penghitungan ganda sebelum implementasi.

### 3.3 Pemisahan hak
Lisensi aplikasi, kredit transaksi, dan poin loyalitas adalah tiga hak/saldo yang berbeda dan tidak boleh dicampur.

## 4. Ruang lingkup operasional laundry

### 4.1 Pelanggan dan CRM dasar
- Nomor member otomatis sebagai identitas internal MVP; QR/member digital berada di roadmap.
- Nama dan nomor telepon bukan kunci unik pelanggan.
- Nomor telepon opsional; pesanan tanpa nomor telepon tetap diperbolehkan.
- CRM sederhana mencakup preferensi, catatan penanganan, dan tindak lanjut; terintegrasi dengan profil pelanggan, bukan membuat profil duplikat.

### 4.2 Layanan dan pesanan
- Layanan awal: kiloan dan satuan.
- Satu pesanan dapat memiliki beberapa baris layanan.
- Berat aktual mendukung desimal dan tidak dibulatkan otomatis.
- Harga katalog dapat disesuaikan oleh pengguna berwenang dengan alasan dan jejak audit.
- Harga, layanan, dan aturan yang digunakan pada transaksi harus disimpan sebagai snapshot agar perubahan katalog tidak mengubah histori.
- Koreksi pesanan setelah disimpan harus menyimpan alasan dan histori perubahan.
- Nomor pesanan yang terlihat manusia terpisah dari UUID internal, unik, tidak digunakan ulang, dan aman untuk operasi offline.

### 4.3 Produksi dan serah terima
- Alur produksi menggunakan preset bertahap; preset default belum dikunci.
- Perubahan alur berlaku untuk pesanan baru; pesanan lama mempertahankan snapshot alurnya.
- Perubahan tahap, aktor, waktu, QC, dan pengerjaan ulang harus dapat ditelusuri.
- Pengambilan sebagian dapat diaktifkan melalui kebijakan usaha.
- Poin loyalitas hanya diberikan setelah seluruh pesanan diserahkan.
- Insiden tidak otomatis mengubah pesanan atau transaksi keuangan; keputusan kompensasi/refund dilakukan terpisah dan tercatat.

## 5. Pembayaran dan keuangan

- Metode pembayaran dapat dikonfigurasi: tunai, transfer, QRIS, e-wallet, kartu, dan metode manual lain.
- MVP inti mendukung pembayaran/DP/ pelunasan, beberapa pembayaran dan beberapa metode untuk satu pesanan, histori pembayaran, serta konfirmasi manual.
- Pembayaran aktual harus dibedakan dari penggunaan deposit atau kredit pelanggan.
- Uang yang diterima, alokasi pembayaran, piutang, deposit, kredit pelanggan, refund, pengeluaran, dan transfer akun harus dapat ditelusuri secara terpisah.
- Penggunaan deposit/kredit untuk melunasi tagihan tidak boleh dicatat sebagai penerimaan kas/bank baru.
- Pengembalian dana menggunakan transaksi refund/reversal, bukan menghapus transaksi lama.
- Alokasi lintas banyak pesanan/pelanggan, deposit, kredit pelanggan, dan rekonsiliasi lanjutan berada pada tahap lanjutan; desainnya harus konsisten dengan ledger sebelum dibuat.

## 6. Pelanggan, loyalitas, dan promosi

- Program loyalitas pelanggan laundry terpisah dari program poin mitra parfum.
- Keanggotaan pelanggan bersifat opsional.
- Poin pelanggan laundry diberikan setelah pesanan diserahterimakan penuh, dengan aturan dan snapshot yang berlaku saat perolehan.
- Penukaran hadiah, masa berlaku lot poin, persetujuan, dan pembalikan poin harus tercatat.
- Promosi dan komunikasi WhatsApp pada MVP menggunakan pesan yang disiapkan aplikasi; staf meninjau dan mengirim secara manual.
- Status membuka WhatsApp tidak boleh dianggap sebagai bukti pesan terkirim.

## 7. Pengaturan, dokumen, dan lampiran

- Navigasi utama: Beranda, Pesanan, Pelanggan, Keuangan, dan Lainnya.
- Tampilan responsif untuk HP dan tablet.
- Nota mendukung tampilan digital, berbagi WhatsApp, simpan/cetak PDF, serta printer Bluetooth yang kompatibel.
- Template nota memiliki versi; dokumen transaksi lama mempertahankan snapshot.
- Foto kondisi barang, insiden, dan bukti pembayaran bersifat opsional sesuai kebutuhan.
- File disimpan di luar database; database menyimpan metadata dan relasi.
- Backup mencakup database, metadata, lampiran, manifest, dan pemeriksaan integritas.
- Restore harus divalidasi dan dilakukan secara aman tanpa merusak database aktif jika proses gagal.

## 8. Keamanan dan operasi offline

- Isolasi data per usaha wajib diterapkan.
- Hak akses diperiksa di lapisan bisnis/repository, bukan hanya dengan menyembunyikan tombol UI.
- Perubahan ekonomi menggunakan ledger append-only dan operasi idempotent.
- Permintaan yang memerlukan persetujuan pusat tetap pending saat offline; tidak boleh mengubah saldo sebelum disetujui.
- Data sensitif tidak boleh dicatat dalam log.
- Database lokal dan backup harus dilindungi dengan mekanisme enkripsi yang dipilih setelah uji kompatibilitas perangkat.
- Satu perangkat utama per usaha adalah asumsi MVP awal.
- Sinkronisasi multi-perangkat dan platform desktop bukan target implementasi awal.

## 9. Arsitektur teknis sasaran

Sasaran Android:
- Kotlin
- Jetpack Compose dan Material 3
- Room/SQLite
- MVVM dan StateFlow
- WorkManager untuk pekerjaan latar yang dapat diulang
- Android Keystore untuk perlindungan material kunci
- Storage Access Framework untuk pemilihan lokasi file/backup

Backend pusat direncanakan sebagai modular monolith dengan PostgreSQL dan API HTTPS. Framework, hosting, autentikasi pusat, serta detail kontrak API belum diputuskan.

## 10. Inventaris database kerja

Inventaris konseptual yang direkonsiliasi dalam pembahasan:

| Domain | Local | Server | Total |
|---|---:|---:|---:|
| A — Identitas | 7 | 0 | 7 |
| B — Pelanggan, layanan, pesanan | 15 | 0 | 15 |
| C — Produksi dan serah terima | 15 | 0 | 15 |
| D — Keuangan | 21 | 0 | 21 |
| E — Loyalitas dan program mitra | 25 | 2 | 27 |
| F — Persediaan dan aset | 23 | 0 | 23 |
| G — Pengaturan, dokumen, backup | 25 | 0 | 25 |
| H — Registrasi, lisensi, sinkronisasi | 8 | 30 | 38 |
| **Total** | **139** | **32** | **171** |

Inventaris ini adalah daftar kerja yang harus ditelusuri ke spesifikasi tabel dan DDL. Jumlah tersebut tidak berarti semua tabel masuk MVP inti.

## 11. Tahapan implementasi

Urutan milestone kerja yang disepakati:

- M0 — Fondasi proyek Android.
- M1 — Database lokal dan identitas usaha/pengguna.
- M2 — Pelanggan, CRM dasar, dan katalog layanan.
- M3 — Pesanan dan aturan transaksi.
- M4 — Produksi, QC, insiden, dan serah terima.
- M5 — Pembayaran dasar dan nota.
- M6 — Backup, pengingat, dan laporan dasar.

Setiap milestone harus memiliki kriteria penerimaan, pengujian otomatis yang relevan, dan pengujian pada perangkat fisik sebelum berlanjut.

## 12. Keputusan yang masih terbuka

Jangan menganggap hal berikut sudah final:
- Nama, harga, dan isi paket langganan.
- Tarif kredit transaksi, konversi poin, batas reward, dan unit economics program parfum.
- Preset produksi default.
- Pilihan enkripsi database lokal dan parameter KDF backup.
- Framework, hosting, autentikasi, dan deployment backend.
- Kebijakan retensi data.
- Metode valuasi persediaan.
- Detail final settlement untuk pembayaran campuran dan penggunaan deposit/kredit.
- Klasifikasi final MVP Inti/MVP Lanjutan/Roadmap untuk seluruh 171 tabel.

## 13. Aturan perubahan dokumen

- Keputusan yang telah disepakati tidak boleh dibuka ulang tanpa konflik atau bukti baru.
- Perubahan harus mencatat alasan, dampak pada tabel/API/UI, dan kebutuhan migration.
- Jangan mengubah histori transaksi melalui perubahan master data.
- Jangan menambah tabel hanya untuk menutup celah desain sebelum memeriksa apakah tabel yang ada dapat menanganinya.
- Dokumen ini diperbarui seiring keputusan dan implementasi aktual; status rancangan harus dibedakan dari status kode yang sudah berjalan.
