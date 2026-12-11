# Consistency Gate Master Matrix — Laundry Management Android

- **Branch:** `main`
- **Baseline commit saat matriks dibuat:** `9fb39ec09a4415b1c25861dd300582595383dc01`
- **Tanggal pencatatan:** 2026-12-10
- **Tujuan:** register tunggal untuk mengendalikan pemeriksaan konsistensi seluruh dokumen sebelum DDL, Room Entity/DAO, schema server, atau migration dibuat.
- **Status Langkah 1:** COMPLETE — matriks induk dibuat dan disimpan.
- **Status Langkah 2:** COMPLETE — rekonsiliasi identitas Domain A selesai; A11 disahkan melalui DEC-085.
- **Status Langkah 3:** COMPLETE — audit silang seluruh 178 identitas Domain A–H PASS tanpa pengecualian identitas aktif.
- **Status Langkah 4:** COMPLETE — CG-05 PASS pada tingkat spesifikasi dokumentasi; seluruh 178 identitas fisik telah dicocokkan dengan ERD dan relasi/FK yang dinyatakan telah dipetakan ke Data Dictionary. Status ini bukan TECH-VERIFIED/DDL/runtime.
- **Status Langkah 5:** **COMPLETE — PASS untuk deliverable audit dependency dan kesiapan pengujian.** Dependency map, urutan implementasi, blocker/deferred, test governance, serta CI otomatis telah diverifikasi dan didokumentasikan. PR #1 merged; PR run lulus unit test, debug build, dan validasi schema v5. Status PASS ini hanya untuk Langkah 5 sebagai audit/gate, bukan sertifikasi release atau kelulusan seluruh milestone. Uji fisik M0/M1 tetap menjadi acceptance execution; test B–H dibuat bersama implementasi domain masing-masing. Langkah 6 COMPLETE; putusan final lihat Bagian 14.
- **Status consistency gate keseluruhan:** **NOT PASSED / BLOCKED** — Langkah 6 selesai dengan temuan teknis dan keputusan OPEN/DEFERRED yang masih menghalangi schema freeze lintas domain. Lihat Bagian 14.
- **Larangan:** pembuatan/perubahan DDL, Entity, DAO, schema server, dan migration tidak diizinkan berdasarkan dokumen ini saja.

## 1. Aturan penggunaan matriks

1. Matriks ini adalah alat kendali audit, bukan sumber keputusan bisnis atau pengganti dokumen domain.
2. Dokumen sumber tetap memiliki otoritas sesuai perannya pada Bagian 2.
3. Setiap audit harus mencatat bukti spesifik: file, bagian/tabel/kolom, keputusan terkait, temuan, tindakan koreksi, dan commit yang diverifikasi.
4. Jangan menandai PASS hanya karena suatu definisi tercantum di satu dokumen. PASS membutuhkan pembandingan terhadap seluruh sumber yang relevan.
5. Status historis/superseded tidak dihitung sebagai konflik aktif jika penanda historis dan rujukan ke sumber terbaru jelas.
6. Temuan implementasi aktual (Room/server) harus dibedakan dari konsistensi spesifikasi. Spesifikasi yang konsisten tidak membuktikan implementasi tersedia atau benar.
7. Perubahan baseline identitas tabel hanya boleh dilakukan melalui keputusan eksplisit dan pembaruan inventaris yang dapat dilacak.
8. Setiap pembaruan matriks harus diverifikasi dengan fetch ulang file dari GitHub setelah commit.

## 2. Hierarki sumber kebenaran

| Lapisan | Dokumen kanonis | Otoritas |
|---|---|---|
| Keputusan | `DECISION_REGISTER.md` | Keputusan produk, bisnis, arsitektur, ownership, serta status approved/open/deferred. |
| Baseline proyek | `PROJECT_BASELINE.md` | Konteks produk, prinsip, batas ruang lingkup, baseline dan aturan perubahan. |
| Identitas/ownership tabel | `MASTER_TABLE_INVENTORY.md` | Identitas fisik, domain pemilik, LOCAL/SERVER, klasifikasi tahap, dan jumlah baseline. |
| Relasi | `ERD_INDUK_FINAL.md` | Relasi, kardinalitas, dependency, pemisahan database, dan gambaran struktur. |
| Definisi atribut | `DATA_DICTIONARY_FINAL.md` | Definisi tabel/kolom, tipe, nullability, default, dan makna atribut. |
| Kontrak fisik | `DATABASE_PHYSICAL_SPECIFICATION.md` | PK/FK, tenant isolation, UNIQUE/CHECK/index, referential action, ledger, dan migration policy. |
| Aturan operasional | `BUSINESS_RULES.md` | Invarian dan alur bisnis yang harus direpresentasikan pada data/transaksi. |
| Kontrak integrasi | `API_SYNC_CONTRACT.md` | Batas lokal-server, API, sync, idempotensi, dan konflik data sesuai keputusan yang telah final. |
| Keamanan | `SECURITY_PRIVACY_BACKUP.md` | Otorisasi, privasi, backup, restore, dan perlindungan data. |
| Pengujian | `TEST_STRATEGY_ACCEPTANCE_MATRIX.md` | Skenario dan kriteria penerimaan yang membuktikan aturan. |
| Verifikasi | `VERIFICATION_MATRIX_AND_PLAN.md` | Status bukti, hasil audit, dan rencana verifikasi lintas dokumen/implementasi. |
| Risiko | `OPEN_ISSUES_RISK_REGISTER.md` | Isu/risiko terbuka, prioritas, dampak, dan tindakan. |
| Riwayat | `CHANGE_LOG.md` | Jejak perubahan, alasan, dampak, migration, dan commit. |

Jika dua dokumen berbeda, jangan memilih salah satu berdasarkan asumsi. Tentukan otoritas sesuai jenis keputusan, catat konflik, lalu selesaikan melalui keputusan dan pembaruan dokumen yang terdampak.

## 3. Register seluruh dokumen di folder docs

Status di bawah merupakan **status awal registrasi**, bukan hasil audit konsistensi final. Dokumen yang belum diperiksa silang diberi NOT AUDITED, bukan PASS.

| ID | Dokumen | Peran dalam gate | Status awal / catatan |
|---|---|---|---|
| DOC-BASE | `PROJECT_BASELINE.md` | Baseline produk, ruang lingkup, prinsip dan aturan perubahan | REGISTERED — perlu cross-check baseline dan status keputusan terbaru. |
| DOC-PROD | `PRODUCT_SPECIFICATION.md` | Spesifikasi produk | REGISTERED — perlu cross-check dengan MVP, business rules, dan keputusan. |
| DOC-MVP | `MVP_SCOPE_AND_ACCEPTANCE.md` | Batas MVP dan penerimaan | REGISTERED — perlu cross-check fitur dan dependensi data. |
| DOC-FUNC | `FUNCTIONAL_SPECIFICATION_A-H.md` | Fungsi per domain | REGISTERED — perlu cross-check terhadap inventory, ERD dan business rules. |
| DOC-UI | `UI_UX_SPECIFICATION.md` | Alur UI/UX yang memakai data | REGISTERED — perlu cross-check terhadap fungsi dan status data. |
| DOC-ARCH | `SYSTEM_ARCHITECTURE.md` | Batas komponen dan arsitektur | REGISTERED — perlu cross-check LOCAL/SERVER, offline-first dan security. |
| DOC-DEC | `DECISION_REGISTER.md` | Sumber keputusan | CANONICAL — status setiap keputusan harus dihormati; keputusan OPEN/DEFERRED bukan keputusan final. |
| DOC-INV | `MASTER_TABLE_INVENTORY.md` | Identitas dan ownership tabel | CANONICAL — baseline tercatat 178 identitas (146 LOCAL + 32 SERVER), 177 nama; kandidat `app_update_records` dikecualikan. |
| DOC-ERD | `ERD_INDUK_FINAL.md` | Relasi dan struktur konseptual | CANONICAL — perlu audit silang seluruh identitas, relasi dan kardinalitas. |
| DOC-DD | `DATA_DICTIONARY_FINAL.md` | Definisi tabel dan kolom | CANONICAL — memuat A11 `business_security_settings`, A6 `audit_logs`, A7 `onboarding_progress`; identitas A11 disahkan DEC-085. |
| DOC-PHYS | `DATABASE_PHYSICAL_SPECIFICATION.md` | Kontrak fisik dan aturan constraint | CANONICAL — beberapa aturan masih membutuhkan bukti/definisi teknis final sebelum implementasi. |
| DOC-BR | `BUSINESS_RULES.md` | Invarian dan alur bisnis | REGISTERED — perlu pemetaan aturan ke constraint/transaksi/test. |
| DOC-API | `API_SYNC_CONTRACT.md` | Batas API dan sinkronisasi | REGISTERED — keputusan backend/API tertentu masih OPEN/DEFERRED; jangan menganggap final. |
| DOC-SEC | `SECURITY_PRIVACY_BACKUP.md` | Keamanan, privasi, backup/restore | REGISTERED — beberapa keputusan keamanan/retensi masih perlu status final. |
| DOC-TEST | `TEST_STRATEGY_ACCEPTANCE_MATRIX.md` | Strategi dan acceptance test | REGISTERED — perlu keterlacakan ke semua invarian dan constraint. |
| DOC-041 | `M1_05_AUDIT_LOGS_SPECIFICATION.md` | Acceptance implementasi A6 audit logs | CONTROL — source sudah sebagian tersedia; gate CI/schema/perangkat masih BLOCKED. |
| DOC-043 | `M1_06_ONBOARDING_PROGRESS_SPECIFICATION.md` | Acceptance implementasi A7 onboarding progress | CONTROL — spesifikasi siap; repository/use case/UI belum diimplementasikan. |
| DOC-VERIFY | `VERIFICATION_MATRIX_AND_PLAN.md` | Catatan bukti verifikasi | CONTROL — sudah memuat audit readiness dan implementasi; perlu disinkronkan dengan matriks ini tanpa menggandakan hasil audit. |
| DOC-RISK | `OPEN_ISSUES_RISK_REGISTER.md` | Isu dan risiko terbuka | CONTROL — R-DB-13 ditutup melalui DEC-085; R-DB-12/R-DB-14 dan isu lain tetap perlu ditangani sesuai bukti. |
| DOC-ROADMAP | `IMPLEMENTATION_ROADMAP.md` | Urutan implementasi | REGISTERED — perlu cross-check dependency dan gate per slice. |
| DOC-CHANGE | `CHANGE_LOG.md` | Riwayat perubahan | CONTROL — wajib mencatat perubahan matriks dan commit. |
| DOC-CONSTRAINT | `DATABASE_CONSTRAINT_AUDIT_A-H.md` | Audit constraint per domain | EVIDENCE — temuan audit aktual dan kebutuhan constraint; bukan pengganti physical specification. |
| DOC-DD-GROUP-A | `DATA_DICTIONARY_GROUP_A.md` | Dokumen pendukung/riwayat definisi Domain A | SUPPORTING — perlu ditentukan apakah seluruh isinya superseded oleh Data Dictionary Final; jangan jadikan otoritas paralel. |
| DOC-ERD-LEGACY | `DATABASE_ERD.md` | ERD generasi sebelumnya | HISTORICAL / NON-CANONICAL — bukan sumber implementasi jika berbeda dari ERD Induk Final. |
| DOC-INV-LEGACY | `DATABASE_INVENTORY.md` | Inventaris generasi sebelumnya | HISTORICAL / NON-CANONICAL — angka/identitas lama tidak boleh menimpa Master Table Inventory. |

