# DOC-030 — Spesifikasi Fisik Database Domain D

**Tanggal:** 10 Desember 2026  
**Status:** SPECIFICATION-RESOLVED FOR REVIEW berdasarkan DEC-068–084; TECH-VERIFY OPEN.  
**Cakupan:** 26 identitas fisik LOCAL (D1–D23 ditambah D3A, D8A, D19A). Bukan DDL final, migration, atau bukti runtime.

## 1. Prinsip yang mengikat

- Uang INTEGER Rupiah; tidak memakai FLOAT/REAL (DEC-053).
- Ledger adalah source of truth; saldo cache harus dapat direkonstruksi (DEC-055).
- Penerimaan pembayaran, alokasi, deposit, customer credit, piutang, refund, pengeluaran, transfer rekening, koreksi akun, dan transaksi pemilik adalah kejadian berbeda.
- Satu kejadian uang tidak boleh membuat posting kas ganda. Alokasi bukan cash posting.
- Mutasi keuangan wajib tenant-scoped, atomik, idempotent, dapat diaudit; koreksi melalui reversal, bukan delete.
- D4/D5/D6 adalah tiga tabel alokasi berbeda (DEC-OPEN-12).
- D20 supplier_payments hanya Domain D; F11 inventory_purchase_payments tetap Domain F (DEC-OPEN-14).
- D7 final shape memiliki tujuh kolom source (DEC-081/084), tetapi pada v11→v12 hanya enam source aktif. supplier_payment_id reserved nullable dan wajib NULL sampai F6/D20; D23 cash_counts bukan sumber transaksi finansial.
- PETTY_CASH adalah account_type valid; cash count tidak membuat posting langsung (DEC-083).
- D22 owner funding membedakan ekuitas dan kewajiban, bukan pendapatan/biaya (DEC-084).

## 2. Inventaris dan klasifikasi

| ID | Tabel | DB | Klasifikasi |
|---|---|---|---|
| D1 | financial_accounts | LOCAL | MVP Inti |
| D2 | payment_methods | LOCAL | MVP Inti |
| D3A | payment_settlements | LOCAL | MVP Inti |
| D3 | payments | LOCAL | MVP Inti |
| D4 | payment_order_allocations | LOCAL | MVP Inti |
| D5 | payment_deposit_allocations | LOCAL | MVP Inti |
| D6 | payment_credit_allocations | LOCAL | MVP Inti |
| D7 | financial_transactions | LOCAL | MVP Inti |
| D8 | account_transactions | LOCAL | MVP Inti |
| D8A | account_adjustments | LOCAL | MVP Inti |
| D9 | expense_categories | LOCAL | MVP Inti |
| D10 | expenses | LOCAL | MVP Inti |
| D11 | expense_payment_allocations | LOCAL | MVP Inti |
| D12 | refunds | LOCAL | MVP Inti |
| D13 | receivables | LOCAL | MVP Inti |
| D14 | receivable_write_offs | LOCAL | MVP Inti |
| D15 | customer_deposits | LOCAL | MVP Inti |
| D16 | customer_deposit_transactions | LOCAL | MVP Inti |
| D17 | customer_deposit_transfers | LOCAL | MVP Inti |
| D18 | customer_credits | LOCAL | MVP Inti |
| D19 | customer_credit_transactions | LOCAL | MVP Inti |
| D19A | customer_credit_transfers | LOCAL | MVP Inti |
| D20 | supplier_payments | LOCAL | MVP Lanjutan |
| D21 | account_transfers | LOCAL | MVP Inti |
| D22 | owner_funding_transactions | LOCAL | MVP Inti |
| D23 | cash_counts | LOCAL | MVP Inti |

**Koreksi:** pembuka Data Dictionary menyebut 24 tabel, sedangkan inventory aktif dan daftar ID menunjukkan 26 identitas fisik (25 MVP Inti + D20 MVP Lanjutan). Angka 24 adalah stale count dan harus diperbaiki.

## 3. Konvensi fisik umum

- Semua tabel memiliki PK id TEXT UUID dan business_id TEXT NOT NULL; candidate key minimum UNIQUE(business_id,id).
- Semua FK lintas tabel tenant-aware memakai business_id. FK transaksi/histori ON DELETE RESTRICT; master dinonaktifkan, bukan dihapus.
- CHECK untuk enum, flag 0/1, nominal positif, fee nonnegatif, serta kombinasi nullable yang sah.
- Batas agregat (over-allocation, over-refund, saldo negatif, transfer berpasangan) harus divalidasi atomik; CHECK satu baris tidak cukup.
- Actor references tenant-aware ke A2 users; akun pegawai dinonaktifkan, bukan dihapus.
- G3 document_number_sequences pemilik alokasi nomor dokumen; nomor unik dan tidak digunakan ulang.

## 4. Kontrak fisik per tabel

### D1 financial_accounts
Kolom: id, business_id, account_code, account_name, account_type, provider_name?, account_number_masked?, opening_balance, is_default, status, created_at, updated_at. PK id; UNIQUE(business_id,id), UNIQUE(business_id,account_code). CHECK account_type CASH/BANK/EWALLET/PETTY_CASH/OTHER; opening_balance>=0; is_default 0/1; status ACTIVE/INACTIVE. Partial UNIQUE(business_id) untuk satu default ACTIVE. Saldo berjalan dari opening balance dan D8 ledger; akun yang direferensikan tidak dihapus.

### D2 payment_methods
Kolom: id, business_id, method_code, method_name, method_type, requires_manual_confirmation, default_account_id?, status, created_at, updated_at. UNIQUE(business_id,id), UNIQUE(business_id,method_code). FK nullable (business_id,default_account_id)→D1. CHECK method_type CASH/TRANSFER/QRIS/EWALLET/CARD/OTHER; requires_manual_confirmation 0/1; status ACTIVE/INACTIVE. Metode berbeda dari rekening.

### D3A payment_settlements
Kolom: id, business_id, settlement_number, idempotency_key, settlement_status, created_by_user_id, completed_by_user_id?, completed_at?, notes?, created_at. UNIQUE business/id, business/settlement_number, business/idempotency_key. Actor FK ke A2. CHECK status OPEN/COMPLETED/CANCELLED; COMPLETED mewajibkan completed_by dan completed_at. Settlement selesai immutable; komponen dan alokasi harus konsisten sebelum complete.

