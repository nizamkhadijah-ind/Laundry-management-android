# Audit Konsistensi CG-06 sampai CG-17

**Tanggal:** 10 Desember 2026  
**Baseline:** main setelah PR #8 (DOC-020–DOC-023)  
**Cakupan:** seluruh 12 pasangan CG-06–CG-17, termasuk CG-10. Audit ini memeriksa konsistensi dokumentasi dan bukti repository; bukan audit ulang seluruh DDL/runtime, build/test, atau persetujuan keputusan produk baru.

## Ringkasan putusan

Audit seluruh pasangan telah dilakukan. Audit selesai tidak berarti semua gate PASS. Status OPEN/BLOCKED tetap dipertahankan ketika definisi teknis atau keputusan memang belum tersedia.

| Gate | Putusan |
|---|---|
| CG-06 | PARTIAL / OPEN — standar fisik global selaras; spesifikasi fisik per tabel belum lengkap/TECH-VERIFIED. |
| CG-07 | PARTIAL — keputusan utama tercermin dalam Business Rules; belum ada crosswalk DEC→rule→test lengkap untuk seluruh keputusan. |
| CG-08 | PARTIAL / OPEN — invarian bisnis dipetakan secara konseptual; belum seluruhnya memiliki constraint/transaksi fisik eksplisit. |
| CG-09 | PARTIAL / OPEN — constraint baseline dan temuan audit saling berkaitan; tidak ada bukti DDL/runtime menyeluruh. |
| CG-10 | BLOCKED — audit selesai dan batas/ownership konsisten; backend/API/auth/sync detail sengaja deferred. |
| CG-11 | PARTIAL / OPEN — tenant, authorization, audit dan backup principles sejalan; wording Keystore dikoreksi; enkripsi/retensi belum final. |
| CG-12 | PARTIAL — test IDs tersedia, tetapi source/execution coverage tidak mewakili semua Domain A–H; device evidence belum ada. |
| CG-13 | PARTIAL — Verification Matrix belum sepenuhnya disinkronkan dengan DOC-020–023 dan hasil audit ini. |
| CG-14 | PARTIAL — risk register mencatat risiko utama; close/reopen harus ditautkan ke exit evidence, bukan status keputusan saja. |
| CG-15 | PARTIAL — urutan roadmap benar secara umum; dependency sesi/perangkat M1-02 perlu dibedakan dari ownership penuh M1-04. |
| CG-16 | PARTIAL — histori tersedia, tetapi merge PR #8 dan audit ini perlu dicatat. |
| CG-17 | PARTIAL — ERD/Inventory lama ditandai historis; Group A salah menyebut mirror penuh karena field-nya tertinggal. Koreksi dilakukan. |

## Temuan per gate

### CG-06 — Data Dictionary ↔ Physical Specification
Standar global cocok: UUID v4, UUID SQLite TEXT, uang INTEGER rupiah, berat gram, volume ml, persentase basis points, waktu UTC Unix milliseconds, boolean SQLite 0/1, file di luar DB. Batas tenant, larangan FK lintas database, composite FK tenant-aware, default RESTRICT, ledger append-only, snapshot, idempotency dan migration eksplisit sejalan. Namun Physical Specification menyatakan detail kolom, PK/FK, UNIQUE/CHECK, index, ON DELETE dan migration untuk 178 identitas belum final. Keputusan Domain D dan R-FIN-07 masih specification-resolved, bukan TECH-VERIFIED. **Putusan PARTIAL/OPEN**; tutup per slice sebelum DDL, bukan dengan klaim global.

### CG-07 — Decision Register ↔ Business Rules
Keputusan keuangan DEC-068–084, termasuk settlement, payer/debtor, alokasi, transfer saldo, adjustment, credit limit dan R-FIN-07, tercermin pada Business Rules/Physical Specification. DEC-090/091 mengenai OWNER/EMPLOYEE, edit pegawai, reset PIN, revoke sesi dan audit atomik tercermin pada DOC-020–023. Batas keputusan juga terjaga: forced PIN change bukan persetujuan UI login umum M1-02; partial handover configurable bukan finalisasi seluruh preset workflow. Belum ada crosswalk eksplisit untuk setiap DEC ke rule ID, dokumen pemilik, test dan status implementasi. **Putusan PARTIAL**; buat crosswalk pada slice terkait. OPEN/DEFERRED tidak boleh diasumsikan approved.

