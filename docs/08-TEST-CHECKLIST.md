# 08 — Test Checklist & Acceptance Gates

**Status awal:** Seluruh item yang belum memiliki bukti runtime ditandai **NOT RUN**. Dokumen ini adalah daftar uji, bukan laporan kelulusan.

## 1. Aturan Pengujian
- Uji unit untuk aturan domain dan validasi.
- Uji repository/DAO dan integrasi untuk persistence.
- Uji migrasi dari database versi sebelumnya dengan data nyata/sampel representatif.
- Uji transaksi, idempotensi, constraint, concurrency, dan tenant isolation.
- Uji end-to-end pada perangkat fisik.
- Simpan bukti: commit SHA, versi APK, perangkat/OS, langkah, hasil aktual, log/screenshot, dan status.
- Jangan menandai PASS hanya karena kode berhasil dikompilasi atau dokumentasi tersedia.

## 2. Fondasi dan Identitas
- [ ] NOT RUN — Application ID tetap `com.sumberbarokah.zamira`.
- [ ] NOT RUN — Namespace tetap `com.nizamkhadijah.laundrymanagement`.
- [ ] NOT RUN — Fresh install berhasil.
- [ ] NOT RUN — Database lokal dibuat dan dapat dibuka.
- [ ] NOT RUN — Restart/force close tidak merusak data.
- [ ] NOT RUN — Role dan permission default-deny bekerja.

## 3. Pelanggan, CRM, dan Katalog
- [ ] NOT RUN — Buat, ubah, cari pelanggan.
- [ ] NOT RUN — Nomor telepon kosong diperbolehkan.
- [ ] NOT RUN — Pelanggan dapat disimpan tanpa nomor anggota; tidak ada auto-number, allocator, counter, prefix, fallback, atau auto-fill.
- [ ] NOT RUN — Hanya Owner aktif dapat menetapkan/mengganti/mengosongkan nomor anggota; staf hanya dapat melihat.
- [ ] NOT RUN — Nomor anggota unik per business; duplikasi ditolak secara atomik dan tenant-scoped.
- [ ] NOT RUN — Perubahan nomor anggota mencatat actor, waktu, nilai lama/baru, dan alasan.
- [ ] NOT RUN — Impor CSV/XLSX dengan baris valid dan invalid.
- [ ] NOT RUN — Override harga memerlukan alasan dan audit.

## 4. Order
- [ ] NOT RUN — Buat order offline.
- [ ] NOT RUN — Berat desimal lokal dikonversi dengan benar ke unit presisi.
- [ ] NOT RUN — Harga, diskon/penyesuaian sesuai aturan, dan total akurat.
- [ ] NOT RUN — Retry/double tap tidak membuat order ganda.
- [ ] NOT RUN — Histori order tetap konsisten setelah restart.
- [ ] NOT RUN — Order receipt tidak dianggap sebagai bukti pembayaran.

## 5. Produksi, QC, dan Serah-Terima
- [ ] NOT RUN — Hanya preset Medium tersedia pada M4; Simple dan Detailed tidak di-seed, ditampilkan, atau dapat dipilih.
- [ ] NOT RUN — Owner hanya dapat mengaktifkan/menonaktifkan stage pre-handover yang tersedia pada Medium untuk order baru; tidak ada stage bebas atau reorder.
- [ ] NOT RUN — Tahapan dapat dipilih sesuai konfigurasi.
- [ ] NOT RUN — QC opsional dengan hasil Lulus/Tidak Lulus.
- [ ] NOT RUN — Catatan insiden dan handover tersimpan.
- [ ] NOT RUN — Permission Production membatasi tindakan yang tidak diizinkan.
- [ ] NOT RUN — Payment gate mengikuti status pembayaran dari Domain D.

