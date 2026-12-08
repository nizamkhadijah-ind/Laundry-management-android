# Open Issues and Next Steps

Status: daftar kerja rekonstruksi per 2026-12-08.
Audit lintas modul putaran 01: docs/recovery/CROSS_MODULE_CONSISTENCY_AUDIT_01.md.

## P0 — Sebelum DDL final
1. Domain D settlement: audit 21 tabel satu per satu; pisahkan receipt aktual dari deposit/credit use; tentukan identity tindakan settlement; atomicity, idempotency, concurrency, reversal, partial failure, status server pending.
2. Order revision setelah DP: aturan perubahan harga/berat/diskon/biaya, otorisasi, snapshot revisi, sisa tagihan, dan perlakuan selisih naik/turun.
3. Pembatalan setelah produksi: state transition, pekerjaan yang sudah dilakukan, biaya/kompensasi, item-level cancellation, stok/bahan terpakai, dan refund.
4. Serah terima parsial: state item/order, aturan lunas atau override, pembayaran per order/item, kompensasi, dan kelayakan poin hanya setelah order penuh diserahterimakan.
5. Supplier payment: satu sumber cash/bank movement; purchase allocation tidak membuat mutasi kedua.
6. Batas inventory MVP: inventaris/penerimaan stok tetap MVP Lanjutan; tentukan cara mencatat sumber barang tanpa mengasumsikan supplier/payables lengkap yang berada di Roadmap.
7. Inventory conversion: base unit, rational factor, snapshot unit/factor; FIFO vs weighted average masih open.
8. Domain E authority: tandai tabel lokal sebagai cache/projection/pending command/outbox; server authority; rekonsiliasi inventory/ERD/physical spec.
9. Offline central credit: aturan order ketika verifikasi kredit pending/offline, reservasi/konsumsi/expiry/reversal, dan pencegahan double spend.
10. Permission sensitif: matriks izin per aksi, owner exception, re-authentication/PIN, audit, dan validasi di business logic.
11. Snapshot registry: daftar konfigurasi yang disnapshot (tarif, formula, diskon, workflow, template nota, identitas/logo, aturan poin) dan versi schema snapshot.
12. Promotion/communication: satu log umum, tanpa duplikasi; consent dan audience snapshot.
13. Polymorphic reference: whitelist type, validasi existence dan tenant; tentukan FK/trigger/application validation untuk SQLite dan PostgreSQL.
14. DDL gate: PK/FK, index/check/unique, delete policy, tenant, idempotency scope, snapshot schema, migration compatibility.

## P1 — Sebelum implementasi produksi
15. DB-002: putuskan PostgreSQL sebagai backend database final atau tidak.
16. DB-007: pilih/uji enkripsi Room pada perangkat sasaran.
17. DB-008: pilih KDF dan parameter recovery password pada tablet 4 GB.
18. DB-009: pilih framework backend.
19. DB-012: detail reversal tiap ledger.
20. Backup MVP: tentukan target penyimpanan lokal/ekspor, alur lintas perangkat tanpa Google Drive, KDF/recovery envelope, retensi, migrasi backup, dan validasi attachment.
21. Sync pusat vs cloud sync: spesifikasi API, payload, retry, idempotency, conflict, server authority, masa offline, dan compatibility; pertahankan cloud sync seluruh data/Google Drive sebagai Roadmap.
22. Panel admin pusat: batas modul, permission, audit, dan data yang dapat dikelola; jangan melebar menjadi web operasional laundry.
23. Retention data/audit/attachment/backup.
24. API payload compatibility dan masa dukungan versi lama.
25. Attachment security dan lifecycle.
26. Restore staging/atomic swap, pertahankan operation ID tanpa replay.

## P2 — Implementasi bertahap
27. Matriks dependensi tabel dan urutan schema.
28. Kelompok migration Room/PostgreSQL.
29. Klasifikasi MVP per tabel, konsisten dengan klasifikasi produk MVP v1.0.
30. Unit/integration tests untuk constraints, ledger, atomicity, idempotency, migration, sync.
31. Uji perangkat fisik RAM 4 GB: daftar panjang, batch, backup/restore, attachment, offline sync.
32. Acceptance criteria per milestone.

## Urutan kerja
1. Lanjutkan audit domain per domain tanpa menulis DDL.
2. Tutup Domain D settlement dan order revision/cancellation/partial handover.
3. Tutup batas inventory MVP dan supplier payment.
4. Tutup offline credit/partner points dan authority Domain E.
5. Tutup permission, snapshots, backup, dan sync boundaries.
6. Rekonsiliasi klasifikasi MVP per tabel A–H dengan klasifikasi produk.
7. Bekukan physical specification A–H.
8. Buat dependency matrix dan migration plan.
9. Baru buat prompt AI Studio untuk schema tahap pertama, bukan 171 tabel sekaligus.

## Kriteria CLOSED
Isu hanya CLOSED bila keputusan eksplisit, sumber/tahap tercatat, dampak inventory/ERD/physical spec diperiksa, konflik selesai, dan jika implementasi terkait tersedia bukti test/build/perangkat.