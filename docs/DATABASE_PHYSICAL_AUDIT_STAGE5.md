# Audit Spesifikasi Fisik Database per Domain — Tahap 5 (DOC-018)

**Tanggal:** 10 Desember 2026  
**Status deliverable:** COMPLETE untuk audit dokumentasi dan penetapan urutan TECH-VERIFY.  
**Status schema global:** NOT PASSED / BLOCKED. Dokumen ini bukan persetujuan global schema freeze dan bukan DDL siap migrasi.

## 1. Tujuan dan batas audit

Tahap 5 memeriksa kesiapan spesifikasi fisik database per domain dengan membedakan:
- **Identity PASS:** identitas, ownership, dan lokasi LOCAL/SERVER cocok.
- **Specification PARTIAL:** definisi atribut/relasi/aturan tersedia, tetapi belum seluruhnya terbukti lengkap dan konsisten pada tingkat kolom.
- **DDL/TECH-VERIFY OPEN:** belum ada bukti DDL final yang dapat dieksekusi, constraints/index/referential actions teruji, migration, dan runtime test lengkap.

Audit menggunakan Master Table Inventory, ERD Induk Final, Data Dictionary Final, Database Physical Specification, Business Rules, Decision Register, Roadmap, serta catatan audit domain yang sudah ada. Status di bawah adalah sintesis bukti dokumentasi yang tercatat; bukan klaim bahwa seluruh 178 tabel telah diuji ulang secara independen.

**Tidak termasuk:** membuat/mengubah DDL, Room Entity/DAO, server schema, migration, atau source aplikasi; menutup keputusan OPEN/DEFERRED; menetapkan PostgreSQL final; atau mengesahkan global schema freeze.

## 2. Baseline identitas

- 178 identitas fisik: 146 LOCAL + 32 SERVER.
- 177 nama tabel berbeda karena satu nama dapat mewakili identitas fisik terpisah di database LOCAL dan SERVER.
- `app_update_records` tetap kandidat dan tidak dihitung.
- A8–A10 merupakan legacy pointers ke G1–G3, bukan tabel fisik tambahan.
- Domain H LOCAL/SERVER dan Domain E LOCAL/SERVER tetap dipisahkan; tidak ada FK lintas database.

## 3. Hasil per domain

| Domain | Identitas/ownership | Definisi kolom | Relasi & constraint | DDL/migration | Catatan utama |
|---|---|---|---|---|---|
| A — Identitas & akses (8 LOCAL) | PASS pada rekonsiliasi identitas | SPECIFICATION-RESOLVED (DOC-027) | PARTIAL — source belum memenuhi seluruh constraint desain | OPEN | A1–A7 + A11; A6/A7 belum memiliki Room Entity/DAO; `users.role/status/must_change_pin` belum ditegakkan DB; Room v5 source tetapi schema 5.json belum tracked; fresh/upgrade/negative/concurrency TECH-VERIFY belum lengkap. |
| B — CRM, katalog, order (15 LOCAL) | PASS | PARTIAL | PARTIAL | OPEN | Definisi DD tersedia; konflik historis field harus diselesaikan terhadap sumber kanonis. Arsip hanya memuat empat blok CREATE TABLE parsial, bukan DDL lengkap 15 tabel. |
| C — Produksi, QC, handover (15 LOCAL) | PASS | PARTIAL | PARTIAL | OPEN | Relasi lintas B/C/D/E dan aturan snapshot, rework, handover, poin perlu dibuktikan melalui FK/constraint/transaksi. Index konseptual belum dibuktikan sebagai index fisik. |
| D — Keuangan (26 LOCAL) | PASS | PARTIAL | PARTIAL | OPEN | Settlement, tiga jenis alokasi, tujuh source FK financial_transactions, transfer ledger, approval, dan R-FIN-07 telah direkonsiliasi konseptual. Atomic posting, idempotency, reversal, constraint, dan rekonstruksi saldo belum TECH-VERIFIED. |
| E — Membership/loyalty/mitra (28: 26 LOCAL + 2 SERVER) | PASS | PARTIAL | PARTIAL | OPEN | Source of truth cache vs server sudah dipisahkan; tidak ada FK lintas DB. DDL lokal/server, aturan grant, ledger, dan sync belum diuji. |
| F — Persediaan/aset (23 LOCAL) | PASS | PARTIAL | PARTIAL | OPEN | Inventory movement sebagai ledger, accepted receipt, batch allocation, stocktake, dan batas Domain D/F telah dijelaskan; valuasi FIFO vs weighted average masih OPEN. |
| G — Pengaturan/dokumen/backup (25 LOCAL) | PASS | PARTIAL | PARTIAL | OPEN | Snapshot nota dan backup/restore sudah dijelaskan; uji pemulihan aktual belum ada. FK, unique/index, referential action dan DDL belum lengkap. |
| H — Integrasi pusat (38: 8 LOCAL + 30 SERVER) | PASS pada identitas/boundary | PARTIAL/OPEN | OPEN | OPEN | H-L07/H-L08 sudah specification-resolved pada tingkat definisi kolom/PK/unique key; DDL/index/retensi/signature verification dan runtime tetap OPEN. API, auth, payload, ACK, retry, conflict policy, dan PostgreSQL masih deferred/open. |

