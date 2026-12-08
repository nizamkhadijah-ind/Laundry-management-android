# Database Decision Register — A–H

Status: rekonstruksi; bukan DDL dan bukan bukti pengujian.
Baseline: 349d9e8e52cf3dd7e74f875495bcc137ca134321.

## 1. Kontrak database — tahap 20.11.9.14
- SQLite + Room untuk Android lokal (139 tabel desain).
- PostgreSQL untuk server (32 tabel desain) masih rekomendasi, DB-002 belum final.
- Tidak ada database bersama/FK lintas database.
- UUID primary key; UUID lokal tidak berubah saat sync.
- SQLite: uang INTEGER rupiah, berat INTEGER gram, waktu Unix epoch UTC ms, boolean INTEGER 0/1, snapshot JSON tervalidasi.
- PostgreSQL: uang/berat BIGINT, waktu TIMESTAMPTZ UTC, snapshot JSONB.
- Dilarang REAL/floating point untuk uang/berat.
- Composite FK (business_id, related_id) untuk relasi tenant yang relevan.
- Master yang telah digunakan diarsip/nonaktifkan; transaksi, ledger, audit tidak cascade-delete.
- CHECK/UNIQUE/partial index sesuai kebutuhan; kompatibilitas SQLite/PostgreSQL diperiksa terpisah.
- Operasi multi-tabel wajib atomik.
- Ledger append-only; koreksi dengan reversal yang merujuk transaksi asal, memiliki alasan, dan idempotent.
- Idempotency key memiliki cakupan unik eksplisit. Server: key+payload sama mengembalikan hasil lama; key sama dengan payload berbeda ditolak dan dicatat.
- Snapshot berversi, menyimpan nilai saat transaksi, tidak berubah saat master berubah.
- Room migration eksplisit, destructive migration dilarang; PostgreSQL migration versioned.
- Backup mencakup DB, metadata/file, manifest, hash, versi skema/aplikasi, dan informasi pemulihan.
- Sync memakai transactional outbox, operation ID stabil, exponential backoff+jitter; cursor maju setelah data tersimpan.
- Enkripsi DB lokal wajib sebagai target desain, teknologi belum dipilih. Attachment perlu keamanan terpisah.
- Query pagination, batch terbatas, hindari N+1/main-thread work; uji perangkat RAM 4 GB.

## 2. Inventaris
| Domain | Lokal | Server | Total |
|---|---:|---:|---:|
| A | 7 | 0 | 7 |
| B | 15 | 0 | 15 |
| C | 15 | 0 | 15 |
| D | 21 | 0 | 21 |
| E | 25 | 2 | 27 |
| F | 23 | 0 | 23 |
| G | 25 | 0 | 25 |
| H | 8 | 30 | 38 |
| Total | 139 | 32 | 171 |
Perubahan jumlah harus didukung kebutuhan struktural dan memperbarui inventory, ERD, physical specification, migration plan.

## 3. Data authority
- Pelanggan/pesanan/produksi: lokal.
- Penerimaan uang yang dicatat: lokal.
- Stok/movement: lokal.
- Poin pelanggan laundry: lokal.
- Kredit transaksi dan poin mitra parfum: server pusat.
- Paket/langganan/lisensi/entitlement/approval: server pusat.
- Cache lokal tidak boleh mengubah keputusan pusat.
- Operasi lokal yang belum di-ack server bukan approval.
- Server tidak menimpa transaksi lokal indiscriminately; operasi ekonomi harus deduplicated.

Konflik Domain E: inventory hanya menempatkan 2 tabel E di server (partner_program_rules, central_partner_rewards), tetapi authority kredit/poin mitra adalah server. Tabel lokal terkait harus jelas sebagai cache/projection/outbox/queue; rekonsiliasi inventory, ERD, physical spec diperlukan.

## 4. Konflik X01–X14 — tahap 20.11.9.26.15
| ID | Masalah | Ketentuan/status |
|---|---|---|
| X01 | Payment vs deposit/credit use | Penerimaan uang dipisah dari settlement saldo; aturan bisnis jelas, struktur fisik belum disetujui |
| X02 | Supplier payment ganda | Satu sumber mutasi kas; alokasi pembelian terpisah |
| X03 | Konversi unit stok | Base unit dan faktor rasional |
| X04 | Receipt historis | Snapshot dokumen |
| X05 | Komunikasi promosi ganda | Relasi ke communication log umum |
| X06 | Konsumsi kredit mitra | Satu konsumsi per pesanan sukses, idempotent |
| X07 | Poin ganda | Satu grant per pesanan dan program |
| X08 | Restore/sync | Operation ID dipertahankan |
| X09 | Polymorphic reference | Validasi tipe, keberadaan, tenant |
| X10 | Backup attachment | Manifest mengikat DB dan seluruh file |
| X11 | Cache lisensi | Cache bukan authority |
| X12 | Tenant isolation | Composite FK dan validasi tenant |
| X13 | Exchange kredit parfum | Aturan pusat dan anti-double-count; belum final |
| X14 | Pemakaian stok vs beban | Stock movement dan expense recognition terpisah |

