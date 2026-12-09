20.11.9.25 — Spesifikasi Fisik Domain H: Registrasi Usaha, Paket Langganan, Add-on, Trial, Lisensi, Perangkat, Admin Pusat, Persetujuan, Sinkronisasi, dan Pengumuman

## Ruang lingkup dan pemisahan database

38 tabel pada spesifikasi fisik sumber: 8 tabel lokal Android dan 30 tabel server pusat. Domain H menghubungkan aplikasi Android tiap usaha dengan pusat pengelolaan bisnis, paket, lisensi, entitlement, approval, sinkronisasi, dan pengumuman.

- Database lokal menyimpan antrean, cache, cursor, konflik, dan status yang dibutuhkan saat offline.
- Database server menjadi sumber kebenaran registrasi, langganan, lisensi, keputusan approval, katalog pusat, dan penerimaan sinkronisasi.
- Tidak ada foreign key lintas database. Hubungan lokal-server memakai ID global, API, dan validasi otoritatif di server.
- Perubahan lokal tidak boleh dianggap sah untuk data ekonomi atau hak akses yang menjadi kewenangan server.

## Inventaris database lokal Android (8 tabel)

| ID | Tabel | Fungsi |
|---|---|---|
| H-L01 | business_registration_requests | Antrean permintaan registrasi usaha dari Android, termasuk offline; payload, idempotency, status, referensi server, dan error. |
| H-L02 | license_cache | Cache lisensi terakhir dari server; status, paket, masa berlaku, snapshot entitlement, versi server, waktu verifikasi, signature. |
| H-L03 | central_approval_request_queue | Antrean permintaan approval pusat yang dibuat saat offline; tipe/sumber/payload/alasan, idempotency, status dan referensi server. |
| H-L04 | sync_operations | Transactional outbox operasi lokal; operation_id, jenis/entity/payload, idempotency key, base version, status, retry dan ACK. |
| H-L05 | sync_cursors | Posisi sinkronisasi terakhir per scope, cursor server, waktu sukses/percobaan dan status. |
| H-L06 | sync_conflicts | Konflik lokal-server; payload lokal/server, jenis konflik, status resolusi, aktor dan waktu. |
| H-L07 | central_announcement_cache | Cache pengumuman pusat, versi, isi, kategori, mandatory, masa berlaku, target snapshot dan signature. |
| H-L08 | announcement_acknowledgement_queue | Antrean konfirmasi baca pengumuman wajib; versi, user, idempotency, waktu baca/kirim/konfirmasi. |

## Inventaris database server pusat (30 tabel)

| ID | Tabel | Fungsi |
|---|---|---|
| H-S01 | business_registrations | Permintaan registrasi usaha yang diterima pusat. |
| H-S02 | business_registration_services | Layanan yang dipilih ketika registrasi. |
| H-S03 | central_businesses | Identitas utama usaha pada server. |
| H-S04 | subscription_packages | Master paket langganan dan harga. |
| H-S05 | package_features | Katalog fitur dan konfigurasi default. |
| H-S06 | package_feature_assignments | Fitur, limit, konfigurasi, dan masa berlaku per paket. |
| H-S07 | business_subscriptions | Langganan paket tiap usaha. |
| H-S08 | subscription_history | Histori perubahan paket/status langganan. |
| H-S09 | package_addons | Master add-on dan harga. |
| H-S10 | business_addon_subscriptions | Add-on yang dimiliki usaha. |
| H-S11 | business_feature_entitlements | Hak fitur final yang berlaku untuk usaha. |
| H-S12 | manual_feature_grants | Pemberian/pencabutan fitur khusus oleh Super Admin. |
| H-S13 | trial_policies | Kebijakan trial, durasi, limit, dan konfigurasi fitur. |
| H-S14 | business_trials | Riwayat trial setiap usaha dan perpanjangannya. |
| H-S15 | subscription_invoices | Invoice langganan. |
| H-S16 | subscription_invoice_items | Rincian item invoice dan snapshot harga. |
| H-S17 | subscription_payments | Pembayaran invoice langganan dan referensi provider. |
| H-S18 | business_licenses | Lisensi aplikasi per usaha, masa berlaku, grace, dan pencabutan. |
| H-S19 | central_devices | Registrasi perangkat di server. |
| H-S20 | device_license_bindings | Ikatan perangkat dengan lisensi/usaha. |
| H-S21 | license_claims | Klaim/permintaan aktivasi lisensi dari perangkat. |
| H-S22 | central_admin_users | Identitas Super Admin pusat, hash password dan MFA reference. |
| H-S23 | central_admin_sessions | Sesi Super Admin dengan token hash dan revocation. |
| H-S24 | central_admin_audit_logs | Audit tindakan admin dengan before/after snapshot dan alasan. |
| H-S25 | central_approval_requests | Permintaan approval dari usaha. |
| H-S26 | central_approval_decisions | Keputusan approval, versi, alasan, penanda tangan. |
| H-S27 | sync_events | Penerimaan, deduplikasi, dan hasil operasi sinkronisasi Android. |
| H-S28 | central_announcements | Master pengumuman pusat. |
| H-S29 | announcement_targets | Target usaha/pengguna untuk pengumuman. |
| H-S30 | central_announcement_acknowledgements | Bukti penerimaan/pembacaan pengumuman wajib. |