### D3 payments
Kolom sesuai DD: id, business_id, payment_number, idempotency_key, settlement_id, payer_customer_id?, payment_method_id, financial_account_id, payer_name?, payer_type, received_amount, change_amount, net_received_amount, payment_status, reference_number?, confirmed_by_user_id?, confirmed_at?, received_by_user_id, received_at, notes?. UNIQUE business/id, business/payment_number, business/idempotency_key. FK tenant-aware ke D3A, B1 customer nullable, D2, D1, A2 receiver/confirming actor. CHECK payer_type CUSTOMER/THIRD_PARTY/OTHER; status PENDING/CONFIRMED/REJECTED/REVERSED; received_amount>0; 0<=change_amount<=received_amount; net_received_amount=received_amount-change_amount>0. Non-cash tidak boleh memiliki change. PENDING/REJECTED tidak posting; CONFIRMED tepat satu D7 PAYMENT dan satu D8 IN. Payer dapat berbeda dari pemilik order; cross-customer allocation perlu approval.

### D4 payment_order_allocations
Kolom: id, business_id, payment_id, order_id, allocated_amount, created_at. UNIQUE business/id; FK tenant-aware ke D3 dan B10. CHECK allocated_amount>0. Total alokasi aktif tidak melebihi net payment dan outstanding order; surplus harus dialihkan secara eksplisit melalui D5/D6. Tidak membuat D7/D8.

### D5 payment_deposit_allocations
Kolom: id, business_id, payment_id, deposit_transaction_id, allocated_amount, created_at. FK tenant-aware ke D3 dan D16; UNIQUE business/id; CHECK amount>0. Target D16 harus transaksi TOP_UP yang sah. Total gabungan D4+D5+D6 untuk payment yang sama tidak melebihi net_received_amount; validasi lintas tabel atomik.

### D6 payment_credit_allocations
Kolom: id, business_id, payment_id, credit_transaction_id, allocated_amount, created_at. FK tenant-aware ke D3 dan D19; UNIQUE business/id; CHECK amount>0. Target D19 harus TOP_UP yang sah. Deposit dan credit tidak digabung.

### D7 financial_transactions
Kolom: id, business_id, transaction_type, payment_id?, expense_payment_allocation_id?, refund_id?, supplier_payment_id?, account_transfer_id?, account_adjustment_id?, owner_funding_transaction_id?, amount, direction, status, idempotency_key, created_at. UNIQUE business/id dan business/idempotency_key; setiap source FK memiliki partial UNIQUE saat NOT NULL. CHECK tepat satu dari enam source FK aktif terisi; supplier_payment_id wajib NULL sampai D20. CHECK amount>0; direction IN/OUT/TRANSFER; status POSTED/REVERSED. transaction_type aktif: PAYMENT, EXPENSE, REFUND, ACCOUNT_TRANSFER, ACCOUNT_ADJUSTMENT, OWNER_FUNDING. SUPPLIER_PAYMENT baru diaktifkan saat F6/D20 migration. FK enam source aktif tenant-aware; supplier_payment_id tidak memiliki FK pada v11→v12. Jangan membuat D7 untuk alokasi D4–D6.

### D8 account_transactions
Kolom: id, business_id, financial_transaction_id, financial_account_id, direction, amount, balance_after?, created_at. UNIQUE business/id dan UNIQUE(business_id,financial_transaction_id,financial_account_id). FK tenant-aware ke D7 dan D1. CHECK direction IN/OUT; amount>0. balance_after hanya cache. Transfer D21 memiliki tepat dua posting OUT/IN; posting lain umumnya satu rekening.

### D8A account_adjustments
Kolom: id, business_id, adjustment_number, financial_account_id, direction, adjustment_category, amount, reason, evidence_reference?, adjustment_status, requested_by_user_id, approved_by_user_id?, approved_at?, created_at. UNIQUE business/id dan business/adjustment_number. FK account/actors tenant-aware. CHECK direction IN/OUT; category OPENING_BALANCE/CASH_VARIANCE/DATA_CORRECTION/OTHER; amount>0; status PENDING/APPROVED/POSTED/REJECTED. POSTED memerlukan approval owner dan tepat satu D7 ACCOUNT_ADJUSTMENT + satu D8 posting. POSTED immutable.

### D9 expense_categories
Kolom: id, business_id, category_code, category_name, description?, status, created_at. UNIQUE business/id dan business/category_code. CHECK status ACTIVE/INACTIVE. RESTRICT dari D10; kategori lama dinonaktifkan.

### D10 expenses
Kolom: id, business_id, expense_number, category_id, description, total_amount, expense_date, due_date?, payment_status, created_by_user_id, created_at, updated_at. UNIQUE business/id dan business/expense_number. FK D9/A2 tenant-aware. CHECK total_amount>0; status UNPAID/PARTIAL/PAID. payment_status derived dari D11 confirmed allocations. Expense belum dibayar tidak mengurangi saldo.

### D11 expense_payment_allocations
Kolom: id, business_id, expense_id, financial_account_id, payment_method_id, paid_amount, payment_reference?, paid_by_user_id, paid_at, payment_status. UNIQUE business/id; FK D10/D1/D2/A2 tenant-aware. CHECK paid_amount>0; status PENDING/CONFIRMED/REVERSED. CONFIRMED tepat satu D7 EXPENSE dan satu D8 OUT. Total confirmed tidak melebihi kewajiban.

### D12 refunds
Kolom: id, business_id, refund_number, payment_id, order_id?, refund_amount, refund_method_id, refund_account_id, reason, refund_status, requested_by_user_id, approved_by_user_id?, paid_at?, created_at. UNIQUE business/id dan business/refund_number. FK D3, B10 nullable, D2, D1, A2 tenant-aware. CHECK refund_amount>0; status REQUESTED/APPROVED/PAID/REJECTED. Hanya PAID membuat D7 REFUND dan D8 OUT. Total refund paid tidak melebihi penerimaan yang masih refundable; validasi atomik. Payment asal tidak dihapus.

