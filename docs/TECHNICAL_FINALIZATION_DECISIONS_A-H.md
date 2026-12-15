# DOC-036 — Finalisasi Teknis Database Domain A–H

**Tanggal:** 11 Desember 2026  
**Status:** SPECIFICATION-RESOLVED WITH EXPLICIT DEFERRED BOUNDARIES. Bukan DDL/migration/runtime TECH-VERIFIED dan bukan global schema freeze.  
**Baseline historis pra-C16:** 178 identitas fisik (146 LOCAL + 32 SERVER); 177 nama berbeda. **Baseline aktif setelah C16:** 179 identitas fisik (147 LOCAL + 32 SERVER); 178 nama berbeda.  
**Dokumen yang mengikat:** Master Table Inventory, ERD Induk Final, Data Dictionary Final, Decision Register, DOC-027–035, dan addendum ini. Jika status residual pada DOC-027–035 berbeda, keputusan teknis yang lebih baru pada DOC-036 mengesampingkan status lama, bukan menghapus riwayatnya.

## 1. Tujuan dan aturan status

Dokumen ini menutup keputusan fisik yang dapat ditetapkan secara teknis tanpa mengubah scope produk. Keputusan yang disetujui mengikat desain DDL/Room/server ketika milestone implementasi dimulai.

Status harus dibaca terpisah:
- **SPECIFICATION-RESOLVED:** keputusan fisik dan aturan sudah ditetapkan.
- **DEFERRED:** tidak dibutuhkan untuk MVP saat ini atau membutuhkan pilihan produk/infrastruktur lain.
- **TECH-VERIFY OPEN:** desain sudah ada, tetapi belum dibuktikan dengan DDL, migration, constraint runtime, dan tes.
- **IMPLEMENTATION GAP:** tabel/constraint belum ada pada source code saat ini.

Tidak ada klaim bahwa dokumen ini membuat Entity/DAO, SQL executable, migration, server deployment, atau test. Tidak boleh mengubah TECH-VERIFY OPEN menjadi PASS hanya karena CI APK berhasil.

## 2. Konvensi fisik lintas-domain yang mengikat

1. LOCAL menggunakan SQLite/Room; SERVER menggunakan engine server yang diputuskan terpisah. Jangan mencampur DDL kedua engine.
2. UUID disimpan sebagai TEXT pada SQLite. Timestamp lokal menggunakan UTC Unix milliseconds INTEGER. Uang Rupiah dan kuantitas integer menggunakan INTEGER/64-bit; jangan gunakan floating point untuk nilai transaksi.
3. Semua child row tenant-scoped menyimpan business_id. FK antar-child wajib composite dan menunjuk parent candidate key yang identik. Root business boleh direferensikan dengan FK business_id → businesses(id).
4. FK historis/finansial menggunakan ON DELETE RESTRICT dan ON UPDATE NO ACTION kecuali keputusan eksplisit lain. Master yang telah direferensikan dinonaktifkan/diarsipkan, bukan dihapus.
5. SQLite foreign_keys harus ON pada setiap koneksi. Validasi repository/UI tidak menggantikan constraint database.
6. CHECK dipakai untuk enum, boolean 0/1, rentang, dan konsistensi kolom satu baris. Aturan agregat lintas baris wajib dijaga dalam satu transaksi dengan conditional update/unique key dan diuji pada retry/concurrency.
7. Ledger, event, consent, revision, audit, dan snapshot historis bersifat append-only. Koreksi memakai reversal/event baru, bukan mengubah atau menghapus sejarah.
8. Tidak ada FK lintas database. LOCAL↔SERVER menggunakan stable ID opaque, payload berversi, idempotency, autentikasi, dan signature yang diverifikasi.
9. Indeks final selain PK/UNIQUE wajib dicocokkan dengan query DAO dan EXPLAIN QUERY PLAN. Jangan membuat indeks duplikat.
10. Schema version/migration number tidak boleh ditebak. Migration hanya dibuat setelah baseline Room schema yang benar dipulihkan dan target version ditetapkan.

## 3. Keputusan teknis per domain

### A — Identitas, akses, keamanan lokal

**Putusan:** kontrak DOC-027 menjadi baseline fisik A1–A7 dan A11.

