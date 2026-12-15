# DOC-035 — Audit Konsistensi Fisik Lintas-Domain A–H

**Tanggal:** 10 Desember 2026  
**Status:** REVIEW-RESOLVED WITH OPEN DECISIONS / TECH-VERIFY OPEN.  
**Ruang lingkup:** konsistensi kontrak fisik DOC-027 sampai DOC-034 terhadap Decision Register, ERD, Data Dictionary, Business Rules, dan Master Table Inventory. Tidak ada DDL atau implementasi yang dibuat.

## 1. Putusan ringkas

| Relasi domain | Putusan | Bukti/ketentuan |
|---|---|---|
| A ↔ B/C/D/E/F/G/H | CONSISTENT WITH DEPENDENCIES | business_id tenant root; users sebagai actor; audit/security; G3 sequence; H central_business_id bukan FK lokal |
| B ↔ C | CONSISTENT — transaction boundary required | B10 order/B11 item; C3 workflow snapshot per item; C11/C12 handover mengubah B10 status atomik |
| B ↔ D | CONSISTENT — ledger-derived status | D4 allocations ke B10; B10 payment_status derived dari pembayaran/allocation sah; D12 refund tidak menghapus order/payment |
| B ↔ E | CONSISTENT — loyalty source boundary | E6/E7 poin pelanggan dan E16/E17 poin mitra hanya setelah full handover; partner credit E13/E14 digunakan saat order berhasil disimpan |
| C ↔ D | CONSISTENT — no direct ledger mutation | C incident/rework tidak membuat refund/payment; kompensasi melalui D12/D7/D8 |
| C ↔ E | CONSISTENT — full handover trigger | partial handover tidak menghasilkan poin; full handover memicu satu grant idempotent |
| D ↔ F | CONSISTENT WITH DOUBLE-POSTING RISK | D20 supplier_payments menghasilkan cash outflow; F11 hanya alokasi purchase; F23 hanya link D10 expense |
| B/C/D/E/F ↔ G | CONSISTENT — snapshot/sequence/attachment | G3 nomor atomik; G6 receipt snapshot; G14 file metadata; G13→E26 satu arah |
| E ↔ H | CONSISTENT — authority/cache split | E12/E20 local cache; E27/E28 server authoritative; tidak ada FK lintas DB |
| G ↔ H | CONSISTENT WITH RESTORE GAP | G21–G23 harus mengelola H-L04 outbox/H-L05 cursor/H-L06 conflict/H-L08 ACK saat restore |
| H local ↔ H server | CONSISTENT BOUNDARY; SERVER CONTRACT DEFERRED | stable ID/API/signature; no cross-DB FK; backend/API/auth belum dibekukan |

## 2. Kontrak transaksi lintas-domain

### 2.1 Create order (B → C → E/H)
- B10+B11 dan alokasi nomor G3 dibuat atomik; idempotency B10 key+payload_hash mencegah retry menghasilkan order ganda.
- Setelah B order/item terbentuk, C3 workflow-stage snapshot dibuat untuk setiap order item sesuai workflow version yang berlaku.
- Jika order memakai partner credit, E14 USE + E15 allocations harus atomik dengan save order; kredit tidak boleh terpakai bila order rollback.
- H-L04 outbox hanya ditambahkan dalam transaksi yang sama bila operasi tersebut memang harus disinkronkan; local order tetap dapat disimpan offline sesuai offline-first.

### 2.2 Production/QC/rework (C → B/D/E)
- C3 stage state dan C4 event append-only satu transaksi.
- QC fail (C7/C8) dan rework C15 tetap pada order/item asli; tidak membuat order/kredit/poin baru.
- Incident C13/C14 tidak otomatis mengubah D ledger. Refund/kompensasi memakai D12/D7/D8.
- Rework tidak boleh menggandakan partner credit consumption atau loyalty earning.

### 2.3 Handover (C → B → E)
- C11/C12 mengikat business/order/item; total kumulatif handover aktif tidak boleh melebihi kuantitas B11.
- DEC-093: partial handover default OFF; jika OFF, penyerahan harus mencakup seluruh sisa kuantitas. Jika ON, item/quantity allocation eksplisit.
- Insert C11/C12, update B10 order_status, hitung aggregate dan audit harus satu transaksi.
- B10 PARTIALLY_HANDED_OVER hanya boleh digunakan ketika partial handover aktif.
- E6/E7 dan E16/E17 hanya grant setelah seluruh item terpenuhi; grant unique/idempotency per order. Partial tidak earn.

