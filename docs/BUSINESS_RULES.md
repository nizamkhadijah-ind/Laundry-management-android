# Business Rules — Laundry Management Android

**Status:** kompilasi aturan bisnis yang telah disepakati dalam pembahasan 5–8 Desember 2026.  
**Prinsip:** aturan ini mengikat implementasi; perubahan harus memiliki keputusan eksplisit, versi, dan audit.

## 1. Identitas, tenant, dan pelanggan

1. Setiap data operasional milik satu business dan wajib terisolasi menggunakan business scope.
2. Satu business memiliki satu identitas usaha/lisensi utama; pengguna/staf terkait ke business.
3. Nomor member tidak dibuat otomatis. Pelanggan boleh belum memiliki nomor member; hanya Owner aktif yang boleh menetapkan atau mengubah nomor yang unik dalam business. Staf hanya dapat melihat nomor dan tidak boleh menetapkan/mengubahnya. Penetapan/perubahan diaudit; QR/member digital ditunda. (DEC-139)
4. Nama dan nomor telepon pelanggan tidak unik; nomor telepon opsional.
5. Pelanggan tanpa membership tetap boleh bertransaksi.
6. Tidak ada penggabungan otomatis pelanggan duplikat. Penggabungan harus dikonfirmasi pemilik dan mempertahankan seluruh relasi historis.
7. Pelanggan dengan transaksi tidak dihapus; gunakan arsip/nonaktif.

## 2. Pesanan

1. Nomor pesanan unik per business, immutable, tidak pernah dipakai ulang. ID teknis UUID terpisah.
2. Satu pesanan dapat berisi beberapa item layanan.
3. Pesanan yang berhasil disimpan memiliki minimal satu item.
4. Simpan pesanan harus atomik dan idempotent. Retry dengan operation key sama dan payload sama menghasilkan satu pesanan; key sama dengan payload berbeda menjadi konflik.
5. Kredit mitra parfum dikonsumsi satu kali setelah pesanan baru berhasil disimpan, bukan saat form dibuka.
6. Pengelompokan pekerjaan produksi tidak membuat pesanan baru dan tidak mengonsumsi kredit tambahan.
7. Perubahan data pesanan setelah simpan wajib memiliki aktor, waktu, alasan, dan histori before/after.
8. Pembatalan pesanan tidak menghapus histori; dampak pembayaran/kredit/poin dilakukan melalui transaksi koreksi yang sah.

## 3. Kuantitas, berat, harga, dan diskon

1. Berat aktual disimpan terpisah dari berat yang ditagihkan.
2. Berat aktual tidak dibulatkan otomatis. Minimum berat/biaya dan aturan pembulatan hanya memengaruhi billable quantity.
3. Kuantitas/berat disimpan dengan presisi integer/unit dasar; konversi input dilakukan eksplisit. Semantik operasional M3: satu baris KG adalah satu batch timbang (quantity=1, actual_weight_grams wajib saat simpan); PCS/PAIR/ITEM menggunakan hitungan integer. Input kg maksimal tiga digit desimal untuk presisi 1 gram; detail DEC-129.
4. Layanan, varian, harga, estimasi, instruksi, biaya tambahan, dan aturan yang dipakai disnapshot pada order item.
5. Biaya tambahan dapat fixed, per unit, atau persentase dan hanya diterapkan bila kondisi terpenuhi.
6. Diskon nominal/persentase tunduk pada izin peran, alasan, batas, dan persetujuan pemilik bila diperlukan.
7. Nominal rupiah disimpan INTEGER. Perhitungan persentase memakai basis points/integer; hindari FLOAT.
8. Pembulatan item menggunakan standard half-up; total merupakan penjumlahan nilai baris yang telah dibulatkan.

**Kontrak implementasi M3:** aturan order, snapshot, kalkulasi, idempotency, revision, dan conditional partner-credit debit dirinci dalam `M3_BUSINESS_RULES_FUNCTIONAL_SPECIFICATION.md` dan `M3_TRANSACTION_CALCULATION_CONTRACT.md`; dokumen tersebut menjabarkan, bukan menggantikan, aturan kanonis ini.

## 4. Pengecualian dan pemeriksaan

1. Pemeriksaan noda, sobek, risiko luntur, isi kantong, instruksi, dan foto bersifat opsional sesuai SOP usaha.
2. Perubahan berat/jumlah, perubahan layanan, barang tertukar, noda/kerusakan, risiko luntur, pembatalan, dan insiden harus disertai alasan dan jejak.
3. Preferensi pelanggan/CRM tidak otomatis mengubah order tanpa konfirmasi staf.
4. Insiden tidak otomatis membuat refund atau mengubah status keuangan. Dampak finansial harus melalui transaksi keuangan terpisah.

## 5. Produksi dan QC