- A1 businesses adalah root tenant. A2 users dan A5 registered_devices memiliki UNIQUE(business_id,id) untuk composite FK child.
- A3 user_permissions, A4 user_sessions, A6 audit_logs wajib menggunakan FK tenant-aware ke users. A4 juga mengikat device dengan (business_id,device_id).
- Enum/flag A1–A5 dan A11 dibatasi pada database; users.role OWNER/EMPLOYEE, status ACTIVE/INACTIVE, must_change_pin 0/1. A3.is_allowed dan A5.is_primary 0/1. A4.status ACTIVE/LOCKED/ENDED dengan timestamp konsisten.
- Trigger maksimal satu perangkat primary ACTIVE per business dan satu sesi ACTIVE per device berlaku pada INSERT maupun UPDATE, fresh DB maupun upgrade.
- Minimal satu OWNER ACTIVE per business dijaga dalam transaksi yang memutasi role/status owner. Jangan mengandalkan CHECK satu baris.
- A6 audit_logs append-only. Mutasi pegawai yang diwajibkan DEC-091 dan insert audit harus satu transaksi; kegagalan audit me-rollback mutasi. Audit tidak boleh memuat PIN, hash, salt, token, password, atau secret.
- Reset PIN memakai CSPRNG dan KDF yang disepakati pada spesifikasi keamanan; simpan hash+salt saja, set must_change_pin=1, akhiri sesi target, dan tampilkan PIN sementara hanya setelah commit sukses.
- A7 onboarding_progress menggunakan UNIQUE(business_id,step_code). Status COMPLETED mensyaratkan completed_at; SKIPPED adalah status tersendiri dan tidak dianggap COMPLETED.
- A6/A7 belum ada pada Room source yang diaudit; ini implementation gap, bukan alasan menghapus identitas desain. Schema snapshot v5 harus berasal dari generator/artifact terverifikasi, bukan dibuat manual.

**Sisa:** parameter KDF/lockout dan backup key recovery berada di dokumen keamanan; TECH-VERIFY A tetap OPEN sampai A6/A7, migration, schema export, negative/concurrency tests dibuktikan.

### B — Pelanggan, layanan, order

**Putusan:** DEC-094–106 dan DOC-028 menjadi keputusan fisik B. Residual Bagian 9 DOC-028 diklasifikasikan ulang:
- Normalisasi nama/telepon: RESOLVED oleh DEC-097.
- Enum order, unit KG/PCS/PAIR/ITEM, pemisahan actual/billable weight, service wajib dan variant nullable: RESOLVED oleh DEC-098.
- Formula fee, basis perhitungan, rounding half-up per baris, integer arithmetic: RESOLVED oleh DEC-099.
- Snapshot fee/adjustment dan arah ADD/DEDUCT: RESOLVED oleh DEC-100.
- Idempotency order, payload hash, nomor tidak digunakan ulang pada order yang committed, transaksi header+item+snapshot: RESOLVED oleh DEC-101.
- Lifecycle follow-up dan consent append-only: RESOLVED oleh DEC-102. Kebijakan retensi consent tetap mengikuti DEC-OPEN-09 dan tidak boleh di-hard-delete sebelum kebijakan ditetapkan.
- B15 order_id dan composite FK work-group/item: RESOLVED oleh DEC-103; B14/B15 tetap MVP Lanjutan.
- Tenant FK dan RESTRICT: RESOLVED oleh DEC-104.
- Index awal dan single calculator: RESOLVED oleh DEC-105; index tambahan tetap perlu query-plan verification.
- Revision append-only dan paid-order correction melalui Domain D: RESOLVED oleh DEC-106.
- Perubahan harga/limit/otorisasi harus memakai audit/approval yang berlaku; A6 menjadi dependency audit.

Tidak ada UNIQUE pada nama/telepon pelanggan. Key idempotency yang sama dengan payload hash berbeda harus ditolak sebagai conflict. Order creation gagal pada satu komponen berarti seluruh transaksi rollback.

**Sisa:** TECH-VERIFY OPEN untuk DDL, migration, test tenant-negative, formula calculator, idempotency/concurrency, dan schema export. B14/B15 tidak menjadi blocker MVP inti.

### C — Workflow, produksi, QC, handover, incident

**Putusan:** rekomendasi candidate key C-FK-01 sampai C-FK-04 disahkan sebagai keputusan teknis.

