# DOC-013 — Decision Register

**Status:** RECOVERED / INITIAL REGISTER. APPROVED-USER dibedakan dari baseline konsolidasi dan rekomendasi.

## Status
APPROVED-USER = persetujuan eksplisit pengguna; APPROVED-BASELINE = termuat sebagai baseline dokumen, tetapi bukti persetujuan eksplisit perlu dirujuk; PROPOSED = rekomendasi; OPEN = belum diputuskan; DEFERRED = sengaja ditunda; SUPERSEDED = diganti dan histori dipertahankan.

## Produk
| ID | Keputusan | Status |
|---|---|---|
| DEC-001 | Produk utama aplikasi manajemen laundry Android | APPROVED-BASELINE |
| DEC-002 | Operasional utama offline-first | APPROVED-BASELINE |
| DEC-003 | Pengembangan bertahap dan uji perangkat fisik | APPROVED-USER |
| DEC-004 | Ekspansi kafe/restoran hanya visi jangka panjang; arsitektur boleh extensible, tidak dibangun sekarang | APPROVED-USER |
| DEC-005 | Brand Zamira Wash terpisah dari identitas usaha pengguna | APPROVED-BASELINE |
| DEC-006 | Dashboard hanya data nyata atau empty state | APPROVED-BASELINE |
| DEC-007 | Navigasi: Beranda, Pesanan, Pelanggan, Keuangan, Lainnya | APPROVED-BASELINE |

## Pelanggan dan layanan
| ID | Keputusan | Status |
|---|---|---|
| DEC-010 | Nomor member otomatis menjadi identitas pelanggan MVP | APPROVED-USER |
| DEC-011 | QR/member digital ditunda | APPROVED-USER |
| DEC-012 | CRM sederhana terintegrasi: preferensi, catatan khusus, follow-up | APPROVED-USER |
| DEC-013 | Preferensi tidak diterapkan otomatis tanpa konfirmasi staf | APPROVED-BASELINE |
| DEC-014 | Nama/telepon bukan unique; telepon nullable; no auto-merge | APPROVED-BASELINE |
| DEC-015 | Customer bertransaksi diarsipkan, bukan dihapus | APPROVED-BASELINE |
| DEC-016 | Layanan awal kiloan/satuan; satu order multi-item | APPROVED-BASELINE |
| DEC-017 | Berat aktual dipisah dari berat tagihan | APPROVED-BASELINE |
| DEC-018 | Snapshot harga/layanan untuk histori | APPROVED-BASELINE |

## Order, production, finance
| ID | Keputusan | Status |
|---|---|---|
| DEC-020 | Nomor order tampilan terpisah dari UUID; unik dan tidak reuse | APPROVED-BASELINE |
| DEC-021 | Revisi order setelah tersimpan menyimpan alasan dan histori | APPROVED-BASELINE |
| DEC-022 | Retry/double tap tidak membuat order/kredit ganda | APPROVED-BASELINE |
| DEC-023 | Workflow order lama memakai snapshot | APPROVED-BASELINE |
| DEC-024 | QC fail memiliki temuan/rework tercatat | APPROVED-BASELINE |
| DEC-025 | Partial handover dapat dikonfigurasi | APPROVED-BASELINE |
| DEC-026 | Poin setelah full handover, satu kali per order | APPROVED-BASELINE |
| DEC-027 | Order status dan payment status terpisah | APPROVED-BASELINE |
| DEC-028 | Beberapa pembayaran/metode untuk satu order | APPROVED-BASELINE |
| DEC-029 | Deposit/credit usage bukan cash receipt baru | APPROVED-BASELINE |
| DEC-030 | Refund/reversal tidak menghapus transaksi asal | APPROVED-BASELINE |

## Receipt dan komunikasi
| ID | Keputusan | Status |
|---|---|---|
| DEC-040 | Nota digital, WhatsApp, PDF dan printer Bluetooth kompatibel | APPROVED-USER |
| DEC-041 | Owner mengatur identitas/logo/susunan/catatan/elemen nota | APPROVED-BASELINE |
| DEC-042 | Nota historis mempertahankan template snapshot | APPROVED-BASELINE |
| DEC-043 | WhatsApp MVP manual; pesan ditinjau staf; opened bukan sent | APPROVED-BASELINE |

