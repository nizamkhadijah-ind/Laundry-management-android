# Open Issues and Next Steps

Status: daftar kerja rekonstruksi per 2026-12-08.

## P0 — Sebelum DDL final
1. Domain D settlement: audit 21 tabel satu per satu; pisahkan receipt aktual dari deposit/credit use; tentukan identity tindakan settlement; atomicity, idempotency, concurrency, reversal, partial failure, status server pending. Jangan mengubah inventory tanpa bukti dan persetujuan.
2. Supplier payment: satu sumber cash/bank movement; purchase allocation tidak membuat mutasi kedua.
3. Inventory conversion: base unit, rational factor, snapshot unit/factor; FIFO vs weighted average masih open.
4. Promotion/communication: satu log umum, tanpa duplikasi; consent dan audience snapshot.
5. Polymorphic reference: whitelist type, validasi existence dan tenant; tentukan FK/trigger/application validation untuk SQLite dan PostgreSQL.
6. Domain E authority: tandai tabel lokal sebagai cache/projection/pending command/outbox; server authority; rekonsiliasi inventory/ERD/physical spec.
7. MVP classification: audit G/H per tabel; rekonsiliasi CRM M2 vs Chat 21; inventory MVP vs roadmap; jangan anggap 69/95/7 final.
8. DDL gate: PK/FK, index/check/unique, delete policy, tenant, idempotency scope, snapshot schema, migration compatibility.

## P1 — Sebelum implementasi produksi
9. DB-002: putuskan PostgreSQL sebagai backend database final atau tidak.
10. DB-007: pilih/uji enkripsi Room pada perangkat sasaran.
11. DB-008: pilih KDF dan parameter recovery password pada tablet 4 GB.
12. DB-009: pilih framework backend.
13. DB-012: detail reversal tiap ledger.
14. Retention data/audit/attachment/backup.
15. Lisensi: cache entitlement, masa offline, invalidation.
16. API payload compatibility dan masa dukungan versi lama.
17. Attachment security dan lifecycle.
18. Restore staging/atomic swap, pertahankan operation ID tanpa replay.

## P2 — Implementasi bertahap
19. Matriks dependensi tabel dan urutan schema.
20. Kelompok migration Room/PostgreSQL.
21. Klasifikasi MVP per tabel.
22. Unit/integration tests untuk constraints, ledger, atomicity, idempotency, migration, sync.
23. Uji perangkat fisik RAM 4 GB: daftar panjang, batch, backup/restore, attachment, offline sync.
24. Acceptance criteria per milestone.

## Urutan kerja
1. Verifikasi file sumber repo dan indeks sumber per isu.
2. Tutup settlement Domain D.
3. Tutup supplier payment dan inventory conversion.
4. Tutup promotion communication dan polymorphic reference.
5. Rekonsiliasi Domain E authority serta G/H MVP.
6. Bekukan physical specification A–H.
7. Buat dependency matrix dan migration plan.
8. Baru buat prompt AI Studio untuk schema tahap pertama, bukan 171 tabel sekaligus.

## Kriteria CLOSED
Isu hanya CLOSED bila keputusan eksplisit, sumber/tahap tercatat, dampak inventory/ERD/physical spec diperiksa, konflik selesai, dan jika implementasi terkait tersedia bukti test/build/perangkat.