# DOC-015 — Open Issues & Risk Register

**Status:** RECOVERED / INITIAL REGISTER. Prioritas merupakan triase awal; probabilitas belum dikuantifikasi.

## Skala
P1 blocker: menghambat milestone aktif/berisiko data atau security. P2 high: tutup sebelum domain dirilis. P3 medium: boleh ditunda dengan mitigasi. P4 low.

## Database dan DDL
| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-DB-01 | DDL Domain A/B belum direkonsiliasi dengan Room aktual | P1 | Audit per tabel/kolom; arsip SQL jangan dieksekusi langsung |
| R-DB-02 | Konflik ERD/dictionary Domain B pada notes/preferences/follow-ups/consents/services/fees | P1 | Tetapkan kontrak tabel sebelum migration |
| R-DB-03 | Baseline ERD/DD 172 identitas fisik (140 LOCAL+32 SERVER; 171 nama); `app_update_records` masih kandidat tidak disahkan; detail field/relasi belum diverifikasi | P1 | Selesaikan field A8–A10/G1–G3, H-L07/H-L08, seluruh PK/FK, index, constraint, dan migration; kandidat app_update_records tetap di luar DDL |
| R-DB-11 | Konflik ownership cache/approval queue dan batas Domain E/H | P1 | CLOSED — owner dan daftar ERD/DD telah diselaraskan; audit field/constraints dilanjutkan pada R-DB-03 dan R-DB-09 |
| R-DB-04 | DDL services membutuhkan service_categories; dependency historis tidak lengkap | P2 | Dependency order + FK test |
| R-DB-05 | owner_name/phone berpotensi terduplikasi pada business dan user | P2 | Tetapkan source of truth |
| R-DB-06 | Timestamp ISO TEXT vs INTEGER epoch ms | P1 | Pertahankan Room Long/INTEGER sampai keputusan/migration |
| R-DB-07 | Composite tenant FK/index belum tervalidasi semua tabel | P1 | Audit relasi tenant |
| R-DB-08 | Migration destruktif berisiko hilangkan data | P1 | Migration eksplisit, backup/preflight, upgrade test |
| R-DB-09 | Definisi kolom H-L07/H-L08 belum didukung sumber rinci; field pengaturan G sudah dipilih tetapi constraint fisik belum diverifikasi | P1 | Tetapkan kolom H-L07/H-L08 dari kebutuhan; audit PK/FK, CHECK, unique, index, dan atomic sequence allocation G3; `app_update_records` tetap deferred |

## Produk dan transaksi
| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-PROD-01 | Acceptance per fitur belum lengkap | P1 | Tutup sebelum fitur terkait |
| R-PROD-02 | Default workflow produksi belum dipilih | P2 | Putuskan sebelum M4 |
| R-PROD-03 | Perubahan order/harga/diskon merusak histori | P1 | Revision append-only + reason + snapshot |
| R-PROD-04 | Retry/double tap menggandakan order/kredit | P1 | Idempotency + unique constraint |
| R-PROD-05 | Handover melebihi kuantitas | P1 | Atomic allocation + validation |
| R-PROD-06 | Order/payment status tercampur | P1 | State machine terpisah |
| R-PROD-07 | Deposit/credit usage salah dihitung sebagai cash-in | P1 | Pisahkan payment, allocation, ledger, posting akun |
| R-PROD-08 | Refund/adjustment membuat saldo tidak konsisten | P1 | Reversal + approval |
| R-PROD-09 | Template baru mengubah receipt historis | P2 | Immutable receipt snapshot |
| R-PROD-10 | WhatsApp dibuka tetapi pesan belum terkirim | P2 | Status komunikasi terpisah |
| R-PROD-11 | Kredit/poin mitra double count/abuse | P2 | FEFO, idempotency, approval, anti-double-count |
| R-FIN-01 | Pembayaran lintas pesanan/pelanggan belum memiliki kontrak batch settlement dan identitas payer terstruktur | P1 | Verifikasi payment grouping, payer/customer reference, dan composite tenant FK sebelum DDL |
| R-FIN-02 | Transfer saldo titipan/customer credit antar pelanggan belum memiliki ledger/table yang jelas | P1 | Rancang debit-kredit atomik untuk deposit dan saldo titipan secara terpisah |
| R-FIN-03 | Koreksi saldo akun belum memiliki sumber transaksi/entitas adjustment yang eksplisit | P1 | Rancang adjustment append-only dengan alasan, aktor, referensi, dan posting seimbang |
| R-FIN-05 | Definisi kolom `account_transfers` kehilangan nama beberapa kolom | CLOSED — 10 Des 2026 | Spesifikasi 13 kolom telah dipulihkan dari transkrip Rancang Aplikasi Laundry (29) dan diselaraskan di Data Dictionary, ERD, serta Master Table Inventory. DDL, composite FK, CHECK/UNIQUE, index, atomicity, dan idempotency tetap diaudit sebagai gap teknis Domain D; penutupan isu ini hanya untuk pemulihan definisi kolom. |
| R-FIN-06 | Credit limit per customer disetujui tetapi belum memiliki field/tabel di Data Dictionary | P1 | Tentukan lokasi schema limit dan representasi tanpa batas sebelum DDL |
| R-FIN-07 | Kas kecil dan transaksi pemilik (setoran/prive/pengembalian modal/pinjaman/pembayaran kembali) telah disetujui sebagai MVP tetapi belum direpresentasikan lengkap pada sumber ledger Domain D | P1 | Tentukan pemodelan akun kas kecil, tipe kejadian keuangan, identitas owner, dan posting ledger tanpa mencampur pendapatan, biaya, ekuitas, dan kewajiban |
| R-FIN-04 | Klasifikasi tabel D5, D6, D13–D19 sebagai MVP Inti | CLOSED | Sudah diselaraskan pada Data Dictionary; tetap periksa konsistensi bila domain D direvisi |

