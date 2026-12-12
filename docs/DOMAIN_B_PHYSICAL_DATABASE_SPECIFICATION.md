# DOC-028 — Spesifikasi Fisik Database Domain B

**Tanggal:** 10 Desember 2026  
**Status:** SPECIFICATION-RESOLVED FOR REVIEW / TECH-VERIFY NOT RUN.  
**Database:** LOCAL (SQLite / Room).  
**Cakupan:** B1–B15; bukan DDL siap migrasi, bukan schema freeze, dan bukan TECH-VERIFY PASS.

## 1. Status dan aturan interpretasi

Domain B memiliki 15 identitas tabel LOCAL. B1–B13 adalah MVP Inti; B14–B15 MVP Lanjutan. Ketiga keputusan pengguna di bawah telah disetujui dan dicatat sebagai DEC-094–096. Persetujuan tersebut tidak otomatis mengesahkan seluruh detail fisik lain yang belum diputuskan.

Sumber kanonis yang harus tetap sinkron: Master Table Inventory, ERD Induk Final, Data Dictionary Final, Business Rules, Decision Register, dokumen ini, serta test strategy. Bila sumber historis bertentangan, jangan menebak: tandai OPEN dan telusuri bukti percakapan/keputusan.

Konvensi baseline: UUID v4 TEXT; tenant key `business_id`; uang INTEGER Rupiah; berat INTEGER gram; persentase INTEGER basis points; waktu UTC Unix milliseconds; boolean SQLite INTEGER 0/1. FK lintas database tidak digunakan.

## 2. Keputusan pengguna yang disetujui

| DEC | Keputusan | Status |
|---|---|---|
| DEC-094 | B1 menyimpan `normalized_name` dan `normalized_phone` sebagai kolom persist; nilainya dipelihara setiap perubahan data pelanggan yang relevan. | APPROVED-USER |
| DEC-095 | B8 memiliki `UNIQUE (business_id, service_id, variant_code)`; kode varian unik dalam satu layanan pada satu usaha. | APPROVED-USER |
| DEC-096 | B9 memisahkan nominal Rupiah `amount` dari `percentage_basis_points`. Untuk FIXED/PER_UNIT gunakan amount; untuk PERCENTAGE gunakan percentage_basis_points. Jangan mengisi keduanya untuk satu jenis perhitungan. | APPROVED-USER |

### Implikasi keputusan
- Normalisasi nama/telepon harus deterministik dan konsisten pada INSERT/UPDATE. Algoritma normalisasi (Unicode, spasi, kapitalisasi, format nomor telepon/negara) masih harus didefinisikan sebelum implementasi; jangan mengasumsikan nomor telepon selalu Indonesia.
- Kolom normalisasi bukan identitas unik. Jangan membuat UNIQUE pada nama/telepon dan jangan melakukan auto-merge pelanggan.
- Unique variant code tidak menggantikan FK tenant-aware ke layanan.
- Untuk biaya persentase, nilai basis points berada pada rentang yang sah 0–10000 hanya jika aturan bisnis menetapkan batas maksimum 100%; batas dan basis kalkulasi persentase harus dikonfirmasi sebelum DDL final. Untuk FIXED/PER_UNIT, amount harus non-negatif; aturan pembulatan tetap perlu ditetapkan/ditelusuri.

## 3. Identitas dan cakupan tabel

| ID | Tabel | Fase |
|---|---|---|
| B1 | customers | MVP Inti |
| B2 | customer_notes | MVP Inti |
| B3 | customer_preferences | MVP Inti |
| B4 | customer_follow_ups | MVP Inti |
| B5 | customer_consents | MVP Lanjutan |
| B6 | service_categories | MVP Inti |
| B7 | services | MVP Inti |
| B8 | service_variants | MVP Inti |
| B9 | service_additional_fees | MVP Inti |
| B10 | orders | MVP Inti |
| B11 | order_items | MVP Inti |
| B12 | order_adjustments | MVP Inti |
| B13 | order_revisions | MVP Inti |
| B14 | order_work_groups | MVP Lanjutan |
| B15 | order_work_group_items | MVP Lanjutan |

## 4. Kontrak relasi dan candidate keys

