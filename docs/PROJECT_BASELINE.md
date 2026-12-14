# Baseline Proyek — Laundry Management Android

**Status dokumen:** baseline proyek direkonsiliasi dengan Product Specification, Master Table Inventory, Decision Register, Roadmap, Verification Matrix, dan keputusan DEC-127–136 pada 2026-12-12.  
**Status implementasi:** parsial; implementasi onboarding/setup usaha dan owner telah tercatat. Status ini bukan pernyataan bahwa seluruh M0 atau milestone berikutnya telah lulus verifikasi.  

**Pembaruan status M3 (14 Desember 2026):** implementasi M3-B0–B7 dan automated CI telah selesai pada commit `e0c3cd44d297fabc234befcabfb044b82cae3585` (CI #489 PASS). Uji fisik M3-B8 pada Lenovo Idea Tab TB336FU belum dilakukan dan tetap PENDING; penerimaan/release M3 belum dinyatakan PASS. Catatan ini tidak mengubah baseline produk, scope, keputusan, atau schema.
**Repository:** `nizamkhadijah-ind/Laundry-management-android`.  
**Application ID:** `com.sumberbarokah.zamira` — disetujui melalui DEC-076.  
**Android namespace:** `com.nizamkhadijah.laundrymanagement`.

> Dokumen ini merekam baseline produk dan keputusan yang telah disepakati. Ini bukan DDL final, bukan bukti seluruh fitur telah diimplementasikan, dan bukan persetujuan untuk membangun seluruh roadmap sekaligus. Status rancangan, status verifikasi teknis, dan status implementasi harus dibedakan.

## 1. Tujuan produk

Aplikasi Android untuk membantu usaha laundry mengelola pelanggan, layanan, pesanan, proses produksi, serah terima, pembayaran, dan kegiatan operasional. Produk dirancang offline-first dengan pengembangan bertahap.

Aplikasi ditujukan untuk:
1. Laundry umum yang berlangganan perangkat lunak.
2. Laundry mitra program pembelian parfum/chemical yang memperoleh hak penggunaan dan manfaat program berdasarkan ketentuan terpisah.

Model untuk usaha selain laundry, termasuk kemungkinan aplikasi kafe/restoran, merupakan visi ekspansi jangka panjang dan bukan ruang lingkup implementasi sekarang.

## 2. Prinsip pengembangan

- MVP dahulu; fitur roadmap tidak dibangun sebelum kebutuhan dan dependensinya siap.
- Setiap milestone harus dapat diuji pada perangkat Android fisik.
- Repository GitHub adalah sumber utama kode dan dokumentasi proyek.
- Google AI Studio menjadi penulis kode utama; perubahan harus ditinjau melalui diff dan bukti build/test.
- Jangan menyatakan build atau test lulus tanpa hasil aktual.
- Pertahankan data historis dan hindari migration destruktif.
- Hindari over-engineering, terutama untuk target perangkat Android dengan RAM 4 GB.
- Cakupan produk MVP Inti/Lanjutan tidak otomatis menentukan urutan implementasi. Urutan teknis mengikuti Roadmap dan dependency.
- Spesifikasi yang telah disetujui tidak boleh diubah hanya karena implementasi dibagi ke sub-milestone.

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
- Kredit per lot memiliki masa berlaku 12 bulan sejak pemberian lot; konsumsi mengikuti FEFO.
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
- CRM sederhana MVP mencakup preferensi, catatan hubungan/penanganan khusus, dan tindak lanjut.
- CRM terintegrasi dengan profil pelanggan, bukan membuat profil duplikat.
- Preferensi pelanggan tidak diterapkan otomatis ke pesanan tanpa konfirmasi staf.
- Penggabungan pelanggan duplikat hanya setelah konfirmasi pemilik; histori dan seluruh relasi harus dipertahankan.

### 4.2 Layanan dan pesanan
- Layanan awal: kiloan dan satuan.
- Satu pesanan dapat memiliki beberapa baris layanan.
- Berat aktual mendukung desimal dan tidak dibulatkan otomatis; berat tagihan mengikuti aturan yang dikonfigurasi.
- Harga katalog dapat disesuaikan oleh pengguna berwenang dengan alasan dan jejak audit.
- Harga, layanan, dan aturan yang digunakan pada transaksi harus disimpan sebagai snapshot agar perubahan katalog tidak mengubah histori.
- Koreksi pesanan setelah disimpan harus menyimpan alasan dan histori perubahan.
- Nomor pesanan yang terlihat manusia terpisah dari UUID internal, unik, tidak digunakan ulang, dan aman untuk operasi offline.
- Penyimpanan pesanan dan konsumsi kredit mitra harus idempotent; retry/double tap tidak boleh membuat pesanan atau konsumsi kredit ganda.

### 4.3 Produksi, QC, dan serah terima
- Preset produksi default adalah Medium; Owner dapat mengaktifkan/menonaktifkan tahap yang disediakan. Editor workflow bebas tidak termasuk MVP (DEC-092).
- Perubahan alur berlaku untuk pesanan baru; pesanan lama mempertahankan snapshot alurnya.
- Perubahan tahap, aktor, waktu, QC, dan pengerjaan ulang harus dapat ditelusuri.
- Partial handover nonaktif secara default; Owner dapat mengaktifkannya sesuai kebijakan usaha (DEC-093).
- Pesanan belum dianggap selesai sampai seluruh barang diserahkan.
- Poin loyalitas pelanggan/mitra hanya diberikan satu kali setelah seluruh pesanan diserahkan.
- Insiden tidak otomatis mengubah pesanan atau transaksi keuangan; keputusan kompensasi/refund dilakukan terpisah dan tercatat.

## 5. Pembayaran dan keuangan

**Seluruh cakupan keuangan operasional berikut telah disetujui sebagai MVP.** Implementasi dilakukan bertahap melalui M5-A sampai M5-D; pembagian sub-milestone tidak mengubah statusnya menjadi fitur pasca-MVP.

### 5.1 Metode, transaksi, dan penerimaan
- Pemilik dapat membuat dan mengelola metode pembayaran sendiri. Metode bawaan dapat mencakup tunai, transfer bank, QRIS, e-wallet, kartu debit/kredit, dan metode manual lain.
- Integrasi API otomatis dengan bank/QRIS/e-wallet bukan syarat MVP; konfirmasi manual didukung.
- Metode pembayaran, akun penerimaan/sumber dana, transaksi pembayaran, dan alokasi pembayaran adalah entitas berbeda.
- Pembayaran DP, sebagian, pelunasan, sekaligus, satu metode, maupun gabungan beberapa metode.
- Satu proses pembayaran dapat dialokasikan ke beberapa pesanan dan beberapa pelanggan.
- Pembayar (payer) dapat berbeda dari pelanggan pemilik tagihan; keduanya harus tercatat terpisah.
- Pembayaran piutang, kelebihan pembayaran, refund penuh/sebagian, dan pengembalian deposit.
- Tunai mencatat uang diterima dan kembalian; non-tunai hanya diposting setelah verifikasi.

### 5.2 Deposit, saldo titipan, dan piutang
- Deposit sukarela dan saldo titipan dari kelebihan pembayaran dikelola sebagai dua jenis saldo terpisah.
- Keduanya dapat dipakai untuk satu atau beberapa pesanan dan tidak kedaluwarsa otomatis.
- Penggunaan deposit/saldo titipan untuk melunasi tagihan bukan penerimaan kas/bank baru.
- Pemindahan deposit maupun saldo titipan antar pelanggan memerlukan persetujuan pemilik, alasan, identitas asal/penerima, serta debit-kredit atomik.
- Pengelolaan piutang meliputi daftar per pelanggan/pesanan, pembayaran sebagian/lunas, batas kredit per pelanggan (termasuk tanpa batas), peringatan mendekati batas, dan persetujuan owner saat batas terlampaui.
- Jatuh tempo mendukung 7/14/30 hari atau tanggal khusus; status keterlambatan dan pengingat berhenti saat lunas.
- Write-off piutang memerlukan persetujuan owner dan alasan. Penerimaan kembali setelah write-off harus dicatat sebagai transaksi yang dapat ditelusuri.

### 5.3 Akun, pengeluaran, transfer, dan koreksi
- Pengelolaan beberapa akun kas, rekening bank, e-wallet, dan akun penerimaan lain; termasuk saldo awal, riwayat mutasi, serta status aktif/nonaktif.
- Pengeluaran operasional dan pembayaran pengeluaran.
- Transfer antar-akun, setoran tunai ke bank, dan penarikan tunai dari bank.
- Refund dan koreksi transaksi/saldo dengan alasan serta audit.
- Koreksi menggunakan adjustment/reversal yang dapat ditelusuri; saldo tidak boleh diedit langsung.

### 5.4 Invarian keuangan
- Pembayaran aktual, piutang, deposit, saldo titipan, refund, kredit transaksi mitra, dan poin loyalitas tidak boleh dicampur.
- Alokasi pembayaran tidak boleh melebihi dana bersih yang diterima atau kewajiban terkait.
- Transfer internal harus menghasilkan posting yang seimbang.
- Posting dan alokasi yang saling bergantung harus atomik dan idempotent.
- Kegagalan salah satu bagian transaksi atomik harus membatalkan seluruh rangkaian.
- Semua refund, koreksi, transfer saldo, dan write-off mencatat alasan, aktor, waktu, dan referensi transaksi asal.
- Struktur settlement, payer, alokasi pembayaran/deposit/kredit, account adjustment, dan batas kredit pelanggan telah diputuskan pada tingkat spesifikasi melalui DEC-079–DEC-082. Verifikasi composite FK, ownership, batas alokasi, approval, atomicity, idempotency, DDL/constraint, dan migration tetap terbuka.
- R-FIN-07 SPECIFICATION-RESOLVED melalui DEC-083/084: kas kecil memakai akun PETTY_CASH; top-up melalui transfer; pengeluaran melalui expense payment; setiap pemeriksaan disimpan di D23 cash_counts; variance nonnol yang disetujui owner memakai account_adjustments berkategori CASH_VARIANCE. Transaksi pemilik memakai D22 dan FK sumber ketujuh. Verifikasi teknis/DDL tetap OPEN.

## 6. Pelanggan, loyalitas, dan promosi

- Program loyalitas pelanggan laundry terpisah dari program poin mitra parfum.
- Keanggotaan pelanggan bersifat opsional.
- Poin pelanggan laundry diberikan setelah pesanan diserahterimakan penuh, dengan aturan dan snapshot yang berlaku saat perolehan.
- Penukaran hadiah, masa berlaku lot poin, persetujuan, dan pembalikan poin harus tercatat.
- Promosi dan komunikasi WhatsApp pada MVP menggunakan pesan yang disiapkan aplikasi; staf meninjau dan mengirim secara manual.
- Status membuka WhatsApp tidak boleh dianggap sebagai bukti pesan terkirim.
- CRM sederhana tetap berada dalam modul pelanggan dan tidak menduplikasi profil, riwayat pesanan, loyalitas, keluhan, promosi, segmentasi, atau analitik.

## 7. Pengaturan, dokumen, dan lampiran

- Navigasi utama: Beranda, Pesanan, Pelanggan, Keuangan, dan Lainnya.
- Tampilan responsif untuk HP dan tablet.
- Nota mendukung tampilan digital, berbagi WhatsApp, simpan/cetak PDF, serta printer Bluetooth yang kompatibel.
- Pemilik dapat mengonfigurasi identitas usaha, logo, susunan informasi, catatan/keterangan, dan elemen nota yang ditampilkan.
- Template nota memiliki versi; transaksi lama mempertahankan snapshot template yang digunakan.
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

### Android
- Kotlin.
- Jetpack Compose dan Material 3.
- Room/SQLite.
- MVVM dan StateFlow.
- WorkManager untuk pekerjaan latar yang dapat diulang.
- Android Keystore untuk perlindungan material kunci.
- Storage Access Framework untuk pemilihan lokasi file/backup.

### Backend pusat
Backend pusat direncanakan sebagai modular monolith dengan PostgreSQL dan API HTTPS. Framework, hosting, autentikasi pusat, deployment, dan detail kontrak API belum diputuskan. Rencana tersebut bukan bukti bahwa backend sudah tersedia atau telah diverifikasi.

## 10. Inventaris database kerja

Baseline aktif mengikuti `MASTER_TABLE_INVENTORY.md`, ERD, Data Dictionary, dan Decision Register:

| Domain | Local | Server | Total |
|---|---:|---:|---:|
| A — Identitas | 8 | 0 | 8 |
| B — Pelanggan, layanan, pesanan | 15 | 0 | 15 |
| C — Produksi dan serah terima | 15 | 0 | 15 |
| D — Keuangan | 26 | 0 | 26 |
| E — Loyalitas dan program mitra | 26 | 2 | 28 |
| F — Persediaan dan aset | 23 | 0 | 23 |
| G — Pengaturan, dokumen, backup | 25 | 0 | 25 |
| H — Registrasi, lisensi, sinkronisasi | 8 | 30 | 38 |
| **Total** | **146** | **32** | **178** |

Rincian baseline:
- 178 identitas fisik: 146 LOCAL + 32 SERVER.
- 177 nama tabel berbeda; satu nama tabel memiliki identitas fisik LOCAL cache dan SERVER authoritative.
- Klasifikasi produk per DEC-132: 87 MVP Inti (H2 + E11–E15 sebagai slice terbatas M3) + 91 MVP Lanjutan.
- `app_update_records` adalah kandidat yang belum disetujui dan tidak termasuk baseline.
- `partner_program_rules` memiliki cache LOCAL dan sumber authoritative SERVER; `partner_rewards` juga memiliki cache LOCAL dan sumber authoritative SERVER sesuai inventaris.
- Tidak ada foreign key lintas database LOCAL–SERVER.
- Jumlah/ownership/klasifikasi inventaris telah direkonsiliasi, tetapi hal tersebut bukan bukti bahwa seluruh kolom, relasi, constraint, index, DDL, atau migration telah lulus verifikasi teknis.
- Inventaris adalah daftar kerja dan bukan instruksi membuat seluruh tabel sekaligus.

## 11. Tahapan implementasi

Urutan milestone kerja:
- M0 — Fondasi proyek Android.
- M1 — Database lokal dan identitas usaha/pengguna.
- M2 — Pelanggan, CRM dasar, dan katalog layanan.
- M3 — Pesanan dan aturan transaksi.
- M4 — Produksi, QC, insiden, dan serah terima.
- M5 — Keuangan MVP dan nota, dibagi menjadi:
  - M5-A: pembayaran dasar dan nota.
  - M5-B: pembayaran lintas pesanan/pelanggan dan payer pihak ketiga.
  - M5-C: piutang, deposit, saldo titipan, dan refund.
  - M5-D: akun keuangan, pengeluaran, transfer, setoran/penarikan, dan koreksi.
- M6 — Backup, pengingat, dan laporan dasar.

Cakupan M5 yang komprehensif tetap MVP. M5-B/C/D hanya boleh dimulai setelah gap schema Domain D ditutup dan definisi yang relevan pada Data Dictionary, ERD, serta Physical Specification konsisten. Keputusan settlement DEC-079, transfer deposit/kredit DEC-080, account adjustment DEC-081, dan credit limit DEC-082 sudah specification-resolved; status tersebut tidak sama dengan TECH-VERIFIED.

Setiap milestone harus memiliki kriteria penerimaan, pengujian otomatis yang relevan, dan pengujian pada perangkat fisik sebelum berlanjut. Status milestone hanya boleh dinyatakan lulus berdasarkan bukti aktual.

## 12. Keputusan dan pekerjaan yang masih terbuka

Hal berikut belum boleh dianggap final:
- Nama, harga, dan isi paket langganan.
- Tarif kredit transaksi, konversi poin, batas reward, dan unit economics program parfum.
- Pilihan enkripsi database lokal dan parameter KDF backup.
- Framework, hosting, autentikasi, dan deployment backend.
- Kebijakan retensi data.
- Metode valuasi persediaan.
- R-FIN-07: verifikasi teknis D22, kas kecil, approval, FK sumber ketujuh, atomicity/idempotency, reversal, dan rekonstruksi saldo.
- Verifikasi teknis Domain D: composite FK/ownership, batas alokasi, approval, atomicity, idempotency, CHECK/UNIQUE atau mekanisme setara, DDL, dan migration.
- Definisi fisik, relasi, PK/FK termasuk composite FK tenant, UNIQUE/CHECK, index, referential action, atomicity, DDL SQLite/Room/PostgreSQL, dan migration untuk domain yang belum TECH-VERIFIED.
- Aturan ekonomi program mitra (tarif kredit, rasio/konversi poin, batas reward, dan unit economics) tetap terbuka; fitur ekonomi penuh tidak termasuk slice kredit minimum M3.
- Preset workflow produksi Medium telah diputuskan melalui DEC-092; editor workflow bebas tetap di luar MVP.

Klasifikasi 87 MVP Inti dan 91 MVP Lanjutan telah direkonsiliasi pada inventaris setelah DEC-132/134 mempromosikan H2 dan E11–E15 sebagai prerequisite order/credit terbatas; klasifikasi tersebut bukan urutan implementasi semua tabel. Verifikasi fisik skema dan implementasi tetap pekerjaan terpisah.

## 13. Aturan perubahan dokumen

- Keputusan yang telah disepakati tidak boleh dibuka ulang tanpa konflik atau bukti baru.
- Perubahan harus mencatat alasan, dampak pada tabel/API/UI, dan kebutuhan migration.
- Jangan mengubah histori transaksi melalui perubahan master data.
- Jangan menambah tabel hanya untuk menutup celah desain sebelum memeriksa apakah tabel yang ada dapat menanganinya.
- Dokumen ini diperbarui seiring keputusan dan implementasi aktual; status rancangan harus dibedakan dari status kode yang sudah berjalan.
- Jika ada perbedaan angka inventaris, gunakan baseline terbaru yang telah direkonsiliasi pada Master Table Inventory dan Verification Matrix, bukan angka historis dari revisi dokumen lama.


## R-FIN-07 — keputusan konseptual final (10 Desember 2026)
Kas kecil menggunakan akun PETTY_CASH; top-up melalui transfer internal; pengeluaran melalui expenses/expense_payment_allocations; cash count disimpan pada D23 cash_counts sebagai snapshot dan selisih yang disetujui owner memakai account_adjustments. Kontribusi modal, return modal, prive, pinjaman pemilik, dan pembayaran kembali memakai D22 owner_funding_transactions serta FK sumber ketujuh financial_transactions. Klasifikasi ekuitas/kewajiban dipisahkan dari pendapatan/biaya. Status spesifikasi selesai; DDL, constraints, atomicity/idempotency, reversal, dan pengujian teknis tetap terbuka.