## 4. Register pemeriksaan silang dokumen

Status awal semua pasangan adalah NOT AUDITED kecuali jika ada bukti audit spesifik yang telah dicatat pada baris tersebut. Temuan awal tidak dianggap selesai hanya karena telah diregistrasi.

| ID | Pemeriksaan silang | Hal yang wajib dibandingkan | Status awal | Bukti/temuan awal |
|---|---|---|---|---|
| CG-01 | Decision Register ↔ Project Baseline | Keputusan approved/open/deferred, ruang lingkup, baseline | NOT AUDITED | Baseline memuat ringkasan keputusan; perlu validasi seluruh perubahan terbaru. |
| CG-02 | Decision Register ↔ Master Table Inventory | Ownership, identitas, LOCAL/SERVER, alias, kandidat | PASS — seluruh Domain A–H | DEC-085 menetapkan A11; keputusan ownership DEC-075 dan DEC-OPEN-14/15 cocok dengan seluruh 178 identitas. Kandidat `app_update_records` dikecualikan. |
| CG-03 | Master Table Inventory ↔ ERD Induk | Setiap identitas, domain, database, relasi dan dependency | PASS — seluruh identitas | Seluruh 178 identitas aktual di inventory ditemukan di ERD; tidak ada identitas inventory yang hilang. Audit relasi/dependency tetap pada CG-05/CG-06. |
| CG-04 | Inventory ↔ Data Dictionary | Nama tabel, jumlah, domain, LOCAL/SERVER, status | PASS — seluruh identitas | Seluruh 178 identitas aktual di inventory ditemukan di Data Dictionary; tidak ada identitas inventory yang hilang. A6/A7 adalah gap implementasi, bukan konflik identitas. Detail fisik tetap di luar audit identitas. |
| CG-05 | ERD ↔ Data Dictionary | Semua relasi, kardinalitas, kolom FK dan nullable | PASS — audit spesifikasi relasi A–H selesai | CG-05-01–04 RESOLVED melalui DEC-086–089; CG-05-05 full coverage FK/kardinalitas RESOLVED. ERD memuat 178/178 identitas fisik (0 missing, 0 extra), diagram LOCAL/SERVER terpisah, dan Data Dictionary memiliki crosswalk target FK/nullability/kardinalitas. Kardinalitas sumber posting D7 0..1 per sumber; referensi lintas database/polimorfik ditandai non-FK. Bukan TECH-VERIFIED. |
| CG-06 | Data Dictionary ↔ Physical Specification | Tipe, nullability, default, PK/FK, UNIQUE/CHECK/index, referential action | PARTIAL / OPEN | Standar global konsisten; detail fisik seluruh 178 identitas belum crosswalk lengkap/TECH-VERIFIED. Lihat DOC-024 §CG-06. |
| CG-07 | Decision Register ↔ Business Rules | Keputusan yang disetujui vs aturan operasional | PARTIAL | Keputusan utama termasuk DEC-068–084 dan DEC-090/091 tercermin; crosswalk DEC→rule→test belum lengkap. Lihat DOC-024 §CG-07. |
| CG-08 | Business Rules ↔ Data Dictionary/ERD | Invarian bisnis direpresentasikan oleh struktur dan relasi | PARTIAL / OPEN | Invarian utama terpetakan konseptual; constraint/transaksi untuk aturan agregat dan atomicity belum lengkap per tabel. Lihat DOC-024 §CG-08. |
| CG-09 | Physical Specification ↔ Constraint Audit | Constraint wajib vs temuan/gap audit per domain | PARTIAL / OPEN | Constraint baseline dan audit temuan selaras; implementasi DB dan runtime belum terbukti menyeluruh. Lihat DOC-024 §CG-09. |
| CG-10 | API Sync Contract ↔ Architecture ↔ Inventory | Otoritas data, batas LOCAL/SERVER, outbox/inbox, sync | BLOCKED — AUDIT COMPLETE | Batas LOCAL/SERVER, source of truth, ID stabil, offline-first, idempotency dan ownership E/H konsisten. Backend/auth/API/payload/conflict policy tetap deferred; blocker backend/sync saja, bukan MVP lokal. Lihat DOC-024 §CG-10. |
| CG-11 | Security ↔ Architecture ↔ Physical Specification | Tenant isolation, otorisasi, audit, enkripsi, backup/restore | PARTIAL / OPEN | Tenant/auth/audit/backup principles konsisten; wording Keystore dikoreksi; enkripsi, KDF, key recovery dan retensi belum final. Lihat DOC-024 §CG-11. |
| CG-12 | Test Strategy ↔ Business Rules/Physical Specification | Setiap invarian/constraint memiliki test case dan expected result | PARTIAL | Test IDs tersedia; source/CI terkonsentrasi pada A/security/app shell; test operasional B–H dan bukti uji fisik M0/M1 belum tersedia. DOC-023 menambah DB-M102-01..13. Lihat DOC-024 §CG-12. |
| CG-13 | Verification Matrix ↔ seluruh dokumen kanonis | Status bukti tidak bertentangan dan memiliki referensi | PARTIAL | Perlu sinkronisasi rincian DOC-020–023 dan audit CG-06–17; status evidence tetap memisahkan spesifikasi, source, CI, device dan release. Lihat DOC-024 §CG-13. |
| CG-14 | Risk Register ↔ Decision Register/Verification Matrix | Semua OPEN, BLOCKED, risiko P1/P2 konsisten | PARTIAL | R-M1-02-01..10 ditambahkan pada DOC-023; penutupan risiko wajib menunjuk exit evidence. R-DB-14 adalah gap implementasi. Lihat DOC-024 §CG-14. |
| CG-15 | Implementation Roadmap ↔ dependency ERD/MVP | Urutan slice implementasi dan prasyarat | PARTIAL — klarifikasi ditambahkan | M1-02 memakai dependency session/device minimum; M1-04 tetap memiliki lifecycle/login penuh. Roadmap diklarifikasi agar tidak terjadi implementasi ganda. Lihat DOC-024 §CG-15. |
| CG-16 | Change Log ↔ seluruh hasil perubahan | Commit, file, alasan, dampak, migration, status | PARTIAL — diperbarui | Entri PR #8 dan audit CG-06–17 ditambahkan pada branch audit; commit PR final dicatat setelah merge. Lihat DOC-024 §CG-16. |
| CG-17 | Dokumen supporting/legacy ↔ dokumen kanonis | Penanda superseded, rujukan dan larangan otoritas paralel | PARTIAL — koreksi dilakukan | ERD/Inventory lama historis; Group A dikoreksi dari klaim mirror menjadi snapshot pendukung non-kanonis karena field A2 tertinggal. Lihat DOC-024 §CG-17. |

## 5. Register isu yang sudah diketahui dan tidak boleh hilang dari audit

| ID | Isu | Status pada saat matriks dibuat | Pengaruh pada gate |
|---|---|---|---|
| CG-K01 | `business_security_settings` ada pada Room v4 dan Data Dictionary; identitasnya sebelumnya belum tercatat pada ERD/inventory. | RESOLVED — DEC-085 menetapkan A11 / Domain A / LOCAL / MVP Inti; baseline 178. | Bukan blocker identitas; detail fisik tetap diverifikasi pada gate teknis. |
| CG-K02 | `audit_logs` dan `onboarding_progress` tercatat sebagai tabel Domain A tetapi belum ditemukan sebagai Room entity/DAO/repository. | IMPLEMENTATION GAP — bukan konflik identitas dokumen. | Jangan menghapus identitas desain; implementasi dan migrasi belum tersedia. |
| CG-K03 | Room v4 memiliki enam entity; enam terpetakan ke identitas inventory A setelah DEC-085 mengesahkan A11. | IMPLEMENTATION GAP — A6/A7 belum ada di Room. | Tidak membuktikan keseluruhan kontrak Domain A lulus. |
| CG-K04 | Domain B, C, D, E, F, G belum memiliki implementasi entity/database sesuai hasil audit 10 Desember 2026; Domain H lokal/server juga belum diimplementasikan. | NOT IMPLEMENTED IN AUDITED MAIN sesuai cakupan audit sebelumnya. | Gate spesifikasi dapat diaudit; gate implementasi belum dapat dinyatakan lulus. |
| CG-K05 | Domain D R-FIN-07 selesai secara konseptual, belum DDL/constraint/test teknis. | SPECIFICATION-RESOLVED / TECHNICAL VERIFICATION PENDING IMPLEMENTATION. | Semua keputusan R-FIN-07 wajib masuk checklist fisik dan test sebelum DDL. |
| CG-K06 | Backend pusat, pilihan PostgreSQL pusat, auth/API/deployment, enkripsi DB lokal, dan backup/retensi memiliki keputusan OPEN/DEFERRED. | OPEN/DEFERRED sesuai register saat audit readiness. | Memblokir bagian server/security yang bergantung padanya; tidak otomatis memblokir seluruh slice lokal. |
| CG-K07 | `app_update_records` merupakan kandidat belum disetujui. | EXCLUDED dari 177 identitas fisik. | Tidak boleh dihitung sebagai tabel final tanpa keputusan. |
| CG-K08 | Dokumen ERD/inventory lama memuat angka/definisi historis. | HISTORICAL / NON-CANONICAL. | Tidak boleh menjadi sumber konflik aktif jika sudah ditandai jelas. |