1. Workflow/stage yang dipakai order disnapshot; perubahan master hanya berlaku bagi order baru.
2. Setiap transisi tahap mencatat event dan aktor.
3. QC dapat dilakukan per item/baris layanan.
4. QC gagal mengembalikan pekerjaan ke tahap relevan dan mencatat temuan serta tindakan ulang.
5. Rework tidak menciptakan order atau konsumsi kredit baru.
6. Untuk M4 dan initial MVP, hanya preset workflow Medium yang tersedia. Preset Simple dan Detailed ditunda ke milestone workflow lanjutan; keduanya tidak boleh di-seed, ditampilkan, atau dipilih pada M4. (DEC-153)
7. Perubahan workflow harus berversi dan tidak mengubah snapshot order lama.

## 6. Serah-terima dan poin

1. Pengambilan sebagian hanya jika konfigurasi usaha mengizinkan.
2. Setiap handover mencatat order, item/kuantitas, waktu, staf, dan penerima bila diketahui.
3. Kuantitas kumulatif yang diserahkan tidak boleh melebihi kuantitas order.
4. Order belum selesai/full handed-over sampai seluruh item wajib diserahkan.
5. Default: pembayaran lunas sebelum handover. Pemilik atau staf yang memiliki izin khusus dapat mengizinkan handover belum lunas; alasan/aktor dicatat.
6. Pada milestone loyalty Domain E mendatang, poin pelanggan dan poin mitra hanya dapat diberikan setelah seluruh pesanan diserahterimakan.
7. Jika program tersebut kelak diaktifkan, poin diberikan satu kali per order berdasarkan nilai eligible dan aturan yang disnapshot.
8. Order batal atau belum full handover tidak memperoleh poin.
9. Proses pemberian poin kelak harus idempotent agar event handover berulang tidak menggandakan poin. Earning dan redemption tidak aktif pada rilis MVP awal sesuai DEC-147.

## 7. Pembayaran dan penerimaan kas

1. Metode pembayaran dapat ditambah/dinonaktifkan oleh pemilik; metode bawaan dapat mencakup tunai, transfer, QRIS, e-wallet, kartu debit/kredit, dan metode lain. Integrasi API otomatis bukan syarat MVP.
2. Metode pembayaran, rekening penerima, payment record, financial transaction, dan account posting adalah konsep terpisah.
3. Pada M5-A, satu `payment_settlements` hanya boleh mencakup satu order dan satu debitur/customer pemilik tagihan. Settlement menjadi header satu proses pembayaran; satu atau beberapa komponen `payments` di bawahnya masing-masing mewakili uang yang benar-benar diterima. Setiap `payments.settlement_id` wajib terisi; pembayaran campuran dibuat sebagai beberapa komponen dengan metode masing-masing. Settlement lintas order dan/atau lintas pelanggan, termasuk payer pihak ketiga dan approval cross-customer, ditunda ke M5-B dan tidak boleh diaktifkan atau diasumsikan pada M5-A.
4. M5-A mendukung DP, pembayaran parsial, pelunasan, dan pembayaran piutang untuk satu order dalam satu settlement. Alokasi satu proses pembayaran ke banyak order baru termasuk M5-B.
5. Pada M5-A, satu settlement hanya menyelesaikan kewajiban satu debtor/customer untuk satu order. Identitas payer boleh dicatat terpisah sebagai snapshot, tetapi skenario payer pihak ketiga lintas customer dan alokasi lintas debtor merupakan scope M5-B; jangan mengaktifkannya pada M5-A.
6. Konfirmasi pembayaran non-tunai memerlukan verifikasi. Transfer/QRIS yang belum diverifikasi bukan penerimaan final.
7. Tunai mencatat uang diterima dan kembalian. Non-tunai tidak memiliki kembalian.
8. `payments` mencatat uang yang benar-benar diterima, bukan wadah umum untuk penggunaan deposit/saldo titipan/kredit. `payer_customer_id` boleh NULL; identitas pembayar tetap dibedakan dari pemilik tagihan melalui payer snapshot dan relasi customer bila tersedia.
9. Deposit sukarela dan saldo titipan dari kelebihan pembayaran adalah dua kewajiban/saldo tersimpan yang berbeda; keduanya memiliki ledger terpisah dan tidak kedaluwarsa otomatis. Penggunaan saldo deposit/kredit yang sudah ada dapat dikelompokkan pada settlement melalui `settlement_id` nullable pada ledger terkait; penggunaan saldo bukan penerimaan kas baru dan tidak membuat `payments` atau `financial_transactions` baru.
10. Kelebihan pembayaran tidak boleh diam-diam menjadi pendapatan; pemilik dapat mengembalikan atau menyimpannya sebagai saldo titipan. Pilihan dan transaksi harus tercatat.
11. Deposit dan saldo titipan dapat digunakan untuk membayar satu atau beberapa pesanan; pemakaian bukan penerimaan kas baru.
12. Refund penuh/sebagian tidak boleh melebihi uang yang benar-benar diterima. Metode refund boleh berbeda dari metode penerimaan; keduanya harus dicatat.
13. Pengembalian uang tunai adalah cash outflow; konversi ke deposit/saldo titipan adalah perubahan liabilitas, bukan cash refund.
14. Transfer deposit maupun saldo kredit antar pelanggan memerlukan persetujuan owner, identitas asal/penerima, alasan, serta debit/kredit atomik. `customer_deposit_transfers` menjadi header transfer deposit dan `customer_deposit_transactions.deposit_transfer_id` menghubungkan tepat dua mutasi ledger OUT/IN bernominal identik. `customer_credit_transfers` dan `customer_credit_transactions.credit_transfer_id` menerapkan pola yang sama untuk kredit; transfer kredit wajib disetujui owner sebelum COMPLETED. Header dan kedua mutasi harus dibuat dalam satu transaksi atomik, retry tidak boleh menggandakan mutasi, saldo asal tidak boleh negatif, dan histori dikoreksi melalui reversal. Saldo sengketa/blokir tidak dapat dipindahkan.
15. Pembayaran pihak ketiga tidak memindahkan kewajiban dari pelanggan pemilik tagihan; identitas pembayar dan pemilik tagihan tetap terpisah.
16. Piutang dapat dibayar sebagian/lunas dan memiliki batas kredit per pelanggan melalui `customers.credit_limit_amount` (INTEGER rupiah): `0` berarti pelanggan tidak memiliki fasilitas kredit, nilai positif adalah batas maksimum, dan `NULL` berarti tanpa batas. Default `0`; jangan menafsirkan nol sebagai tanpa batas. Sistem memberi peringatan saat mendekati batas. Pelampauan ditolak secara default; pengecualian hanya melalui persetujuan owner yang tercatat dan divalidasi atomik. Perubahan limit wajib mencatat nilai sebelum/sesudah, aktor, waktu, dan alasan pada `audit_logs`.
17. Jatuh tempo dapat ditentukan per pesanan dengan pilihan cepat 7, 14, 30 hari atau tanggal khusus. Piutang terlambat ditandai otomatis; pengingat dapat dikonfigurasi dan berhenti saat lunas. Perubahan jatuh tempo memerlukan alasan dan audit.
18. Write-off piutang hanya disetujui owner, wajib alasan, dicatat sebagai kerugian bukan pembayaran, dan tidak menghapus histori. Pembayaran setelah write-off dicatat sebagai penerimaan baru yang tertaut ke piutang lama.

