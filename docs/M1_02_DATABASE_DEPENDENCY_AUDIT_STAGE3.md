# DOC-021 — Audit Dependensi Database M1-02 (Tahap 3)

**Tanggal audit:** 10 Desember 2026  
**Status deliverable:** COMPLETE untuk inventarisasi dan audit awal source/dependensi.  
**Status readiness M1-02:** NOT PASS — temuan perlu ditutup pada Tahap 4–5.  
**Snapshot source:** branch `main`, commit `f0ebefcf922d8a45857508e38bf2acd6970bd7ef`.  
**Scope:** M1-02 berdasarkan DOC-020, DEC-090, Roadmap, Data Dictionary, Physical Specification, source Room, repository, UI, dan test yang tersedia.

## 1. Ringkasan putusan

M1-02 **sudah memiliki fondasi implementasi**, bukan pekerjaan dari nol. Source saat audit memuat `UserEntity`, `UserDao`, `UserRepository`, `UserRepositoryImpl`, layar pengelolaan pegawai, layar forced PIN change, migration Room sampai versi 5, dan test terkait.

Namun implementasi saat ini **belum memenuhi seluruh scope yang disahkan**:
- Pembuatan, daftar, penonaktifan pegawai, dan forced PIN change sudah memiliki jalur implementasi.
- Pengubahan data pegawai dan reset PIN oleh OWNER belum ditemukan pada interface repository, ViewModel, maupun layar pengelolaan pegawai.
- Dependency aktual M1-02 menggunakan `user_sessions` dan `registered_devices`, padahal Roadmap menempatkan tabel tersebut pada M1-04.
- Room schema export versi 5 tidak ditemukan sebagai file yang dilacak pada tree `main`; file yang ada hanya versi 1–4. Catatan CI terdahulu menyebut validasi export v5, tetapi snapshot schema v5 perlu dipulihkan/ditambahkan agar dapat direview dan direproduksi dari repository.
- Detail constraint SQL dan bukti migration/runtime masih belum cukup untuk TECH-VERIFY.

Tidak ada source aplikasi, Entity, DAO, DDL, migration, atau keputusan produk yang diubah dalam audit ini.

## 2. Peta tabel dan dependensi aktual

| Tabel | Peran pada M1-02 | Bukti source | Status |
|---|---|---|---|
| `businesses` | Root tenant; induk `users` | `BusinessEntity`, `BusinessDao`, onboarding | DEPENDENCY |
| `users` | Akun OWNER/EMPLOYEE, PIN, role, status, forced PIN flag | `UserEntity`, `UserDao`, `UserRepositoryImpl` | CORE |
| `user_sessions` | Validasi sesi OWNER untuk mutasi pegawai; sesi EMPLOYEE diakhiri saat dinonaktifkan | `UserSessionEntity`, `UserSessionDao`, `UserRepositoryImpl` | DEPENDENCY AKTUAL |
| `registered_devices` | Parent FK untuk sesi; sesi aktif terkait perangkat | `RegisteredDeviceEntity`, `UserSessionEntity`, migration | DEPENDENCY TIDAK LANGSUNG |
| `user_permissions` | Izin granular per pengguna | Entity/DAO/repository tersedia, tetapi kewenangan granular adalah M1-03 | DI LUAR SLICE M1-02 |

Catatan:
- `user_sessions` mempunyai composite FK `(business_id, user_id)` ke `users(business_id, id)` dan `(business_id, device_id)` ke `registered_devices(business_id, id)`.
- `registered_devices` mempunyai FK ke root tenant `businesses`.
- Karena repository M1-02 mengandalkan lease sesi OWNER dan mengakhiri sesi pegawai saat deactivation, sesi/perangkat bukan sekadar tabel masa depan yang tidak terkait. Ada dependency sequencing yang harus diselaraskan pada Tahap 4.
- `user_permissions` tidak perlu diperluas untuk M1-02; granular permission tetap M1-03 sesuai DEC-090.
- `audit_logs` tercantum sebagai M1-05 pada Roadmap dan belum ditemukan Entity/DAO/repository pada source yang diperiksa. Perlu diputuskan pada Tahap 4 apakah operasi akun M1-02 memerlukan pencatatan audit sekarang atau menggunakan kontrak sementara yang tidak menghilangkan histori.

## 3. Struktur fisik yang ditemukan

### 3.1 `businesses`