## Arsitektur dan database
| ID | Keputusan | Status |
|---|---|---|
| DEC-050 | Android Room/SQLite terpisah dari database pusat; tidak ada FK lintas DB | APPROVED-BASELINE |
| DEC-051 | UUID v4 PK teknis | APPROVED-BASELINE |
| DEC-052 | Tenant/business isolation wajib | APPROVED-BASELINE |
| DEC-053 | Uang INTEGER rupiah, berat gram, volume ml, persentase basis points | APPROVED-BASELINE |
| DEC-054 | Waktu lokal UTC Unix milliseconds; jangan campur ISO TEXT tanpa keputusan/migration | APPROVED-BASELINE |
| DEC-055 | Ledger append-only; saldo adalah proyeksi | APPROVED-BASELINE |
| DEC-056 | Snapshot untuk master yang dapat berubah | APPROVED-BASELINE |
| DEC-057 | Migration eksplisit non-destruktif | APPROVED-BASELINE |
| DEC-058 | PostgreSQL pusat masih kandidat | OPEN |
| DEC-059 | Baseline ERD/DD 172 identitas fisik (140 LOCAL+32 SERVER), 171 nama berbeda; `app_update_records` dikeluarkan sebagai kandidat belum disahkan; field/relasi masih OPEN | OPEN |

## Security dan program mitra
| ID | Keputusan | Status |
|---|---|---|
| DEC-060 | PIN pribadi enam digit; PIN mentah tidak disimpan | APPROVED-BASELINE |
| DEC-061 | PBKDF2 digunakan implementasi baseline; parameter perlu audit | APPROVED-BASELINE |
| DEC-062 | Backoff, auto/manual lock, switch user, approval aksi sensitif, audit | APPROVED-BASELINE |
| DEC-063 | Subscriber umum terpisah dari mitra parfum | APPROVED-BASELINE |
| DEC-064 | Kredit mitra per lot 12 bulan dan FEFO | APPROVED-BASELINE |
| DEC-065 | Satu kredit per order baru yang berhasil disimpan; idempotent | APPROVED-BASELINE |
| DEC-066 | Kredit habis mengunci pembuatan order baru saja; data tidak dihapus | APPROVED-BASELINE |
| DEC-067 | Refund kredit melalui alasan, approval pusat, ledger reversal | APPROVED-BASELINE |

## Keuangan MVP — keputusan eksplisit pengguna

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-068 | Metode pembayaran dapat dikonfigurasi; pembayaran satu/gabungan metode, bertahap/sekaligus, satu/banyak pesanan, satu/banyak pelanggan, dan pihak ketiga masuk MVP. Payer harus dibedakan dari pemilik tagihan. | APPROVED-USER | Rancang Aplikasi Laundry (7), 7 Des 2026 |
| DEC-069 | Kelebihan pembayaran dapat dikembalikan atau disimpan sebagai saldo titipan; deposit sukarela dan saldo titipan berbeda, tidak kedaluwarsa otomatis, dapat dipakai untuk pesanan berikutnya; transfer antar pelanggan memerlukan persetujuan owner dan proses atomik. | APPROVED-USER | Rancang Aplikasi Laundry (7), 7 Des 2026 |
| DEC-070 | Pengelolaan piutang masuk MVP: pembayaran sebagian/lunas, batas kredit per pelanggan, jatuh tempo, pengingat, write-off oleh owner dengan alasan, dan pencatatan pembayaran kembali. | APPROVED-USER | Rancang Aplikasi Laundry (7), 7 Des 2026 |
| DEC-071 | Manajemen beberapa akun kas/rekening, metode pembayaran, pengeluaran, transfer antar-akun, setoran/penarikan, refund, dan koreksi keuangan dengan alasan serta audit masuk MVP. | APPROVED-USER | Rancang Aplikasi Laundry (7), 7 Des 2026 |
| DEC-077 | Kas kecil masuk MVP: memiliki saldo dan riwayat sendiri; dana ditambahkan dari kas utama/rekening; setiap pengeluaran dicatat; saldo dihitung dari ledger; pemeriksaan fisik dan selisih wajib disertai alasan serta audit; pengisian ulang adalah transfer internal. | APPROVED-USER | Rancang Aplikasi Laundry (7), 7 Des 2026 |
| DEC-078 | Transaksi modal/pemilik masuk MVP: setoran modal awal/tambahan, penarikan pribadi (prive), pengembalian modal, pinjaman pemilik kepada usaha, dan pembayaran kembali pinjaman. Modal bukan pendapatan, prive bukan biaya operasional, pinjaman adalah kewajiban, dan pembayaran kembali mengurangi kewajiban; semua dicatat dengan bukti dan audit. | APPROVED-USER | Rancang Aplikasi Laundry (7), 7 Des 2026 |

## Open/deferred decisions

