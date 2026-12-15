# Audit Final Fisik Domain C — M4

> **CATATAN SNAPSHOT HISTORIS:** Dokumen ini adalah snapshot audit fisik Domain C pada baseline pra-v10 (14 Desember 2026, `main` / `6268d387878006dde0d8f6c871999a5a2e380c71`) sebelum implementasi Room v10 dan v11. Temuan historis yang tercantum di bawah tidak dihapus sebagai arsip audit, dan tindak lanjutnya harus dibaca bersama keputusan serta dokumen normatif terkini:
> - `docs/DECISION_REGISTER.md` (**DEC-146 sampai DEC-156**)
> - `docs/M4_PHYSICAL_DATABASE_FINALIZATION.md` (DOC-050)
> - `docs/M4_TEST_STRATEGY_ACCEPTANCE_MATRIX.md` (DOC-052)

**Tanggal audit:** 14 Desember 2026  
**Repository:** `nizamkhadijah-ind/Laundry-management-android`  
**Branch / HEAD saat audit:** `main` / `6268d387878006dde0d8f6c871999a5a2e380c71`  
**Cakupan:** kontrak spesifikasi C1–C15, scope M4 C1–C8 + C11–C15, artefak SQL rekonstruksi, relasi parent A2/B10/B11, dan bukti validasi yang tersedia.

## 1. Putusan

| Lapisan | Hasil | Makna |
|---|---|---|
| Inventaris dan klasifikasi | PASS | 15 tabel LOCAL C1–C15; M4 Core tepat 13 tabel; C9/C10 bukan bagian Room v10. |
| Kontrak spesifikasi DOC-029 ↔ DOC-049 ↔ DOC-050 ↔ Data Dictionary ↔ ERD ↔ DEC | PASS setelah addendum audit DOC-029 | Aturan field, candidate key, FK komposit, idempotensi, sumber rework, dan lifecycle telah direkonsiliasi. |
| Candidate key parent Room v9 | PASS untuk parent yang diperiksa | A2, B10, B11 memiliki key yang dibutuhkan menurut snapshot DOC-050. |
| SQL rekonstruksi `docs/sqlite/domain_c_schema_reconstruction.sql` | **FAIL sebagai basis implementasi M4** | Ada constraint yang hilang dan trigger C12 yang salah. File ini memang rekonstruksi historis, bukan DDL Room final. |
| Room v10 Entity/DAO/schema export/migration | NOT IMPLEMENTED / NOT VERIFIED | Belum ada bukti child C Room v10, DAO query map, migration v9→v10, atau schema parity. |
| Runtime, concurrency, CI terbaru, tablet | OPEN | Belum diuji pada artefak Room v10 dan perangkat fisik. |

**Kesimpulan:** desain spesifikasi M4 Domain C dapat dijadikan kontrak implementasi setelah rekonsiliasi ini. Namun Domain C belum TECH-VERIFY PASS dan belum siap dinyatakan final secara executable. Jangan menggunakan SQL rekonstruksi sebagai sumber migration Room v10.

## 2. Audit tabel M4 Core