## Relasi utama

- business_registration_services → business_registrations; central_businesses → business_registrations.
- package_feature_assignments → subscription_packages dan package_features.
- business_subscriptions → central_businesses dan subscription_packages; subscription_history → business_subscriptions.
- business_addon_subscriptions → central_businesses dan package_addons.
- business_feature_entitlements/manual_feature_grants → central_businesses dan package_features.
- business_trials → central_businesses dan trial_policies.
- subscription_invoices → business_subscriptions; invoice_items dan payments → subscription_invoices.
- business_licenses → central_businesses; device_license_bindings → central_devices dan business_licenses; license_claims → license dan device.
- central_admin_sessions/audit_logs → central_admin_users.
- central_approval_decisions → central_approval_requests.
- sync_events → central_businesses dan central_devices.
- announcement_targets → central_announcements; acknowledgements → announcements, businesses, users/devices.

## Subscription, entitlement, dan license tidak sama

| Konsep | Makna |
|---|---|
| Subscription | Hubungan komersial usaha dengan paket |
| Entitlement | Fitur dan batas penggunaan yang diizinkan |
| License | Hak menjalankan aplikasi sesuai kebijakan pusat |

Server menghitung entitlement final dari paket, add-on, trial, dan manual grant. Lisensi menentukan hak menjalankan aplikasi. Berakhirnya langganan tidak menghapus data usaha; akses riwayat, ekspor, dan backup harus mengikuti kebijakan yang ditetapkan dan tetap terlindungi. Grace period 30 hari bagi mitra parfum yang kehabisan kredit transaksi adalah aturan program mitra, bukan grace period lisensi.

## Sinkronisasi offline

Arsitektur yang ditetapkan adalah transactional outbox:
1. Perubahan lokal berhasil disimpan dalam transaksi database.
2. Operasi dicatat ke sync_operations dengan operation_id dan idempotency_key.
3. WorkManager mengirim operasi dengan retry exponential backoff dan jitter.
4. Server memeriksa sync_events untuk deduplikasi, otorisasi, dan validasi payload.
5. Berhasil menghasilkan ACK dan antrean lokal ditandai selesai; konflik dicatat dan diselesaikan menurut kebijakan.

Dilarang memakai last-write-wins untuk pembayaran, kredit transaksi, poin, lisensi, dan approval. Untuk data ekonomi gunakan ledger, idempotency, deduplikasi, dan validasi server. Cursor tidak boleh maju jika sinkronisasi gagal.

## Constraint minimum yang tercatat

- Lokal: request/idempotency unik; license cache unik business+license; approval queue unik request; sync_operations unik operation_id/idempotency; sync_cursors unik business+scope; announcement cache unik announcement+version; acknowledgement queue unik announcement+version+user.
- Server: registration number/request ID unik; registration service unik registration+service; business_code unik; package_code dan feature_code unik; package-feature assignment unik package+feature+effective date.
- Subscription history diindeks subscription+effective date; add-on, entitlement, grants, trial diindeks business/status/feature.
- Invoice number, payment reference, license code, device code, claim reference, admin username/email, session token hash, approval request ID, announcement code harus unik.
- Central admin audit diindeks admin+waktu; sync_events unik operation_id.
- Announcement acknowledgement unik announcement+version+user.

## Kriteria penerimaan

- Registrasi online berhasil; registrasi offline masuk antrean; retry tidak membuat bisnis ganda.
- Penolakan registrasi menyampaikan alasan.
- Lisensi aktif hanya setelah verifikasi pusat; cache dapat diverifikasi; perangkat dicabut tidak bisa mengaktifkan ulang tanpa otorisasi.
- Perubahan paket/add-on memperbarui entitlement; trial berakhir tanpa menghapus data.
- Invoice lama menyimpan snapshot harga; pembayaran invoice tidak dapat dikonfirmasi dua kali.
- Approval offline tetap antre; retry tidak membuat keputusan ganda.
- Sync retry tidak menggandakan transaksi; payload berbeda dengan operation_id sama ditolak.
- Konflik ekonomi tidak memakai last-write-wins; cursor tidak maju jika proses gagal.
- Pengumuman wajib dapat di-ACK saat offline; ACK versi lama tidak berlaku untuk versi baru; pengumuman kedaluwarsa tidak ditampilkan aktif.

## Status arsip dan konflik inventaris

Spesifikasi fisik 20.11.9.25 menyebut 38 tabel: 8 lokal + 30 server. Ini bertentangan dengan rekonsiliasi berikutnya pada inventaris/ERD yang menyatakan 6 tabel lokal Domain H dan 32 server secara agregat. Konflik tersebut sengaja tidak diselesaikan dengan menghapus tabel. Daftar kanonis A–H harus menentukan pemilik dan lokasi final setiap tabel sebelum DDL/migration.