### D13 receivables
Kolom: id, business_id, customer_id, order_id?, receivable_number, original_amount, outstanding_amount, due_date?, status, created_at, updated_at. UNIQUE business/id dan business/receivable_number. FK B1 dan B10 nullable tenant-aware. CHECK original_amount>0; outstanding 0..original; status OPEN/PARTIAL/SETTLED/WRITTEN_OFF. outstanding/status adalah cache ledger-derived. DEC-082 menempatkan credit_limit_amount di B1: 0=tanpa fasilitas, >0=limit, NULL=unlimited, default 0; perubahan wajib audit dan limit dilindungi approval atomik.

### D14 receivable_write_offs
Kolom: id, business_id, receivable_id, amount, reason, approved_by_user_id, created_at. UNIQUE business/id; FK D13/A2 tenant-aware. CHECK amount>0; total write-off tidak melebihi outstanding; approval owner wajib. Write-off bukan pembayaran.

### D15 customer_deposits
Kolom: id, business_id, customer_id, deposit_number, status, created_at, updated_at. UNIQUE business/id dan business/deposit_number. FK B1 tenant-aware; status ACTIVE/CLOSED. Saldo hanya dari D16 ledger.

### D16 customer_deposit_transactions
Kolom: id, business_id, deposit_id, transaction_type, direction, amount, source_payment_id?, source_order_id?, reference_transaction_id?, settlement_id?, deposit_transfer_id?, reason?, created_by_user_id?, created_at. UNIQUE business/id; FK D15, D3, B10, self-reference D16, D3A, D17, A2 tenant-aware. CHECK amount>0; type TOP_UP/PAYMENT/REFUND/REVERSAL/ADJUSTMENT; direction IN/OUT. Kombinasi source wajib cocok dengan type; transfer menggunakan D17 dan pasangan OUT/IN; reversal harus menunjuk transaksi asal. Source-combination CHECK perlu ditutup sebelum DDL. Append-only, saldo tidak negatif.

### D17 customer_deposit_transfers
Kolom: id, business_id, transfer_number, source_deposit_id, destination_deposit_id, amount, reason, transfer_status, idempotency_key, approved_by_user_id, created_at. UNIQUE business/id, business/transfer_number, dan business/idempotency_key. `transfer_number` dialokasikan melalui G3 `DEPOSIT_TRANSFER` dalam transaksi yang sama dengan insert header D17; replay idempotency tidak mengonsumsi nomor baru. Rekonstruksi DDL saat ini hanya menegakkan NOT NULL + UNIQUE untuk nomor tersebut dan belum memiliki trigger yang membuktikan sumber nomor berasal dari G3. Karena itu allocator wajib menjadi satu-satunya write path repository/DAO transaksional; integration test harus membuktikan counter increment + header insert commit/rollback bersama dan replay idempotency tidak mengonsumsi nomor baru. FK D15/D15/A2 tenant-aware. CHECK source!=destination; amount>0; status PENDING/COMPLETED/CANCELLED. COMPLETED menghasilkan tepat dua D16 OUT/IN identik dengan deposit_transfer_id sama; approval owner dan atomicity wajib.

### D18 customer_credits
Kolom: id, business_id, customer_id, credit_number, status, created_at, updated_at. UNIQUE business/id dan business/credit_number. FK B1 tenant-aware; status ACTIVE/CLOSED. Saldo dari D19; tidak digabung dengan deposit.

### D19 customer_credit_transactions
Kolom: id, business_id, credit_id, transaction_type, direction, amount, source_payment_id?, source_order_id?, reference_transaction_id?, settlement_id?, credit_transfer_id?, reason?, created_by_user_id?, created_at. UNIQUE business/id; FK D18, D3, B10, self-reference D19, D3A, D19A, A2 tenant-aware. CHECK amount>0; type TOP_UP/PAYMENT/REVERSAL/ADJUSTMENT; direction IN/OUT. Kombinasi source harus sah; transfer pasangan D19A; reversal menunjuk transaksi asal; source-combination CHECK perlu ditutup sebelum DDL. Append-only; saldo nonnegative.

### D19A customer_credit_transfers
Kolom: id, business_id, transfer_number, source_credit_id, destination_credit_id, amount, reason, transfer_status, requested_by_user_id, approved_by_user_id?, completed_at?, idempotency_key, created_at. UNIQUE business/id, business/transfer_number, business/idempotency_key. FK D18 source/destination dan A2 actors. CHECK source!=destination; amount>0; status PENDING/COMPLETED/CANCELLED; COMPLETED wajib approver/completed_at. Tepat dua D19 OUT/IN dengan nominal identik, atomik.

### D20 supplier_payments (MVP Lanjutan)
Kolom: id, business_id, supplier_id, payment_number, financial_account_id, payment_method_id, amount, payment_status, reference_number?, paid_by_user_id, paid_at, created_at. UNIQUE business/id dan business/payment_number. FK supplier F6, D1, D2, A2 tenant-aware. CHECK amount>0; status PENDING/CONFIRMED/REVERSED. CONFIRMED membuat satu D7 SUPPLIER_PAYMENT dan satu D8 OUT. F11 tetap milik F.

### D21 account_transfers
Kolom: id, business_id, transfer_number, from_account_id, to_account_id, transfer_amount, transfer_fee, transfer_status, transfer_reference?, transfer_reason?, transferred_by, completed_at?, created_at. UNIQUE business/id dan business/transfer_number. FK dua akun D1 dan actor A2 tenant-aware. CHECK from!=to; transfer_amount>0; transfer_fee>=0; status PENDING/COMPLETED/CANCELLED. COMPLETED membuat satu D7 ACCOUNT_TRANSFER dan dua D8 OUT/IN; fee dicatat sebagai expense terpisah. Atomic/idempotent; transfer selesai immutable.

### D22 owner_funding_transactions
Kolom: id, business_id, transaction_number, owner_user_id, financial_account_id, owner_transaction_type, amount, transaction_date, description, evidence_reference?, transaction_status, requested_by_user_id, approved_by_user_id?, approved_at?, idempotency_key, created_at. UNIQUE business/id, business/transaction_number, business/idempotency_key. FK A2/D1 actors tenant-aware. CHECK type CAPITAL_CONTRIBUTION/CAPITAL_RETURN/OWNER_DRAWING/OWNER_LOAN_RECEIVED/OWNER_LOAN_REPAYMENT; amount>0; status PENDING/APPROVED/POSTED/REJECTED/REVERSED. POSTED menghasilkan satu D7 OWNER_FUNDING dan satu D8; IN untuk contribution/loan received, OUT untuk capital return/drawing/repayment. Approval owner, audit, reversal, atomicity. Repayment <= outstanding loan; capital return <= net contribution. Bukan pendapatan/biaya.

