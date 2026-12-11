# DOC-043 — Spesifikasi Pelaksanaan M1-06: Onboarding Progress

**Tanggal:** 11 Desember 2026  
**Status:** SPECIFICATION-READY / FLOW IMPLEMENTATION NOT VERIFIED  
**Ruang lingkup:** A7 `onboarding_progress`, repository/use case progres setup awal, integrasi UI, dan acceptance M1-06.  
**Otoritas:** DEC-121, DEC-116, DOC-042, DOC-027, Data Dictionary Final, Domain A Physical Database Specification, MVP Scope & Acceptance, dan keputusan workflow produksi yang sudah disetujui.

## 1. Tujuan dan batas

M1-06 menyediakan onboarding setup awal yang:
- menampilkan langkah konfigurasi usaha yang relevan;
- menyimpan progres secara lokal dan offline-first;
- dapat dilanjutkan setelah aplikasi ditutup atau perangkat restart;
- membedakan langkah selesai dikerjakan dari langkah yang sengaja dilewati;
- tidak membuat fitur domain lain seolah-olah sudah tersedia hanya karena langkah onboarding ditandai selesai.

M1-06 **tidak** mengimplementasikan modul layanan, produksi, keuangan, pegawai, nota, atau backup. Masing-masing langkah hanya membuka fitur yang sudah tersedia; jika fitur belum tersedia, UI harus menjelaskan statusnya dan tidak boleh membuat data dummy.

## 2. Baseline source dan gap aktual

Pada HEAD `1fe013adf89b21c565131cbe56b93902e0b04aa9`:
- Room sudah v6 dan `AppDatabase` mendaftarkan `OnboardingProgressEntity` serta `OnboardingProgressDao`.
- Migration v5→v6 sudah membuat tabel A7, UNIQUE `(business_id,step_code)`, dan trigger INSERT/UPDATE untuk validasi status/timestamp.
- DAO yang ditemukan baru menyediakan insert, get-by-business-and-step, dan count. Belum ada operasi transisi status yang terkontrol.
- `OnboardingRepositoryImpl` yang ada menangani setup business/OWNER; tidak memakai A7 untuk menyimpan progres onboarding.
- Belum ditemukan repository/use case progres A7 yang lengkap, katalog langkah yang terhubung ke A7, atau acceptance UI yang memverifikasi resume/skip.

Karena itu A7 siap pada level struktur awal, tetapi **M1-06 belum diimplementasikan secara fungsional dan belum PASS**.

## 3. Kontrak tabel A7

Tabel tetap mengikuti schema v6; M1-06 tidak menambah kolom atau menaikkan schema version.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| `id` | TEXT | PK UUID |
| `business_id` | TEXT | NOT NULL, FK `businesses(id)`, ON DELETE RESTRICT |
| `step_code` | TEXT | NOT NULL, kode katalog stabil |
| `status` | TEXT | NOT_STARTED / IN_PROGRESS / COMPLETED / SKIPPED |
| `completed_at` | INTEGER | Nullable; timestamp terminal COMPLETED atau SKIPPED |
| `updated_at` | INTEGER | NOT NULL, UTC Unix milliseconds |

Constraint:
1. UNIQUE `(business_id,step_code)`.
2. COMPLETED dan SKIPPED wajib memiliki `completed_at IS NOT NULL`.
3. NOT_STARTED dan IN_PROGRESS wajib memiliki `completed_at IS NULL`.
4. Untuk SKIPPED, `completed_at` berarti waktu langkah dilewati, **bukan** waktu pekerjaan selesai. Tidak ada kolom `skipped_at`.
5. Setiap perubahan status dan timestamp terjadi pada satu transaksi.
6. Trigger database yang sudah dipasang pada migration/fresh create tetap menjadi pertahanan terakhir; repository juga wajib memvalidasi transisi dan otorisasi.

## 4. Katalog langkah onboarding

Gunakan konstanta/katalog kode di domain, bukan string bebas dari UI. Kode yang sudah tercantum dalam Data Dictionary:

| `step_code` | Tujuan | Kebijakan skip |
|---|---|---|
| `BUSINESS_PROFILE` | Memastikan profil usaha dasar tersimpan | Wajib; tidak dapat di-skip |
| `SERVICE_SETUP` | Menyiapkan kategori/layanan/varian | Opsional; jika dilewati, pembuatan order tetap diblokir sampai layanan aktif tersedia |
| `PRODUCTION_SETUP` | Menyiapkan workflow produksi | Opsional; gunakan default workflow yang sudah disetujui DEC-092 bila tersedia; jangan mengarang workflow |
| `FINANCE_SETUP` | Menyiapkan akun/metode keuangan | Opsional; operasi yang membutuhkan akun/metode belum boleh dijalankan sampai prasyaratnya tersedia |
| `STAFF_SETUP` | Menyiapkan akun pegawai | Opsional; usaha tetap dapat dijalankan Owner sendiri |
| `RECEIPT_SETUP` | Menyesuaikan identitas/tampilan nota | Opsional; gunakan template default yang sudah tersedia |
| `BACKUP_SETUP` | Menyiapkan lokasi/opsi backup | Opsional; jangan menandai backup berhasil sebelum backup nyata selesai |