1. C3 order_item_production_stages wajib memiliki UNIQUE(business_id,order_id,order_item_id,id). C4 menunjuk C3 melalui empat kolom tersebut.
2. C7 quality_checks wajib memiliki UNIQUE(business_id,order_id,order_item_id,id). C15 menggunakan FK komposit ke C7 jika sumber rework adalah QC.
3. C11 order_handovers wajib memiliki UNIQUE(business_id,order_id,id). C12 menunjuk handover dengan (business_id,order_id,handover_id), sehingga handover dan item harus berada pada order yang sama.
4. C13 incidents tetap memiliki UNIQUE(business_id,order_id,id). C15 harus mempunyai tepat satu sumber pemicu: incident atau quality_check. Jika sumber QC terisi, FK wajib mengikat business+order+item+QC yang sama; jika sumber incident terisi, FK wajib mengikat business+order+incident yang sama. Dua sumber sekaligus atau keduanya NULL ditolak.
5. C3 status transition: PENDING→IN_PROGRESS atau SKIPPED; IN_PROGRESS→COMPLETED; COMPLETED hanya dapat dibuka kembali melalui event REOPENED yang berotorisasi dan transisi ke IN_PROGRESS. SKIPPED tidak dapat diaktifkan ulang; buat snapshot tahap baru bila pekerjaan memang harus diulang. C4 append-only dan perubahan C3+C4 atomik.
6. C7 attempt_number unik per business/order_item dan meningkat atomik. Hasil QC lama tidak ditimpa. C8 finding tetap terkait QC yang sama.
7. Handover kuantitas kumulatif hanya menghitung C11 COMPLETED dan C12 detail aktif; total tidak boleh melampaui kuantitas order. Partial handover tetap default OFF sesuai DEC-093. B10 status, C11/C12, dan event/audit terkait berubah dalam satu transaksi.
8. Full handover, bukan order creation atau partial handover, menjadi pemicu satu kali earning poin E. Rework tidak membuat order/kewajiban pembayaran baru.

**Sisa:** C9/C10 storage lokasi adalah MVP Lanjutan. TECH-VERIFY OPEN untuk constraint, transition, aggregate, race antar-perangkat, dan integration test.

### D — Pembayaran, saldo pelanggan, ledger keuangan

**Putusan:** keputusan sumber transaksi dan reversal berikut menutup D-SOURCE-01; D7/D8 tetap memerlukan executable tests.

#### D16 customer_deposit_transactions
- TOP_UP: wajib source_payment_id, direction IN; source_order_id/reference_transaction_id/deposit_transfer_id NULL.
- PAYMENT: wajib source_order_id, direction OUT; source_payment_id/reference_transaction_id/deposit_transfer_id NULL.
- REFUND: wajib source_order_id, direction IN; alasan/referensi refund harus tercatat. Tidak membuat pembayaran kas masuk kedua kali.
- REVERSAL: wajib reference_transaction_id ke transaksi D16 asal yang belum direversal; direction harus kebalikan transaksi asal; semua source FK selain reference_transaction_id NULL.
- ADJUSTMENT: semua source FK NULL; reason wajib dan hanya dapat dibuat oleh OWNER/approval berwenang; arah IN/OUT eksplisit.
- Setiap transaksi D16 append-only. Saldo deposit = SUM(IN)−SUM(OUT), tidak boleh negatif.

#### D19 customer_credit_transactions
- TOP_UP: wajib source_payment_id, direction IN.
- PAYMENT: wajib source_order_id, direction OUT.
- REVERSAL: wajib reference_transaction_id ke transaksi D19 asal yang belum direversal; direction kebalikan asal.
- ADJUSTMENT: seluruh source FK NULL, reason wajib, owner approval dan audit wajib.
- D19 tidak menggunakan tipe REFUND; koreksi refund mengikuti source order dan alur D12/D16 sesuai sifat saldo yang dikembalikan.
- Saldo credit = SUM(IN)−SUM(OUT), tidak boleh negatif.

#### Transfer dan posting
- D17 COMPLETED membuat tepat dua D16: OUT pada source_deposit_id dan IN pada destination_deposit_id, nominal identik, keduanya mengacu deposit_transfer_id yang sama.
- D19A COMPLETED membuat tepat dua D19 dengan pola OUT/IN identik dan credit_transfer_id yang sama.
- D7 financial_transactions harus mengisi tepat satu dari tujuh source FK yang telah ditetapkan. Setiap source FK memiliki partial UNIQUE ketika tidak NULL; source/type harus cocok. Sumber transfer D21 menghasilkan satu D7 dan tepat dua D8 (OUT akun asal + IN akun tujuan); sumber lain menghasilkan tepat satu D8.
- D8A account_adjustments, D22 owner_funding_transactions, dan D23 cash_counts mengikuti R-FIN-07/DEC-083/084. D23 bukan sumber D7. Cash variance yang disetujui menghasilkan satu D8A CASH_VARIANCE; zero variance tidak menghasilkan posting.
- D4+D5+D6 aggregate tidak boleh melebihi nilai net payment/settlement yang dapat dialokasikan; validasi dan insert allocation atomik. Refund kumulatif tidak boleh melebihi refundable net received.
- D20 supplier_payments adalah cash/financial posting di D; F11 hanya allocation ke purchase dan tidak membuat D7/D8. F23 maintenance cost yang tertaut D10 tidak boleh diposting dua kali.