| Tabel | Hasil audit artefak SQL rekonstruksi | Temuan |
|---|---|---|
| C1 production_workflows | PASS terbatas | PK/tenant key, enum/check, FK business, dan partial unique satu default aktif tersedia. Seed Medium harus dibuat pada migration/business setup sesuai DOC-050; belum ada bukti seed runtime. |
| C2 production_stages | PASS terbatas | Candidate key workflow-aware, unique stage_code/sequence per workflow, CHECK positif/boolean, dan FK ke C1 tersedia. |
| C3 order_item_production_stages | **FAIL** | CHECK mengizinkan COMPLETED tanpa started_at dan mengizinkan SKIPPED dengan timestamp apa pun. DOC-049 mensyaratkan PENDING tanpa waktu, IN_PROGRESS dengan started_at saja, COMPLETED dengan started_at+completed_at, dan SKIPPED tanpa keduanya. Trigger/guard immutable snapshot columns juga belum tersedia pada rekonstruksi. |
| C4 production_stage_events | PASS terbatas | Composite FK empat kolom ke C3, actor FK, enum event/status, serta trigger append-only UPDATE/DELETE tersedia. Atomicity transisi C3+C4 tetap tanggung jawab transaksi Room. |
| C5 tasks | **FAIL** | task_scope exclusivity dan FK target tersedia, tetapi idempotency_key, payload_hash, dan UNIQUE(business_id,idempotency_key) DEC-146 tidak ada. |
| C6 task_assignees | PASS terbatas | Tenant FK, status/time CHECK, dan partial unique assignment aktif tersedia. |
| C7 quality_checks | **FAIL** | Candidate key order/item tersedia dan attempt unique, tetapi idempotency_key, payload_hash, serta UNIQUE(business_id,idempotency_key) DEC-146 tidak ada. |
| C8 quality_check_findings | PASS terbatas | Enum dan status-resolution CHECK tersedia; RESOLVED/ACCEPTED mensyaratkan actor/time. Atomicity dengan parent C7 tetap harus diuji. |
| C11 order_handovers | **FAIL** | Candidate key dan unique nomor handover tersedia, tetapi idempotency_key, payload_hash, serta UNIQUE(business_id,idempotency_key) DEC-146 tidak ada. Owner override/A6 audit dan cancellation tetap harus dijaga atomik di use case. |
| C12 order_handover_items | **FAIL — kritis** | UNIQUE DEC-152 tidak ada. Trigger INSERT menghitung total sebelumnya dua kali sehingga dapat menolak handover valid. Trigger hanya aktif jika parent COMPLETED sehingga insert detail di bawah header CANCELLED lolos tanpa guard. Tidak ada guard append-only untuk mencegah UPDATE/DELETE detail setelah commit. |
| C13 incidents | **FAIL** | Idempotency DEC-146 tidak ada. CHECK RESOLVED/CLOSED hanya mewajibkan resolved_at, padahal DOC-049 mewajibkan resolution_summary, resolved_by_user_id, dan resolved_at. |
| C14 incident_events | PASS terbatas | FK tenant-aware, enum event, serta trigger append-only tersedia. Atomicity perubahan C13+C14 tetap harus diuji. |
| C15 rework_jobs | **FAIL** | Source XOR, composite FK incident/QC, created_by wajib, dan trigger item-scope incident tersedia. Namun idempotency_key, payload_hash, dan UNIQUE(business_id,idempotency_key) DEC-146 tidak ada. |

## 3. Rincian defect kritis C12

### 3.1 Candidate key DEC-152 hilang

Kontrak wajib:
`UNIQUE(business_id,order_id,handover_id,order_item_id)`

SQL rekonstruksi hanya memiliki `UNIQUE(business_id,id)`. Akibatnya satu header dapat menyimpan lebih dari satu detail untuk item yang sama, padahal satu detail harus menjadi total agregat item pada handover tersebut.

### 3.2 Rumus trigger INSERT salah

Trigger sekarang membandingkan:

`existing_total + NEW.quantity > ordered_quantity - existing_total`

Yang benar adalah membandingkan total setelah insert terhadap batas order:

`existing_total + NEW.quantity > ordered_quantity`

Contoh: kuantitas order 10, total handover lama 4, dan penyerahan baru 3. Total baru 7 masih valid, tetapi trigger sekarang membandingkan 7 > 6 dan menolaknya.

### 3.3 Header CANCELLED melewati validasi

Trigger memakai WHEN parent status = COMPLETED. Jika parent CANCELLED, trigger tidak menjalankan pemeriksaan. Artefak validator bahkan memasukkan detail ke header CANCELLED sebagai fixture sebelum mencoba mengubah header menjadi COMPLETED. Kontrak M4 melarang detail baru pada parent CANCELLED; detail historis yang sudah committed tetap dipertahankan saat pembatalan.

### 3.4 Detail belum dilindungi dari mutasi pasca-commit

DOC-049/DOC-050 melarang update/delete detail terpisah setelah commit. Artefak SQL belum memasang guard tersebut. Pembatalan handover harus mengubah status header dan mengecualikan detail dari agregat aktif, bukan mengedit/menghapus detail.

## 4. Gap lintas tabel dan transaksi

