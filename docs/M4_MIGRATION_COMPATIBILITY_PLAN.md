# DOC-051 — M4 Migration & Compatibility Plan

**Status:** v9→v10 IMPLEMENTED; v10→v11 SPECIFICATION APPROVED / IMPLEMENTATION PENDING.
**Current Room baseline:** v10 (commit 95b4f6ff683a6e7123141595cb921adcea7936a2; CI run #701 success).
**Next target:** Room v11 — C16 order_handover_cancellations.
**Normative:** DOC-050, DOC-049, DOC-029, DOC-036, DOC-037, DEC-146–156, Verification Matrix.

## 1. Version contract

| Transition | Scope | Status |
|---|---|---|
| v1→v7 | Historical schema chain | Implemented; immutable |
| v7→v8 | G3 document number sequence | Implemented; immutable |
| v8→v9 | H2 + E11–E15 M3 slice | Implemented; immutable |
| v9→v10 | C1–C8 + C11–C15, Domain C M4 Core | IMPLEMENTED; CI #701 PASS; physical migration acceptance pending |
| v10→v11 | C16 order_handover_cancellations only | SPECIFICATION APPROVED; NOT IMPLEMENTED |
| v11→v12 | Domain D migration | Planned; follows DEC-155 |
| v12→v13 | Domain G1/G2 migration | Planned; follows DEC-155 |

Migration v1→v10 tidak boleh diedit, di-squash, dinomori ulang, atau ditulis ulang. DEC-155 menggantikan hanya alokasi versi Domain D/G pada DEC-127. Kontrak bisnis dan schema Domain D/G tetap. Jangan gabungkan C16 dan Domain D dalam satu migration.

## 2. Verified current v10 evidence

- Room v10 dan migration v9→v10 ada pada main di commit 95b4f6ff683a6e7123141595cb921adcea7936a2.
- CI run #701 (49397021984) sukses, termasuk build, unit tests, schema v10 guard, dan artifact upload.
- Migration v9→v10 menerapkan DEC-154 fail-fast gate, membuat tabel/index/trigger Domain C, seed Medium workflow, FK pre/postflight, dan migration rollback/schema parity tests.
- CI success bukan physical migration acceptance. Upgrade terkontrol dari database v9 nyata pada perangkat masih pending.
- Implementasi v9→v10 adalah baseline historis; spesifikasi v11 ini tidak mengizinkan perubahan padanya.

## 3. v10→v11 scope

Buat hanya C16 order_handover_cancellations dan index/trigger wajib. Jangan membuat ulang C1–C8/C11–C15, mengubah A/B/C10, menambah loyalty tables, atau memasukkan Domain D/G. Pertahankan seluruh data v10 dan canonical triggers/indexes. DOC-049/DOC-050 C16 addenda dan DEC-156 menjadi kontrak normatif.

Sebelum coding, verifikasi schema export v10 serta composite candidate keys C11 (business_id,id) dan A2 (business_id,id); pastikan migration chain v1→v10 terdaftar; pastikan backup/restore dan fixture dapat mempertahankan data C11/C12/A6/A2. Jika candidate key parent tidak tersedia, hentikan; jangan melemahkan FK tenant-aware.

## 4. Atomicity and data preservation

Migration v10→v11 satu transaksi Room/SQLite. Buat C16 dan objek pendukung saja; jangan mutasi C11/C12/A6 atau membuat histori cancellation sintetis. C11 yang sudah CANCELLED adalah histori dan tidak diberi C16 palsu. Retry atas pembatalan historis pra-v11 tidak dapat direplay kecuali record C16 memang tersimpan; batas ini harus diterima secara eksplisit.

Pertahankan seluruh data v10 dan lulus foreign_key_check/integrity_check. Fresh v11 dan migrated v10→v11 harus parity pada Room identity hash, CREATE TABLE SQL, kolom, FK, indeks, trigger, dan table SQL.

## 5. Runtime cancellation transaction

Insert C16, C11 COMPLETED→CANCELLED, C12 active aggregate recalculation, C3/C4 lifecycle, B10 mapping, dan A6 audit harus commit/rollback bersama. Validasi actor/tenant/permission sebelum replay response. Key/hash sama = replay; key sama/hash berbeda = conflict; key berbeda untuk handover CANCELLED = StateConflict. Race/unique conflict diselesaikan dengan membaca ulang C16 tanpa side effect berulang.

## 6. Required v10→v11 acceptance

- Upgrade v10 kosong dan berisi data.
- Seluruh data v10 tetap; tidak ada C16 sintetis untuk histori lama.
- C11 COMPLETED/CANCELLED tetap tidak berubah oleh migration.
- Composite FK menolak handover/actor lintas business.
- UNIQUE key dan handover, CHECK hash/reason/key, append-only UPDATE/DELETE diuji.
- Failure injection pada DDL/index/trigger rollback penuh ke v10 yang dapat dibuka aplikasi v10.
- Fresh v11 vs migrated v11 schema parity lulus.
- Runtime tests mencakup replay, hash conflict, state conflict, race/concurrency, audit exactly-once, dan rollback tiap side-effect boundary.
- Physical tablet test menggunakan salinan/backup terverifikasi database v10; jangan menguji satu-satunya database produksi.

Jangan klaim implementasi v10→v11, CI, atau physical acceptance sebelum ada bukti independen.