Semua relasi antarentitas usaha wajib tenant-aware. Parent yang direferensikan dengan composite FK harus menyediakan candidate key yang persis cocok. Jangan mengandalkan FK tunggal bila dapat mengizinkan relasi lintas business.

| Parent | Candidate key yang diperlukan | Child / relasi |
|---|---|---|
| customers | UNIQUE(business_id,id) | B2, B3, B4, B5, B10 |
| service_categories | UNIQUE(business_id,id) | B7 |
| services | UNIQUE(business_id,id) | B8, B9, B11 |
| service_variants | UNIQUE(business_id,id) | B11 |
| orders | UNIQUE(business_id,id) | B11, B12, B13, B14 |
| order_items | UNIQUE(business_id,id) dan UNIQUE(business_id,order_id,id) | B12; B15 memakai pasangan order/item sesuai relasi yang disahkan |
| order_work_groups | UNIQUE(business_id,id) | B15 |
| users (Domain A) | UNIQUE(business_id,id) | created_by/assigned/approved/recorded actor fields |

Relasi B11 ke B10 harus mengikat tenant dan order. Relasi B12 ke B11 harus membuktikan item milik order yang sama dengan composite FK (business_id, order_id, order_item_id) bila order_item_id terisi; nullable semantics dan implementasi SQLite perlu diuji. B15 wajib membuktikan work_group dan order_item berada dalam business/order yang benar; desain pasangan key dan kebutuhan kolom order_id pada B15 harus direkonsiliasi dengan ERD sebelum DDL.

Semua FK historis menggunakan ON DELETE RESTRICT kecuali ada keputusan eksplisit lain. Data pelanggan, layanan, order, item, dan histori tidak boleh terhapus cascade secara tidak sengaja.

## 5. Kontrak fisik per tabel

Definisi kolom rinci tetap mengikuti Data Dictionary Final. Berikut kontrak integritas minimum yang dapat diturunkan dari definisi/keputusan yang ada.

### B1 customers
- PK id; FK business_id → businesses.id; UNIQUE(business_id,id), UNIQUE(business_id,customer_number).
- name wajib; phone nullable; nama dan telepon bukan UNIQUE.
- normalized_name wajib dipelihara sebagai nilai normalisasi name; normalized_phone nullable dan diturunkan dari phone.
- UPDATE name/phone dan kolom normalisasi harus atomik. Cegah kondisi stale (name berubah tetapi normalized_name tidak berubah) melalui satu jalur mutasi teruji atau enforcement DB yang layak.
- status ACTIVE/ARCHIVED; credit_limit_amount INTEGER nullable dengan semantik DEC-082 (0 tanpa fasilitas, positif batas, NULL tanpa batas).
- Jangan hapus customer yang memiliki transaksi; gunakan archive sesuai aturan.

### B2 customer_notes
- Composite FK (business_id,customer_id) → customers(business_id,id).
- note_type dibatasi GENERAL/SERVICE/COMPLAINT/OTHER; content wajib; status ACTIVE/ARCHIVED.
- created_by_user_id nullable tetapi bila terisi harus tenant-aware ke users.
- Catatan historis penting tidak boleh diubah tanpa jejak audit.

### B3 customer_preferences
- Composite FK ke customers dan FK tenant-aware opsional updated_by_user_id → users.
- UNIQUE(business_id,customer_id,preference_key).
- value_type dibatasi STRING/INTEGER/BOOLEAN/JSON.
- Preferensi tidak diterapkan otomatis ke order tanpa konfirmasi petugas.

### B4 customer_follow_ups
- Composite FK ke customers; assigned_user_id nullable dan tenant-aware.
- follow_up_type SERVICE/COMPLAINT/PAYMENT/OTHER; status PENDING/COMPLETED/CANCELLED.
- due_at dan completed_at nullable; aturan konsistensi status/waktu perlu ditetapkan tanpa menghalangi pembatalan yang sah.
- Notifikasi berhenti setelah selesai/dibatalkan.

### B5 customer_consents (MVP Lanjutan)
- Composite FK ke customers; actor nullable tenant-aware ke users.
- consent_type MEMBERSHIP/MARKETING; consent_status GRANTED/REVOKED; source FORM/STAFF/OTHER.
- Append-only; tidak boleh UNIQUE per customer/type karena consent dapat diberikan, dicabut, lalu diberikan kembali. Status terkini berasal dari peristiwa sah terakhir.
- Retensi dan bukti persetujuan perlu ditetapkan sebelum implementasi.

