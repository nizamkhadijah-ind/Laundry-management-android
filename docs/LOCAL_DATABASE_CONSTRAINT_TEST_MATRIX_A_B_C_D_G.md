# Matriks Uji Constraint Database Lokal A/B/C/D/G

**Status:** TEST SPECIFICATION — sebagian smoke test SQLite desktop PASS; Android/Room tests OPEN.

| Domain | Uji positif | Uji negatif wajib | Uji transaksi/konkurensi |
|---|---|---|---|
| A | Business + OWNER; permission; primary device; sesi ACTIVE | Menonaktifkan OWNER terakhir; dua primary device; dua sesi ACTIVE pada device sama; actor audit USER tidak aktif/salah tenant; UPDATE/DELETE audit | Create owner + business atomik; revoke session + audit atomik; process death saat onboarding |
| B | Customer normalized fields; service/variant/fee; order + item + snapshot; revision | Customer/order/service beda tenant; idempotency key sama/hash berbeda; nomor duplikat; enum/unit salah; total negatif; fee snapshot tidak cocok | Retry create order; G3 sequence tidak ganda; order/header/item/adjustment/revision rollback bersama; B14/B15 tidak over-allocate |
| C | Workflow version; snapshot C3; event tahap; QC attempt; task target; partial handover; rework satu sumber | C3 workflow-stage tidak cocok; task scope dengan 0/2 target; duplicate QC attempt; C15 dua sumber/kosong; handover kumulatif melebihi item; unpaid handover tanpa owner override | Stage + event atomik; QC fail → rework; partial → full handover; dua handover bersamaan tidak overshoot |
| D | Payment; D7/D8; D4; D5/D6 + D16/D19; transfer; refund; receivable/write-off; owner funding; cash count | D7 nol/dua sumber; source posting ganda; D8 salah akun/arah/nominal; D5/D6 mismatch; saldo D16/D19 negatif; reversal parsial/duplikat; transfer satu sisi; refund > net payment; D23 bukan PETTY_CASH | Retry payment; dua alokasi bersamaan; settlement multi-order; D17/D19A pair atomic; D21 dua posting; rollback antara D7 dan D8; full refund menandai payment/D7 reversed |
| G | Setting version; G3 sequence; receipt snapshot; reminder; consent; attachment checksum; backup FULL; restore; export | Sequence turun; receipt snapshot diubah; promosi tanpa consent; SAF URI/absolute path; checksum salah; backup FULL tanpa attachment ACTIVE; restore checksum salah; export complete tanpa file | Dua request nomor bersamaan; copy file gagal sebelum metadata; backup terhenti; restore gagal tidak boleh mengganti DB aktif; export retry tidak menggandakan file |

## Uji tenant-aware

Untuk setiap composite FK, siapkan dua business. Parent dibuat pada business A; insert child dengan business B dan ID parent A harus gagal. Uji juga update child untuk memindahkan business_id.

## Uji ledger Domain D

1. Payment PENDING tidak boleh mengubah saldo.
2. Konfirmasi hanya setelah tepat satu D7 dan posting D8 yang cocok tersedia.
3. D4/D5/D6 tidak boleh membuat posting kas kedua.
4. D4+D5+D6 satu payment tidak boleh melebihi net_received_amount.
5. D16/D19 OUT tidak boleh membuat saldo negatif.
6. Transfer customer/account harus memiliki pasangan OUT/IN identik dalam transaksi yang sama.
7. Refund REQUESTED/APPROVED tidak mengurangi kas; hanya PAID menghasilkan D7 OUT dan D8.
8. Full reversal deposit/kredit harus amount sama dan arah berlawanan; satu sumber maksimal satu reversal.
9. D22 CAPITAL_RETURN/OWNER_LOAN_REPAYMENT tidak boleh melampaui saldo agregat.
10. D23 snapshot harus cocok dengan saldo rekening; variance melalui D8A, bukan mengubah D8.

## Uji Android/Room yang wajib

Room schema validation v6–v10; upgrade fixture v5; process death/restart di tengah migration/transaksi; offline; storage hampir penuh; perangkat Android fisik; foreign_keys=1; foreign_key_check kosong; EXPLAIN QUERY PLAN untuk query DAO utama.

Jangan memberi TECH-VERIFY PASS hanya berdasarkan SQLite desktop.


