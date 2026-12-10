# DOC-028 — Spesifikasi Fisik Database Domain B

**Tanggal:** 10 Desember 2026  
**Status:** SPECIFICATION IN PROGRESS / USER DECISIONS RECORDED.  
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

## 9. Open items sebelum DDL dinyatakan final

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

## 10. Acceptance teknis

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

**Putusan:** Tiga keputusan pengguna DEC-094–096 telah disetujui. Dokumen ini mengonsolidasikan kontrak fisik kandidat dan menandai gap yang belum diputuskan. Domain B tetap PARTIAL / NOT TECH-VERIFIED; tidak ada DDL, migration, source code, build, atau test yang dibuat/dijalankan.