### B6 service_categories
- UNIQUE(business_id,code); UNIQUE(business_id,id); status ACTIVE/INACTIVE.
- Kategori yang sudah digunakan dinonaktifkan, bukan dihapus.
- code/name wajib; sort_order default 0.

### B7 services
- Composite FK (business_id,category_id) → service_categories(business_id,id).
- UNIQUE(business_id,service_code), UNIQUE(business_id,id).
- pricing_mode PER_WEIGHT/PER_UNIT/FIXED; base_price INTEGER non-negatif; status ACTIVE/INACTIVE.
- Layanan yang sudah dipakai tidak dihapus. Harga order lama bergantung pada snapshot B11, bukan master yang berubah.

### B8 service_variants
- Composite FK (business_id,service_id) → services(business_id,id).
- UNIQUE(business_id,service_id,variant_code) — DEC-095.
- pricing_mode FIXED_PRICE/PRICE_ADJUSTMENT. FIXED_PRICE memerlukan fixed_price dan tidak memakai adjustment_type/value; PRICE_ADJUSTMENT memerlukan adjustment_type dan adjustment_value.
- adjustment_type FIXED_AMOUNT/PERCENTAGE; persentase menggunakan basis points.
- minimum_weight_grams/minimum_fee non-negatif; bila pembulatan aktif, weight_rounding_increment_grams wajib > 0.
- status ACTIVE/INACTIVE. Detail CHECK untuk nullable pasangan field harus diuji dengan seluruh kombinasi.

### B9 service_additional_fees
- service_id nullable: NULL berarti fee tingkat usaha/umum; bila terisi, composite FK ke services.
- fee_code wajib; scope SERVICE_ITEM/ORDER; calculation_type FIXED/PER_UNIT/PERCENTAGE.
- amount INTEGER untuk FIXED/PER_UNIT; percentage_basis_points INTEGER untuk PERCENTAGE — DEC-096. CHECK memastikan pasangan field sesuai calculation_type dan tidak negatif.
- is_optional 0/1; application_mode MANUAL/AUTOMATIC; status ACTIVE/INACTIVE.
- Hindari rule engine bebas. Definisi basis persentase (subtotal item/order/komponen tertentu), urutan diskon-fee, rounding, serta apakah fee otomatis dapat bertumpuk masih OPEN sebelum DDL final.

### B10 orders
- Composite FK ke customers; created_by_user_id tenant-aware ke users.
- UNIQUE(business_id,id), UNIQUE(business_id,order_number), UNIQUE(business_id,idempotency_key).
- order_status terpisah dari payment_status; payment_status UNPAID/PARTIAL/PAID.
- subtotal, discount_total, additional_fee_total, grand_total INTEGER Rupiah non-negatif sesuai aturan transaksi.
- Idempotency key wajib dan unik per business agar retry tidak membuat order ganda.
- Order number allocation harus atomik dan tahan proses offline/concurrent write.
- Transisi order_status, cancellation, completion, handover, dan kaitannya dengan Domain C perlu diselaraskan dengan Business Rules sebelum CHECK/trigger final.

### B11 order_items
- Composite FK ke orders; service_id dan variant_id nullable/required semantics harus mengikuti kebijakan layanan historis yang belum sepenuhnya ditegaskan.
- Snapshot wajib: service_name_snapshot, service_code_snapshot, unit_code_snapshot, pricing_formula_snapshot; variant snapshot bila varian dipilih.
- quantity wajib; actual_weight_grams/billable_weight_grams nullable; unit_price/base_price_snapshot/line totals INTEGER Rupiah.
- UNIQUE(business_id,id) dan UNIQUE(business_id,order_id,id).
- Berat tidak negatif; kuantitas harus positif. Satuan KG menggunakan gram untuk berat; aturan quantity vs weight perlu dipastikan agar tidak terjadi hitung ganda.
- Snapshot mempertahankan harga/nama saat order dibuat walau master berubah.

