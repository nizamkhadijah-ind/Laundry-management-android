# DOC-003 — MVP Scope & Acceptance Criteria

**Status:** RECOVERED / CONSOLIDATED BASELINE. Acceptance rinci per fitur dilengkapi bersama milestone terkait.

## 1. Tujuan
MVP menyediakan operasional laundry offline-first pada Android. Setiap milestone harus dapat dibangun dan diuji terpisah, menjaga data lama, memiliki loading/empty/error/offline state, dan diuji pada perangkat fisik. Target awal perangkat RAM 4 GB; hindari pemrosesan berat dan pemuatan data sekaligus.

## 2. Milestone dan batas penerimaan
| Milestone | Cakupan | Gate utama |
|---|---|---|
| M0 Foundation | Struktur Android, identitas, tema, navigasi, Room, DI | Install, launch, navigasi stabil |
| M1 Identity | Setup usaha, owner, PIN, onboarding/recovery | Transaksi setup atomik; tidak ada owner ganda; PIN mentah tidak disimpan |
| M2 Customer & catalog | Pelanggan, nomor member, CRM sederhana, kategori/layanan/varian/biaya | Validasi CRUD, tenant scope, histori pelanggan |
| M3 Orders | Multi-item, nomor order, kalkulasi, snapshot, revisi | Idempotent; kalkulasi benar; retry tidak menggandakan |
| M4 Production & QC | Workflow, QC, rework, packing, handover | Transisi valid; handover tidak melebihi kuantitas |
| M5 Payment & receipts | DP, pembayaran sebagian/lunas, histori, nota digital/PDF/WhatsApp/printer | Posting atomik; receipt snapshot |
| M6 Backup & reports | Backup/restore, reminders, laporan dasar | Integritas backup/restore; laporan dari data nyata |

Sinkronisasi penuh, admin pusat, lisensi, program mitra dan multi-device tidak dipaksakan ke MVP lokal awal.

## 3. Ruang lingkup
**MVP operasional:** setup satu usaha/perangkat utama; owner/PIN; dashboard data nyata; pelanggan; nomor member ditetapkan manual oleh Owner (DEC-139); CRM terintegrasi (preferensi, catatan penanganan, follow-up); katalog kiloan/satuan; pesanan multi-item; pemeriksaan awal opsional; produksi/QC/serah-terima; modul keuangan komprehensif (metode pembayaran custom, pembayaran campuran/bertahap, alokasi lintas pesanan dan pelanggan, pembayaran pihak ketiga, piutang, deposit, saldo titipan, refund, multi-akun, pengeluaran, transfer dan koreksi ber-audit); nota digital, WhatsApp manual, PDF, printer Bluetooth kompatibel; backup/export.

**MVP lanjutan:** loyalty pelanggan, promosi/segmentasi, batch/work group, inventory/purchasing/aset, admin pusat dan program mitra penuh. Pengecualian terbatas: H2 license_cache lokal menjadi MVP Inti terbatas untuk memvalidasi entitlement order UNLIMITED/PARTNER_CREDIT (DEC-132), dan E11–E15 menjadi MVP Inti terbatas untuk konsumsi satu kredit/order pada mode PARTNER_CREDIT (DEC-130/134). Ini tidak mengaktifkan membership/loyalty/reward/penukaran, program mitra penuh, registrasi pusat, panel admin, atau sinkronisasi umum. Kompleksitas modul keuangan MVP dibangun bertahap per sub-milestone; kemampuan pembayaran/piutang/deposit/saldo titipan yang telah disetujui tidak dipindahkan ke roadmap.

**Ditunda:** QR member, WhatsApp API otomatis, barcode/rak, konsumsi chemical otomatis per kg, sync multi-device penuh, aplikasi kafe/restoran. Nomor member bukan otomatis; penetapan/perubahan manual oleh Owner mengikuti DEC-139. Ekspansi kafe/restoran hanya visi jangka panjang.

## 4. Kriteria penerimaan lintas fitur
| ID | Kondisi | Aksi | Hasil wajib |
|---|---|---|---|
| ACC-01 | Perangkat offline | Operasi lokal didukung | Tetap dapat diselesaikan |
| ACC-02 | Belum ada data | Buka layar | Empty state; tanpa angka dummy |
| ACC-03 | Simpan gagal | Retry | Data lama utuh; retry aman |
| ACC-04 | Double tap/retry | Simpan operasi sama | Tidak ada record/transaksi ganda |
| ACC-05 | Data sudah tersimpan | Force close/reopen | Data tetap tersedia |
| ACC-06 | Schema lama | Upgrade | Migration mempertahankan data |
| ACC-07 | Permission tidak cukup | Jalankan aksi | Ditolak di use case/repository |
| ACC-08 | Master berubah | Buka transaksi lama | Snapshot historis tidak berubah |

