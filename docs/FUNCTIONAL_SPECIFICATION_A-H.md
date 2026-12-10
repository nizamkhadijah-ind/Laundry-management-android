# DOC-004 — Functional Specification A–H

**Status:** RECOVERED / CONSOLIDATED FUNCTIONAL BASELINE. Detail layar dan permission granular diturunkan per milestone.

## Konvensi lintas domain
Tenant/business isolation wajib. UUID adalah ID teknis; nomor dokumen adalah identifier manusia. Ledger uang/stok/kredit/poin append-only. Master yang berubah disnapshot ke transaksi. Otorisasi ditegakkan di use case/repository. Operasi lokal inti harus offline-capable. Status operasional, pembayaran, dan approval dipisahkan.

## A — Identitas, pengguna, akses, onboarding
Tujuan: menyiapkan satu usaha dan mengidentifikasi aktor. Alur: setup business → owner → PIN → onboarding complete → dashboard. Jika business ada tetapi owner aktif tidak ada, masuk jalur recovery; jangan membuat business baru otomatis. Setup business+owner atomik; PIN mentah tidak disimpan; DB error harus memiliki retry, bukan dianggap selesai. Kandidat tabel: businesses, users, user_permissions, registered_devices, user_sessions, audit_logs, onboarding_progress. Kandidat DDL historis belum otomatis menjadi Room final.

## B — Pelanggan, CRM, layanan, pesanan
Customer: nomor member otomatis per business; nama/telepon bukan unique; telepon nullable; notes/preferences/follow-ups melekat pada profil; preferensi tidak diterapkan tanpa konfirmasi; consent membership/marketing memiliki histori append-only; customer bertransaksi diarsipkan; no auto-merge.
Catalog: kategori → layanan → varian; unit KG/PCS/PAIR/ITEM; tarif kiloan/satuan/fixed; varian dapat mengatur harga, minimum, rounding berat tagihan, durasi, cutoff; biaya tambahan hanya memakai aturan eksplisit yang dapat diuji.
Order: satu order banyak item; item menyimpan snapshot nama/kode/unit/varian/harga/formula; actual weight berbeda dari billable weight; koreksi/diskon/fee punya alasan/aktor; perubahan tersimpan membuat revision; idempotency mencegah duplikasi. Work group hanya mengelompokkan pekerjaan, bukan membuat order/kredit baru.
Relasi dan cakupan identitas notes/preferences/follow-ups/consents/services/fees telah direkonsiliasi pada tingkat spesifikasi melalui CG-05 (Langkah 4 Consistency Gate). Status tersebut bukan TECH-VERIFIED: tipe/kolom fisik, PK/FK, constraint, index, referential action, DDL, dan migration tetap mengikuti CG-06–CG-09 dan harus diverifikasi per domain sebelum implementasi.

## C — Produksi, QC, rework, handover
Alur umum: order diterima → workflow snapshot → proses item/work group → QC → temuan/rework bila gagal → QC ulang → packing → siap diambil → handover. Preset Simple/Medium/Detailed dibahas, default belum dipilih. Workflow baru hanya memengaruhi order baru. QC dapat per item; kegagalan tidak menghapus catatan sebelumnya. Rework terhubung ke temuan/insiden. Partial handover dapat diaktifkan; jumlah kumulatif tidak boleh melampaui item. Order selesai setelah seluruh barang diserahkan. Default lunas sebelum handover, pengecualian memerlukan izin. Poin setelah full handover.

## D — Pembayaran dan keuangan

**MVP:** metode pembayaran dapat dikonfigurasi pemilik; tunai/non-tunai; satu metode atau gabungan; DP, parsial, pelunasan; satu pembayaran untuk banyak pesanan dan banyak pelanggan; pembayar pihak ketiga; pembayaran piutang; kelebihan pembayaran; deposit dan saldo titipan; refund/pengembalian deposit; multi-akun kas/bank/e-wallet; pengeluaran; transfer antar-akun; setoran/penarikan; koreksi dengan alasan dan audit.

Payments mencatat uang yang benar-benar diterima. Allocation menghubungkan pembayaran dengan satu atau banyak order; customer pemilik tagihan diperoleh dari order, sedangkan payer dicatat terpisah. Metode pembayaran berbeda dari rekening penerima. Transfer/QRIS/non-tunai perlu konfirmasi sebelum diposting. Tunai mencatat diterima/kembalian; non-tunai tanpa kembalian.

