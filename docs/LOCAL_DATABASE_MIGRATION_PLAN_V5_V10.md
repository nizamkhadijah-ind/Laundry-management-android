# Kontrak Migration Database Lokal Room v5–v14

**Status per 2026-12-15:** Room aktif v11. Migration v7→v8 (G3), v8→v9 (H2 + E11–E15), v9→v10 (Domain C), dan v10→v11 (C16) telah diimplementasikan. CI #710 pada commit `06ca833698151a295256113654a1daaa6d8a6e4a` sukses; migrasi fisik dari database v10 nyata masih pending. Urutan rencana aktif: v11→v12 Domain D; v12→v13 G1/G2; v13→v14 G4/G5/G6/G14 + update allowlist trigger G3 + seed template receipt. DEC-139/B1 customer_number belum mendapat versi/slot dan tetap OPEN.  
**Baseline historis:** Room v5. **Room aktif:** v11. **Target rencana setelah finalisasi M5-A:** Room v14. Nama file V5_V10 dipertahankan untuk menjaga tautan lama.

## Prasyarat yang memblokir

Schema export Room v5 dan status Room v7 pada paragraf ini adalah bukti historis saat CI #282 (`48953175862`) berjalan pada commit `34ed8f04f3164988521e7e9807964562eb34fd6c`. Pada snapshot aktif 15 Desember 2026, Room telah mencapai v11; lihat rangkaian versi dan Verification Matrix terbaru. Bukti CI #282 bukan bukti uji perangkat fisik. M1-05/M1-06 tetap PASS dan tidak perlu dibuka ulang. Jangan menyusun ulang schema versi lama dari ingatan atau Data Dictionary.

## Rangkaian versi

| Migration | Scope | Hasil |
|---|---|---|
| 5→6 | A1–A5/A11 hardening + A6/A7 | A lengkap |
| 6→7 | B1–B4 + B6–B13 | Domain B MVP Core; B5/B14/B15 ditunda |
| 7→8 | G3 saja | M1-08: nomor dokumen atomik |
| 8→9 | H2 + E11–E15 | Prasyarat M3: signed order entitlement cache + profil/cache aturan/kredit mitra lokal |
| 9→10 | C1–C8 + C11–C15 | M4: produksi, QC, handover — implemented |
| 10→11 | C16 order_handover_cancellations | Implemented; CI #710 success; physical migration acceptance pending |
| 11→12 | D1–D19A dan D21–D23 | M5: keuangan lokal inti — planned |
| 12→13 | G1–G2 saja | M1-07: pengaturan usaha dan histori versi immutable — planned |
| 13→14 | G4/G5/G6/G14 + G3 trigger allowlist update + receipt-template seed | Planned; G14 parent untuk attachment FK G6; seed ORDER_RECEIPT/PAYMENT_RECEIPT per business |

D20, G18, G19, dan FK G13→E26 menunggu parent domain terkait. DEC-155 menggantikan hanya alokasi versi Domain D/G pada jadwal DEC-127; kontrak domain tidak berubah. Jangan membuat placeholder parent.

## Prosedur 5→6 — A1–A5/A11 hardening + A6/A7

Ikuti DOC-042 dan DEC-124 sebagai kontrak rinci. Jangan rebuild A1–A5/A11 hanya untuk menambahkan CHECK-equivalent; gunakan trigger SQLite BEFORE INSERT/UPDATE dengan RAISE(ABORT), installer kanonis yang sama pada fresh install dan migration, serta verifikasi definisi trigger. PK/FK/NOT NULL/DEFAULT/UNIQUE tetap native Room.

1. Gunakan schema export v5 dan fixture database v5 berisi data sebagai baseline otoritatif.
2. Preflight nilai enum/boolean/status-timestamp dan FK; data legacy invalid harus menghasilkan diagnostik dan rollback.
3. Buat A6 `audit_logs` dan A7 `onboarding_progress` sesuai Room schema v6.
4. Pasang trigger A melalui installer kanonis; jangan menganggap CREATE TRIGGER IF NOT EXISTS membuktikan definisi SQL sudah cocok.
5. Jalankan foreign_key_check dan Room schema validation sebelum transaksi migration commit.
6. Fresh v6 dan upgraded v6 wajib parity pada struktur Room, index, FK, trigger SQL, identity hash, dan perilaku positif/negatif.
7. Tidak ada synthetic historical audit rows; A7 dimulai kosong. Migration gagal harus rollback utuh.

Rincian inventory, trigger, atomicity, dan parity ada di DOC-042.