- PK: `id TEXT`.
- Root tenant lokal.
- Tidak ada composite parent key tambahan yang diperlukan untuk FK langsung `users.business_id → businesses.id`.
- Entity tidak menampilkan constraint unik untuk membatasi satu business lokal; Roadmap/arsitektur menyebut satu usaha utama pada MVP. Konsistensi invariant satu usaha harus diverifikasi pada jalur onboarding dan transaksi, bukan diasumsikan dari tabel.

### 3.2 `users`

Kolom pada `UserEntity` dan kontrak Data Dictionary:
- `id TEXT` — PK UUID.
- `business_id TEXT NOT NULL`.
- `display_name TEXT NOT NULL`.
- `phone TEXT NULL`.
- `pin_hash TEXT NOT NULL`.
- `pin_salt TEXT NOT NULL`.
- `role TEXT NOT NULL` — OWNER/EMPLOYEE.
- `status TEXT NOT NULL` — ACTIVE/INACTIVE.
- `created_at INTEGER NOT NULL`.
- `last_login_at INTEGER NULL`.
- `must_change_pin INTEGER NOT NULL DEFAULT 0`.

Constraint/index yang ditemukan:
- PK tunggal `id`.
- FK `business_id → businesses(id)`, ON DELETE RESTRICT.
- UNIQUE `(business_id, id)` untuk menjadi parent key composite FK tabel anak.
- Tidak ditemukan CHECK SQL pada deklarasi Entity/migration untuk membatasi `role`, `status`, atau `must_change_pin` ke himpunan nilai sah. Validasi domain/repository bukan pengganti constraint database untuk semua jalur penulisan.

### 3.3 Migration dan schema export

- Room `AppDatabase.version = 5`, `exportSchema = true`.
- Migration 1→2 membuat `users` dan unique index `(business_id, id)`.
- Migration 4→5 menambahkan `must_change_pin INTEGER NOT NULL DEFAULT 0`; ini migration additive dan mempertahankan baris lama.
- Schema snapshot yang terlacak di `app/schemas/.../AppDatabase/` pada `main` saat audit hanya `1.json` sampai `4.json`. `5.json` tidak ada pada tree repository yang diperiksa.
- Catatan Test Strategy/CI terdahulu menyebut export v5 divalidasi dan diunggah sebagai artifact. Itu bukti proses CI historis, tetapi tidak membuat file snapshot v5 tersedia pada tree `main` saat audit ini. Perlu rekonsiliasi: ambil artifact yang sesuai atau generate ulang dari source dan commit snapshot yang benar.
- Jangan menaikkan versi Room atau mengubah migration hanya untuk menutup gap dokumentasi tanpa membandingkan schema hasil generator dan test migration.

## 4. Logika dan akses yang ditemukan

| Perilaku | Temuan source | Status audit |
|---|---|---|
| OWNER awal | `UserDao.createInitialOwnerIfAbsent` membuat OWNER jika business ada dan belum ada OWNER aktif | ADA |
| Verifikasi PIN | `UserRepositoryImpl.verifyUserPin` memverifikasi hash/salt dan status aktif | ADA |
| Buat pegawai | Repository memeriksa sesi OWNER, membuat PIN sementara acak, menyimpan hash+salt, `must_change_pin=1`, dalam transaksi | ADA |
| Daftar pegawai | Query dibatasi `business_id`; repository memvalidasi OWNER aktif | ADA |
| Nonaktifkan pegawai | Validasi tenant dan role EMPLOYEE; status diperbarui dan sesi pegawai diakhiri dalam transaksi | ADA |
| Forced PIN change | Ada validasi format/konfirmasi, validasi sesi, transaksi perubahan hash/salt dan clear flag | ADA |
| Edit data pegawai | Tidak ditemukan method update nama/telepon di `UserRepository`; UI yang diperiksa hanya form create dan aksi status | GAP |
| Reset PIN oleh OWNER | Tidak ditemukan method/use case/UI untuk reset PIN pegawai oleh OWNER; flow yang ada adalah pegawai mengganti PIN sementara miliknya sendiri | GAP |

PIN disimpan sebagai hash KDF beserta salt, bukan plaintext. UI menampilkan temporary PIN setelah pembuatan; ViewModel menutupi PIN pada `toString()` dan menghapus reveal state saat ditutup/reset sesi. Detail parameter keamanan, lockout/rate limit, recovery, dan perlindungan screenshot/backup tetap mengikuti dokumen security serta keputusan yang masih OPEN.