## 8. Ledger keuangan dan akun

1. Financial transaction mencatat kejadian finansial; account transaction mencatat posting aktual pada akun kas/bank/e-wallet.
2. Setiap `financial_transactions` harus memiliki tepat satu sumber yang sah dari tujuh FK: `payment_id`, `expense_payment_allocation_id`, `refund_id`, `supplier_payment_id`, `account_transfer_id`, `account_adjustment_id`, atau `owner_funding_transaction_id`; CHECK dan unique partial index harus menegakkan eksklusivitas serta mencegah posting ganda.
3. Satu kejadian uang tidak boleh menghasilkan posting akun ganda.
4. Account transfer menghasilkan pasangan posting OUT dan IN yang seimbang dalam satu transaksi atomik.
5. Expense dan expense payment adalah entitas berbeda; biaya pengeluaran tidak otomatis berarti uang sudah dibayar.
6. Pengeluaran operasional, pembayaran pengeluaran, transfer antarakun, setoran tunai ke bank, dan penarikan tunai dari bank dicatat sebagai kejadian yang tepat; transfer bukan pendapatan atau biaya.
7. `supplier_payments` mencatat uang keluar aktual ke pemasok; `inventory_purchase_payments` hanya mengalokasikan pembayaran ke dokumen pembelian.
8. Tidak boleh ada dua account movement untuk satu supplier payment.
9. Pemilik dapat mengelola beberapa akun kas/bank/e-wallet dan akun penerimaan lain, mencatat saldo awal, dan menonaktifkan akun yang tidak digunakan. Akun yang sudah memiliki transaksi dinonaktifkan, bukan dihapus.
10. Saldo akun/deposit/saldo titipan/piutang merupakan proyeksi ledger. Dilarang edit saldo langsung.
11. Koreksi dilakukan dengan reversal/adjustment yang memiliki referensi ke transaksi asal, alasan, aktor, waktu, dan audit. Koreksi saldo rekening menggunakan `account_adjustments` sebagai sumber transaksi eksplisit dengan pemohon, alasan, dan persetujuan owner sebelum POSTED; adjustment yang disetujui menghasilkan satu `financial_transactions` melalui `account_adjustment_id` dan satu posting rekening. Tidak boleh mengedit posting lama.
12. Semua posting, alokasi, transfer, dan perubahan status yang saling bergantung harus atomik dan idempotent.

