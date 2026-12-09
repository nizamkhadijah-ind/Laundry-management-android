20.11.9.21 — Spesifikasi Fisik Domain D: Keuangan, Pembayaran, Pengeluaran, Piutang, Deposit, Kredit Pelanggan, dan Transfer

## Ruang lingkup dan prinsip

21 tabel. Domain D adalah area berisiko tinggi: saldo pelanggan, pembayaran ganda, refund berlebih, dan laporan kas/bank harus dapat ditelusuri. Nilai uang menggunakan integer rupiah. Seluruh operasi finansial harus atomik, tenant-scoped, dapat diaudit, dan idempotent.

Pemisahan wajib:
- Pembayaran adalah penerimaan dana; alokasi adalah penggunaan pembayaran untuk kewajiban tertentu.
- Deposit pelanggan dan kredit pelanggan merupakan dua saldo berbeda dan masing-masing mempunyai ledger.
- Penggunaan deposit/kredit bukan penerimaan kas atau bank baru.
- Kelebihan pembayaran bukan pendapatan otomatis.
- Pengeluaran, pembayaran pemasok, refund, transfer akun, dan transaksi rekening adalah kejadian berbeda.
- Status order dan status pembayaran terpisah.
- Ledger menjadi sumber kebenaran; saldo tersimpan adalah proyeksi yang harus dapat direkonsiliasi.

## Inventaris 21 tabel

| ID | Tabel | Fungsi dan kolom utama |
|---|---|---|
| D-01 | financial_accounts | Akun kas/bank: id, business_id, account_code, account_name, account_type, account_reference, initial_balance, is_default, is_active, created_at, updated_at |
| D-02 | payment_methods | Metode pembayaran: id, business_id, method_code, method_name, method_type, requires_confirmation, allows_change, is_active, sort_order, created_at, updated_at |
| D-03 | payments | Penerimaan: id, business_id, payment_number, idempotency_key, payer_customer_id, payer_name, payment_method_id, financial_account_id, payment_amount, received_amount, change_amount, payment_status, payment_reference, confirmed_by, confirmed_at, received_by, received_at, payment_notes, created_at |
| D-04 | payment_order_allocations | Alokasi pembayaran ke pesanan: id, business_id, payment_id, order_id, allocated_amount, allocation_status, allocated_at, created_at |
| D-05 | payment_deposit_allocations | Alokasi pembayaran ke transaksi deposit: id, business_id, payment_id, deposit_transaction_id, allocated_amount, allocation_status, created_at |
| D-06 | payment_credit_allocations | Alokasi pembayaran ke transaksi kredit: id, business_id, payment_id, credit_transaction_id, allocated_amount, allocation_status, created_at |
| D-07 | financial_transactions | Transaksi keuangan umum: id, business_id, transaction_number, transaction_type, source_type, source_id, direction, amount, occurred_at, created_at |
| D-08 | account_transactions | Ledger pergerakan saldo akun: id, business_id, financial_account_id, financial_transaction_id, transaction_direction, amount, balance_after, occurred_at, created_at |
| D-09 | expense_categories | Kategori pengeluaran: id, business_id, category_code, category_name, description, is_active, created_at |
| D-10 | expenses | Pengeluaran usaha: id, business_id, expense_number, category_id, expense_description, expense_amount, expense_date, expense_status, created_by, approved_by, created_at, updated_at |
| D-11 | expense_payment_allocations | Alokasi pembayaran pengeluaran: id, business_id, expense_id, financial_transaction_id, financial_account_id, allocated_amount, allocated_at |
| D-12 | refunds | Refund: id, business_id, refund_number, original_payment_id, customer_id, refund_amount, refund_method_id, refund_account_id, refund_status, refund_reason, requested_by, approved_by, paid_at, created_at |
| D-13 | receivables | Piutang/tagihan: id, business_id, customer_id, order_id, receivable_number, original_amount, outstanding_amount, due_at, receivable_status, created_at, updated_at |
| D-14 | receivable_write_offs | Penghapusbukuan piutang: id, business_id, receivable_id, write_off_number, write_off_amount, write_off_reason, approved_by, written_off_at, created_at |
| D-15 | customer_deposits | Identitas saldo deposit: id, business_id, customer_id, deposit_number, deposit_status, created_at, updated_at |
| D-16 | customer_deposit_transactions | Ledger deposit: id, business_id, deposit_id, transaction_type, direction, amount, source_type, source_id, operation_id, reason, created_by, created_at |
| D-17 | customer_deposit_transfers | Transfer deposit: id, business_id, transfer_number, from_deposit_id, to_deposit_id, transfer_amount, transfer_status, transfer_reason, requested_by, approved_by, completed_at, created_at |
| D-18 | customer_credits | Identitas kredit/kelebihan bayar: id, business_id, customer_id, credit_number, credit_status, created_at, updated_at |
| D-19 | customer_credit_transactions | Ledger kredit: id, business_id, credit_id, transaction_type, direction, amount, source_type, source_id, operation_id, reason, created_by, created_at |
| D-20 | supplier_payments | Pembayaran pemasok: id, business_id, supplier_id, payment_number, financial_account_id, payment_amount, payment_status, payment_date, payment_reference, payment_notes, created_by, created_at |
| D-21 | account_transfers | Transfer antar akun: id, business_id, transfer_number, from_account_id, to_account_id, transfer_amount, transfer_fee, transfer_status, transfer_reference, transfer_reason, transferred_by, completed_at, created_at |

