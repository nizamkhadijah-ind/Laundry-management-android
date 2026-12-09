# Verification Matrix & Plan — Zamira Wash

Tanggal: 2026-12-10  
Branch acuan: `main`  
Status: **OPEN — inventaris dokumen sudah ditriase; verifikasi isi per dokumen belum selesai.**

## 1. Tujuan dan batas

Dokumen ini menetapkan dokumen mana yang harus diverifikasi, bukti apa yang diperlukan, urutan kerjanya, dan kapan sebuah dokumen boleh dinyatakan VERIFIED. Fokusnya menyelesaikan dokumen yang menjadi dasar spesifikasi dan implementasi MVP. Tidak membuka fitur atau domain baru.

Verifikasi dibedakan menjadi:
- **Source verification:** klaim/keputusan cocok dengan pesan pengguna pada transkrip asli; rekomendasi assistant tidak otomatis menjadi keputusan.
- **Cross-document verification:** istilah, aturan, batas MVP, nama tabel, relasi, dan status konsisten antar dokumen.
- **Technical verification:** tipe data, PK/FK, constraint, index, transaksi, migration, serta kecocokan dengan Room/DDL yang benar-benar ada.
- **Implementation evidence:** build/test/perangkat hanya dapat dinyatakan lulus jika bukti aktual tersedia. Dokumen test bukan bukti test sudah dijalankan.

## 2. Prioritas dokumen

| Prioritas | ID | Dokumen aktif | Yang harus diverifikasi | Temuan awal | Status |
|---|---|---|---|---|---|
| P0 | DOC-013 | `DECISION_REGISTER.md` | Status APPROVED-USER vs baseline; tautan pesan sumber; keputusan OPEN/DEFERRED; nomor dan tanggal keputusan | Beberapa keputusan berstatus APPROVED-BASELINE tanpa rujukan persetujuan eksplisit; DEC-059 memakai angka sebelum master terkoreksi; ditemukan literal `\\n\\n` pada heading bagian terakhir yang merusak format Markdown | OPEN |
| P0 | DOC-005 | `ERD_INDUK_FINAL.md`, `DATABASE_ERD.md`, `DATABASE_PHYSICAL_SPECIFICATION.md` | Inventaris nama unik; lokasi LOCAL/SERVER; pemilik domain; relasi; cardinality; composite FK; delete/update; index; constraint; migration boundary | Daftar tabel ERD dan ownership telah diselaraskan first pass (141 LOCAL+32 SERVER); relasi, cardinality, composite FK, delete/update, index dan constraints masih perlu audit | OPEN |
| P0 | DOC-006 | `DATA_DICTIONARY_FINAL.md`, `DATA_DICTIONARY_GROUP_A.md` | Satu definisi kanonis per tabel; ID/domain; kolom; tipe; nullability/default; PK/FK; unique/check/index; relasi | E27/E28 dan H-L07/H-L08 telah dipulihkan; A8–A10 masih memiliki variasi field terhadap G1–G3; `app_update_records` belum memiliki definisi DD; seluruh relasi/constraints perlu audit | OPEN |
| P0 | — | `MASTER_TABLE_INVENTORY.md` | 173 physical identities (172 distinct names); source per table; domain owner; database location; approval status; ERD/DD sync | Owner konflik sudah diputuskan; master masih worklist sampai seluruh definisi, relasi, dan daftar ERD/DD cocok | OPEN |
| P0 | DOC-009 | `BUSINESS_RULES.md` | Aturan transaksi/ledger, order, payment, handover, reward, stock, tenant, offline; keputusan terbuka | Cakupan pembayaran lintas order/customer, deposit, saldo titipan, piutang, multi-akun dan koreksi kini diselaraskan dengan keputusan eksplisit 7 Des 2026; schema masih memiliki gap. FIFO/unit/preset/ekonomi mitra tetap OPEN | OPEN |
| P0 | DOC-004 | `FUNCTIONAL_SPECIFICATION_A-H.md` | Alur per domain; aktor/permission; validasi; state; error/offline; sinkronisasi aturan dengan business rules dan schema | Domain D diperbarui mengikuti keputusan pembayaran komprehensif; payer terstruktur, grouping multi-metode, transfer saldo titipan, dan koreksi akun masih perlu rancangan fisik. Domain B tetap perlu rekonsiliasi | OPEN |
| P0 | DOC-003 | `MVP_SCOPE_AND_ACCEPTANCE.md` | Batas MVP vs lanjutan; acceptance per fitur; dependency; bukti penerimaan | Cakupan keuangan diperluas sesuai keputusan eksplisit; acceptance rinci lintas pelanggan, saldo, piutang, akun, dan koreksi masih harus diturunkan menjadi test case | OPEN |
| P1 | DOC-001 | `PRODUCT_SPECIFICATION.md`, `PROJECT_BASELINE.md` | Visi, model bisnis, peran, fitur, aturan pelanggan/CRM, nota, loyalty, partner, inventory; semua keputusan pengguna | Beberapa default dan batas ekonomi belum final; baseline dan product spec perlu pemeriksaan silang | OPEN |
| P1 | DOC-002 | `IMPLEMENTATION_ROADMAP.md`, bagian roadmap pada Product Spec | Urutan milestone, dependency, status aktual, acceptance gate | Roadmap menyatakan M0–M6 belum dimulai, sementara repository sudah berisi kode Android dan Room schema; status milestone wajib dicocokkan ke commit dan bukti, tidak boleh diasumsikan | OPEN |
| P1 | DOC-007 | `SYSTEM_ARCHITECTURE.md` | Offline-first, boundary lokal/server, layer, tenant, keamanan, storage, performa perangkat | Backend/hosting/auth server belum diputuskan; SQLCipher atau enkripsi DB lokal belum dipilih | OPEN |
| P1 | DOC-010 | `SECURITY_PRIVACY_BACKUP.md` | PIN/KDF, lockout, session, permission enforcement, PII, retention, backup encryption/recovery | Parameter KDF/backoff/lock/recovery, retensi, format dan enkripsi backup belum final | OPEN |
| P1 | DOC-011 | `UI_UX_SPECIFICATION.md` | Navigasi, tema, state layar, validasi, responsive, alur per milestone | Detail wireflow/permission per layar belum lengkap; ada catatan konflik Dark/System dengan baseline tema terang | OPEN |
| P1 | DOC-012 | `TEST_STRATEGY_ACCEPTANCE_MATRIX.md` | Traceability requirement→test, skenario negatif, release gate, bukti aktual | Matriks awal tersedia; test case rinci dan bukti eksekusi harus dibuat per milestone; jangan menyatakan PASS dari dokumen saja | OPEN |
| P1 | DOC-015 | `OPEN_ISSUES_RISK_REGISTER.md` | Issue masih relevan, prioritas, mitigasi, dependency, status | R-DB-03 masih memakai hitungan lama; perlu merujuk master terbaru; ditemukan literal `\\n` di dalam tabel yang merusak satu baris Markdown | OPEN |
| P1 | DOC-014 | `CHANGE_LOG.md` | Riwayat revisi, tanggal efektif, perubahan keputusan, commit dan sumber | Dokumen menyebut tanggal/revisi inventaris dan tema yang belum dipastikan; perlu cocokkan ke transkrip/commit | OPEN |
| P2 | DOC-008 | `API_SYNC_CONTRACT.md` | Semantik idempotency, error, auth, versioning, tenant, endpoint/payload | Arsitektur kontrak dasar tersedia; endpoint/payload belum dibekukan dan sinkronisasi penuh bukan dependensi MVP lokal pertama | OPEN — verifikasi baseline saja; detail ditunda |
| P2 | — | `README.md`, `docs/arsip-chat-lama/README.md`, status dokumen | Indeks, tautan, klaim status, versi sumber, batas arsip | Harus mencerminkan status verifikasi, bukan hanya status file tersimpan | OPEN |
| P2 | — | Arsip Domain A–H, peta transkrip, 3 file fragmen SQL, audit pemulihan | Kecocokan dengan 36 percakapan; provenance; pengulangan; batas SQL historis | Arsip C–H adalah rekonstruksi, bukan verbatim; 76 fragmen SQL bukan migration lengkap | OPEN — validasi sumber/arsip |