### B12 order_adjustments
- Composite FK ke orders; order_item_id nullable dan bila terisi wajib berada dalam order yang sama (composite FK tenant/order/item).
- adjustment_type DISCOUNT/ADDITIONAL_FEE/PRICE_CORRECTION; calculation_type FIXED/PERCENTAGE.
- calculation_value INTEGER; untuk persentase basis points. calculated_amount Rupiah.
- created_by_user_id wajib; approved_by_user_id nullable, keduanya tenant-aware ke users.
- Penyesuaian manual memerlukan reason; koreksi tidak menghapus nilai sebelumnya. Batas kewenangan/approval mengikuti Business Rules.
- Relasi B9 fee template ke adjustment/snapshot perlu ditegaskan; jangan mengarang FK yang belum ada di ERD.

### B13 order_revisions
- Composite FK ke orders; UNIQUE(business_id,order_id,revision_number).
- revision_type EDIT/PRICE_CHANGE/CANCEL/OTHER; before_snapshot/after_snapshot wajib dan berversi.
- created_by_user_id wajib, approved_by_user_id nullable; tenant-aware ke users.
- reason wajib; append-only. Perubahan order dan penulisan revision harus satu transaksi.
- Tidak boleh menghapus histori pembayaran; aturan snapshot dan cakupan field revisi perlu ditetapkan.

### B14 order_work_groups (MVP Lanjutan)
- Composite FK ke orders; UNIQUE(business_id,id).
- status PENDING/PROCESSING/COMPLETED. Satu order dapat memiliki beberapa work group.
- Tidak membuat order baru; delete policy dan transisi status mengikuti lifecycle produksi.

### B15 order_work_group_items (MVP Lanjutan)
- Composite FK ke order_work_groups dan order_items dengan tenant/order consistency.
- allocated_quantity > 0; jumlah alokasi kumulatif tidak boleh melebihi kuantitas order item.
- Pemeriksaan kumulatif wajib atomik di dalam transaksi untuk mencegah dua alokasi bersamaan melampaui batas.
- Kebutuhan UNIQUE untuk pasangan work_group/order_item dan penambahan order_id sebagai pengikat composite FK masih perlu rekonsiliasi ERD.

## 6. Transaksi atomik minimum

| Use case | Operasi atomik |
|---|---|
| Create/update customer | Simpan master + normalized fields; audit untuk perubahan sensitif sesuai Business Rules |
| Create order | Validasi tenant/customer/user; idempotency; alokasi nomor; insert order/items/snapshot/adjustments; hitung total; commit bersama |
| Retry create order | Kunci idempotency yang sama mengembalikan order yang sudah ada, bukan membuat duplikat |
| Revise order | Validasi kewenangan/status; simpan before/after revision; update order/items/total; commit bersama |
| Add order adjustment | Validasi tipe/nilai/approval; insert adjustment; hitung ulang total secara konsisten |
| Assign work group | Validasi order/item; cek total alokasi; insert allocation dalam transaksi yang mencegah over-allocation |

Implementasi transaksi harus menangani rollback penuh saat salah satu insert/update gagal. Perhitungan total tidak boleh memakai floating point.

## 7. Index kandidat dan query

Index minimum yang dapat diturunkan dari unique/FK:
- Unique indexes dari customer_number, service_code, variant_code per service, order_number, idempotency_key, preference key, revision_number.
- Index FK child untuk query relasi dan penghapusan terkontrol, misalnya (business_id,customer_id), (business_id,service_id), (business_id,order_id), (business_id,order_item_id) sesuai kolom nyata.
- Index pencarian pelanggan pada (business_id,normalized_name) dan (business_id,normalized_phone) setelah query pencarian aktual dikonfirmasi.
- Index status/tanggal follow-up dan order perlu berdasarkan query layar yang disepakati; jangan menambah index spekulatif.

Nama/index final harus dicek terhadap query DAO aktual dan EXPLAIN QUERY PLAN; jangan membuat duplikasi index bila UNIQUE sudah menghasilkan index yang sama.

## 8. Migration dan urutan implementasi