## 6. Status gate per kelompok dokumen

| Kelompok | Cakupan | Status awal |
|---|---|---|
| Produk dan MVP | Product, MVP, Functional, UI/UX, Project Baseline | NOT AUDITED |
| Keputusan dan arsitektur | Decision Register, System Architecture, Project Baseline | NOT AUDITED |
| Database kanonis | Inventory, ERD, Dictionary, Physical Specification | NOT PASSED — terdapat gap inventory A5a dan pemeriksaan silang menyeluruh belum selesai. |
| Aturan bisnis | Business Rules dan Decision Register | NOT AUDITED |
| Integrasi dan keamanan | API Sync, Security, Architecture, Physical Specification | BLOCKED IN PART — beberapa keputusan OPEN/DEFERRED. |
| Pengujian dan verifikasi | Test Strategy, Verification Matrix, Constraint Audit | NOT PASSED — belum seluruh invarian memiliki bukti test. |
| Risiko dan riwayat | Risk Register, Change Log, Roadmap | NOT AUDITED |

## 7. Kriteria status

- **PASS:** pemeriksaan selesai, tidak ada konflik aktif, dan bukti spesifik dicatat.
- **FAIL:** ditemukan definisi/keputusan yang bertentangan atau constraint yang tidak dapat dipenuhi.
- **OPEN:** keputusan atau definisi yang diperlukan belum ditetapkan.
- **BLOCKED:** pemeriksaan tidak dapat diselesaikan karena prasyarat/keputusan lain belum tersedia.
- **NOT AUDITED:** belum diperiksa silang secara memadai.
- **NOT APPLICABLE:** tidak berlaku, disertai alasan.
- **HISTORICAL / NON-CANONICAL:** hanya untuk dokumen lama yang bukan sumber aktif.

PASS hanya diberikan per pasangan pemeriksaan, per kelompok, atau per slice dengan ruang lingkup jelas. Gate keseluruhan hanya PASS jika semua pemeriksaan wajib yang relevan PASS, tidak ada FAIL/OPEN/BLOCKED, dan pengecualian historis terdokumentasi.

## 8. Larangan sebelum gate lulus

Sebelum consistency gate yang relevan dinyatakan PASS, dilarang:
- membuat atau mengubah DDL/schema database;
- membuat Room Entity/DAO/repository sebagai implementasi tabel yang belum lolos kontrak;
- membuat schema/migration server;
- menambah migration Room;
- mengubah baseline identitas tabel untuk menutupi ketidaksesuaian;
- menandai spesifikasi sebagai TECH-VERIFIED tanpa artefak dan hasil pengujian.

Perbaikan dokumentasi untuk menutup temuan audit tetap diperbolehkan dan harus dicatat pada Change Log.

## 9. Riwayat matriks

| Tanggal | Perubahan | Hasil |
|---|---|---|
| 2026-12-10 | Pembuatan matriks induk, hierarki sumber, register 23 dokumen, 17 pemeriksaan silang, known gaps, dan status awal gate berdasarkan repository `main`. | Langkah 1 COMPLETE. Gate keseluruhan NOT PASSED / NOT YET AUDITED. Tidak ada perubahan kode, DDL, schema, Entity, DAO, atau migration. |

## 10. Snapshot baseline

- Repository: `nizamkhadijah-ind/Laundry-management-android`
- Branch: `main`
- Commit sebelum pembuatan matriks: `9fb39ec09a4415b1c25861dd300582595383dc01`
- Baseline inventory yang dipakai: 177 identitas fisik (145 LOCAL + 32 SERVER), 176 nama berbeda.
- Kandidat `app_update_records`: tidak dihitung.
- Status implementasi database menurut audit sebelumnya: Room v4 enam entity; lima terpetakan ke Domain A; satu entity tambahan belum tercatat di inventory. Domain database lain belum diimplementasikan pada cakupan audit yang dilaporkan.
- Tidak ada build, test, migration, atau device test dijalankan sebagai bagian dari pembuatan matriks ini.

 
## 8. Hasil Langkah 2 — Rekonsiliasi Domain A (2026-12-10)

**Status pekerjaan:** COMPLETE; **Domain A identity consistency gate: PASS** setelah DEC-085. Status teknis schema/migration tetap PARTIAL dan tidak dinyatakan lulus.

- A1–A7 tetap tujuh identitas desain; A11 `business_security_settings` ditambahkan sebagai identitas kedelapan melalui DEC-085. A6/A7 belum diimplementasikan pada Room.
- A5a `business_security_settings` semula belum tercatat pada ERD/inventory; DEC-085 kini menetapkannya sebagai A11 dan baseline menjadi 178. R-DB-13 ditutup untuk konflik identitas.
- FK `users` dan `registered_devices` satu kolom ke root tenant `businesses(id)` dinyatakan sesuai; composite FK digunakan pada relasi antarentitas anak. Tidak ada temuan gap deklarasi tenant FK pada lima entity yang diperiksa.
- `user_permissions` dan `user_sessions` mendeklarasikan composite FK sesuai tenant scope; runtime belum diuji.
- Tidak ada build, migration, unit test, integration test, atau device test dalam langkah ini.
- Tidak ada DDL, Entity, DAO, atau migration yang dibuat/diubah.

Lihat `DATABASE_CONSTRAINT_AUDIT_A-H.md` Bagian 12–13, `VERIFICATION_MATRIX_AND_PLAN.md` Bagian 2Z.5, DEC-085, serta R-DB-03 untuk pekerjaan verifikasi teknis yang masih terbuka.


## 11. Hasil Langkah 3 — Audit Silang Seluruh Identitas (2026-12-10)

**Status pekerjaan: COMPLETE — PASS untuk identitas seluruh Domain A–H, tanpa pengecualian identitas aktif.**

Audit dilakukan dengan membandingkan setiap baris identitas pada Master Table Inventory terhadap ERD Induk Final dan Data Dictionary Final, memakai pasangan identitas `(database, table_name)`. Audit tidak menggunakan nama tabel saja.

| Pemeriksaan | Hasil |
|---|---:|
| Baris inventaris termasuk kandidat | 179 |
| Identitas fisik aktif | **178** |
| LOCAL | **146** |
| SERVER | **32** |
| Nama tabel berbeda | **177** |
| Nama yang muncul di dua database | 1 — `partner_program_rules` (LOCAL cache dan SERVER authoritative) |
| Identitas aktif inventory yang tidak ditemukan di ERD | **0** |
| Identitas aktif inventory yang tidak ditemukan di Data Dictionary | **0** |
| Identitas tanpa domain/database final | **0** |
| Kandidat dikecualikan dari baseline | 1 — `app_update_records` |

### Rekonsiliasi per domain

| Domain | LOCAL | SERVER | Total identitas |
|---|---:|---:|---:|
| A | 8 | 0 | 8 |
| B | 15 | 0 | 15 |
| C | 15 | 0 | 15 |
| D | 26 | 0 | 26 |
| E | 26 | 2 | 28 |
| F | 23 | 0 | 23 |
| G | 25 | 0 | 25 |
| H | 8 | 30 | 38 |
| **Total** | **146** | **32** | **178** |

### Hasil temuan identitas

1. Seluruh 178 identitas aktif tercatat pada ketiga dokumen: Master Table Inventory, ERD Induk Final, dan Data Dictionary Final.
2. `partner_program_rules` sengaja memiliki dua identitas fisik: LOCAL untuk cache dan SERVER sebagai sumber authoritative. Ini bukan duplikasi yang harus dihapus.
3. A8–A10 hanya legacy pointer ke G1–G3; tidak dihitung sebagai identitas fisik tambahan.
4. `app_update_records` tetap kandidat deferred dan tidak masuk baseline.
5. Seluruh keputusan ownership yang telah disahkan—A11/DEC-085, G1–G3/DEC-075, dan keputusan relokasi ownership Domain E/F/D/H—konsisten dengan identitas dan database pada inventory.
6. Audit ini menguji keberadaan dan klasifikasi identitas, bukan kesamaan definisi kolom, relasi, PK/FK, constraint, index, DDL, migration, atau implementasi.

**Kesimpulan:** audit silang identitas Domain A–H **PASS tanpa pengecualian identitas aktif**. Status ini tidak otomatis meluluskan pemeriksaan relasi/atribut/constraint pada langkah consistency gate berikutnya.


## 12. Hasil Langkah 4 — Audit Relasi, Kardinalitas, dan FK ERD ↔ Data Dictionary (2026-12-10)

**Status Langkah 4: COMPLETE — CG-05 PASS pada tingkat spesifikasi dokumentasi.** Audit menyelaraskan relasi, target FK, kardinalitas, dan nullability ERD ↔ Data Dictionary lintas Domain A–H. Pemeriksaan cakupan menemukan 178 identitas fisik di ERD sesuai Master Table Inventory, tanpa identitas hilang atau tambahan. Diagram relasi lokal/server dipisah; ID eksternal lintas database dan metadata polimorfik dinyatakan non-FK. Ini bukan bukti DDL, Room schema, PostgreSQL schema, migration, atau runtime telah TECH-VERIFIED.

### CG-05-01 — Relasi target tasks (RESOLVED)

Keputusan DEC-086 menyelaraskan ERD Bagian 5.3/6.3 dan Data Dictionary C5: task_scope dengan target FK eksplisit order_id, order_item_id, order_item_production_stage_id, atau incident_id; GENERAL tanpa target; composite FK tenant-aware dan CHECK eksklusivitas. Candidate key UNIQUE (business_id, id) tersedia pada tabel target orders, order_items, order_item_production_stages, dan incidents. Catatan polimorfik lama pada Data Dictionary telah dihapus.

### CG-05-02 — Relasi snapshot tahap produksi dan histori event (RESOLVED)