### CG-08 — Business Rules ↔ Data Dictionary / ERD
Invarian utama sudah memiliki representasi konseptual: order-item, snapshot, task target, production stage snapshot/event, composite FK pasangan order-item, settlement/alokasi terpisah, tujuh FK sumber financial_transactions, ledger append-only, transfer OUT/IN dan operation ID restore. Sejumlah aturan memerlukan transaksi/locking/unique key, bukan FK/kolom saja: batas alokasi, handover/refund, reward/credit satu kali per order, pasangan transfer, saldo nonnegatif dan approval sebelum posting. Belum seluruh rule memiliki crosswalk kolom/constraint/transaksi eksplisit; aturan yang memang OPEN tetap bukan konflik. **Putusan PARTIAL/OPEN**; wajib trace rule→struktur→constraint/transaksi→test per slice.

### CG-09 — Physical Specification ↔ Constraint Audit
Constraint Audit adalah bukti temuan per domain; Physical Specification adalah baseline persyaratan. Keduanya tidak boleh disamakan dengan implementasi. DOC-023 memberi contoh nyata: users.role/status/must_change_pin belum DB-enforced; audit_logs belum Room Entity/DAO; edit/reset PIN owner belum tersedia; trigger primary device/session perlu diuji fresh/upgrade; schema snapshot v5 belum tracked pada saat audit. Ini implementation gaps, bukan otomatis konflik desain. **Putusan PARTIAL/OPEN**; gap aktual tetap blocker slice terkait sampai ada bukti.

### CG-10 — API Sync Contract ↔ Architecture ↔ Inventory (audit penuh)
**Yang konsisten:**
1. Android Room/SQLite dan server pusat adalah database terpisah; tidak ada FK lintas database.
2. Operasional MVP offline-first; sync multi-perangkat bukan dependency awal seluruh MVP.
3. Data operasional lokal adalah source of truth lokal; server authoritative untuk registrasi pusat, lisensi/paket, approval, subscription/entitlement dan program/ledger mitra sesuai domain.
4. Cache/outbox/queue lokal bukan approval final atau saldo authoritative. Approval offline tetap pending sampai keputusan pusat diterima.
5. Relasi lokal-server menggunakan ID stabil dan kontrak API/sync, bukan FK lintas DB.
6. API Contract dan Architecture sama-sama mengharuskan operation ID/idempotency stabil, dedup same ID + same payload, conflict same ID + different payload, retry terkontrol, cursor/acknowledgement, dan larangan last-write-wins untuk ledger/approval.
7. Inventaris membedakan LOCAL dan SERVER; domain E/H memiliki entitas di dua database sesuai ownership, bukan izin menyatukan tabel.

**Ownership yang diperiksa:** Domain E 26 LOCAL + 2 SERVER; Domain H 8 LOCAL + 30 SERVER. Baseline total 178 identitas fisik (146 LOCAL + 32 SERVER; 177 nama berbeda). Cache LOCAL dan sumber authoritative SERVER untuk partner_program_rules adalah identitas/database berbeda.

**Yang memang belum final:** DEC-058 PostgreSQL masih kandidat; framework/hosting/deployment belum dipilih; autentikasi pusat/token/device binding/refresh/revoke/MFA belum final; endpoint/method/payload/error schema/rate limit/pagination/SLA belum disepakati; conflict policy per entity, server schema/migration, observability dan recovery runbook belum lengkap.

**Putusan CG-10:** audit batas dan otoritas data **COMPLETE — CONSISTENT AT ARCHITECTURE/OWNERSHIP LEVEL**. Gate desain backend/API tetap **BLOCKED / DEFERRED**. Ini memblokir backend/sync yang bergantung padanya, bukan MVP lokal offline-first. Tidak ada endpoint atau pilihan teknologi baru yang dibuat oleh audit.

### CG-11 — Security ↔ Architecture ↔ Physical Specification
Tenant isolation, pemeriksaan authorization di use case/repository, server tenant context, audit sensitif, larangan secret pada log, backup DB+lampiran+manifest/checksum, restore staging dan preservasi operation ID konsisten. Architecture sebelumnya menyebut Android Keystore "digunakan", sedangkan Security menyebutnya kandidat dengan lifecycle/recovery belum disahkan; wording Architecture dikoreksi menjadi kandidat setelah key lifecycle/threat model disetujui. Enkripsi DB lokal, backup encryption, KDF/lockout, key recovery, retensi dan penghapusan legal tetap OPEN. **Putusan PARTIAL/OPEN**; kontrol runtime belum dibuktikan.

### CG-12 — Test Strategy ↔ Business Rules / Physical Specification
Test Strategy memiliki test IDs untuk onboarding, PIN, customer/CRM, order, production, finance, receipt, backup dan sync. ID tersebut adalah acceptance plan, bukan bukti test source/eksekusi. Test source dan CI yang tercatat terkonsentrasi pada A/security/app shell; CI run yang disebut pada dokumen membuktikan hanya tree/commit terkait, bukan semua domain. Belum ada bukti instrumentation/connected-device dan checklist uji fisik M0/M1 yang lulus. Test operasional B–H belum tersedia dalam baseline yang diaudit. DOC-023 menambahkan DB-M102-01..13; trigger/audit/edit/reset masih memerlukan test. **Putusan PARTIAL.**