## Migration 6→7 — Domain B

Buat hanya B1–B4 dan B6–B13 sesuai `DOMAIN_B_PHYSICAL_READINESS_AND_MIGRATION_CONTRACT.md`. Urutan: B1 → B2/B3/B4; B6 → B7 → B8/B9; B10 → B11 → B12/B13. B10–B13 dibuat pada schema release v7 bersama slice Domain B; implementasi order runtime M3 menunggu M2 customer/catalog API + automated integration tests, G3 v8, dan H2 + E11–E15 v9 PASS; M2 physical-device acceptance menjadi release gate. Jangan membuat B5 `customer_consents`, B14 `order_work_groups`, atau B15 `order_work_group_items`; ketiganya MVP Lanjutan dan tidak boleh dibuat sebagai placeholder. Buat indeks sesuai kontrak Domain B setelah tabel tersedia. Tidak ada dummy data.

## Migration 7→8 — M1-08: G3

Buat hanya G3 `document_number_sequences` sesuai `M1_08_DOCUMENT_NUMBER_SEQUENCE_CONTRACT.md` dan DEC-128. Fresh v8/upgraded v7 harus parity. Tidak membuat G1/G2 atau G4–G25. Jangan gunakan SQLite RETURNING.

## Migration 8→9 — M3 prerequisite: H2 entitlement + E11–E15 credit slice

Buat H2 `license_cache` sesuai DEC-132 bersama E11 `perfume_partner_profiles`, E12 LOCAL `partner_program_rules` cache, E13 `partner_credit_lots`, E14 `partner_credit_transactions`, dan E15 `partner_credit_usage_allocations` sesuai Domain H/E Physical Database Specification dan M3 Physical Database Specification. H2 menyimpan signed entitlement schema v1; order_create.enabled/mode wajib tervalidasi, signature ECDSA P-256/SHA-256 dengan pinned signing_key_id, dan offline validity dibatasi min(valid_until bila ada, last_validated_at+30 hari). E14/E15 mengacu ke B10 dengan composite FK tenant-aware. E12 central_rule_id dan E14 central_approval_id tetap opaque server IDs; tidak ada FK lintas database. Jangan membuat E1–E10/E16–E28.

## Migration 9→10 — Domain C

Buat C1/C2 master workflow sebelum C3 snapshot. Buat C13 incidents sebelum task yang menunjuk incident. Buat C7 sebelum C15 rework yang menunjuk QC. Buat C11 sebelum C12. Workflow default awal dibuat lewat seed transaction per business dengan version_number=1.

## Migration 10→11 — Domain D (judul historis, superseded)

Buat D1/D2/D3A terlebih dahulu; kemudian D3; ledger dan header transfer; sumber posting D11/D12/D8A/D21/D22; D7/D8; lalu alokasi D4/D5/D6, D13/D14, D23. Seluruh parent harus tersedia sebelum migration selesai dan foreign_key_check dijalankan. D5/D6 ke D16/D19 memakai deferred FK. D20 belum dibuat sampai F6 tersedia.

## Migration 11→12 — M1-07: G1/G2 (judul historis, superseded)

Buat hanya G1 `business_settings` dan G2 `business_setting_versions`, termasuk index, trigger append-only G2, dan seed default `business.operating_hours` sesuai DOC-044. Satu business existing memperoleh G1 + G2 version 1 dalam transaksi migration yang sama. G3 sudah tersedia sejak v8; jangan dibuat ulang. H2 dibuat pada v9 bersama E11–E15.

G4/G5/G6, reminder/notifikasi, template komunikasi, attachments, backup/restore, dan export dialokasikan ke milestone operasional terkait (M5/M6), dengan versi Room baru yang ditetapkan saat scope tersebut siap. G13 promotion_communication_id tetap NULL sampai E26 tersedia; G18/G19 ditunda sampai parent F19/F22 tersedia.

## Status urutan aktif setelah Room v11 — DEC-155/157/158/162 (15 Desember 2026)

Bagian ini menjadi kontrak urutan normatif terbaru dan mengesampingkan urutan historis pada judul “Migration 10→11” serta “Migration 11→12”. Detail schema dan acceptance mengikuti `DATABASE_PHYSICAL_SPECIFICATION.md`.

