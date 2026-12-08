# Business Rules — Laundry Management Android

**Status:** kompilasi aturan bisnis yang telah disepakati dalam pembahasan 5–8 Desember 2026.  
**Prinsip:** aturan ini mengikat implementasi; perubahan harus memiliki keputusan eksplisit, versi, dan audit.

## 1. Identitas, tenant, dan pelanggan

1. Setiap data operasional milik satu business dan wajib terisolasi menggunakan business scope.
2. Satu business memiliki satu identitas usaha/lisensi utama; pengguna/staf terkait ke business.
3. Nomor member otomatis adalah identitas pelanggan MVP. QR/member digital ditunda.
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
3. Kuantitas/berat disimpan dengan presisi integer/unit dasar; konversi input dilakukan eksplisit.
4. Layanan, varian, harga, estimasi, instruksi, biaya tambahan, dan aturan yang dipakai disnapshot pada order item.
5. Biaya tambahan dapat fixed, per unit, atau persentase dan hanya diterapkan bila kondisi terpenuhi.
6. Diskon nominal/persentase tunduk pada izin peran, alasan, batas, dan persetujuan pemilik bila diperlukan.
7. Nominal rupiah disimpan INTEGER. Perhitungan persentase memakai basis points/integer; hindari FLOAT.
8. Pembulatan item menggunakan standard half-up; total merupakan penjumlahan nilai baris yang telah dibulatkan.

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
6. Preset Simple/Medium/Detailed tersedia sebagai konsep; preset default belum diputuskan.
7. Perubahan workflow harus berversi dan tidak mengubah snapshot order lama.

## 6. Serah-terima dan poin

1. Pengambilan sebagian hanya jika konfigurasi usaha mengizinkan.
2. Setiap handover mencatat order, item/kuantitas, waktu, staf, dan penerima bila diketahui.
3. Kuantitas kumulatif yang diserahkan tidak boleh melebihi kuantitas order.
4. Order belum selesai/full handed-over sampai seluruh item wajib diserahkan.
5. Default: pembayaran lunas sebelum handover. Pemilik atau staf yang memiliki izin khusus dapat mengizinkan handover belum lunas; alasan/aktor dicatat.
6. Poin pelanggan dan poin mitra hanya diberikan setelah seluruh pesanan diserahterimakan.
7. Poin diberikan satu kali per order berdasarkan nilai eligible dan aturan yang disnapshot.
8. Order batal atau belum full handover tidak memperoleh poin.
9. Proses pemberian poin harus idempotent agar event handover berulang tidak menggandakan poin.

## 7. Pembayaran dan penerimaan kas

1. Metode pembayaran, rekening penerima, payment record, financial transaction, dan account posting adalah konsep terpisah.
2. Metode: cash, transfer, QRIS, e-wallet, debit/credit card, other.
3. Satu order dapat menerima DP, pembayaran parsial, dan pelunasan; beberapa pembayaran/metode diperbolehkan.
4. Konfirmasi pembayaran non-tunai memerlukan verifikasi. Transfer/QRIS yang belum diverifikasi bukan penerimaan final.
5. Tunai mencatat uang diterima dan kembalian. Non-tunai tidak memiliki kembalian.
6. Pembayar dapat berbeda dari pelanggan/debitur; catat pihak pembayar terpisah.
7. `payments` mencatat uang yang benar-benar diterima, bukan wadah umum untuk penggunaan deposit/kredit.
8. Deposit dan customer credit adalah kewajiban/saldo tersimpan yang digunakan sebagai sumber settlement; pemakaiannya bukan penerimaan kas baru.
9. Kelebihan pembayaran tidak boleh diam-diam menjadi pendapatan; perlakukan sebagai deposit/kredit yang tercatat atau refund.
10. Refund penuh/sebagian tidak boleh melebihi uang yang benar-benar diterima. Metode refund dapat berbeda dari metode penerimaan, tetapi keduanya harus dicatat.
11. Pengembalian uang tunai adalah cash outflow; konversi ke deposit/kredit adalah perubahan liabilitas, bukan cash refund.
12. Write-off hanya oleh owner/role yang diotorisasi, wajib alasan; write-off adalah kerugian, bukan pembayaran.
13. Penagihan piutang yang pulih setelah write-off dicatat sebagai penerimaan baru yang tertaut ke piutang lama.
14. Transfer deposit antar pelanggan memerlukan persetujuan owner dan debit/kredit terkait harus atomik.
15. Alokasi pembayaran lintas order/customer merupakan fitur lanjutan dan harus menjaga total alokasi tidak melebihi sumber.