### D23 cash_counts
Kolom: id, business_id, cash_count_number, financial_account_id, ledger_balance_snapshot, physical_amount, variance_amount, counted_by_user_id, counted_at, reason?, evidence_reference?, count_status, approved_by_user_id?, approved_at?, account_adjustment_id?, created_at. UNIQUE business/id, business/count_number, dan partial UNIQUE business/account_adjustment_id saat non-NULL. FK D1/A2/D8A tenant-aware. D1 account_type harus PETTY_CASH. CHECK physical_amount>=0; variance=physical-ledger; status RECORDED/PENDING_APPROVAL/ADJUSTED/REJECTED. Zero variance=RECORDED tanpa posting. Nonzero wajib reason/approval dan membuat satu D8A CASH_VARIANCE: IN surplus, OUT shortage sebesar ABS(variance). Rejected tidak mengubah ledger. Cash count bukan D7 source; snapshot/count/adjustment harus konsisten atomik.

## 5. Whitelist posting

| Source D7 | transaction_type | Posting D8 |
|---|---|---|
| D3 payment_id | PAYMENT | satu IN |
| D11 expense_payment_allocation_id | EXPENSE | satu OUT |
| D12 refund_id | REFUND | satu OUT |
| D20 supplier_payment_id | SUPPLIER_PAYMENT | satu OUT |
| D21 account_transfer_id | ACCOUNT_TRANSFER | dua: OUT asal + IN tujuan |
| D8A account_adjustment_id | ACCOUNT_ADJUSTMENT | satu IN/OUT |
| D22 owner_funding_transaction_id | OWNER_FUNDING | satu IN/OUT |

Tepat satu dari enam source FK D7 aktif harus terisi; supplier_payment_id wajib NULL sampai D20/F6. Source id aktif unik. D8 unique (business_id,financial_transaction_id,financial_account_id). D21 tepat dua akun berbeda; source lain satu posting akun kecuali keputusan eksplisit kelak menyatakan sebaliknya.

## 6. Transaksi atomik minimum

- Confirm payment: D3 status, D7, D8, D4/D5/D6 allocations, settlement dan kewajiban konsisten.
- Confirm expense: D11 status + D7 + D8 + D10 derived payment_status.
- Pay refund: D12 PAID + D7 + D8 + batas kumulatif refund.
- Deposit/credit transfer: D17/D19A + dua ledger entries D16/D19.
- Account transfer: D21 COMPLETED + satu D7 + dua D8.
- Adjustment: D8A approval/POSTED + D7 + D8.
- Owner funding: D22 approval/POSTED + D7 + D8.
- Cash count: D23 snapshot/variance + approval + D8A/D7/D8 jika variance disetujui.
- Reversal menambah catatan pembalik; tidak menghapus sumber.

## 7. Relasi lintas-domain

- B10/B11: D4 dan D13 mengikat order; B10 payment_status derived dari alokasi pembayaran sah.
- B1: credit_limit_amount di customers sesuai DEC-082; perubahan limit diaudit.
- C13/C14: incident dapat memicu refund; C tidak menulis ledger D.
- E: loyalty/partner credit memiliki ledger sendiri; jangan campur dengan D15/D18.
- F: D20 supplier_payments adalah uang keluar; F11 inventory_purchase_payments tetap alokasi pembelian. Pastikan tidak double-post.
- G3: nomor settlement/payment/refund/expense/transfer/adjustment/funding dialokasikan atomik dan tidak reuse.
- H: owner approval lokal tidak bergantung pada central approval yang belum ditetapkan.

## 8. Indeks kandidat

- D1 account_code + partial unique default active; D2 method_code.
- D3A settlement_number/idempotency; D3 payment_number/idempotency dan settlement/status.
- D4–D6 payment_id dan target FK.
- D7 idempotency + enam partial unique source FK aktif; supplier_payment_id reserved NULL + created_at.
- D8 account/transaction/time; D8A adjustment_number/account/status.
- D9 category_code; D10 expense_number/status/date; D11 expense/status/date.
- D12 refund_number/payment/status; D13 receivable_number/customer/status/due_date; D14 receivable_id.
- D15/D18 customer/status; D16/D19 account ledger/time dan source FK.
- D17/D19A idempotency/transfer_number/source/destination.
- D20 payment_number/supplier/date; D21 transfer_number/from/to/status; D22 transaction_number/idempotency/owner/date; D23 count_number/account/time/adjustment.
- Finalisasi setelah DAO/query dan EXPLAIN QUERY PLAN; hindari index yang duplikat dengan UNIQUE.

## 9. Open items sebelum DDL

| ID | Temuan | Status |
|---|---|---|
| D-COUNT-01 | DD menyebut 24 tabel, inventory menunjukkan 26 | DOCUMENT CORRECTION REQUIRED |
| D-SOURCE-01 | Source combination D16/D19 belum lengkap untuk seluruh transaction_type | OPEN |
| D-ALLOC-01 | Ownership customer/order dan cross-customer allocation approval perlu aturan atomik | OPEN |
| D-POST-01 | D7 one-of-six-active + supplier reserved NULL, source/type match, unique posting dan D8 count perlu executable tests | TECH-VERIFY OPEN |
| D-REV-01 | Reversal D7/D8 serta D16/D19 perlu referensi konsisten dan idempotent | OPEN |
| D-REFUND-01 | Refund kumulatif <= refundable net received | REQUIREMENT |
| D-PAYSTATUS-01 | B10.payment_status = net confirmed D4 allocations minus PAID D12 refunds attributed to order; D3 REVERSED allocations excluded; Domain D recalculates atomically | RESOLVED — DEC-149; runtime TECH-VERIFY OPEN |
| D-TRANSFER-01 | D17/D19A/D21 pasangan posting tepat dua dan atomic | REQUIREMENT |
| D-CASH-01 | D23 zero/surplus/shortage/rejection + D8A CASH_VARIANCE | REQUIREMENT |
| D-LOAN-01 | Outstanding loan/net capital harus dapat direkonstruksi; tidak bergantung cache | REQUIREMENT |
| D-F-01 | D20 vs F11 purchase payment linkage tidak boleh double-post | CROSS-DOMAIN REVIEW |