| Versi | Scope aktif | Batasan |
|---|---|---|
| v11→v12 | Domain D: D1–D19A dan D21–D23 | D20 tidak dibuat sampai F6 tersedia. Seed CASH_MAIN dan payment method CASH aktif per business existing secara atomik. |
| v12→v13 | G1/G2 | Settings dan immutable version history; seed operating-hours mengikuti kontrak G1/G2. |
| v13→v14 | G4/G5/G6/G14 | G14 dibuat sebelum G6; seed template ORDER_RECEIPT dan PAYMENT_RECEIPT beserta G5 version 1 per business. Update allowlist trigger G3 melalui installer kanonis yang sama untuk fresh schema dan migration; jangan mengubah migration v7→v8. |

Batas tambahan:
- v1→v11 adalah histori immutable; jangan renumber atau mengedit migration lama.
- DEC-139/B1 `customer_number`: schema dan migration belum mendapat versi/slot. Status OPEN. Jangan memasukkannya ke v11→v12, v12→v13, atau v13→v14; jangan mengarang nomor migration.
- D7 `supplier_payment_id` pada v11→v12 adalah nullable reserved tanpa FK; DB guard menolak nilai non-NULL sampai F6/D20 migration masa depan. Jangan membuat D20 placeholder.
- D20, G18/G19, dan FK G13→E26 tetap ditunda sampai parent tersedia.
- Rencana migration tidak sama dengan implementasi atau TECH-VERIFIED. Setiap versi memerlukan schema export, fresh-vs-upgraded parity, foreign_key_check, tes positif/negatif, rollback, bukti upgrade database fixture, dan uji perangkat fisik.

## Ketentuan Room

- Naikkan @Database version satu langkah per migration.
- Export schema JSON setiap versi ke direktori schema yang dilacak Git.
- Entity harus cocok dengan DDL: nama tabel/kolom, affinity, nullability, default, index, FK, onDelete/onUpdate, dan CHECK/trigger migration.
- ForeignKey D5/D6 harus deferred.
- Dilarang fallbackToDestructiveMigration.
- Dilarang menghapus/mengganti ID existing.
- Jangan menjalankan migration pada data produksi sebelum fixture test lulus.

## Acceptance migration

1. Fresh install pada versi Room target yang sedang diuji berhasil.
2. Fixture v5 berhasil naik berurutan sampai versi target yang sedang diuji (v14 setelah seluruh rencana v11→v14 selesai).
3. Semua row v5 tetap ada dan nilainya identik.
4. Room schema validation lulus di setiap versi.
5. foreign_keys=1 dan foreign_key_check kosong.
6. Negative/positive constraint tests lulus.
7. Migration diuji pada perangkat Android fisik.




## Addendum prasyarat schema v5 — 11 Desember 2026

Catatan prasyarat di bagian awal yang menyebut schema export v5 belum ditemukan telah diperbarui oleh bukti berikut:
- Commit `57aa1c76fefd5eb590b8f30acc659475e3028534` melacak `app/schemas/com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase/5.json`.
- GitHub Actions run #144 pada commit tersebut lulus, termasuk upload Room schema.
- Dengan demikian, prasyarat pemulihan schema v5 telah terpenuhi. Migration v5→v6 masih **belum ditulis/dijalankan** dan harus dibangun dari schema v5 terverifikasi.
- DOC-041 menetapkan acceptance A6 dan event audit M1. A7 tetap dibuat sebagai bagian schema v6 sesuai DEC-116, tetapi fitur M1-06 tidak dinyatakan selesai.



## Addendum kontrak slice v5→v6 — DOC-042 / DEC-124 (11 Desember 2026)

`docs/ROOM_MIGRATION_V5_V6_CONTRACT.md` menjadi kontrak rinci migration pertama. Dokumen tersebut mengunci inventory enam tabel v5, target delapan tabel A pada v6, A6/A7 constraint, hardening A1–A5/A11, data-preservation, FK/trigger, failure atomicity, dan Android acceptance.

Poin khusus:
- A7 mengikuti DEC-121: COMPLETED dan SKIPPED wajib memiliki completed_at; NOT_STARTED dan IN_PROGRESS wajib NULL.
- A6 actor USER harus aktif saat INSERT; SYSTEM/ADMIN tidak memiliki actor_user_id.
- Audit dan mutasi bisnis ditulis dalam satu transaksi dan baru terlihat bersama setelah COMMIT.
- Trigger CHECK-equivalent wajib mengikuti DEC-124; tidak rebuild A1–A5/A11 hanya untuk CHECK. Jangan mengubah foreign_keys PRAGMA di tengah transaksi Room.
- DOC-042 adalah kontrak rinci; source migration v5→v6 sudah ada, tetapi status PASS hanya boleh diberikan setelah seluruh acceptance M1-05 terbukti.



