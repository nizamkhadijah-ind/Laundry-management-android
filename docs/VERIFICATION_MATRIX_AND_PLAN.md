# Verification Matrix & Plan — Zamira Wash

## Addendum M5-PAY-01 — hasil audit source pembayaran (17 Desember 2026)

**Commit acuan:** `cd569c5f0aa2c4940570c78a1988c3ca493f9a50` pada `main`. Audit dilakukan read-only; tidak ada source code, schema, migration, test, konfigurasi, atau CI yang diubah/dijalankan.

| Komponen | Bukti source | Status verifikasi |
|---|---|---|
| Domain D Entity/schema | Entity payment, settlement, allocation, financial posting dan tabel Domain D terdaftar; Domain D migration v11→v12; baseline Room saat ini v14 | PASS — struktur tersedia |
| Constraint/trigger | Tenant-scoped composite FK, unique idempotency keys, payment lifecycle, settlement completion, D4–D6 allocation limits, D7/D8 posting match dan ledger immutability | PASS — source constraint tersedia |
| Migration/SQL test | `DomainDMigration11To12Test.kt` memeriksa migration rollback, constraint invalid, serta satu urutan SQL payment dan posting yang valid | PASS — cakupan migration/database contract; bukan repository test |
| Payment/Finance DAO | Tidak ditemukan DAO keuangan; `AppDatabase` tidak mengekspos DAO Domain D | GAP / BLOCKER |
| Payment repository/use case | Tidak ditemukan repository/use case pembayaran atau orchestration transaksi aplikasi | GAP / BLOCKER |
| Finance UI | `FinanceScreen.kt` masih menampilkan placeholder dan empty state, tanpa data DB | GAP / BLOCKER |
| Application-level tests | Tidak ditemukan test DAO/repository/use case pembayaran untuk atomicity, rollback, concurrency dan retry replay | NOT VERIFIED / HIGH |
| Physical payment acceptance | Belum ada bukti alur payment end-to-end pada perangkat | PENDING |

**Putusan:** Domain D tidak boleh lagi dicatat sebagai “belum memiliki entity/schema”. Namun M5-A belum siap operasional karena data layer dan UI belum terintegrasi. Unique idempotency index membatasi duplikasi key, tetapi belum menggantikan replay semantics pada application layer. Tidak ada alasan saat ini untuk menambah schema pembayaran baru sebelum DAO/repository/use case diperiksa dan kebutuhan baru dibuktikan.

Laporan rinci dan daftar temuan: [M5_PAY_01_PAYMENT_AUDIT.md](M5_PAY_01_PAYMENT_AUDIT.md). M5-UI-03 harus menunggu fondasi DAO/repository/use case yang teruji; M5-UI-04 tetap gerbang uji fisik.


Audit terakhir: 2026-12-17  
Branch acuan: `main`  
Baseline Room aktif: **v10** (M4 Domain C C1–C8 dan C11–C15 telah ditambahkan melalui migration v9→v10).  
Status: **IN PROGRESS — baseline implementasi terdahulu 178 identitas (146 LOCAL+32 SERVER); rencana spesifikasi pasca-C16 179 (147 LOCAL+32 SERVER). Room v10 CI #701 PASS; migrasi fisik v9→v10 pada tablet masih PENDING. C16 v11 telah disetujui pada tingkat spesifikasi, belum diimplementasikan. M3-B0–B7 tetap PASS berdasarkan bukti CI #489 historis. M3-B8 physical acceptance pada Lenovo Idea Tab TB336FU belum dilakukan dan tetap PENDING; physical/release acceptance bukan PASS dan production activation tetap BLOCKED. Status ini tidak menyatakan seluruh domain TECH-VERIFIED dan tidak membekukan seluruh schema.**

## 0. Snapshot historis — 14 Desember 2026 (superseded by addendum 17 Desember 2026)

**Sumber bukti repository:** branch `main`; CI run #489 (`49207097788`) menguji commit `e0c3cd44d297fabc234befcabfb044b82cae3585` dan berstatus `success` ([workflow](https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/49207097788)). Commit tersebut mencakup integrasi M2, validasi business/session/customer, test end-to-end Room, concurrency/failure injection, serta migration regression v7→v9.

| Area | Bukti terkini | Status |
|---|---|---|
| Identitas proyek | `applicationId=com.sumberbarokah.zamira`; `namespace=com.nizamkhadijah.laundrymanagement` pada `app/build.gradle.kts` | PASS |
| Baseline inventaris | 178 identitas implementasi terdahulu = 146 LOCAL + 32 SERVER; C16 menambah rencana 179 = 147 LOCAL + 32 SERVER; `app_update_records` tetap kandidat di luar baseline | PASS untuk baseline terdahulu; C16 specification-only |
| Master Table Inventory | 178 identitas terdaftar sebelumnya; C16 dicatat sebagai addendum rencana, belum menjadi schema aktif | PARTIAL keseluruhan; C16 belum TECH-VERIFIED |
| Room aktual | Version 10; schema v10 memuat Domain C M4; migration v9→v10 dan schema guard diuji pada CI #701 | PASS untuk automated evidence; physical migration acceptance PENDING |
| Migration Domain B | `MIGRATION_6_7` dan `DomainBDatabaseContract` tersedia; test suite migrasi v1→v7 dan schema parity ada | PASS pada cakupan CI/Robolectric yang dijalankan |
| CI terkini | Run #701 (`49397021984`) success pada commit `95b4f6ff683a6e7123141595cb921adcea7936a2`; unit tests, debug build, Room schema v10 guard dan artifact gates selesai | PASS untuk CI run tersebut; bukan bukti uji perangkat fisik. |
| M1-08/G3 | Implementasi G3 v7→v8 tersedia: Entity/DAO/allocator, MIGRATION_7_8, schema export v8, tiga managed trigger, dan migration/trigger/allocator test source | IMPLEMENTED; automated test/build evidence PASS on current main CI; physical-device acceptance OPEN |
| M3 schema | B10–B13 dipertahankan; G3 v7→v8 dan H2 + E11–E15 v8→v9 tersedia pada Room v9. Migration/schema regression dan negative/atomicity coverage termasuk dalam CI #489 | PASS untuk automated schema/migration evidence; device acceptance PENDING |
| M3 prerequisites | G3 v7→v8 dan H2 + E11–E15 v8→v9 implemented; M2 customer/catalog integration automated tests included in M3-B7 CI | AUTOMATED PREREQUISITES PASS; M2/device acceptance remains a separate release gate |
| M3 runtime | Order creation, calculation, repository/ViewModel/UI, partner-credit transaction integration and automated regression tests are present on commit `e0c3cd44d297fabc234befcabfb044b82cae3585` | IMPLEMENTED; automated CI PASS; physical acceptance PENDING |
| M3 documentation | Dokumen kontrak M3 telah diselaraskan dan kini diperbarui terhadap implementasi/CI #489; status implementasi dibedakan dari acceptance fisik | PASS — DOCUMENTATION CONSISTENCY; implementation automated gates PASS; physical acceptance PENDING |

**Catatan histori:** bagian yang bertanggal 10 Desember dan menyebut baseline 171/172/175/177, Room v4/v5/v6, atau applicationId lama adalah snapshot historis. Snapshot ini tidak boleh menggantikan bukti aktif di atas. Nilai lama dipertahankan hanya sebagai jejak audit.

## 0A. M3 readiness analysis — snapshot historis 12 Desember 2026

**Peringatan status:** tabel blocker di bagian ini merekam kondisi sebelum implementasi G3. Untuk status terkini, gunakan Snapshot verifikasi aktif dan bagian 0D yang diperbarui 13 Desember 2026.

### Blocker yang ditemukan dan tindakan

| ID | Blocker | Dampak | Keputusan/tindakan | Status |
|---|---|---|---|---|
| M3-B01 | G3 belum ada pada Room v7; kontrak period/format/counter telah ditetapkan DEC-128 | Order tidak dapat diberi nomor aman | DEC-128 menetapkan counter=1, timezone bisnis, period/display format; migration v7→v8 via DEC-127 | SPEC PASS; migration/code OPEN |
| M3-B02 | Urutan lama menempatkan C/D sebelum G3 sehingga M3 menunggu schema yang tidak dipakai order intake | Ketergantungan tidak proporsional | DEC-127/132 re-sequence v7→v8 G3, v8→v9 H2+E11–E15, C/D/G1-G2 setelahnya | DECIDED; migration OPEN |
| M3-B03 | E11–E15 belum ada di Room dan aturan alokasi satu kredit sebelumnya membuka kemungkinan split lot | Partner order dapat debit ganda/tidak deterministik | DEC-130 + DEC-133: satu whole credit dari satu lot FEFO; H2 + E11–E15 menjadi v8→v9 slice | SPEC PASS; migration/code OPEN |
| M3-B04 | Makna B11.quantity untuk KG ambigu dibanding actual_weight_grams/billable_weight_grams | Data ambigu dan formula tidak deterministik | DEC-129: KG quantity=1 per batch; berat aktual wajib saat save; presisi 1 gram | SPEC PASS |
| M3-B05 | Formula biaya/rounding/snapshot belum terkonsolidasi sebagai kontrak implementasi | Total bisa berbeda antar UI/repository | M3_TRANSACTION_CALCULATION_CONTRACT.md dengan integer arithmetic dan golden tests | SPEC PASS; test source OPEN |
| M3-B06 | Revision retry tidak punya operation field terpisah | Retry dapat membuat revision ganda | DEC-131 menetapkan B13.id UUIDv4 stabil + payload comparison sebelum revision_number dialokasikan | SPEC PASS; DB/DAO tests OPEN |
| M3-B07 | M2 CustomerRepository/ServiceCatalogRepository dan Robolectric UI/repository test sudah ada, tetapi belum ada acceptance khusus M3 untuk lookup customer/service/variant/fee snapshot | M3 berisiko menerima master data inactive/cross-business atau snapshot berubah setelah save | M3-048 mewajibkan order use case memakai repository M2, menolak inactive/cross-business, dan menyimpan snapshot immutable; uji fisik M2 tetap release gate | SOURCE/EXISTING TESTS PARTIAL; M3 integration acceptance OPEN |
| M3-B08 | B10–B13 hanya structural CI, belum seluruh negative constraints/query plans/device tests | Schema ada bukan berarti transaksi aman | Test matrix M3 dan DOC-045 gate dipisah dari schema PASS | OPEN |
| M3-B09 | Physical tablet acceptance belum ada | Offline/force-close/double tap belum dibuktikan | Test matrix memuat skenario perangkat target | OPEN |
| M3-B10 | H2 license_cache sebelumnya diklasifikasikan Lanjutan dan offline/signature policy belum final | M3 tidak dapat menentukan entitlement UNLIMITED/PARTNER_CREDIT secara aman saat offline | DEC-132: H2 MVP Inti terbatas, ECDSA P-256/SHA-256, pinned signing_key_id, entitlement schema v1, offline window 30 hari; H2 ikut migration v8→v9 | SPEC PASS; migration/crypto tests OPEN |
| M3-B11 | E11–E15 tetap tercatat MVP Lanjutan meski DEC-130 menjadikannya prerequisite M3 | Klasifikasi produk dan roadmap/migration saling bertentangan | DEC-134: E11–E15 LOCAL menjadi MVP Inti terbatas khusus PARTNER_CREDIT M3; E lain tetap Lanjutan | SPEC PASS; migration/runtime OPEN |

### Dokumen M3

1. `M3_BUSINESS_RULES_FUNCTIONAL_SPECIFICATION.md`
2. `M3_PHYSICAL_DATABASE_SPECIFICATION.md`
3. `M3_DATA_DICTIONARY_ORDERS.md`
4. `M3_TRANSACTION_CALCULATION_CONTRACT.md`
5. `M3_TEST_STRATEGY_ACCEPTANCE_MATRIX.md`
6. `M3_MIGRATION_COMPATIBILITY_PLAN.md`

Kontrak prasyarat: `M1_08_DOCUMENT_NUMBER_SEQUENCE_CONTRACT.md`. Keputusan migration/aturan M3: DEC-127–DEC-134, termasuk H2 signed entitlement cache (DEC-132) dan one-lot FEFO (DEC-133).

### Putusan

M3 DOCUMENT READINESS: PASS — dokumentasi enam deliverable M3 dan M1-08 telah diselaraskan dengan DEC-127–145, DOC-045, Domain E/H/G, Business Rules, Data Dictionary, ERD dan Roadmap. Migration sequence normatif: v7→v8 G3; v8→v9 H2 + E11–E15; v9→v10 Domain C; v10→v11 Domain D; v11→v12 G1/G2. PASS ini hanya menyatakan kesiapan dokumen.

