# DOC-026 — Finalisasi Spesifikasi Fisik Database per Domain (Tahap 4)

**Tanggal:** 10 Desember 2026  
**Status tahap:** IN PROGRESS / PARTIAL.  
**Ruang lingkup deliverable ini:** koreksi baseline dan finalisasi spesifikasi kandidat untuk dependency Domain A pada slice M1-02. Ini bukan DDL, bukan migration, bukan TECH-VERIFY PASS, dan bukan global schema freeze.

## 1. Prinsip finalisasi

Spesifikasi fisik harus lengkap per tabel dan per database sebelum implementasi. Untuk setiap tabel, sumber kanonis harus saling cocok:
- Master Table Inventory: identitas, domain, database LOCAL/SERVER, fase.
- ERD Induk Final: relasi dan kardinalitas.
- Data Dictionary Final: kolom, tipe, nullability, default, makna.
- Database Physical Specification: PK/FK, UNIQUE/CHECK, index, referential action, transaksi, migration.
- Business Rules dan Decision Register: invarian/keputusan yang disetujui.
- Test Strategy: bukti yang wajib membuktikan constraint dan perilaku.

Label PASS pada identitas/ownership tidak sama dengan kelengkapan definisi kolom, DDL, migration, atau runtime.

## 2. Koreksi baseline Domain A

Baseline aktif adalah 178 identitas fisik: 146 LOCAL + 32 SERVER, 177 nama tabel berbeda.

Domain A memiliki **8 tabel fisik LOCAL**:
1. A1 `businesses`
2. A2 `users`
3. A3 `user_permissions`
4. A4 `user_sessions`
5. A5 `registered_devices`
6. A6 `audit_logs`
7. A7 `onboarding_progress`
8. A11 `business_security_settings`

A8–A10 adalah legacy pointer ke G1–G3 (`business_settings`, `business_setting_versions`, `document_number_sequences`); bukan identitas fisik Domain A dan tidak boleh dibuat sebagai tabel duplikat.

Audit kandidat DDL historis yang pernah menguji 7 tabel dan 6 index hanya mencakup A1–A7. A11 sudah terdaftar pada Room v4, tetapi tidak termasuk cakupan uji sintaks 7 tabel tersebut.

## 3. Dependency fisik M1-02

| Tabel | Peran M1-02 | Kondisi yang tercatat | Putusan slice |
|---|---|---|---|
| `businesses` (A1) | Root tenant | Room Entity tersedia; PK `id`; parent langsung users/devices | Dependency; tidak diubah |
| `users` (A2) | Akun OWNER/EMPLOYEE | Room Entity/DAO/repository tersedia; role/status/flag belum ditegakkan DB | Core; perlu CHECK/trigger dan test |
| `registered_devices` (A5) | Parent FK sesi | Room Entity/DAO tersedia; UNIQUE tenant/id dan tenant/app_installation; index primary/status | Dependency aktual; uji trigger primary |
| `user_sessions` (A4) | Validasi OWNER lease dan pencabutan sesi target | Composite FK ke users dan devices; index sesi; trigger satu ACTIVE per device | Dependency aktual; uji tenant-negative dan concurrency |
| `business_security_settings` (A11) | Kebijakan idle/background timeout untuk session lease | Entity/DAO/repository telah terdaftar pada Room v4; identitas/ownership disahkan DEC-085 | Dependency keamanan; pertahankan struktur yang ada sampai crosswalk schema |
| `audit_logs` (A6) | Audit atomik create/edit/deactivate/reset PIN | Definisi kamus data tersedia; Entity/DAO/repository belum ada pada source yang diaudit | Dependency wajib DEC-091; belum tersedia |
| `user_permissions` (A3) | Izin granular per pegawai | Bukan kebutuhan edit/reset pegawai pada M1-02 | Tetap M1-03; jangan perluas scope |
| `onboarding_progress` (A7) | Progres setup awal | Definisi kamus data tersedia; bukan dependency mutasi pegawai M1-02 | Tetap M1-06 |

Urutan dependency: `businesses` → `users` dan `registered_devices` → `user_sessions`; `business_security_settings` menyediakan kebijakan session lease; `audit_logs` harus tersedia sebelum operasi pegawai M1-02 dinyatakan memenuhi DEC-091.

## 4. Spesifikasi fisik kandidat per tabel

