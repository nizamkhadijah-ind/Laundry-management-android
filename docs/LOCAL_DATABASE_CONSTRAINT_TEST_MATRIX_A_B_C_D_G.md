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