M3 IMPLEMENTATION STATUS — M3-B0 through M3-B7 COMPLETE. Commit `e0c3cd44d297fabc234befcabfb044b82cae3585` passed GitHub Actions run #489 (`49207097788`) on the exact commit, including automated test/build and Room v9 schema verification. M3-B8 target-device physical acceptance on Lenovo Idea Tab TB336FU is NOT YET PERFORMED and remains PENDING. Therefore M3 implementation is complete, but physical/release acceptance is not PASS; production activation remains BLOCKED pending device acceptance and separately approved server integration.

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
| P0 | DOC-013 | `DECISION_REGISTER.md` | Status APPROVED-USER vs baseline; tautan pesan sumber; keputusan OPEN/DEFERRED; nomor dan tanggal keputusan | DEC-068–071 dan DEC-OPEN-13–15 cocok dengan persetujuan eksplisit yang ditelusuri; keputusan berstatus APPROVED-BASELINE lain belum seluruhnya ditautkan ke pesan pengguna | PARTIALLY VERIFIED |
| P0 | DOC-005 | `ERD_INDUK_FINAL.md`, `DATABASE_ERD.md`, `DATABASE_PHYSICAL_SPECIFICATION.md` | Inventaris nama unik; lokasi LOCAL/SERVER; pemilik domain; relasi; cardinality; composite FK; delete/update; index; constraint; migration boundary | Baseline aktif 178 identitas fisik (146 LOCAL+32 SERVER; 177 nama berbeda) dan ownership telah direkonsiliasi; relasi, cardinality, PK/FK, index, constraints, dan migration boundary belum TECH-VERIFIED | PARTIALLY VERIFIED |
| P0 | DOC-006 | `DATA_DICTIONARY_FINAL.md`, `DATA_DICTIONARY_GROUP_A.md` | Satu definisi kanonis per tabel; ID/domain; kolom; tipe; nullability/default; PK/FK; unique/check/index; relasi | Baseline 178 (146 LOCAL+32 SERVER; 177 nama berbeda); H-L07/H-L08 SPECIFICATION-RESOLVED; Domain D DEC-079–084 telah dimasukkan termasuk settlement, transfer kredit, account adjustment, tujuh sumber transaksi, credit limit, kas kecil D23, dan owner funding D22. Detail tipe fisik, nullability/default, composite FK, index, DDL, serta constraint runtime belum TECH-VERIFIED | PARTIALLY VERIFIED |
| P0 | — | `MASTER_TABLE_INVENTORY.md` | 178 identitas fisik +1 kandidat di luar baseline; tahap produk; source of truth; PK; fase implementasi/migrasi; sumber; owner; database; approval; sinkronisasi ERD/DD | Baseline aktif 178 identitas fisik: 146 LOCAL+32 SERVER, 177 nama berbeda; 178 baris aktif cocok dengan ERD/DD pada tingkat identitas. Provenance pesan pengguna per baris masih OPEN; audit relasi/FK/constraint/index/DDL seluruh domain belum TECH-VERIFIED. H-L07/H-L08 dan D21–D23 specification-resolved pada tingkat rancangan, bukan TECH-VERIFIED. | PARTIALLY VERIFIED |
| P0 | DOC-009 | `BUSINESS_RULES.md` | Aturan transaksi/ledger, order, payment, handover, reward, stock, tenant, offline; keputusan terbuka | Aturan keuangan utama cocok dengan keputusan eksplisit 7 Des; detail settlement dan beberapa struktur ledger masih belum memiliki desain fisik; aturan domain lain belum seluruhnya ditelusuri ke sumber | PARTIALLY VERIFIED |
| P0 | DOC-004 | `FUNCTIONAL_SPECIFICATION_A-H.md` | Alur per domain; aktor/permission; validasi; state; error/offline; sinkronisasi aturan dengan business rules dan schema | Cakupan pembayaran dan CRM sudah diperiksa terhadap keputusan eksplisit; alur/permission/state/error per domain dan keterkaitan schema belum seluruhnya diaudit | PARTIALLY VERIFIED |
| P0 | DOC-003 | `MVP_SCOPE_AND_ACCEPTANCE.md` | Batas MVP vs lanjutan; acceptance per fitur; dependency; bukti penerimaan | Batas MVP keuangan/CRM telah dicocokkan pada level keputusan; acceptance rinci, dependency, dan test case negatif belum lengkap | PARTIALLY VERIFIED |
| P1 | DOC-001 | `PRODUCT_SPECIFICATION.md`, `PROJECT_BASELINE.md` | Visi, model bisnis, peran, fitur, aturan pelanggan/CRM, nota, loyalty, partner, inventory; semua keputusan pengguna | Project Baseline dan Product Specification kini sama-sama mencatat 178 identitas fisik (146 LOCAL+32 SERVER), 177 nama berbeda, dan membedakan inventaris global dari urutan implementasi modul. Cakupan keuangan DEC-068–071 pada baseline juga konsisten dengan keputusan produk; DOC-001 tetap PARTIAL untuk keputusan/acceptance lain yang masih terbuka. | PARTIALLY VERIFIED |
| P1 | DOC-002 | `IMPLEMENTATION_ROADMAP.md`, bagian roadmap pada Product Spec | Urutan milestone, dependency, status aktual, acceptance gate | Gerbang milestone sudah diperiksa; status aktual perlu dicocokkan ke commit dan bukti CI; pengguna mengonfirmasi perubahan applicationId terbaru sudah sesuai, sehingga konflik applicationId sebelumnya ditutup dan tidak lagi menjadi blocker | PARTIALLY VERIFIED |
| P1 | DOC-007 | `SYSTEM_ARCHITECTURE.md` | Offline-first, boundary lokal/server, layer, tenant, keamanan, storage, performa perangkat | Angka inventaris telah diselaraskan menjadi 146 LOCAL + 32 SERVER (178 identitas fisik; 177 nama berbeda), dan urutan M5-A–M5-D telah dicatat. Boundary offline-first konsisten secara konseptual; pilihan enkripsi DB, backend, hosting, autentikasi, serta detail deployment tetap OPEN; keamanan, kontrak sinkronisasi, dan uji arsitektur masih perlu dilengkapi. | PARTIALLY VERIFIED |
| P1 | DOC-010 | `SECURITY_PRIVACY_BACKUP.md` | PIN/KDF, lockout, session, permission enforcement, PII, retention, backup encryption/recovery | Parameter KDF/backoff/lock/recovery, retensi, format dan enkripsi backup belum final | OPEN |
| P1 | DOC-011 | `UI_UX_SPECIFICATION.md` | Navigasi, tema, state layar, validasi, responsive, alur per milestone | Detail wireflow/permission per layar belum lengkap; ada catatan konflik Dark/System dengan baseline tema terang | OPEN |
| P1 | DOC-012 | `TEST_STRATEGY_ACCEPTANCE_MATRIX.md` | Traceability requirement→test, skenario negatif, release gate, bukti aktual | Strategi/lapisan test dan release gate tersedia sebagai baseline; test case rinci, hasil CI, evidence perangkat, dan PASS/FAIL per milestone belum tersedia | BASELINE — eksekusi belum lengkap |
| P1 | DOC-015 | `OPEN_ISSUES_RISK_REGISTER.md` | Issue masih relevan, prioritas, mitigasi, dependency, status | Risiko database/keuangan utama telah direkonsiliasi; konflik applicationId sudah ditutup melalui DEC-076; owner, target date, status aktual, mitigasi, dan bukti penutupan seluruh risiko belum lengkap | PARTIALLY VERIFIED |
| P1 | DOC-014 | `CHANGE_LOG.md` | Riwayat revisi, tanggal efektif, perubahan keputusan, commit dan sumber | Beberapa commit dan keputusan 10 Des telah cocok dengan riwayat; tanggal/status seluruh perubahan dan tautan bukti belum diaudit lengkap | PARTIALLY VERIFIED |
| P2 | DOC-008 | `API_SYNC_CONTRACT.md` | Semantik idempotency, error, auth, versioning, tenant, endpoint/payload | Kontrak konseptual mencakup idempotency, retry, conflict, tenant, dan cursor; endpoint/payload/auth/error schema/rate limit/versioning rinci sengaja ditunda karena bukan dependensi MVP lokal pertama | BASELINE — kontrak implementasi DEFERRED |
| P2 | — | `README.md`, `docs/arsip-chat-lama/README.md`, status dokumen | Indeks, tautan, klaim status, versi sumber, batas arsip | Harus mencerminkan status verifikasi, bukan hanya status file tersimpan | OPEN |
| P2 | — | Arsip Domain A–H, peta transkrip, 3 file fragmen SQL, audit pemulihan | Kecocokan dengan 36 percakapan; provenance; pengulangan; batas SQL historis | Arsip C–H adalah rekonstruksi, bukan verbatim; 76 fragmen SQL bukan migration lengkap | OPEN — validasi sumber/arsip |

## 2A. Temuan source verification yang sudah dikonfirmasi

Transkrip mentah `Rancang Aplikasi Laundry (7)` tanggal 7 Desember 2026 telah diperiksa pada rangkaian pesan pembayaran. Pengguna secara eksplisit menyetujui metode pembayaran yang dapat dikonfigurasi, pembayaran gabungan/metode campuran, pembayaran lintas pesanan dan lintas pelanggan, payer pihak ketiga, deposit, saldo titipan, piutang, refund, pengeluaran, transfer akun, setoran/penarikan, serta koreksi beralasan dan audit. Keputusan dicatat sebagai DEC-068–DEC-071.

Dokumen Product Specification, MVP Scope, Functional Specification, dan Business Rules telah diselaraskan pada tingkat ruang lingkup. Data Dictionary dan dokumen database telah memasukkan keputusan Domain D terbaru. Baseline inventory aktif 178 identitas fisik (146 LOCAL+32 SERVER; 177 nama berbeda); `app_update_records` tetap kandidat di luar baseline. **Ini belum berarti skema fisiknya lulus:** detail composite FK, CHECK/UNIQUE/index, isolasi tenant, posting atomik, dan migration masih harus diverifikasi. R-FIN-01/02/03/06/07 telah specification-resolved melalui keputusan masing-masing; verifikasi teknis D22/D23 dan tujuh-source posting tetap OPEN.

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

**Tugas verifikasi berikutnya:** tetapkan kolom H-L07/H-L08 dari kebutuhan, lalu periksa seluruh PK/FK/composite FK, unique/check, index, nullability/default, delete/update policy, dan atomicity generator nomor G3. `app_update_records` tetap di luar baseline.


## 2C. Hasil pemeriksaan langsung repository dan transkrip — 2026-12-10

### Status verifikasi parsial

Status PARTIALLY VERIFIED berarti bagian yang disebutkan telah diperiksa terhadap sumber, tetapi dokumen belum boleh dipakai sebagai spesifikasi final untuk seluruh cakupannya. Belum ada DOC-001–015 yang dinyatakan VERIFIED/FINAL pada pemeriksaan ini.

1. **Keputusan sumber:** pesan pengguna dalam transkrip `Rancang Aplikasi Laundry (7)` mengonfirmasi cakupan pembayaran komprehensif masuk MVP; pesan `Rancang Aplikasi Laundry (33)` menetapkan applicationId `id.nizam.laundrymanagement`. Keputusan ownership DEC-OPEN-13–15 dan field G DEC-075 tercatat sebagai persetujuan pengguna pada 10 Desember.
2. **Konflik implementasi P0:** file `app/build.gradle.kts` pada `main` menetapkan `applicationId = "com.sumberbarokah.zamira"`, tidak sama dengan applicationId eksplisit yang diminta pengguna. Ini harus diselesaikan sebelum menyatakan M0 sesuai baseline; jangan mengubahnya tanpa menelusuri apakah ada keputusan baru yang menggantikan instruksi pengguna.
3. **Project Baseline usang:** `PROJECT_BASELINE.md` masih memakai angka 171 tabel (139 LOCAL+32 SERVER), sementara baseline aktif pada ERD/Physical Specification/Decision Register adalah 172 identitas (140 LOCAL+32 SERVER; 171 nama berbeda). Baseline juga menempatkan alokasi lintas order/customer dan sebagian fitur deposit/customer credit pada tahap lanjutan, padahal keputusan 7 Desember dan DOC-003/004/009 terbaru memasukkannya ke MVP.
4. **Arsitektur perlu sinkronisasi:** `SYSTEM_ARCHITECTURE.md` masih menyebut 139 tabel lokal; gunakan angka aktif 140 LOCAL+32 SERVER bila menyebut inventaris. Backend, hosting, autentikasi pusat, dan pilihan enkripsi DB lokal tetap OPEN dan tidak boleh diberi status final.
5. **Database belum lulus teknis:** ERD dan Data Dictionary memiliki baseline nama/ownership yang telah direkonsiliasi, tetapi Physical Specification sendiri menyatakan kolom, PK/FK, constraints, index, dan DDL untuk 172 identitas belum lengkap diverifikasi. H-L07/H-L08 kini memiliki rancangan kolom/PK dan unique key; DDL serta verifikasi fisik tetap terbuka. Gap R-FIN-01/02/03/05/06 tetap blocker desain fisik.
6. **Status CI:** commit terbaru yang diperiksa `bd6b4863a2e4c7ee3efabbed476f80fa92fc42e7` (10 Desember 2026 02:51:35 UTC) berisi perubahan test permission. Pemeriksaan status commit dan workflow run push tidak menemukan status/run yang dapat dijadikan bukti CI untuk commit tersebut. Ini bukan pernyataan bahwa seluruh commit sebelumnya tidak pernah memiliki CI.
7. **Inventaris lama:** `docs/DATABASE_INVENTORY.md` secara eksplisit menyatakan dirinya dokumen historis yang sudah digantikan. Jangan tandai sebagai dokumen inventaris aktif atau gunakan angka 171 untuk implementasi.

### Dokumen yang belum boleh diberi VERIFIED

- `ERD_INDUK_FINAL.md`, `DATABASE_ERD.md`, `DATABASE_PHYSICAL_SPECIFICATION.md`, `DATA_DICTIONARY_FINAL.md`, dan `MASTER_TABLE_INVENTORY.md`: menunggu audit relasi dan definisi fisik lengkap.
- `SECURITY_PRIVACY_BACKUP.md`, `UI_UX_SPECIFICATION.md`, `TEST_STRATEGY_ACCEPTANCE_MATRIX.md`: belum selesai diperiksa per persyaratan dan bukti.
- `API_SYNC_CONTRACT.md`: hanya baseline konseptual; endpoint/payload final memang ditunda.
- Arsip percakapan dan fragmen SQL: sumber pemulihan, bukan spesifikasi implementasi atau migration final.


## 2D. Klasifikasi kelengkapan dokumen — 2026-12-10

**Definisi:** LENGKAP berarti cakupan dokumen sudah tertulis cukup menyeluruh untuk perannya, meskipun beberapa keputusan boleh tetap OPEN/DEFERRED. BELUM LENGKAP berarti masih ada bagian wajib yang belum ditulis, belum dirinci, atau masih dinyatakan sebagai pekerjaan lanjutan. Kelengkapan tidak sama dengan VERIFIED atau FINAL.

| Dokumen | Kelengkapan isi | Status verifikasi | Alasan / sisa pekerjaan |
|---|---|---|---|
| DOC-001 Product Specification | LENGKAP sebagai spesifikasi produk induk | PARTIAL | 20 bagian utama mencakup produk, peran, order, produksi, keuangan, loyalty, mitra, inventory, paket, keamanan, onboarding. Default preset, harga/paket, valuasi inventory, retensi, dan batas ekonomi mitra tetap OPEN; ini tidak menghapus kelengkapan cakupan dokumen. |
| DOC-002 Implementation Roadmap | BELUM LENGKAP | PARTIAL | Perlu disinkronkan dengan status repository aktual, dependency, acceptance gate, dan bukti milestone. |
| DOC-003 MVP Scope & Acceptance | BELUM LENGKAP | PARTIAL | Batas scope sudah ada, tetapi acceptance per fitur, test case rinci, dependency, dan kriteria lulus belum lengkap. |
| DOC-004 Functional Specification A–H | BELUM LENGKAP | PARTIAL | Cakupan domain ada, tetapi alur, aktor/permission, validasi, state/error/offline, serta sinkronisasi schema belum lengkap untuk seluruh domain; Domain B perlu rekonsiliasi. |
| DOC-005 ERD Induk / Database ERD / Physical Specification | BELUM LENGKAP | PARTIAL | Baseline 178 identitas (146 LOCAL+32 SERVER) telah diselaraskan; relasi/kolom/PK/FK/index/constraints dan migration belum seluruhnya TECH-VERIFIED. |
| DOC-006 Data Dictionary | BELUM LENGKAP | PARTIAL | Baseline/ownership dan keputusan Domain D telah diselaraskan; definisi fisik lengkap, composite FK, CHECK/UNIQUE/index, dan validasi runtime untuk 178 identitas belum TECH-VERIFIED. H-L07/H-L08 sudah SPECIFICATION-RESOLVED. |
| Master Table Inventory | BELUM LENGKAP | PARTIAL | Baseline 178 identitas/146 LOCAL+32 SERVER telah diselaraskan; provenance pesan pengguna per baris dan audit teknis kolom/relasi/constraint masih belum lengkap. H-L07/H-L08, D21, D22, dan D23 specification-resolved, belum TECH-VERIFIED. |
| DOC-007 System Architecture | BELUM LENGKAP | PARTIAL | Prinsip/layer dan batas lokal-server sudah ditulis; keputusan backend, hosting, auth pusat, enkripsi DB, deployment, dan strategi sinkronisasi final masih terbuka. |
| DOC-008 API & Sync Contract | LENGKAP sebagai baseline konseptual; kontrak implementasi BELUM LENGKAP dan memang DEFERRED | BASELINE | Semantik idempotency, retry, conflict, tenant dan cursor telah dicatat. Endpoint, payload, auth, error schema, rate limit, versioning rinci belum dibekukan karena sync bukan dependensi MVP lokal pertama. |
| DOC-009 Business Rules | LENGKAP untuk aturan bisnis tingkat produk yang telah disepakati | PARTIAL | Aturan utama order, pelanggan, pembayaran, saldo, piutang, refund dan operasional sudah dicatat. Detail settlement/ledger, FIFO, konversi satuan, preset, dan ekonomi mitra masih OPEN atau butuh spesifikasi teknis. |
| DOC-010 Security, Privacy & Backup | BELUM LENGKAP | OPEN | Parameter PIN/KDF/backoff, permission matrix, enkripsi DB/backup, recovery, retensi dan threat controls belum final. |
| DOC-011 UI/UX Specification | BELUM LENGKAP | OPEN | Navigasi/state/form dan alur milestone tersedia, tetapi inventaris layar, wireflow rinci, permission per layar, dan acceptance visual belum diturunkan. |
| DOC-012 Test Strategy & Acceptance Matrix | LENGKAP sebagai strategi/governance; test case eksekusi BELUM LENGKAP | BASELINE | Lapisan test, skenario negatif dan release gate sudah ada. Test case konkret, hasil CI, evidence perangkat, dan laporan PASS/FAIL per milestone belum tersedia. |
| DOC-013 Decision Register | LENGKAP sebagai register keputusan | PARTIAL | Struktur status dan daftar keputusan/OPEN/DEFERRED tersedia. Sebagian APPROVED-BASELINE masih perlu sumber pesan pengguna; perubahan applicationId sudah dicatat sebagai DEC-076 berdasarkan konfirmasi pengguna. |
| DOC-014 Change Log | BELUM LENGKAP | OPEN | Riwayat masih INITIAL/RECOVERED, format entri belum konsisten, beberapa perubahan belum punya commit, sumber, dampak, dan status verifikasi. |
| DOC-015 Open Issues & Risk Register | LENGKAP sebagai register awal risiko; belum lengkap untuk pengelolaan eksekusi | PARTIAL | Risiko utama terdaftar, tetapi owner, target date, status aktual, dan bukti penutupan belum diisi untuk semua item. |