### A1 — `businesses`
- PK: `id TEXT`.
- Root tenant; tidak memerlukan composite FK ke dirinya sendiri.
- `users.business_id` dan `registered_devices.business_id` mereferensikan `businesses.id` dengan ON DELETE RESTRICT.
- Tidak boleh menghapus usaha dengan menghapus histori transaksi secara cascade.
- Invarian satu usaha utama pada satu instalasi MVP tetap perlu diuji pada onboarding/repository; jangan menambah constraint unik rekaan pada kolom yang tidak ada.

### A2 — `users`
- PK: `id TEXT`.
- FK: `business_id → businesses(id)`, ON DELETE RESTRICT.
- UNIQUE `(business_id,id)` sebagai parent key composite FK.
- Wajib ditolak database pada INSERT dan UPDATE jika `role` bukan OWNER/EMPLOYEE, `status` bukan ACTIVE/INACTIVE, atau `must_change_pin` bukan 0/1. DEC-091 mewajibkan enforcement ini.
- Strategi teknis kandidat: trigger INSERT/UPDATE yang dipasang melalui installer constraint AppDatabase, karena harus kompatibel dengan schema Room yang ada. Validasi repository tetap wajib. Trigger belum diimplementasikan atau diuji.
- Index tambahan hanya jika dibuktikan oleh query aktual; jangan menambah index tanpa query/use case.

### A3 — `user_permissions` (di luar M1-02)
- PK: `id TEXT`.
- Composite FK `(business_id,user_id) → users(business_id,id)`, ON DELETE RESTRICT.
- UNIQUE `(business_id,user_id,permission_code)`.
- CHECK `is_allowed IN (0,1)`.
- Default-deny untuk permission sensitif.
- Implementasi granular tetap M1-03; tidak menjadi dependency baru M1-02.

### A4 — `user_sessions`
- PK: `id TEXT`.
- Composite FK `(business_id,user_id) → users(business_id,id)`, ON DELETE RESTRICT.
- Composite FK `(business_id,device_id) → registered_devices(business_id,id)`, ON DELETE RESTRICT.
- Index yang telah tercatat: `(business_id,user_id)`, `(business_id,device_id)`, `(business_id,device_id,status)`, `(business_id,status)`.
- Trigger existing membatasi satu sesi ACTIVE per device; harus diuji untuk INSERT/UPDATE dan fresh/upgrade database.
- Status sesi ACTIVE/LOCKED/ENDED harus divalidasi. Aturan timestamp (misalnya ended_at tidak lebih awal dari started_at) perlu diturunkan menjadi CHECK/trigger setelah dipastikan konsisten dengan semua transisi yang sah; jangan menambahkan aturan waktu yang belum dibuktikan.
- Operasi deactivation/reset PIN mengakhiri sesi ACTIVE/LOCKED target dalam transaksi yang sama dengan perubahan user dan audit.

### A5 — `registered_devices`
- PK: `id TEXT`.
- FK `business_id → businesses(id)`, ON DELETE RESTRICT.
- UNIQUE `(business_id,id)` sebagai parent key; UNIQUE `(business_id,app_installation_id)`.
- Index tercatat: `(business_id,is_primary,status)`.
- `is_primary` harus dibatasi 0/1; trigger existing membatasi maksimal satu perangkat primary ACTIVE per business dan harus diuji pada INSERT/UPDATE.
- Domain nilai `device_type` dan `status` tercantum pada Data Dictionary, tetapi penambahan CHECK khusus di luar scope DEC-091 harus direkonsiliasi dengan constraint audit sebelum dianggap final.

### A6 — `audit_logs`
- PK: `id TEXT`.
- FK `business_id → businesses(id)`, ON DELETE RESTRICT.
- FK opsional tenant-aware `(business_id,actor_user_id) → users(business_id,id)`, ON DELETE RESTRICT. Jika actor_user_id NULL, baris tidak mengarah ke user lokal.
- CHECK/trigger pasangan actor: actor_type USER mewajibkan actor_user_id; SYSTEM/ADMIN tidak menggunakan actor_user_id lokal. Nilai actor_type dibatasi USER/SYSTEM/ADMIN.
- `entity_type` + `entity_id` adalah referensi audit heterogen, bukan FK polimorfik.
- `device_id` nullable; jangan menambahkan FK ke registered_devices sebelum ERD/Data Dictionary mengesahkannya.
- Append-only: aplikasi hanya INSERT; UPDATE/DELETE ditolak untuk operasi normal. Retensi/backup tetap tunduk DEC-OPEN-08/09.
- Index kandidat berbasis query: `(business_id,created_at)` dan `(business_id,entity_type,entity_id,created_at)`; finalisasi setelah query audit yang benar-benar dipakai dikonfirmasi.
- before_data/after_data harus terstruktur dan berversi. Dilarang menyimpan PIN plaintext, pin_hash, pin_salt, token, password, atau secret lain.