## 10. Acceptance TECH-VERIFY

Uji fresh SQLite/Room seluruh 26 tabel, FK tenant-negative, CHECK/UNIQUE, one-source-only, source/type match, idempotency, over-allocation, over-refund, over-writeoff, negative balance, duplicate transfer, approval, rollback, concurrency, ledger reconstruction, D22 capital/loan, D23 zero/surplus/shortage/rejection, migration preservation, schema export, dan physical Android flows. Khusus DEC-149/D-PAYSTATUS-01 wajib menguji: (a) CONFIRMED D3 + D4 menghasilkan PAID/PARTIAL/UNPAID sesuai grand_total; (b) REQUESTED/APPROVED refund tidak mengubah net paid; (c) D12 PAID mengurangi net paid hanya pada order_id dan payment_id yang ditautkan; (d) satu payment untuk beberapa order memerlukan atribusi refund per order dan menolak over-refund pada pasangan payment/order; (e) D3 REVERSED mengeluarkan seluruh alokasi D4 dan merekalkulasi semua order terdampak; (f) semua perubahan sumber dan B10.payment_status commit/rollback atomik; (g) dua refund/alokasi konkuren tidak menghasilkan status stale; (h) refund setelah HANDED_OVER tidak mengubah order_status atau menghapus handover. Tidak ada status TECH-VERIFIED sebelum bukti tersebut tersedia.

**Putusan:** kontrak fisik kandidat Domain D tersedia untuk review; belum TECH-VERIFIED. Tidak ada DDL, migration, Room source, build, atau test yang dibuat/dijalankan.

## Addendum finalisasi teknis — DOC-036 (11 Desember 2026)

DOC-036 `docs/TECHNICAL_FINALIZATION_DECISIONS_A-H.md` dan DEC-107–115 pada Decision Register adalah keputusan teknis terbaru dan mengesampingkan status residual yang lebih lama pada dokumen ini bila berbeda.

**Status:** Source mapping D16/D19 dan transfer pair cardinality disahkan melalui DEC-108; ledger/posting/reversal TECH-VERIFY OPEN. Spesifikasi keputusan tidak sama dengan DDL/migration/runtime TECH-VERIFY. Tidak ada implementasi atau pengujian yang diklaim dari addendum dokumentasi ini.

### Addendum enum ledger transfer — DEC-108
D16 dan D19 memiliki transaction_type TRANSFER. D16 TRANSFER mewajibkan deposit_transfer_id; D19 TRANSFER mewajibkan credit_transfer_id. D17/D19A COMPLETED harus membuat tepat dua entry TRANSFER dengan amount sama: OUT pada akun sumber dan IN pada akun tujuan. Header dan kedua entry atomik; transfer saldo pelanggan tidak membuat D7/D8. Reversal penuh dibatasi satu per transaksi asal dengan partial UNIQUE reference_transaction_id.

### Addendum D5/D6 dan customer balance ledger — DEC-108
D5 payment_deposit_allocations wajib berpasangan satu-ke-satu dengan D16 TOP_UP; D6 payment_credit_allocations wajib berpasangan satu-ke-satu dengan D19 TOP_UP. Nilai amount, payment, deposit/credit, tenant harus sama. Partial UNIQUE source-payment+deposit/credit mencegah duplicate retry per akun. Payment/settlement, D5/D6, dan D16/D19 top-up satu transaksi atomik; tidak ada D7/D8 kedua.

Kunci alokasi: D5 UNIQUE(business_id,deposit_transaction_id) dan D6 UNIQUE(business_id,credit_transaction_id). D5.payment_id harus sama dengan D16.source_payment_id dan allocated_amount sama dengan D16.amount; D6.payment_id harus sama dengan D19.source_payment_id dan allocated_amount sama dengan D19.amount. D16/D19 TOP_UP dapat dibagi ke akun berbeda dari payment yang sama, tetapi tidak boleh diulang pada akun yang sama.

## Addendum implementasi SQLite — DOC-037

- D21 account_transfers ditambah idempotency_key NOT NULL dan UNIQUE(business_id,idempotency_key).
- D22 membatasi CAPITAL_RETURN terhadap net CAPITAL_CONTRIBUTION dan OWNER_LOAN_REPAYMENT terhadap net OWNER_LOAN_RECEIVED per owner/business; hanya transaksi POSTED dihitung.
- D5/D6 ke D16/D19 memakai deferred composite FK dan wajib dipasangkan dalam satu transaksi.
- D16/D19 tidak menghasilkan D7/D8 tambahan. D16/D19 TOP_UP hanya mereferensikan D3 yang telah diposting.
- D20 supplier_payments ditunda sampai F6 suppliers tersedia. D7 supplier_payment_id reserved dan dinonaktifkan sampai FK parent tersedia.
- D7 tepat satu dari enam source FK aktif; supplier_payment_id tetap NULL sampai D20/F6. D8 transfer tepat dua posting OUT/IN; D17/D19A customer transfer tepat dua ledger row OUT/IN.
- D23 cash count hanya PETTY_CASH; variance nonzero harus reason + approval OWNER dan diposting melalui D8A + D7/D8.


## 11. Kontrak payment gate untuk Domain C — M4