**Sisa:** D-POST-01, reversal/idempotency, allocation concurrency, refund cap, D22/D23 reconstruction dan migration adalah TECH-VERIFY OPEN, bukan alasan membiarkan source mapping ambigu.

### E — Membership, loyalty, partner credit, promosi

**Putusan:** LOCAL cache/ledger tidak pernah menjadi otoritas untuk grant atau approval pusat. E27/E28 tetap SERVER authoritative; tidak ada FK silang ke E12/E20.

- E9 customer_reward_redemptions dan E21 partner_reward_redemptions menggunakan satu titik debit: hanya saat FULFILLED. APPROVED berarti izin untuk memenuhi, belum berarti poin sudah dipotong. Transisi ke FULFILLED, alokasi lot E10/E22, ledger E7/E17, dan perubahan lot harus atomik.
- PENDING/REJECTED/CANCELLED sebelum debit tidak memotong poin. Pembatalan setelah FULFILLED tidak menghapus ledger; wajib reversal penuh yang merujuk debit asal.
- FEFO memilih lot dengan expires_at paling awal; lot expired/depleted tidak dapat dipakai. Total allocation harus tepat sama dengan snapshot points_required.
- E6/E7 customer points dan E16/E17 partner points hanya earned setelah full handover yang sah dan idempotent. Partial handover, order creation, dan rework tidak menghasilkan earning.
- E13 partner credit hanya menerima grant dengan grant_reference_id server yang tervalidasi; key grant unik. RESTORE/REVERSAL hanya setelah signed central approval diterima dan diverifikasi. Request offline tidak menambah saldo.
- E14/E15 satu order hanya menggunakan satu partner credit sesuai DEC-065. Perubahan aturan E12/E20 tidak mengubah transaksi yang telah disnapshot.
- E26 promotion_communications harus memeriksa B5 marketing consent; membuka WhatsApp tidak sama dengan konfirmasi pesan terkirim. E26→G13 adalah satu-satunya arah referensi sesuai DEC-089.
- Rumus nilai transaksi eligible, earning rate/rounding, serta batas ekonomi poin belum ditetapkan oleh keputusan produk. E seluruhnya MVP Lanjutan; jangan mengunci formula atau menjalankan debit produksi sebelum DEC-OPEN-03 dan aturan poin terkait ditutup.
- E27/E28 menunggu keputusan engine server dan kontrak API H; field/constraint server belum menjadi DDL.

**Sisa:** E-POINT-02 dan E-DB-06 DEFERRED; E-CREDIT-03 bergantung H. Local lifecycle telah diputuskan tetapi TECH-VERIFY OPEN.

### F — Inventory dan aset

**Putusan:** F1–F23 seluruhnya MVP Lanjutan. Tidak ada costing atau unit-conversion engine yang dibangun sebagai prasyarat MVP inti.

