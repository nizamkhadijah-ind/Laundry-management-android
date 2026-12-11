# Kontrak Migration Database Lokal Room v5–v10

**Status:** DESIGN READY — MIGRATION CODE NOT WRITTEN  
**Baseline:** Room v5 di main. **Target:** Room v10.

## Prasyarat yang memblokir

Schema export Room v5 telah dilacak di `app/schemas/com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase/5.json` pada commit `57aa1c76fefd5eb590b8f30acc659475e3028534`; GitHub Actions #144 lulus. Migration tetap tidak boleh ditulis sebelum isi schema v5 dan source baseline diverifikasi terhadap artifact/build Room yang sama. Jangan menyusun ulang v5 dari ingatan atau Data Dictionary.

## Rangkaian versi

| Migration | Scope | Hasil |
|---|---|---|
| 5→6 | A1–A5/A11 hardening + A6/A7 | A lengkap |
| 6→7 | B1–B15 | B lengkap |
| 7→8 | C1–C15 | C lengkap |
| 8→9 | D1–D19A dan D21–D23 | D lokal inti |
| 9→10 | G1–G17 dan G20–G25 | G lokal inti |

D20, G18, G19, dan FK G13→E26 menunggu parent domain terkait. Jangan membuat placeholder parent.

## Prosedur 5→6 — rebuild tabel A

A1–A5 dan A11 sudah ada pada v5. Karena SQLite tidak dapat menambahkan semua CHECK/UNIQUE/FK secara langsung, lakukan rebuild terkendali:

1. Ambil schema export v5 dan fixture database v5 berisi data.
2. Inventarisasi seluruh child table, index, trigger, dan FK aktual.
3. Dalam transaksi Room, buat tabel sementara dengan suffix _new sesuai target A v6.
4. Copy seluruh data dengan mapping kolom eksplisit; pertahankan ID, hash/salt PIN, waktu, dan status.
5. Validasi row count, PK, enum, nullability, dan tenant relationship.
6. Drop tabel lama child-first sesuai FK aktual v5.
7. Rename tabel _new ke nama final dan pasang index/trigger A.
8. Buat audit_logs dan onboarding_progress.
9. Jalankan foreign_key_check dan Room schema validation sebelum commit.

Urutan drop wajib mengikuti schema v5 yang dipulihkan; jangan menganggap urutan contoh tanpa memeriksa FK aktual. Jika satu validasi gagal, rollback seluruh migration.

## Migration 6→7 — Domain B

Buat B1–B15 dalam urutan dependency. Parent B6/B7 dibuat sebelum varian/fee/order item; B10 sebelum B11; B11 sebelum B12; B14 sebelum B15. Buat index setelah tabel tersedia. Jangan membuat dummy data untuk mengisi tabel.

## Migration 7→8 — Domain C

Buat C1/C2 master workflow sebelum C3 snapshot. Buat C13 incidents sebelum task yang menunjuk incident. Buat C7 sebelum C15 rework yang menunjuk QC. Buat C11 sebelum C12. Workflow default awal dibuat lewat seed transaction per business dengan version_number=1.

## Migration 8→9 — Domain D

Buat D1/D2/D3A terlebih dahulu; kemudian D3; ledger dan header transfer; sumber posting D11/D12/D8A/D21/D22; D7/D8; lalu alokasi D4/D5/D6, D13/D14, D23. Seluruh parent harus tersedia sebelum migration selesai dan foreign_key_check dijalankan.

D5/D6 ke D16/D19 memakai deferred FK. D20 belum dibuat sampai F6 tersedia.

## Migration 9→10 — Domain G

Buat G1–G3, G4/G5, G14, lalu G6. Buat reminder/notifikasi, template komunikasi, relasi lampiran, backup/restore, dan export. G13 promotion_communication_id tetap NULL sampai E26 tersedia. G18/G19 ditunda.

## Ketentuan Room

- Naikkan @Database version satu langkah per migration.
- Export schema JSON setiap versi ke direktori schema yang dilacak Git.
- Entity harus cocok dengan DDL: nama tabel/kolom, affinity, nullability, default, index, FK, onDelete/onUpdate, dan CHECK/trigger migration.
- ForeignKey D5/D6 harus deferred.
- Dilarang fallbackToDestructiveMigration.
- Dilarang menghapus/mengganti ID existing.
- Jangan menjalankan migration pada data produksi sebelum fixture test lulus.

## Acceptance migration

1. Fresh install v10 berhasil.
2. Fixture v5 berhasil naik sampai v10.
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



## Addendum kontrak slice v5→v6 — DOC-042 (11 Desember 2026)

`docs/ROOM_MIGRATION_V5_V6_CONTRACT.md` menjadi kontrak rinci migration pertama. Dokumen tersebut mengunci inventory enam tabel v5, target delapan tabel A pada v6, A6/A7 constraint, hardening A1–A5/A11, data-preservation, FK/trigger, failure atomicity, dan Android acceptance.

Poin khusus:
- A7 mengikuti DEC-121: COMPLETED dan SKIPPED wajib memiliki completed_at; NOT_STARTED dan IN_PROGRESS wajib NULL.
- A6 actor USER harus aktif saat INSERT; SYSTEM/ADMIN tidak memiliki actor_user_id.
- Audit dan mutasi bisnis ditulis dalam satu transaksi dan baru terlihat bersama setelah COMMIT.
- Rebuild wajib mengikuti dependency graph FK aktual. Jangan mengubah foreign_keys PRAGMA di tengah transaksi Room; buktikan strategi dengan instrumentation test.
- DOC-042 adalah kontrak, bukan implementasi. Migration 5→6 tetap belum ditulis dan TECH-VERIFY tetap OPEN.