### 2E. Pembaruan Master Table Inventory — 2026-12-10

Master Table Inventory diperbarui dan diverifikasi ulang pada `main`:
- 178 identitas fisik: 146 LOCAL dan 32 SERVER; 177 nama berbeda; `app_update_records` tetap kandidat di luar baseline.
- Metadata tahap produk, source of truth, PK yang tercatat, fase implementasi, fase migrasi, sumber dokumen, status persetujuan, status verifikasi, dan catatan kini tersedia pada seluruh baris.
- Klasifikasi kerja mengikuti DOC-003 dan keputusan pengguna: 87 identitas MVP Inti dan 91 MVP Lanjutan. Ini klasifikasi cakupan produk, bukan instruksi membuat semua tabel sekaligus.
- Baseline terbaru 178 identitas fisik (146 LOCAL+32 SERVER; 177 nama berbeda); PK rancangan/tercatat bukan bukti PK sudah ditegakkan oleh DDL. H-L07/H-L08 tetap belum TECH-VERIFIED.
- Ditemukan dan dikoreksi salah referensi DD ID: `central_announcements` adalah H34, sedangkan `announcement_targets` adalah H35.
- `account_transfers` memiliki perbedaan penamaan/kelengkapan field antara transkrip dan Data Dictionary; tetap PARTIAL.
- Sumber transkrip per baris masih berupa rujukan domain/percakapan, belum ditautkan sampai node pesan pengguna. Karena itu dokumen tetap PARTIAL dan belum FINAL.

Commit:
- Metadata inventory: `3eae984b5c5064fbc41e054cd847334e94f50af8`
- Koreksi ID dan fase M1 G1–G3: `bec3ce1f8e965c1e2b79c8e082fa8b312a7843b0`

### Dokumen historis / bukan dokumen aktif
- DATABASE_INVENTORY.md adalah inventaris historis yang sudah digantikan; tidak dihitung sebagai dokumen aktif yang harus dilengkapi.
- Arsip chat, fragmen SQL, dan rekonstruksi domain adalah bahan sumber/jejak pemulihan, bukan dokumen spesifikasi final atau migration siap pakai.

### Ringkasan kelengkapan
- LENGKAP untuk peran dokumennya: DOC-001, DOC-009, DOC-013; DOC-008 dan DOC-012 lengkap hanya sebagai baseline/strategi, bukan kontrak/test execution.
- BELUM LENGKAP: DOC-002, DOC-003, DOC-004, DOC-005, DOC-006, Master Table Inventory, DOC-007, DOC-010, DOC-011, DOC-014.
- DOC-015 lengkap sebagai register awal, tetapi belum lengkap untuk pengelolaan eksekusi.


## 2F. Audit Master Table Inventory — Domain A

**Tanggal:** 2026-12-10  
**Dokumen yang diperiksa:** `MASTER_TABLE_INVENTORY.md`, `ERD_INDUK_FINAL.md`, `DATA_DICTIONARY_FINAL.md`, `DATA_DICTIONARY_GROUP_A.md`, dan `IMPLEMENTATION_ROADMAP.md`.

Hasil:
- 7/7 identitas A1–A7 cocok antara inventaris, ERD kelompok A, dan Data Dictionary.
- Seluruhnya Domain A / LOCAL dan MVP Inti.
- Field, tipe, dan ketentuan kolom pada Data Dictionary Group A cocok 7/7 dengan Data Dictionary Final.
- Fase implementasi M1-01 sampai M1-06 cocok dengan Roadmap.
- A8–A10 tetap legacy pointer ke G1–G3, bukan tabel fisik Domain A.
- Definisi relasi/constraint sudah tertulis, tetapi DDL kandidat historis belum dianggap final. Pengujian FK, UNIQUE, index, dan referential action melalui SQLite/Room belum dilakukan.

**Status:** Domain A lulus rekonsiliasi inventaris dan cross-document untuk cakupan di atas; belum TECH-VERIFIED sebagai skema fisik. Master Table Inventory tetap PARTIALLY VERIFIED.

**Bukti backup:** commit `42f234564e511d68471f61bce09e2b5aa982bf01` pada `main`.

## 2G. Audit Master Table Inventory — Domain B

**Tanggal:** 2026-12-10  
**Cakupan:** 15 tabel Domain B / LOCAL.

Hasil:
- 15/15 nama tabel cocok antara Master Table Inventory, ERD Induk Final, dan Data Dictionary Final; seluruh ID B1–B15 cocok.
- Klasifikasi akhir: 12 MVP Inti dan 3 MVP Lanjutan.
- Tiga tabel CRM sederhana B2–B4 (`customer_notes`, `customer_preferences`, `customer_follow_ups`) adalah MVP Inti sesuai keputusan pengguna dan Data Dictionary Final. Label lama di ERD telah dikoreksi.
- Fase M2/M3/M3-Lanjutan cocok dengan pembagian Roadmap.
- Definisi field historis memiliki varian yang sudah direkam dalam arsip audit Domain B; tidak semua varian dianggap selesai diverifikasi. Empat CREATE TABLE lama bersifat parsial, bukan paket DDL lengkap.
- Relasi, composite FK, UNIQUE/CHECK, index, referential action, dan validasi DDL SQLite tetap belum TECH-VERIFIED.

**Status:** identitas/ownership/database/ID dan klasifikasi inventaris lulus cross-check; detail fisik Domain B tetap PARTIALLY VERIFIED.

**Bukti backup:**
- ERD CRM classification: `ec3c8cc601245b601d4e73be6448da44a156786c`
- Inventory Domain B: `1b25e54946fe3fbf223f8d9098408fba79ca83ae`

## 2H. Audit Master Table Inventory — Domain C

**Tanggal:** 2026-12-10  
**Cakupan:** 15 tabel Domain C / LOCAL.

Hasil:
- 15/15 nama dan ID C1–C15 cocok antara inventaris, ERD, dan Data Dictionary.
- Klasifikasi akhir 13 MVP Inti dan 2 MVP Lanjutan; fase M4/M4-Lanjutan mengikuti Roadmap.
- `rework_jobs` diselaraskan menjadi MVP Inti pada ERD dan Data Dictionary karena DOC-003 M4 mencakup rework akibat QC/insiden.
- `storage_locations` dan `order_item_storage` tetap MVP Lanjutan karena lokasi penyimpanan opsional.
- Aturan workflow snapshot, QC/rework, handover atomik, dan insiden tanpa refund otomatis dipertahankan dari audit konseptual lama. Earning poin setelah full handover adalah kapabilitas fase lanjutan, bukan bagian rilis MVP awal (DEC-147/148).
- Field/relasi/index tersedia pada dokumen/arsip, tetapi DDL lengkap dan validasi fisik SQLite belum terbukti.

**Status:** identitas dan klasifikasi lulus cross-check; detail fisik tetap PARTIALLY VERIFIED.

**Bukti backup:**
- ERD Domain C: `1f4b8ed99099ecb26a1f4f526ed5e6119618a011`
- Data Dictionary C15: `93fc90605a3748350a0ead281c31c354026ee67f`
- Inventory Domain C: `3ab75e04cb7d47bb0fbc38c74922661138885213`

## 2I. Audit Master Table Inventory — Domain D

**Tanggal:** 2026-12-10  
**Cakupan historis:** 21 tabel Domain D / LOCAL pada snapshot sebelum penambahan D3A, D8A, dan D19A. Baseline Domain D saat ini 24 LOCAL.

Hasil:
- Hasil 21/21 merupakan snapshot historis; setelah tiga identitas fisik tambahan disetujui, cakupan Domain D menjadi 24 LOCAL dan harus dibaca bersama audit terbaru.
- Klasifikasi 20 MVP Inti/1 MVP Lanjutan diselaraskan dengan keputusan keuangan DEC-068–DEC-071; `supplier_payments` tetap Lanjutan.
- ERD diperbarui agar D1–D19 dan D21 menjadi MVP Inti, sama dengan Data Dictionary dan keputusan pengguna.
- Tiga tabel alokasi pembayaran tetap terpisah; `supplier_payments` hanya D dan `inventory_purchase_payments` tetap F.
- D21 `account_transfers` belum lengkap: transkrip dan DD berbeda pada nama field, dan DD mengakui tiga nama kolom belum tersedia. Tetap OPEN.
- Settlement grouping/payer, transfer kredit, account adjustment, dan credit limit kini specification-resolved melalui DEC-079–082; validasi composite FK, CHECK/UNIQUE/index, atomic posting, idempotency, dan DDL tetap OPEN.

**Status:** identitas, ownership, dan klasifikasi lulus cross-check; Domain D belum TECH-VERIFIED.

**Bukti backup:**
- ERD Domain D: `b93e2761c17161363ad98d7177a92093560d94a3`
- Inventory Domain D: `878401962672d5e62f003d60e34656b208f32de3`

## 2J. Audit Master Table Inventory — Domain E

**Tanggal:** 2026-12-10  
**Cakupan:** 28 identitas fisik Domain E (26 LOCAL + 2 SERVER).

Hasil:
- 28/28 identitas dan ID E1–E28 cocok dengan Data Dictionary; 26 tabel LOCAL cocok dengan ERD kelompok E dan dua tabel SERVER cocok dengan E-S01/E-S02.
- 27 nama berbeda karena `partner_program_rules` ada sebagai cache LOCAL E12 dan authoritative SERVER E27.
- `partner_rewards` LOCAL E20 adalah cache; `central_partner_rewards` SERVER E28 authoritative.
- E11–E15 LOCAL adalah MVP Inti terbatas sesuai DEC-134; E1–E10/E16–E26 LOCAL dan E27/E28 SERVER tetap MVP Lanjutan. Sesuai DEC-147/148, earning poin pelanggan/mitra, poin penukaran kredit parfum, dan redemption tidak masuk rilis MVP awal; Domain C hanya menyediakan fakta full handover untuk rekonsiliasi pada milestone Domain E berikutnya.
- Grant/aturan/persetujuan pusat tetap divalidasi SERVER; ledger operasional lokal bukan otoritas kebijakan pusat; tidak ada FK lintas database.
- Field, relasi, index, constraints, dan DDL lokal/server belum TECH-VERIFIED.

**Status:** identitas, ownership, database boundary, SoT, dan klasifikasi lulus cross-check; detail fisik tetap PARTIALLY VERIFIED.

**Bukti backup:**
- ERD Domain E: `0cef9ce8ee4db16959efcebe086602ec194e3370`
- Data Dictionary Domain E: `6fef560272266e57f9f21b22b8ed34a62051af47`
- Inventory Domain E: `267e3c1d3938274505c9d3f57e808b2c53ce592c`

## 2K. Audit Master Table Inventory — Domain F

**Tanggal:** 2026-12-10  
**Cakupan:** 23 tabel Domain F / LOCAL.

Hasil:
- 23/23 nama dan ID F1–F23 cocok antara inventaris, ERD, dan Data Dictionary.
- Seluruh tabel F1–F23 diklasifikasikan MVP Lanjutan sesuai DOC-003; ERD dan Data Dictionary diselaraskan dari label MVP Inti lama pada tabel stok dasar.
- `inventory_purchase_payments` F11 tetap alokasi yang menghubungkan purchase dan payment Domain D; `supplier_payments` D20 tetap pembayaran pemasok. Tidak ada penggabungan atau pemindahan ownership.
- `inventory_batch_allocations` F17 tetap Domain F.
- Aturan ledger stok, pembelian vs penerimaan, stocktake snapshot/delta, dan pencegahan double-posting dipertahankan dari audit lama.
- Detail field/relasi/index/constraint dan DDL aktual belum TECH-VERIFIED; milestone F belum dijadwalkan.

**Status:** identitas, ownership, klasifikasi dan boundary D/F lulus cross-check; detail fisik tetap PARTIALLY VERIFIED.

**Bukti backup:**
- ERD Domain F: `e94559a7477110026c99d668dc5abe3d0b6c8d12`
- Data Dictionary Domain F: `28ae10a2407e468e4427d90b366f172e14c4449e`
- Inventory Domain F: `9f168738bc520b26854fb76e897e591db10d2fff`

## 2L. Audit Master Table Inventory — Domain G

**Tanggal:** 2026-12-10  
**Cakupan:** 25 tabel Domain G / LOCAL.

Hasil:
- 25/25 nama dan ID G1–G25 cocok antara inventaris, ERD, dan Data Dictionary.
- Klasifikasi 23 MVP Inti/2 MVP Lanjutan cocok; G18 `asset_attachments` dan G19 `maintenance_attachments` tetap lanjutan.
- G1/G2 berada pada M1-07; G3 M1-08; nota G4–G6 M5-A; pengingat/notifikasi G7–G13 dan backup/restore/export G21–G25 M6; lampiran mengikuti milestone modul pemilik.
- A8–A10 adalah legacy pointer; G1–G3 adalah definisi kanonis. Tidak ada tabel duplikat.
- Label MVP Inti G22–G24 ditambahkan di Data Dictionary agar selaras dengan DOC-003, ERD, dan inventaris.
- Snapshot nota historis, pemisahan file dari metadata, backup manifest, dan preflight restore tetap menjadi aturan; belum ada bukti uji backup/restore aktual.
- DDL, FK, index, constraint dan migration belum TECH-VERIFIED.

**Status:** identitas/ownership/klasifikasi/fase lulus cross-check; detail fisik dan uji backup/restore tetap PARTIALLY VERIFIED.

**Bukti backup:**
- Data Dictionary G22–G24: `3a0aff3f65b185e60fa053ad15150a777e93e5c0`
- Inventory Domain G: `f303b7b819ea70f1f1172ced76c7d42acfc8ae77`

## 2M. Audit Master Table Inventory — Domain H

**Tanggal:** 2026-12-10  
**Cakupan:** 38 identitas fisik Domain H (8 LOCAL + 30 SERVER).

Hasil:
- 38/38 identitas cocok antara inventaris, ERD, dan Data Dictionary: 8 tabel lokal H-L01–H-L08 dan 30 tabel server H7–H36 (H1–H6 merupakan ID DD lokal untuk H-L01–H-L06).
- Semua Domain H diklasifikasikan MVP Lanjutan sesuai DOC-003; label MVP Inti lama pada H1–H9 diselaraskan di ERD/DD.
- SERVER authoritative untuk registrasi, langganan, lisensi, approval, sync events, dan pengumuman. LOCAL hanya antrean/outbox/cache/cursor/conflict; tidak ada FK lintas DB.
- H34 `central_announcements`, H35 `announcement_targets`, H36 `announcement_acknowledgements` dipertahankan. Jangan mengubah H36 menjadi `central_announcement_acknowledgements` tanpa keputusan baru.
- H-L07/H-L08 telah SPECIFICATION-RESOLVED (kolom, PK, unique key, snapshot/soft withdrawal, idempotency/ACK, retry didelegasikan ke H-L04); DDL, tipe fisik, signature/API, retensi, dan uji runtime belum TECH-VERIFIED.
- API/sync contract, endpoint/payload/auth/versioning, DDL/index/constraint lokal/server belum TECH-VERIFIED.

**Status:** identitas, ownership, database boundary, SoT, dan klasifikasi lulus cross-check; definisi H-L07/H-L08 dan implementasi sinkronisasi tetap OPEN.

**Bukti backup:**
- ERD Domain H: `5e39445bf0457acdd6fb6952c10e605ff76ce3cf`
- Data Dictionary Domain H: `b983bc89e0cd0fc250e8d4589efffe24f0b1e91f`
- Inventory Domain H: `b924957e82352a810010c0748d58981cc043fdfe`

## 2N. Rekonsiliasi klasifikasi tahap produk pada Data Dictionary — 2026-12-10

Setelah audit Domain A–H, 15 label tahap produk yang sebelumnya tidak tercantum pada beberapa bagian Data Dictionary dilengkapi: A1/A2/A3/A6, B5, E18–E26, dan G25. Klasifikasi mengikuti Master Table Inventory, DOC-003, serta hasil rekonsiliasi ERD domain terkait.