1. F3 inventory_movements adalah satu-satunya ledger perubahan stok; movement append-only. F7/F8 purchase tidak menambah stok; hanya accepted F9/F10 receipt membuat F3 IN.
2. F3 harus memiliki tepat satu source FK dari F10 receipt item, F5 usage item, F13 stocktake item, atau F15 adjustment item. Setiap source FK memiliki partial UNIQUE dan source/type/direction harus cocok.
3. F17 UNIQUE(business_id,inventory_movement_id,stock_batch_id). Saat track_batch aktif, jumlah allocation per movement harus sama dengan absolute movement quantity; lot expired/blocked tidak dapat dialokasikan; FEFO dan saldo batch diuji atomik.
4. Tambahkan F3.movement_sequence INTEGER NOT NULL yang monoton per (business_id,inventory_item_id), UNIQUE(business_id,inventory_item_id,movement_sequence). Nilai dialokasikan dalam transaksi yang sama dengan movement.
5. Tambahkan F13.snapshot_movement_sequence INTEGER NOT NULL. Nilai ini adalah watermark movement terakhir yang termasuk dalam system_quantity_snapshot. Perhitungan selisih dan adjustment harus memperhitungkan semua movement setelah watermark; jangan mengurangi stok lagi atas movement yang sudah tercakup snapshot.
6. F12/F13 finalization membekukan snapshot/count. Koreksi dilakukan lewat stocktake/adjustment baru, bukan menimpa histori.
7. Sampai DEC-OPEN-05 ditutup, purchase/receipt/usage harus menggunakan base_unit_code saja; tidak ada konversi implisit paket→unit. Jika konversi kelak disetujui, faktor dan unit asal disimpan sebagai snapshot pada item transaksi.
8. Sampai DEC-OPEN-04 ditutup, unit_cost_snapshot hanya bukti harga perolehan transaksi, bukan keputusan metode valuasi persediaan/COGS. Jangan menyatakan FIFO atau weighted average sebagai metode valuasi. FEFO batch expiry adalah aturan pemilihan lot, bukan metode valuasi.
9. F11 allocation tidak membuat financial posting. D20 yang membuat posting uang keluar; satu payment boleh dialokasikan ke beberapa purchase tanpa total allocation melebihi nominal payment.
10. F23 maintenance cost yang direferensikan ke D10 tidak boleh membuat biaya kedua.

**Sisa:** DEC-OPEN-04/05 tetap OPEN dan membatasi costing/conversion, bukan membatasi spesifikasi movement ledger. F seluruhnya di luar MVP inti. TECH-VERIFY OPEN.

### G — Pengaturan, nota, komunikasi, lampiran, backup/export

**Putusan:** G1–G3 canonical dan G4–G20 memakai kontrak di DOC-033 dengan aturan berikut.

- G3 sequence bersifat monoton per (business_id,document_type,period_key). Alokasi nomor dan insert dokumen dilakukan dalam satu transaksi. Nomor yang sudah committed tidak pernah dipakai ulang. Rollback sebelum commit tidak mengekspos nomor ke pengguna dan boleh mengembalikan counter; gap diperbolehkan, reuse atas dokumen committed dilarang. Nomor baru ditampilkan hanya setelah transaksi commit.
- G6 document_type OTHER tidak boleh digunakan pada MVP. MVP hanya mengizinkan tipe dengan sumber FK eksplisit yang tersedia di Data Dictionary, misalnya ORDER_RECEIPT→B10 order dan PAYMENT_RECEIPT→D3 payment. Satu dokumen tepat satu sumber. Jenis baru wajib menambah FK/whitelist dan test; jangan menggunakan polymorphic source tanpa integritas.
- G8 reminder boleh menyimpan target type/id untuk scheduling non-ekonomi, tetapi target yang berdampak pada status/uang wajib memiliki FK eksplisit atau diproses lewat domain owner. Reminder tidak boleh mengubah ledger.
- G14 attachment yang diimpor disalin ke app-private storage dan checksum diverifikasi sebelum metadata ACTIVE. storage_path adalah relative path internal aplikasi, bukan absolute path dan bukan URI SAF. SAF URI hanya sumber import sementara; persistable permission tidak dianggap pengganti salinan file. Kegagalan copy/checksum membatalkan metadata; orphan file dibersihkan lewat reconciliation job. Jangan menghapus sumber eksternal pengguna tanpa perintah eksplisit.
- G15–G20 menyimpan relasi metadata dan revision; file besar tidak disimpan sebagai BLOB SQLite. Perubahan file memakai revision baru, bukan overwrite histori.
- Backup/restore encryption, key recovery, retention/deletion, dan sync-state reconciliation tetap DEC-OPEN-08/09. Sampai keputusan tersedia, jangan klaim backup terenkripsi atau restore aman; backup cloud/portable untuk rilis luas tetap diblokir. Restore harus staging, checksum, tenant/schema compatibility, dan tidak boleh replay outbox sebagai transaksi baru.
- G21–G25 hanya boleh diberi status siap implementasi setelah keputusan keamanan/retensi dan desain restore diselesaikan. Export data tidak menghapus sumber.

**Sisa:** G-SEQ-01, G-DOC-02, G-FILE-04 diselesaikan oleh DOC-036; G-BACKUP-05/G-RESTORE-06 tetap OPEN/DEFERRED; index TECH-VERIFY OPEN.

### H — Integrasi pusat, lisensi, approval, sync