## 5. Temuan yang harus ditutup

| ID | Temuan | Dampak | Tindak lanjut |
|---|---|---|---|
| M1A-01 | Edit data pegawai dan reset PIN oleh OWNER tercantum dalam scope/acceptance, tetapi tidak ditemukan pada source UI/repository | Acceptance M1-02 belum terpenuhi | Tahap 4 menetapkan perilaku dan batas field; Tahap 5 menurunkan ke kontrak fisik/use case; baru kemudian implementasi |
| M1A-02 | M1-02 memakai sesi dan perangkat yang roadmap letakkan di M1-04 | Urutan milestone tidak konsisten dengan dependency runtime | Tentukan subset fondasi sesi/perangkat yang menjadi prerequisite M1-02 tanpa memperluas scope ke login umum |
| M1A-03 | `app/schemas/.../5.json` tidak ada di tree `main`, walau AppDatabase versi 5 dan migration 4→5 ada | Reproducibility/review schema Room belum lengkap dari source tree | Rekonsiliasi artifact CI, schema generator, dan file yang harus dilacak |
| M1A-04 | Tidak ditemukan CHECK SQL untuk enum role/status dan flag must_change_pin | Nilai invalid dapat masuk melalui jalur penulisan yang melewati validasi repository | Putuskan constraint database yang sesuai dan strategi Room/SQLite yang kompatibel |
| M1A-05 | `audit_logs` belum diimplementasikan; Roadmap menempatkannya pada M1-05 | Perubahan akun mungkin belum memiliki histori audit persisten | Tetapkan apakah event akun wajib ditahan/ditulis sekarang atau pada M1-05; jangan mengklaim audit log sudah ada |
| M1A-06 | Detail fisik per tabel belum lengkap: CHECK, trigger, indeks yang dibutuhkan query aktual, dan hasil runtime constraint belum seluruhnya dibuktikan | Belum layak TECH-VERIFIED | Lengkapi crosswalk fisik dan negative/migration tests pada Tahap 5 |

## 6. Status bukti pengujian

Test source yang ditemukan:
- `AppDatabaseMigrationTest.kt`.
- `EmployeeRegistrationAndPinChangeTest.kt`.
- `UserRepositoryAndPinSecurityTest.kt`.
- Test ViewModel/UI terkait pegawai dan forced PIN change.

Test source menunjukkan skenario pembuatan pegawai, temporary PIN, hash/salt, deactivation, session invalidation, forced PIN change, dan rollback. Namun audit ini hanya memeriksa file source; **tidak menjalankan Gradle test, CI, APK build, atau uji HP fisik**. Keberadaan test bukan bukti test lulus.

Acceptance TC-M1-EMP-002 (edit) dan TC-M1-EMP-004 (reset PIN oleh OWNER) belum memiliki implementasi yang ditemukan pada source yang diperiksa.

## 7. Daftar tabel slice untuk Tahap 4–5

**Core/required:** `businesses`, `users`, `user_sessions`, `registered_devices`.

**Related but excluded from M1-02 feature scope:** `user_permissions` (M1-03).

**Open dependency:** `audit_logs` (M1-05) — kebutuhan pencatatan tindakan akun perlu diputuskan.

Daftar ini adalah dependency map, bukan otorisasi membuat ulang seluruh tabel. Tabel yang sudah ada harus diverifikasi dan dipertahankan; jangan membuat tabel duplikat.

## 8. Putusan Tahap 3

**Tahap 3 COMPLETE sebagai audit awal source, tabel, migration, dan dependency map. M1-02 readiness tetap NOT PASS / BLOCKED untuk Tahap 4–5.**

Tidak ada TECH-VERIFIED claim untuk tabel `users` atau seluruh slice. Sebelum implementasi fitur lanjutan:
1. Tutup M1A-01 sampai M1A-05 melalui Tahap 4.
2. Selesaikan spesifikasi fisik, termasuk constraint, indeks, FK, migration/schema export, dan test negatif pada Tahap 5.
3. Pertahankan code yang sudah ada; jangan mengganti struktur atau menulis migration baru tanpa bukti gap dan keputusan yang disetujui.

Global schema freeze tetap **NOT PASSED / BLOCKED**. Audit ini tidak membuka implementasi database lintas domain.