- Tidak ada migration atau Room Entity/DAO yang dibuat pada dokumen ini.
- Buat migration hanya setelah crosswalk Room version/schema snapshot saat ini diperiksa.
- Implementasi Domain B dilakukan bertahap sesuai milestone; B14–B15 tidak perlu dibuat pada MVP awal bila belum masuk milestone.
- Setiap migration wajib non-destruktif, ekspor schema Room dari source yang sama, uji fresh install dan upgrade dari versi sebelumnya, serta memastikan data lama tidak hilang.
- Jangan menaikkan schema version hanya untuk menyelaraskan dokumentasi.

## 9. Residual OPEN items sebelum DDL/migration final

1. Algoritma normalisasi name/phone, termasuk Unicode, whitespace, dan format nomor internasional.
2. Nilai enum lengkap dan lifecycle status orders yang diselaraskan dengan Domain C.
3. Semantik quantity vs actual/billable weight untuk tiap unit_code.
4. Formula harga dan basis persentase biaya tambahan; urutan diskon/fee dan rounding.
5. Nullability/semantik service_id dan variant_id pada item historis.
6. Aturan transisi customer_follow_ups dan consent retention.
7. Relasi B12 adjustment ke B9 fee template/snapshot.
8. Candidate keys lengkap B15 agar tenant/order/item konsisten.
9. Index berdasarkan query DAO nyata, bukan perkiraan.
10. Audit event dan kewenangan yang diperlukan untuk perubahan harga/limit/pesanan.


## 10. Keputusan teknis hasil audit (delegasi rekomendasi pengguna)

Pengguna meminta audit diselesaikan dan mengizinkan keputusan teknis mengikuti rekomendasi arsitektur. DEC-097–106 berstatus APPROVED-USER (delegated technical recommendation). Ini mengikat spesifikasi, bukan klaim implementasi.

### DEC-097 — Normalisasi pencarian pelanggan
- normalized_name: Unicode NFKC, trim, whitespace collapse, lowercase/case-fold locale-independent. Pertahankan tanda baca dan diakritik.
- normalized_phone: digit Unicode menjadi ASCII; buang spasi, kurung, titik dan tanda hubung; pertahankan satu tanda + di awal. Jangan menebak kode negara atau mengubah 08 menjadi +62.
- phone NULL menghasilkan normalized_phone NULL; input kosong setelah normalisasi disimpan NULL setelah validasi.
- Satu domain function memelihara source dan normalized fields secara atomik. Migration/backfill menggunakan fungsi yang sama.

### DEC-098 — Enum, unit, dan semantik kuantitas
- B10 order_status: RECEIVED, IN_PROGRESS, READY_FOR_HANDOVER, PARTIALLY_HANDED_OVER, HANDED_OVER, CANCELLED. Detail tahap produksi tetap Domain C.
- payment_status: UNPAID, PARTIAL, PAID; dihitung dari kewajiban dan alokasi pembayaran sah, bukan diedit bebas.
- unit_code MVP tertutup: KG, PCS, PAIR, ITEM.
- KG disimpan dalam gram; actual_weight_grams dan billable_weight_grams tetap terpisah. PCS/PAIR/ITEM adalah hitungan unit; berat nullable kecuali pengukuran fisik diperlukan.
- service_id wajib pada order_items; variant_id nullable. FK RESTRICT; master diarsipkan/nonaktif dan snapshot menjaga histori.

### DEC-099 — Formula harga dan biaya
- B8 FIXED_AMOUNT adalah Rupiah per unit dasar; PERCENTAGE memakai basis points. Nilai adjustment non-negatif.
- B9 FIXED = nominal sekali per scope; PER_UNIT = amount × kuantitas unit dasar; PERCENTAGE = percentage_basis_points × basis eligible / 10000.
- Basis SERVICE_ITEM: line subtotal setelah varian, sebelum order-level adjustment. Basis ORDER: subtotal semua line setelah item discount, sebelum order-level discount/fee. Fee tidak menghitung fee lain.
- Pembulatan standard half-up per baris; total menjumlahkan nilai baris yang telah dibulatkan. Gunakan integer arithmetic 64-bit.
- Tidak ada cap global 10000 bps karena surcharge dapat melebihi 100%; nilai non-negatif. Discount tidak boleh membuat total negatif.
- Automatic fee hanya jika kondisi deterministik; selain itu MANUAL. Tidak ada rule engine bebas pada MVP.