**Putusan:** H-L01–H-L08 difinalkan sebagai kontrak LOCAL SQLite/Room; H7–H36 tetap engine-independent specification, bukan server DDL.

- H-L01 request_idempotency_key UNIQUE per business. Approval registrasi tidak otomatis mengaktifkan lisensi.
- H-L02 license_cache hanya menyimpan signed snapshot. Cache tidak memberi hak jika signature, version, expiry, atau trust key tidak valid. Version tidak boleh mundur. Grace period/offline staleness tetap menunggu DEC-OPEN-06/07/API security decision; default fail-closed untuk entitlement yang tidak dapat diverifikasi.
- H-L03 queue tidak mengubah saldo/entitlement. H-L03 request dan H32 signed decision terpisah; apply decision idempotent.
- H-L04 sync_operations memiliki UNIQUE(business_id,idempotency_key) dan payload_hash SHA-256 canonical. Key sama+hash sama dedupe; key sama+hash berbeda conflict. Domain mutation dan outbox insert satu transaksi. Retry exponential backoff+jitter menggunakan satu retry engine.
- H-L05 cursor maju hanya dalam transaksi yang sama dengan commit seluruh page/stream; gagal satu page tidak memajukan cursor.
- H-L06 conflict menyimpan snapshot lokal/server immutable. Maksimal satu conflict OPEN untuk business+operation+entity; resolusi menambah outcome, bukan menimpa payload. Tidak ada LWW untuk uang, poin, kredit, lisensi, approval, dan histori.
- H-L07 central_announcement_cache memakai UNIQUE(announcement_id,announcement_version), snapshot content/target, content_hash, signature, signing_key_id/algorithm, server_updated_at, cached_at, valid_from, expires_at, withdrawn_at. Hanya konten dengan signature dan window valid yang boleh ditampilkan sebagai trusted announcement. Withdraw soft; jangan delete jika ACK/audit masih merujuk.
- H-L08 announcement_acknowledgement_queue memakai UNIQUE(announcement_id,announcement_version,user_id) dan UNIQUE(idempotency_key). ACKNOWLEDGED hanya setelah konfirmasi server; sent_at bukan ACK. Retry dikelola H-L04. User ID lokal tidak boleh dianggap identitas user server tanpa mapping authenticated API.
- H34 central_announcements wajib menambah announcement_version, canonical content format/hash, signing_key_id, signature_algorithm, content_signature, server_updated_at, published/valid window, withdrawn_at, dan version immutability. Update konten membuat version baru.
- H35 announcement_targets harus mengganti target_reference_id polimorfik dengan typed nullable FK (package_id, central_business_id, partner_id) dan CHECK tepat satu sesuai target_type; ALL tidak memiliki target FK. Target type yang belum punya parent entity di inventory tidak boleh diaktifkan.
- H36 wajib unique per announcement/version/business/user. Gunakan partial unique indexes terpisah untuk user-specific ACK dan business-level ACK ketika user_reference_id NULL; UNIQUE biasa yang mengandung NULL tidak cukup.
- Tidak ada FK LOCAL↔SERVER. H-SERVER authorization wajib tenant-aware. RLS atau service-layer authorization belum dipilih.
- DEC-058 PostgreSQL, hosting, API endpoint/payload/version, authentication, signing-key lifecycle, dan offline grace tetap DEFERRED. Jangan membuat DDL PostgreSQL, migration server, atau mengklaim sync end-to-end siap.

**Sisa:** H LOCAL SPECIFICATION-RESOLVED, TECH-VERIFY OPEN. H SERVER BLOCKED BY intentional infrastructure/API decisions; bukan blocker MVP lokal offline-first.

## 4. Urutan implementasi yang disarankan

1. **A (M1 security/identity):** pulihkan schema export Room v5; A6 audit_logs dan constraint DEC-091; migration/test; A7 onboarding sesuai milestone.
2. **B (MVP order):** implementasi B1–B13, idempotency dan snapshot; B14/B15 ditunda.
3. **C (MVP production):** implementasi C1–C8 dan C11–C15 sesuai milestone; C9/C10 ditunda.
4. **D (MVP finance bertahap):** implementasi berdasarkan milestone keuangan, dimulai sumber pembayaran/ledger dan baru lanjut deposit/credit/cash count/owner funding; jangan mengaktifkan UI sebelum invariant source/posting diuji.
5. **G (receipt/settings):** G1–G6 yang dibutuhkan nota, snapshot historis dan G3 atomic numbering; attachment/backup/export sesuai milestone terpisah.
6. **E, F, H:** MVP Lanjutan. E/H server menunggu API/backend; F menunggu DEC-OPEN-04/05 untuk costing/conversion. Desain tidak boleh menghambat MVP inti.