**Makna PASS:** hanya berlaku untuk identitas, ownership, atau boundary yang disebutkan. Tidak boleh diperluas menjadi PASS untuk seluruh schema domain.

## 4. Gap lintas domain yang wajib ditutup per slice

Sebelum sebuah tabel dinyatakan siap implementasi, bukti harus tersedia untuk:

1. Nama kolom, tipe fisik, satuan, nullability, default, dan enum.
2. PK, FK, composite FK tenant-aware, serta unique parent key yang cocok.
3. UNIQUE, CHECK, index yang diturunkan dari query/use case, dan referential action per relasi.
4. Tenant isolation dan default-deny/otorisasi pada akses data.
5. Source of truth, snapshot, soft-delete/archive, append-only ledger, dan audit.
6. Atomicity, idempotency, batas alokasi, reversal, dan concurrency untuk aturan lintas baris.
7. Migration berurutan, non-destructive, dan kompatibilitas data lama.
8. Test schema/DAO/repository, negative constraint tests, migration tests, serta acceptance perangkat jika slice berjalan di Android.

Tidak semua aturan dapat dipaksakan oleh CHECK SQL tunggal. Aturan agregat/antarbaris harus dijaga oleh transaksi, unique key, locking, atau mekanisme konsistensi yang sesuai dan diuji.

## 5. Urutan TECH-VERIFY yang direkomendasikan

Urutan berikut adalah rekomendasi engineering, bukan keputusan bisnis baru:

1. **Domain A / M1 slice aktif:** verifikasi hanya tabel yang menjadi dependensi sub-milestone aktif. M1-01/M1-02 tidak otomatis mengizinkan seluruh A1–A11. Pastikan relasi ke root tenant, composite FK anak, unique parent key, dan kontrak PIN/session yang telah disetujui.
2. **Domain B / M2–M3:** pelanggan/katalog lebih dulu, kemudian order dan revision; jangan membuat work-group lanjutan sebelum scope diaktifkan.
3. **Domain C / M4:** stage snapshot, event, QC/rework, dan batas handover setelah kontrak order B stabil.
4. **Domain D / M5:** mulai dari akun/metode/settlement/payment/alokasi; ledger, deposit/credit, refund, transfer, owner funding, cash count diuji sebagai slice atomik.
5. **Domain G / M1/M5/M6:** pengaturan dan nomor dokumen sesuai milestone; receipt snapshot dan backup/restore diuji pada milestone masing-masing.
6. **Domain F dan E:** tetap lanjutan; jangan menjadi blocker implementasi lokal awal.
7. **Domain H:** ditahan sampai keputusan backend/API/auth/sync/conflict dan pilihan database server cukup final.

## 6. Blocker dan keputusan yang tidak boleh diasumsikan

- PostgreSQL server masih kandidat (DEC-058 OPEN).
- H endpoint/payload/auth/versioning/ACK/retry/conflict policy belum dibekukan.
- H-L07/H-L08 telah specification-resolved; jangan menganggap DDL/index/runtime-nya sudah TECH-VERIFIED.
- FIFO vs weighted average dan aturan konversi unit masih OPEN.
- Parameter keamanan, enkripsi, key recovery, dan retensi mengikuti DEC-OPEN terkait.
- Composite FK, CHECK/UNIQUE/index, referential actions, serta migration masih membutuhkan verifikasi per tabel.
- Global DDL dan global schema freeze tidak diotorisasi oleh penyelesaian audit ini.