## 6. M5-A — Payment Basics dan Receipt (27 test cases)
- [ ] NOT RUN — Pembayaran tunai dan pencatatan tender/kembalian.
- [ ] NOT RUN — Transfer/QRIS menunggu konfirmasi manual.
- [ ] NOT RUN — Satu settlement dapat berisi beberapa komponen metode untuk satu order.
- [ ] NOT RUN — DP, parsial, cicilan, dan pelunasan.
- [ ] NOT RUN — Status UNPAID/PARTIAL/PAID akurat.
- [ ] NOT RUN — PENDING/REJECTED tidak membuat posting ledger, allocation, atau payment receipt.
- [ ] NOT RUN — Pembayaran CONFIRMED membuat posting dan alokasi atomik.
- [ ] NOT RUN — Kegagalan di tengah transaksi rollback dengan benar.
- [ ] NOT RUN — Retry, double tap, dan replay idempotency aman.
- [ ] NOT RUN — Force close/restart saat transaksi tidak membuat duplikasi.
- [ ] NOT RUN — Alur berjalan tanpa internet.
- [ ] NOT RUN — Order receipt dan payment receipt berbeda.
- [ ] NOT RUN — Template baru tidak mengubah snapshot historis.
- [ ] NOT RUN — PDF, WhatsApp intent, dan Bluetooth print tidak menggandakan transaksi.
- [ ] NOT RUN — Seed CASH_MAIN dan metode CASH dibuat tepat satu kali per business.
- [ ] NOT RUN — Seed template ORDER_RECEIPT dan PAYMENT_RECEIPT benar.
- [ ] NOT RUN — Migration v11→v12→v13→v14 mempertahankan data lama.
- [ ] NOT RUN — Constraint G3/G4/G5/G6/G14 dan sumber receipt bekerja sesuai spesifikasi.
- [ ] NOT RUN — Uji lengkap M5-A mengikuti 27 kasus pada `TEST_STRATEGY_ACCEPTANCE_MATRIX.md`.

## 7. M5-B — Cross-Order/Customer Settlement (10 test cases)
- [ ] NOT RUN — Pembayaran lintas order.
- [ ] NOT RUN — Pembayaran lintas pelanggan.
- [ ] NOT RUN — Pihak ketiga sebagai pembayar terpisah dari debitur.
- [ ] NOT RUN — Approval/rejection alokasi lintas pelanggan.
- [ ] NOT RUN — PENDING reserve tidak dihitung sebagai pembayaran confirmed.
- [ ] NOT RUN — Owner self-approval menyimpan kedua identitas aktor.
- [ ] NOT RUN — Idempotency, atomicity, concurrency, dan tenant isolation.
- [ ] NOT RUN — Seluruh 10 kasus M5-B pada acceptance matrix.

## 8. M5-C — Receivables, Deposits, Credit, Refunds (12 test cases)
- [ ] NOT RUN — Piutang, limit, jatuh tempo, pembayaran parsial.
- [ ] NOT RUN — Write-off dengan approval.
- [ ] NOT RUN — Deposit dan customer credit terpisah.
- [ ] NOT RUN — Top-up, pemakaian, dan transfer saldo sesuai aturan.
- [ ] NOT RUN — Refund penuh/parsial.
- [ ] NOT RUN — Refund baru mengurangi paid efektif setelah PAID.
- [ ] NOT RUN — Reversal tidak menghapus histori.
- [ ] NOT RUN — Idempotency dan offline.
- [ ] NOT RUN — Seluruh 12 kasus M5-C pada acceptance matrix.

## 9. M5-D — Financial Accounts and Cash Management (12 test cases)
- [ ] NOT RUN — Multi-account dan opening balance.
- [ ] NOT RUN — Pengeluaran dan metode pembayaran.
- [ ] NOT RUN — Transfer antar akun.
- [ ] NOT RUN — Cash deposit/withdrawal.
- [ ] NOT RUN — Penyesuaian saldo dengan alasan dan audit.
- [ ] NOT RUN — Modal/pinjaman Owner.
- [ ] NOT RUN — Petty cash.
- [ ] NOT RUN — Rekonstruksi saldo, concurrency, dan tenant isolation.
- [ ] NOT RUN — Seluruh 12 kasus M5-D pada acceptance matrix.

## 10. Backup, Ekspor, dan Laporan
- [ ] NOT RUN — FULL backup mencakup DB, metadata, manifest, dan seluruh attachment ACTIVE.
- [ ] NOT RUN — Attachment ACTIVE MISSING/tidak dapat dibaca menyebabkan FULL backup gagal; backup valid sebelumnya tetap utuh.
- [ ] NOT RUN — Password buatan pengguna dapat membuka arsip pada perangkat Android lain tanpa Keystore perangkat asal.
- [ ] NOT RUN — AES-256-GCM/PBKDF2-HMAC-SHA256; salt/nonce per arsip; parameter KDF lolos benchmark pada perangkat minimum.
- [ ] NOT RUN — Password salah, arsip dimodifikasi/terpotong, manifest/checksum salah, dan schema lebih baru ditolak aman.
- [ ] NOT RUN — Restore staging berhasil; UUID, relasi, ledger, histori, dan attachment cocok.
- [ ] NOT RUN — Restore gagal/force close/cancel tidak mengubah database aktif.
- [ ] NOT RUN — Backup otomatis maksimal 7 harian; backup manual SAF tidak ikut retensi otomatis.
- [ ] NOT RUN — Storage penuh tidak menghapus backup valid terakhir; backup lama baru dihapus setelah pengganti terverifikasi.
- [ ] NOT RUN — Uninstall menghilangkan private backup sesuai platform; SAF backup tetap dapat dipulihkan.
- [ ] NOT RUN — CSV/XLSX/PDF sesuai format; cancel/storage full ditangani aman.
- [ ] NOT RUN — Laporan operasional, keuangan, dan pelanggan cocok dengan ledger dan membedakan nilai order/kas masuk/deposit/piutang/refund.