### 2.4 Payment/settlement/refund (B/C/D/G)
- D3A settlement mengelompokkan pembayaran; D3 payments hanya uang nyata diterima; D4/D5/D6 adalah alokasi tujuan, bukan cash receipts.
- B10 payment_status derived dari valid allocation dan obligation; tidak boleh diedit manual.
- D7 tepat satu dari enam source FK aktif; supplier_payment_id reserved NULL sampai F6/D20. D8 account posting sesuai source. Alokasi D4/D5/D6 tidak membuat D7 baru.
- C payment override hanya mengikuti authorization policy; override tidak mengubah ledger atau payment_status.
- Refund C incident → D12; hanya refund PAID membuat D7/D8 OUT.
- G3 sequence allocation untuk payment/refund/receipt harus atomik dengan dokumen sumber.

### 2.5 Supplier/stock/maintenance (D ↔ F ↔ G)
- D20 supplier_payments adalah sumber uang keluar dan satu D7/D8 posting.
- F11 inventory_purchase_payments mengalokasikan D20 payment ke F7 purchases; tidak boleh menghasilkan posting uang kedua.
- F10 accepted receipt item menghasilkan F3 IN; F7 purchase tidak otomatis menambah stok.
- F23 maintenance cost yang merujuk D10 expenses tidak mem-post ulang pengeluaran.
- G14/G18/G19 mengelola metadata attachment untuk aset/perawatan; file binary tidak disimpan sebagai BLOB.

### 2.6 Promotion/communication (B/E/G)
- Promosi E23/E24 dan E26 mematuhi B5 marketing consent.
- G13 promotion_communication_id satu-satunya FK ke E26 sesuai DEC-089; tidak ada FK balik E26→G13.
- OPENED/WhatsApp intent bukan CONFIRMED_SENT; komunikasi hanya dihitung terkirim setelah konfirmasi manual.

### 2.7 Backup/restore/sync (G ↔ H)
- G21/G22 backup harus mencakup DB, attachment, manifest, dan state sync/outbox yang diperlukan.
- G23 restore tidak boleh mengaktifkan ulang H-L04 operations yang sudah diproses server, menghilangkan pending ACK, atau memundurkan H-L05 cursor tanpa reconciliation.
- H-L04 outbox and domain mutation local atomic; H33 server idempotency; H-L05 cursor moves only after page commit.
- Restore policy masih OPEN; jangan menganggap snapshot backup otomatis aman untuk replay.

## 3. Temuan lintas-domain yang harus diperbaiki/ditutup

