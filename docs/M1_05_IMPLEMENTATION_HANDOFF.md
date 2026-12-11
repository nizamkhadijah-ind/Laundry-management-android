# M1-05 — Handoff Implementasi dan Bukti Gate

Tanggal: 11 Desember 2026  
Repository: `nizamkhadijah-ind/Laundry-management-android`  
Branch dokumentasi: `docs/m1-06-and-m105-gate-reconciliation`  
PR: [#13](https://github.com/nizamkhadijah-ind/Laundry-management-android/pull/13)

## Status yang benar

**M1-05 = NOT PASS / BLOCKED.** Dokumen ini adalah handoff teknis untuk chat implementasi kode; bukan bukti kelulusan gate.

Source implementasi Room v6/A6/A7 sudah ada, tetapi gate belum dapat dinyatakan lulus karena:
1. Schema export v6 belum terlacak di Git pada path Room schema.
2. Acceptance migration v5→v6 dan parity fresh-v6 vs upgraded-v6 belum dibuktikan oleh test yang eksplisit.
3. Negative/rollback, FK, trigger parity, dan trigger enforcement harus dibuktikan dengan test yang berjalan pada HEAD final.
4. Uji upgrade database existing di perangkat Android fisik belum memiliki bukti hasil.

Jangan mengganti status menjadi PASS hanya karena unit test umum atau assembleDebug sukses.

## Bukti CI yang tersedia

### Run #189 — SUCCESS

- Run ID: `48691125421`
- Commit: `9206c4879c714f7a5c77e942700b650fbe3a9672`
- Job: `build-debug`
- `Run unit tests`: SUCCESS
- `Build Debug APK and export Room schemas`: SUCCESS
- `Verify Room schema version 6 export`: SUCCESS
- Upload APK dan Room schema artifacts: SUCCESS
- Room schema artifact ID: `16476756611`
- APK artifact ID: `16477385700`

Schema artifact telah diunduh dan diperiksa. File `6.json` di dalam artifact:
- Room version: 6
- Identity hash: `b73c1429b23e40643158be8584f5380b`
- Tabel: 8 — businesses, users, user_permissions, registered_devices, user_sessions, business_security_settings, audit_logs, onboarding_progress.

**Catatan:** artifact membuktikan file export dihasilkan oleh CI, tetapi tidak membuat file itu otomatis terlacak di Git.

### Run #193 — CANCELLED

- Run ID: `48692663597`
- Job `build-debug`: CANCELLED pada langkah `Run unit tests`.
- Build APK, verifikasi schema, dan upload artifact berstatus SKIPPED.
- Run ini bukan bukti lulus/gagal test; jangan menganggapnya sebagai PASS.

## Baseline implementasi yang harus diaudit

Source commit yang sebelumnya diaudit: `1fe013adf89b21c565131cbe56b93902e0b04aa9`.

Temuan terdahulu:
- `AppDatabase` sudah Room version 6 dan mendaftarkan A6/A7.
- `MIGRATION_5_6` sudah membuat A6/A7, index, melakukan preflight, memasang trigger, dan menjalankan `PRAGMA foreign_key_check`.
- A6 append/read-only, trigger menolak UPDATE/DELETE, serta integrasi audit lifecycle telah ditambahkan.
- A7 mempunyai UNIQUE business/step dan trigger enforcement DEC-121.
- Installer trigger menggunakan `CREATE TRIGGER IF NOT EXISTS`. Ini **tidak mengganti** definisi trigger lama dengan nama sama. Audit harus memastikan stale/mismatched trigger ditolak atau diperbarui secara aman dan installer fresh-install/migration memakai definisi SQL kanonis yang identik.

Jangan menganggap temuan terdahulu sebagai hasil audit ulang terhadap HEAD terbaru. Audit ulang source dan test pada HEAD PR yang aktual.

## Urutan pekerjaan wajib di chat implementasi kode

1. **Ambil HEAD aktual PR #13 dan audit diff source.** Jangan mengubah dokumen sebagai pengganti perbaikan source.
2. **Perbaiki/tegaskan trigger installer kanonis.** Fresh install, migration v5→v6, dan database open tidak boleh diam-diam menerima trigger stale. Gunakan fail-fast atau replace yang aman dan konsisten; verifikasi SQL aktual di `sqlite_master`.
3. **Tambahkan/benahi test migration eksplisit:**
   - fresh install v6;
   - upgrade database v5 yang berisi data valid;
   - data v5 tetap utuh setelah upgrade;
   - A6/A7 tersedia dan kosong setelah fresh install maupun upgrade;
   - tabel, kolom, affinity, nullability, default, PK, FK, index, trigger SQL, dan Room identity hash sesuai;
   - `PRAGMA foreign_key_check` kosong;
   - trigger INSERT dan UPDATE menolak setiap nilai enum/boolean/status-timestamp invalid sesuai DEC-124/DEC-121;
   - A6 UPDATE/DELETE ditolak;
   - kegagalan preflight/constraint membatalkan seluruh migration dan mempertahankan database v5 tanpa perubahan parsial.
4. **Uji trigger drift:** siapkan trigger dengan nama sama tetapi definisi salah sebelum installer berjalan. Hasil wajib deterministik: installer memperbaiki dengan prosedur aman atau menolak startup/migration dengan error diagnostik; tidak boleh menganggap `IF NOT EXISTS` sebagai verifikasi.
5. **Export schema dari build Room aktual.** Lacak hasil CI `6.json` di:
   `app/schemas/com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase/6.json`
   Jangan membuat atau mengedit schema JSON secara manual. Cocokkan identity hash dengan artifact CI final; perubahan source yang mengubah schema mengharuskan export ulang.
6. **Jalankan test dan build pada HEAD final.** Catat commit SHA, run ID, job, langkah, dan hasil aktual. Jangan memakai Run #189 sebagai bukti untuk perubahan source setelah commit tersebut.
7. **Uji perangkat fisik:** install versi v5 yang memiliki data; upgrade ke APK final v6 tanpa clear data; pastikan login/PIN, business, user, permission, registered device, session/security settings tetap valid; A6/A7 tersedia; jalankan operasi yang menghasilkan audit; force-close/reopen; verifikasi data tetap utuh dan aplikasi tidak crash. Simpan bukti versi perangkat, hasil, dan tanggal.

## Acceptance M1-05 — semua wajib PASS

- [ ] Schema Room v6 hasil export build final terlacak di Git dan identity hash cocok.
- [ ] Fresh install v6 lulus.
- [ ] Upgrade v5→v6 dengan data valid lulus dan data lama utuh.
- [ ] Fresh-v6 vs migrated-v6 parity lulus untuk struktur Room, index, FK, trigger SQL, identity hash, dan perilaku.
- [ ] Constraint positif/negatif serta trigger drift lulus.
- [ ] Rollback atomic pada legacy data invalid lulus; database tidak berubah parsial.
- [ ] A6 append-only dan audit lifecycle atomik lulus.
- [ ] A7 constraint dan semantik SKIPPED/completed_at sesuai DEC-121 lulus.
- [ ] `PRAGMA foreign_key_check` bersih.
- [ ] CI pada HEAD final sukses untuk unit test, schema export/check, dan assembleDebug.
- [ ] Upgrade dan smoke test pada perangkat Android fisik terdokumentasi.
- [ ] Tidak ada defect P0/P1 terbuka.

## Keputusan database yang tidak boleh diubah sepihak

- DEC-124: Room Entity/schema export adalah otoritas struktur; constraint CHECK-equivalent memakai trigger SQLite BEFORE INSERT/UPDATE dengan RAISE(ABORT); tidak rebuild A1–A5/A11 hanya demi CHECK.
- PK/FK/NOT NULL/DEFAULT/UNIQUE tetap native Room.
- Fresh install dan migration menggunakan installer trigger kanonis yang sama.
- Migration v5→v6 atomik; data legacy invalid harus gagal dengan diagnostik dan rollback, tidak boleh diam-diam dihapus atau dinormalisasi.
- A6 tidak menerima synthetic historical audit rows; A7 mulai kosong.
- Jangan gunakan destructive migration fallback dan jangan toggle foreign_keys di tengah transaksi.

## Output yang harus dikembalikan dari chat implementasi

1. Commit SHA untuk seluruh perbaikan source/test.
2. Daftar file yang berubah dan alasan.
3. Hasil test eksplisit per acceptance item, bukan klaim umum.
4. Path dan identity hash schema v6 yang dihasilkan build final.
5. CI run URL/ID pada HEAD final.
6. Bukti uji perangkat fisik.
7. Jika seluruh acceptance belum lengkap, status tetap BLOCKED dan sebutkan blocker tersisa.