1. B10 orders.payment_status adalah status baca kanonis bagi proses operasional; Domain D tetap pemilik perhitungan dan pembaruannya. Domain C tidak menghitung ulang pembayaran dari UI, tidak membaca saldo rekening D8, dan tidak menganggap penerimaan D3 yang masih PENDING sebagai pembayaran sah.
2. Domain D menetapkan B10.payment_status dari alokasi pembayaran order yang sah melalui D4. D3 payment harus CONFIRMED sebelum alokasinya dihitung. D4 tidak membuat posting kas kedua.
3. Domain C hanya menerima PAID sebagai lunas normal. UNPAID dan PARTIAL sama-sama belum lunas. Nilai hilang, tidak dikenal, atau inkonsisten ditolak (fail-closed).
4. Status B10 harus diperbarui oleh Domain D secara atomik ketika alokasi pembayaran berubah. Refund/void/reversal yang mengubah kewajiban atau jumlah pembayaran harus direkonsiliasi Domain D ke B10 sebelum handover dapat menggunakan status tersebut; Domain C tidak mengubah D4/D7/D8.
5. DOC-037 mengizinkan Owner aktif melakukan override khusus handover untuk status selain PAID. Override ini bukan konfirmasi pembayaran, bukan pelunasan, bukan posting kas, bukan penghapusan piutang, dan tidak mengubah B10.payment_status. C11 menyimpan payment_override_used=1, alasan, aktor, dan waktu; A6 audit harus dicatat atomik. Tanpa override valid, handover ditolak.
6. Owner override tidak mengubah ledger D dan tidak memerlukan mutasi D12 refund. Bila usaha memilih kompensasi/refund, transaksi tersebut tetap harus dilakukan melalui Domain D secara terpisah.

### 11.1 Formula dan pemicu rekalkulasi payment_status — DEC-149

B10.payment_status adalah representasi pembayaran efektif bersih untuk order, bukan histori nominal yang pernah diterima. Domain D menghitungnya; Domain C hanya membaca hasilnya.

- **Net paid per order** = SUM D4.allocated_amount untuk payment asal D3 berstatus CONFIRMED, dikurangi SUM D12.refund_amount untuk refund berstatus PAID yang menunjuk order yang sama dan payment asal yang sama.
- D4 dari payment D3 berstatus REVERSED tidak dihitung. D12 REQUESTED/APPROVED/REJECTED tidak mengurangi net paid; hanya PAID yang mengurangi.
- D12 yang mengembalikan pembayaran dari payment dengan alokasi D4 wajib mengisi order_id. Jika satu payment dialokasikan ke beberapa order, refund dicatat sebagai baris terpisah per order. Total refund PAID per pasangan payment/order tidak boleh melebihi total D4 allocation payment tersebut ke order itu dikurangi refund sebelumnya.
- D12.order_id boleh NULL hanya bila refund tidak mengoreksi alokasi pembayaran order melalui D4. Refund kas yang terkait order tidak boleh dibiarkan tanpa atribusi order.
- D3 yang berubah menjadi REVERSED membatalkan kontribusi seluruh D4 allocation payment tersebut pada net paid; semua order yang terhubung wajib direkalkulasi. Reversal D3/D7/D8 harus satu transaksi atomik sesuai kontrak ledger.
- Hasil: UNPAID bila net paid=0; PARTIAL bila 0<net paid<grand_total; PAID bila net paid>=grand_total. D4 tetap wajib mencegah over-allocation.
- Pemicu rekalkulasi atomik: D3 CONFIRMED/REVERSED, pembuatan D4, D12 menjadi PAID, dan perubahan grand_total B10 yang sah. Tidak boleh ada commit sumber keuangan tanpa status B10 terkait ikut konsisten pada commit yang sama.
- B10.order_status tetap lifecycle operasional terpisah. Refund/reversal setelah HANDED_OVER dapat mengubah payment_status, tetapi tidak mengubah HANDED_OVER menjadi READY/IN_PROGRESS dan tidak menghapus C11/C12. Status PARTIAL/UNPAID pasca-serah-terima bukan perintah otomatis untuk menagih ulang; piutang/recovery baru hanya melalui keputusan dan transaksi Domain D yang eksplisit.

Domain C tetap menggunakan payment_status terkini sebagai payment gate sebelum handover. Owner override tetap merupakan pengecualian operasional dan tidak mengubah perhitungan atau ledger Domain D.

**Batas verifikasi:** formula dan ownership kini specification-resolved melalui DEC-149. Trigger/use-case transaction, concurrency, D12 attribution constraints, dan migration/runtime behavior masih wajib dibuktikan melalui DDL, automated tests, serta uji fisik; tidak ada TECH-VERIFY PASS yang diklaim.


## Addendum finalisasi M5 — 15 Desember 2026 (DEC-157/158)

Addendum ini mengesampingkan status residual yang lebih lama pada DOC-030 jika bertentangan; histori temuan lama tetap dipertahankan.

### A. Baseline dan dependency
- Domain D berisi tepat 26 identitas fisik LOCAL: 25 MVP Inti dan D20 MVP Lanjutan. D1–D19A dan D21–D23 dibuat pada migration Domain D v11→v12; D20 menunggu F6 dan tidak dibuat sebagai placeholder.
- D1 financial_accounts adalah dependency runtime M5-A, bukan hanya M5-D. M5-A wajib mempunyai minimal satu akun CASH ACTIVE default. Pengelolaan multi-akun lengkap tetap M5-D.
- D1.opening_balance adalah basis saldo awal immutable. Nilai ini tidak boleh dibuat ulang sebagai D8A OPENING_BALANCE pada saat setup. D8A OPENING_BALANCE hanya untuk koreksi saldo awal setelah akun terbentuk.