| ID | Temuan | Dampak | Status |
|---|---|---|---|
| X-01 | Domain C candidate keys C3/C7/C11 dan source exclusivity C15 | FK komposit dan source exclusivity telah ditetapkan DEC-107; runtime/Room TECH-VERIFY tetap terbuka | SPECIFICATION-RESOLVED |
| X-02 | D Data Dictionary pembuka menyebut 24 tabel; inventory aktif menunjukkan 26 | jumlah domain salah | DOCUMENT CORRECTION REQUIRED |
| X-03 | D16/D19 source-combination untuk TOP_UP/PAYMENT/REFUND/REVERSAL/ADJUSTMENT/TRANSFER | DEC-108 dan DDL reconstruction telah memetakan source shape; parser, FK, reversal, pair atomicity, dan runtime tests belum diverifikasi | SPECIFICATION-RESOLVED — TECH-VERIFY OPEN |
| X-04 | D20 vs F11 dan F23 vs D10 berisiko double-post jika ownership/transaction boundary kabur | saldo kas dan biaya ganda | REQUIREMENT |
| X-05 | F Data Dictionary bagian prioritas lama menyebut F1–F5 MVP Inti, sedangkan inventory audit menyatakan F1–F23 MVP Lanjutan | roadmap/scope mismatch | DOCUMENT CONFLICT |
| X-06 | G3 no-reuse, gap, atomic allocation, period_key, dan rendering | DEC-111/122/128/135/136 menyelesaikan kontrak; perubahan allowlist DEC-157 pada installer v13→v14 masih perlu runtime/migration verification | SPECIFICATION-RESOLVED — TECH-VERIFY OPEN |
| X-07 | G6 source whitelist OTHER | DEC-157/158 membatasi MVP ke ORDER_RECEIPT→B10 dan PAYMENT_RECEIPT→D3 CONFIRMED; OTHER ditolak | SPECIFICATION-RESOLVED — TECH-VERIFY OPEN |
| X-08 | G14 storage_path app-private vs SAF | DEC-111/112 menetapkan normalized relative app-private path; SAF import disalin ke app-private storage | SPECIFICATION-RESOLVED — filesystem TECH-VERIFY OPEN |
| X-09 | G backup/restore policy encryption, key recovery, retention masih DEC-OPEN-08/09 | data loss/security/restore replay | OPEN |
| X-10 | H34 server announcement version/signature fields belum cukup untuk H-L07 versioned cache | local cache cannot verify version contract fully | OPEN |
| X-11 | H35 target_reference_id polymorphic tidak mempunyai FK target | target may point to wrong entity | OPEN |
| X-12 | H36 user_reference_id nullable membuat UNIQUE biasa tidak cukup pada beberapa engine | duplicate business-level ACK possible | OPEN |
| X-13 | H server engine/API/auth/signature/offline grace belum diputuskan | tidak dapat membuat DDL server final | DEFERRED/OPEN |
| X-14 | DEC-OPEN-04/05 costing/unit conversion inventory masih OPEN | F valuation/conversion cannot be finalized | OPEN |

## 4. Decision boundary

- DOC-029 sampai DOC-034 adalah spesifikasi fisik kandidat untuk review, bukan keputusan bisnis baru.
- Rekomendasi candidate key Domain C dan source-combination Domain D belum dianggap disetujui pengguna.
- DEC-OPEN-04/05/08/09, DEC-058, full API/auth/signature deployment H tetap OPEN/DEFERRED. H2 order-entitlement slice is resolved for M3 by DEC-132 (not a full Domain H release). Persyaratan skema H34/H35/H36 telah direkonsiliasi oleh DEC-114; DDL server tetap deferred dan H22 invoice item snapshot/quantity/tax/discount masih OPEN.
- Jangan membuat DDL final, Room Entity/DAO, migration, atau global schema freeze sebelum item yang mempengaruhi physical contract ditutup.
- Jangan menaikkan TECH-VERIFY hanya karena dokumen lengkap.

## 5. Gate berikutnya

1. Koreksi konsistensi Data Dictionary dan Master Table Inventory.
2. Tutup rekomendasi candidate key Domain C dan source-combination ledger D melalui Decision Register.
3. Putuskan hanya keputusan yang wajib untuk DDL target; pertahankan backend H dan fitur lanjutan yang memang deferred.
4. Susun DDL SQLite/Room per slice LOCAL dan schema server terpisah setelah backend dipilih.
5. Uji FK/unique/check/index, migration, atomicity, idempotency, concurrency, backup/restore, dan physical Android.
6. Global schema freeze hanya setelah seluruh domain memiliki bukti teknis, bukan sekadar specification-resolved.

**Putusan:** audit lintas-domain A–H menemukan tidak ada alasan untuk menggabungkan database lokal dan server atau mengubah ownership yang telah disahkan. Beberapa detail FK/transaction dan open decisions masih harus ditutup sebelum DDL final. Tidak ada DDL, migration, code, build, atau tests yang dibuat/dijalankan.


### Addendum 10 Desember 2026 — tambahan gap teknis

- **X-15 (D allocation):** batas alokasi payment harus dihitung gabungan D4 + D5 + D6 terhadap D3.net_received_amount, bukan tiga batas terpisah. Pemeriksaan lintas tabel harus atomik.
- **X-16 (D posting cardinality):** unique source D7 dan unique D8 per account mencegah duplikasi, tetapi belum membuktikan setiap source yang POSTED mempunyai tepat satu posting (atau tepat dua untuk D21). Wajib integration test/trigger invariant.
- **X-17 (D23/D8A):** D23→D8A linkage ada, tetapi D8A CASH_VARIANCE harus terbukti berasal dari satu cash_count nonzero yang approved; relasi balik/trigger perlu dipastikan.
- **X-18 (F stocktake):** F12/F13 belum memiliki snapshot_at atau movement sequence watermark yang eksplisit. Tanpa cutoff stabil, delta selama stocktake berlangsung berpotensi salah.
- **X-19 (F batch allocation):** F17 perlu UNIQUE(business_id,inventory_movement_id,stock_batch_id) untuk mencegah pasangan movement/batch ganda.