## Security, privacy, backup
| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-SEC-01 | Parameter PBKDF2/backoff/auto-lock belum final | P2 | Threat review dan parameter test |
| R-SEC-02 | Permission hanya di UI dapat dilewati | P1 | Enforce repository/use case; negative tests |
| R-SEC-03 | Backup/file bocor atau korup | P1 | Encryption design, checksum, staging restore |
| R-SEC-04 | Log membocorkan PIN/token/PII | P2 | Redaction + log audit |
| R-SEC-05 | Perangkat hilang/owner lupa PIN belum punya recovery final | P2 | Recovery dan device revoke |
| R-SEC-06 | Retensi/penghapusan PII belum final | P2 | Tetapkan sebelum rilis luas |

## Sync dan pusat
| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-SYNC-01 | Endpoint/payload/error schema belum final | P3 sampai sync | Bekukan kontrak sebelum implementasi |
| R-SYNC-02 | Last-write-wins global merusak ledger/approval | P2 | Conflict policy per entity |
| R-SYNC-03 | Pending approval dianggap approved | P1 fitur mitra | Status pending eksplisit |
| R-SYNC-04 | Timeout retry menggandakan operasi | P1 fitur sync | Stable operation ID |
| R-SYNC-05 | business_id payload dapat dimanipulasi | P1 | Tenant dari auth server |
| R-SYNC-06 | Backend/hosting/database pusat belum dipilih | P3 | Tunda hingga kebutuhan siap |

## UX/perangkat
| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-UX-01 | Keyboard/insets menutupi tombol | P2 | Uji HP fisik |
| R-UX-02 | UI tablet/HP tidak adaptif | P2 | Uji ukuran dan orientasi |
| R-UX-03 | Performa buruk pada RAM 4 GB | P2 | Paging/lazy load/batasi gambar |
| R-UX-04 | Kompatibilitas printer Bluetooth | P3 | Daftar perangkat uji + fallback PDF |
| R-UX-05 | Offline/error state membingungkan | P2 | State eksplisit dan retry aman |

## Inventory dan ekspansi
| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-INV-01 | FIFO vs weighted average belum dipilih | P3 | Putuskan sebelum valuation |
| R-INV-02 | Konversi satuan belum final | P3 | Unit dasar + rasio integer |
| R-INV-03 | Konsumsi chemical otomatis per kg tanpa data empiris | P3 | Jangan otomasi MVP |
| R-EXP-01 | Ekspansi kafe/resto memperlebar scope | P3 | Tetap visi jangka panjang |

## Urutan penutupan
Sebelum M2/M3: R-DB-01/02/06/07/08, R-PROD-01/03/04, R-SEC-02. Sebelum M4/M5: R-PROD-02/05/06/07/08/09/10. Sebelum M6: R-SEC-03/04/05/06. Sebelum sync: seluruh R-SYNC. Sebelum inventory: R-INV. Owner/target date diisi saat isu masuk milestone; jangan mengarang penanggung jawab.


## Konfigurasi proyek
| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-APP-01 | Perubahan applicationId yang sebelumnya ditandai konflik | CLOSED — pengguna mengonfirmasi nilai applicationId saat ini sudah sesuai; nilai repository dicatat di DEC-076. | Tidak ada tindakan terbuka kecuali pengguna memberi keputusan baru. |