### DEC-100 — Snapshot fee dan penyesuaian
- B12 mencatat setiap fee/discount/correction yang benar-benar diterapkan.
- Tambahkan nullable service_additional_fee_id dan snapshot fee_code, fee_name, calculation_type, calculation_value, calculation_base_amount. Perubahan master tidak mengubah transaksi lama.
- order_item_id NULL berarti adjustment tingkat order; bila terisi wajib composite FK (business_id,order_id,order_item_id) ke B11.
- calculation_value adalah Rupiah untuk FIXED dan basis points untuk PERCENTAGE. PRICE_CORRECTION wajib adjustment_direction ADD/DEDUCT; DISCOUNT selalu DEDUCT dan ADDITIONAL_FEE selalu ADD.

### DEC-101 — Idempotency dan transaksi order
- B10 wajib payload_hash SHA-256 dari canonical payload selain idempotency_key.
- Key sama + hash sama mengembalikan order yang telah dibuat; key sama + hash berbeda menghasilkan konflik.
- Nomor G3, header, minimal satu item, snapshots, adjustments dan total dibuat atomik; kegagalan satu bagian me-rollback semuanya.
- UNIQUE (business_id,idempotency_key) dan UNIQUE (business_id,order_number); nomor order tidak dipakai ulang.
- Kredit pusat tidak dianggap terpotong ketika offline; gunakan antrean sinkronisasi/approval.

### DEC-102 — Lifecycle CRM dan consent
- B4: PENDING → COMPLETED atau CANCELLED; status terminal tidak kembali ke PENDING. completed_at hanya untuk COMPLETED; cancelled_at untuk CANCELLED. due_at NULL berarti tidak dijadwalkan.
- B5 consent append-only. Status terkini ditentukan event sah terakhir menurut (created_at,id). MARKETING consent eksplisit dan terpisah dari MEMBERSHIP.
- Retensi mengikuti kebijakan retensi global; jangan hard-delete event selama masa retensi atau bukti terkait masih diperlukan.

### DEC-103 — Relasi B15 work-group allocation
- B15 menambah order_id. B14 menyediakan UNIQUE (business_id,order_id,id); B15 memakai composite FK (business_id,order_id,work_group_id) dan (business_id,order_id,order_item_id).
- B15 UNIQUE (business_id,work_group_id,order_item_id).
- allocated_quantity adalah INTEGER dalam unit dasar: gram untuk KG, hitungan untuk PCS/PAIR/ITEM. Tambahkan allocation_unit_code_snapshot.
- Untuk KG, alokasi hanya setelah actual_weight_grams tersedia; jangan memakai billable_weight_grams sebagai berat fisik.
- Total alokasi aktif per item tidak boleh melebihi kuantitas operasional item. Validasi dan mutasi atomik. B14/B15 tetap MVP Lanjutan.

### DEC-104 — Referential integrity dan penghapusan
- Semua FK operasional tenant-aware menyertakan business_id dan parent candidate key yang sesuai.
- RESTRICT untuk order, customer, service, variant, fee/revision snapshot, consent dan histori ekonomi. Master dinonaktifkan/diarsipkan.
- Akun staf dinonaktifkan, bukan dihapus; SET NULL hanya untuk referensi actor opsional bila penghapusan memang diizinkan.
- PRAGMA foreign_keys=ON wajib pada setiap koneksi SQLite dan dibuktikan instrumentation test.

### DEC-105 — Index dan konsistensi perhitungan
- Index awal: customers (business_id,normalized_name), customers (business_id,normalized_phone), orders (business_id,order_status,created_at), orders (business_id,customer_id,created_at), serta FK child yang digunakan DAO.
- Query prefix untuk MVP. Jangan mengandalkan LIKE '%term%' memakai B-tree; jangan menambah FTS5 sebelum terbukti perlu.
- Hindari index duplikat yang sudah tercakup UNIQUE; finalisasi melalui DAO dan EXPLAIN QUERY PLAN.
- Satu domain calculator menghitung ulang total dari snapshot dan adjustments; nilai header adalah cache terverifikasi, bukan sumber tunggal.