**Pemeriksaan otomatis pasca-perubahan:** 172 ID Data Dictionary unik dibandingkan dengan 172 identitas fisik inventaris; 0 label tahap hilang dan 0 ketidaksesuaian MVP Inti/MVP Lanjutan. Tidak mengubah nama tabel, kolom, relasi, atau migration.

**Status:** konsistensi klasifikasi lintas inventaris–Data Dictionary lulus; definisi fisik dan DDL tetap PARTIALLY VERIFIED/OPEN.

**Bukti backup:** Data Dictionary commit `0b27a319dc14a6d3c9978052f6e45ad671d3569d`.

## 2O. Rekonsiliasi D21 — account_transfers

**Tanggal:** 2026-12-10  
**Sumber primer:** transkrip “Rancang Aplikasi Laundry (29)”, bagian D-21; dicocokkan dengan aturan ledger pada percakapan (31).

- Konflik nama kolom selesai: spesifikasi rinci D-21 menetapkan `from_account_id` dan `to_account_id`; versi `source_account_id`/`destination_account_id` pada Data Dictionary lama adalah versi parsial yang lebih awal.
- Definisi 13 kolom, PK, FK konseptual, relasi ke `financial_transactions` dan dua posting `account_transactions`, status, transfer fee, constraint, atomicity, reversal, dan idempotency sudah dicantumkan pada Data Dictionary dan ERD.
- Transfer COMPLETED menghasilkan satu financial transaction dan tepat dua posting OUT/IN atomik. Fee dicatat sebagai pengeluaran terpisah. PENDING/CANCELLED tidak memengaruhi ledger.
- Tidak ada keputusan bisnis baru atau tabel baru yang ditambahkan; dokumen diselaraskan ke spesifikasi historis yang lebih rinci.

**Status:** D21 lulus rekonsiliasi sumber dan definisi konseptual. Tetap PARTIAL secara teknis sampai DDL, composite FK, UNIQUE/CHECK, indeks, dan uji transaksi atomik dijalankan pada SQLite/Room.

**Bukti backup:** Data Dictionary `8bb42188691cc15f47948a082596d5327ea27826`; Inventory `76bf835732d5a7b68355ea8abc45d75be29392d7`; ERD `d5bf60a605b7c8078ccb9c53095e55aa955c6877`.

## 2P. Pemulihan spesifikasi historis H-L07 dan H-L08

**Sumber:** `docs/arsip-chat-lama/domain-h-server-pusat-ddl-dan-spesifikasi.md`, bagian Inventaris database lokal dan Constraint minimum.

- H-L07: elemen data konseptual terkonfirmasi meliputi announcement ID/version, content snapshot, category, mandatory, validity period, target snapshot, signature. UNIQUE `(announcement_id, announcement_version)`.
- H-L08: elemen data konseptual terkonfirmasi meliputi announcement ID/version, user, idempotency key, read/sent/acknowledged timestamps. UNIQUE `(announcement_id, announcement_version, user_id)`.
- Keduanya tetap LOCAL; server tetap authoritative untuk konten dan bukti acknowledgement. ACK hanya sah setelah server mengonfirmasi.
- Arsip tidak memberikan nama/tipe seluruh kolom, PK, retry lifecycle, mapping user/device, expiry/withdrawal, atau retensi. Bagian ini tidak boleh ditutup dengan asumsi.

**Status:** fungsi, boundary, elemen data konseptual, dan unique key lulus rekonsiliasi sumber; skema fisik masih OPEN dan membutuhkan keputusan desain.

**Bukti backup:** DD `e9a37aea0b4099844c64ecacf8c3393b44ad6034`; Inventory `1c70dff39139d16b5fa1636d37522f2eb2be3daf`; ERD `c6c9ccb80e18f15c509be1871d6ecc5dba95ab7b`.


## 2Q. Penetapan rancangan H-L07 dan H-L08 — 2026-12-10

**Persetujuan pengguna:** rancangan kolom dan aturan H-L07/H-L08 disetujui untuk menjadi definisi spesifikasi resmi.

- H-L07 menetapkan PK UUIDv4, snapshot JSON konten/target, metadata kategori/mandatory/validity, signature, waktu cache, dan soft withdrawal; UNIQUE `(announcement_id, announcement_version)`.
- H-L08 menetapkan PK UUIDv4, referensi announcement/version/user, idempotency key, referensi operasi H-L04, timestamp baca/kirim/ACK, dan `ack_status`; UNIQUE `(announcement_id, announcement_version, user_id)` serta UNIQUE `(idempotency_key)`.
- Retry/backoff/error dikelola oleh H-L04 `sync_operations`; tidak ada retry engine duplikat. ACK hanya resmi setelah server mengonfirmasi. Tidak ada FK lintas database.
- H-L07/H-L08 tetap LOCAL; server authoritative untuk pengumuman dan bukti acknowledgement.

**Status:** SPECIFICATION-RESOLVED; TECHNICAL VERIFICATION masih PARTIAL. Tipe fisik final, indeks, signature verification, mapping identitas pusat, API, DDL, migration, dan uji retensi belum dilaksanakan. Tidak ada tabel baru atau DDL/migration dibuat.

**Bukti backup:** Data Dictionary `6f87be6f4f1c37694316813cd99edbf0a9a0e644`; Master Table Inventory `85f0e9f0db90b852a11d3220724ec18b26889763`; ERD `8cb8bcd158e38b4d569b22972ee227383f7682e8`.


## 2R. Register audit constraint database A–H — 2026-12-10

Dokumen kanonis baru: `docs/DATABASE_CONSTRAINT_AUDIT_A-H.md`.

- Mengonsolidasikan status audit per Domain A–H, standar pemeriksaan PK/FK/composite FK, UNIQUE, CHECK, index, nullability/default, ON DELETE/UPDATE, tenant isolation, idempotency, ledger, dan batas LOCAL/SERVER.
- Memulihkan constraint Domain H dari arsip `docs/arsip-chat-lama/domain-h-server-pusat-ddl-dan-spesifikasi.md`, termasuk aturan unik antrean registrasi, license cache, approval queue, sync outbox/cursor, announcement cache/ACK, server sync deduplication, serta indeks subscription/entitlement/admin audit.
- H-L07/H-L08 dicatat sebagai SPECIFICATION-RESOLVED berdasarkan keputusan pengguna; keduanya tetap belum TECH-VERIFIED.
- Domain A–G tetap OPEN/PARTIAL untuk audit fisik; hasil rekonsiliasi inventaris bukan bukti DDL/constraint lulus.
- Tidak ada DDL, migration, tabel, atau keputusan bisnis baru dibuat.

**Status:** BASELINE RECOVERED — NOT TECHNICALLY VERIFIED. Audit teknis berikutnya harus membuktikan setiap constraint terhadap DDL/schema Room/server dan test integritas aktual.

**Bukti backup:** commit dokumen `a174b27f6d5ab34fc8fb89684a13b8e81b3097e4`; file dapat dibaca di GitHub pada `docs/DATABASE_CONSTRAINT_AUDIT_A-H.md`.


## 2S. Pemulihan hasil audit blueprint DDL historis — 2026-12-10

Penelusuran ekspor percakapan lama dan repository menemukan audit DDL yang sebelumnya belum ditautkan ke register kanonis.

- Domain A: kandidat DDL Chat 32 (7 tabel, 6 index) pernah dieksekusi pada SQLite in-memory; syntax PASS dan foreign_key_check kosong pada database kosong. Ini bukan Room schema/migration/tenant runtime verification.
- Domain B: empat CREATE TABLE historis (`customers`, `services`, `orders`, `order_items`) telah direview untuk relasi/constraint; bukan skrip lengkap dan belum terbukti dieksekusi sebagai satu paket. B-01–B-14 tetap terbuka.
- Percakapan 31–32 menetapkan/review standar CHECK, UNIQUE, composite FK tenant, index, atomicity, serta perbedaan DDL SQLite/PostgreSQL.
- Artefak sumber sudah berada di `docs/arsip-chat-lama/`, termasuk 76 fragmen SQL/constraint dan kandidat A/B; dipertahankan sebagai arsip historis, bukan migration.
- Domain C–H: spesifikasi/constraint historis ditemukan, tetapi tidak ditemukan bukti pengujian DDL lengkap/runtime yang cukup untuk menyebutnya TECH-VERIFIED.

**Status:** historical blueprint audit recovered; Domain A partial SQLite syntax PASS; Domain B blueprint reviewed; C–H source/conceptual review. Seluruh DDL final, Room/PostgreSQL validation, migration dan integration tests tetap OPEN.


## 2U. Rekonsiliasi Project Baseline — 2026-12-10

**Bukti perubahan:** `PROJECT_BASELINE.md` commit `db711adfeff918582b2ec79bbc8f8d11c4cf664f`; Change Log mencatat pembaruan pada 10 Desember 2026.

- Project Baseline kini memakai 172 identitas fisik (140 LOCAL + 32 SERVER), 171 nama berbeda, Domain E 26 LOCAL + 2 SERVER, dan klasifikasi 87 MVP Inti + 91 MVP Lanjutan.
- Cakupan keuangan DEC-068–071 dinyatakan sebagai MVP komprehensif yang implementasinya dibagi M5-A sampai M5-D; sub-milestone tidak mengurangi scope produk.
- Application ID `com.sumberbarokah.zamira` dan namespace `com.nizamkhadijah.laundrymanagement` dicatat sesuai DEC-076.
- Status implementasi baseline diperjelas sebagai parsial; bukan bukti seluruh M0 atau milestone lain lulus.

**Hasil:** inventaris, keputusan keuangan MVP, dan identitas aplikasi pada Project Baseline lulus rekonsiliasi untuk bagian yang diperiksa. DOC-001 tetap PARTIAL secara keseluruhan.
## 2V. Koreksi referensi inventaris Product Specification — 2026-12-10

**Bukti perubahan:** `PRODUCT_SPECIFICATION.md` commit `b30e946f3d73c70d7ff2c969bfd310f537bbee7a`; `PROJECT_BASELINE.md` commit `db711adfeff918582b2ec79bbc8f8d11c4cf664f`; `MASTER_TABLE_INVENTORY.md` baseline aktif 172 identitas.

- Bagian 15 Product Specification tidak lagi menyebut rancangan 171 tabel sebagai jumlah baseline database. Referensi diganti menjadi 172 identitas fisik (140 LOCAL + 32 SERVER) dan 171 nama tabel berbeda.
- Kalimat baru secara eksplisit membedakan inventaris database global dari tahap implementasi modul persediaan/aset; tidak ada perubahan scope atau klasifikasi MVP.
- Perubahan dicatat pada Change Log commit `d773b37e0b964a0cdad4e892db40d6ffee862a68`.

**Hasil:** cross-check angka inventaris antara Product Specification, Project Baseline, dan Master Table Inventory lulus untuk bagian yang diperiksa. DOC-001 tetap PARTIALLY VERIFIED secara keseluruhan. Prioritas dokumentasi berikutnya adalah menyelaraskan angka pada `SYSTEM_ARCHITECTURE.md`; tidak ada perubahan backend, security decision, schema, DDL, migration, atau kode.
## 2W. Rekonsiliasi System Architecture — 2026-12-10

**Bukti perubahan:** `SYSTEM_ARCHITECTURE.md` commit `d17abf9e037fc5527a680158944e7f9dcbf6b58d`; Change Log commit `66631023ddfd924b5ee96908ec7de03c8c8772cb`.

- Jumlah tabel lokal dikoreksi dari 139 menjadi 140 identitas fisik; server tetap 32. Total baseline 172 identitas fisik dengan 171 nama berbeda.
- Boundary LOCAL/SERVER dipertahankan; tidak ada FK lintas database. `partner_program_rules` dicatat sebagai cache lokal dan sumber authoritative server.
- Urutan M5 diselaraskan menjadi M5-A pembayaran dasar/nota, M5-B pembayaran lintas order/customer dan payer pihak ketiga, M5-C piutang/deposit/saldo titipan/refund, dan M5-D akun keuangan/pengeluaran/transfer/setoran/penarikan/koreksi. Semua tetap scope MVP; dependency desain fisik Domain D tetap gate sebelum M5-B/C/D.
- Status implementasi pada dokumen tidak lagi menyiratkan repository belum memiliki kode; status disebut parsial dan tetap harus diverifikasi dari bukti aktual.
- Backend, hosting, autentikasi pusat, enkripsi database, dan keputusan teknis lain yang belum disahkan tidak diubah atau dinaikkan statusnya.

**Hasil:** angka inventaris dan urutan M5 pada System Architecture kini konsisten dengan Project Baseline, Product Specification, Master Table Inventory, dan Decision Register pada cakupan yang diperiksa. DOC-007 tetap PARTIALLY VERIFIED; keputusan backend/security dan bukti pengujian arsitektur masih terbuka. Tidak ada schema, DDL, migration, atau kode yang diubah.
## 2X. Pemulihan cakupan dan gap fisik Domain D — 2026-12-10

**Sumber yang diperiksa:** transkrip ekspor `Rancang Aplikasi Laundry (7)` dan `(29)`, DEC-068–078, Product Specification, Business Rules, Data Dictionary Domain D, ERD D21, Risk Register, dan `DATABASE_CONSTRAINT_AUDIT_A-H.md`.

- DEC-068–071 menegaskan pembayaran multi-metode, pembayaran bertahap/lintas order/lintas pelanggan/pihak ketiga, piutang, deposit dan saldo titipan terpisah, refund, multi-akun, pengeluaran, transfer, setoran/penarikan, serta koreksi sebagai MVP.
- Persetujuan eksplisit yang ditemukan pada transkrip juga mencakup kas kecil dan transaksi pemilik: setoran/tambahan modal, prive, pengembalian modal, pinjaman pemilik, dan pembayaran kembali. Keduanya dicatat sebagai DEC-077/078; pemetaan final disahkan melalui DEC-083/084 dan diselaraskan ke ERD/Data Dictionary/Physical Specification/Business Rules.
- R-FIN-05 ditutup untuk pemulihan definisi 13 kolom D21 dari transkrip (29). Data Dictionary dan ERD kini menggunakan FK eksplisit `account_transfer_id` sesuai whitelist sumber D7; tidak memakai `source_type/source_id` polimorfik.
- R-FIN-01/02/03/06/07 berstatus SPECIFICATION-RESOLVED / TECHNICAL VERIFICATION OPEN; R-FIN-07 bukan lagi gap keputusan konseptual. Gap tersisa adalah bukti DDL/constraint/runtime.
- `financial_accounts` menggunakan `account_type=PETTY_CASH`; pemeriksaan fisik disimpan di D23 `cash_counts`, dan selisih nonnol yang disetujui owner memakai `account_adjustments`. D22 `owner_funding_transactions` menjadi sumber transaksi modal/pemilik.
- D22/D23 dan FK sumber ketujuh sudah disahkan pada tingkat spesifikasi. DDL Domain D belum boleh dibekukan sebelum constraint dan perilaku teknis diuji.

**Status:** cakupan bisnis telah dipulihkan; definisi fisik Domain D belum selesai. Ini bukan izin menambah tabel secara otomatis dan bukan bukti TECH-VERIFIED.
## 2T. Audit konsolidasi dan koreksi status — 2026-12-10

Bagian ini adalah **snapshot status terbaru dan otoritatif** setelah membandingkan Verification Matrix pada `main`, dokumen induk, Decision Register, Master Table Inventory, register constraint, arsip percakapan lama, dan bukti repository. Bagian historis 2B–2S dipertahankan sebagai jejak audit; jika ada pernyataan yang bertentangan dengan bagian 2T, gunakan koreksi 2T.

### 2T.1 Koreksi atas temuan lama yang sudah diselesaikan

