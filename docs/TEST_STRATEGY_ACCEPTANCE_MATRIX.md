# DOC-012 — Test Strategy & Acceptance Matrix

**Status:** RECOVERED / TEST GOVERNANCE BASELINE. Test case rinci dibuat bersama implementasi milestone.

## Tujuan dan lapisan
Membuktikan requirement, business rules, integritas data, security dan UX pada Android nyata. AI Studio report bukan bukti kelulusan.

| Lapisan | Fokus | Bukti |
|---|---|---|
| Unit | kalkulasi, validator, status, permission | hasil unit test |
| DAO/Room | query, constraint, transaction, migration | DB/instrumented test, schema |
| Integration | repository/use case, atomic flows | integration test |
| UI | state, navigasi, validasi | UI test/evidence |
| Device manual | keyboard, insets, printer, file picker, offline, restart | checklist perangkat + APK |
| Security | unauthorized action, PIN, tenant isolation | negative test |
| Recovery | backup/restore, corruption, interrupted migration | test evidence |

## Matriks keterlacakan awal
| Requirement | Rule/domain | Test ID |
|---|---|---|
| Setup business+owner atomik | A | TC-ONB-001 |
| PIN bukan plaintext | Security | TC-SEC-001 |
| Member number unique per business | B | TC-CUS-001 |
| Telepon nullable/non-unique | B | TC-CUS-002 |
| Archive customer bertransaksi | B | TC-CUS-003 |
| Customer notes/preferences/follow-ups are linked to one customer and tenant | B | TC-CRM-001 |
| Preferences are suggestions and never auto-apply to a new order | B | TC-CRM-002 |
| Follow-up reminders can be scheduled/completed/cancelled without duplicate delivery | B | TC-CRM-003 |
| Harga master berubah, histori tetap | Snapshot | TC-SRV-001 |
| Multi-item order atomik | B | TC-ORD-001 |
| Retry/double tap idempotent | Idempotency | TC-ORD-002 |
| Revision menyimpan alasan/histori | B | TC-ORD-003 |
| Workflow transition valid | C | TC-PRD-001 |
| QC fail menghasilkan rework | C | TC-QC-001 |
| Handover tidak melebihi item qty | C | TC-HND-001 |
| Partial/multiple payment benar | D | TC-FIN-001 |
| Deposit/saldo titipan usage bukan cash receipt | D | TC-FIN-002 |
| Satu proses multi-metode memiliki satu settlement group dan tidak double post | D | TC-FIN-003 |
| Satu pembayaran dialokasikan lintas order dan customer; payer berbeda dari debtor | D | TC-FIN-004 |
| Kelebihan pembayaran dikembalikan atau masuk saldo titipan, bukan revenue | D | TC-FIN-005 |
| Deposit dan saldo titipan terpisah, transfer owner-approved atomik | D | TC-FIN-006 |
| Credit limit, due date, reminder, write-off dan repayment kembali benar | D | TC-FIN-007 |
| Multi-account, expense, account transfer, cash deposit/withdrawal seimbang | D | TC-FIN-008 |
| Account adjustment append-only dengan reason/actor/reference/audit | D | TC-FIN-009 |
| Refund penuh/sebagian tidak melebihi payment net yang refundable | D | TC-FIN-010 |
| Receipt snapshot immutable | G | TC-RCP-001 |
| Restore gagal tidak merusak DB aktif | Security/backup | TC-BKP-001 |
| Sync retry tidak menggandakan | H | TC-SYNC-001 |

ID di atas adalah penanda traceability awal, bukan klaim test telah dibuat atau dijalankan.

## Skenario negatif
Input kosong/format salah/negatif/batas; save failure; force close saat operasi; offline sebelum/saat/setelah save; timeout setelah server menerima; retry/double tap; user switch; permission revoked; storage penuh; lampiran hilang/korup; migration lama; restore invalid; timezone/day boundary; dataset besar; multi-customer allocation mismatch; payer/debtor mismatch; settlement partial failure; duplicate posting; transfer one-sided failure; adjustment without reason; refund exceeding refundable amount.

## Release gate
**M0:** build aktual, install/launch, navigasi, secrets tidak masuk repo.
**M1:** fresh install, setup, PIN salah/mismatch, force close/reopen, DB error retry, keyboard/rotasi.
**M2:** member number, phone nullable, duplicate handling, CRM linkage, archive, catalog CRUD/snapshot.
**M3:** multi-item calculation, idempotency, revision/cancel history, offline/restart.
**M4:** state transition, QC/rework, partial/full handover cap, point timing.
**M5:** all configurable methods; mixed-method settlement grouping; partial/full; cross-order/cross-customer and third-party payer; receivable limit/due date/write-off; deposit/saldo titipan and transfers; refunds; multiple cash/bank/e-wallet accounts; expenses; inter-account transfers/deposit/withdrawal; audited adjustment; receipt snapshot, PDF/WhatsApp/printer.
**M6:** DB+attachment backup, manifest/checksum, valid/invalid restore, no duplicate sync.

## Pelaporan
Catat commit SHA, APK version, device/Android, langkah, expected/actual, PASS/FAIL/BLOCKED/NOT RUN, logs/artifacts, severity. Jangan menyebut PASS hanya karena test source ada; jangan klaim CI lulus tanpa workflow run aktual; uji fisik tidak digantikan unit test.

## Severity
Blocker: kehilangan/korupsi data, tenant leak, duplicate ledger, bypass security. Critical: alur utama atau kalkulasi finansial salah. Major: fungsi penting gagal. Minor: gangguan UI dengan workaround. Trivial: kosmetik. Blocker/critical terbuka menghentikan release.