## 2A. Temuan source verification yang sudah dikonfirmasi

Transkrip mentah `Rancang Aplikasi Laundry (7)` tanggal 7 Desember 2026 telah diperiksa pada rangkaian pesan pembayaran. Pengguna secara eksplisit menyetujui metode pembayaran yang dapat dikonfigurasi, pembayaran gabungan/metode campuran, pembayaran lintas pesanan dan lintas pelanggan, payer pihak ketiga, deposit, saldo titipan, piutang, refund, pengeluaran, transfer akun, setoran/penarikan, serta koreksi beralasan dan audit. Keputusan dicatat sebagai DEC-068–DEC-071.

Dokumen Product Specification, MVP Scope, Functional Specification, dan Business Rules telah diselaraskan pada tingkat ruang lingkup. Data Dictionary D5, D6, D13–D19 dan D21 telah diselaraskan dengan keputusan keuangan; B2–B4 (`customer_notes`, `customer_preferences`, `customer_follow_ups`) juga dikoreksi menjadi MVP Inti sesuai keputusan CRM sederhana. Master inventory kini memakai kunci database-qualified: 173 identitas fisik/172 nama berbeda. **Ini belum berarti skema fisiknya lulus:** grouping satu proses pembayaran multi-metode, identitas payer terstruktur, transfer saldo titipan antar pelanggan, sumber transaksi koreksi akun, dan field credit limit per customer masih harus dirancang dan diverifikasi. Risk Register mencatat R-FIN-01 sampai R-FIN-04.

## 3. Urutan kerja verifikasi