**Keputusan:** DEC-087 disetujui pengguna. Model kanonis membedakan identitas master tahap, snapshot tahap per item pesanan, dan event histori:
- C2 `production_stages` menyediakan candidate key `UNIQUE (business_id, id)` dan `UNIQUE (business_id, workflow_id, id)`; FK komposit C3 memastikan tahap berasal dari workflow yang sama.
- C3 `order_item_production_stages` memiliki `production_stage_id` sebagai composite FK tenant-aware ke master `production_stages`, serta mempertahankan kode/nama/urutan/aturan sebagai snapshot. C3 juga menyediakan `UNIQUE (business_id, id)`.
- C4 `production_stage_events` memiliki `order_item_production_stage_id` sebagai composite FK tenant-aware ke C3. Event tidak memiliki FK langsung ke master `production_stages`; master ditelusuri melalui snapshot.
- Kardinalitas ERD 5.3 tetap: satu snapshot tahap dapat memiliki nol atau banyak event; setiap event wajib menunjuk satu snapshot.
- Kolom `order_id` dan `order_item_id` pada C4 dipertahankan untuk saat ini. Konsistensi pasangan kedua kolom itu belum diselesaikan dan tetap berada pada CG-05-03.

**Verifikasi silang:** relasi Mermaid ERD 5.3, kolom dan candidate key C2–C4 Data Dictionary, serta keputusan DEC-087 sudah diselaraskan. Temuan khusus CG-05-02 ditutup; penutupan ini tidak menyatakan C3/C4 lulus pemeriksaan pasangan order/item pada CG-05-03.

### CG-05-03 — Konsistensi pasangan order dan order item (RESOLVED)

**Keputusan:** DEC-088 disetujui pengguna. Data Dictionary B11 menambahkan candidate key `UNIQUE (business_id, order_id, id)`. Tujuh tabel anak C3, C4, C7, C10, C12, C13, dan C15 memakai composite FK `(business_id, order_id, order_item_id)` → `order_items(business_id, order_id, id)`.

**Aturan penting:**
- `order_id` dan `order_item_id` dipertahankan pada seluruh tujuh tabel untuk kebutuhan query dan penelusuran.
- Composite FK adalah constraint yang menjamin pasangan order/item; FK terpisah atau validasi aplikasi saja tidak cukup.
- C13 `incidents.order_item_id` tetap nullable. Jika terisi, composite FK wajib memastikan item milik order yang sama. Jika NULL, insiden berlaku pada seluruh order.
- Candidate key parent dan composite FK bersifat tenant-aware melalui `business_id`.

**Verifikasi silang:** Data Dictionary B11/C3/C4/C7/C10/C12/C13/C15, ERD 5.3, dan DEC-088 telah diselaraskan. CG-05-03 ditutup pada level spesifikasi dokumentasi; ini bukan bukti DDL/runtime telah diuji.

### CG-05-04 — Cakupan relasi ERD tidak lengkap terhadap identitas aktif (RESOLVED)

**Pekerjaan dokumentasi yang telah dilakukan:**
- Seluruh 24 identitas yang sebelumnya hanya muncul pada daftar inventaris ERD kini dipetakan ke relasi domain pada Bagian 5.1–5.8: G2 `business_setting_versions`; C9 `storage_locations` dan C10 `order_item_storage`; D2 `payment_methods`, D5 `payment_deposit_allocations`, D6 `payment_credit_allocations`, D9 `expense_categories`; E4 `membership_tier_history`, E5 `customer_loyalty_programs`, E23 `promotions`, E24 `promotion_audiences`, E25 `customer_segments`, E26 `promotion_communications`; F6 `suppliers`, F21 `asset_maintenance_schedules`; G10 `notifications`, G11 `notification_delivery_logs`, G12 `message_templates`, G13 `communication_logs`, G20 `attachment_revisions`; H15 `package_addons`, H28 `central_admin_users`, H29 `central_admin_sessions`, H30 `central_admin_audit_logs`.
- ERD Bagian 5.1–5.8 ditambah edge relasi untuk seluruh kelompok tersebut. Data Dictionary mendapat suplemen target FK dan kardinalitas untuk menghubungkan relasi yang sebelumnya hanya bertuliskan FK generik.
- Relasi `notification_delivery_logs` → `notifications`, `order_item_storage` → `storage_locations`, `suppliers` → `inventory_purchases`, `asset_maintenance_schedules` → `business_assets/asset_maintenance_records`, serta relasi finance, loyalty, promotion, attachment, message template, admin, dan add-on telah dipetakan.

**Keputusan dan resolusi:**
- Persetujuan pengguna dicatat sebagai DEC-089 (APPROVED-USER).
- G13 `communication_logs.promotion_communication_id` dipertahankan sebagai satu-satunya FK nullable menuju E26 `promotion_communications`; E26 `communication_log_id` dihapus dari definisi Data Dictionary.
- Kardinalitas ditetapkan: E26 1:N G13; setiap G13 dapat tidak memiliki komunikasi promosi atau menunjuk tepat satu E26.
- ERD memuat edge `PROMOTION_COMMUNICATIONS o|--o{ COMMUNICATION_LOGS`; Data Dictionary E26/G13 dan suplemen kardinalitas telah diselaraskan.

**Kesimpulan:** seluruh 24 identitas yang menjadi cakupan temuan telah memiliki relasi eksplisit, dan konflik FK dua arah telah diselesaikan. CG-05-04 RESOLVED pada level spesifikasi dokumentasi; bukan bukti DDL/runtime telah diuji. Ownership dan jumlah 178 identitas tidak berubah.



### CG-05-05 — Cakupan menyeluruh relasi dan FK lintas Domain A–H (RESOLVED)

**Temuan awal:** setelah CG-05-01 sampai CG-05-04 ditutup, pemeriksaan lanjutan masih menemukan relasi FK yang belum ditampilkan atau targetnya belum eksplisit pada Data Dictionary, terutama settlement/payment, refund/receivable, deposit/credit transfer, loyalty/partner ledger, inventory source allocation, attachment, backup/restore, tenant-local sync/licensing, dan relasi server subscription/license/announcement.

**Tindakan rekonsiliasi:**
- ERD 5.8 ditambah diagram relasi pelengkap yang dipisahkan antara LOCAL dan SERVER. Identitas fisik bernama partner_program_rules pada LOCAL dan SERVER diberi alias diagram berbeda agar tidak menimbulkan FK lintas database.
- Data Dictionary mendapat suplemen target FK, kardinalitas, nullability, FK berperan ganda, dan daftar ID eksternal/non-FK.
- Relasi sumber D7 financial_transactions dibatasi 0..1 posting untuk masing-masing dari tujuh jenis sumber.
- Relasi G23 restore_jobs.backup_job_id dikoreksi menjadi BACKUP_JOBS → RESTORE_JOBS; relasi F23 expense_id opsional ditampilkan ke EXPENSES.
- H2–H6 tenant-local licensing/sync diberi relasi businesses; seluruh 178 identitas fisik dipetakan pada ERD.

**Verifikasi:** 178 identitas inventory dibandingkan dengan entitas ERD: 178 cocok, 0 missing, 0 extra. Empat belas blok Mermaid diperiksa; tidak ada blok yang mencampur tipe diagram. Crosswalk Data Dictionary dan edge ERD untuk relasi pelengkap diperiksa ulang dari GitHub. CG-05-05 RESOLVED pada tingkat spesifikasi dokumentasi.

### Batas audit dan status

- CG-05-01 sampai CG-05-04: RESOLVED melalui DEC-086–089.
- CG-05-05: RESOLVED — cakupan 178/178 identitas, relasi, target FK, kardinalitas, dan nullability telah direkonsiliasi pada dokumen.
- Hasil parsing diagram adalah pemeriksaan cakupan; bukan bukti validitas FK fisik atau DDL.
- Langkah 4 COMPLETE dan CG-05 PASS pada tingkat spesifikasi dokumentasi; belum TECH-VERIFIED.
- Tidak ada perubahan DDL, Entity, DAO, schema server, migration, atau kode.


## 2026-12-10 — Penyelesaian CG-05-03: integritas pasangan order dan item

- Persetujuan pengguna dicatat sebagai DEC-088 (APPROVED-USER).
- Data Dictionary B11 menambahkan candidate key `UNIQUE (business_id, order_id, id)`; C3/C4/C7/C10/C12/C13/C15 menggunakan composite FK `(business_id, order_id, order_item_id)` → `order_items(business_id, order_id, id)`. Kedua kolom dipertahankan.
- C13 `order_item_id` tetap nullable untuk insiden tingkat seluruh order; jika non-NULL, pasangan order/item harus cocok.
- ERD 5.3 menegaskan aturan pasangan dan tenant scope.
- Hasil: CG-05-03 RESOLVED. CG-05-04 tetap OPEN/FAIL; CG-05 dan Langkah 4 tetap IN PROGRESS. Tidak ada DDL, Entity, DAO, schema server, migration, atau kode yang dibuat/diubah; tidak ada build/test dijalankan.


## 2026-12-10 — Rekonsiliasi cakupan relasi CG-05-04 (parsial)

- ERD Bagian 5.1–5.8 diperluas agar seluruh 24 identitas yang sebelumnya hanya muncul pada inventaris memiliki relasi domain yang ditampilkan.
- Data Dictionary mendapat suplemen target FK dan kardinalitas untuk relasi yang sebelumnya ditulis generik atau belum ditampilkan pada ERD.
- Ditemukan konflik dua arah nullable antara E26 `promotion_communications.communication_log_id` dan G13 `communication_logs.promotion_communication_id`. Rekomendasi kanonis adalah mempertahankan G13 FK ke E26 dan menghapus E26 FK balik; menunggu persetujuan pengguna.
- CG-05-04 tetap PARTIAL/OPEN; CG-05 dan Langkah 4 tetap IN PROGRESS. Tidak ada DDL, Entity, DAO, migration, atau kode diubah.


## 13. Hasil Langkah 5 — Audit Dependensi dan Kesiapan Pengujian (pembaruan 10 Desember 2026)

**Status Langkah 5: COMPLETE — PASS untuk deliverable audit dependency dan kesiapan pengujian.** Gap CI dan ekspor Room schema v5 telah ditutup melalui workflow yang merged ke `main` dan PR run yang lulus. Status PASS ini bukan sertifikasi release. Uji fisik M0/M1 tetap menjadi acceptance execution; test operasional B–H dibuat bersama implementasi domain masing-masing.

### 13.1 Dependency audit