Requiredness dan deskripsi berada pada katalog aplikasi, bukan kolom A7. Penambahan kode baru harus melalui perubahan spesifikasi dan test. Unknown `step_code` tidak boleh ditampilkan sebagai langkah yang dapat dieksekusi.

## 5. Semantik status dan timestamp

| Status | Arti | `completed_at` |
|---|---|---|
| NOT_STARTED | Langkah belum dimulai | NULL |
| IN_PROGRESS | Langkah sedang dikerjakan | NULL |
| COMPLETED | Konfigurasi terkait berhasil disimpan dan diverifikasi | Wajib terisi dengan waktu penyelesaian |
| SKIPPED | Owner secara eksplisit melewati langkah opsional | Wajib terisi dengan waktu skip |

Aturan penting:
- SKIPPED bukan COMPLETED, bukan keberhasilan konfigurasi, dan tidak boleh dihitung sebagai langkah selesai.
- Membuka layar, melihat panduan, atau menekan tombol lanjut tidak boleh otomatis membuat status COMPLETED.
- COMPLETED hanya ditulis setelah use case domain terkait mengonfirmasi commit berhasil.
- SKIPPED hanya boleh dilakukan oleh OWNER untuk langkah yang katalog tandai opsional.
- Melanjutkan langkah SKIPPED mengubahnya menjadi IN_PROGRESS dan mengosongkan `completed_at`.
- Langkah COMPLETED tidak otomatis dibuka ulang hanya karena pengguna mengedit konfigurasi di kemudian hari; progres onboarding adalah catatan penyelesaian onboarding, bukan status konfigurasi terkini.
- `updated_at` diperbarui pada setiap perubahan status yang benar-benar terjadi; retry terhadap status yang sama adalah no-op dan tidak menghasilkan audit event duplikat.

## 6. Transisi yang diizinkan

| Status asal | Status tujuan | Syarat |
|---|---|---|
| NOT_STARTED | IN_PROGRESS | Owner memulai langkah |
| NOT_STARTED | COMPLETED | Use case konfigurasi selesai dan terverifikasi |
| NOT_STARTED | SKIPPED | Hanya langkah opsional; Owner mengonfirmasi |
| IN_PROGRESS | COMPLETED | Penyimpanan konfigurasi berhasil |
| IN_PROGRESS | SKIPPED | Hanya langkah opsional; Owner mengonfirmasi |
| SKIPPED | IN_PROGRESS | Owner memilih lanjutkan kembali; `completed_at=NULL` |
| COMPLETED | — | Tidak ada transisi otomatis pada M1-06 |

Transisi lain ditolak oleh repository/use case. Jangan menambahkan UPDATE bebas yang menerima kombinasi status/timestamp dari UI.

## 7. Seed dan repository/use case

1. Migration v5→v6 hanya membuat tabel kosong; tidak melakukan seed progres dan tidak menandai langkah selesai.
2. Saat onboarding pertama kali dibuka untuk business, repository melakukan seed seluruh kode katalog secara idempotent dalam satu transaksi sebagai NOT_STARTED dengan `completed_at=NULL`.
3. Seed memakai UUID baru per row dan UNIQUE business/step sebagai perlindungan terhadap duplikasi. Retry tidak boleh menghasilkan baris ganda.
4. Business ID diambil dari verified business/session context; jangan menerima tenant ID bebas dari UI.
5. Buat API domain terarah, minimal: `ensureStepsInitialized`, `getProgress`, `startStep`, `completeStep`, `skipStep`, dan `resumeSkippedStep`.
6. Repository memvalidasi role OWNER, business aktif, step code dikenal, status asal, skip eligibility, serta prasyarat domain.
7. Semua operasi database memakai `withTransaction`; gunakan update bersyarat terhadap status asal agar dua tap/aksi bersamaan tidak menghasilkan transisi ganda.
8. Error database dikembalikan sebagai hasil domain yang eksplisit; jangan mengubah status UI menjadi sukses sebelum transaksi commit.
9. Tidak ada operasi DELETE untuk menghapus histori progres. Reset onboarding bukan fitur M1-06.

## 8. Integrasi audit A6

