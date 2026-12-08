# Project Master Context — Laundry Management Android

Status: rekonstruksi konteks, bukan spesifikasi implementasi final.
Baseline main saat branch dibuat: 349d9e8e52cf3dd7e74f875495bcc137ca134321.

## Tujuan
Dokumen ini adalah titik masuk lintas percakapan. Sumber yang bertentangan harus dicatat, bukan dipilih diam-diam. Pengguna boleh menempelkan kutipan lama secara acak dan tidak lengkap; asisten bertugas mengurutkan dan merekonsiliasi, bukan meminta pengguna merangkum ulang.

## Produk
Aplikasi Android manajemen operasional laundry yang mendukung model usaha pemasok parfum/chemical laundry. Bukan POS laundry generik. Laundry pelanggan software dan mitra parfum adalah dua kelompok berbeda:
- Laundry pelanggan dapat memakai subscription software dan program loyalitas laundry.
- Mitra parfum memakai model pembelian/kredit parfum dan program poin/reward mitra.
- Kredit/poin mitra tidak boleh dicampur dengan tagihan subscription atau loyalitas pelanggan laundry.
Ekspansi kafe/restoran adalah visi jangka panjang, bukan ruang lingkup pembangunan sekarang.

## Platform
- Android offline-first; UI Bahasa Indonesia; IDR; tampilan Asia/Jakarta; penyimpanan waktu UTC.
- SQLite + Room untuk database lokal, 139 tabel dalam inventaris desain.
- PostgreSQL untuk database pusat, 32 tabel dalam inventaris desain; statusnya masih rekomendasi pada DB-002, belum keputusan implementasi final.
- REST API HTTPS; tidak ada database bersama dan tidak ada FK lintas database.
- Satu perangkat utama per laundry merupakan asumsi MVP.
- Sasaran perangkat RAM 4 GB; hemat memori, pagination, batch, dan uji perangkat fisik.
- Google AI Studio menulis kode utama; ChatGPT berperan sebagai arsitek, prompt engineer, dan auditor. Jangan mengganti verifikasi langsung dengan laporan buatan AI Studio.

## Navigasi
Lima menu: Beranda, Pesanan, Pelanggan, Keuangan, Lainnya. Phone memakai bottom navigation; tablet memakai rail/panel responsif.

## Keputusan produk yang sudah tercatat
### Pelanggan/CRM
- Nomor member otomatis untuk MVP; QR/identitas digital ditunda.
- Nama dan telepon bukan unique key; telepon opsional.
- CRM sederhana terintegrasi ke profil pelanggan: preferensi, catatan hubungan/penanganan, pengingat tindak lanjut.
- Tidak membuat profil CRM duplikat atau menggandakan riwayat, loyalitas, keluhan, promosi, segmentasi, analitik.
- Preferensi tidak otomatis diterapkan ke pesanan; staf mengonfirmasi.

### Pesanan/produksi
- Kiloan dan satuan; beberapa baris layanan per pesanan.
- Berat aktual dan berat tagihan terpisah; tanpa pembulatan otomatis di luar aturan layanan.
- Biaya tambahan tetap/per unit/persentase; diskon memakai otorisasi, alasan, batas, atau persetujuan.
- Nomor pesanan unik, immutable, tidak digunakan ulang; UUID adalah primary key.
- Pemeriksaan kondisi dapat mencakup noda, sobek, risiko luntur, kantong, instruksi, foto.
- Workflow dapat membagi tugas tanpa pesanan/kredit baru. Perubahan workflow hanya untuk pesanan baru; pesanan lama menyimpan snapshot.
- QC per item/layanan, temuan bersejarah; gagal QC kembali ke tahap relevan.
- Serah terima parsial dapat dikonfigurasi; order selesai setelah seluruh item diserahterimakan.
- Default lunas sebelum serah terima; pengguna berwenang dapat mengizinkan belum lunas.
- Poin pelanggan setelah seluruh order diserahterimakan, sekali per order.

### Keuangan
- DP, pembayaran parsial, beberapa pembayaran/metode.
- Metode: tunai, transfer, QRIS, e-wallet, debit/kredit, lainnya.
- Payment method berbeda dari receiving account dan allocation.
- Pembayar dapat berbeda dari pelanggan/debitur.
- Tunai mencatat uang diterima/kembalian; non-tunai tidak ada kembalian. Transfer/QRIS setelah verifikasi.
- Deposit dan kredit adalah saldo/kewajiban berbeda. Pemakaian bukan penerimaan uang baru.
- Refund penuh/parsial tidak melebihi uang yang benar-benar diterima.
- Write-off oleh pemilik dengan alasan bukan pembayaran; pemulihan utang adalah penerimaan baru yang ditautkan.
- Transfer deposit perlu persetujuan dan debit/kredit atomik.
- payments hanya uang yang benar-benar diterima. supplier_payments adalah arus kas keluar aktual; inventory_purchase_payments hanya alokasi pembelian, bukan mutasi akun kedua.
- financial_transactions memiliki tepat satu sumber valid; account_transactions satu mutasi kas/bank aktual.
- Uang integer IDR; tanpa float; pembulatan per baris half-up lalu jumlahkan.