### B. D3A/D3/D4 — kontrak M5-A
- D3A.settlement_number memakai G3 document_type=SETTLEMENT; D3.payment_number memakai PAYMENT. G3 allowlist tambahan mengikuti DEC-157; invariant DEC-137 lainnya tetap.
- D3A dan D3 wajib menyimpan payload_hash SHA-256 lowercase 64 hex bersama idempotency_key. Key sama + hash sama mengembalikan hasil sebelumnya; key sama + hash berbeda ditolak sebagai IDEMPOTENCY_CONFLICT. Hash dihitung dari payload kanonis yang mencakup tenant, source/target, nominal, metode, akun, payer, dan komponen settlement.
- D4 wajib UNIQUE(business_id,payment_id,order_id), selain UNIQUE(business_id,id). Retry pada pasangan sama dengan nominal/payload sama adalah replay; nominal berbeda adalah conflict, bukan update diam-diam.
- D5 wajib UNIQUE(business_id,payment_id,deposit_transaction_id). D6 wajib UNIQUE(business_id,payment_id,credit_transaction_id). Total D4+D5+D6 per payment tidak boleh melebihi D3.net_received_amount; validasi dan insert satu transaksi atomik.
- D3 CONFIRMED wajib mempunyai tepat satu D7 PAYMENT dan satu D8 IN. D3 PENDING/REJECTED tidak boleh mempunyai D7/D8 atau D4/D5/D6. D7.amount dan D8.amount harus sama dengan D3.net_received_amount, bukan received_amount bruto jika ada kembalian.
- CASH dikonfirmasi ketika pengguna menyimpan pembayaran secara eksplisit; non-tunai PENDING sampai verifikasi manual oleh pengguna berpermission. Non-tunai tidak boleh memiliki change_amount. D3.financial_account_id wajib menunjuk akun ACTIVE yang sesuai konfigurasi metode; jika D2.default_account_id NULL, akun harus dipilih eksplisit.
- Pada M5-A satu settlement hanya boleh mengalokasikan ke satu order/debitur. Beberapa D3 dalam settlement yang sama boleh mewakili beberapa metode untuk order tersebut. Cross-order/customer dan payer pihak ketiga penuh mengikuti M5-B. D5/D6 schema tersedia tetapi pemakaian saldo deposit/kredit menunggu M5-C.
- Settlement OPEN selama ada komponen PENDING atau alokasi belum selesai; COMPLETED bila semua komponen terminal, sedikitnya satu CONFIRMED, dan seluruh penerimaan CONFIRMED sudah dialokasikan secara sah. CANCELLED hanya bila belum ada komponen CONFIRMED, posting, atau alokasi. Settlement yang sudah mempunyai uang CONFIRMED tidak boleh dibatalkan dengan menghapus histori; penyelesaiannya memerlukan alokasi, refund, atau reversal sah.

### C. Reversal, refund, dan saldo rekening
- Reversal D3 adalah void administratif untuk pembayaran yang tidak sah dan bukan pengembalian uang aktual. D3 dan D7 berubah ke REVERSED dalam transaksi atomik; D8 asli tidak dihapus dan tetap dapat diaudit, tetapi tidak masuk saldo efektif karena parent D7.status bukan POSTED. A6 mencatat actor, timestamp, reason, dan entity reference.
- D3 tidak boleh direverse penuh bila ada D12 refund berstatus PAID. Uang yang benar-benar dikembalikan wajib melalui D12 PAID, D7 REFUND OUT, dan D8 OUT. D12 partial refund tetap mengurangi net paid sesuai DEC-149.
- Saldo akun = D1.opening_balance + SUM(D8.amount bertanda direction) untuk D8 yang parent D7.status=POSTED. D8.balance_after adalah snapshot/cache pada saat posting, bukan sumber saldo; query saldo tidak boleh menjumlahkan cache.
- D7 status POSTED→REVERSED hanya satu kali dan harus mempunyai alasan serta A6 audit. Tidak ada DELETE/UPDATE amount/source pada D7/D8.

### D. Rekonsiliasi status open items
| ID | Status final spesifikasi |
|---|---|
| D-COUNT-01 | RESOLVED — 26 identitas, 25 MVP Inti + D20 MVP Lanjutan |
| D-SOURCE-01 | RESOLVED — DEC-108 menetapkan source mapping D16/D19; executable checks tetap TECH-VERIFY OPEN |
| D-ALLOC-01 | PARTIALLY RESOLVED — M5-A same-debtor gate; M5-B cross-customer approval memerlukan field approval persisten di D4 dan audit A6 sebelum implementasi M5-B |
| D-POST-01 | TECH-VERIFY OPEN — DDL/trigger/source cardinality/one-to-one posting belum dibuktikan |
| D-REV-01 | SPECIFICATION-RESOLVED untuk void D3 dan reversal D16/D19; runtime/constraint/concurrency TECH-VERIFY OPEN |
| D-REFUND-01 | SPECIFICATION-RESOLVED melalui D12 PAID dan DEC-149; kumulatif/refundable-net tetap TECH-VERIFY OPEN |
| D-PAYSTATUS-01 | SPECIFICATION-RESOLVED — DEC-149; runtime TECH-VERIFY OPEN |
| D-TRANSFER-01 | SPECIFICATION-RESOLVED — DEC-108/037; runtime TECH-VERIFY OPEN |
| D-CASH-01 | SPECIFICATION-RESOLVED — D23 PETTY_CASH, variance melalui D8A; runtime TECH-VERIFY OPEN |
| D-LOAN-01 | SPECIFICATION-RESOLVED — DEC-084; rekonstruksi ledger dan batas repayment TECH-VERIFY OPEN |
| D-F-01 | DEFERRED — D20 menunggu F6; F11 tetap Domain F |

**Batas:** tidak ada status TECH-VERIFIED yang diberikan oleh addendum dokumentasi ini.


## Addendum D4 approval lintas pelanggan — DEC-159

D4 payment_order_allocations menambahkan kolom:
- allocation_status: PENDING, CONFIRMED, REJECTED, REVERSED.
- approval_required: INTEGER 0/1.
- requested_by_user_id: FK tenant-aware ke A2, wajib.
- approved_by_user_id: FK tenant-aware ke A2, nullable.
- approved_at: nullable.
- approval_reason: nullable.

Tambahkan UNIQUE(business_id,payment_id,order_id). Jika payer_customer_id sama dengan B10.customer_id, approval_required=0 dan allocation_status langsung CONFIRMED. Jika payer berbeda atau payer_type THIRD_PARTY/OTHER, approval_required=1 dan D4 dibuat PENDING sampai Owner memutuskan. PENDING mengunci/reservasi nominal agar tidak dialokasikan ganda, tetapi tidak masuk net paid B10. Setelah Owner approve, D4 menjadi CONFIRMED dan B10 dihitung ulang; jika reject, D4 REJECTED dan nominal dilepas. Semua keputusan dan A6 audit satu transaksi atomik. Owner dapat menjadi pemohon sekaligus penyetuju ketika usaha dijalankan sendiri; actor requester dan approver tetap dicatat. M5-A menolak alokasi lintas pelanggan; M5-B mengaktifkan alur approval ini.