1. **DEC-146:** kelima tabel command C5/C7/C11/C13/C15 harus memiliki idempotency_key, payload_hash, dan unique key. Lookup idempotensi dilakukan setelah validasi actor/session/tenant/permission dan sebelum alokasi nomor atau pemeriksaan eligibility yang dapat berubah.
2. **C3/C4:** status snapshot dan event harus commit atomik; snapshot identity/label/sequence/required flag tidak boleh berubah setelah order dibuat.
3. **C7/C8/C15:** attempt QC, findings, rework, task terkait, dan assignment yang dibuat oleh satu command harus satu transaksi; attempt_number dialokasikan secara serialized.
4. **C11/C12/B10/C3/C4/A6:** handover, aggregate quantity, B10 status, stage HANDED_OVER, event, dan audit cancellation harus satu transaksi write-locked.
5. **C13/C14:** setiap perubahan lifecycle incident dan event terkait harus atomik; keputusan refund/kompensasi hanya melalui Domain D.
6. **Payment gate:** C hanya membaca B10.payment_status dari Domain D. Owner override tidak mengubah status pembayaran dan tidak membuat posting D7/D8.
7. **Loyalty:** tidak ada grant pada M4. Full handover hanya fakta durable untuk rekonsiliasi Domain E mendatang sesuai DEC-147/148.
8. **Required text:** beberapa kolom wajib hanya memakai NOT NULL tanpa CHECK trim/non-empty (contoh name/title/description/code dan snapshot labels); SQLite tetap menerima string kosong. Samakan CHECK dengan DOC-049 sebelum Room schema dikunci.
9. **Index:** indeks DOC-029 masih kandidat. Belum ada DAO query inventory/EXPLAIN QUERY PLAN sehingga daftar index belum final.
10. **Migration:** DEC-154 mengharuskan v9→v10 menolak secara atomik jika ada B10 order selain HANDED_OVER/CANCELLED. Belum ada migration Room v10 untuk diuji.

## 5. Parent schema dan bukti yang tersedia

DOC-050 mencatat inspeksi source Room v9 dan schema export 9.json:
- A2 users: UNIQUE(business_id,id).
- B10 orders: UNIQUE(business_id,id).
- B11 order_items: UNIQUE(business_id,id) dan UNIQUE(business_id,order_id,id).
- A6 audit_logs tersedia dengan candidate key tenant-aware.

Ini cukup untuk mendukung bentuk FK parent yang dirancang. Ini **tidak** membuktikan tabel anak C, trigger, indeks, migration, atau runtime.

Laporan `docs/sqlite/VALIDATION_REPORT.md` merekam GitHub Actions run #55 pada commit historis `3464f319775a1d3991d2e50ceeca2bfe09cfdea0`, bukan bukti validasi terbaru atas HEAD `main` saat audit ini. Laporan itu sendiri menyatakan batas: bukan Room migration, bukan concurrency/process-death test, bukan Android SQLite minimum-version test, dan bukan physical-device test.

## 6. Perbaikan dokumentasi yang dilakukan

- DOC-029 diperbarui dengan addendum audit final yang mengunci aturan C3, DEC-146, C8, C11/C12, C13, dan C15 serta melarang SQL rekonstruksi menjadi sumber migration.
- DOC-049/DOC-050 tetap menjadi kontrak field dan implementasi M4.
- Master Table Inventory tidak ditandai sebagai DDL PASS; status PARTIAL tetap benar karena implementasi fisik belum tersedia.
- Tidak ada perubahan source aplikasi, Room Entity/DAO, SQL rekonstruksi, migration, atau pengujian dalam audit ini.

## 7. Gerbang sebelum prompt implementasi Room v10

Wajib dilakukan oleh implementasi M4:
1. Buat Room Entity hanya untuk 13 tabel M4 Core dan cocokkan semua field dengan DOC-049.
2. Tambahkan semua candidate key/composite FK/check/index yang diwajibkan; pastikan FK ON DELETE RESTRICT dan ON UPDATE NO ACTION.
3. Terapkan lima kontrak idempotensi DEC-146 dan conflict behavior.
4. Perbaiki seluruh invariants C3/C8/C11/C12/C13/C15; jangan menyalin trigger C12 dari rekonstruksi.
5. Buat transaksi write-locked untuk handover/cancellation dan QC attempt.
6. Buat migration v9→v10 dengan DEC-154 sebagai gate pertama sebelum objek/seed v10 dibuat; gagal harus rollback dan database dapat dibuka kembali oleh aplikasi v9.
7. Buat test fresh schema, upgrade, rollback, tenant-negative, wrong-order/item/workflow/source, duplicate, retry/process-death, handover partial/full/cancel, concurrency, append-only, dan parity fresh-vs-upgraded.
8. Derive index dari DAO query dan simpan EXPLAIN QUERY PLAN.
9. Jalankan CI pada commit implementasi, lalu uji upgrade/fresh install dan skenario operasional pada Lenovo Idea Tab TB336FU. Jangan menyebut M4 PASS sebelum seluruh bukti itu tersedia.

**Status akhir audit:** SPECIFICATION PASS setelah rekonsiliasi; RECONSTRUCTED SQL FAIL sebagai basis implementasi; ROOM v10 TECH-VERIFY OPEN; physical tablet acceptance NOT RUN.
