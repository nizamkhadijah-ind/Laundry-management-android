# Laporan Validasi Struktur SQLite — A/B/C/D/G

**Tanggal:** 11 Desember 2026  
**Runtime:** Python sqlite3 / SQLite 3.46.1  
**Target:** 86 tabel lokal A/B/C/D/G

## Hasil

| Pemeriksaan | Hasil |
|---|---:|
| CREATE TABLE | PASS — 86 tabel |
| Index | 141 |
| Trigger | 181 |
| PRAGMA foreign_key_check | PASS — 0 pelanggaran |
| Behavioral smoke test terpilih | PASS |

Smoke test mencakup invariant OWNER aktif terakhir dan sesi aktif per device; audit append-only; tenant-aware FK; source XOR rework; payment D7/D8; order allocation; deferred D5–D16 TOP_UP pairing; deposit transfer OUT/IN; account transfer D7 + dua D8; cash-count adjustment; penolakan SAF URI G14; receipt immutable; consent promosi; backup FULL dengan attachment mapping; export completion.

## Interpretasi dan batas bukti

Hasil membuktikan kumpulan DDL yang diuji dapat dibuat pada SQLite 3.46.1 dan foreign_key_check awal kosong. Smoke test membuktikan beberapa alur kritis, bukan seluruh kombinasi constraint, konkurensi, migration, atau perilaku Android.

Tidak dibuktikan:
- Room Entity dan DAO cocok dengan DDL;
- migration v5→v10 sudah ditulis/dijalankan;
- Room schema validation lulus;
- SQLite versi perangkat Android target berperilaku identik;
- concurrency/crash test lulus;
- APK/build aplikasi berhasil.

**Status:** STRUCTURAL VALIDATION PASS / BEHAVIORAL SMOKE TEST PASS / ROOM TECH-VERIFY OPEN / ANDROID DEVICE VERIFY OPEN.

## Catatan artefak yang dibackup
PR ini membackup kontrak schema, kamus data, ERD, urutan migration, test matrix, dan laporan hasil validasi. Source SQL DDL lengkap yang dipakai untuk menghitung 86 tabel/141 index/181 trigger belum disimpan sebagai file .sql terpisah di repository. Karena itu hasil validasi bersifat bukti sesi kerja, belum reproducible dari checkout repository. Sebelum menyatakan paket DDL siap implementasi, source SQL harus dibentuk sebagai artefak versioned dan menjalani ulang seluruh validasi dari file repository. Tidak ada klaim bahwa Room migration sudah dibuat.


## Koreksi status setelah audit Domain D/G — 15 Desember 2026

Artefak source SQL kini tersedia dan diperbarui:
- `docs/sqlite/domain_d_schema_reconstruction.sql`
- `docs/sqlite/domain_g_schema_reconstruction.sql`
- `docs/sqlite/validate_reconstructed_schema.py`

Pernyataan lama bahwa source SQL tidak disimpan di repository sudah tidak berlaku. Namun laporan angka lama (86 tabel/141 index/181 trigger dan status structural/behavioral PASS) berasal dari snapshot sebelumnya. Karena DDL dan validator telah berubah, angka tersebut **HISTORICAL — NOT RE-VERIFIED** sampai script dijalankan ulang dari checkout `main`.

Validator telah ditambah cross-check kontrak DEC-108/149/157–162 dan ekspektasi FK D4. Belum ada hasil eksekusi baru yang diklaim pada addendum ini. Room v11, migration v11→v12/v12→v13/v13→v14, schema export, upgrade database nyata, CI, dan uji fisik tetap OPEN.


### Static source integrity recheck — after duplicate-trigger cleanup

Pemeriksaan statis source setelah koreksi:
- Jumlah CREATE TABLE per file: A=8, B=15, C=15, D=25, G=23 (sesuai inventory validator 86 tabel).
- Trigger definitions: A=6, B=6, C=11, D=104, G=48.
- Tidak ada nama trigger duplikat pada gabungan A/B/C/D/G.
- Tidak ada nama index duplikat di file D/G.
- Seluruh nama pada REQUIRED_TRIGGERS ditemukan pada source SQL A/B/C/D/G.
- D4 expected FK component count pada validator telah disesuaikan menjadi 8 setelah penambahan requester/approver composite FK.

Ini hanya source-text/static integrity check. Ini **bukan** hasil eksekusi SQLite: parser SQL, candidate key, FK enforcement, duplicate UNIQUE signatures, trigger execution order, smoke tests, dan negative tests tetap belum dijalankan setelah koreksi.


Pemeriksaan statis tambahan setelah revisi D3A/D16/D19 dan D7: D3A completion trigger kini mengizinkan settlement deposit/kredit-only tanpa membuat D7/D8 palsu; D16/D19 TOP_UP dan PAYMENT mensyaratkan settlement_id; D7 supplier_payment_id tetap reserved NULL. Seluruh cross-check teks ini lolos. Validator SQLite belum dijalankan.

### Addendum audit lanjutan D17 dan G1/G2 — 15 Desember 2026