13. Kas kecil direpresentasikan sebagai `financial_accounts` dengan `account_type=PETTY_CASH`; pengisian ulang dari kas utama/rekening adalah transfer internal melalui `account_transfers`, bukan pendapatan.
14. Pengeluaran kas kecil tetap menggunakan pencatatan pengeluaran yang sama; jangan membuat ledger pengeluaran kedua khusus kas kecil.
15. Saldo kas kecil berasal dari ledger. Pemeriksaan fisik mencatat saldo terhitung, saldo fisik, selisih, alasan, aktor, waktu, dan bukti bila ada.
16. Selisih kas kecil tidak boleh mengedit saldo atau posting lama; koreksi harus menjadi transaksi adjustment/reversal yang dapat ditelusuri.
17. Setoran modal pemilik dan tambahan modal menambah ekuitas, bukan pendapatan usaha.
18. Penarikan pribadi (prive) dan pengembalian modal mengurangi ekuitas; keduanya bukan biaya operasional.
19. Pinjaman pemilik kepada usaha menambah kewajiban usaha, bukan modal atau pendapatan. Pembayaran kembali pinjaman mengurangi kewajiban, bukan biaya operasional.
20. Setoran modal, prive, pengembalian modal, pinjaman pemilik, dan pembayaran kembali pinjaman harus memiliki akun sumber/tujuan, nominal, tanggal, aktor, alasan/keterangan, referensi bukti, dan jejak audit.
21. Seluruh kejadian pemilik/kas kecil yang memengaruhi uang harus diposting atomik ke ledger akun. Kegagalan salah satu bagian harus membatalkan seluruh rangkaian; saldo tidak boleh diedit langsung.


## 9. Kredit mitra parfum

1. Kredit berasal dari pembelian parfum berdasarkan aturan pusat yang berlaku.
2. Kredit disimpan per lot; tiap lot memiliki tanggal kedaluwarsa 12 bulan sesuai kebijakan yang dibahas.
3. Konsumsi kredit mengikuti FEFO.
4. Satu order baru yang berhasil disimpan mengonsumsi tepat satu kredit utuh dari satu lot eligible pertama menurut FEFO; satu order menghasilkan tepat satu E14 USE dan satu E15 allocation (DEC-133). Kredit tidak dibagi lintas lot karena satuan kredit MVP adalah INTEGER utuh.
5. Pemakaian harus memiliki unique/idempotent reference ke order agar tidak double-consume.
6. Pengembalian kredit tidak boleh mengedit saldo/lot secara langsung.
7. Pengembalian memerlukan alasan, permintaan, persetujuan pusat, dan transaksi reversal/credit adjustment tercatat.
8. Permintaan reversal/credit adjustment atau operasi lain yang memerlukan persetujuan pusat dapat masuk approval queue lokal saat offline dan berstatus pending sampai keputusan pusat diterima. Ketentuan ini tidak menunda order create: order offline tetap dapat dibuat jika signed H2 license cache masih valid menurut DEC-132, E12 rule cache berlaku, dan lot E13 lokal belum kedaluwarsa (DEC-130).
9. Kredit habis hanya mengunci pembuatan order baru; fitur lain dan data tetap dapat diakses selama grace period yang dapat dikonfigurasi (rancangan awal 30 hari).
10. Setelah grace period, fitur mitra dapat dibatasi; data tetap dapat diekspor dan dibackup.
11. Kelebihan kredit dapat direncanakan untuk ditukar parfum, namun rasio, batas, serta pencegahan double reward belum final.

## 10. Loyalitas pelanggan dan reward

1. Loyalty pelanggan laundry terpisah dari loyalty mitra parfum.
2. Keikutsertaan membership pelanggan bersifat opt-in; persetujuan pemasaran terpisah.
3. Program, tier, kriteria, reward, masa berlaku, dan aturan perhitungan harus memiliki versi.
4. Pada milestone loyalty Domain E mendatang, poin pelanggan dapat diperoleh setelah full handover, sekali per order, sesuai eligible value; fitur ini ditunda dari rilis MVP awal oleh DEC-147.
5. Reward redemption melalui status/approval; poin hanya didebit setelah disetujui.
6. Penolakan tidak mengurangi poin. Pembatalan setelah debit memerlukan reversal ledger.
7. Lot poin dan transaksi poin disimpan agar expiry dan sumber poin dapat ditelusuri.

## 11. Promosi dan komunikasi

