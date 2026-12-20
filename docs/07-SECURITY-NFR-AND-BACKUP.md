# 07 — Security, Privacy, Non-Functional Requirements & Backup

**Status:** Persyaratan minimum yang wajib dipenuhi; bukan sertifikasi bahwa implementasi telah aman.

## 1. Keamanan Akses
- Owner, Cashier, Production dengan permission per pengguna.
- Default-deny untuk tindakan sensitif.
- Pemeriksaan izin dilakukan di domain/use case, bukan hanya menyembunyikan tombol.
- PIN disimpan dengan mekanisme hashing yang sesuai; jangan simpan PIN plaintext.
- Reset PIN staf hanya oleh Owner.
- Pemulihan Owner melalui WhatsApp terdaftar tidak boleh menjadi satu-satunya faktor autentikasi.
- Catat requester dan approver secara terpisah pada tindakan yang membutuhkan approval; self-approval Owner diperbolehkan untuk operasi solo sesuai aturan bisnis, tetapi jejak aktor tetap tersimpan.

## 2. Isolasi dan Validasi Data
- Semua akses data wajib dibatasi pada business/tenant aktif.
- Validasi input dilakukan di UI, domain, dan constraint database sesuai risiko.
- Gunakan parameterized queries; jangan membangun SQL dari input pengguna.
- Jangan menyimpan secret/API key dalam source code atau repository.
- Jangan mencatat PIN, token, credential, atau data pribadi sensitif ke log.
- Data ekspor dan backup harus diperlakukan sebagai data sensitif.

## 3. Audit dan Integritas Keuangan
- Ledger dan audit append-only.
- Koreksi melalui reversal/adjustment dengan reason dan aktor.
- Idempotency key dan payload hash untuk transaksi kritis.
- Atomic transaction untuk operasi multi-tabel.
- Tidak ada edit saldo langsung.
- Refund hanya efektif setelah benar-benar dibayar.
- Noncash tidak boleh dianggap diterima sebelum verifikasi manual.
- Audit harus mencatat siapa, kapan, tindakan, target, alasan, dan hasil sesuai kebutuhan domain.

## 4. Backup dan Pemulihan
- Database Room aktif tetap berada di direktori privat aplikasi dan mengandalkan enkripsi penyimpanan Android; M6 tidak menambahkan SQLCipher. Ini bukan perlindungan terhadap perangkat yang telah di-root/dikompromikan.
- Setiap arsip backup wajib dienkripsi terpisah menggunakan password yang dibuat pengguna dan dapat dipulihkan lintas perangkat tanpa Android Keystore perangkat asal.
- Primitif yang disetujui: AES-256-GCM dengan tag 128-bit; derivasi kunci PBKDF2-HMAC-SHA256 menggunakan salt acak unik per arsip. Nonce GCM harus unik/acak per arsip. Jumlah iterasi KDF wajib dikalibrasi melalui benchmark pada perangkat Android minimum; jangan menetapkan angka tanpa pengukuran. Parameter kriptografi dan versi format disimpan di metadata arsip.
- Password tidak disimpan oleh aplikasi dan tidak boleh masuk log, crash report, atau analytics. UI wajib memperingatkan bahwa password yang hilang tidak dapat dipulihkan.
- Arsip wajib versioned dan memiliki manifest; checksum/integritas entry diverifikasi sebelum restore. FULL backup wajib memuat seluruh attachment ACTIVE; bila ada attachment ACTIVE berstatus MISSING atau gagal dibaca/diverifikasi, backup FULL harus gagal.
- Restore hanya menerima schema sama atau lebih lama jika seluruh migration tersedia. Schema lebih baru atau migration yang tidak tersedia ditolak.
- Terapkan proses aman: pertahankan salinan pemulihan, validasi arsip, restore ke staging/temp, verifikasi DB dan seluruh attachment, lalu swap aman/atomik bila platform memungkinkan.
- Jika proses gagal, database aktif sebelumnya harus tetap dapat digunakan. ID dan histori harus dipertahankan.
- Uji backup kosong/besar, file rusak/terpotong/diubah, password salah, versi tidak kompatibel, lampiran hilang/MISSING, penyimpanan penuh, force close, proses dibatalkan, dan pemulihan pada perangkat pengganti.
- Backup otomatis menyimpan maksimal 7 arsip harian di penyimpanan privat aplikasi. Backup manual SAF tidak ikut retensi otomatis. Hapus backup lama hanya setelah backup pengganti berhasil dibuat dan diverifikasi. Jika storage penuh, jangan menghapus backup valid terakhir. Peringatkan bahwa uninstall dapat menghapus backup privat; ekspor manual diperlukan untuk penyimpanan jangka panjang.

## 5. Non-Functional Requirements
### Reliability
- Transaksi yang dinyatakan berhasil harus durable setelah restart.
- Retry/double tap tidak boleh membuat duplikasi.
- Offline tidak boleh menghilangkan transaksi lokal.

### Performance
- Target perangkat utama Android tablet RAM 4 GB.
- Hindari operasi berat di main thread.
- Gunakan pagination dan indeks yang sesuai.
- Hindari pemuatan semua histori sekaligus.
- Monitor penggunaan memori saat daftar besar, ekspor, backup, dan restore.

### Maintainability
- Pemisahan domain dan repository jelas.
- Migration harus eksplisit dan tidak destructive.
- Perubahan schema wajib memperbarui entity, DAO, migration, inventory, dictionary, ERD, dan test matrix terkait.
- Jangan mengubah applicationId `com.sumberbarokah.zamira` atau namespace `com.nizamkhadijah.laundrymanagement`.

### Compatibility
- Uji pada Android dan perangkat sasaran nyata.
- Periksa permission storage/Bluetooth sesuai versi Android.
- Jangan menganggap fitur perangkat eksternal selalu tersedia.

### Localization
- Bahasa Indonesia.
- IDR sebagai mata uang.
- Format desimal dan tanggal lokal; nilai internal tetap presisi.

## 6. Privacy
- Kumpulkan data pelanggan yang diperlukan untuk operasional.
- Nomor telepon tidak wajib.
- Batasi akses data pelanggan sesuai role.
- Ekspor/backup hanya oleh role yang diizinkan.
- Hindari membocorkan data pribadi pada notifikasi, log, atau layar yang tidak semestinya.

## 7. Kriteria Keamanan
- Uji akses lintas tenant.
- Uji role escalation dan direct invocation use case tanpa izin.
- Uji restore dari backup yang dimodifikasi.
- Uji retry transaksi dan concurrent writes.
- Uji log untuk memastikan tidak ada credential/PII berlebihan.
- Semua hasil harus memiliki bukti; checklist yang ditandai selesai tanpa bukti tidak dianggap verifikasi.