## 5. Hasil finalisasi keputusan teknis — DOC-036 (11 Desember 2026)

DOC-036 `TECHNICAL_FINALIZATION_DECISIONS_A-H.md` dan DEC-107–115 pada Decision Register menutup rekomendasi teknis yang sebelumnya belum disahkan:
- C: candidate keys komposit C3/C7/C11 dan source exclusivity C15.
- D: source mapping D16/D19 dan pasangan transfer OUT/IN.
- E: redemption debit hanya saat FULFILLED; earning hanya setelah full handover.
- F: movement sequence per item dan snapshot watermark F13; costing/conversion tetap deferred.
- G: sequence no-reuse untuk dokumen committed, whitelist source G6, app-private file storage G14.
- H: kontrak LOCAL outbox/cursor/conflict/announcement ACK; kebutuhan H34/H35/H36 ditetapkan engine-independent.

### Status residual setelah keputusan

| Area | Status |
|---|---|
| C-FK-01/02/03/04 | RESOLVED BY DEC-107; TECH-VERIFY OPEN |
| D-SOURCE-01 | RESOLVED BY DEC-108; posting/reversal tests OPEN |
| E-REDEMPTION-01 | RESOLVED BY DEC-109; poin rate/formula remains OPEN |
| F-STOCKTAKE-06 | RESOLVED BY DEC-110; costing/unit conversion OPEN |
| G-SEQ-01 / G-DOC-02 / G-FILE-04 | RESOLVED BY DEC-111/112 |
| H34/H35/H36 schema gaps | REQUIREMENTS RESOLVED BY DEC-114; server DDL blocked by backend/API/auth choice |
| Backup/retention | DEC-OPEN-08/09 remain OPEN |
| Server architecture | DEC-058/OPEN-06/07 remain DEFERRED |

**Putusan:** cross-domain design decision closure selesai untuk kontrak yang dapat diputuskan sekarang. Ini bukan DDL/runtime verification. Global schema freeze tetap BLOCKED sampai implementasi dan TECH-VERIFY per slice memiliki bukti.

Catatan residual H SERVER: DOC-036 menutup kebutuhan H34/H35/H36, tetapi H22 invoice item snapshot/quantity/tax/discount masih OPEN. Karena DEC-058/OPEN-06/07 juga deferred, H7–H36 belum siap menjadi DDL server final.

## Addendum implementasi lokal A/B/C/D/G — DOC-037

- D20 supplier_payments tidak dapat dibuat tanpa parent F6 suppliers; D7 supplier source branch tetap disabled sampai FK ditambahkan.
- G18/G19 memerlukan F19/F22.
- G13 promotion_communication_id tetap NULL sampai E26.
- Tidak ada placeholder parent dan tidak ada FK lokal ke tabel SERVER.
- D21 idempotency_key dan G22 attachment_id adalah tambahan fisik untuk membuktikan idempotency transfer dan kelengkapan backup FULL.
- Rencana migration lokal Room kini v5–v11; schema export v5 tetap menjadi baseline historis otoritatif dan migration aktual harus diverifikasi berurutan.


## Addendum audit lintas-domain M5 — 15 Desember 2026 (DEC-157–159)

| Relasi | Kontrak final |
|---|---|
| A ↔ D | Actor payment/approval tenant-aware ke A2; A6 mencatat request, approval, reversal dan adjustment secara atomik |
| B ↔ D | D4 mengikat payment ke B10 order; B10.payment_status hanya dihitung dari D4 CONFIRMED dan D12 PAID sesuai DEC-149; D4 PENDING cross-customer tidak masuk net paid |
| D ↔ G | D3A/D3 nomor SETTLEMENT, D3 nomor PAYMENT; G6 nomor RECEIPT. G6 PAYMENT_RECEIPT source D3 harus CONFIRMED |
| G ↔ D | G6 payment_id composite FK ke D3; G14 parent FK untuk file_attachment_id dibuat sebelum G6 |
| G3 ↔ D | Allowlist tambahan DEC-157 diperlukan untuk settlement/refund/receivable/transfer/adjustment/owner funding/cash count/supplier payment; invariant DEC-137 lainnya tidak berubah |