## 8. Ledger keuangan dan akun

1. Financial transaction mencatat kejadian finansial; account transaction mencatat posting aktual pada akun kas/bank.
2. Setiap sumber financial transaction harus tepat satu jenis sumber yang sah (whitelist); tidak boleh referensi polimorfik tanpa validasi.
3. Satu kejadian uang tidak boleh menghasilkan posting akun ganda.
4. Account transfer menghasilkan pasangan posting OUT dan IN yang seimbang dalam satu transaksi atomik.
5. Expense dan expense payment adalah entitas berbeda; biaya pengeluaran tidak otomatis berarti uang sudah dibayar.
6. `supplier_payments` mencatat uang keluar aktual ke pemasok; `inventory_purchase_payments` hanya mengalokasikan pembayaran ke dokumen pembelian.
7. Tidak boleh ada dua account movement untuk satu supplier payment.
8. Saldo akun/deposit/kredit/piutang merupakan proyeksi ledger. Dilarang edit saldo langsung.
9. Koreksi dilakukan dengan reversal/adjustment yang memiliki referensi ke transaksi asal dan audit.
10. Semua posting, alokasi, dan perubahan status yang saling bergantung harus atomik.

## 9. Kredit mitra parfum

1. Kredit berasal dari pembelian parfum berdasarkan aturan pusat yang berlaku.
2. Kredit disimpan per lot; tiap lot memiliki tanggal kedaluwarsa 12 bulan sesuai kebijakan yang dibahas.
3. Konsumsi kredit mengikuti FEFO.
4. Satu order baru yang berhasil disimpan mengonsumsi tepat satu kredit. Bila perlu, pemakaian dapat dialokasikan ke beberapa lot tetapi total per order tetap satu.
5. Pemakaian harus memiliki unique/idempotent reference ke order agar tidak double-consume.
6. Pengembalian kredit tidak boleh mengedit saldo/lot secara langsung.
7. Pengembalian memerlukan alasan, permintaan, persetujuan pusat, dan transaksi reversal/credit adjustment tercatat.
8. Ketika offline, permintaan masuk approval queue lokal dan berstatus pending sampai keputusan pusat diterima.
9. Kredit habis hanya mengunci pembuatan order baru; fitur lain dan data tetap dapat diakses selama grace period yang dapat dikonfigurasi (rancangan awal 30 hari).
10. Setelah grace period, fitur mitra dapat dibatasi; data tetap dapat diekspor dan dibackup.
11. Kelebihan kredit dapat direncanakan untuk ditukar parfum, namun rasio, batas, serta pencegahan double reward belum final.

## 10. Loyalitas pelanggan dan reward

1. Loyalty pelanggan laundry terpisah dari loyalty mitra parfum.
2. Keikutsertaan membership pelanggan bersifat opt-in; persetujuan pemasaran terpisah.
3. Program, tier, kriteria, reward, masa berlaku, dan aturan perhitungan harus memiliki versi.
4. Poin pelanggan diperoleh setelah full handover, sekali per order, sesuai eligible value.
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
- Detail settlement lintas order/customer.
- Struktur final payment/deposit/customer credit allocation.
- Aturan retensi data.
- Pilihan enkripsi Room/SQLite dan parameter KDF setelah uji perangkat.
- Klasifikasi MVP final per tabel terutama Domain E/F/H.
- Detail kolom/FK/nullable/index/check dan ON DELETE per tabel yang belum direkonsiliasi.

Perubahan pada aturan terbuka memerlukan keputusan eksplisit; jangan mengisi nilai default berdasarkan asumsi developer.