## Addendum M1-07/M1-08 — rekonsiliasi versi Room (11 Desember 2026)

DOC-044 dan DEC-125 menyelesaikan konflik urutan milestone:
- DEC-127/132 supersedes this historical mapping: M1-08/G3 = 7→8; H2 + E11–E15 = 8→9; C = 9→10; D = 10→11; M1-07/G1-G2 = 11→12.
- Tidak ada migration 9→10 yang membuat G3, G4/G5, atau tabel G lain.
- G4/G5/G6 dan G7–G25 mengikuti milestone pemilik fungsinya; versi Room baru ditetapkan saat milestone tersebut siap.
- Dengan demikian roadmap milestone, ownership G, dan urutan migration tidak lagi bertentangan.


## Addendum Domain B — koreksi scope migration (11 Desember 2026)

Kontrak lama yang menyebut B1–B15 pada 6→7 digantikan oleh DEC-126 dan [Domain B Physical Readiness and Migration Contract](./DOMAIN_B_PHYSICAL_READINESS_AND_MIGRATION_CONTRACT.md). Migration 6→7 hanya membuat B1–B4 dan B6–B13. B5/B14/B15 tetap identitas inventaris, tetapi tidak dibuat sampai milestone pemilik fitur disetujui. M2/M3 tetap staged pada level fitur; B10–B13 berada di schema release v7 secara sengaja untuk menjaga urutan versi C/D/G yang telah dikontrak. Order runtime tetap diblokir sampai M1-08/G3 v7→v8 dan H2+E11–E15 v8→v9 automated acceptance PASS.


## Addendum — Domain B Room handoff (DOC-046/DOC-047)

Pemetaan Entity, composite FK, index, trigger guard, transaksi, dan test handoff Domain B telah dirinci dalam [DOC-046](DOMAIN_B_ROOM_IMPLEMENTATION_HANDOFF.md) dan [DOC-047](DOMAIN_B_SQLITE_DDL_CONTRACT.sql). Keduanya menjadi panduan implementasi untuk DOC-045. M1-05 (A6) dan M1-06 (A7) telah PASS. Keduanya bukan blocker untuk implementasi Domain B dan tidak perlu diuji ulang. Migration 6→7 sudah diimplementasikan; schema export v7, fresh-v7/upgraded-v7 parity, migration tests, dan sebagian constraint tests lulus pada CI run #282. Physical-device migration acceptance dan sisa TECH-VERIFY Domain B tetap terbuka. M3 order runtime menunggu G3 v7→v8 dan H2+E11–E15 v8→v9 automated acceptance PASS.


## Status koreksi milestone M1

M1-05 (A6 `audit_logs`) dan M1-06 (A7 `onboarding_progress`) berstatus **PASS**. Keduanya closed dan tidak menjadi blocker implementasi Domain B. Migration 6→7 sudah diimplementasikan sesuai DOC-045/046/047 dan structural CI lulus pada run #282; status keseluruhan Domain B/M3 tetap belum PASS karena uji fisik dan prerequisite order runtime masih terbuka.

## Addendum DEC-139 — customer member number migration boundary (12 Desember 2026)

The approved customer-number target is nullable/manual Owner assignment. This requires a dedicated Domain B schema migration, including table rebuild/constraint and trigger review, Room schema export, preservation of existing customer IDs/relationships/order history, and migration tests. Its Room version and insertion slot are intentionally UNALLOCATED pending full migration-plan reconciliation. Do not modify v7 or v1–v7 history; do not include customer-table changes in G3 v7→v8. Historical schedule superseded by DEC-155: G3 v7→v8, H2+E11–E15 v8→v9, C v9→v10, C16 v10→v11, D v11→v12, G1/G2 v12→v13. G3 can proceed independently.

## Addendum urutan migration terkini — DEC-155/156 (15 Desember 2026)

Migration v9→v10 Domain C C1–C8/C11–C15 telah diimplementasikan; CI #701 sukses. Physical migration acceptance pada database v9 nyata masih pending.

Urutan berikutnya menggantikan jadwal lama yang menempatkan Domain D pada v10→v11:
- v10→v11: C16 order_handover_cancellations saja.
- v11→v12: Domain D.
- v12→v13: Domain G1/G2.

DEC-155 mengubah alokasi nomor/urutan Domain D/G saja; kontrak Domain D/G lainnya tetap. Migration v1→v10 immutable. C16 telah diimplementasikan pada Room v11; lihat DOC-051 dan DEC-156. Schema v11 tersedia pada repository.