### A7 — `onboarding_progress` (di luar M1-02)
- PK: `id TEXT`.
- FK `business_id → businesses(id)`, ON DELETE RESTRICT.
- UNIQUE `(business_id,step_code)`.
- Status dibatasi NOT_STARTED/IN_PROGRESS/COMPLETED/SKIPPED.
- Bukan dependency M1-02; implementasi tetap mengikuti M1-06.

### A11 — `business_security_settings`
- PK `business_id TEXT`; FK `business_id → businesses(id)`, ON DELETE RESTRICT.
- Satu baris per business.
- `idle_timeout` dan `background_timeout` dibatasi FIVE_MINUTES/TEN_MINUTES/NEVER; default keduanya FIVE_MINUTES.
- Mutasi hanya OWNER aktif dengan session lease valid.
- Identitas dan keberadaan Room v4 sudah dicatat; setiap perubahan fisik wajib direkonsiliasi dengan schema Room yang terlacak dan migration yang benar.

## 5. Kontrak operasi M1-02 dan atomicity

| Operasi | Aturan transaksi wajib |
|---|---|
| Create employee | Validasi OWNER/session/tenant; insert user; insert audit event; commit atomik |
| Edit employee | Hanya `display_name` dan `phone`; validasi OWNER + target EMPLOYEE + tenant; audit before/after; commit atomik |
| Deactivate employee | Update status INACTIVE; akhiri sesi ACTIVE/LOCKED target; insert audit; commit atomik |
| Reset PIN oleh OWNER | CSPRNG temporary PIN; simpan hash+salt saja; `must_change_pin=1`; akhiri sesi target; audit tanpa secret; commit atomik; tampilkan PIN sekali hanya setelah commit sukses |
| Forced PIN change oleh employee | Hanya sesi target yang sah; update hash/salt dan clear flag secara atomik sesuai kontrak yang sudah ada |

Kegagalan insert audit harus me-rollback mutasi akun. Jangan pernah mencatat PIN sementara, PIN lama/baru, hash, salt, atau token ke audit/log. Reset PIN tidak boleh menampilkan PIN sementara jika transaksi gagal.

## 6. Schema version dan migration

1. Baseline source yang diaudit adalah Room v5; migration 4→5 menambahkan `must_change_pin`.
2. Pulihkan/commit `5.json` hanya dari artifact CI terverifikasi atau hasil generator source yang sama. Jangan membuat JSON schema manual.
3. Jangan menaikkan schema version hanya untuk memperbaiki dokumentasi.
4. Penambahan tabel `audit_logs` membutuhkan migration eksplisit dari v5 ke v6 setelah Entity, DAO, FK, append-only, dan constraint disetujui pada implementasi.
5. Setelah migration, ekspor dan track schema v6; uji fresh install dan upgrade v5→v6, data lama harus terjaga.
6. Tidak ada migration yang dibuat pada Tahap 4 ini.

## 7. Acceptance teknis sebelum M1-02 dapat dinyatakan PASS

- DB menolak role/status/must_change_pin invalid pada INSERT dan UPDATE.
- Composite FK session menolak business_id yang tidak cocok dengan user maupun device.
- Trigger satu primary device aktif per business dan satu sesi ACTIVE per device terbukti pada INSERT/UPDATE, fresh DB, dan upgrade DB.
- Create/edit/deactivate/reset PIN mencatat tepat satu audit event atomik; kegagalan audit me-rollback mutasi.
- Edit hanya mengubah display_name/phone.
- Reset PIN mengakhiri sesi target, menyimpan hash+salt saja, forced-change aktif, dan reveal PIN hanya sekali setelah commit.
- Audit event tidak mengandung PIN/hash/salt/token/password.
- Migration v5→v6 mempertahankan data; schema export cocok dengan Room Entity dan migration.
- Unit/integration/migration/negative tests lulus; uji Android fisik dilakukan pada alur pegawai dan session expiry/lock.

## 8. Status domain lain