1. **Application ID bukan blocker.** `app/build.gradle.kts` pada `main` menetapkan `applicationId = "com.sumberbarokah.zamira"` dan namespace `com.nizamkhadijah.laundrymanagement`. DEC-076 mencatat pengguna menerima application ID tersebut. Konflik yang dicatat pada bagian 2C ditutup; jangan dibuka kembali tanpa keputusan/bukti baru.
2. **H-L07 dan H-L08 bukan lagi kekurangan spesifikasi konseptual.** Rancangan PK UUIDv4, kolom, unique key, snapshot/soft withdrawal H-L07, idempotency/ACK H-L08, dan delegasi retry ke H-L04 telah disetujui dan diselaraskan di ERD, Data Dictionary, Inventory, serta register constraint. Statusnya SPECIFICATION-RESOLVED, bukan TECH-VERIFIED. Pernyataan lama pada 2B, 2D, 2E, 2M, dan 2P yang menyebut kolom/PK/unique H-L07/H-L08 belum ditetapkan adalah snapshot historis dan telah superseded.
3. **D21 `account_transfers` telah direkonsiliasi pada tingkat sumber dan spesifikasi konseptual.** Definisi 13 kolom dari transkrip Rancang Aplikasi Laundry (29), nama `from_account_id`/`to_account_id`, pasangan posting OUT/IN, fee terpisah, atomicity, reversal, dan idempotency sudah dicatat di DD/ERD/Inventory. DDL, composite FK, UNIQUE/CHECK, index, dan uji atomik tetap OPEN. Pernyataan lama yang menyebut nama/kolom D21 masih belum dipulihkan tidak lagi berlaku.
4. **Audit blueprint DDL historis memang pernah dilakukan.** Domain A: kandidat Chat 32 lolos uji sintaks SQLite in-memory untuk 7 tabel/6 index dan FK check kosong pada database kosong; batas uji tetap berlaku. Domain B: empat CREATE TABLE telah direview, tetapi bukan paket lengkap dan tidak terbukti dijalankan utuh. Domain C–H memiliki source/conceptual review, bukan bukti DDL runtime menyeluruh. Rincian dan batas bukti ada pada bagian 2S dan `DATABASE_CONSTRAINT_AUDIT_A-H.md`.
5. **Ownership, klasifikasi, dan inventaris global telah direkonsiliasi.** Baseline aktif adalah 172 identitas fisik: 140 LOCAL + 32 SERVER, 171 nama berbeda; 75 MVP Inti + 97 MVP Lanjutan. `app_update_records` tetap kandidat yang tidak disahkan dan tidak dihitung. Seluruh 172 DD ID unik dan label tahap produk telah dicocokkan dengan inventaris; ini bukan bukti semua relasi/constraint fisik lulus.

### 2T.2 Temuan yang masih benar dan perlu ditindaklanjuti

1. **Project Baseline telah direkonsiliasi.** `PROJECT_BASELINE.md` pada commit `db711adfeff918582b2ec79bbc8f8d11c4cf664f` kini memakai 172 identitas (140 LOCAL + 32 SERVER), Domain E 26 LOCAL + 2 SERVER, klasifikasi 75 MVP Inti + 97 MVP Lanjutan, serta menegaskan cakupan keuangan DEC-068–071 sebagai MVP bertahap M5-A–D. Status implementasi juga diperjelas sebagai parsial; ini bukan bukti seluruh M0 selesai.
2. **Referensi inventaris Product Specification telah dikoreksi.** Commit `b30e946f3d73c70d7ff2c969bfd310f537bbee7a` memperbarui bagian 15 menjadi 172 identitas fisik (140 LOCAL + 32 SERVER) dan 171 nama berbeda. Kalimatnya juga menjelaskan bahwa inventaris global bukan instruksi membangun seluruh tabel atau modul persediaan pada tahap awal. Pemeriksaan silang angka dengan Project Baseline dan Master Table Inventory lulus untuk cakupan inventaris; DOC-001 tetap PARTIAL secara keseluruhan.
3. **System Architecture telah diselaraskan pada inventaris dan fase M5.** Commit `d17abf9e037fc5527a680158944e7f9dcbf6b58d` memperbarui jumlah lokal menjadi 140 identitas tabel fisik dan server 32, mencatat total 172 identitas/171 nama berbeda, serta membagi M5 menjadi M5-A–M5-D. Backend, hosting, autentikasi pusat, database pusat final, dan pilihan enkripsi database lokal tetap OPEN/DEFERRED sesuai Decision Register; DOC-007 tetap PARTIAL untuk keputusan dan verifikasi arsitektur lainnya.
4. **Database belum TECH-VERIFIED.** Rekonsiliasi nama, ID, domain, database, klasifikasi produk, dan source of truth tidak menutup audit kolom/tipe/nullability/default, PK/FK/composite FK, UNIQUE/CHECK, index, ON DELETE/UPDATE, tenant isolation, transaksi atomik, DDL Room/SQLite/PostgreSQL, dan migration. Tidak ada DDL/migration final yang disahkan oleh audit ini.
5. **Domain D masih memiliki gap desain fisik finansial.** Settlement grouping multi-metode, identitas payer terstruktur, alokasi lintas order/customer, transfer saldo titipan/customer credit, credit limit, sumber koreksi akun, serta ledger kas kecil dan transaksi pemilik (modal/prive/pinjaman) harus diselesaikan sebelum DDL Domain D dibekukan. D21 sendiri specification-resolved; R-FIN-05 ditutup hanya untuk pemulihan 13 nama kolom, bukan verifikasi DDL.
6. **Domain B belum memiliki paket DDL lengkap.** B-01 sampai B-14 dari audit historis tetap harus ditutup melalui rekonsiliasi sumber dan spesifikasi; empat CREATE TABLE historis tidak boleh dianggap sebagai schema Domain B lengkap.
7. **Provenance per tabel belum final.** Inventory menunjuk percakapan/domain sumber, tetapi belum seluruh baris memiliki rujukan langsung ke pesan pengguna yang menjadi otoritas keputusan.
8. **Security, UI/UX, acceptance, dan Change Log belum selesai.** Security perlu parameter KDF/backoff/lock/session, enkripsi DB/backup, recovery, retensi, threat controls. UI/UX perlu inventaris layar/wireflow/state/permission/acceptance visual. Test Strategy sudah lengkap sebagai strategi, tetapi test case dan hasil eksekusi belum tersedia. Change Log masih perlu rekonsiliasi tanggal, dampak, commit, sumber, dan status.
9. **Bukti implementasi/CI tidak boleh diasumsikan.** Audit dokumen ini tidak menjalankan workflow, build, unit test, instrumentation test, atau uji perangkat fisik. Tidak ada klaim PASS implementasi baru yang dibuat.

### 2T.3 Klasifikasi kelengkapan dokumen saat ini

Definisi kelengkapan tetap terpisah dari status verifikasi. DOC-008 dan DOC-012 dihitung lengkap hanya untuk peran baseline/strategi; kontrak implementasi API dan hasil eksekusi test memang ditunda atau belum tersedia.

| Kelompok | Dokumen | Jumlah |
|---|---|---:|
| Lengkap untuk perannya | DOC-001 Product Specification; DOC-008 API & Sync Contract (baseline konseptual); DOC-009 Business Rules; DOC-012 Test Strategy (strategi/governance); DOC-013 Decision Register; DOC-015 Open Issues & Risk Register (register awal) | 6 |
| Belum lengkap | DOC-002 Roadmap; DOC-003 MVP Scope & Acceptance; DOC-004 Functional Specification A–H; DOC-005 ERD/Database ERD/Physical Specification; DOC-006 Data Dictionary; Master Table Inventory; DOC-007 System Architecture; DOC-010 Security/Privacy/Backup; DOC-011 UI/UX; DOC-014 Change Log | 10 |
| **Total artefak utama yang dinilai** | **15 DOC bernomor + Master Table Inventory** | **16** |

DOC-015 lengkap hanya sebagai register awal; pengelolaan eksekusi risiko belum lengkap. DOC-008 tidak memerlukan endpoint/payload final sebelum milestone sinkronisasi. DOC-012 tidak dinyatakan lulus eksekusi hanya karena strategi test tersedia.

### 2T.4 Status verifikasi dan gerbang pembangunan

- **STORED:** dokumen dan arsip utama yang dirujuk pada audit ini tersedia di GitHub `main`; keberadaan file tidak sama dengan kelengkapan.
- **SOURCE/CROSS-VERIFIED parsial:** inventaris identitas/ownership/klasifikasi A–H, keputusan keuangan DEC-068–071 dan DEC-077/078, ownership DEC-OPEN-13–15, G1–G3 DEC-075, applicationId DEC-076, D21, dan rancangan H-L07/H-L08 telah direkonsiliasi pada cakupan yang dijelaskan.
- **TECH-VERIFIED:** belum ada domain database A–H yang lulus menyeluruh. Domain A hanya memiliki bukti syntax test untuk kandidat historis; tidak setara dengan schema Room/migration/data-integrity test.
- **FINAL:** belum ada dokumen induk yang dinyatakan FINAL setelah seluruh gerbang yang relevan.
- **Pembangunan bertahap:** implementasi milestone boleh dimulai hanya jika dokumen dan skema untuk milestone tersebut telah melewati gate lokalnya. Tidak perlu menunggu semua 175 identitas, tetapi jangan membangun fitur di atas definisi fisik yang masih OPEN.

### 2T.5 Urutan tindakan yang diperbarui

1. Tutup verifikasi teknis Domain D berdasarkan desain yang telah disetujui: composite FK tenant-aware, kepemilikan payer/order/customer, batas alokasi, CHECK/partial UNIQUE tujuh sumber `financial_transactions`, ledger transfer OUT/IN, approval, atomic posting, idempotency, reversal, dan migration. R-FIN-01/02/03/06 bukan lagi gap keputusan konseptual; R-FIN-07 telah dipetakan melalui DEC-083/084, D22, D23, dan FK sumber ketujuh; yang tersisa hanya verifikasi teknis.
2. Rekonsiliasi keputusan dan spesifikasi B-01–B-14 sebelum membekukan DDL Domain B; empat CREATE TABLE historis bukan schema lengkap.
3. Lanjutkan audit constraint per tabel A–H dengan bukti DDL/schema aktual; jangan mengulang audit inventaris yang sudah lulus.
4. Lengkapi provenance sumber per tabel, lalu audit DOC-003/004/007/010/011/014 berdasarkan kebutuhan MVP dan dependency.
5. Turunkan test case yang dapat dijalankan dan simpan bukti build/CI/perangkat hanya setelah benar-benar dieksekusi.

**Batas perubahan:** pembaruan ini hanya memperbaiki status audit dan rencana. Tidak mengubah keputusan produk, ownership, applicationId, schema, DDL, migration, atau kode aplikasi.

## 2Y. Snapshot rekonsiliasi terbaru — 2026-12-10

Bagian ini menggantikan status lama yang bertentangan pada snapshot 2T dan subbagian historis terkait. Catatan lama dipertahankan sebagai jejak audit, bukan status saat ini.

### 2Y.1 Baseline dan ownership

- Baseline aktif: **178 identitas fisik = 146 LOCAL + 32 SERVER; 177 nama berbeda**. `app_update_records` tetap kandidat dan tidak dihitung.
- Domain A–H: A8, B15, C15, D26, E26, F23, G25, H8 LOCAL; Domain D memuat D22 `owner_funding_transactions` dan D23 `cash_counts` selain D3A/D8A/D19A.
- Ownership G1–G3 dan legacy pointer A8–A10 tetap satu identitas fisik per tabel. Domain E/H ownership dan cache/server-authoritative boundary tetap mengikuti ERD Induk dan Master Table Inventory.

### 2Y.2 Domain D — keputusan spesifikasi yang sudah ditutup

- **DEC-079 — settlement:** `payment_settlements` mengelompokkan satu proses; `payments.settlement_id` wajib; `payer_customer_id` nullable dan snapshot payer dipertahankan. Settlement dapat melibatkan beberapa order/customer, dengan validasi dan approval lintas customer.
- **DEC-080 — transfer deposit/kredit:** `customer_deposit_transfers` dan `customer_credit_transfers` adalah header terpisah; ledger D16/D19 wajib membentuk pasangan OUT/IN identik secara atomik, tidak boleh membuat saldo negatif, dan koreksi menggunakan reversal.
- **DEC-081 — account adjustment:** `account_adjustments` adalah sumber eksplisit; `financial_transactions` mempunyai tepat satu dari tujuh FK sumber: `payment_id`, `expense_payment_allocation_id`, `refund_id`, `supplier_payment_id`, `account_transfer_id`, `account_adjustment_id`, atau `owner_funding_transaction_id`.
- **DEC-083 — petty cash:** akun `PETTY_CASH`; top-up melalui transfer; expense memakai jalur standar; setiap pemeriksaan dicatat di D23 `cash_counts`; variance nonnol yang disetujui owner diposting melalui `account_adjustments` berkategori `CASH_VARIANCE`. D23 bukan source FK finansial.
- **DEC-084 — owner funding:** lima tipe D22 `owner_funding_transactions`; arah kas IN/OUT ditentukan tipe; hanya POSTED membuat satu `financial_transactions` bertipe `OWNER_FUNDING` melalui FK ketujuh `owner_funding_transaction_id` dan satu `account_transactions`; ekuitas/kewajiban bukan pendapatan/biaya.
- **DEC-082 — credit limit:** `customers.credit_limit_amount` INTEGER Rupiah; 0 berarti tanpa fasilitas, nilai positif adalah batas, NULL berarti tanpa batas; perubahan diaudit dan pengecualian over-limit memerlukan persetujuan pemilik.
- R-FIN-01, R-FIN-02, R-FIN-03, R-FIN-06, dan R-FIN-07 berstatus **SPECIFICATION-RESOLVED / TECHNICAL VERIFICATION OPEN**, bukan gap keputusan desain. R-FIN-05 hanya ditutup pada pemulihan spesifikasi field D21, bukan DDL.
- Belum ada klaim TECH-VERIFIED: composite FK tenant-aware, CHECK/partial UNIQUE, index, posting atomik, concurrency/idempotency, reversal, dan migration masih perlu bukti implementasi serta pengujian.

### 2Y.3 Status dokumen dan tindakan

- Rekonsiliasi R-FIN-07 terbaru: Decision Register `e376fef`; ERD `7ecf06f`; Data Dictionary `f6a4f68`; Physical Specification `f2f898f`; Business Rules `d3533e5`; Constraint Audit `f449e9d`; Risk Register `bcdaaaa`; Master Table Inventory `2808cb5`; Project Baseline `d79df78`; System Architecture `bd0c795`; Product Specification `caab526`; Semuanya dokumen spesifikasi/audit, bukan bukti DDL runtime.
- DOC-005, DOC-006, dan Master Table Inventory tetap PARTIALLY VERIFIED; tidak ada domain database A–H yang lulus TECH-VERIFIED menyeluruh. Tidak ada dokumen induk yang FINAL.
- Prioritas berikutnya: (1) TECH-VERIFY D22/D23 dan seluruh Domain D menggunakan DDL/Room schema nyata; (2) lanjutkan Domain B dan provenance sumber per tabel. Tidak membuat tabel/kolom/DDL/migration baru tanpa keputusan dan gate yang sesuai.
- Audit ini hanya memperbarui status dokumentasi. Tidak menjalankan build, workflow, unit test, migration, atau uji perangkat; tidak ada klaim PASS implementasi.


### 2Z. Pemeriksaan teknis Domain D dan H — 2026-12-10

- Domain D: pemeriksaan spesifikasi dan constraint telah diturunkan sampai D22/D23 dan tujuh source FK. Namun arsip Domain D bukan DDL lengkap; tidak ditemukan bukti Room Entity/DAO/Database, migration, atau DDL executable yang dapat menjadi target pengujian. Status: **TECHNICAL VERIFICATION BLOCKED — schema evidence belum tersedia**.
- Domain H: boundary 8 LOCAL + 30 SERVER, ownership, unique-key minimum, transactional outbox, dedupe, cursor, approval, lisensi, dan ACK telah direkonsiliasi dari arsip. Arsip H bukan 38 CREATE TABLE lengkap; schema Room/SQLite dan PostgreSQL/server migration aktual belum tersedia sebagai bukti audit. Status: **TECHNICAL VERIFICATION BLOCKED — schema evidence belum tersedia**.
- Tidak ada klaim PK/FK/CHECK/UNIQUE/index, tenant isolation runtime, atomicity, idempotency, migration, build, atau test PASS untuk D/H.
- Gerbang berikutnya bukan menulis DDL dari asumsi: ambil artefak implementasi aktual pada branch/commit target (Room entities, DAO, database schema export, migrations; server migrations/schema dan test harness). Setelah itu audit per tabel dan jalankan test positif/negatif, tenant boundary, retry/concurrency, rollback, dan migration.
- Rincian temuan dan daftar artefak wajib dicatat pada `DATABASE_CONSTRAINT_AUDIT_A-H.md` bagian 10.