## Addendum finalisasi migration M5 — 15 Desember 2026 (DEC-155/157/158)

Urutan migration resmi setelah Room v11:

| Migration | Scope | Ketentuan |
|---|---|---|
| 11→12 | Domain D: D1–D19A dan D21–D23 | Satu migration schema; D20 tidak dibuat sampai F6 tersedia. Runtime fitur tetap bertahap M5-A/B/C/D. |
| 12→13 | G1/G2 | Tetap mengikuti DEC-155; tidak digabung dengan Domain D. |
| 13→14 | G4/G5/G6 + G14 | G14 dibuat sebelum G6 karena G6.file_attachment_id memiliki FK ke G14. Update installer trigger G3 untuk allowlist DEC-157 dilakukan tanpa mengubah migration v7→v8. |

Seluruh tabel Domain D yang mempunyai dependency parent tersedia dibuat bersama pada migration v11→v12. D1, D3, D7/D8, D16/D19, D17/D19A, D22/D23 tidak boleh dipecah ke migration berbeda karena composite FK dan invariant transaksi. Implementasi runtime dan UI tetap diaktifkan sesuai milestone; tabel yang belum menjadi fitur aktif tidak boleh menerima transaksi dari UI.

G4/G5/G6 tidak dibuat pada v12→v13 karena DEC-155 menetapkan migration tersebut khusus G1/G2. G4/G5/G6 menunggu v13→v14. G14 ikut v13→v14 sebagai parent FK minimum; G15–G25 tetap mengikuti milestone pemilik masing-masing.

G3 trigger allowlist DEC-157 diperbarui pada v13→v14 melalui installer kanonis yang sama untuk fresh schema dan migration. Migration v7→v8 dan migration v1→v11 tidak diubah. Tidak ada destructive migration, fallbackToDestructiveMigration, atau perubahan applicationId/namespace.

Acceptance v11→v12 dan v13→v14 wajib mencakup fresh-vs-upgraded parity, seluruh row lama tetap utuh, Room schema export, foreign_keys=1, foreign_key_check kosong, trigger parity, negative tests, rollback injected failure, dan upgrade pada database fixture versi asal. Uji database v10 nyata yang masih pending tetap dicatat terpisah dan tidak boleh diklaim lulus oleh migration baru.


## Addendum dependency D20 dan seed M5 — DEC-161/162

- Pada v11→v12, D7.supplier_payment_id adalah kolom nullable reserved tanpa FK karena D20 belum dibuat. CHECK/trigger wajib menolak nilai non-NULL. Tidak boleh membuat D20 placeholder.
- Ketika F6 tersedia, migration terpisah membuat D20 dan rebuild D7 untuk menambahkan composite FK serta mengaktifkan source SUPPLIER_PAYMENT. Versi migration masa depan ditetapkan saat milestone F6 siap; jangan mengarang nomor sekarang.
- v11→v12 seed satu akun CASH_MAIN (CASH, opening_balance=0, default, ACTIVE) dan payment method CASH aktif yang menunjuk akun tersebut untuk setiap business existing. Onboarding baru membuatnya atomik.
- v13→v14 seed G4/G5 version 1 default untuk ORDER_RECEIPT dan PAYMENT_RECEIPT per business existing. Template config wajib schema_version dan struktur minimum valid.
- Seed adalah konfigurasi sistem minimum, bukan transaksi dummy. Semua seed tenant-scoped, idempotent, dan rollback bersama migration bila satu business gagal.


## Addendum hasil audit rekonstruksi D/G — 15 Desember 2026

DDL rekonstruksi Domain D/G dan validator desktop telah diperbarui untuk mencerminkan DEC-108, DEC-149, DEC-157–162 serta DOC-044. Perubahan ini hanya memperbaiki artefak audit/review; **tidak** membuat migration Room, Entity, DAO, atau menaikkan Room version.

Urutan planned tetap:
- Room v11→v12: Domain D.
- Room v12→v13: G1/G2.
- Room v13→v14: G4/G5/G6/G14 dan update installer/allowlist G3.

Sebelum migration Room dibuat, jalankan ulang docs/sqlite/validate_reconstructed_schema.py dari checkout main, perbaiki seluruh failure, lalu lakukan review DDL dan test matrix. Dilarang menganggap file rekonstruksi sebagai source migration. D20 dan slot migration DEC-139 tetap tidak boleh disisipkan.