### Loyalitas/mitra
- Loyalitas laundry pelanggan terpisah dari poin mitra parfum.
- Poin pelanggan diberikan setelah serah terima penuh, sekali/order, berdasarkan nilai eligible dan snapshot aturan.
- Reward perlu approval; penolakan tidak mendebit poin; pembatalan melakukan reversal.
- Kredit mitra dari volume pembelian parfum, per lot dengan expiry 12 bulan, pemakaian FEFO.
- Kredit habis memblokir pesanan baru; grace 30 hari dapat dikonfigurasi. Data tetap dapat diekspor.
- Pengembalian kredit perlu alasan dan approval pusat; offline masuk pending queue.
- Exchange kelebihan kredit dengan parfum dapat memperoleh poin seperti pembelian, tetapi batas dan anti-double-counting belum final.

### Pengingat, promosi, laporan
- Reminder MVP: melewati estimasi selesai, selesai belum diambil, pembayaran tertunda, jadwal ambil/antar; dapat dikonfigurasi.
- WhatsApp manual setelah ditinjau; membuka WhatsApp bukan bukti terkirim.
- Laporan MVP: operasional, keuangan/penerimaan aktual, pelanggan; filter tanggal.
- Dashboard: pesanan baru, diproses, menunggu QC, siap ambil, belum diambil, unpaid count/amount, uang aktual diterima hari ini.
- Promosi memiliki snapshot audiens dan status Draft/Scheduled/Active/Ended/Cancelled; metrik pengiriman, pemakaian, konversi, biaya.
- Segmen new/active/inactive/member/high-frequency dapat tumpang tindih; perubahan aturan tidak menulis ulang audiens lama.

### Inventaris/aset
- inventory movement ledger adalah sumber kebenaran kuantitas.
- Dokumen pembelian tidak menambah stok; penerimaan yang disetujui menambah stok.
- Penerimaan parsial, barang rusak, adjustment, reversal.
- Unit pembelian/pemakaian dapat berbeda melalui rasio integer dan snapshot; detail belum final.
- FIFO vs weighted average belum diputuskan.
- Jangan auto-consume stok per kg sebelum data mendukung.
- Aset terpisah dari stok; maintenance lanjutan; depresiasi ditunda.

### Lisensi/pusat
- Paket Basic/Business/Professional konseptual; nama/harga/fitur belum final.
- Trial/grace tidak menghapus data. Expiry dapat membatasi order baru/fitur berbayar tetapi backup/export/history tetap tersedia.
- Registrasi lokal, registrasi pusat, aktivasi lisensi adalah proses berbeda.
- Registrasi offline menunggu validasi pusat; approval belum boleh dianggap aktif.
- Satu Super Admin awal; MFA direkomendasikan.
- Server mengelola akun, paket, lisensi, mitra, kredit/poin, approval, kebijakan, promosi, audit.

### Backup/keamanan
- Backup default harian; owner dapat memilih harian/mingguan.
- Backup DB + file, terenkripsi, manifest dan checksum.
- Password pemulihan khusus; rahasia tidak disimpan plaintext.
- Perangkat baru memakai Keystore key baru; kehilangan password pemulihan berarti backup tidak dapat dipulihkan.
- KDF Argon2id atau PBKDF2-HMAC-SHA256 dan parameter perlu diuji pada tablet 4 GB.
- Restore preflight, staging, validasi, atomic swap; retensi masih open.

## Aturan pengembangan
- MVP bertahap; jangan membangun 171 tabel sekaligus.
- Jangan membuat DDL produksi sebelum kontrak fisik, dependensi, dan klasifikasi MVP disepakati.
- Jangan menimpa dokumen/kode tanpa diff dan alasan.
- Setelah AI Studio push, audit repository, commit, diff, workflow, test/build artifacts. Jangan klaim lulus tanpa bukti.
- Setiap milestone punya acceptance criteria dan pengujian HP/tablet fisik.
- Jangan menganggap ketiadaan kutipan berarti keputusan tidak pernah dibuat.

## Sumber dan kepastian
Dokumen repository dan kutipan chat adalah sumber. Ringkasan lama membantu navigasi tetapi bukan bukti final jika ada sengketa. Kontrak desain bukan DDL yang sudah dijalankan/diuji. Lihat DATABASE_DECISION_REGISTER.md, DECISION_CHANGELOG.md, OPEN_ISSUES_AND_NEXT_STEPS.md.