1. Audience kampanye disnapshot ketika kampanye disiapkan/dijalankan.
2. Segmen pelanggan boleh tumpang tindih.
3. Perubahan rule segment tidak mengubah audience campaign lama.
4. Status campaign: Draft, Scheduled, Active, Ended, Cancelled.
5. WhatsApp manual: staf meninjau, membuka aplikasi, mengirim, lalu mengonfirmasi status. Membuka WhatsApp bukan bukti terkirim.
6. Log komunikasi utama disimpan satu kali; tabel promosi hanya menghubungkan campaign dengan communication log.
7. Lacak audience, confirmed sent, penggunaan, konversi, biaya diskon/reward.

## 12. Persediaan, pembelian, dan aset

1. Inventory movements adalah sumber kebenaran stok; jangan edit saldo stok langsung.
2. Dokumen pembelian tidak menambah stok.
3. Hanya receipt/penerimaan barang yang valid dan diposting yang menambah stok.
4. Penerimaan parsial diperbolehkan dan setiap penerimaan memiliki detail item/kuantitas.
5. Barang rusak/selisih harus dicatat sebagai kejadian/adjustment dan dapat ditelusuri.
6. Stocktake menghasilkan adjustment/movement; bukan edit angka stok.
7. Penggunaan stok dicatat sebagai usage dan item, dengan alokasi batch bila batch tracking digunakan.
8. Rasio satuan beli/pakai harus integer dan disnapshot; tabel konversi khusus belum disetujui.
9. Valuasi FIFO versus weighted average belum diputuskan.
10. Tidak ada auto-consumption chemical per kg sebelum data aktual memadai.
11. Aset bisnis terpisah dari stok barang. Depresiasi ditunda.

## 13. Paket, lisensi, dan registrasi

1. Paket/add-on menentukan entitlement; nama/harga/fitur paket belum final.
2. Trial dapat dikonfigurasi pusat: durasi, fitur, batas perangkat/staf, perpanjangan, konversi.
3. Akhir langganan dapat membatasi order baru atau fitur berbayar, tetapi tidak menghapus histori/data dan tidak memblokir backup/export.
4. Registrasi lokal, registrasi pusat, dan aktivasi lisensi adalah proses terpisah.
5. Registrasi offline diantrikan; hak akses pusat tidak aktif sebelum validasi.
6. Perubahan nomor telepon pemilik harus diverifikasi.
7. Pusat adalah sumber kebenaran untuk subscription, entitlement, license, dan approval.
8. Satu business memiliki lisensi utama; perangkat/staf mengikuti binding dan entitlement pusat.
9. Untuk pembuatan order, H2 license_cache lokal harus ACTIVE, signature ECDSA P-256/SHA-256 valid menggunakan pinned key yang cocok dengan signing_key_id, business dan license_version cocok, serta last_validated_at tersedia. Snapshot entitlement schema v1 wajib memuat order_create.enabled=true dan order_create.mode UNLIMITED atau PARTNER_CREDIT. Offline validity berakhir pada batas yang lebih dahulu antara valid_until (bila ada) dan last_validated_at + 30 hari. Jika cache hilang, signature tidak valid, versi mundur, fitur disabled/unknown, atau melewati batas, order baru ditolak; data, backup, dan export tetap dapat diakses (DEC-132).
9. Pengumuman wajib acknowledgement tidak boleh menyebabkan blanket app lock.
10. Update aplikasi harus memiliki changelog dan migrasi aman.

## 14. Offline, sinkronisasi, dan konflik

1. Operasi lokal diberi operation ID stabil dan unik.
2. Operation ID sama + payload sama = deduplikasi; ID sama + payload berbeda = konflik.
3. Approval yang dibuat offline tetap pending sampai keputusan server diterima.
4. Konflik ledger/kredit/poin tidak boleh diselesaikan dengan last-write-wins.
5. Sync cursor hanya menunjukkan posisi sinkronisasi, bukan bukti semua operasi sukses.
6. Restore mempertahankan operation IDs dan tidak me-replay operasi yang sudah diterima server.
7. Local cache tidak menjadi sumber kebenaran saldo kredit/poin atau lisensi pusat.

## 15. Audit, keamanan, dan privasi

1. Perubahan penting mencatat aktor, waktu, alasan, sumber, dan nilai sebelum/sesudah.
2. Audit log bersifat append-only dan tidak menyimpan password, OTP, token, atau secret.
3. Tenant isolation wajib pada query dan relasi data.
4. Data pelanggan tidak digabung otomatis dan tidak dihapus bila memiliki histori.
5. Backup harus meliputi database dan file pendukung, manifest, checksum, serta enkripsi.
6. Restore dilakukan preflight, staging, dan atomic swap.
7. Recovery password tidak disimpan plaintext; kehilangan password berarti backup terenkripsi tidak dapat dipulihkan.
8. Rooted/patched device memiliki risiko yang perlu dinyatakan; tidak ada klaim proteksi absolut.

## 16. Pembulatan, tipe data, dan konsistensi