## 11. Uji Fisik Wajib
Perangkat target: Lenovo Idea Tab TB336FU, RAM 4 GB, Android.
- [ ] NOT RUN — Fresh install dan upgrade install.
- [ ] NOT RUN — Buat order dan pembayaran saat mode pesawat.
- [ ] NOT RUN — Force stop/restart setelah simpan transaksi.
- [ ] NOT RUN — Navigasi dan daftar histori dengan data representatif.
- [ ] NOT RUN — Keyboard virtual, input angka/desimal, rotasi layar.
- [ ] NOT RUN — PDF/share WhatsApp.
- [ ] NOT RUN — Pairing dan cetak printer Bluetooth yang benar-benar digunakan.
- [ ] NOT RUN — Backup/restore same-device dan cross-device dengan file nyata, termasuk lampiran ACTIVE.
- [ ] NOT RUN — Pantau lag, crash, dan penggunaan memori.

## 12. Gate Kelulusan
Milestone hanya dapat dinyatakan PASS jika:
1. Semua kasus REQUIRED pada milestone tersebut lulus.
2. Tidak ada blocker data loss, duplicate transaction, tenant leak, atau privilege escalation.
3. Migrasi berhasil dari versi database sebelumnya yang didukung.
4. Uji fisik utama selesai dan bukti disimpan.
5. Dokumentasi dan hasil aktual konsisten.

## 13. Status Baseline Saat Dokumen Dibuat
- Spesifikasi M5-A/B/C/D telah disusun dan direkonsiliasi pada dokumen pendukung.
- Seluruh acceptance test di atas tetap **NOT RUN** sampai bukti runtime dicatat.
- Keberhasilan CI/build saja tidak membuktikan migrasi Room, constraint SQLite, transaksi atomik, backup/restore, atau alur perangkat keras.

## 14. Gate integrasi transaksi X-20 dan X-21

Status seluruh skenario berikut: **REQUIRED — NOT RUN** sampai Entity/DAO/repository dan migration terkait tersedia. Desktop SQLite DDL validation tidak menggantikan pengujian transaksi Room.

### X-20 — G3 DEPOSIT_TRANSFER + D17 header atomik
- [ ] NOT RUN — Alokasi nomor G3 dan insert header D17 berhasil dalam satu transaksi; nomor header sama dengan nomor hasil allocator.
- [ ] NOT RUN — Inject failure setelah counter G3 dinaikkan tetapi sebelum insert header; transaksi rollback, counter dan header tidak berubah.
- [ ] NOT RUN — Inject failure setelah header insert tetapi sebelum commit; header dan counter sama-sama rollback.
- [ ] NOT RUN — Idempotent replay dengan key/hash sama mengembalikan transfer lama dan tidak mengalokasikan nomor baru.
- [ ] NOT RUN — Key sama/hash berbeda menghasilkan konflik idempotensi tanpa perubahan counter/header.
- [ ] NOT RUN — Concurrent request dengan idempotency key sama menghasilkan tepat satu header dan satu nomor.
- [ ] NOT RUN — Reopen database setelah commit memastikan transfer dan sequence tetap konsisten.

### X-21 — G1/G2/A6 current-history atomicity
- [ ] NOT RUN — Perubahan G1 current value, insert G2 version berikutnya, dan audit A6 berhasil atomik.
- [ ] NOT RUN — Inject failure pada insert G2; perubahan G1 dan A6 rollback.
- [ ] NOT RUN — Inject failure pada audit A6; perubahan G1 dan G2 rollback.
- [ ] NOT RUN — G2 version_number selalu consecutive dan effective_from strictly increasing.
- [ ] NOT RUN — Current G1 value/actor/timestamp sama dengan latest G2 snapshot/actor/effective_from setelah commit.
- [ ] NOT RUN — Nilai canonical yang sama menjadi no-op dan tidak membuat versi/audit duplikat.
- [ ] NOT RUN — Retry/idempotent replay tidak membuat versi kedua.
- [ ] NOT RUN — Direct write yang melewati repository/use case ditolak atau tidak tersedia pada boundary aplikasi.
- [ ] NOT RUN — Force close sebelum commit meninggalkan state lama; force close setelah commit mempertahankan seluruh pasangan G1/G2/A6.

**Gate:** X-20/X-21 tetap BLOCKED sampai migration Room v11→v12→v13, DAO transaction, unit/integration tests, CI evidence, dan upgrade/reopen pada perangkat target selesai.
