# Arsip Perancangan dari Transkrip Chat Lama

Tanggal pemulihan: 2026-12-09  
Sumber: ekspor percakapan ChatGPT yang diunggah pengguna.  
Branch tujuan: `main`.

## Cara membaca status

- **LULUS PEMBAHASAN**: topik dan keputusan utamanya telah dibahas secara substansial di chat lama dan memiliki dokumen aktif di `docs/`. Status ini bukan persetujuan bahwa seluruh detail sudah benar secara teknis atau siap dieksekusi.
- **KURANG PEMBAHASAN**: topik pernah dibahas, tetapi rincian, acceptance criteria, kontrak, atau keputusan final belum lengkap.
- **TERSEBAR / BELUM DIREGISTER**: keputusan dan pembahasan ada di beberapa percakapan, tetapi belum dikonsolidasikan menjadi dokumen kendali yang utuh.

## Daftar 15 dokumen induk yang disebut dalam chat lama

| ID | Dokumen | Status pembahasan | Dokumen aktif / lokasi |
|---|---|---|---|
| DOC-001 | Product Vision & Business Model | **LULUS PEMBAHASAN** | `docs/PRODUCT_SPECIFICATION.md`, `docs/PROJECT_BASELINE.md` |
| DOC-002 | Product Feature Map & Roadmap | **LULUS PEMBAHASAN** | `docs/IMPLEMENTATION_ROADMAP.md`, `docs/PRODUCT_SPECIFICATION.md` |
| DOC-003 | MVP Scope & Acceptance Criteria | **KURANG PEMBAHASAN** | Scope MVP ada di `docs/PRODUCT_SPECIFICATION.md`; acceptance criteria per fitur belum lengkap |
| DOC-004 | Functional Specification A–H | **KURANG PEMBAHASAN** | Aturan dan cakupan domain tersebar; belum menjadi spesifikasi fungsional lengkap per modul |
| DOC-005 | Database Architecture & ERD | **LULUS PEMBAHASAN** | `docs/DATABASE_ERD.md`, `docs/ERD_INDUK_FINAL.md`, `docs/DATABASE_PHYSICAL_SPECIFICATION.md` |
| DOC-006 | Data Dictionary A–H | **LULUS PEMBAHASAN** | `docs/DATA_DICTIONARY_FINAL.md`, `docs/DATA_DICTIONARY_GROUP_A.md` |
| DOC-007 | Technical Architecture | **LULUS PEMBAHASAN** | `docs/SYSTEM_ARCHITECTURE.md`, `docs/PROJECT_BASELINE.md` |
| DOC-008 | API & Synchronization Contract | **KURANG PEMBAHASAN** | Konsep sinkronisasi ada; endpoint, payload, konflik, retry, idempotency, dan versi kontrak belum final |
| DOC-009 | Business Rules Catalog | **LULUS PEMBAHASAN** | `docs/BUSINESS_RULES.md` |
| DOC-010 | Security, Privacy & Backup Specification | **KURANG PEMBAHASAN** | Keputusan keamanan dan backup tersebar; belum lengkap sebagai spesifikasi yang dapat diuji |
| DOC-011 | UI/UX Navigation & Interaction Specification | **KURANG PEMBAHASAN** | Navigasi dan sejumlah interaksi dibahas; spesifikasi layar, state, validasi, dan edge case belum lengkap |
| DOC-012 | Test Strategy & Acceptance Matrix | **KURANG PEMBAHASAN** | Prinsip pengujian dibahas; matriks requirement-rule-data-test dan kriteria lulus belum lengkap |
| DOC-013 | Decision Register | **TERSEBAR / BELUM DIREGISTER** | Keputusan ada di percakapan dan dokumen; belum ada register tunggal dengan ID, tanggal, status, dan dampak |
| DOC-014 | Change Log | **TERSEBAR / BELUM DIREGISTER** | Riwayat commit tersedia di Git; perubahan keputusan produk belum dicatat secara konsisten dalam change log |
| DOC-015 | Open Issues & Risk Register | **TERSEBAR / BELUM DIREGISTER** | Isu dan risiko disebut dalam diskusi; belum ada daftar terpusat dengan owner, prioritas, mitigasi, dan status |

## Catatan penting tentang DDL

DDL **memang dibahas** dalam transkrip. Pemindaian teks menemukan contoh `CREATE TABLE`, `CREATE INDEX`, dan `ALTER TABLE`, termasuk rancangan Room/SQLite dan PostgreSQL. Lokasi contoh penting di transkrip antara lain:

- Baris sekitar 21.197 dan 59.644: contoh awal tabel pelanggan dan pesanan.
- Baris sekitar 71.624: pelanggan dan catatan pelanggan.
- Baris sekitar 96.626–96.791: blueprint Room Domain A dan PostgreSQL untuk registrasi/paket.
- Baris sekitar 96.903–98.608: contoh DDL domain pelanggan, layanan, pesanan, item pesanan, akun keuangan, dan pembayaran.
- Baris sekitar 130.593–130.699: revisi/kelanjutan blueprint Domain A, termasuk sesi pengguna dan onboarding.

Angka temuan pemindaian pada salinan teks: 33 kemunculan `CREATE TABLE`, 33 kemunculan `CREATE INDEX`, 1 kemunculan `ALTER TABLE`. Kemunculan dapat mencakup revisi atau contoh berulang, jadi **bukan** jumlah tabel final.

### Status DDL

**KURANG PEMBAHASAN UNTUK DIANGGAP FINAL / BELUM LULUS VALIDASI.** DDL pernah dirancang, tetapi perlu rekonsiliasi per versi dengan ERD dan Data Dictionary, pemisahan Room/SQLite lokal dari PostgreSQL server, pemeriksaan seluruh constraint/index, serta uji migrasi dan eksekusi. Jangan mengeksekusi potongan SQL dari transkrip secara langsung.

## Urutan pemulihan yang disarankan

1. Pulihkan DDL dari percakapan berdasarkan urutan waktu dan revisinya; jangan mencampur draft lama dengan versi terakhir.
2. Cocokkan DDL lokal dengan ERD/Data Dictionary lokal.
3. Cocokkan DDL server secara terpisah dengan desain server.
4. Tandai tiap tabel/kolom/constraint: disepakati, berubah, belum diputuskan, atau perlu validasi.
5. Setelah bagian yang menjadi dependensi milestone aktif tervalidasi, lanjutkan implementasi. Dokumen yang belum lengkap tidak boleh menahan implementasi fitur yang dependensinya sudah jelas.

## Batas klaim

Arsip ini adalah indeks pemulihan dan penilaian kelengkapan pembahasan, bukan pengganti transkrip asli, bukan DDL final, dan bukan bukti bahwa semua isi dokumen aktif sudah diaudit ulang baris demi baris. Dokumen aktif yang sudah ada tidak ditimpa oleh arsip ini.