- ID: UUID.
- Uang: integer rupiah.
- Berat: integer gram setelah konversi input presisi.
- Volume: integer ml.
- Persentase: basis points/integer.
- Timestamp penyimpanan: UTC Unix milliseconds.
- Status: string tervalidasi/enum domain.
- SQLite boolean: integer 0/1.
- Nilai uang tidak boleh disimpan FLOAT/REAL.
- Pembulatan item: standard half-up; total = jumlah line total yang telah dibulatkan.
- Operasi keuangan/stok/credit/point harus transaksional, atomik, dan idempotent.

## 17. Keputusan terbuka yang tidak boleh ditebak

- Rasio dan batas penukaran kredit mitra menjadi parfum serta anti-double-counting.
- Paket final, nama, harga, feature entitlement, batas perangkat/staf.
- Default production preset dan seluruh transisi workflow.
- FIFO versus weighted average inventory valuation.
- Konversi satuan dan apakah memerlukan tabel khusus.
- Detail implementasi dan constraint settlement lintas order/customer serta alokasi pembayaran/deposit/kredit tetap memerlukan verifikasi teknis terhadap ERD dan Data Dictionary; keputusan konseptual header `payment_settlements`, komponen `payments`, dan tabel alokasi terpisah sudah ditetapkan.
- Aturan retensi data.
- Pilihan enkripsi Room/SQLite dan parameter KDF setelah uji perangkat.
- Klasifikasi MVP final per tabel terutama Domain E/F/H.
- Detail kolom/FK/nullable/index/check dan ON DELETE per tabel yang belum direkonsiliasi.

Perubahan pada aturan terbuka memerlukan keputusan eksplisit; jangan mengisi nilai default berdasarkan asumsi developer.


## R-FIN-07 — kas kecil dan transaksi pemilik (DEC-083/084)

### Kas kecil
1. Kas kecil adalah akun `financial_accounts` bertipe `PETTY_CASH`, bukan ledger terpisah.
2. Pengisian ulang dari kas utama/rekening adalah `account_transfers` internal, bukan pendapatan.
3. Pengeluaran dicatat melalui `expenses` dan `expense_payment_allocations` yang sama dengan pengeluaran lain; tidak membuat ledger kas kecil kedua.
4. Setiap pemeriksaan fisik disimpan di D23 `cash_counts`, termasuk saat tidak ada selisih. Saldo ledger dan hasil fisik disimpan sebagai snapshot konsisten; variance dihitung sistem.
5. Variance nol tidak membuat posting. Variance nonnol wajib alasan dan persetujuan owner; surplus menghasilkan adjustment IN, shortage menghasilkan adjustment OUT. Adjustment wajib berkategori `CASH_VARIANCE` pada `adjustment_category`. Satu adjustment tertaut dibuat atomik. Penolakan tidak mengubah saldo.
6. Cash count bukan sumber `financial_transactions`; sumber posting adalah `account_adjustments`. Histori count/adjustment POSTED tidak diedit/dihapus; koreksi melalui count baru dan reversal.

### Transaksi modal dan pemilik
1. D22 `owner_funding_transactions` mencatat lima tipe: `CAPITAL_CONTRIBUTION`, `CAPITAL_RETURN`, `OWNER_DRAWING`, `OWNER_LOAN_RECEIVED`, dan `OWNER_LOAN_REPAYMENT`.
2. Arah kas: kontribusi modal dan pinjaman diterima = IN; pengembalian modal, prive, dan repayment = OUT.
3. Kontribusi/tambahan modal menambah ekuitas, bukan pendapatan. Pengembalian modal dan prive mengurangi ekuitas, bukan biaya operasional.
4. Pinjaman pemilik yang diterima menambah kewajiban, bukan modal/pendapatan. Pembayaran kembali mengurangi kewajiban, bukan biaya.
5. Owner approval wajib sebelum POSTED. Hanya POSTED menghasilkan tepat satu `financial_transactions` melalui `owner_funding_transaction_id` dan satu `account_transactions` dalam transaksi atomik/idempotent.
6. Outflow tidak boleh membuat saldo akun negatif. Repayment tidak boleh melebihi saldo pinjaman pemilik yang masih terutang; capital return tidak boleh melebihi kontribusi modal bersih yang tersedia.
7. Semua tipe wajib memiliki nominal positif, tanggal, akun, owner, aktor, keterangan/alasan, bukti bila ada, idempotency key, dan audit. Histori POSTED append-only; koreksi melalui reversal tertaut.

### Sumber finansial dan larangan double posting
R-FIN-07 menambahkan `owner_funding_transaction_id` sebagai FK sumber ketujuh pada `financial_transactions`. Tepat satu dari tujuh source FK boleh terisi; setiap source hanya boleh menghasilkan satu financial transaction sah. D23 cash count tidak menjadi source FK kedelapan. Seluruh posting, approval, perubahan status, dan ledger yang saling terkait wajib atomik/idempotent.