| Domain | Baseline fisik | Status spesifikasi saat ini | Blocker/ketergantungan utama |
|---|---:|---|---|
| A | 8 LOCAL | PARTIAL; dependency M1-02 dirinci pada DOC-026 | Audit log, CHECK/trigger, schema snapshot, migration, test |
| B | 15 LOCAL | SPECIFICATION-RESOLVED FOR REVIEW — DOC-028; DEC-094–106 | DDL/migration, cross-domain verification, DAO indexes, schema export dan TECH-VERIFY masih OPEN |
| C | 15 LOCAL | PARTIAL | Snapshot workflow, QC/rework, handover agregat dan atomicity |
| D | 26 LOCAL | PARTIAL | Posting ledger, tujuh source FK, alokasi, reversal/idempotency |
| E | 26 LOCAL + 2 SERVER | PARTIAL | Cache vs authority, ledger/grant, local/server DDL; tanpa FK lintas DB |
| F | 23 LOCAL | PARTIAL | DEC-OPEN-04/05 untuk costing/unit; movement/receipt/batch/stocktake |
| G | 25 LOCAL | PARTIAL | FK/index/referential action, snapshot nota, backup/restore |
| H | 8 LOCAL + 30 SERVER | PARTIAL/OPEN | DEC-058/OPEN-06/07; API/auth/sync/conflict; H-L07/H-L08 DDL/runtime |

Domain B–H belum difinalisasi dalam DOC-026. Tidak ada global schema freeze.

## 9. Putusan

**Tahap 4 belum COMPLETE.** Baseline fisik dan dependency Domain A/M1-02 telah dikonsolidasikan sebagai spesifikasi kandidat yang dapat direview. M1-02 tetap BLOCKED untuk implementasi final sampai gap di atas dibuktikan. Domain B–H harus difinalisasi satu per satu berdasarkan sumber kanonis dan keputusan yang telah disahkan. Tidak ada DDL, Room Entity/DAO, server schema, migration, source aplikasi, build, atau test yang dibuat/dijalankan pada tahap dokumentasi ini.


## 10. Finalisasi penuh spesifikasi Domain A — DOC-027

DOC-027 `DOMAIN_A_PHYSICAL_DATABASE_SPECIFICATION.md` merinci kontrak fisik semua 8 identitas Domain A (A1–A7 dan A11), termasuk kolom, PK/FK, CHECK/UNIQUE, index yang sudah ada vs kandidat, state consistency, append-only audit, transaksi, migration, dan acceptance.

Audit source Room pada branch `main` menemukan enam Entity/DAO yang sudah ada (A1–A5 dan A11). A6 `audit_logs` dan A7 `onboarding_progress` belum tersedia sebagai Entity/DAO. Source Room version 5; repository hanya melacak schema JSON v4. Trigger yang ada belum menegakkan `users.role`, `users.status`, atau `users.must_change_pin` sebagaimana DEC-091. Trigger perangkat/sesi/A11 memang sudah dipasang melalui callback fresh create/onOpen dan migration 3→4.

Putusan Domain A: spesifikasi fisik telah dirinci untuk review; implementasi tetap PARTIAL / NOT TECH-VERIFIED. Domain A belum PASS dan belum boleh dianggap siap implementasi tanpa pemulihan schema v5, pemenuhan constraint DEC-091, implementasi A6/A7 sesuai milestone, serta test fresh/upgrade/negative/concurrency. Tidak ada source, DDL, Entity/DAO, migration, build, atau test yang diubah/dijalankan dalam kelanjutan dokumentasi ini.


## 11. Finalisasi spesifikasi kandidat Domain B — DOC-028

DOC-028 `DOMAIN_B_PHYSICAL_DATABASE_SPECIFICATION.md` merinci kontrak fisik kandidat B1–B15 dan mencatat DEC-094–096 yang disetujui pengguna. Data Dictionary diselaraskan untuk kolom normalisasi pelanggan, unique key varian per layanan, dan pemisahan nominal/persentase biaya tambahan. Algoritma normalisasi, formula fee, relasi B15, beberapa status/enum dan lifecycle order tetap OPEN. Domain B tetap PARTIAL / NOT TECH-VERIFIED; tidak ada DDL, migration, source code, build, atau test yang dibuat/dijalankan.


## 12. Penutupan audit spesifikasi Domain B

Pada 10 Desember 2026, pengguna mendelegasikan penyelesaian keputusan teknis yang belum terselesaikan agar mengikuti rekomendasi arsitektur. DEC-097–106 ditambahkan; DOC-028, Data Dictionary, ERD, Decision Register, dan Change Log diperbarui. Domain B berstatus SPECIFICATION-RESOLVED FOR REVIEW. Ini bukan DDL final, bukan migration, bukan implementasi Room, dan bukan TECH-VERIFY PASS. Seluruh cross-domain dependency (terutama C/D/G), test, schema export, serta migration masih harus diverifikasi sebelum kode.