### 2Z.1 Bukti implementasi aktual — audit lanjutan

Target pemeriksaan: branch `main`, HEAD `6d25de9792482b24c09cccee51771a6903f5ab91` (sebelum commit dokumentasi audit ini).

- Room schema version 4 berisi enam entity core A/security. Schema export v1–v4 tidak memuat tabel Domain D maupun H-L01–H-L08; `AppDatabase.kt` juga hanya mendaftarkan enam entity tersebut dan migration 1→2→3→4.
- Domain D: 0/26 entity Room, tanpa migration/test D. Arsip DDL historis hanya memiliki dua statement lengkap (`financial_accounts`, `payments`), dan keduanya belum sesuai penuh dengan keputusan final: belum ada `PETTY_CASH`, settlement wajib, payer snapshot final, serta dua source FK terbaru untuk adjustment dan owner funding.
- Domain H: 0/8 entity lokal, tidak ada server schema/migration/backend pada repository. Blueprint PostgreSQL historis hanya memiliki lima CREATE TABLE dari 30 tabel server; delapan tabel lokal juga tidak mempunyai DDL Room.
- Test source yang ada menguji migrasi core Room v1–v4, bukan Domain D/H. Tidak ada hasil eksekusi build/test yang diklaim dalam audit ini.
- Temuan `business_security_settings` telah direkonsiliasi melalui DEC-085 sebagai A11 Domain A / LOCAL / MVP Inti; baseline aktif menjadi 178. Detail schema fisik tetap belum TECH-VERIFIED.

**Perubahan status:** D dan H tidak lagi sekadar `TECHNICAL VERIFICATION BLOCKED` karena menunggu artefak uji; pada HEAD yang diaudit, implementasi fisiknya memang belum ada. Status diperjelas menjadi **NOT IMPLEMENTED IN AUDITED MAIN / TECHNICAL VERIFICATION NOT APPLICABLE YET**. Tahap berikutnya adalah menyiapkan implementasi berdasarkan kontrak final dan baru kemudian menguji schema/migration. Rincian bukti ada pada `DATABASE_CONSTRAINT_AUDIT_A-H.md` bagian 10.4–10.7.


### 2Z.2 Penelusuran fragmen SQL historis
Tiga berkas arsip fragmen SQL (76 blok historis) telah diperiksa untuk menghindari kesimpulan keliru bahwa D/H sama sekali tidak pernah memiliki SQL. D memiliki dua CREATE TABLE lengkap serta potongan CHECK lima-source lama dan index alokasi pembayaran; H memiliki satu partial unique index untuk binding perangkat aktif. Fragmen tersebut tidak membentuk schema lengkap, beberapa CHECK finansial saling berbeda/lebih lama, dan seluruhnya tidak membuktikan implementasi Room/PostgreSQL pada branch `main`. Kontrak final tujuh-source Domain D tetap menjadi acuan; fragmen lama tidak boleh dieksekusi atau dirangkai menjadi migration. Lihat Constraint Audit bagian 10.8.

 
### 2Z.3 Audit implementasi aktual Domain A, B, C, E, F, dan G

Target: branch `main`, HEAD `1abf3e0777e851f8804f8f5a7773a1a41e84d818` sebelum commit dokumentasi audit ini. Domain D dan H tidak termasuk cakupan bagian ini.

- **Temuan historis pada HEAD yang diaudit:** Room v4 mendaftarkan enam entity; lima telah terpetakan saat itu ke Domain A dan `business_security_settings` belum tercatat dalam Master Table Inventory. **Temuan ini telah diselesaikan secara dokumenter oleh DEC-085:** entity keenam kini terdaftar sebagai A11.
- Domain A memiliki 8 identitas LOCAL; 6 terpetakan ke Room, sedangkan `audit_logs` dan `onboarding_progress` belum ditemukan sebagai entity/DAO/repository.
- Domain B 0/15, C 0/15, E 0/28 (26 LOCAL + 2 SERVER), F 0/23, dan G 0/25 terimplementasi sebagai tabel/entity pada source tree yang diaudit.
- E SERVER tidak memiliki backend/schema authoritative di repository. Tidak ada schema/migration server E yang dapat diuji.
- Layar Customers dan Orders masih empty state; Finance tetap placeholder. Ini konsisten dengan belum adanya persistensi Domain B/C/D, bukan bukti fitur transaksi sudah tersedia.
- Test source yang ada hanya mencakup area core A/security dan UI terkait; tidak ditemukan suite schema/migration/persistensi B/C/E/F/G. Tidak ada build/test/migration/device test yang dijalankan selama audit.
- Putusan: A **PARTIALLY IMPLEMENTED**; B/C/E/F/G **NOT IMPLEMENTED IN AUDITED MAIN**. Technical verification B/C/E/F/G belum applicable sebelum implementasi; A memerlukan audit constraint/migration untuk lima entity yang sudah ada dan penyelesaian dua tabel yang belum ada.
- DEC-085 menutup isu identitas `business_security_settings`; baseline inventaris berubah menjadi 178 (146 LOCAL + 32 SERVER; 177 nama berbeda).

Rincian bukti dan matriks domain tercatat pada `DATABASE_CONSTRAINT_AUDIT_A-H.md` bagian 11.


### 2Z.4 Pemeriksaan kesiapan implementasi database — 2026-12-10

**Target pemeriksaan:** branch `main`, HEAD `5a32dd452648ecd1f9d5b74fb0215c13624fa950`. Pemeriksaan ini menilai apakah kontrak, keputusan, dependency, schema/migration, test harness, dan infrastruktur sudah cukup untuk memulai implementasi database secara terkendali. Ini bukan implementasi atau eksekusi test baru.

#### A. Hasil readiness gate

| Area kesiapan | Hasil | Bukti / gap |
|---|---|---|
| Konvensi fisik global | **READY WITH LIMITS** | UUID TEXT, uang INTEGER Rupiah, berat INTEGER gram, UTC Unix milliseconds, Room/SQLite lokal, pemisahan LOCAL/SERVER, dan larangan FK lintas database sudah ditetapkan. |
| Inventaris dan ownership | **READY AS CATALOG ONLY** | 178 identitas fisik (146 LOCAL+32 SERVER) dan ownership sudah direkonsiliasi. Inventaris sendiri menegaskan definisi fisik belum seluruhnya TECH-VERIFIED; bukan sumber DDL siap eksekusi. |
| Kontrak kolom dan constraint seluruh domain | **NOT READY** | Data Dictionary/ERD masih menyatakan PK/FK, nullability, index, CHECK, referential action, dan migration belum TECH-VERIFIED. Beberapa aturan lintas baris/agregat memerlukan transaksi/locking, bukan CHECK sederhana. |
| Implementasi lokal yang sudah ada | **PARTIAL** | Room v4 berisi enam entity: seluruhnya terpetakan ke Domain A setelah DEC-085 mengesahkan A11 `business_security_settings`. A `audit_logs` dan `onboarding_progress` belum ada. |
| Domain B/C/E/F/G lokal | **NOT READY / NOT IMPLEMENTED** | Tidak ada entity/DAO/repository/schema migration untuk B 15, C 15, E 26 LOCAL, F 23, G 25 pada source tree yang diaudit. |
| Domain D | **NOT READY / NOT IMPLEMENTED** | 0/26 entity Room; keputusan konseptual DEC-079–084 sudah ada, tetapi kontrak fisik/DDL/migration dan test belum tersedia. |
| Domain H/server | **NOT READY / PLATFORM DECISION DEFERRED** | 0/8 H LOCAL dan tidak ada 30 tabel server, backend atau server migration. PostgreSQL masih kandidat; framework, hosting, auth dan deployment belum diputuskan. H bukan prasyarat untuk database lokal MVP pertama. |
| Migration dan schema export | **PARTIAL** | Room schema v1–v4 tersedia untuk enam entity core. Belum ada migration untuk domain operasional lain. Migration wajib eksplisit/non-destruktif, tetapi jalur upgrade domain baru belum dibuat. |
| Test harness | **PARTIAL** | Workflow Android menjalankan `:app:testDebugUnitTest`; Room testing/Robolectric dependencies tersedia. Test source saat ini mencakup core A/security, belum ada suite schema/DAO/migration untuk B–G atau D. |
| CI evidence | **LIMITED POSITIVE** | Workflow terakhir yang ditemukan sukses pada commit kode `5084adcf4e377a56b02f2c60fc44af610117f2e5` (run 48506083820), bukan pada HEAD dokumentasi audit `5a32dd...`. Ini bukan bukti bahwa domain baru sudah teruji. |
| Keamanan database/backup | **NOT READY FOR RELEASE** | Tenant isolation merupakan baseline, tetapi SQLCipher/enkripsi DB lokal, enkripsi backup, retensi, dan recovery belum final. Sebelum implementasi fitur sensitif, tentukan kebutuhan sesuai milestone; sebelum rilis, tutup seluruh kontrol terkait. |
| Keputusan yang menghalangi database lokal MVP | **NO GLOBAL BLOCKER FROM SERVER CHOICE** | PostgreSQL/server API boleh tetap deferred untuk MVP lokal. Namun jangan membuat schema H/server atau sync sebelum pilihan platform dan kontrak API dibekukan. |

#### B. Putusan keseluruhan

**DATABASE IMPLEMENTATION READINESS: NOT READY FOR BROAD IMPLEMENTATION.**

Catatan baseline terkini: DEC-085 menambah A11 dan mengubah inventaris menjadi 178 identitas (146 LOCAL + 32 SERVER). Putusan kesiapan teknis di bawah tetap berlaku; penambahan identitas tidak mengubah status TECH-VERIFIED.

Fondasi Room core sudah ada dan CI pernah berhasil pada commit kode sebelumnya, tetapi database operasional belum siap dibangun massal berdasarkan dokumen saat ini. Baseline 178 adalah katalog identitas, bukan 178 spesifikasi fisik yang telah dibekukan. Status tidak boleh dinaikkan hanya karena ERD/Data Dictionary memuat nama dan deskripsi tabel.

**Cakupan yang boleh diteruskan:** implementasi bertahap pada database LOCAL MVP, satu dependency slice pada satu waktu, setelah kontrak fisik slice tersebut diverifikasi. Jangan menunggu backend/server untuk memulai fitur lokal yang tidak bergantung pada server.

#### C. Gerbang wajib sebelum setiap slice database

1. Daftar tabel slice dan dependency-nya eksplisit; tidak menarik semua tabel satu domain sekaligus.
2. Setiap tabel mempunyai field, tipe, nullability, default, PK, FK, UNIQUE, CHECK, index, dan referential action yang dibutuhkan. Relasi tenant memakai composite FK atau mekanisme setara yang telah diuji.
3. Aturan lintas baris/agregat memiliki strategi transaksi atomik, locking/unique key, dan idempotency; jangan mengandalkan validasi UI.
4. Entity/DAO/repository dan migration ditambahkan bersama; migration dari setiap schema version yang didukung harus non-destruktif.
5. Schema export terbaru diperiksa terhadap hasil migration dan kontrak; test DAO, constraint, transaction, rollback, duplicate/retry, dan migration ditulis.
6. CI dijalankan pada commit perubahan dan hasilnya diperiksa. Setelah itu uji perangkat fisik sesuai acceptance; jangan menyamakan CI dengan uji perangkat.
7. Diff, commit, schema export, hasil test, dan defect dicatat sebelum slice berikutnya dimulai.

#### D. Urutan kesiapan yang disarankan

1. **Lanjutkan verifikasi teknis Domain A**: audit enam entity yang ada (termasuk A11 `business_security_settings`) terhadap Data Dictionary, terutama composite tenant FK, uniqueness, referential action, dan migration v1–v4; `audit_logs` dan `onboarding_progress` tetap gap implementasi terpisah.
2. **Bekukan kontrak fisik slice Domain B minimum** yang diperlukan untuk pelanggan/CRM dan pesanan, termasuk dependency serta constraint; jangan membangun seluruh 15 tabel B sekaligus.
3. **Bekukan slice Domain C yang dibutuhkan alur order** setelah B siap; pastikan service/category dan dependency produksi yang relevan ditutup sebelum migration.
4. **Domain D** mengikuti urutan dependency setelah model order/pelanggan tersedia; DEC-079–084 harus diterjemahkan menjadi constraint dan test, bukan hanya kolom.
5. **Domain E/F/G** dijadwalkan per kebutuhan MVP dan dependency. G perlu diuji atomic sequence; F perlu keputusan costing/unit sebelum valuation/purchasing. E server menunggu platform pusat.
6. **Domain H/server dan sync** tetap deferred sampai keputusan backend, auth, deployment, API dan threat model dibuat.

#### E. Temuan yang sengaja tidak diubah

- Baseline inventaris setelah DEC-085 adalah 178 (146 LOCAL+32 SERVER); `business_security_settings` resmi dihitung sebagai A11.
- Tidak ada DDL, entity, migration, atau perubahan kode yang dibuat dalam pemeriksaan readiness ini.
- Tidak ada build/test baru yang dijalankan. Workflow sukses yang disebut di atas adalah run historis pada commit kode sebelumnya.
- Keputusan backend PostgreSQL, enkripsi DB lokal, dan retensi tetap mengikuti status OPEN/DEFERRED di Decision Register; audit ini tidak mengubah keputusan tersebut.

 
## 2Z.5 Rekonsiliasi consistency gate Domain A — 2026-12-10

**Cakupan:** pembandingan Master Table Inventory, ERD Induk Final, Data Dictionary Final, Physical Specification, Risk Register, serta source Room dan schema export pada branch `main`.

| Pemeriksaan | Bukti | Putusan |
|---|---|---|
| Identitas A1–A7 pada inventory/ERD/DD | Tujuh identitas desain Domain A konsisten; A6 `audit_logs` dan A7 `onboarding_progress` ada pada seluruh dokumen desain | PASS — hanya untuk identitas desain A1–A7 |
| A11 `business_security_settings` | Room v4, Data Dictionary, ERD, dan Master Table Inventory telah diselaraskan melalui DEC-085 | PASS — identity/ownership; physical constraints and runtime behavior remain unverified |
| Implementasi A6/A7 | Tidak ditemukan Room entity/DAO/repository | IMPLEMENTATION GAP — bukan konflik desain |
| FK `users.business_id` | FK satu kolom ke root tenant `businesses(id)`; UNIQUE `(business_id,id)` tersedia untuk child FK | PASS — sesuai untuk root tenant; runtime belum diuji |
| FK `registered_devices.business_id` | FK satu kolom ke root tenant `businesses(id)`; UNIQUE `(business_id,id)` tersedia untuk child FK | PASS — sesuai untuk root tenant; runtime belum diuji |
| FK `user_permissions` dan `user_sessions` | Composite FK tenant-aware dinyatakan pada entity | PASS pada deklarasi source; runtime belum diuji |
| Build/migration/unit/device test | Tidak dijalankan dalam rekonsiliasi ini | NOT RUN |

**Putusan Langkah 2 setelah DEC-085:** konflik identitas Domain A telah ditutup; A11 tercantum konsisten pada ERD, Data Dictionary, dan Inventory. Domain A identity consistency gate **PASS**. Ini bukan kelulusan teknis schema: enam entity masih memerlukan audit fisik/runtime, A6/A7 belum diimplementasikan, dan tidak ada build/test/migration/device test baru yang dijalankan. Baseline aktif 178 (146 LOCAL+32 SERVER). Tidak ada DDL, Entity, DAO, schema, atau migration yang dibuat/diubah.


## 2Z.6 Audit dependensi dan kesiapan pengujian — Langkah 5 (pembaruan 2026-12-10)

**Snapshot terbaru:** branch `main`, merge commit `f5fd69c52138cf5fe1b6ee33b350111a75f69757`. Pembaruan ini menggantikan snapshot readiness sebelumnya pada Bagian 2Z.6.

### A. Peta dependency MVP

