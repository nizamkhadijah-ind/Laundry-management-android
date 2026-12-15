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
- Backup terenkripsi.
- Kunci/password backup tidak boleh ditanam dalam source code.
- Restore harus memverifikasi integritas dan versi sebelum aktivasi.
- Terapkan proses aman: buat salinan pemulihan, validasi backup, restore ke staging/temp, verifikasi, lalu swap secara atomik bila platform memungkinkan.
- Jika proses gagal, database sebelumnya harus tetap dapat digunakan.
- Uji backup kosong, backup besar, file rusak, password salah, versi tidak kompatibel, penyimpanan penuh, dan force close.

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