M1-06 menggunakan A6 yang disiapkan M1-05:
- `ONBOARDING_STEP_COMPLETED` untuk transisi ke COMPLETED.
- `ONBOARDING_STEP_SKIPPED` untuk transisi ke SKIPPED.
- Actor harus Owner aktif pada business yang sama; business/actor berasal dari verified session.
- A7 update dan A6 insert harus satu transaksi. Jika audit insert gagal, perubahan progres rollback.
- Metadata hanya memuat step_code, status sebelum/sesudah, dan timestamp; jangan memasukkan PIN/token/secret.
- Resume SKIPPED ke IN_PROGRESS boleh dicatat sebagai `ONBOARDING_STEP_RESUMED` jika katalog audit sudah mendukungnya; bila belum, minimal perubahan tetap tercermin melalui updated_at dan test.

## 9. UI/UX dan perilaku offline

- Tampilkan daftar langkah dengan status yang jelas: Belum dimulai, Sedang dikerjakan, Selesai, Dilewati.
- Sediakan aksi Lanjutkan untuk IN_PROGRESS/SKIPPED; aksi Lewati hanya untuk langkah opsional.
- Konfirmasi sebelum skip; jelaskan konsekuensi fungsional jika prasyarat layanan/keuangan/produksi belum tersedia.
- Setelah force close/restart, status dibaca dari Room dan layar kembali ke langkah yang tepat.
- Semua operasi A7 lokal harus tetap bekerja tanpa internet.
- Gunakan loading, empty, error, dan retry state; retry harus idempotent.
- Jangan menampilkan persentase onboarding yang menghitung SKIPPED sebagai COMPLETED. Jika progress bar dipakai, tampilkan completed dan skipped secara terpisah.

## 10. Acceptance dan pengujian

### Database/repository
- Fresh v6 dan upgrade fixture v5→v6 dapat membaca A7.
- Seed menghasilkan tepat satu row per step per business dan aman untuk retry/concurrency.
- Business A tidak dapat membaca/mengubah progres Business B.
- Semua kombinasi status/timestamp valid diterima; kombinasi invalid ditolak pada INSERT dan UPDATE.
- Skip langkah wajib ditolak; skip langkah opsional menyimpan timestamp skip.
- Resume dari SKIPPED mengubah ke IN_PROGRESS dan mengosongkan completed_at.
- COMPLETED hanya setelah penyimpanan domain sukses.
- Audit failure me-rollback update A7; retry tidak membuat audit ganda.
- Unknown step code dan transisi ilegal ditolak.
- `updated_at` konsisten dan menggunakan UTC Unix milliseconds.

### UI/acceptance
- Owner membuka onboarding, melihat daftar langkah, menutup aplikasi, lalu melanjutkan setelah restart.
- Owner memulai dan menyelesaikan satu langkah; status COMPLETED hanya muncul setelah data benar-benar tersimpan.
- Owner melewati langkah opsional; status SKIPPED dan timestamp tersimpan.
- Tombol Lewati tidak tersedia/ditolak untuk BUSINESS_PROFILE.
- Owner melanjutkan langkah SKIPPED; status menjadi IN_PROGRESS dan timestamp kosong.
- Langkah SKIPPED tidak dihitung selesai dan tidak membuka fitur yang prasyaratnya belum terpenuhi.
- Uji airplane mode, force close saat simpan, double tap, retry, dan database error.
- Pastikan tidak ada data dummy atau status sukses palsu.

### Uji perangkat Android fisik
Wajib dicatat dengan versi APK, commit SHA, langkah, hasil, dan defect. Uji minimal: seed awal, complete, skip, resume, restart, offline, double tap, dan rollback ketika audit gagal.

## 11. Exit gate M1-06

M1-06 hanya PASS bila:
1. Repository/use case A7 lengkap dan tidak ada akses tenant bebas.
2. Transisi/timestamp dan audit atomik diuji.
3. Test unit + Room DAO/instrumentation + migration test lulus.
4. Schema v6 yang dihasilkan Room/KSP terlacak dan konsisten dengan Entity/migration.
5. CI pada commit final SUCCESS.
6. Uji fisik seluruh acceptance utama lulus.
7. Tidak ada defect P0/P1 terbuka.

Saat DOC-043 dibuat, source A7 baru memiliki Entity/DAO dasar dan migration/trigger; repository/use case, integrasi UI, dan bukti test/CI/perangkat untuk progres onboarding belum lengkap. Status M1-06 tetap **NOT IMPLEMENTED / NOT PASS** sampai exit gate di atas dibuktikan.

## 12. Larangan implementasi

- Jangan mengubah schema version atau membuat migration baru untuk M1-06; A7 sudah dibuat pada v5→v6.
- Jangan menambah `skipped_at`; gunakan `completed_at` sebagai timestamp terminal sesuai DEC-121.
- Jangan menganggap SKIPPED sama dengan COMPLETED.
- Jangan mengubah tabel C3/C4 untuk mengakomodasi A7; aturan produksi adalah domain terpisah.
- Jangan membangun modul konfigurasi domain yang belum menjadi bagian milestone.
- Jangan mengubah atau menghapus data onboarding saat update aplikasi.