## Produksi dan penyerahan — keputusan MVP (DEC-092/DEC-093)

1. Preset workflow produksi default adalah **Medium**: Diterima → Penyortiran → Pencucian → Pengeringan → Finishing → QC → Siap diambil → Diserahkan.
2. Owner dapat mengaktifkan/menonaktifkan tahap yang disediakan. Editor workflow bebas (membuat tahap arbitrer atau menyusun ulang workflow dari nol) bukan bagian MVP.
3. Workflow dan daftar tahap yang berlaku disalin sebagai snapshot ke order/item saat order dibuat. Perubahan konfigurasi tidak mengubah workflow historis order yang sudah ada.
4. Partial handover nonaktif secara default dan hanya dapat diaktifkan Owner pada pengaturan usaha.
5. Jika partial handover nonaktif, order tidak boleh diserahkan sebagian. Jika aktif, setiap penyerahan harus mencatat item dan kuantitas secara eksplisit; kuantitas kumulatif tidak boleh melampaui kuantitas order. Penyerahan berulang harus idempotent dan status order dihitung konsisten dari total kuantitas yang telah diserahkan.
6. Pengaturan workflow dan partial handover berlaku untuk order baru/aksi berikutnya; perubahan pengaturan tidak boleh menulis ulang snapshot atau histori order lama.

Sumber keputusan: DEC-092 dan DEC-093, persetujuan pengguna 10 Desember 2026.


## Addendum scope loyalty — DEC-147/148 (14 Desember 2026)

Aturan earning poin pelanggan/mitra dan redemption pada bagian sebelumnya merupakan target kapabilitas jangka panjang. DEC-147 menunda customer/partner earning dan redemption ke milestone Domain E setelah MVP awal; DEC-148 menunda point earning dari credit-to-perfume exchange. Pada rilis MVP awal tidak ada grant poin atau redemption. Domain C hanya menyimpan fakta full handover yang durable; Domain E mendatang harus menetapkan formula, eligibility, expiry, approval, reversal, dan idempotency sebelum mengaktifkan ledger poin.


## Addendum aturan bisnis Keuangan M5 — 15 Desember 2026 (DEC-157–162)

### Pembayaran M5-A
1. Metode pembayaran dikelola Owner; metode nonaktif tidak dapat dipakai untuk transaksi baru.
2. Setiap penerimaan uang harus menunjuk satu akun keuangan usaha yang aktif. Sistem menyediakan akun CASH utama dan metode CASH default agar transaksi lokal dapat dimulai.
3. Pembayaran tunai mencatat nominal diterima, kembalian, dan nilai bersih. Kembalian tidak dihitung sebagai uang masuk.
4. Pembayaran transfer/QRIS/non-tunai berstatus PENDING sampai diverifikasi manual oleh pengguna dengan permission yang sesuai. PENDING/REJECTED tidak dianggap pembayaran sah dan tidak menambah saldo atau status lunas.
5. Pembayaran yang dikonfirmasi dicatat satu kali ke ledger rekening. Alokasi ke pesanan tidak membuat penerimaan uang kedua.
6. DP, pembayaran sebagian, cicilan, dan pelunasan dapat dilakukan melalui satu atau beberapa metode. Settlement mengelompokkan satu proses; setiap komponen metode tetap memiliki identitas pembayaran sendiri.
7. M5-A membatasi satu settlement pada satu order/debitur. Pembayaran lintas order/customer dan payer pihak ketiga penuh mengikuti M5-B. Penggunaan deposit/saldo titipan/kredit mengikuti M5-C.
8. B10.payment_status hanya dihitung Domain D dari alokasi D4 CONFIRMED dan refund D12 PAID sesuai DEC-149. Domain C hanya membaca status tersebut untuk payment gate.
9. Saldo rekening tidak boleh diedit langsung. Saldo dihitung dari opening balance immutable dan posting ledger yang efektif. Koreksi wajib memakai reversal/adjustment dengan alasan dan audit.
10. Reversal administratif bukan refund uang. Pengembalian uang aktual hanya melalui transaksi refund yang tercatat dan dibayar.

### Nota M5-A
1. Nota order adalah snapshot informasi pesanan dan bukan bukti penerimaan uang.
2. Nota pembayaran hanya diterbitkan untuk komponen pembayaran yang sudah CONFIRMED.
3. Setiap nota menyimpan source dan versi template yang dipakai. Perubahan template hanya memengaruhi nota baru.
4. Nota lama tidak boleh berubah. Reprint, PDF, WhatsApp, dan printer Bluetooth harus menggunakan snapshot yang sama.
5. Membuka WhatsApp intent tidak membuktikan pesan terkirim. Kegagalan render, share, atau print tidak boleh mengulang transaksi keuangan.