- Urutan M0 → M1 → M2 → M3 → M4 → M5 → M6 dipetakan pada Roadmap. Ketergantungan penting: root `businesses` sebelum `users`; `users` sebelum permissions/session; customer dan service/catalog sebelum orders/order_items; orders/order_items sebelum produksi/QC/handover dan finance; payment base sebelum sub-slice keuangan lanjutan; local DB + attachment sebelum backup/restore.
- Server/H/sync bukan dependency global untuk MVP lokal offline-first. DEC-058/OPEN-06/OPEN-07 hanya memblokir backend dan sync.
- DEC-OPEN-01/11 telah ditutup melalui DEC-092/093; M4 tetap memerlukan implementasi dan acceptance test. DEC-OPEN-04/05 membatasi inventory costing/unit; DEC-OPEN-08/09 membatasi keamanan backup/retensi dan release luas.

### 13.2 Bukti test dan CI terkini

| Pemeriksaan | Bukti | Status |
|---|---|---|
| Unit test source | 16 file / 148 deklarasi `@Test`, fokus A/security/app shell | SOURCE AVAILABLE; bukan bukti cakupan semua domain |
| Unit test execution | PR #1 run `48553670659`, commit `aac17304c737da49c5c19b3e668be31521489df3`; langkah `:app:testDebugUnitTest` SUCCESS | PASS pada tree PR tersebut |
| Debug build | Run yang sama, `:app:assembleDebug` SUCCESS dan APK artifact terunggah | PASS pada tree PR tersebut |
| Room schema v5 | Langkah validasi menemukan tepat satu export dengan `database.version=5`; schema artifact terunggah | PASS pada tree PR tersebut |
| Workflow automation | Workflow sudah masuk `main` melalui merge commit `f5fd69c52138cf5fe1b6ee33b350111a75f69757`; trigger push main, fix/**, feature/**, pull_request ke main, dan workflow_dispatch | COMPLETE |
| CI pasca-merge main | Run `48556257411` pada HEAD dokumentasi `d310d4a766039414ac37b8b0c1c118ef455e35e0` terpicu otomatis | IN PROGRESS saat pembaruan ini |
| Instrumentation/device | Tidak ada `app/src/androidTest` dan belum ada checklist/log uji perangkat fisik yang terlampir | NOT VERIFIED |
| Test operasional B–H | Belum ada test source operasional B–H pada source tree yang diaudit | NOT READY; dibuat mengikuti implementasi milestone, bukan dipaksakan sebelum domain dibangun |

### 13.3 Temuan terbuka

1. Uji perangkat Android fisik untuk M0/M1 belum memiliki bukti checklist/log terverifikasi.
2. Belum ada instrumentation/connected-device suite.
3. Test operasional B–H belum tersedia; requirement/TC ID tetap acceptance plan sampai implementasi tiap milestone tersedia.
4. M2–M6 tetap NOT READY karena dependency slice dan implementasi domainnya belum tersedia; ini bukan alasan membuat test palsu atau mengklaim domain tersebut gagal.
5. Scope M1-02 telah disahkan melalui DEC-090; UI pengelolaan pegawai dasar dan forced PIN change termasuk M1-02, sedangkan UI login umum di luar cakupan.
6. TC-SYNC-001 tetap untuk milestone H/sync dan bukan acceptance M6 local backup.

### 13.4 Putusan

- **Dependency map:** COMPLETE pada tingkat sequencing dan classification; keputusan yang masih OPEN/DEFERRED telah dipetakan ke milestone pemiliknya.
- **CI dan schema export v5:** gap audit ditutup melalui PR #1 yang telah merged. PR run membuktikan unit test, debug build, dan validasi export v5 lulus pada tree PR. Run otomatis pasca-merge pada `main` masih pending saat pencatatan ini.
- **Klasifikasi readiness per milestone:** M0/M1 PARTIAL sampai acceptance perangkat fisik dijalankan; M2–M6 NOT READY sampai dependency dan test operasional slice terkait tersedia. Ini adalah status kesiapan milestone, bukan kegagalan deliverable audit Langkah 5.
- **Langkah 5: COMPLETE — PASS.** Deliverable audit telah lengkap: dependency sequencing, test governance, bukti CI/schema, serta batas dan blocker per milestone terdokumentasi. Tidak ada klaim bahwa uji fisik M0/M1 atau acceptance domain B–H sudah lulus.
- **Consistency gate keseluruhan:** tetap IN PROGRESS. Langkah 4 COMPLETE; Langkah 6 belum dijalankan. Tidak ada DDL, Entity, DAO, schema server, migration, atau kode aplikasi yang diubah dalam pekerjaan audit ini; perubahan kode hanya workflow CI.

Bukti: PR https://github.com/nizamkhadijah-ind/Laundry-management-android/pull/1, run https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/48553670659, dan run terbaru https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/48556257411.


## 14. Langkah 6 — Final Consistency Gate (10 Desember 2026)

**Status pekerjaan Langkah 6: COMPLETE — final review dan adjudication selesai.**
**Putusan consistency gate keseluruhan: NOT PASSED / BLOCKED FOR SCHEMA FREEZE DAN IMPLEMENTASI DATABASE LINTAS DOMAIN.**
Putusan ini bukan kegagalan seluruh dokumen. Audit dokumentasi konseptual telah menutup identitas dan relasi, tetapi kontrak fisik, keputusan yang masih OPEN, serta bukti teknis belum memenuhi kriteria PASS pada Bagian 7.

### 14.1 Snapshot final yang diverifikasi

- Repository: `nizamkhadijah-ind/Laundry-management-android`, branch `main`.
- HEAD awal final review: `1a11edd431ae10396f6b906468f9fe864e1753d0`. Pembaruan status Langkah 6/Change Log setelah review tercatat pada commit lanjutan di branch `main`.
- CI pada HEAD tersebut: [run 48556510123](https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/48556510123) — **SUCCESS**.
- PR #1 workflow automation merged; PR run [48553670659](https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/48553670659) juga SUCCESS untuk unit test, debug build, dan schema export v5.
- Baseline identitas aktif: **178 identitas fisik = 146 LOCAL + 32 SERVER; 177 nama berbeda**. `app_update_records` tetap kandidat di luar baseline.
- Tidak ada perubahan DDL, Room Entity/DAO, schema server, atau migration pada Langkah 6.

### 14.2 Putusan 17 pemeriksaan silang

| ID | Pemeriksaan | Putusan final | Alasan / batas |
|---|---|---|---|
| CG-01 | Decision Register ↔ Project Baseline | PASS WITH SCOPE NOTE | DEC-090 dan keputusan ownership terbaru terdaftar; keputusan OPEN/DEFERRED tetap batas, bukan approved. |
| CG-02 | Decision Register ↔ Master Table Inventory | PASS | Ownership/identitas 178 sesuai DEC-075/085 dan DEC-OPEN-14/15 yang disahkan. |
| CG-03 | Inventory ↔ ERD Induk | PASS | 178/178 identitas, tanpa missing/extra pada audit Langkah 3. |
| CG-04 | Inventory ↔ Data Dictionary | PASS | 178/178 identitas; A8–A10 legacy pointer, bukan identitas fisik tambahan. |
| CG-05 | ERD ↔ Data Dictionary | PASS — SPECIFICATION LEVEL | CG-05-01–05 resolved; relasi, target FK, cardinality dan nullability dipetakan. Bukan TECH-VERIFIED. |
| CG-06 | Data Dictionary ↔ Physical Specification | PARTIAL / OPEN | Tipe fisik, seluruh PK/FK komposit, UNIQUE/CHECK, index, referential action dan migration belum diverifikasi tabel per tabel. |
| CG-07 | Decision Register ↔ Business Rules | PARTIAL | R-FIN-07 dan aturan inti direpresentasikan; belum seluruh keputusan/aturan memiliki crosswalk eksplisit. |
| CG-08 | Business Rules ↔ Data Dictionary/ERD | PARTIAL / OPEN | Invarian dipetakan konseptual; atomicity, idempotency, ledger, reversal dan constraint perlu verifikasi per domain. |
| CG-09 | Physical Specification ↔ Constraint Audit | PARTIAL / NOT TECH-VERIFIED | Constraint audit A–H adalah baseline temuan; belum ada bukti DDL/runtime menyeluruh. |
| CG-10 | API Sync ↔ Architecture ↔ Inventory | BLOCKED BY INTENTIONAL DEFERRED DECISIONS | Backend, PostgreSQL final, auth, endpoint/payload dan conflict policy belum diputuskan; tidak memblokir MVP lokal yang tidak memerlukan server. |
| CG-11 | Security ↔ Architecture ↔ Physical Specification | PARTIAL / OPEN | Tenant/authorization konsisten; enkripsi DB, parameter KDF/lockout, backup encryption, key recovery dan retensi belum final. |
| CG-12 | Test Strategy ↔ Business Rules/Physical Specification | PARTIAL | Traceability tersedia; CI unit/build/schema lulus pada HEAD. Test fisik M0/M1 dan test operasional B–H belum terbukti. |
| CG-13 | Verification Matrix ↔ seluruh dokumen kanonis | PASS WITH EXCEPTIONS | Status spesifikasi, implementasi, readiness dan technical verification dipisahkan; pembaruan Langkah 6 menjadi status final terkini. |
| CG-14 | Risk Register ↔ Decision Register/Verification Matrix | PASS WITH OPEN RISKS | R-TEST-01 ditutup berdasarkan CI SUCCESS; R-TEST-02 tetap PARTIAL untuk device/domain tests. Keputusan OPEN dan risiko teknis lainnya tetap tercatat, bukan disembunyikan.
| CG-15 | Roadmap ↔ dependency ERD/MVP | PASS WITH SCOPE NOTE | Urutan dependency dan DEC-090 konsisten; status M0/M1 harus mencerminkan CI terbaru dan bukti device yang belum ada. |
| CG-16 | Change Log ↔ seluruh hasil perubahan | PASS WITH SCOPE NOTE | Perubahan Langkah 6 dan bukti CI dicatat pada Change Log; setiap perubahan berikutnya tetap wajib menambah jejak commit dan dampak.
| CG-17 | Supporting/legacy ↔ dokumen kanonis | PARTIAL | ERD/Inventory lama berlabel historis; Group A adalah snapshot pendukung non-kanonis (bukan mirror lengkap); banner Inventory diperbarui agar merujuk baseline kanonis 178. Lihat DOC-024 §CG-17. |

### 14.3 Isu yang menghalangi PASS keseluruhan

1. **Schema/constraint freeze belum layak.** Spesifikasi fisik 178 identitas belum TECH-VERIFIED per tabel; PK/FK, tenant composite FK, UNIQUE/CHECK, index, referential action, atomicity, idempotency dan migration perlu dibuktikan saat tiap slice dibangun.
2. **Keputusan OPEN yang mengikat slice belum ditutup:** DEC-OPEN-04/05 untuk inventory Domain F; DEC-OPEN-08/09 untuk backup, enkripsi dan retensi; DEC-058/OPEN-06/07 untuk backend/H/sync. DEC-OPEN-01/11 telah ditutup melalui DEC-092/093; implementasi M4 tetap harus diuji.
3. **Security/recovery belum final:** enkripsi DB/backup, key recovery, parameter PIN lockout/KDF, dan retensi belum cukup untuk release backup/recovery aman.
4. **Bukti acceptance perangkat belum ada:** M0/M1 belum memiliki checklist/log uji Android fisik terverifikasi di repository.
5. **Domain B–H belum diimplementasikan/tested menyeluruh.** Test operasional dibuat per slice; jangan membuat test dummy sebelum domain tersedia.

### 14.4 Keputusan final dan batas otorisasi

- **Langkah 6: COMPLETE** — final consistency review, klasifikasi 17 pasangan, pencatatan blocker dan putusan gate selesai.
- **Consistency gate dokumentasi identitas/relasi: PASS** pada CG-02–CG-05 yang telah diselesaikan; keputusan/relasi approved tidak dibuka ulang tanpa bukti konflik baru.
- **Consistency gate keseluruhan: NOT PASSED / BLOCKED** karena CG-06–CG-12 belum memenuhi kriteria PASS penuh. CG-14 dan CG-16 kini terdokumentasi; risiko OPEN tidak disamakan dengan konflik dokumentasi. CG-10 adalah deferred scope backend, bukan blocker semua pekerjaan lokal.
- **Schema freeze / DDL / migration lintas domain: NOT AUTHORIZED** oleh hasil final ini. Perbaikan dokumen dan implementasi slice lokal yang kontraknya cukup boleh dilanjutkan bertahap, dengan TECH-VERIFY sebelum migration.
- **MVP lokal tidak otomatis diblokir seluruhnya:** hanya slice yang dependency, keputusan dan kontrak fisiknya cukup yang dapat diproses; jangan mengimplementasikan keputusan OPEN sebagai asumsi.
- **Tidak ada keputusan produk baru** yang dibuat oleh audit ini. Tidak ada DDL, Entity, DAO, schema server, migration, atau source aplikasi yang diubah.

### 14.5 Exit criteria untuk gate teknis per slice

Sebelum DDL/migration per slice: (a) keputusan terkait tidak OPEN; (b) DD/ERD/Physical Spec/Business Rules konsisten pada tabel dan kolom yang disentuh; (c) PK/FK tenant-aware, UNIQUE/CHECK/index/delete action ditetapkan; (d) transaksi, idempotency, reversal dan audit ditentukan; (e) test case expected result tersedia; (f) migration/schema test lulus; (g) APK dan acceptance perangkat dicatat. Backend/H/sync mengikuti gate terpisah setelah keputusan backend disahkan.



## 18. Rekonsiliasi dokumentasi Tahap 1 — 10 Desember 2026

**Status: COMPLETE — enam temuan inkonsistensi lintas dokumen telah ditangani pada tingkat dokumentasi.** Pekerjaan ini tidak mengubah keputusan produk yang telah disetujui dan tidak menyatakan DDL, implementasi, atau acceptance milestone lulus.

| Temuan audit | Rekonsiliasi | Status |
|---|---|---|
| Functional Specification menyebut konflik relasi B masih terbuka, padahal CG-05/Langkah 4 telah PASS pada tingkat spesifikasi. | DOC-004 diperbarui: relasi/cakupan tersebut resolved pada tingkat spesifikasi; TECH-VERIFY fisik tetap OPEN sesuai CG-06–CG-09. | RESOLVED — dokumentasi |
| System Architecture menyebut enam sumber `financial_transactions`, sedangkan DEC-081/084 menetapkan tujuh. | DOC-006 diperbarui dengan tujuh FK sumber eksplisit, termasuk `owner_funding_transaction_id` dari D22. | RESOLVED — dokumentasi |
| README menyebut Master Table Inventory belum final. | README diperbarui menjadi sumber kanonis identitas/ownership dengan baseline 178 identitas fisik (146 LOCAL + 32 SERVER), 177 nama berbeda; status verifikasi fisik dijelaskan terpisah. | RESOLVED — dokumentasi |
| Test Strategy masih mencatat run pasca-merge dalam status IN PROGRESS. | Snapshot diperbarui berdasarkan run push `48559088303` pada HEAD `3a38b0a28259faa99c400d377b4981a1b4eeda4c`, yang terverifikasi `completed / success`. | RESOLVED — bukti CI diperbarui |
| Roadmap M0 menyebut Light/Dark/System, sementara UI/UX menyatakan baseline tema terang. | Roadmap M0 kini memakai tema terang; Dark/System memerlukan keputusan eksplisit sebelum menjadi acceptance requirement. | RESOLVED — dokumentasi |
| DEC-090 mengecualikan login umum dari M1-02 tanpa titik spesifikasi berikutnya yang jelas. | Roadmap menandai M1-04 sebagai tahap yang wajib menetapkan alur login umum/pergantian pengguna sebelum implementasi sesi; tidak mengubah scope M1-02. | RESOLVED — penempatan spesifikasi; detail desain masih harus dibuat sebelum M1-04 |

**Batas tahap:** hanya rekonsiliasi dokumentasi dan pembaruan bukti CI. Tidak ada perubahan source aplikasi, DDL, Room Entity/DAO, schema server, migration, atau keputusan bisnis baru. Consistency Gate keseluruhan tetap NOT PASSED / BLOCKED untuk global schema freeze sampai temuan teknis dan keputusan terbuka yang tercantum pada Bagian 14 diselesaikan.


## 19. Tahap 2 — perincian spesifikasi fungsional A–H (10 Desember 2026)

**Status pekerjaan: COMPLETE untuk deliverable perincian DOC-004; bukan PASS untuk keseluruhan consistency gate.**

- DOC-004 kini menjelaskan kontrak umum lintas domain dan alur A–H, termasuk prasyarat, alur utama, validasi/penolakan, kegagalan/pemulihan, idempotency, offline, histori, serta batas akses.
- Business Rules dan Decision Register tetap menjadi rujukan invarian serta status keputusan. Semua DEC-OPEN yang memengaruhi perilaku tetap OPEN/DEFERRED; tidak diubah menjadi asumsi implementasi.
- Area yang masih memerlukan keputusan sebelum implementasi terkait: C (preset dan partial handover), E/G/H (paket, entitlement, rasio kredit/poin), F (valuasi dan konversi unit), A/G/H (enkripsi/retensi), serta H (backend/API/conflict policy).
- Perincian ini tidak menetapkan screen inventory/wireflow, tipe/kolom/constraint fisik, DDL, migration, maupun acceptance test yang telah dieksekusi.
- Tidak ada keputusan produk baru, perubahan baseline 178 identitas, DDL, Room Entity/DAO, schema server, migration, atau source aplikasi.

**Putusan:** Tahap 2 selesai pada tingkat spesifikasi fungsional yang diturunkan dari aturan/keputusan yang tersedia. Dokumen belum dinyatakan lengkap untuk seluruh pembangunan aplikasi: Tahap 3 UI/UX, NFR/security, verifikasi fisik database per slice, dan penutupan keputusan OPEN tetap diperlukan. Consistency Gate keseluruhan tetap NOT PASSED / BLOCKED untuk global schema freeze sesuai §14.


## 20. Tahap 3 — UI/UX dan Screen Inventory & Wireflow (10 Desember 2026)

**Status deliverable: COMPLETE pada tingkat inventaris layar, navigasi, wireflow, dan kontrak state UI.**

- DOC-017 ditambahkan dengan inventaris layar SCR-001–SCR-050 untuk M0–M6 dan SCR-101–SCR-113 untuk fitur lanjutan; cakupan tiap layar ditandai agar tidak dianggap seluruhnya bagian MVP aktif.
- Wireflow WF-01–WF-08 mencakup setup, pegawai/forced PIN, pelanggan/katalog, order, produksi/handover, pembayaran/nota, keuangan lanjutan, serta backup/restore/laporan.
- State loading/content/empty/validation error/operation error/offline/pending/permission/conflict/success/unsaved changes, perilaku form/list, HP/tablet, aksesibilitas dan privasi dirinci.
- DOC-011, README, dan Roadmap ditautkan ke DOC-017.
- Keputusan OPEN/DEFERRED tetap terbuka. Inventaris target bukan otorisasi membuat semua layar, bukan desain hi-fi, dan bukan bukti implementasi atau uji perangkat.
- Tidak ada keputusan produk baru, perubahan baseline 178 identitas, DDL, Room Entity/DAO, migration, atau source aplikasi.

**Putusan:** Tahap 3 selesai pada tingkat struktur/navigasi/wireflow. Desain visual rinci dan acceptance layar tetap diturunkan per milestone aktif. Consistency Gate global tetap NOT PASSED / BLOCKED untuk global schema freeze sesuai §14.

## 21. Tahap 4 — NFR, keamanan, privasi, dan backup (10 Desember 2026)

**Status deliverable dokumentasi: COMPLETE.** DOC-016 dibuat dan DOC-010 diperluas; ini bukan persetujuan atas keputusan keamanan yang masih OPEN dan bukan bukti implementasi/acceptance.

- DOC-016 memetakan requirement kualitas lintas milestone dengan label BASELINE, PROPOSED ENGINEERING CONTROL, TBD/NEEDS DECISION, dan NOT APPLICABLE YET.
- DOC-010 memperjelas kontrol PIN/sesi, tenant isolation, otorisasi, audit/log, penyimpanan/kunci, backup/restore, privasi/retensi, serta uji positif/negatif.
- Keputusan OPEN/DEFERRED tidak ditutup: parameter KDF/PIN lockout/recovery owner, enkripsi DB/backup, key recovery, retensi/penghapusan, target performa numerik, versi Android dan matriks printer tetap memerlukan keputusan/bukti.
- NFR performa tidak menetapkan angka rekaan; batas perangkat 4 GB RAM dipakai sebagai konteks arsitektur, sedangkan benchmark dan target numerik harus disepakati berdasarkan pengukuran.
- DOC-016 ditautkan dari README dan Roadmap; Change Log diperbarui.
- Tidak ada perubahan source aplikasi, DDL, Room Entity/DAO, schema server, migration, atau workflow CI.

**Putusan:** Tahap 4 selesai pada tingkat spesifikasi NFR/security. CG-11 tetap PARTIAL/OPEN sampai keputusan dan verifikasi teknis keamanan ditutup. CG-12 tetap PARTIAL sampai acceptance test dan bukti perangkat dijalankan. Consistency Gate keseluruhan tetap NOT PASSED / BLOCKED untuk global schema freeze sesuai §14.



## 22. Tahap 5 — audit spesifikasi fisik database per domain (10 Desember 2026)

**Status deliverable dokumentasi: COMPLETE. Status TECH-VERIFY: tidak ada domain yang dinyatakan selesai secara menyeluruh.** DOC-018 `DATABASE_PHYSICAL_AUDIT_STAGE5.md` merangkum bukti audit Domain A–H dan membedakan identity PASS dari specification PARTIAL serta DDL/migration OPEN.

- Baseline identitas tetap 178 (146 LOCAL + 32 SERVER), 177 nama berbeda; `app_update_records` tetap kandidat di luar baseline.
- A–G: identitas/ownership cocok pada audit dokumentasi; definisi fisik dan/atau constraint/DDL/migration masih PARTIAL/OPEN. Domain H: identitas/boundary cocok, sedangkan H-L07/H-L08 dan kontrak API/sync tetap OPEN.
- Domain A diprioritaskan sebagai kandidat slice pertama untuk M1, tetapi tidak seluruh A1–A11 otomatis siap. A6/A7 belum memiliki Room Entity/DAO/repository menurut catatan source audit; A11 belum termasuk audit fisik historis A1–A7.
- Composite FK tenant-aware, unique parent key, UNIQUE/CHECK, index, referential action, atomicity, idempotency, reversal, audit, migration, dan negative tests harus dibuktikan per slice.
- Tidak ada DDL, Room Entity/DAO, server schema, migration, source aplikasi, atau workflow CI yang diubah.

**Putusan:** Tahap 5 selesai pada tingkat audit dokumentasi dan urutan TECH-VERIFY. Global schema freeze tetap **NOT PASSED / BLOCKED**. DOC-018 tidak mengotorisasi implementasi database global atau penutupan keputusan OPEN/DEFERRED.


## 23. Tahap 6 — audit akhir kelengkapan dan konsistensi dokumentasi (10 Desember 2026)

**Status deliverable Tahap 6: COMPLETE untuk audit akhir dan koreksi dokumentasi. Status kelengkapan proyek: BASELINE TERSTRUKTUR, BELUM LENGKAP UNTUK SELURUH IMPLEMENTASI.** Hasil rinci tercatat pada DOC-019 `FINAL_DOCUMENTATION_AUDIT_STAGE6.md`.

- Collision ID diselesaikan: Decision Register DOC-013; Test Strategy DOC-012; Change Log DOC-014; Risk Register DOC-015; Screen Inventory DOC-017; NFR DOC-016; Physical DB Audit Tahap 5 DOC-018; audit akhir ini DOC-019. DOC-010 dan DOC-011 tetap.
- Satu duplikasi blok gerbang spesifikasi fisik database di Roadmap dihapus; hanya satu blok aktif yang dipertahankan.
- README, Roadmap, Security, Change Log, dan Consistency Gate diperbarui agar rujukan aktif menggunakan ID kanonis.
- Run historis 48559088303 pada commit 3a38b0a28259faa99c400d377b4981a1b4eeda4c tetap SUCCESS. Run terbaru setelah merge PR #6: 48569488772 pada commit 56eacca6fa8c45e3cf2439e49f4b2bc38f12fd13, status `in_progress` saat diperiksa; belum ada klaim PASS.
- Keputusan OPEN/DEFERRED, bukti uji perangkat, TECH-VERIFY per slice, dan gate backend/H tetap belum selesai.
- Tidak ada source aplikasi, DDL, Entity/DAO, server schema, migration, atau keputusan produk baru.

**Putusan:** Tahap 6 COMPLETE sebagai audit dokumentasi. Consistency Gate keseluruhan tetap **NOT PASSED / BLOCKED** untuk global schema freeze dan implementasi lintas domain. Kelengkapan dokumen tidak sama dengan implementasi, test, atau release approval.


**Addendum status CI:** run push `48569488772` pada commit merge PR #6 `56eacca6fa8c45e3cf2439e49f4b2bc38f12fd13` telah selesai `completed / success`. Snapshot `in_progress` di atas adalah status saat audit awal, bukan status final. Kelulusan CI tidak mengubah putusan global schema freeze atau acceptance perangkat.


## 24. Tahap 2–3 — pemilihan dan audit slice M1-02 (10 Desember 2026)

**Status Tahap 2:** COMPLETE — M1-02 dipilih sebagai slice audit aktif berdasarkan DEC-090 dan Roadmap. Tidak ada keputusan produk baru. Rujukan: DOC-020 `M1_02_SLICE_SELECTION_STAGE2.md`.

**Status Tahap 3:** COMPLETE sebagai audit awal source dan dependency map; **M1-02 readiness NOT PASS / BLOCKED** untuk Tahap 4–5. Rujukan: DOC-021 `M1_02_DATABASE_DEPENDENCY_AUDIT_STAGE3.md`.

Temuan utama:
1. Source `main` sudah memiliki UserEntity/DAO/repository, layar daftar/buat/nonaktifkan pegawai, forced PIN change, migration Room 4→5, dan test terkait. Ini bukan bukti semua acceptance terpenuhi.
2. Edit data pegawai dan reset PIN oleh OWNER tercantum pada scope/acceptance, tetapi belum ditemukan pada interface repository, ViewModel, atau layar yang diperiksa.
3. Mutasi M1-02 memakai `user_sessions` dan `registered_devices`; Roadmap menempatkan keduanya pada M1-04. Dependency sequencing harus diselaraskan tanpa memasukkan UI login umum ke M1-02.
4. Room version 5 dan migration 4→5 ada di source, tetapi schema snapshot v5 tidak ditemukan pada tree `main` yang diaudit (hanya schema 1–4). Catatan CI terdahulu menyebut artifact export v5; artifact dan snapshot repository perlu direkonsiliasi.
5. CHECK SQL untuk enum role/status dan flag must_change_pin belum ditemukan pada deklarasi Entity/migration. Audit log akun juga belum memiliki implementasi Room dan perlu keputusan urutan terhadap M1-05.

Dependency map awal: `businesses`, `users`, `user_sessions`, `registered_devices`; `user_permissions` tetap M1-03; `audit_logs` adalah dependency terbuka. Tidak ada DDL, Entity, DAO, migration, atau source aplikasi yang diubah dalam Tahap 2–3.

**Putusan:** tidak ada tabel yang dinyatakan TECH-VERIFIED; tidak ada otorisasi implementasi M1-02 atau global schema freeze. Tahap 4 harus menutup temuan bisnis/urutan dependency; Tahap 5 harus menyelesaikan kontrak fisik dan bukti teknis.


## 25. Tahap 4 — penutupan keputusan M1-02 (10 Desember 2026)

**Status Tahap 4: COMPLETE — keputusan bisnis dan dependency sequencing disetujui pengguna; rujukan DOC-022 dan DEC-091.**

- Edit pegawai hanya `display_name` dan `phone`; field identitas, tenant, role, PIN/security, status, dan timestamp terlindungi.
- Reset PIN OWNER: PIN sementara acak kriptografis, simpan hash+salt saja, set forced PIN change, tampilkan sekali, dan cabut sesi aktif pegawai dalam transaksi yang sama.
- `user_sessions` dan `registered_devices` adalah dependency teknis minimum M1-02; UI login umum tetap M1-04. `audit_logs` menjadi dependency minimum untuk create/edit/deactivate/reset PIN; keseluruhan sistem audit M1-05 tidak dipindahkan.
- Database wajib enforce enum `role` (OWNER/EMPLOYEE), `status` (ACTIVE/INACTIVE), dan boolean `must_change_pin` (0/1). Metode Room/SQLite, migration, dan negative tests belum TECH-VERIFIED.
- Schema export Room v5 masih OPEN untuk rekonsiliasi artifact CI dan snapshot yang dilacak Git.

**Putusan:** keputusan Tahap 4 tertutup. M1-02 tetap **NOT PASS / BLOCKED** sampai Tahap 5 memverifikasi kontrak fisik, transaksi, constraint, migration/schema export, dan bukti test. Global schema freeze tetap NOT PASSED; tidak ada source/DDL/migration yang diubah.


## 26. Tahap 5 — TECH-VERIFY M1-02 (10 Desember 2026)

Rujukan DOC-023 `M1_02_TECH_VERIFY_STAGE5.md`. Tahap 5 COMPLETE sebagai audit/specification; bukan PASS implementasi.

- Room v5 mengandung `businesses`, `users`, `user_permissions`, `registered_devices`, `user_sessions`, `business_security_settings`. Composite FK tenant-aware pada `user_sessions` diverifikasi dari Entity.
- Schema export CI run `48573552508` (commit `a353a10...`) artifact `16418826737` berisi `5.json`; file belum dilacak permanen pada `app/schemas`.
- `audit_logs` ada pada Data Dictionary A6, tetapi belum ada Room Entity/DAO. `users.role`, `users.status`, `users.must_change_pin` belum memiliki DB enforcement.
- Create employee/deactivate sudah ada; deactivate + session end berjalan dalam transaksi tetapi tanpa audit. Edit pegawai dan owner reset PIN belum ditemukan.
- Test source migration v4→v5/default flag ada; audit tidak menjalankan Gradle tests atau APK/device tests. Latest PR workflow ketika audit ditulis masih berjalan.

**Slice M1-02: NOT PASS / BLOCKED** sampai audit_logs, edit/reset, DB constraints, schema snapshot tracked, dan test bukti selesai. Global schema freeze tetap NOT PASSED.


## 27. Langkah 7 — Audit Konsistensi CG-06 sampai CG-17 (10 Desember 2026)

**Status audit: COMPLETE — seluruh 12 pasangan CG-06–CG-17 telah diperiksa, termasuk CG-10.** Hasil rinci: DOC-024, CONSISTENCY_AUDIT_CG06_CG17.md.

- CG-06 PARTIAL/OPEN; CG-07 PARTIAL; CG-08 PARTIAL/OPEN; CG-09 PARTIAL/OPEN.
- CG-10 BLOCKED — AUDIT COMPLETE: batas LOCAL/SERVER, source of truth, ownership E/H, offline-first dan idempotency konsisten pada tingkat arsitektur. Backend, autentikasi pusat, endpoint/payload, conflict policy dan deployment tetap deferred.
- CG-11 PARTIAL/OPEN; CG-12 PARTIAL; CG-13 PARTIAL; CG-14 PARTIAL; CG-15 PARTIAL; CG-16 PARTIAL; CG-17 PARTIAL.
- Wording Android Keystore pada System Architecture dikoreksi agar tidak menyatakan keputusan/lifecycle yang belum disahkan.
- DATA_DICTIONARY_GROUP_A ditegaskan sebagai snapshot pendukung non-kanonis, bukan mirror yang dijamin identik dengan Data Dictionary Final.
- Roadmap diperjelas tentang dependency session/device M1-02 versus kepemilikan lifecycle/login penuh M1-04.
- Change Log diperbarui untuk merge PR #8 dan audit ini.
- Tidak ada keputusan produk baru, DDL, Entity/DAO, schema server, migration, atau source aplikasi yang dibuat/diubah.
- Global schema freeze tetap NOT PASSED / BLOCKED. CG-10 tidak memblokir MVP lokal yang tidak memerlukan server.



### Addendum Tahap 3 — status keputusan bisnis

DEC-OPEN-01 dan DEC-OPEN-11 berstatus RESOLVED melalui DEC-092 dan DEC-093. Penutupan ini menghilangkan blocker keputusan bisnis M4, tetapi tidak mengubah status implementasi, schema freeze, atau acceptance. M4 tetap NOT READY sampai source, unit/integration tests, dan uji perangkat yang relevan tersedia serta lulus.


## 23. Tahap 4 — finalisasi spesifikasi fisik database per domain (10 Desember 2026)

**Status pekerjaan: IN PROGRESS / PARTIAL.** DOC-026 `STAGE4_PHYSICAL_DATABASE_FINALIZATION.md` memulai finalisasi spesifikasi fisik pada dependency Domain A untuk slice M1-02. Tahap ini membedakan definisi spesifikasi dari TECH-VERIFY dan implementasi.

- Koreksi baseline Domain A: 8 tabel LOCAL aktif (A1–A7 dan A11); A8–A10 adalah legacy pointer G1–G3. Audit historis DDL 7 tabel hanya meliputi A1–A7.
- Dependency M1-02 dikunci pada `businesses`, `users`, `registered_devices`, `user_sessions`, `business_security_settings`, dan `audit_logs`. `user_permissions` tetap M1-03; `onboarding_progress` tetap M1-06.
- Kontrak fisik A6 `audit_logs`, CHECK/trigger users, FK tenant, index query-backed, atomic audit, serta urutan pemulihan schema v5 dan migration v5→v6 dirinci sebagai persyaratan/kandidat teknis.
- Domain B–H belum difinalisasi satu per satu. Status identitas PASS tidak diubah menjadi schema PASS. Global schema freeze tetap NOT PASSED / BLOCKED.
- Tidak ada DDL, Room Entity/DAO, schema server, migration, source aplikasi, build, atau test yang dibuat/dijalankan.


### Addendum — Domain A physical specification (DOC-027)

Domain A (8 LOCAL) kini memiliki spesifikasi fisik terperinci melalui DOC-027. Status definisi kolom/constraint naik menjadi SPECIFICATION-RESOLVED untuk review, tetapi implementasi/runtime tetap PARTIAL/OPEN. Gap utama: A6/A7 belum memiliki Room Entity/DAO, validasi DB users role/status/must_change_pin belum tersedia, dan schema Room v5 belum tracked. Jangan mengubah status schema freeze atau menyatakan Domain A TECH-VERIFIED.


## 25. Finalisasi spesifikasi fisik A–H — DOC-027–035 (10 Desember 2026)

Dokumen spesifikasi fisik kandidat A–H tersedia untuk review (DOC-027 sampai DOC-034), dan cross-domain audit DOC-035 telah dibuat. Status ini tidak mengubah PASS identitas/ownership menjadi PASS schema.

- Domain C–H masing-masing memiliki kontrak kandidat PK/FK, UNIQUE/CHECK, index, referential actions, transaksi dan acceptance.
- Domain D count dikoreksi menjadi 26 identitas LOCAL; Domain H boundary menjadi 8 LOCAL + 30 SERVER.
- Domain F klasifikasi MVP Lanjutan diselaraskan dengan Master Inventory; DEC-OPEN-04/05 tetap terbuka.
- H server engine/API/auth/signature tetap deferred/open; H34/H35/H36 perlu keputusan fisik.
- DEC-OPEN-08/09 backup encryption/key recovery/retention tetap open.
- Candidate keys C3/C7/C11 dan source-combination D16/D19 telah disahkan pada DEC-107/108; bukti Room/runtime tetap OPEN.

**Gate status: NOT PASSED / BLOCKED untuk global schema freeze.** Tidak ada domain yang dinyatakan TECH-VERIFIED. DDL, Room schema, server migration, executable constraint tests, migration tests dan Android physical tests belum dilakukan sebagai bagian DOC-029–035.

## Pembaruan finalisasi teknis A–H — DOC-036 (11 Desember 2026)

DOC-036 dan DEC-107–115 menutup keputusan fisik yang dapat ditetapkan sekarang. Status pasangan consistency gate setelah finalisasi desain:

| Gate | Status desain | Bukti implementasi |
|---|---|---|
| Candidate keys C3/C7/C11 dan source C15 | RESOLVED | TECH-VERIFY OPEN |
| Source mapping D16/D19 dan transfer pair | RESOLVED | TECH-VERIFY OPEN |
| Redemption lifecycle E | RESOLVED | TECH-VERIFY OPEN |
| F3 movement sequence/F13 stocktake watermark | RESOLVED | TECH-VERIFY OPEN |
| G3 numbering/G6 source whitelist/G14 storage semantics | RESOLVED | TECH-VERIFY OPEN |
| H-L01–H-L08 local sync contract | RESOLVED | TECH-VERIFY OPEN |
| H34/H35/H36 server contract | REQUIREMENTS RESOLVED | DDL BLOCKED BY backend/API/auth |
| H22 invoice item snapshot/tax/discount fields | OPEN | Server DDL BLOCKED |
| Backup encryption/key recovery/retention | OPEN | BLOCKED BY DEC-OPEN-08/09 |
| Inventory costing/unit conversion | OPEN/DEFERRED | BLOCKED BY DEC-OPEN-04/05 |

**Putusan:** DOC-036 menutup technical decision gate pada tingkat spesifikasi, bukan keseluruhan consistency gate. CG-06/08/09/11/12 tetap memerlukan crosswalk tabel, executable schema, migration, test, dan bukti perangkat. CG-10 server tetap deferred dan tidak memblokir MVP lokal offline-first. Global schema freeze: **BLOCKED**.

## Implementasi database lokal A/B/C/D/G — DOC-037–040 (11 Desember 2026)

| Gate | Status desain/struktur | Bukti yang masih dibutuhkan |
|---|---|---|
| Domain A | 8 tabel target; SQLite structural validation PASS | v5 schema export, migration rebuild, Room validation |
| Domain B | 15 tabel target; SQLite structural validation PASS | Room Entity/DAO, normalizer, idempotency/aggregate tests |
| Domain C | 15 tabel target; SQLite structural validation PASS | Room Entity/DAO, workflow/QC/handover concurrency |
| Domain D | 25 tabel target; SQLite structural validation PASS | Room migration, ledger posting/atomicity/concurrency; D20 deferred |
| Domain G | 23 tabel target; SQLite structural validation PASS | Room migration, backup/restore tests; G18/G19 deferred |

Validasi desktop SQLite 3.46.1: 86 tables, 141 indexes, 181 triggers, foreign_key_check=0, selected behavioral smoke tests PASS. Ini hanya bukti awal struktur, bukan Room/Android TECH-VERIFY. Migration, schema export Room v6–v10, CI database tests, dan device tests tetap OPEN. Global schema freeze tetap BLOCKED.

## Addendum gate M1-05/M1-06 dan rekonsiliasi timestamp — 11 Desember 2026

Snapshot source: `main` HEAD `1fe013adf89b21c565131cbe56b93902e0b04aa9`.

- A7/DEC-121: COMPLETED dan SKIPPED wajib `completed_at`; NOT_STARTED/IN_PROGRESS wajib NULL. Pada SKIPPED, nilai tersebut adalah waktu skip, bukan bukti langkah selesai. Tidak ada `skipped_at`.
- C3/DEC-123: COMPLETED dan SKIPPED wajib `completed_at` sebagai waktu terminal; PENDING/IN_PROGRESS wajib NULL. SKIPPED tidak dianggap COMPLETED, tidak dihitung untuk handover, dan terminal. C4 mencatat event SKIPPED secara append-only; perubahan C3+C4 atomik.
- M1-05: source A6, migration v5→v6, trigger, integrasi audit, dan test source sudah ada. CI #189 SUCCESS pada commit `9206c4879c714f7a5c77e942700b650fbe3a9672` untuk unit tests, assembleDebug, Room schema v6 check, dan upload APK/schema artifacts. Schema v6 belum terlacak di Git; parity fresh-vs-upgrade, migration/rollback acceptance, dan uji fisik A6/upgrade belum dibuktikan. #188 CANCELLED; #187 SUCCESS hanya parent v5. Gate tetap **NOT PASS / BLOCKED**.
- M1-06: DOC-043 selesai sebagai spesifikasi; A7 Entity/DAO dasar sudah ada, tetapi repository/use case/UI progress belum ditemukan. Gate **NOT IMPLEMENTED / NOT PASS**.

Koreksi workflow schema check menjadi versi 6 berada pada branch PR dokumentasi/CI ini. Hasil CI baru hanya boleh dicatat setelah PR run benar-benar selesai; tidak ada status PASS yang diasumsikan dari perubahan workflow.
