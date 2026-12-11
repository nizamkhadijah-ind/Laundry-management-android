# Kontrak Migration Database Lokal Room v5–v10

**Status:** MIGRATION 5→6 IMPLEMENTATION PRESENT / TECH-VERIFY OPEN; 6→10 DESIGN TRACKED  
**Baseline:** Room v5 di main. **Target:** Room v10.

## Prasyarat yang memblokir

Schema export Room v5 telah dilacak di `app/schemas/com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase/5.json` pada commit `57aa1c76fefd5eb590b8f30acc659475e3028534`; GitHub Actions #144 lulus. Schema v5 dan source baseline harus diverifikasi terhadap artifact/build Room yang sama. Migration v5→v6 kini sudah ada pada source, tetapi belum TECH-VERIFIED; schema export v6 dan parity fresh-vs-upgrade masih wajib dibuktikan. Jangan menyusun ulang v5 dari ingatan atau Data Dictionary.

## Rangkaian versi

| Migration | Scope | Hasil |
|---|---|---|
| 5→6 | A1–A5/A11 hardening + A6/A7 | A lengkap |
| 6→7 | B1–B15 | B lengkap |
| 7→8 | C1–C15 | C lengkap |
| 8→9 | D1–D19A dan D21–D23 | D lokal inti |
| 9→10 | G1–G17 dan G20–G25 | G lokal inti |

D20, G18, G19, dan FK G13→E26 menunggu parent domain terkait. Jangan membuat placeholder parent.

## Prosedur 5→6 — penambahan A6/A7 dan trigger hardening

**Strategi final DEC-124, dirinci pada DOC-042 §3.1, §4, dan §5:** A1–A5/A11 tidak direbuild hanya untuk menambahkan aturan CHECK. Room Entity tidak mendeklarasikan table-level CHECK; seluruh invariant enum/boolean/status-timestamp ditegakkan oleh trigger SQLite BEFORE INSERT/UPDATE yang sama pada fresh install dan upgrade. PK, FK, NOT NULL, DEFAULT, dan UNIQUE tetap native Room schema.

Urutan 5→6:
1. Verifikasi schema v5 tracked dan bandingkan struktur A1–A5/A11 dengan schema v6 hasil KSP/Room. Jika kolom, affinity, nullability, default, PK, FK, atau index berbeda, hentikan dan revisi kontrak; jangan melakukan rebuild generik.
2. Jalankan preflight FK, enum, boolean, dan pasangan status/timestamp. Data lama invalid menyebabkan rollback dengan diagnostic; jangan mengubah atau menghapus data.
3. Buat A6 `audit_logs` dan A7 `onboarding_progress` memakai DDL/index yang identik dengan Room schema export v6. A7 kosong; tidak ada audit historis sintetis.
4. Pasang seluruh trigger memakai satu installer kanonis yang juga dipakai callback fresh install. Jangan menyalin definisi trigger ke dua jalur.
5. Jalankan foreign_key_check, validasi struktur Room, dan uji parity fresh-v6 versus upgraded-v6.
6. Seluruh proses migration satu transaksi Room. Kegagalan pada tahap mana pun harus rollback ke v5 utuh.

Tidak ada rebuild tabel existing pada strategi final saat ini. Jika parity gate membuktikan struktur v5 dan target v6 berbeda, migration tidak boleh diteruskan dengan asumsi trigger cukup; perubahan strategi memerlukan revisi DOC-042 dan test tersendiri.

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
- Entity/schema export harus cocok dengan DDL: nama tabel/kolom, affinity, nullability, default, index, FK, onDelete/onUpdate. Invariant CHECK-equivalent wajib ditegakkan oleh trigger kanonis pada fresh install dan migration sesuai DOC-042; jangan menambah CHECK manual yang tidak tercermin pada Room schema.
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
- Dengan demikian, prasyarat pemulihan schema v5 telah terpenuhi. Source migration v5→v6 kini sudah ditulis; keberhasilan runtime tetap belum dibuktikan sampai schema v6, migration tests, parity, CI, dan uji fisik lulus.
- DOC-041 menetapkan acceptance A6 dan event audit M1. A7 tetap dibuat sebagai bagian schema v6 sesuai DEC-116, tetapi fitur M1-06 tidak dinyatakan selesai.



## Addendum kontrak slice v5→v6 — DOC-042 (11 Desember 2026)

`docs/ROOM_MIGRATION_V5_V6_CONTRACT.md` menjadi kontrak rinci migration pertama. Dokumen tersebut mengunci inventory enam tabel v5, target delapan tabel A pada v6, A6/A7 constraint, hardening A1–A5/A11, data-preservation, FK/trigger, failure atomicity, dan Android acceptance.

Poin khusus:
- A7 mengikuti DEC-121: COMPLETED dan SKIPPED wajib memiliki completed_at; NOT_STARTED dan IN_PROGRESS wajib NULL.
- A6 actor USER harus aktif saat INSERT; SYSTEM/ADMIN tidak memiliki actor_user_id.
- Audit dan mutasi bisnis ditulis dalam satu transaksi dan baru terlihat bersama setelah COMMIT.
- Strategi final DEC-124/DOC-042: tidak rebuild A1–A5/A11 hanya untuk CHECK; gunakan trigger CHECK-equivalent kanonis pada fresh install dan migration. Rebuild hanya dapat dipertimbangkan bila parity audit membuktikan struktur Room-managed berbeda dan kontrak direvisi.
- Jangan mengubah foreign_keys PRAGMA di tengah transaksi Room; buktikan migration dan fresh-vs-upgrade parity dengan instrumentation test.
- DOC-042 adalah kontrak; source migration 5→6 sudah ada tetapi TECH-VERIFY tetap OPEN.



## Addendum status implementasi v5→v6 dan parity — 11 Desember 2026

Pada source HEAD yang diaudit `1fe013adf89b21c565131cbe56b93902e0b04aa9`, Room v6, `MIGRATION_5_6`, Entity/DAO A6/A7, dan trigger installer sudah tersedia. Strategi final untuk v5→v6 kini mengikuti DOC-042: tidak rebuild A1–A5/A11 hanya untuk CHECK; gunakan trigger CHECK-equivalent dengan installer yang sama pada fresh install dan migration. Schema v6 sudah dihasilkan sebagai CI artifact pada run PR #189 (`48691125421`) commit `9206c4879c714f7a5c77e942700b650fbe3a9672`; unit tests, assembleDebug, dan schema v6 check lulus. Namun `6.json` belum terlacak di Git, parity test fresh-vs-upgrade, migration/rollback acceptance khusus, dan acceptance perangkat belum dibuktikan. Karena itu migration implementation PRESENT tetapi TECH-VERIFY OPEN.