## 7. Exit criteria TECH-VERIFY per slice

Sebuah slice boleh maju ke implementasi fisik hanya jika:
- keputusan yang diperlukan untuk slice berstatus approved;
- setiap tabel slice memiliki definisi kolom/PK/FK/UNIQUE/CHECK/index/referential action;
- ERD, Data Dictionary, Physical Spec, Business Rules, dan test case saling cocok;
- transaksi/idempotency/reversal/audit ditetapkan bila relevan;
- DDL/Room schema atau server migration dapat dibangun dan divalidasi;
- migration tests dan constraint-negative tests lulus;
- untuk Android: build, test, dan uji perangkat fisik direkam.

Jika satu item belum ada, status slice tetap BLOCKED/PARTIAL dan implementasi tidak boleh menebak.

## 8. Putusan Tahap 5

Tahap 5 selesai sebagai **audit dokumentasi fisik per domain dan penetapan urutan verifikasi**. Tidak ada domain yang dinyatakan TECH-VERIFIED secara menyeluruh. Domain A adalah kandidat slice pertama karena menjadi fondasi M1, tetapi kelulusan harus dinilai per sub-milestone dan per tabel, bukan otomatis seluruh Domain A.

Consistency Gate keseluruhan tetap **NOT PASSED / BLOCKED** untuk global schema freeze. Langkah berikutnya adalah audit final dokumentasi dan penetapan daftar keputusan/bukti yang masih menghalangi tiap slice; bukan pembuatan DDL global.


## 14. Finalisasi spesifikasi fisik Domain A — DOC-027

DOC-027 merinci kontrak fisik semua 8 tabel Domain A. Source audit menemukan Entity/DAO untuk A1–A5 dan A11; A6/A7 belum diimplementasikan. Room source version 5, tetapi schema JSON v5 belum tracked. Trigger existing membatasi primary active device, active session per device, dan pilihan timeout A11; trigger users role/status/must_change_pin yang diwajibkan DEC-091 belum ditemukan. Status spesifikasi Domain A SPECIFICATION-RESOLVED untuk review; implementasi PARTIAL / NOT TECH-VERIFIED. Tidak ada build/test dijalankan pada audit dokumentasi ini.


## 15. Pembaruan audit fisik Domain A–H — DOC-027–035 (10 Desember 2026)

DOC-029 sampai DOC-034 menambahkan kontrak fisik kandidat Domain C–H; DOC-035 mengaudit dependency lintas-domain. Putusan per domain:
- C: 15 LOCAL; snapshot workflow, tasks, QC, handover, incident, rework, append-only events. Candidate keys C3/C7/C11 dan relasi sumber rework perlu disahkan sebelum DDL.
- D: 26 LOCAL (25 MVP Inti + D20 MVP Lanjutan). D7 seven-source invariant, D16/D19 source combination, reversal dan atomic posting masih memerlukan keputusan/test.
- E: 26 LOCAL + 2 SERVER; E12/E20 local cache, E27/E28 authoritative server. Ledger poin/kredit dipisah; full handover dan FEFO wajib.
- F: 23 LOCAL; klasifikasi semua MVP Lanjutan sesuai Master Inventory. DEC-OPEN-04 FIFO vs weighted average dan DEC-OPEN-05 unit conversion tetap OPEN.
- G: 25 LOCAL; G1–G3 owner canonical. DEC-OPEN-08 encryption/key recovery dan DEC-OPEN-09 retention tetap OPEN; SAF path, sequence gap, G6 OTHER source perlu ditutup.
- H: 8 LOCAL + 30 SERVER. No cross-database FK; server engine/API/auth/signature deferred; H34/H35/H36 masih memiliki schema gaps.
- Cross-domain: B/C/D/E order/payment/handover/loyalty boundaries, D/F no-double-post, E/H cache-authority, G/H restore/outbox/cursor telah dipetakan pada DOC-035.

**Status:** spesifikasi fisik A–H tersedia untuk review; TECH-VERIFY tetap OPEN/BLOCKED karena tidak ada executable DDL, Room schema, server migration, migration tests, constraint-negative tests, atau runtime evidence yang dijalankan pada pekerjaan dokumentasi ini. Global schema freeze tetap NOT PASSED.