Peta dependency M0→M1→M2→M3→M4→M5→M6 tetap berlaku: businesses→users→permissions/session; customer + service/catalog→orders/order_items; orders/order_items→production/QC/handover dan finance; payment base→sub-slice finance; local DB + attachment→backup/restore. Server/H/sync tetap DEFERRED dan bukan dependency global MVP lokal. Keputusan OPEN/DEFERRED ditempatkan pada milestone pemiliknya.

### B. Bukti implementasi dan pengujian terkini

| Area | Bukti aktual | Status |
|---|---|---|
| Unit test source | 16 file, 148 deklarasi `@Test`, dominan Domain A/security/app shell | SOURCE AVAILABLE |
| Unit test execution | PR #1 run `48553670659`, commit `aac17304c737da49c5c19b3e668be31521489df3` — SUCCESS | PASS pada tree PR |
| Debug build | `:app:assembleDebug` pada run yang sama — SUCCESS; APK artifact tersedia | PASS pada tree PR |
| Room schema | AppDatabase v5; CI memverifikasi tepat satu export dengan `database.version=5` dan mengunggah artifact | PASS pada tree PR |
| Workflow | PR #1 digabung ke main pada `f5fd69c52138cf5fe1b6ee33b350111a75f69757`; push/PR otomatis dan workflow_dispatch aktif | COMPLETE |
| Main post-merge CI | Run `48556257411` untuk HEAD dokumentasi `d310d4a766039414ac37b8b0c1c118ef455e35e0` | IN PROGRESS saat snapshot |
| Instrumentation/device | `app/src/androidTest` tidak ditemukan; bukti checklist/log perangkat belum ada | NOT VERIFIED |
| Test operasional B–H | Belum ada test source operasional B–H pada source tree | NOT READY; dibuat bersama implementasi milestone |

### C. Temuan konsistensi scope dan keputusan terbuka

1. Scope pengelolaan pegawai dasar dan forced PIN change pada M1-02 disahkan melalui DEC-090; UI login umum tetap di luar cakupan M1-02.
2. DEC-OPEN-01/11 membatasi acceptance M4 (default workflow dan default partial handover).
3. DEC-OPEN-04/05 membatasi valuation/purchasing Domain F (metode costing dan konversi unit).
4. DEC-OPEN-08/09 perlu ditutup sesuai kebutuhan sebelum backup terenkripsi, retensi, dan rilis luas dinyatakan aman.
5. Backend/H/sync tetap deferred; bukan blocker untuk MVP lokal offline-first.
6. TC-SYNC-001 tetap pada milestone H/sync, bukan acceptance M6 local backup.

### D. Putusan Langkah 5

**LANGKAH 5 AUDIT: COMPLETE — PASS.** Deliverable dependency map dan kesiapan pengujian telah lengkap, termasuk CI otomatis dan validasi schema v5. Status ini tidak sama dengan release PASS. Acceptance execution M0/M1 masih menunggu uji perangkat fisik; M2–M6 belum siap sampai dependency dan test operasional tiap slice tersedia. Sisa readiness adalah bukti uji fisik M0/M1 dan test operasional tiap domain saat milestone B–H dibangun. Run pasca-merge main masih IN PROGRESS pada saat snapshot. Status ini bukan kelulusan release atau consistency gate keseluruhan.

### E. Batas pekerjaan

Tidak ada DDL, Entity, DAO, schema server, migration, atau source aplikasi yang diubah dalam penutupan gap Langkah 5. Perubahan kode hanya workflow CI. Langkah 4 tetap COMPLETE; Langkah 6 COMPLETE; consistency gate keseluruhan NOT PASSED / BLOCKED untuk schema freeze lintas domain.


## Status CI terkini setelah merge PR dokumentasi Tahap 1–5 — 10 Desember 2026

Commit merge PR #6 ke `main`: `56eacca6fa8c45e3cf2439e49f4b2bc38f12fd13`. Workflow push run `48569488772` terverifikasi berstatus `in_progress` saat audit Tahap 6. Belum ada kesimpulan `success` atau `failure` pada saat pencatatan. Run historis `48559088303` pada commit `3a38b0a28259faa99c400d377b4981a1b4eeda4c` tetap `completed / success`; hasil historis tersebut tidak boleh disamakan dengan run terbaru.


### Addendum hasil akhir CI run pasca-merge PR #6 — 10 Desember 2026

Run push `48569488772` pada commit `56eacca6fa8c45e3cf2439e49f4b2bc38f12fd13` kini berstatus `completed / success` (pemeriksaan ulang setelah snapshot awal `in_progress`). Ini hanya memperbarui status CI pada commit tersebut; bukti uji fisik dan acceptance milestone tetap terpisah.


## 0B. Audit dokumen induk — snapshot historis 12 Desember 2026

Catatan teknis pada tabel ini merekam baseline saat audit 12 Desember. Pernyataan Room v7 dan seluruh migrasi masih rencana telah superseded oleh implementasi G3 dan baseline Room v8 yang dicatat pada snapshot aktif serta bagian 0D.

**Cakupan:** `PROJECT_BASELINE.md`, `MVP_SCOPE_AND_ACCEPTANCE.md`, `ERD_INDUK_FINAL.md`, `MASTER_TABLE_INVENTORY.md`, `DATA_DICTIONARY_FINAL.md`, `DATABASE_PHYSICAL_SPECIFICATION.md`, `IMPLEMENTATION_ROADMAP.md`, `M1_07_SETTINGS_CONTRACT_AND_ACCEPTANCE.md`, `DECISION_REGISTER.md`, dan `LOCAL_DATABASE_MIGRATION_PLAN_V5_V10.md`.

| Pemeriksaan | Temuan | Tindakan/status |
|---|---|---|
| Batas MVP Domain B | ERD memberi label B5/B14/B15 sebagai MVP Inti/terbatas, bertentangan dengan DEC-126, Master Inventory, dan DOC-003 | ERD dikoreksi menjadi MVP Lanjutan; PASS untuk klasifikasi lintas dokumen yang diperiksa |
| Urutan Room migration | DOC-044 dan beberapa dokumen induk masih memuat urutan DEC-125 yang telah digantikan DEC-127 | Roadmap, DOC-044, Data Dictionary, dan Physical Specification diselaraskan ke v7→v8 G3; v8→v9 H2+E11–E15; v9→v10 C; v10→v11 D; v11→v12 G1/G2 |
| Baseline klasifikasi | Physical Specification masih menampilkan 80/97 dan menyebut seluruh Domain E MVP Lanjutan | Dikoreksi menjadi 87/91; pengecualian H2 dan E11–E15 dijelaskan sesuai DEC-132/134 |
| Keputusan terbuka | DOC-003 dan Project Baseline masih mencatat preset workflow sebagai OPEN | Dikoreksi: preset Medium dan konfigurasi tahap Owner sudah diputuskan DEC-092; partial handover DEC-093 |
| Status teknis | Dokumen spesifikasi berpotensi dibaca sebagai bukti implementasi | Dipertegas bahwa seluruh migration v7→v12 masih rencana; Room v7 adalah baseline pada snapshot audit 12 Desember; CI #282 tidak membuktikan uji perangkat fisik |

**Dokumen yang diperbarui:** Project Baseline, ERD Induk Final, MVP Scope & Acceptance, Implementation Roadmap, M1-07 Settings Contract, Database Physical Specification, Data Dictionary Final, dan Change Log. Master Table Inventory serta Decision Register diperiksa dan tidak memerlukan perubahan pada audit ini. DOC-038 (nama file historis V5_V10) telah diperiksa dan sudah memuat urutan v7→v12 yang benar.

**Putusan:** audit konsistensi dokumen induk yang menjadi acuan M3 — **PASS untuk temuan yang tercantum pada tabel**. Ini bukan pernyataan bahwa seluruh dokumen proyek atau seluruh constraint A–H telah diaudit tuntas; audit teknis fisik, Domain H, dan keputusan non-M3 yang masih terbuka tetap berada pada backlog dokumentasi. Tidak ada source aplikasi, DDL, Room Entity/DAO, migration code, build, test, atau GitHub Actions yang diubah/dijalankan.


## 0C. Recheck silang Master Inventory ↔ ERD ↔ Data Dictionary — 12 Desember 2026

**Tujuan:** memverifikasi drift setelah keputusan A11 (DEC-085), Domain D (D22/D23), dan scope M3 (DEC-132/134), tanpa mengulang audit field/relasi ERD–Dictionary yang telah dilakukan pada Consistency Gate Langkah 3 tanggal 10 Desember.

| Pemeriksaan | Hasil | Catatan |
|---|---|---|
| Identitas fisik | PASS — 178 | 146 LOCAL + 32 SERVER; 177 nama berbeda karena `partner_program_rules` hadir sebagai cache LOCAL E12 dan authoritative SERVER E27 |
| Ownership/domain | PASS | A=8, B=15, C=15, D=26, E=26 LOCAL+2 SERVER, F=23, G=25, H=8 LOCAL+30 SERVER |
| Kandidat deferred | PASS | `app_update_records` tetap dikecualikan dan tidak dihitung |
| M3 classification | PASS | H2 + E11–E15 LOCAL adalah MVP Inti terbatas; E27/E28 SERVER tetap MVP Lanjutan |
| ERD summary counts | CORRECTED | Angka lama 143/175/166 dan A=7/D=24 diperbarui menjadi 146/178 dan A=8/D=26 |
| Inventory Markdown structure | CORRECTED | Baris A11 `business_security_settings` dimasukkan kembali ke tabel inventory yang terputus oleh baris kosong |
| Data Dictionary summary | CORRECTED | Tanggal baseline dan hitungan Domain A/legacy pointers diselaraskan; contoh angka 172 yang sudah usang diperbarui |

**Batas audit:** seluruh nama tabel inventory ditemukan di ERD dan Data Dictionary; seluruh identitas inventory memiliki rujukan ID DD. Pemeriksaan ini tidak menyatakan seluruh 178 definisi kolom/relasi/constraint telah diverifikasi ulang. Domain H, D/F, E, dan migration tetap mempunyai item TECH-VERIFY tersendiri. Tidak ada keputusan bisnis baru.


## 0D. G3 implementation and verification status — diperbarui 13 Desember 2026

Catatan: snapshot readiness 12 Desember yang lebih lama telah superseded oleh bukti implementasi G3 pada Room v8. Informasi historis tidak digunakan sebagai status aktif.

**Normative source:** DEC-127, DEC-128, DEC-135, DEC-136, DEC-137; `M1_08_DOCUMENT_NUMBER_SEQUENCE_CONTRACT.md`.

**Specification lock:** G3/M1-08 Component A physical contract is LOCKED FOR IMPLEMENTATION by DEC-137. Implementation may proceed only against that contract. A mismatch or newly discovered technical conflict is a stop-and-escalate condition; do not silently alter the schema/contract. The lock does not cover M3 Component B or constitute implementation/test/device acceptance.

| Gate | Evidence in repository/current main CI | Current status |
|---|---|---|
| Canonical columns / keys / FK | Room Entity + exported schema v8; 9 fields; PK, tenant candidate key, unique business/type/period, A1 FK RESTRICT | IMPLEMENTED; schema evidence present |
| Validation triggers | Three managed triggers registered for fresh DB/open and migration; trigger SQL aligns with G3 reconstruction | IMPLEMENTED; automated trigger tests included |
| Config freeze | INSERT new-period mismatch rejected; UPDATE after any used period rejected; first allocation checks unused sibling periods; NULL/ORD normalized | IMPLEMENTED; automated trigger test source present |
| SQL defaults | Only `next_number DEFAULT 1`; padding/reset have no SQL defaults; ORDER allocator supplies explicit values | IMPLEMENTED; schema/entity evidence present |
| Lifecycle | identity immutable, next_number monotonic, DELETE/reset rejected | IMPLEMENTED; automated trigger test source present |
| Overflow | Long.MAX_VALUE stored sentinel; allocator predicate strictly less than sentinel; maximum issued Long.MAX_VALUE-1 | IMPLEMENTED in allocator/contract |
| Migration | Room v7→v8 created G3 only; v1–v8 unchanged | IMPLEMENTED; MIGRATION_7_8 and migration test source present |
| Fresh/migrated parity | Migration test compares upgraded v7→v8 against fresh v8 schema, including schema parity | Test source present; included in successful current main unit-test run |
| Automated tests / CI | Migration rollback, trigger drift/repair, trigger constraints, allocator behavior; CI run `49057886962` passed `:app:testDebugUnitTest` and `:app:assembleDebug` | PASS for current main CI run |
| Physical tablet | Install/upgrade, allocate, force-close, reopen, no duplicates/data loss | OPEN — release acceptance not evidenced |

**Implementation boundary:** M1-08 Component A (G3 Entity/DAO/trigger installer/allocator/migration/tests) is implemented. Remaining G3 acceptance is physical-device verification. M3 Component B (idempotency, H2 entitlement, E11–E15 credit, B10–B12 and A6 atomic order transaction) remains a separate implementation slice. G3 completion does not mean order creation is ready.

## DEC-139 — customer member-number policy verification (snapshot 12 Desember 2026; diperbarui ke baseline Room v8)

| Check | Expected/current status |
|---|---|
| Decision authority | DEC-010 and DEC-138 superseded by DEC-139; manual Owner assignment is active policy |
| Customer create | Staff may create customer with customer_number NULL |
| Assignment/change | Active Owner only; tenant-scoped unique; atomic and audited |
| Room schema | Current Room v8 remains unchanged for DEC-139; target nullable schema not implemented |
| Migration | Dedicated customer migration version/slot unallocated; excluded from G3 v7→v8 |
| G3 | Independent scope unchanged; M1-08 G3 implementation v7→v8 is completed under DEC-137 |
| Evidence | Documentation alignment only; no code, Room migration, build, automated test, or physical-device acceptance claimed |

Acceptance for the customer-number change remains OPEN until the dedicated migration and Owner/staff authorization, duplicate, audit, legacy-data, fresh-schema parity, and device tests are implemented and evidenced.


## 0E. M3 physical acceptance status — 14 December 2026

| Gate | Status | Evidence / next action |
|---|---|---|
| M3-B0–B6 implementation | COMPLETE | Implemented in the current M3 sequence; do not reopen without a defect. |
| M3-B7 integration and automated hardening | PASS | Commit `e0c3cd44d297fabc234befcabfb044b82cae3585`; CI run #489 success on exact commit. |
| Room v8→v9 migration and schema verification | PASS — AUTOMATED | CI #489 schema export/verification and migration regression gates. |
| M3-B8 physical acceptance | **PENDING** | User will run the checklist on Lenovo Idea Tab TB336FU and report actual results. |
| Physical/release acceptance | **NOT YET PASS** | Must be updated only after test evidence is reported and reviewed. |
| Production activation | **BLOCKED** | Also requires closure of server-side signing/grant, revocation, restore/reversal, and synchronization dependencies plus explicit approval. |