### Batas M5-B/C/D
- M5-B tetap bagian Keuangan MVP: settlement multi-order/customer, payer pihak ketiga, dan approval lintas pelanggan.
- M5-C tetap bagian Keuangan MVP: piutang, deposit, saldo titipan, kredit, refund, dan transfer saldo pelanggan.
- M5-D tetap bagian Keuangan MVP: multi-akun, expense, transfer rekening, adjustment, modal/pinjaman pemilik, dan kas kecil.
- Pembagian milestone mengatur urutan implementasi, bukan penghapusan atau pemindahan scope keluar MVP.


## Pendaftaran Tenant dan Entitlement Komersial — DEC-167

**Spesifikasi wire QR Response yang mengikat:** [QR_RESPONSE_CONTRACT_LAUNDRY.md](QR_RESPONSE_CONTRACT_LAUNDRY.md). Dokumen tersebut menetapkan envelope `SBQR-RES|v1|`, claims H2 schema v2, JCS, ECDSA P-256/SHA-256 DER, seluruh binding tenant/device/request/challenge, dan batas ukuran. Ketentuan ini berlaku khusus Laundry dan tidak mengubah kontrak POS Parfum.

1. Pendaftaran tenant dimulai oleh pemilik di Zamira Wash; pendaftaran lokal menghasilkan status pending, bukan aktivasi otomatis.
2. Zamira membuat UUID tenant_id lokal yang stabil dan menyimpannya sebagai businesses.id. Nilai ini tidak boleh diganti saat retry atau pembaruan profil.
3. QR Request sekurang-kurangnya mengikat product_id, tenant_id (nilai businesses.id yang sama), device_id, request_id unik, challenge acak, protocol_version, dan expiry.
   - Envelope final: `SBQR-REQ|v1|<base64url-payload-tanpa-padding>`.
   - Payload ordered length-prefixed UTF-8, pola `<keyByteLength>:<key>=<valueByteLength>:<value>\n`, byte length dihitung dari UTF-8.
   - Urutan field: `schema_version`, `request_id`, `challenge_id`, `issued_at`, `expires_at`, `product_id`, `tenant_id`, `device_id`, `device_fingerprint`, `request_type`, `current_sequence`.
   - UUID request_id; challenge 32 byte SecureRandom; Base64URL tanpa padding; TTL maksimum 600.000 ms.
   - QR Request tidak ditandatangani; wajib validasi ukuran, schema, waktu, challenge, product/tenant/device binding, replay, dan idempotency. QR Response wajib ECDSA P-256/SHA-256.
4. Admin App tidak membuat tenant_id pengganti; Admin App membuat centralBusinessId internal terpisah. Untuk Laundry, centralBusinessId wajib dibawa sebagai claim bertanda tangan dalam QR Response bersama tenant_id produk yang sama. Zamira menyimpan centralBusinessId pada businesses.central_business_id hanya setelah signature dan seluruh binding tervalidasi; businesses.id tidak ditimpa.
5. Hanya Platform Administrator App yang berwenang memvalidasi permintaan, mendaftarkan/menyetujui tenant, menetapkan model komersial/entitlement, dan menerbitkan QR Response/lisensi bertanda tangan ECDSA P-256/SHA-256.
6. Zamira Wash wajib memverifikasi signature, key ID, product/tenant/device binding, request/challenge, entitlement, expiry, dan replay sebelum mengaktifkan tenant. Kegagalan validasi tidak boleh mengubah lisensi sah yang tersimpan.
7. Private signing key tidak boleh berada pada Zamira Wash atau repository; aplikasi produk hanya memegang public key tepercaya.
8. Kedua model memperoleh demo 14 hari dengan akses Premium. Sesudah demo, laundry umum menggunakan subscription; laundry parfum menggunakan partner credit per order sesuai lot/FEFO.
9. Subscription dan partner credit adalah entitlement berbeda. Subscription tidak mengurangi partner credit per order; partner credit tidak boleh diperlakukan sebagai masa langganan atau uang pelanggan.
10. Grace period 30 hari hanya berlaku setelah langganan berbayar laundry umum berakhir; berakhirnya demo 14 hari bukan pemicu grace period. Laundry parfum tidak memiliki grace period saldo kredit: order baru dikunci saat tidak ada kredit lot eligible, sedangkan data dan backup tetap tersedia. Pembatasan operasional tidak boleh menghapus/mengunci data historis, backup, atau export.
9. Harga/durasi paket subscription, rasio/top-up partner credit, dan unit economics masih OPEN; implementasi tidak boleh menetapkan angka sendiri.
10. Registrasi/aktivasi offline dapat menggunakan QR request-response, tetapi status pending tidak pernah menjadi entitlement aktif sebelum QR Response yang sah diverifikasi.