### DEC-106 — Revision, audit, dan paid-order change
- Setiap perubahan setelah order tersimpan membuat B13 revision append-only dengan revision_number atomik, reason, actor, before/after snapshot berversi.
- Perubahan order/items/totals dan revision satu transaksi. Pembayaran/ledger yang sudah terjadi tidak diedit atau dihapus; selisih kewajiban ditangani Domain D.
- Cancellation tidak menghapus order/item/revision; refund/credit/poin melalui transaksi koreksi domain terkait.
- Perubahan harga/diskon mengikuti permission, limit, owner approval dan audit yang telah ditetapkan.

## 11. Acceptance teknis

Domain B baru dapat diberi TECH-VERIFY PASS setelah:
- DDL SQLite seluruh tabel yang masuk slice diuji pada SQLite/Room.
- Semua FK aktif dan tenant-negative test membuktikan tidak ada cross-business reference.
- Seluruh UNIQUE/CHECK, nullable combinations, enum, dan nilai uang/berat diuji.
- Normalized fields selalu konsisten dengan source name/phone pada insert, update, migration, dan restore.
- Idempotency mencegah order ganda pada retry.
- Snapshot harga/master tidak berubah ketika master diedit.
- Create/revise/adjust order rollback atomik pada kegagalan.
- Work-group allocation concurrency/over-allocation diuji bila B14–B15 diimplementasikan.
- Fresh install, upgrade migration, schema export, unit/integration tests, serta uji fisik Android lulus.

**Putusan:** DEC-094–106 telah dicatat sebagai keputusan yang disetujui pengguna atau rekomendasi teknis yang didelegasikan. Spesifikasi Domain B berstatus SPECIFICATION-RESOLVED FOR REVIEW. Residual OPEN items pada Bagian 9 adalah pekerjaan verifikasi lintas-domain/implementasi, bukan alasan untuk menunda spesifikasi. Status implementasi tetap NOT TECH-VERIFIED; tidak ada DDL, migration, source code, build, atau test yang dibuat/dijalankan.

## Addendum finalisasi teknis — DOC-036 (11 Desember 2026)

DOC-036 `docs/TECHNICAL_FINALIZATION_DECISIONS_A-H.md` dan DEC-107–115 pada Decision Register adalah keputusan teknis terbaru dan mengesampingkan status residual yang lebih lama pada dokumen ini bila berbeda.

**Status:** Kontrak fisik RESOLVED oleh DEC-094–106; B14/B15 tetap MVP Lanjutan; TECH-VERIFY OPEN. Spesifikasi keputusan tidak sama dengan DDL/migration/runtime TECH-VERIFY. Tidak ada implementasi atau pengujian yang diklaim dari addendum dokumentasi ini.

## Addendum implementasi SQLite — DOC-037

- B1 normalized_name memakai NFKC, trim, collapse whitespace, locale-independent lowercase/case-fold; punctuation dan diacritic dipertahankan.
- B1 normalized_phone hanya mengubah digit Unicode ke ASCII dan menghapus separator; satu leading + dipertahankan. Tidak ada inferensi kode negara atau auto-convert 08 ke +62.
- Normalization wajib dilakukan satu domain function pada create/update/import/migration/restore, bukan SQLite CHECK.
- B8 menambah candidate key UNIQUE(business_id,service_id,id) untuk composite FK order item → service variant.
- B10 key idempotency sama + payload hash sama adalah dedupe; hash berbeda adalah conflict.
- B10 + minimal satu B11 + B12 + G3 number allocation harus atomik.
- B14/B15 alokasi KG menggunakan actual_weight_grams; alokasi kumulatif tidak boleh overshoot.

## Addendum DEC-139 — B1 customer_number target delta (12 Desember 2026)

The B1 target changes `customer_number` from NOT NULL to nullable. NULL represents an unnumbered customer; blank strings remain invalid. The existing tenant-scoped UNIQUE(business_id, customer_number) remains and allows multiple NULL values in SQLite. Only an active Owner may assign/change the value; the application layer must enforce Owner + tenant authorization, uniqueness, atomic write and audit metadata. Staff-created customers may remain unnumbered. This target delta does not rewrite the already released Room v7 schema or its DDL/history. It requires a separately planned Room migration after a repository-wide impact review; it is explicitly excluded from G3 v7→v8. No Room version is allocated by this addendum.