## 5. Gerbang TECH-VERIFY per domain

Satu domain hanya PASS bila semua yang relevan dibuktikan:
- Fresh schema dan migration dari baseline yang benar; Room schema export cocok dengan Entity/migration.
- FK aktif; tenant-negative dan parent candidate key test.
- Semua PK/UNIQUE/CHECK/nullability/default/index/referential action diverifikasi.
- Agregat dan transaksi diuji pada kegagalan parsial, retry, dua proses/perangkat, dan rollback.
- Ledger dapat direkonstruksi dari event sumber; tidak ada double-post.
- Append-only dan snapshot immutability diuji.
- Test operasional serta uji Android fisik pada milestone terkait.
- Bukti CI/run dan commit SHA dicatat. APK build success tidak menggantikan tes database.

## 6. Putusan akhir

| Domain | Spesifikasi setelah DOC-036 | Batas yang tersisa |
|---|---|---|
| A | RESOLVED untuk kontrak A1–A7/A11 | A6/A7 dan constraint belum seluruhnya diimplementasi; TECH-VERIFY OPEN |
| B | RESOLVED untuk B1–B15 | B14/B15 lanjutan; TECH-VERIFY OPEN |
| C | RESOLVED termasuk candidate key dan source QC | Aggregate/state/concurrency tests; TECH-VERIFY OPEN |
| D | RESOLVED termasuk source mapping deposit/credit | Ledger/posting/rollback/concurrency tests; TECH-VERIFY OPEN |
| E | RESOLVED untuk lifecycle dan source-of-truth boundary | Formula poin dan server contract deferred; TECH-VERIFY OPEN |
| F | RESOLVED untuk movement/source/cutoff | Costing/unit conversion OPEN; semua F lanjutan |
| G | RESOLVED untuk sequence, document source, attachment path | Backup encryption/key recovery/retention deferred; TECH-VERIFY OPEN |
| H | LOCAL RESOLVED; SERVER engine-independent | Backend/API/auth/signature/deployment deferred; server DDL blocked |

**Kesimpulan:** spesifikasi fisik A–H telah ditutup pada tingkat keputusan teknis yang dapat dibuat tanpa menebak kebijakan produk/infrastruktur. Ini bukan global schema freeze dan bukan TECH-VERIFY PASS. Implementasi executable tetap harus dilakukan per milestone, dimulai dari A lalu B/C/D dan bagian G yang menjadi dependency.

### Koreksi presisi DEC-108 — reversal ledger deposit/kredit

Untuk D16 dan D19, reversal MVP adalah reversal penuh (partial reversal tidak didukung pada tahap ini):
- UNIQUE partial pada (business_id,reference_transaction_id) untuk transaksi REVERSAL, sehingga satu transaksi asal tidak dapat dibalik dua kali.
- Nilai amount reversal harus sama dengan amount transaksi asal; direction harus kebalikan; deposit_id/credit_id dan business_id harus sama.
- Transaksi asal harus belum memiliki reversal. Kedua transaksi tetap append-only.
- Jika kebutuhan bisnis kelak memerlukan reversal parsial/berulang, itu memerlukan model reversal allocation terpisah dan keputusan baru; jangan melonggarkan unique constraint diam-diam.

### Koreksi batas posting D16/D19 — tidak membuat cash posting kedua

D16/D19 adalah ledger saldo pelanggan, bukan ledger kas:
- D16/D19 TOP_UP hanya mereferensikan D3 payment yang sudah dikonfirmasi dan diposting; D16/D19 tidak membuat D7 atau D8 tambahan.
- D16/D19 PAYMENT hanya mengurangi saldo deposit/credit untuk kewajiban order; tidak membuat penerimaan kas baru.
- D17/D19A transfer hanya memindahkan saldo liability antar akun pelanggan; tidak membuat D7/D8.
- D16 REFUND adalah pengembalian nilai ke saldo deposit (IN), bukan pembayaran kas keluar. Refund kas nyata tetap melalui D12 refund dan satu posting D7/D8.
- Reversal/adjustment saldo pelanggan tidak boleh otomatis membuat cash posting. Jika ada perpindahan uang nyata, harus melalui source finansial D3/D12/D8A yang sesuai.