CI evidence: [GitHub Actions run #489](https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/49207097788). Exact candidate commit: `e0c3cd44d297fabc234befcabfb044b82cae3585`. CI is not a substitute for physical-device evidence.


## M4 document readiness — 14 Desember 2026

**Status: M4 SPECIFICATION SCOPE RECONCILED; child-schema/DAO verification and executable migration tests remain OPEN.** DEC-153 defers Simple/Detailed beyond initial MVP; DEC-154 closes legacy-order policy with a fail-safe v9→v10 migration precondition. DEC-147/148 defer loyalty beyond the initial MVP, DEC-149 resolves payment-status semantics at specification level; DEC-150 removes the Medium handover-stage deadlock; DEC-151 defines reasoned atomic A6-audited handover cancellation, and DEC-152 enforces one C12 detail per item per handover. This is document readiness only, not implementation or release acceptance.

| Deliverable | Canonical file | Registry ID | Status | Remaining gate |
|---|---|---|---|---|
| Business rules and functional contract | M4_BUSINESS_RULES_FUNCTIONAL_SPECIFICATION.md | DOC-048 | SPECIFICATION-RESOLVED FOR MEDIUM-ONLY M4 SCOPE | Field-level DDL/DAO and runtime TECH-VERIFY |
| Data dictionary finalization | M4_DATA_DICTIONARY_FINALIZATION.md | DOC-049 | SPECIFICATION BASELINE | Exact field/constraint comparison with DD/ERD and parent schema |
| Physical database finalization | M4_PHYSICAL_DATABASE_FINALIZATION.md | DOC-050 | SPECIFICATION BASELINE | DAO query/index plan, Room DDL/schema export, trigger/runtime verification |
| Migration and compatibility | M4_MIGRATION_COMPATIBILITY_PLAN.md | DOC-051 | SPECIFICATION READY | Verify actual Room v9 source/schema before coding v9→v10 |
| Test strategy and acceptance | M4_TEST_STRATEGY_ACCEPTANCE_MATRIX.md | DOC-052 | TEST PLAN READY | Automated execution of DEC-146 retry/failure cases, CI evidence, physical tablet acceptance |

### M4 scope lock

- M4 Core = C1–C8 and C11–C15 (13 LOCAL tables).
- C9/C10 remain MVP Lanjutan; not part of Room v10.
- Room baseline v9; M4 target v10. Migrations v1–v9 immutable.
- Medium workflow default (DEC-092); partial handover OFF by default (DEC-093).
- C15 exactly one source (incident XOR QC); C12 quantity is actual grams for KG and integer units for non-KG.
- Incident photo/attachment schema and UI excluded from M4 Core pending a separately approved storage/retention/backup/offline contract.
- A2 role remains OWNER/EMPLOYEE; Cashier/Production are A3 permission presets, not role enum values.
- C reads B10.payment_status maintained by Domain D; Owner override is operational only and never posts D ledger.
- Full handover is durable C11/C12 + B10 HANDED_OVER fact. E owns any later point grant; C never writes E ledger. Customer/partner earning and credit-to-perfume exchange earning are deferred beyond initial MVP by DEC-147/148.

### Remaining blockers before implementation/release

1. **CLOSED for baseline:** current AppDatabase.kt declares Room v9, registers migrations v1→v9, and has no fallbackToDestructiveMigration; schema export 9.json exists. A2 users, A6 audit_logs, B10 orders and B11 order_items plus required candidate keys were inspected. Evidence: AppDatabase.kt SHA ecb9196eab831f6a9ad4850fbdf9a38aedc60008; schema 9.json SHA 9955280bc43665f659f17bc749f1a1002ba29a3d. This does not verify C child DDL or runtime.
2. Loyalty scope: DEC-OPEN-16 is deferred by DEC-147 and DEC-OPEN-17 is deferred by DEC-148. E6/E7 and E16/E17 remain MVP Lanjutan; customer/partner point earning, credit-to-perfume exchange earning, and redemption are outside the initial MVP. DEC-026 remains a later product capability. M4 preserves durable full-handover facts for future Domain E reconciliation; formulas and eligibility must be finalized before that milestone.
3. DEC-OPEN-18 is closed by DEC-149 at specification level. Verify D3 CONFIRMED/REVERSED, D4 allocation, D12 REQUESTED/APPROVED/PAID, multi-order refund attribution, atomic B10 recomputation, concurrent updates, and post-HANDED_OVER behavior. Domain C only consumes B10 and never calculates payment_status. Runtime/DDL/physical tests remain TECH-VERIFY OPEN.
4. Physical schema closure: compare every C field, candidate key, composite FK, CHECK and actual A2/B10/B11 parent schema, including DEC-146 idempotency fields and indexes.
5. Implementation evidence: no M4 entity, DAO, migration, test execution, CI or tablet acceptance is claimed by these documents.
6. Preset completeness: DEC-OPEN-19 remains open. Only Medium has a canonical ordered stage set; Simple/Detailed must not be exposed or seeded yet.
7. Legacy order compatibility: DEC-OPEN-20 remains open. Do not invent C3 snapshots for v9 orders; define treatment for still-open orders before production release.

M4 may begin controlled implementation after blocker 4 (child schema/DAO-level closure) is completed; Room v9 parent baseline blocker 1 is closed. Loyalty functionality remains disabled/deferred by DEC-147/148 and is not a pending M4 decision. DEC-150 makes HANDED_OVER a system-managed post-handover stage excluded from readiness. Simple/Detailed are deferred by DEC-153. Legacy-order policy is resolved by DEC-154; migration execution/rollback tests remain an implementation gate. The payment gate uses B10 as the current source and must fail closed on inconsistent state. M4 must not be marked TECH-VERIFY PASS until executable evidence exists.


### M4 decision closure — DEC-153/154

- DEC-OPEN-19: DEFERRED by DEC-153. M4 supports only Medium; Simple/Detailed are outside initial MVP and are not implementation blockers.
- DEC-OPEN-20: CLOSED by DEC-154. Migration v9→v10 rejects any nonterminal B10 order before schema creation and must roll back cleanly. No legacy C3/C4 snapshots or B10 rewrites.
- Remaining M4 documentation/implementation gate is technical: verify every C child field/key/FK/CHECK/index, implement Room v10, execute fresh/upgrade/rollback/negative/concurrency/idempotency tests, obtain CI evidence, then test on the physical tablet.


## Addendum — Audit fisik final Domain C M4, 14 Desember 2026

Rujukan audit lengkap: `docs/DOMAIN_C_FINAL_PHYSICAL_AUDIT.md`.

| Gate | Hasil | Bukti / batas |
|---|---|---|
| Inventaris Domain C | PASS | 15 tabel LOCAL; M4 Core C1–C8 + C11–C15 = 13; C9/C10 deferred. |
| Konsistensi DOC-029/DOC-049/DOC-050/DD/ERD/DEC | PASS setelah addendum DOC-029 | Aturan idempotensi, C3 lifecycle, C8 resolution, C11/C12, C13, dan C15 direkonsiliasi. |
| Parent key Room v9 | PASS untuk parent yang diperiksa | A2/B10/B11 key sesuai DOC-050. Tidak membuktikan child schema. |
| SQL rekonstruksi Domain C | FAIL sebagai basis implementasi | Lima tabel command belum memuat idempotensi; C12 UNIQUE hilang dan trigger INSERT salah/bypass untuk header CANCELLED; CHECK C3/C13 terlalu longgar. |
| Room v10 child schema/DAO | OPEN / NOT IMPLEMENTED | Belum ada Entity/DAO/schema export v10 yang diverifikasi. |
| Migration v9→v10 | OPEN / NOT IMPLEMENTED | DEC-154 harus menjadi gate pertama; rollback/reopen v9 belum diuji. |
| Automated runtime/concurrency/CI | OPEN | Belum ada bukti terbaru pada implementasi Room v10. |
| Physical tablet | NOT RUN | Belum ada bukti install/fresh/upgrade/operational test M4. |

**Putusan:** spesifikasi fisik M4 Domain C **PASS setelah rekonsiliasi dokumentasi**, tetapi SQL rekonstruksi **tidak boleh disalin** sebagai Room v10. TECH-VERIFY Domain C tetap OPEN sampai Room schema, migration, test, CI, dan uji tablet dibuktikan. Laporan validator historis run #55 bukan bukti untuk HEAD main saat audit ini.


## Addendum — Status Milestone 2 Tahap E (Kalkulator Harga) — 14 Desember 2026

**Status Tahap E: PASS — sesuai konfirmasi eksplisit pengguna.**

| Kriteria | Indikator | Status |
|---|---|---|
| M2-36 | Perhitungan harga dasar | PASS |
| M2-37 | Berat minimum | PASS |
| M2-38 | Pembulatan half-up | PASS |
| M2-39 | Biaya minimum | PASS |
| M2-40 | Biaya tambahan | PASS |
| M2-41 | Overflow dan input tidak valid | PASS |

**Batas evidensi:** status PASS di atas adalah status penerimaan yang dikonfirmasi pengguna. Pada percakapan ini pengguna menyatakan alur pesanan belum tersedia sehingga checklist uji melalui UI pesanan tidak dapat dijalankan. Karena itu, addendum ini tidak mengklaim bahwa enam skenario telah dieksekusi pada perangkat fisik, tidak menambahkan bukti screenshot/log, dan tidak menggantikan kebutuhan unit test kalkulator serta verifikasi integrasi saat alur pesanan tersedia. Jangan menafsirkan status penerimaan Tahap E ini sebagai bukti bahwa fitur pesanan atau release acceptance telah lulus.

## Addendum snapshot aktif setelah M4 v10 dan keputusan C16 — 15 Desember 2026

Baseline implementasi Room: v11 pada main, commit `06ca833698151a295256113654a1daaa6d8a6e4a`. CI run #710 (`49423890813`) SUCCESS untuk unit tests, Debug APK, schema v11 guard, dan artifacts. Migration v9→v10 dan v10→v11 telah diimplementasikan serta CI-tested; acceptance upgrade dari database v10 nyata pada tablet masih PENDING.

Baseline inventaris setelah C16: 179 identitas (147 LOCAL + 32 SERVER; 178 nama berbeda). C16 ada pada schema Room v11; schema v10 tetap historis dan tidak berubah.

Urutan migration terkini: v9→v10 Domain C C1–C8/C11–C15 (implemented); v10→v11 C16 (implemented; CI #710 PASS); v11→v12 Domain D (planned); v12→v13 Domain G1/G2 (planned). DEC-155 supersedes only old Domain D/G version allocation in DEC-127.

| Area | Status terkini | Batas evidensi |
|---|---|---|
| Room v11 / migration v10→v11 | CI #710 PASS | Physical upgrade from real v10 database pending |
| C16 implementation / DEC-156 | IMPLEMENTED; CI #710 PASS | Physical upgrade from real v10 database pending |
| Migration v10→v11 | IMPLEMENTED; automated tests and CI #710 PASS | Physical upgrade/reopen test on tablet pending |
| Cancellation idempotency DEC-151 | Implemented through C16; CI #710 PASS | Broader M4 acceptance and physical device tests remain pending |
| Domain D v11→v12 | PLANNED | Version allocation changed; domain contract unchanged |
| Domain G v12→v13 | PLANNED | Version allocation changed; domain contract unchanged |

Audit lama tetap histori sesuai tanggalnya. Addendum ini snapshot terbaru dan mengoreksi status implementasi berdasarkan commit v11 serta CI #710; tidak mengubah status physical acceptance yang tetap OPEN.


**Snapshot koreksi 15 Desember 2026:** Room v11 dan C16 migration v10→v11 telah terimplementasi pada commit `06ca833698151a295256113654a1daaa6d8a6e4a`; CI #710 SUCCESS. M4.4 automated coverage lebih luas dan M4.5 physical acceptance belum boleh dinyatakan selesai hanya berdasarkan CI.

## Addendum verifikasi Domain D/G — hasil run #62 — 15 Desember 2026

| Area | Bukti/status terbaru | Putusan |
|---|---|---|
| DDL A/B/C/D/G rekonstruksi | GitHub Actions run #62 `49538255630`, commit `3f44263890ca0d46cd8526e9e20257dd77f6856d`, SQLite 3.46.1; 86 tabel, FK check 0, validator dan focused negative tests lulus | **DESKTOP SQLITE PASS** |
| D8 non-POSTED source guard | Fixture valid D3/D7/source/account/amount/direction dengan D7 `REVERSED`; insert D8 ditolak oleh guard POSTED yang dimaksud | **PASS — DESKTOP SQLITE TEST** |
| D17 transfer constraints/ledger | transfer_number UNIQUE, idempotency, OUT/IN pairing, balance, completion pair, immutability | **PASS — FOCUSED DESKTOP SQLITE TEST** |
| X-20 G3 allocator + D17 header transaction | DDL/test source lulus; belum ada repository/DAO D17 yang mengintegrasikan allocator dan header | **OPEN — APPLICATION NOT IMPLEMENTED/VERIFIED** |
| X-21 G1/G2/A6 transaction | DDL guards tersedia tetapi pairing belum DB-enforced; Room G1/G2 v12→v13 belum diimplementasikan | **OPEN — APPLICATION NOT IMPLEMENTED/VERIFIED** |
| Room v11→v12 Domain D | Belum ada migration/entity/DAO Domain D yang diverifikasi pada baseline v11 | **OPEN — NOT IMPLEMENTED** |
| Room v12→v13 G1/G2 | Belum ada migration/entity/DAO G1/G2 yang diverifikasi | **OPEN — NOT IMPLEMENTED** |
| Android Debug APK | Run #863 pada commit `3f44263890ca0d46cd8526e9e20257dd77f6856d` masih berjalan saat addendum ini dibuat | **PENDING — recheck workflow** |
| Android SQLite dan tablet fisik | Belum ada instrumentation/upgrade evidence untuk D/G | **NOT RUN** |

**Batas keputusan:** hasil run #62 hanya meluluskan desktop SQLite source DDL dan focused constraints. Tidak mengubah status implementasi Room v11, tidak membuktikan migration/DAO/concurrency, dan tidak menggantikan acceptance fisik. X-20/X-21 tetap release/implementation blockers sebelum Domain D/G dapat dianggap siap implementasi.

## Addendum status workflow pada HEAD dokumentasi terbaru — 15 Desember 2026

HEAD yang diperiksa: `5dad9f9f7644fa97e2f2bcdd2183ac063cf05dad`.

- SQLite validator run #66 (`49538651542`): **SUCCESS** pada HEAD tersebut.
- Android Debug APK run #867 (`49538651701`): **IN PROGRESS** saat pemeriksaan terakhir; belum ada klaim unit test, assembleDebug, Room schema export, atau artifact berhasil.
- Perubahan sejak commit `3f44263890ca0d46cd8526e9e20257dd77f6856d` hanya menyentuh empat dokumen: checklist, cross-domain audit, laporan SQLite, dan verification matrix. Tidak ada source aplikasi, migration, applicationId, atau namespace yang diubah.
- X-20 dan X-21 tetap OPEN sebagaimana gerbang integrasi pada `docs/08-TEST-CHECKLIST.md`.


## Addendum M5-UI-03 — audit integrasi Finance, permission, dan nota (17 Desember 2026)

**Acuan source:** branch `main`, commit saat audit UI-03 setelah pencatatan M5-PAY-01. Audit read-only; tidak menjalankan CI/test.

| Area | Bukti | Status |
|---|---|---|
| FinanceScreen | Placeholder metric dan empty state; tidak menerima ViewModel/UI state/data | GAP / BLOCKER |
| Navigation | KEUANGAN terdaftar; seluruh MainDestination ditampilkan pada bottom nav, rail, drawer tanpa permission filter yang terlihat | GAP / HIGH |
| Permission vocabulary | PAYMENT_RECEIVE, PAYMENT_REFUND_REQUEST, REPORT_VIEW, SETTINGS_MANAGE tersedia; mapping view/history/receipt/template belum terverifikasi | PARTIAL |
| Payment data layer | Payment/Finance DAO dan repository/use case belum ditemukan | GAP / BLOCKER |
| Receipt DAO/repository | Receipt document/template DAO dan repository tersedia | PASS — domain/data layer |
| Payment receipt gate | Repository menolak payment selain CONFIRMED; snapshot G6 berisi payment/payer/nominal/metode/template version | PASS — source contract |
| Receipt immutable history | Test G4/G5/G6 memverifikasi pending rejected, confirmed issued, dan immutable reprint snapshot | PASS — repository test source |
| Receipt UI/output | Preview/history/template settings UI dan integrasi PDF/WhatsApp/Bluetooth end-to-end belum terbukti | NOT VERIFIED / HIGH |
| Receipt permission | Jalur penerbitan memeriksa session/active user; permission spesifik untuk aksi receipt belum terbukti | NOT VERIFIED / HIGH |
| Physical UI acceptance | Belum ada bukti end-to-end pada perangkat | PENDING |

**Putusan:** M5-UI-03 NOT READY. Receipt infra tidak boleh salah dicatat sebagai belum ada: DAO/repository dan immutable snapshot sudah tersedia. Yang belum ada adalah integrasi UI/output serta bukti permission gate yang tepat. FinanceScreen tetap placeholder dan menunggu Payment DAO/repository/use case. Jangan menambah permission code/schema sebelum matriks permission dan kontrak bisnis yang ada direkonsiliasi.

Laporan: [M5_UI_03_INTEGRATION_AUDIT.md](M5_UI_03_INTEGRATION_AUDIT.md). Uji fisik M5-UI-04 baru dilakukan setelah implementasi mendapat otorisasi dan integrasi tersedia.