- Validator G14 negative test diperbaiki agar mengharapkan pesan trigger aktual untuk SAF URI/path tidak valid, bukan pesan CHECK generik.
- Validator ditambah skenario D17: duplicate transfer_number per business, duplicate idempotency_key, pasangan ledger OUT/IN, hasil saldo kedua deposit, penolakan completion tanpa pasangan, dan immutable setelah COMPLETED. Pada saat addendum ini dibuat skenario tersebut belum dieksekusi; hasil run #62 di bawah kemudian membuktikan skenario-skenario itu PASS.
- X-21: trigger G1 memeriksa current value terhadap latest G2 saat G1 di-update, tetapi insert G2 yang berdiri sendiri masih dapat meninggalkan current/history mismatch. G1/G2 harus ditulis hanya melalui repository/DAO transaction; integration test wajib membuktikan rollback dan parity.
- X-20: D17 DDL menegakkan transfer_number NOT NULL + UNIQUE, tetapi belum membuktikan nomor berasal dari counter G3. Alokasi G3 + insert header D17 wajib satu repository/DAO transaction; uji commit, rollback, dan idempotent replay masih OPEN.
- Tidak ada hasil eksekusi validator baru yang diklaim. Desktop SQLite validator, Room migration, Android SQLite, concurrency, filesystem, dan tablet fisik tetap belum diverifikasi.

### Hasil eksekusi GitHub Actions — 15 Desember 2026

**PASS — Desktop SQLite structural + focused constraint validation**

- Workflow: `Reconstructed SQLite schema validation`, run #58, run ID `49536857042`.
- Commit yang diuji: `1a17933baef19fcb99fe69bf1d69a3e867f50afb`.
- Runtime SQLite 3.46.1; domain A/B/C/D/G masing-masing 8/15/15/25/23 tabel (total 86).
- 203 FK constraints / 399 FK columns; 284 CHECK constraints; 52 indexes; 175 triggers.
- Semua FK parent key valid; `PRAGMA foreign_key_check`: 0 pelanggaran.
- Semua pemeriksaan inventory, schema contract, trigger inventory, serta focused negative tests lulus.
- D17 behavioral checks lulus: transfer_number uniqueness, idempotency key uniqueness, paired OUT/IN ledger, resulting balances, terminal immutability, dan penolakan completion tanpa pasangan ledger.
- Validator memperbaiki dua test expectation berdasarkan pesan trigger aktual: G2 append-only dan urutan guard D8 source-account.

**Batas hasil:** ini membuktikan DDL rekonstruksi dapat dieksekusi pada desktop SQLite 3.46.1 dan focused constraint tests yang tercantum lulus. Ini tidak membuktikan Room migration atau Android SQLite runtime, concurrency, filesystem, maupun uji perangkat fisik. D17 G3 counter allocation + header insert atomicity masih perlu integration test repository/DAO; G1/G2 paired write + rollback juga masih perlu integration test repository/DAO. Keduanya tetap TECH-VERIFY OPEN.

**Catatan kualitas test D8 (historis):** skenario orphan hanya membuktikan guard akun-sumber. Gap itu telah ditutup oleh test valid-source/non-POSTED yang lulus pada run #62; lihat addendum terbaru di bawah.

### Pembaruan hasil validator — run #62 — 15 Desember 2026

- Workflow `Reconstructed SQLite schema validation`, run ID `49538255630`, commit `3f44263890ca0d46cd8526e9e20257dd77f6856d`: **SUCCESS**.
- D8 negative test baru lulus: sumber pembayaran, akun, amount, dan direction valid, tetapi D7 berstatus `REVERSED`; D8 menolak dengan guard status POSTED yang benar. Ini menutup gap test yang dijelaskan pada catatan D8 sebelumnya.
- D17 focused behavioral tests juga dijalankan dan lulus pada validator yang sama: uniqueness `transfer_number`, idempotency, pasangan ledger OUT/IN, saldo, terminal immutability, dan completion tanpa pasangan.
- Hasil ini terbatas pada desktop SQLite 3.46.1. Tidak membuktikan Room migration, DAO transaction, concurrency, Android SQLite, atau tablet.

**Status X-20:** source DDL/constraint dan focused D17 behavior tervalidasi; penggunaan allocator G3 `DEPOSIT_TRANSFER` + header insert dalam satu transaksi Room/DAO belum diuji karena implementasi D17 belum tersedia. Wajib test commit, rollback tanpa sequence/header parsial, dan idempotent replay tanpa nomor kedua.

**Status X-21:** DDL G1/G2 masih tidak mencegah insert G2 yang berdiri sendiri. Satu repository/DAO transaction harus memperbarui G1 + menambah G2 + audit A6, dengan rollback pada kegagalan setiap langkah, version sequence, dan current/history parity. Belum ada implementasi G1/G2 pada baseline Room v11 untuk diuji.

**Kesimpulan:** Desktop SQLite DDL + focused constraints **PASS**. X-20/X-21 application transaction, Room v11→v12→v13, schema export, Android runtime, dan physical tablet tetap **OPEN / NOT IMPLEMENTED OR NOT VERIFIED**.

### Re-run pada HEAD main setelah sinkronisasi dokumen — 15 Desember 2026

Workflow SQLite run #66, ID `49538651542`, menguji HEAD `5dad9f9f7644fa97e2f2bcdd2183ac063cf05dad` dan kembali **SUCCESS**. Dengan demikian, seluruh source SQL + validator yang ada pada HEAD dokumentasi saat ini lulus eksekusi ulang. Run #62 tetap menjadi bukti spesifik saat D8 valid-source/non-POSTED test pertama kali ditambahkan; run #66 membuktikan keadaan terbaru main tidak merusak validasi tersebut.