### Batas residual tambahan Domain H SERVER
H22 subscription_invoice_items masih memiliki gap field-level: snapshot nama/jenis paket/add-on, quantity, tax/discount basis, dan rekonsiliasi line_total belum ditetapkan lengkap pada Data Dictionary. Ini tetap OPEN bersama pemilihan engine/API/auth; jangan membuat DDL H22 dengan field asumsi. Keputusan DOC-036 untuk H34–H36 menutup bentuk persyaratan announcement/target/ACK saja, bukan seluruh schema H7–H36.

### Koreksi enum transfer ledger D16/D19 — DEC-108

Kedua ledger harus memiliki transaction_type TRANSFER karena D17/D19A menghasilkan pasangan entry:
- D16: tambah TRANSFER. Baris TRANSFER wajib memiliki deposit_transfer_id, amount sama dengan header D17, satu OUT pada source_deposit_id dan satu IN pada destination_deposit_id. source_payment_id, source_order_id, reference_transaction_id NULL.
- D19: tambah TRANSFER. Baris TRANSFER wajib memiliki credit_transfer_id, amount sama dengan header D19A, satu OUT pada source_credit_id dan satu IN pada destination_credit_id. source_payment_id, source_order_id, reference_transaction_id NULL.
- D17/D19A header dan tepat dua ledger entry TRANSFER wajib commit atomik; status header COMPLETED hanya bila pasangan lengkap dan konsisten. Transfer bukan D7/D8 cash posting.

### Koreksi integrasi D5/D6 dengan ledger deposit/kredit — DEC-108

- Setiap D5 payment_deposit_allocations menunjuk tepat satu D16 TOP_UP melalui deposit_transaction_id; business_id, payment_id = D16.source_payment_id, dan allocated_amount = D16.amount harus cocok. UNIQUE(business_id,deposit_transaction_id) mencegah satu ledger top-up dialokasikan dua kali.
- Setiap D6 payment_credit_allocations menunjuk tepat satu D19 TOP_UP melalui credit_transaction_id; business_id, payment_id = D19.source_payment_id, dan allocated_amount = D19.amount harus cocok. UNIQUE(business_id,credit_transaction_id) mencegah satu ledger top-up dialokasikan dua kali.
- Terapkan partial UNIQUE (business_id,source_payment_id,deposit_id) pada D16 baris TOP_UP dan partial UNIQUE (business_id,source_payment_id,credit_id) pada D19 baris TOP_UP. Ini mencegah retry menggandakan top-up ke akun yang sama, tetapi tetap mengizinkan satu payment dibagi ke beberapa akun.
- Konfirmasi D3, D5/D6 allocation, D16/D19 TOP_UP, dan settlement harus atomik. Gagal pada salah satu langkah me-rollback seluruh proses. D5/D6 dan D16/D19 tidak menghasilkan D7/D8 tambahan.


### Addendum DEC-159 — D4 cross-customer approval

D4 menyimpan approval_required, allocation_status, requested_by_user_id, approved_by_user_id, approved_at, dan approval_reason. Alokasi lintas pelanggan/payer berbeda dibuat PENDING dan mereservasi nominal; tidak dihitung pada B10.payment_status sampai Owner menyetujui. Rejection melepas reservasi tanpa menghapus histori. Approval/rejection, D4 state, B10 recalculation, settlement, dan A6 audit satu transaksi atomik. Owner boleh menjadi requester dan approver pada usaha satu orang; identitas keduanya tetap disimpan. M5-A menolak cross-customer; M5-B mengaktifkan mekanisme ini. Ini menutup kontrak spesifikasi D-ALLOC-01; TECH-VERIFY tetap OPEN.


### Addendum DEC-160–162 — state constraints, D20 dependency, seed

- D4 PENDING/CONFIRMED mereservasi nominal; hanya CONFIRMED masuk B10.payment_status. REJECTED/REVERSED melepas reservasi. CHECK approval_required mengikuti DEC-160.
- D7.supplier_payment_id adalah reserved nullable tanpa FK dan wajib NULL sampai F6/D20 tersedia. D20 tidak dibuat sebagai placeholder; migration masa depan menambahkan composite FK melalui rebuild D7.
- v11→v12 seed CASH_MAIN + CASH method per business. v13→v14 seed dua default G4/G5 template versions. Seed adalah konfigurasi minimum, bukan transaksi dummy.
- D17 transfer_number menggunakan G3 DEPOSIT_TRANSFER sesuai DEC-157.