CHECK status/approval:
- approval_required=0 hanya boleh allocation_status=CONFIRMED; approved_by_user_id, approved_at, approval_reason harus NULL.
- approval_required=1 + PENDING: requested_by_user_id wajib; approver fields NULL.
- approval_required=1 + CONFIRMED/REJECTED: approver, timestamp, dan reason non-empty wajib.
- REVERSED memerlukan reason dan A6 audit.


## Addendum constraint lanjutan D4/D7 — DEC-160/161/162

### D4 allocation state
- approval_required=0: allocation_status hanya CONFIRMED atau REVERSED; approver fields NULL.
- approval_required=1: PENDING memerlukan requested_by_user_id dan tidak boleh memiliki approver; CONFIRMED/REJECTED memerlukan approved_by_user_id, approved_at, approval_reason non-empty; REVERSED memerlukan reason dan A6 audit serta mempertahankan data approval sebelumnya bila pernah disetujui.
- PENDING dan CONFIRMED mereservasi nominal terhadap batas agregat payment dan order. Hanya CONFIRMED masuk kalkulasi B10.payment_status. REJECTED/REVERSED tidak dihitung dan melepas reservasi.
- Reversal D4 hanya perubahan state korektif dengan alasan; amount/payment/order/source tidak boleh diubah. A6 dan state transition atomik.

### D7 supplier source dependency
D20 supplier_payments tidak dibuat pada v11→v12 karena parent F6 belum tersedia. D7 tetap mempunyai kolom supplier_payment_id nullable reserved untuk mempertahankan bentuk final DEC-081, tetapi pada v11→v12 hanya enam source aktif, dan:
- tidak dibuat FK ke tabel yang belum ada;
- CHECK/trigger wajib menolak supplier_payment_id non-NULL sampai F6 dan D20 tersedia;
- transaction_type SUPPLIER_PAYMENT belum dapat diposting;
- migration masa depan membuat D20 dan rebuild D7 untuk menambahkan composite FK tenant-aware serta mengaktifkan source, tanpa placeholder D20.

### Seed minimum
Untuk setiap business, v11→v12 atau onboarding baru membuat akun CASH_MAIN dengan opening_balance=0, is_default=1, ACTIVE, dan metode CASH aktif yang menunjuk akun tersebut. Ini konfigurasi minimum, bukan transaksi penerimaan.


### D17 transfer number
D17 customer_deposit_transfers menambahkan transfer_number TEXT NOT NULL, UNIQUE(business_id,transfer_number), memakai G3 DEPOSIT_TRANSFER. Konfigurasi kanonis G3 `DEPOSIT_TRANSFER` merujuk DEC-163 (`prefix='DTR'`, `padding_length=6`, `reset_policy='NEVER'`, non-overridable, tidak memakai default `ORDER`). Alokasi nomor dan insert header D17 satu transaksi atomik; replay idempotency tidak mengonsumsi nomor baru.
 

## Addendum audit fisik rekonstruksi — 15 Desember 2026

File `docs/sqlite/domain_d_schema_reconstruction.sql` telah dikoreksi terhadap DEC-108, DEC-149, DEC-158–162 dan kontrak M5-A:

- D3A/D3 menambahkan `payload_hash` SHA-256 lowercase 64 hex dan mempertahankan idempotency key.
- D4 sekarang memuat status alokasi, approval_required, requester/approver, timestamp, approval_reason, reversal_reason, UNIQUE payment/order, serta composite FK actor.
- D4 PENDING/CONFIRMED mereservasi nominal; hanya CONFIRMED yang masuk perhitungan payment_status. REJECTED/REVERSED tidak dihitung.
- D5/D6 mempunyai unique provenance link dan immutable mapping ke D16/D19 TOP_UP.
- D16/D19 source shape sekarang mencakup TRANSFER, transfer header/ledger pair, reversal penuh satu kali, serta larangan posting kas tambahan.
- D7 menambah unique idempotency, one-source/source-type/amount checks, supplier source tetap disabled, dan hanya POSTED→REVERSED.
- D8 memeriksa source account, amount, direction, dan posting parent.
- D12 membatasi refund per payment/order dan mewajibkan atribusi order bila pembayaran memiliki D4.
- D3A settlement completion memerlukan semua komponen terminal, sedikitnya satu CONFIRMED, seluruh penerimaan dialokasikan, dan tidak ada approval D4 yang masih PENDING.

**Batas yang belum dapat ditutup hanya dengan DDL rekonstruksi:**
1. B10.payment_status recalculation harus menjadi satu transaksi Room dengan D3/D4/D12; trigger SQL belum membuktikan semua mutation path dan race.
2. A6 audit harus disisipkan atomik pada approval/reversal D4, D3 void, D7 reversal, D8A/D22/D23.
3. Aggregate concurrency memerlukan satu transaksi write (mis. BEGIN IMMEDIATE/Room transaction), retry/idempotency test, serta crash/rollback test.
4. D20 tetap tidak dibuat; D7.supplier_payment_id wajib NULL sampai F6 tersedia.
5. D22/D23 dan deposit/credit transfer masih memerlukan positive/negative behavioral test yang lengkap.

Status setelah koreksi: **DDL RECONSTRUCTION UPDATED — DESKTOP VALIDATOR NOT YET RE-RUN — ROOM/MIGRATION/DEVICE TECH-VERIFY OPEN**. DDL ini bukan migration Room dan bukan bukti implementasi.


### D3A/D16/D19 settlement consistency correction

- D3A dapat diselesaikan oleh komponen pembayaran D3 yang CONFIRMED, atau oleh penggunaan deposit/kredit D16/D19 PAYMENT OUT yang sah. Settlement deposit/kredit-only tidak boleh dipaksa mempunyai D3/D7/D8 baru.
- Jika D3 ada, setiap komponen CONFIRMED wajib dialokasikan penuh dan tidak boleh ada D3 PENDING atau D4 PENDING.
- D16/D19 TOP_UP dan PAYMENT wajib mengisi settlement_id; TOP_UP settlement_id harus sama dengan D3 sumber, didukung satu D7 + satu D8 yang sudah diposting, dan dipasangkan tepat satu D5/D6.
- D16/D19 PAYMENT OUT ditautkan ke order dan settlement; D17/D19A TRANSFER tetap tidak membuat D7/D8.
- D3A CANCELLED ditolak jika ada D3 posting/alokasi atau ledger D16/D19 yang telah ditautkan.