## 5. Aturan penerimaan domain
- `customer_number` nullable; NULL berarti belum diberi nomor. Staf boleh membuat pelanggan tanpa nomor dan hanya melihat nomor yang sudah ada. Hanya Owner aktif yang boleh menetapkan/mengubah nomor; nomor harus unik dalam business. Penetapan/perubahan wajib diaudit; tidak ada generator otomatis. Nama/telepon bukan unique key; no auto-merge; customer bertransaksi diarsipkan (DEC-139).
- Layanan awal kiloan/satuan; berat aktual terpisah dari berat tagihan; harga/varian/formula disnapshot.
- Nomor order human-readable terpisah dari UUID, unik, immutable, tidak reuse.
- Perubahan order tersimpan memerlukan alasan dan revision history.
- Status order dan payment terpisah.
- Metode pembayaran dapat dikonfigurasi pemilik; satu proses dapat memakai satu atau beberapa metode.
- Pembayaran dapat mencakup satu atau beberapa pesanan milik satu atau beberapa pelanggan; pembayar pihak ketiga diperbolehkan dan dicatat terpisah dari pemilik tagihan.
- Pembayaran sebagian, pelunasan, pembayaran piutang, deposit, saldo titipan, kelebihan pembayaran, refund, dan pengembalian deposit didukung.
- Piutang mendukung batas kredit per pelanggan (termasuk tanpa batas), peringatan mendekati batas dan persetujuan pemilik saat terlampaui; jatuh tempo 7/14/30 hari atau tanggal khusus; penanda keterlambatan; pengingat yang berhenti saat lunas; write-off dengan alasan/persetujuan pemilik; dan pembayaran kembali yang tertaut ke histori piutang.
- Deposit dan saldo titipan tidak kedaluwarsa otomatis; transfer antar pelanggan memerlukan persetujuan pemilik dan proses atomik.
- Multi-akun kas/bank/e-wallet, pengeluaran, transfer antar-akun, setoran/penarikan, serta koreksi dengan alasan dan audit didukung.
- Deposit/saldo titipan usage bukan penerimaan kas baru.
- QC gagal menghasilkan temuan/rework; handover kumulatif tidak boleh melebihi kuantitas.
- Loyalty point earning setelah full handover adalah kapabilitas fase lanjutan Domain E; tidak aktif pada rilis MVP awal sesuai DEC-147. M4 hanya menyimpan fakta full handover untuk rekonsiliasi mendatang.
- Receipt historis mempertahankan snapshot template.
- WhatsApp dibuka manual; opened bukan bukti terkirim.

## 6. Bukti kelulusan
Bukti minimal: commit/diff yang dapat diperiksa; hasil build/test aktual bila relevan; migration/database test; uji perangkat fisik; catatan versi APK/commit, langkah, hasil dan defect. Laporan AI Studio bukan bukti. CI hanya dinyatakan lulus jika workflow benar-benar dijalankan.

## 7. Hal terbuka
- Acceptance rinci per layar/transisi dan bukti penerimaan fisik per milestone.
- Detail implementasi fisik dan TECH-VERIFY untuk alokasi pembayaran lintas pesanan/pelanggan, payer pihak ketiga, transfer deposit/customer credit, account adjustment, approval, atomicity, idempotency, composite FK, CHECK/UNIQUE, index, dan migration Domain D; keputusan desain utamanya telah ditetapkan DEC-079–084.
- Tarif paket, rasio/konversi kredit dan poin mitra, batas reward, serta unit economics program parfum; tidak menjadi blocker untuk slice minimum kredit order M3.
- Biaya penyimpanan, pilihan enkripsi database/backup dan parameter KDF, retensi data, serta detail backend/auth/deployment.
- Metode valuasi persediaan dan kontrak sinkronisasi penuh.
- Detail fisik/constraint/DDL/migration Domain E/F/H yang belum TECH-VERIFIED; klasifikasi dan ownership tabel bukan lagi keputusan terbuka.
- Uji perangkat fisik untuk acceptance M2/M3 dan milestone berikutnya.

**Sudah diputuskan dan tidak boleh kembali dicatat sebagai OPEN:** preset workflow Medium dan pengaturan tahap oleh Owner (DEC-092); partial handover nonaktif secara default dan dapat diaktifkan Owner (DEC-093); batas customer credit, settlement, transfer saldo, account adjustment, credit limit, dan kas kecil pada tingkat spesifikasi (DEC-079–084); serta klasifikasi terbatas H2 dan E11–E15 untuk entitlement/kredit M3 (DEC-132–134).


## Addendum scope loyalty — DEC-147/148 (14 Desember 2026)

Customer/partner point earning dan redemption ditunda dari rilis MVP awal ke milestone Domain E setelah MVP (DEC-147). Point earning dari credit-to-perfume exchange juga ditunda (DEC-148). Karena itu fitur loyalty tidak menjadi acceptance atau release blocker M0–M6 awal dan tidak boleh ditambahkan ke M4. Kapabilitas jangka panjang tetap tercatat; formula, eligibility, expiry, reversal, approval, dan idempotency harus diputuskan sebelum milestone Domain E loyalty.


## Addendum — Batas MVP vs Pendaftaran Tenant (DEC-167)

M0–M6 tetap merupakan MVP operasional lokal dan tidak dibuka ulang hanya karena pendaftaran tenant belum tersedia. Pendaftaran mandiri, verifikasi Platform Administrator App, QR Request/Response, aktivasi lisensi, subscription komersial, dan lifecycle entitlement dikelompokkan sebagai **M7 POST-MVP**. Kedua model bisnis tetap menjadi requirement produk: laundry umum memakai subscription; laundry parfum memakai partner credit per order. Keduanya memperoleh demo 14 hari Premium dan grace period 30 hari hanya berlaku setelah langganan berbayar laundry umum berakhir; berakhirnya demo 14 hari bukan pemicu grace period. Laundry parfum tidak memiliki grace period saldo kredit: order baru dikunci saat tidak ada kredit lot eligible, sedangkan data dan backup tetap tersedia. M7 harus mengaudit dan menggunakan ulang fondasi businesses, device, H2 license cache, dan E11–E15 bila sesuai; tidak boleh menduplikasi tenant/license/credit ledger. Lihat DEC-167 dan IMPLEMENTATION_ROADMAP.md M7.