## Relasi

- payment_order_allocations → payments dan orders.
- payment_deposit_allocations → payments dan customer_deposit_transactions.
- payment_credit_allocations → payments dan customer_credit_transactions.
- account_transactions → financial_accounts dan financial_transactions.
- expenses → expense_categories; expense_payment_allocations → expenses, financial_transactions, financial_accounts.
- refunds → payments.
- receivables → customers dan orders; receivable_write_offs → receivables.
- customer_deposits → customers; customer_deposit_transactions dan customer_deposit_transfers → customer_deposits.
- customer_credits → customers; customer_credit_transactions → customer_credits.
- supplier_payments → suppliers (Domain F).
- account_transfers → financial_accounts.

## Aturan transaksi wajib

1. Pembayaran pesanan
   - Satu pesanan dapat menerima beberapa pembayaran.
   - Satu pembayaran dapat dialokasikan ke beberapa pesanan.
   - Pembayaran yang menunggu konfirmasi tidak boleh menambah saldo kas/bank.
   - Setiap alokasi harus dibatasi oleh nilai pembayaran dan sisa tagihan.
2. Kelebihan pembayaran
   - Tidak otomatis menjadi pendapatan.
   - Harus dialokasikan ke kredit/deposit atau dikembalikan sesuai keputusan yang tercatat.
3. Refund
   - Tidak boleh melebihi penerimaan asal yang masih dapat dikembalikan.
   - Dapat menggunakan metode pengembalian berbeda.
   - Memerlukan otorisasi dan histori.
4. Deposit dan kredit
   - Memiliki ledger terpisah.
   - Pemakaian saldo tidak menambah kas/bank.
   - Transfer antar pelanggan harus tercatat, atomik, dan memiliki otorisasi.
5. Piutang
   - Penghapusbukuan memerlukan persetujuan pemilik.
   - Pembayaran setelah write-off dapat dicatat sebagai pemulihan piutang.
6. Pengeluaran dan pemasok
   - Pengeluaran dicatat terpisah dari pembayaran keluar.
   - Pembayaran pemasok terhubung ke supplier Domain F dan pembelian; jangan mencampur kejadian penerimaan stok dengan arus kas.
7. Transfer akun
   - Transfer menghasilkan transaksi keluar dan masuk secara atomik.
   - Biaya transfer dicatat terpisah dari nominal pokok.
8. Idempotensi
   - Permintaan berulang tidak boleh membuat pembayaran, alokasi, refund, atau ledger ganda.
   - Kegagalan di tengah transaksi tidak boleh meninggalkan saldo setengah berubah.

## Constraint dan indeks yang tercatat

- financial_accounts UNIQUE (business_id, account_code).
- payment_methods UNIQUE (business_id, method_code).
- payments UNIQUE (business_id, payment_number) dan UNIQUE (business_id, idempotency_key); INDEX (business_id, payment_status, received_at).
- payment_order_allocations INDEX (business_id, order_id, allocation_status).
- payment_deposit_allocations INDEX (business_id, deposit_transaction_id).
- payment_credit_allocations INDEX (business_id, credit_transaction_id).
- financial_transactions UNIQUE (business_id, transaction_number); INDEX (business_id, occurred_at).
- account_transactions INDEX (business_id, financial_account_id, occurred_at).
- expenses UNIQUE (business_id, expense_number).
- refunds UNIQUE (business_id, refund_number); INDEX (business_id, original_payment_id, refund_status).
- receivables UNIQUE (business_id, receivable_number); INDEX (business_id, customer_id, receivable_status).
- customer_deposits UNIQUE (business_id, deposit_number).
- customer_deposit_transactions INDEX (business_id, deposit_id, created_at).
- customer_deposit_transfers UNIQUE (business_id, transfer_number).
- customer_credits UNIQUE (business_id, credit_number).
- customer_credit_transactions INDEX (business_id, credit_id, created_at).
- supplier_payments UNIQUE (business_id, payment_number).
- account_transfers UNIQUE (business_id, transfer_number).

## Kriteria penerimaan

- Satu order menerima beberapa pembayaran; satu pembayaran dapat dialokasikan ke beberapa order.
- Pembayaran tunai menghitung kembalian.
- Transfer/QRIS belum menambah saldo sebelum dikonfirmasi.
- Kelebihan pembayaran bukan pendapatan otomatis.
- Deposit dan kredit punya ledger terpisah; penggunaan keduanya tidak menambah kas/bank.
- Refund tidak melebihi penerimaan asal dan dapat memakai metode berbeda.
- Write-off piutang memerlukan persetujuan; pemulihan piutang dapat dicatat.
- Transfer akun menghasilkan transaksi debit/kredit secara atomik.
- Kegagalan transaksi tidak meninggalkan saldo parsial.
- Retry tidak menghasilkan pembayaran ganda.
- Semua transaksi dapat ditelusuri ke sumber.

## Temuan audit yang sudah tercatat pada sumber

Tiga area perlu audit lintas-domain sebelum DDL dibekukan: apakah payments menjadi wadah yang tepat untuk alokasi deposit/kredit non-tunai; integrasi supplier_payments dengan Domain F; dan pemetaan financial_transactions ke account_transactions. Status awal Domain D selesai sebagai spesifikasi fisik, belum DDL final.