### Tahap V1 — Sumber keputusan dan batas MVP
1. Cocokkan Decision Register dengan transkrip asli. Hanya pesan pengguna yang jelas menyetujui keputusan boleh berstatus APPROVED-USER.
2. Verifikasi Product Specification dan Project Baseline terhadap keputusan tersebut.
3. Selaraskan MVP Scope, Business Rules, dan Functional Specification.
4. Catat keputusan yang memang belum dibuat sebagai OPEN/DEFERRED; jangan mengisinya dengan rekomendasi sepihak.

**Gate V1:** tidak ada konflik keputusan pengguna, rekomendasi assistant, dan aturan baseline yang tersembunyi.

### Tahap V2 — Database kanonis
1. Verifikasi Master Table Inventory terhadap ERD dan Data Dictionary.
2. Telusuri sumber transkrip untuk setiap konflik domain/lokasi.
3. Tentukan satu nama tabel fisik, satu pemilik domain, dan satu database untuk setiap tabel.
4. Selaraskan ERD, Data Dictionary, Database ERD, Inventory historis, dan Physical Specification.
5. Audit kolom, tipe, PK/FK/composite FK, unique/check, index, nullability/default, dan delete/update policy.

**Gate V2:** satu inventaris kanonis; tidak ada tabel ganda atau FK lintas database yang tidak sah; seluruh definisi MVP siap diturunkan menjadi DDL.

### Tahap V3 — Arsitektur, keamanan, UI dan pengujian
1. Pastikan arsitektur tidak bertentangan dengan batas offline-first dan database lokal/server.
2. Tutup parameter keamanan yang diperlukan sebelum fitur sensitif dirilis.
3. Lengkapi state/alur UI sesuai Functional Specification.
4. Turunkan acceptance test yang dapat dieksekusi dan bukti perangkat fisik.

**Gate V3:** spesifikasi implementasi MVP tidak memiliki celah kritis; keputusan lanjutan yang belum dibutuhkan tetap ditunda secara eksplisit.

### Tahap V4 — Sinkronisasi dan penguncian dokumen
1. Perbarui Roadmap, Risk Register, Change Log, README, dan status DOC-001–015.
2. Pastikan semua tautan dan nomor dokumen benar.
3. Bekukan versi dokumen yang sudah VERIFIED; perubahan berikutnya melalui Decision Register dan Change Log.

## 4. Kriteria status

- **STORED:** file tersimpan di GitHub.
- **SOURCE-VERIFIED:** isi penting cocok dengan pesan pengguna/transkrip atau sumber teknis yang ditetapkan.
- **CROSS-VERIFIED:** tidak bertentangan dengan dokumen induk lain.
- **TECH-VERIFIED:** definisi teknis diperiksa; untuk schema, termasuk constraint dan relasi.
- **APPROVED-USER:** keputusan eksplisit pengguna, bukan hasil audit assistant.
- **FINAL:** seluruh gerbang yang relevan lulus dan status di atas dicatat. File tidak menjadi FINAL hanya karena namanya mengandung kata FINAL.

## 5. Batas eksekusi

- Tidak mengubah keputusan produk/database yang belum mendapat persetujuan.
- Ownership yang telah disahkan boleh direlokasi dalam dokumen; jangan membuat DDL/migration tanpa audit kolom, relasi, dan dampaknya.
- Tidak membuat DDL/migration dari arsip SQL historis.
- Tidak menjalankan workflow/build/test tanpa izin dan bukti aktual.
- Setiap koreksi dokumen harus memperbarui indeks, status, Decision Register, dan Change Log bila relevan.
- Pekerjaan dimulai dari V1 dan V2; dokumen P2 tidak boleh memperlebar scope MVP.


## 2B. Keputusan ownership yang sudah disahkan dan pekerjaan tersisa

Pengguna menyetujui rekomendasi teknis pada 2026-12-10. Tidak ada lagi pertanyaan kepada pengguna tentang tiga konflik ownership tersebut.

1. Tiga tabel pengaturan berada di G LOCAL; A8–A10 adalah definisi duplikat historis yang harus dibandingkan lalu dipensiunkan.
2. `central_approval_request_queue` berada di H LOCAL; `supplier_payments` hanya D LOCAL; `inventory_batch_allocations` berada di F LOCAL.
3. Domain H memakai 8 LOCAL+30 SERVER; Domain E memuat 26 LOCAL+2 SERVER, termasuk aturan mitra cache/authoritative dan katalog reward pusat. Cache pengumuman dan acknowledgement queue berada di H LOCAL; nama server acknowledgement adalah `announcement_acknowledgements`.

**Tugas verifikasi berikutnya:** audit variasi field A8–A10/G1–G3, telusuri kebutuhan `app_update_records`, lalu periksa seluruh PK/FK/composite FK, unique/check, index, nullability/default, dan delete/update policy. Daftar tabel yang selaras belum berarti schema sudah TECH-VERIFIED.