## Addendum regression Domain D/G — 15 Desember 2026

Tambahan test wajib setelah koreksi rekonstruksi:

**Domain D**
- D3A/D3 idempotency: same key+same payload replay; same key+different payload conflict; malformed/non-lowercase hash ditolak.
- D4 unique payment/order, payer/debtor approval_required, requester active, owner-only approval, PENDING reservation, REJECTED/REVERSED release, reversal reason, approval history preservation, source/amount immutability.
- D4+D5+D6 aggregate under/at/over net_received_amount; over-allocation concurrent dan rollback.
- D16/D19 TOP_UP harus dari D3 CONFIRMED; D5/D6 exact one-to-one match; retry tidak membuat top-up ganda.
- D16/D19 TRANSFER harus tepat dua ledger entry OUT/IN yang sama nominal dan tenant; source/destination berbeda; transfer tidak membuat D7/D8.
- D17 harus menolak transfer_number duplikat per business dan idempotency_key duplikat; completion tanpa pasangan OUT/IN harus gagal; completion valid harus mempertahankan saldo source/destination dan header COMPLETED immutable.
- D17 transfer_number harus memakai G3 DEPOSIT_TRANSFER; uji allocator G3 + insert header dalam satu transaksi, rollback tidak boleh meninggalkan header atau mengonsumsi nomor committed; retry idempotent tidak mengonsumsi nomor baru.
- D16/D19 reversal penuh, satu kali, same ledger account, opposite direction; partial/duplicate/cross-account reversal ditolak.
- D7 tepat satu source, unique source dan idempotency, source/type/amount/direction match; D20 source non-NULL ditolak.
- D8 account, direction, amount, dan posting cardinality match D7; duplicate posting dan wrong account ditolak.
- D3 reversal setelah D12 PAID ditolak; D12 refund per payment/order dan per payment cap; refund dengan D4 allocation wajib order_id.
- D3A completion/cancel state, payment component terminal, confirmed component exists, full allocation, no pending approval; completed settlement immutable.
- D22 owner approval dan cap modal/pinjaman; D23 petty cash, zero variance, shortage/surplus, rejection, dan satu adjustment maksimum.

**Domain G**
- G1/G2 OWNER aktif, tenant-negative, canonical no-op, version consecutive, effective_from strictly increasing, G1/G2 pairing, append-only. Uji DAO transaction: insert G2 + update G1 atomik; rollback salah satu langkah tidak boleh meninggalkan current/history mismatch; direct write bypass harus ditolak oleh repository boundary.
- G4 OTHER ditolak; partial unique default active per type.
- G5 config/schema_version, version ordering, interval boundary, close effective_until tepat sekali, immutability.
- G6 template/type/time compatibility, ORDER_RECEIPT source B10, PAYMENT_RECEIPT hanya D3 CONFIRMED, snapshot immutability, duplicate number.
- G3 seluruh DEC-157 allowlist di fresh schema dan migration v13→v14; migration v7→v8 historical parity.
- G14 SAF URI, absolute path, traversal/dot path, Windows separator, URI scheme, whitespace tepi, separator ganda, uppercase/invalid checksum, missing file dan checksum mismatch.
- G21–G25 harus diuji terpisah sesuai DEC-164/165/166; keputusan backup sudah disahkan, tetapi trigger completeness bukan bukti implementasi enkripsi, retensi, atau restore aman. Uji AES-256-GCM/PBKDF2, password lintas perangkat, 7 backup otomatis, SAF manual, staging/safe swap, dan negative cases tetap REQUIRED/NOT RUN sampai ada bukti.

Seluruh case baru berstatus REQUIRED / NOT RUN sampai hasil eksekusi dan bukti CI dicatat. Uji Android fisik tetap gate terpisah.


Tambahan D3A/D16/D19: settlement cash-only, mixed cash+deposit/credit, serta deposit/credit-only harus dapat COMPLETED tanpa double-posting; D3A tidak boleh COMPLETED jika D3 masih PENDING, D4 approval masih PENDING, atau komponen CONFIRMED belum dialokasikan penuh. TOP_UP wajib punya settlement_id sama dengan D3 sumber dan tepat satu D5/D6; penggunaan saldo wajib settlement_id dan source order yang cocok. CANCELLED ditolak setelah ada ledger penggunaan deposit/kredit.