Deposit sukarela dan saldo titipan dari kelebihan pembayaran tetap terpisah, tidak kedaluwarsa otomatis, dapat dipakai ke satu atau beberapa pesanan, dan memiliki ledger sendiri. Pemindahan antar pelanggan memerlukan persetujuan owner dan debit/kredit atomik. Piutang mendukung limit per pelanggan (termasuk tanpa batas), peringatan mendekati limit, approval owner saat terlampaui, jatuh tempo 7/14/30 hari atau tanggal khusus, penanda overdue, reminder yang berhenti saat lunas, write-off owner dengan alasan, serta pembayaran kembali yang tertaut ke piutang asal.

Semua posting/alokasi harus atomik dan idempotent. Penggunaan saldo bukan penerimaan kas baru. Refund/reversal tidak menghapus transaksi asal. Integrasi otomatis penyedia pembayaran bukan syarat MVP; metode manual tetap tersedia.

**Gap schema yang harus ditutup sebelum DDL:** identitas payer yang terstruktur (opsional relasi ke customer terdaftar + snapshot nama), transfer saldo titipan/customer credit antar pelanggan, dan transaksi koreksi akun yang memiliki sumber ledger eksplisit. Jangan menganggap tiga hal ini sudah dipenuhi hanya karena ada `payments`, `payment_order_allocations`, atau `account_transfers`.

## E — Membership, loyalty, promosi, komunikasi
Membership pelanggan opsional; program pelanggan terpisah dari program mitra parfum. Level/benefit/poin/expiry/reward dikonfigurasi. Poin setelah full handover, sekali per order, berdasar rule snapshot. Reward memerlukan approval; potong poin setelah disetujui; reversal jika dibatalkan setelah pemotongan. Segmen dapat overlap; audience kampanye disnapshot; status Draft/Scheduled/Active/Ended/Cancelled. WhatsApp manual, pesan ditinjau; membuka aplikasi bukan bukti terkirim.

## F — Inventory, purchasing, supplier, assets
inventory_movements adalah sumber kebenaran stok; saldo proyeksi. Dokumen pembelian tidak menambah stok; penerimaan valid memposting movement; partial receipt didukung; barang rusak/adjustment/reversal tercatat. Batch allocation menjaga asal stok. Unit dasar dan unit beli/pakai dapat berbeda dengan rasio integer. Tidak ada konsumsi chemical otomatis per kg sebelum data empiris. Aset terpisah dari inventaris; maintenance lanjutan, depresiasi ditunda. FIFO vs weighted average dan konversi unit belum diputuskan.

## G — Pengaturan, dokumen, lisensi, konfigurasi
Pengaturan usaha, jam operasional, nomor dokumen, layanan, pembayaran, workflow, staf/izin, template nota dan preferensi. Nomor dokumen aman untuk offline dan tidak reuse. Receipt template versioned; receipt lama memakai snapshot. Nota: digital, WhatsApp manual, PDF, printer Bluetooth kompatibel. Subscriber umum dan mitra parfum memiliki hak berbeda. Lisensi, kredit transaksi, poin adalah konsep terpisah. Registrasi lokal, registrasi pusat, aktivasi lisensi adalah proses berbeda. Paket berakhir tidak menghapus histori dan tidak memblokir backup/export. Admin pusat terpisah.

## H — Integrasi pusat, sync, admin, program mitra
Server authoritative untuk registrasi/lisensi, approval, partner credit/point ledger. UUID stabil; tidak ada FK lintas DB. Pending offline bukan approval final. Partner credit per lot berlaku 12 bulan, konsumsi FEFO; satu kredit per order baru yang berhasil disimpan; idempotent. Kredit habis mengunci order baru saja, bukan data/fungsi lain sesuai masa tenggang. Refund credit memerlukan alasan, approval pusat dan reversal. Admin pusat mengelola akun/paket/mitra/approval/audit; MFA direkomendasikan. Announcement acknowledgement tidak boleh mengunci backup/export.
Endpoint/payload, backend/hosting, conflict policy detail, ekonomi penukaran kredit menjadi produk belum final.

## Ketentuan implementasi
Migration lokal dan server terpisah, eksplisit, non-destruktif. Composite FK tenant-aware bila sesuai. CHECK SQL tidak cukup untuk agregat; gunakan transaksi/locking. Spesifikasi ini dibaca bersama ERD, Data Dictionary, Business Rules, MVP Scope, API/Sync, dan Open Issues.