Catatan DEC-059: baseline 172 identitas fisik telah ditetapkan setelah rekonsiliasi daftar; lihat [Audit Konflik Inventaris 171/172](arsip-chat-lama/AUDIT_KONFLIK_INVENTARIS_171_172.md). Ownership DEC-OPEN-13–15 sudah disahkan. Sisa verifikasi berfokus pada kolom, relasi, constraints, dan item yang belum disetujui.
| ID | Topik | Status |
|---|---|---|
| DEC-OPEN-01 | Default preset workflow produksi | OPEN |
| DEC-OPEN-02 | Paket, harga langganan, fitur dan batas | OPEN |
| DEC-OPEN-03 | Rasio pembelian parfum/kredit/poin dan batas ekonomi | OPEN |
| DEC-OPEN-04 | FIFO vs weighted average | OPEN |
| DEC-OPEN-05 | Konversi satuan inventory | OPEN |
| DEC-OPEN-06 | Backend, hosting, database pusat final | DEFERRED |
| DEC-OPEN-07 | Endpoint/payload/version API final | DEFERRED |
| DEC-OPEN-08 | Enkripsi DB lokal dan backup | OPEN |
| DEC-OPEN-09 | Retensi/penghapusan data | OPEN |
| DEC-OPEN-10 | Biaya penyimpanan barang terbengkalai | OPEN |
| DEC-OPEN-11 | Default partial handover | OPEN |
| DEC-OPEN-12 | Nama final tabel alokasi deposit/customer credit | OPEN |
| DEC-OPEN-13 | Tiga tabel pengaturan ditetapkan Domain G (LOCAL), satu tabel fisik per nama | APPROVED-USER — 2026-12-10 |
| DEC-OPEN-14 | `central_approval_request_queue`→H LOCAL; `supplier_payments` hanya D LOCAL; `inventory_batch_allocations`→F LOCAL | APPROVED-USER — 2026-12-10 |
| DEC-OPEN-15 | H=8 LOCAL+30 SERVER; cache/queue pengumuman→H; `partner_program_rules` cache+source dan `central_partner_rewards` server→E; server acknowledgement=`announcement_acknowledgements` | APPROVED-USER — 2026-12-10 |

Keputusan baru wajib memiliki ID, tanggal, sumber percakapan/commit, opsi, alasan, dampak dokumen/schema/kode. Keputusan yang diganti tidak dihapus; tandai SUPERSEDED.

## Keputusan ownership database — 2026-12-10

Pengguna menginstruksikan agar rekonsiliasi dilanjutkan mengikuti rekomendasi teknis. Instruksi ini menjadi persetujuan atas tiga keputusan berikut:

- **DEC-OPEN-13 (disahkan):** Domain G menjadi pemilik tunggal `business_settings`, `business_setting_versions`, dan `document_number_sequences` di LOCAL. Definisi A8–A10 adalah duplikasi historis; bandingkan kolomnya lalu pensiunkan sebagai definisi kanonis.
- **DEC-OPEN-14 (disahkan):** `central_approval_request_queue` dimiliki H LOCAL; `supplier_payments` hanya D LOCAL; `inventory_batch_allocations` dimiliki F LOCAL.
- **DEC-OPEN-15 (disahkan):** H memakai 8 LOCAL+30 SERVER. Cache pengumuman dan antrean acknowledgement berada di H LOCAL. E memuat `partner_program_rules` LOCAL cache, `partner_program_rules` SERVER authoritative, dan `central_partner_rewards` SERVER; total E=26 LOCAL+2 SERVER. Nama server acknowledgement kanonis `announcement_acknowledgements`.

Keputusan menetapkan domain owner/lokasi database, bukan mengesahkan definisi fisik. ID lama H34/H38 perlu direlokasi menjadi E27/E28; H-L07/H-L08 perlu dipulihkan. Total baseline 172 identitas fisik (140 LOCAL+32 SERVER), 171 nama berbeda. `app_update_records` tidak dihitung karena belum disetujui sebagai tabel fisik. Tidak ada FK lintas database.

## DEC-075 — Field kanonis tabel pengaturan Domain G

| ID | Keputusan | Status |
|---|---|---|
| DEC-075 | Untuk satu tabel fisik per nama di Domain G, gunakan definisi G1–G3: G1 `value_type=STRING/NUMBER/BOOLEAN/JSON`; G2 `setting_value_snapshot`, `changed_by_user_id`, `change_reason`; G3 `next_number`, `padding_length`, `reset_policy` dan document_type ORDER/RECEIPT/PAYMENT/EXPENSE/OTHER. A8–A10 menjadi legacy alias, bukan tabel fisik. | APPROVED-USER — 2026-12-10, pengguna mendelegasikan pilihan teknis sesuai rekomendasi |


## Konfigurasi aplikasi — 2026-12-10

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-076 | Application ID saat ini pada konfigurasi Android diterima pengguna sebagai nilai yang benar; perubahan dari nilai sebelumnya telah disetujui dan tidak boleh dianggap sebagai konflik baseline. Nilai repository saat pencatatan: com.sumberbarokah.zamira. | APPROVED-USER | Konfirmasi pengguna, 10 Des 2026; app/build.gradle.kts |