### 16. Addendum D/F — aggregate allocation, posting cardinality, stocktake cutoff

Pemeriksaan kedua DOC-030/DOC-032 menemukan:
- D4+D5+D6 wajib berbagi satu batas aggregate payment allocation; total tidak boleh melampaui D3.net_received_amount.
- D7 source uniqueness/D8 unique per account tidak sendirinya membuktikan jumlah posting wajib; satu posting untuk source normal, dua untuk account transfer.
- D23 CASH_VARIANCE harus punya provenance yang dapat diverifikasi ke cash count approved.
- F12/F13 belum menyatakan snapshot timestamp/movement watermark yang stabil; ini schema gap.
- F17 perlu UNIQUE movement+batch.
Semua tetap OPEN sampai kontrak dan executable tests tersedia. Ini tidak mengubah TECH-VERIFY status.


## 17. Audit fisik ulang Domain D dan G — 15 Desember 2026

Pemeriksaan ulang menemukan gap rekonstruksi yang kini telah dikoreksi pada artefak SQL:

- Domain D: D3A/D3 idempotency hash; D4 state/approval/reservation; D5/D6 unique TOP_UP provenance; D16/D19 TRANSFER + reversal; D7 one-source/source amount/idempotency; D8 source-account/cardinality; D12 refund attribution/cap; D17/D19A transfer pair dan approval.
- Domain G: G1/G2 owner/version/pairing; G3 DEC-157 allowlist; G4/G5/G6 type/interval/source/immutability; G14 path/hash constraints.

Artefak yang diperbarui:
- docs/sqlite/domain_d_schema_reconstruction.sql
- docs/sqlite/domain_g_schema_reconstruction.sql
- docs/sqlite/validate_reconstructed_schema.py
- Data Dictionary, Domain D/G Physical Specification, Constraint Test Matrix, dan Validation Report.

**Status audit:**
- D/G physical reconstruction: CORRECTED FOR REVIEW.
- Validator script: UPDATED, NOT RUN AFTER CORRECTION.
- Room Entity/DAO/migration: NOT IMPLEMENTED for D/G; Room v11 remains active.
- Fresh/upgraded parity, schema export, FK/trigger parity, rollback/concurrency, runtime tests: NOT RUN.
- Android physical acceptance: NOT RUN.
- G21–G25 security/product boundaries: OPEN (DEC-OPEN-08/09, restore/outbox/cursor).
- D20/F6 and G18/G19/G13→E26: DEFERRED.

**Putusan:** D/G tidak dinyatakan TECH-VERIFIED atau READY FOR ROOM IMPLEMENTATION. Koreksi DDL rekonstruksi mengurangi gap keputusan dan constraint yang diketahui, tetapi validator desktop harus dijalankan ulang dan hasilnya diaudit sebelum migration dirancang. Setelah itu baru implementasi Room mengikuti urutan v11→v12, v12→v13, v13→v14. Global schema freeze tetap NOT PASSED.


### 17A. Recheck integritas source setelah cleanup trigger

Static scan gabungan A/B/C/D/G memastikan 86 deklarasi tabel sesuai inventory, tidak ada nama trigger duplikat, tidak ada nama index duplikat pada D/G, dan seluruh REQUIRED_TRIGGERS tersedia. Duplikasi trigger yang ditemukan pada pass awal Domain D telah dibersihkan. Ini bukan SQL execution atau behavioral validation; status validator desktop tetap NOT RUN dan TECH-VERIFY tetap OPEN.


### 17B. Rekonsiliasi settlement dan source D7

Audit lanjutan menyelaraskan urutan atomik M5: D4 dan D16/D19 TOP_UP dapat disiapkan setelah D7/D8 terbentuk saat D3 masih PENDING; D3 kemudian dikonfirmasi; D3A baru COMPLETED setelah semua komponen terminal dan teralokasi. D3A juga mendukung penyelesaian deposit/kredit-only tanpa D7/D8 kedua. D7 memiliki enam source aktif; supplier_payment_id reserved NULL sampai D20/F6. Static source checks lulus; runtime validator tetap NOT RUN.