**Status:** spesifikasi relasi D/B/A/G specification-resolved melalui DEC-149/157/158/159. DDL, migration, trigger, atomicity, tenant-negative, concurrency, dan physical acceptance tetap TECH-VERIFY OPEN.


### Addendum finalisasi DEC-160–162

D4 allocation state dan reservation rules mengikuti DEC-160; D7 supplier_payment_id deferred FK mengikuti DEC-161; seed akun/metode/template minimum mengikuti DEC-162. D17 transfer_number memakai G3 DEPOSIT_TRANSFER. Cross-audit menemukan kolom dan UNIQUE key tersebut belum tercermin pada DDL rekonstruksi D, meskipun sudah ada di addendum keputusan. DDL, spesifikasi Domain D, Data Dictionary, validator, dan test matrix dikoreksi agar selaras. Parser/runtime validator belum dijalankan; implementasi trigger, FK, migration, concurrency, dan uji fisik tetap TECH-VERIFY OPEN.

### Temuan baru X-20 — D17 deposit transfer numbering

`customer_deposit_transfers` wajib memiliki `transfer_number TEXT NOT NULL` dan `UNIQUE(business_id, transfer_number)` serta menggunakan G3 `DEPOSIT_TRANSFER`. DDL rekonstruksi D sebelumnya tidak memuat kolom/key tersebut, sehingga tidak dapat memenuhi DEC-162 dan alur nomor transfer atomik. Koreksi artefak telah dilakukan pada DDL, Domain D Physical Specification, Data Dictionary, validator, dan test matrix. Batas penting: DDL hanya menegakkan NOT NULL + UNIQUE transfer_number; ia belum membuktikan nomor berasal dari counter G3. G3 increment + D17 header insert harus dijalankan melalui satu repository/DAO transaction dan diuji dengan commit, rollback, serta idempotent replay. Status: **SCHEMA SOURCE CORRECTED — G3/D17 APP TRANSACTION NOT VERIFIED — VALIDATOR NOT RUN — ROOM/MIGRATION TECH-VERIFY OPEN**.

### Temuan baru X-21 — G1/G2 current-history atomicity

DDL G1/G2 memiliki `trg_g1_current_matches_latest_version` pada UPDATE G1 dan G2 append-only/version-sequence guards. Namun INSERT G2 tanpa UPDATE G1 masih dapat meninggalkan latest history berbeda dari current setting; trigger yang ada tidak menutup jalur tersebut. Kontrak dokumen mewajibkan perubahan G1 + insert G2 satu transaksi, sehingga repository/DAO harus menjadi satu-satunya write path dan integration test harus membuktikan rollback serta current/history parity. Status: **APPLICATION TRANSACTION REQUIRED — DB-LEVEL PAIRING GUARD NOT PROVEN — TECH-VERIFY OPEN**.

### Status update X-20/X-21 setelah validator run #62 — 15 Desember 2026

**X-20:** DDL dan focused behavioral tests D17 lulus pada desktop SQLite. Sisa yang belum diuji adalah integrasi allocator G3 `DEPOSIT_TRANSFER` + insert header D17 dalam satu transaksi Room/DAO (commit, rollback, idempotent replay). Status: **DDL + focused SQLite tests PASS; application transaction NOT VERIFIED**.

**X-21:** tetap OPEN. Belum ada implementasi G1/G2 Room v11→v13; integrasi DAO harus membuktikan G1 + G2 + A6 atomik, rollback, dan parity current/history. Status: **APPLICATION TRANSACTION NOT IMPLEMENTED / NOT VERIFIED**.

Run #62 (`49538255630`) pada commit `3f44263890ca0d46cd8526e9e20257dd77f6856d` menjalankan desktop SQLite validator A/B/C/D/G dan lulus. Ini mengubah status bukti source DDL dan focused D17 constraints dari belum diuji menjadi PASS; tidak mengubah status integrasi aplikasi, Room migration, Android runtime, atau perangkat fisik.