## 5. Status SCH-01–SCH-12
| ID | Perubahan | Status |
|---|---|---|
| SCH-01 | Settlement dipisah dari penerimaan uang | Konsep diputuskan |
| SCH-02 | Tabel alokasi settlement khusus | Usulan, belum disetujui |
| SCH-03 | Faktor konversi satuan | Konsep diputuskan |
| SCH-04 | Snapshot unit/faktor konversi | Detail DDL belum ditentukan |
| SCH-05 | Snapshot receipt historis | Diputuskan |
| SCH-06 | Promosi terhubung communication log umum | Konsep diputuskan |
| SCH-07 | Whitelist source type polymorphic ref | Requirement diputuskan |
| SCH-08 | Backup manifest dan relasi file | Diputuskan |
| SCH-09 | Ekonomi exchange kredit parfum | Belum final |
| SCH-10 | Enkripsi DB lokal | Belum dipilih |
| SCH-11 | KDF password pemulihan | Belum dipilih |
| SCH-12 | Retensi | Belum diputuskan |

## 6. Domain D — settlement
### Aturan bisnis jelas
- payments hanya uang yang benar-benar diterima.
- Penggunaan deposit/kredit tidak menciptakan payment atau cash/bank receipt.
- Deposit dan kredit adalah saldo/kewajiban berbeda.
- Satu tagihan boleh dilunasi gabungan tunai, transfer, deposit, kredit.
- Pembayar dapat berbeda dari pelanggan/debitur.
- Payment method, receiving account, allocation adalah konsep berbeda.
- Refund tidak melebihi uang yang benar-benar diterima.
- Cash refund adalah arus kas keluar; konversi ke deposit/credit adalah perubahan kewajiban, bukan refund kas.
- Write-off bukan payment.
- Transfer deposit memerlukan otorisasi dan debit/kredit atomik.
- Supplier cash out dan purchase allocation tidak boleh menggandakan mutasi akun.

### Konflik fisik
ERD saat ini menggambarkan alokasi deposit/kredit melalui payments (misalnya payment_deposit_allocations/payment_credit_allocations), padahal payments harus murni penerimaan uang. Usulan relasi langsung order-to-deposit-use dan order-to-credit-use belum disetujui.

Rekomendasi sementara, bukan keputusan:
- Payment allocation menghubungkan penerimaan uang dengan tagihan.
- Deposit usage menghubungkan penggunaan deposit dengan tagihan dan ledger deposit.
- Credit usage menghubungkan penggunaan kredit dengan tagihan dan ledger kredit.
- Satu tindakan settlement campuran perlu identitas operasi bersama untuk audit/idempotensi.
- Jangan menetapkan nama tabel/kolom atau mengubah 21 tabel Domain D sebelum audit lengkap dan persetujuan.

Contoh: tagihan Rp100.000 dibayar Rp30.000 tunai + Rp20.000 transfer + Rp25.000 deposit + Rp25.000 credit. Hanya Rp50.000 adalah penerimaan uang; Rp25.000 mengurangi deposit dan Rp25.000 mengurangi credit.

Atomicity/concurrency: seluruh komponen satu tindakan harus konsisten; cegah saldo negatif dan double spend; retry harus idempotent; kegagalan parsial tidak boleh menandai order lunas keliru. Approval pusat yang pending tidak boleh dianggap approved.

## 7. DDL gate 0/10 — tahap 20.11.9.26.15
1. Inventaris dan split lokal/server konsisten.
2. PK/FK/tenant isolation lengkap.
3. Settlement cash/deposit/credit tanpa transaksi palsu.
4. Supplier payment tanpa duplikasi mutasi kas.
5. Konversi unit dan snapshot jelas.
6. Relasi promosi/communication tidak menduplikasi log.
7. Polymorphic references tervalidasi.
8. Backup/restore DB, file, manifest konsisten.
9. Klasifikasi MVP A–H direkonsiliasi.
10. Strategi migrasi/kompatibilitas jelas.
0/10 berarti gate belum lulus, bukan tidak ada keputusan bisnis.

## 8. Klasifikasi MVP belum final
Sebelumnya: A 7 core; B 15 core; C 10 core/5 later; D 9 core/11 later/1 roadmap; E 0 core/23 later/4 roadmap; F 5 core/16 later/2 roadmap. Domain G pernah 23 core/2 later, tetapi tahap rekonsiliasi menyebut 15 core/10 later belum final. H belum diputuskan. Total 69 core/95 later/7 roadmap bukan baseline final.

## 9. Checklist penerimaan 0/14 — tahap 20.11.9.14
Inventaris, UUID, tenant composite FK, tipe integer, constraints/index, ledger, idempotensi, snapshot, migrasi, backup, sync, keamanan, performa, MVP. Checklist adalah alat pelacakan, bukan bukti pengujian.

## 10. Batas register
Semua isi adalah rekonstruksi dari konteks tersedia. Jangan buat DDL produksi hanya dari register. Setiap keputusan baru catat sumber/tahap, status, dampak tabel/ERD/inventory/migration, dan persetujuan.