## 13. Finalisasi spesifikasi fisik Domain C–H — DOC-029–035 (10 Desember 2026)

Domain C–H kini memiliki dokumen spesifikasi fisik kandidat:
- DOC-029 Domain C — 15 tabel LOCAL.
- DOC-030 Domain D — 26 tabel LOCAL; koreksi stale count 24 pada Data Dictionary.
- DOC-031 Domain E — 26 LOCAL + 2 SERVER; cache/authority dipisahkan.
- DOC-032 Domain F — 23 LOCAL; seluruhnya MVP Lanjutan menurut Master Table Inventory; DEC-OPEN-04/05 tetap OPEN.
- DOC-033 Domain G — 25 LOCAL; G1–G3 canonical; backup/restore/SAF and retention gaps tetap OPEN.
- DOC-034 Domain H — 8 LOCAL + 30 SERVER; server DDL belum dapat dibekukan sebelum engine/API/auth/signature dipilih.
- DOC-035 cross-domain A–H audit memetakan transaksi B/C/D/E, D/F double-posting, E/H source of truth, dan G/H restore/sync.

**Putusan tahap:** spesifikasi fisik A–H COMPLETE FOR REVIEW, bukan TECH-VERIFIED. Tidak ada DDL, Room Entity/DAO, schema server, migration, source aplikasi, build, atau test yang dibuat/dijalankan. Global schema freeze tetap BLOCKED sampai rekomendasi dan keputusan OPEN ditutup serta executable schema/test tersedia.

## 14. Pembaruan finalisasi teknis A–H — DOC-036 (11 Desember 2026)

Status lama COMPLETE FOR REVIEW pada Bagian 13 kini diperjelas oleh DOC-036 `TECHNICAL_FINALIZATION_DECISIONS_A-H.md`. Keputusan fisik yang dapat ditetapkan telah ditutup melalui DEC-107–115: C composite keys/source C15, D deposit/credit source mapping, E redemption lifecycle, F movement sequence/stocktake cutoff, G sequence/document whitelist/attachment semantics, dan H local sync/server field requirements.

**Tahap dokumentasi keputusan teknis: COMPLETE WITH DEFERRED BOUNDARIES.** Ini bukan DDL, migration, Room/server schema implementation, TECH-VERIFY PASS, atau global schema freeze. DEC-OPEN-04/05/08/09 dan DEC-058/OPEN-06/07 tetap terbuka sesuai batasnya.

## 15. Implementasi database lokal A/B/C/D/G — DOC-037–040 (11 Desember 2026)

Target fisik lokal A/B/C/D/G disusun untuk 86 tabel dan Room v10. Rangkaian migration ditetapkan v5→v6 A, v6→v7 B, v7→v8 C, v8→v9 D, v9→v10 G. D20 menunggu F6; G18/G19 menunggu F19/F22; G13 promotion FK menunggu E26.

Validasi SQLite desktop 3.46.1 menunjukkan 86 tabel, 141 index, 181 trigger, foreign_key_check kosong, dan behavioral smoke test terpilih PASS. Laporan ini hanya structural/selected behavior validation. Room Entity/DAO, migration code, schema export v5–v10, CI database tests, dan uji Android fisik belum dilakukan.

Schema export Room 5.json tidak ditemukan. Ini blocker langsung untuk menulis migration aman dari v5. Dilarang mengarang schema v5 atau memakai destructive migration.

Dokumen: DOC-037 implementasi lokal; DOC-038 migration plan; DOC-039 constraint test matrix; DOC-040 validation report. Status: STRUCTURAL VALIDATION PASS / ROOM TECH-VERIFY OPEN / GLOBAL SCHEMA FREEZE BLOCKED.

## Addendum implementasi setelah DOC-041/DOC-042 — 11 Desember 2026

Audit source terkini pada HEAD `1fe013adf89b21c565131cbe56b93902e0b04aa9` memperbarui status historis §10: Room sudah v6; A6/A7 Entity/DAO dan Migration 5→6 telah ditambahkan; trigger A6 append-only/actor validation dan A7 status-time validation telah ditemukan. A6 juga memiliki integrasi event dan test source. A7 masih belum memiliki repository/use case progress dan UI end-to-end; M1-06 membutuhkan DOC-043.

Gerbang A6 belum PASS: schema export v6 belum dilacak di Git; run CI #188 pada HEAD v6 CANCELLED saat unit test; workflow lama memeriksa schema v5; uji fisik khusus audit dan upgrade belum dibuktikan. Run #187 SUCCESS menguji parent v5, bukan HEAD v6.