### CG-13 — Verification Matrix ↔ dokumen kanonis
Verification Matrix mencatat status audit Domain A–H, source/CI dan readiness. Status harus memisahkan identity/specification, source implementation, CI execution, device acceptance dan production readiness. PR #8 menambahkan DOC-020–023 serta memperbarui Roadmap, Physical Specification, Test Strategy, Risk Register dan Consistency Gate; Verification Matrix belum memiliki rekonsiliasi rinci yang setara untuk seluruh gap M1-02 dan audit CG ini. **Putusan PARTIAL**; sinkronkan pada pembaruan dokumentasi berikutnya tanpa menggandakan sumber bukti.

### CG-14 — Risk Register ↔ Decision Register / Verification Matrix
Risiko security, physical DB, test/device, backend/sync dan domain-specific tercatat. DOC-023 menambahkan R-M1-02-01..10 untuk atomicity, PIN secrecy, DB checks, audit_logs, edit/reset, schema snapshot dan trigger tests. Keputusan approved tidak menutup risiko implementasi tanpa exit evidence; keputusan OPEN yang tidak menjadi dependency lokal tidak otomatis memblokir semua MVP. R-M1-02-06..10 tetap terbuka sampai exit evidence DOC-023 tersedia; R-DB-14 adalah gap implementasi lintas domain, bukan konflik identitas. **Putusan PARTIAL**; semua close/reopen harus menunjuk commit/test evidence.

### CG-15 — Roadmap ↔ dependency ERD / MVP
Urutan M0–M6 dan pemisahan server/H/sync lanjutan konsisten dengan offline-first. DEC-090/091 menempatkan employee management dasar dan forced PIN change di M1-02, sedangkan login umum di luar M1-02 dan harus dirinci sebelum M1-04. DOC-023 menyatakan user_sessions dan registered_devices adalah dependency teknis M1-02, sementara Roadmap menempatkan kepemilikan implementasi penuh keduanya di M1-04. Roadmap perlu membedakan reuse/prasyarat minimum M1-02 dari lifecycle/login penuh M1-04 agar tidak terjadi implementasi sesi ganda atau klaim M1-04 selesai. **Putusan PARTIAL**; klarifikasi ditambahkan ke Roadmap.

### CG-16 — Change Log ↔ seluruh hasil perubahan
Change Log berisi histori; angka baseline 171/172 dan status gate lama adalah snapshot historis, bukan baseline terkini. PR #8 di-squash merge ke main pada SHA 62975424b8644c759f1d9385c7cc1fd01c1aa30b, tetapi merge dan audit CG-06–CG-17 belum tercatat. Status CI main pada merge commit tidak boleh disimpulkan dari run historis. **Putusan PARTIAL**; catat merge PR #8 dan audit ini.

### CG-17 — Supporting / legacy documents ↔ canonical documents
DATABASE_ERD.md secara eksplisit HISTORICAL/SUPERSEDED dan mengarahkan ke ERD_INDUK_FINAL; angka 171 adalah snapshot lama. DATABASE_INVENTORY.md juga HISTORICAL/SUPERSEDED, tetapi bannernya masih menyebut 172 (140 LOCAL + 32 SERVER), bukan 178 (146 LOCAL + 32 SERVER). Karena status historis jelas, ini bukan konflik identitas aktif, tetapi berpotensi menyesatkan. DATA_DICTIONARY_GROUP_A.md menyebut dirinya mirror, tetapi A2 users belum memuat must_change_pin yang telah ada pada Data Dictionary Final/DEC-090/091. Header Group A dikoreksi: snapshot pendukung non-kanonis yang dapat tertinggal; Data Dictionary Final adalah satu-satunya acuan field. A8–A10 tetap legacy pointer; A11 tetap Domain A. **Putusan PARTIAL.**

## Temuan lintas-gate
1. Global schema freeze tetap **NOT PASSED / BLOCKED**.
2. CG-10 telah diaudit penuh pada batas/ownership, tetapi backend/API/auth/sync tetap deferred.
3. M1-02 tetap NOT PASS/BLOCKED sampai DOC-023 exit evidence tersedia.
4. Audit ini tidak membuat DDL, Room Entity/DAO, schema server, migration atau source aplikasi.
5. Perbaikan dokumentasi bukan bukti CI, acceptance perangkat atau release approval.

## Dokumen tindak lanjut
CONSISTENCY_GATE_MASTER_MATRIX.md, SYSTEM_ARCHITECTURE.md, DATA_DICTIONARY_GROUP_A.md, IMPLEMENTATION_ROADMAP.md dan CHANGE_LOG.md diperbarui bersama laporan ini. Perubahan belum merged ke main sampai PR ditinjau/digabungkan.
