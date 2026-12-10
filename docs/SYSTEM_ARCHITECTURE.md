# Arsitektur Sistem — Laundry Management Android

**Status:** rancangan arsitektur sasaran hasil konsolidasi pembahasan.  
**Status implementasi:** parsial; onboarding/setup usaha dan owner telah tercatat pada repository. Ini bukan pernyataan bahwa seluruh M0 atau milestone berikutnya telah lulus. Status aktual tetap harus diperiksa dari kode, commit, workflow, dan bukti pengujian.  
**Prinsip:** MVP offline-first, satu perangkat utama per usaha, modular tetapi tidak over-engineered.

## 1. Gambaran arsitektur

### Android client
- Kotlin.
- Jetpack Compose dan Material 3.
- MVVM untuk state dan lifecycle UI.
- Repository sebagai batas akses data dan aturan aplikasi.
- Room/SQLite untuk penyimpanan operasional lokal.
- StateFlow/Flow untuk aliran data UI.
- WorkManager untuk pekerjaan latar yang dapat diulang.
- Android Keystore untuk melindungi material kunci.
- Storage Access Framework untuk pemilihan lokasi backup/ekspor.

### Central backend (tahap lanjutan)
- Modular monolith, bukan microservices pada awal.
- PostgreSQL sebagai kandidat database pusat.
- REST API berbasis HTTPS, prefix versi `/v1`.
- Framework, hosting, autentikasi, dan deployment belum diputuskan.

Android harus tetap dapat menjalankan alur operasional inti ketika jaringan tidak tersedia. Backend pusat diperlukan untuk fitur yang memang membutuhkan otoritas pusat, misalnya registrasi/aktivasi, langganan, keputusan persetujuan, dan program mitra parfum.

## 2. Batas tanggung jawab

### UI / Compose
- Menampilkan state, menerima input, dan menyampaikan aksi pengguna.
- Tidak mengakses DAO langsung.
- Tidak menjadi satu-satunya tempat pemeriksaan izin.

### ViewModel
- Mengelola state UI dan lifecycle.
- Memanggil use case/repository.
- Tidak menyimpan aturan ekonomi atau melakukan query SQL langsung.

### Domain / use case
- Menjalankan aturan bisnis yang perlu konsisten dan dapat diuji.
- Memvalidasi otorisasi tindakan melalui konteks pengguna.
- Mengatur operasi yang melibatkan beberapa repository bila diperlukan.

### Repository
- Menjadi batas akses data lokal/server.
- Mengatur transaksi dan pemetaan model.
- Menyediakan hasil yang dapat diamati UI.
- Menerapkan idempotensi pada operasi yang berisiko terulang.

### Data layer
- Room DAO dan Entity untuk database lokal.
- Klien API untuk komunikasi pusat pada milestone yang memerlukannya.
- File lampiran disimpan di luar database; Room menyimpan metadata dan relasi.

## 3. Struktur kode awal yang disarankan

Mulai dengan satu Gradle application module. Gunakan package berdasarkan tanggung jawab, bukan memecah menjadi banyak Gradle module sebelum ada kebutuhan terukur.

Contoh struktur konseptual:

```text
app/src/main/java/<application-package>/
  data/
    local/
      dao/
      entity/
      migration/
    remote/
    repository/
  domain/
    model/
    usecase/
  security/
  ui/
    navigation/
    theme/
    onboarding/
    customers/
    orders/
    finance/
  worker/
```

Struktur aktual harus mengikuti repository saat implementasi dimulai. Contoh ini bukan instruksi untuk memindahkan file yang sudah ada.

## 4. Database dan pemisahan sumber kebenaran

### Database lokal Android
Menyimpan data operasional yang diperlukan agar usaha tetap berjalan offline. Inventaris kerja lokal berjumlah 146 identitas tabel fisik lintas Domain A–H; tidak semuanya masuk MVP.

### Database server pusat
Menyimpan data yang membutuhkan otoritas pusat, termasuk registrasi pusat, paket/langganan, lisensi, keputusan persetujuan, sinkronisasi, pengumuman, dan aturan program mitra. Inventaris kerja server berjumlah 32 identitas tabel fisik.

Baseline inventaris aktif per 2026-12-10 adalah 178 identitas fisik (146 LOCAL + 32 SERVER) dan 177 nama tabel berbeda. Domain A=8, B=15, C=15, D=26, E=26 LOCAL+2 SERVER, F=23, G=25, dan H=8 LOCAL+30 SERVER. Perbedaan jumlah nama dan identitas berasal dari tabel dengan fungsi berbeda pada database lokal dan server, termasuk pasangan cache LOCAL dan sumber authoritative SERVER untuk `partner_program_rules` serta `partner_rewards`. Tidak boleh membuat foreign key lintas database. Hubungan lokal-server memakai ID stabil dan kontrak API/sinkronisasi.

### Keputusan arsitektur Domain D — keuangan

- Satu settlement direpresentasikan oleh header `payment_settlements`; satu settlement dapat mengelompokkan beberapa komponen metode pembayaran, pesanan, dan pelanggan.
- `payments` hanya mencatat uang yang benar-benar diterima. Setiap komponen penerimaan adalah catatan tersendiri dan wajib terhubung ke settlement; penggunaan deposit/saldo kredit yang sudah ada bukan penerimaan kas baru.
- Alokasi dipisah menjadi `payment_order_allocations`, `payment_deposit_allocations`, dan `payment_credit_allocations`; jangan menggantinya dengan tabel alokasi polimorfik.
- Identitas payer dibedakan dari pelanggan pemilik tagihan. Transfer deposit dan saldo kredit memakai header transfer dan pasangan ledger OUT/IN yang diposting atomik; koreksi saldo menggunakan adjustment/reversal, bukan edit saldo.
- `account_adjustments` menjadi sumber untuk penyesuaian akun; `financial_transactions` wajib memiliki tepat satu dari tujuh FK sumber eksklusif sesuai DEC-081: `payment_id`, `expense_payment_allocation_id`, `refund_id`, `supplier_payment_id`, `account_transfer_id`, `account_adjustment_id`, atau `owner_funding_transaction_id`. Sumber ketujuh berasal dari D22 `owner_funding_transactions` sesuai DEC-084. Batas kredit pelanggan menggunakan Rupiah integer: 0 berarti fasilitas kredit tidak diberikan, nilai positif adalah batas, dan NULL berarti tanpa batas.
- Keputusan di atas adalah specification-resolved, bukan bukti DDL/constraint telah diuji. Composite FK, validasi ownership, batas alokasi, approval, atomicity, idempotency, dan migration masih harus diverifikasi.
- R-FIN-07 SPECIFICATION-RESOLVED melalui DEC-083/084; verifikasi teknis D22/D23, PETTY_CASH, tujuh FK sumber, atomicity/idempotency, approval, reversal, dan ledger masih OPEN.

### Sumber kebenaran
- Data operasional harian: database lokal selama mode offline.
- Status registrasi pusat, langganan, lisensi, keputusan persetujuan, dan aturan program mitra: server pusat.
- Cache lokal tidak boleh dianggap sebagai otoritas keputusan pusat atau saldo mitra.
- Konflik ekonomi tidak diselesaikan dengan last-write-wins.

## 5. Strategi offline dan sinkronisasi (tahap lanjutan)

Saat sinkronisasi diimplementasikan:
1. Operasi lokal yang perlu dikirim dicatat dalam transactional outbox.
2. Setiap operasi memiliki `operation_id` stabil dan idempotency key.
3. Server menyimpan identitas operasi yang telah diterima untuk mencegah pemrosesan ganda.
4. Retry menggunakan backoff dan jitter.
5. Cursor/acknowledgement dipertahankan untuk melanjutkan proses.
6. Konflik ekonomi masuk jalur resolusi eksplisit; jangan menimpa saldo atau ledger dengan last-write-wins.
7. Permintaan persetujuan pusat yang dibuat offline tetap berstatus pending sampai keputusan server diterima.

Sinkronisasi multi-perangkat bukan bagian dari MVP operasional awal.

## 6. Keamanan

- Isolasi data usaha harus ditegakkan di lapisan aplikasi dan server.
- Otorisasi diperiksa pada lapisan bisnis/repository, bukan hanya pada UI.
- Password/PIN tidak boleh disimpan dalam bentuk mentah.
- Token dan rahasia tidak boleh ditulis ke log.
- Android Keystore dapat digunakan untuk melindungi material kunci setelah key lifecycle, threat model, kompatibilitas backup/restore, dan recovery disetujui; saat ini masih kandidat, bukan keputusan implementasi final.
- Database lokal terenkripsi merupakan kebutuhan desain, tetapi pilihan SQLCipher atau alternatifnya belum diputuskan; lakukan uji kompatibilitas dan performa pada perangkat sasaran sebelum memilih.
- Backup terenkripsi dengan AES-GCM direncanakan.
- Password pemulihan backup tidak disimpan dalam bentuk plaintext; KDF dan parameternya perlu ditetapkan dan diuji pada perangkat 4 GB.
- Ledger uang, kredit, dan poin bersifat append-only melalui operasi aplikasi yang terkontrol.
- Perubahan saldo langsung dilarang; koreksi dilakukan melalui transaksi koreksi/reversal yang tercatat.
- Batas keamanan pada perangkat rooted/patched harus dijelaskan; jangan menjanjikan perlindungan absolut.

## 7. File dan backup

- File foto/dokumen tidak disimpan sebagai BLOB database.
- Database menyimpan metadata, checksum, status ketersediaan, dan relasi file.
- Backup konsisten mencakup database, metadata lampiran, file lampiran, dan manifest.
- Restore melakukan validasi manifest, versi, identitas usaha, integritas file, dan kompatibilitas sebelum mengganti database aktif.
- Restore dilakukan melalui staging dan pergantian yang aman; kegagalan tidak boleh merusak data aktif.
- Restore tidak boleh memutar ulang operasi bisnis yang telah diterima server. ID operasi dan idempotency key dipertahankan.
- Penjadwalan backup memakai pekerjaan yang dapat dilanjutkan; kegagalan harus dilaporkan dan tidak boleh menimpa backup valid.

## 8. Kinerja perangkat

Target awal termasuk perangkat Android dengan RAM 4 GB:
- Query memakai pagination untuk daftar panjang.
- Hindari memuat semua pelanggan/pesanan sekaligus.
- File tetap di luar database.
- Proses backup, restore, dan sinkronisasi dilakukan bertahap/batch.
- Hindari pekerjaan berat pada main thread.
- Ukur penggunaan memori dan waktu query pada perangkat fisik, bukan hanya emulator.

## 9. Pengujian

Minimal:
- Unit test aturan domain dan perhitungan.
- DAO test dan constraint database.
- Repository test.
- Migration test dari versi yang didukung.
- Integration test transaksi lintas tabel.
- UI test untuk alur utama.
- Uji perangkat fisik: offline, restart, penyimpanan penuh, memori terbatas, izin file, dan pemulihan.
- Uji idempotensi dan retry saat fitur sinkronisasi mulai dibangun.

Tidak ada milestone yang dinyatakan lulus hanya berdasarkan laporan AI. Gunakan hasil build/test aktual dari CI dan pengujian fisik.

## 10. Urutan implementasi yang disarankan

1. M0 — fondasi proyek Android, navigasi, tema, konfigurasi build.
2. M1 — database lokal dan identitas usaha/pengguna.
3. M2 — pelanggan, CRM dasar, dan katalog layanan.
4. M3 — pesanan dan aturan transaksi.
5. M4 — produksi, QC, insiden, dan serah terima.
6. M5 — keuangan MVP dan nota, dibagi bertahap:
   - M5-A: pembayaran dasar dan nota.
   - M5-B: pembayaran lintas pesanan/pelanggan dan payer pihak ketiga.
   - M5-C: piutang, deposit, saldo titipan, dan refund.
   - M5-D: akun keuangan, pengeluaran, transfer, setoran/penarikan, dan koreksi.

   Seluruh cakupan M5-A sampai M5-D tetap bagian MVP. M5-B/C/D hanya boleh dimulai setelah definisi Domain D pada Data Dictionary, ERD, dan Physical Specification konsisten serta gate teknis untuk tabel yang akan dibangun lulus; pembagian sub-milestone bukan pengurangan scope produk. DEC-079–DEC-082 telah menyelesaikan keputusan spesifikasi settlement, transfer deposit/kredit, account adjustment, dan credit limit, tetapi belum TECH-VERIFIED. R-FIN-07 telah SPECIFICATION-RESOLVED; verifikasi teknisnya tetap OPEN.
7. M6 — backup, pengingat, dan laporan dasar.

Server pusat, langganan, lisensi, sinkronisasi multi-perangkat, dan program mitra dibangun pada milestone terpisah setelah kontrak lokal dan kebutuhan bisnisnya siap.

## 11. Keputusan teknis yang masih terbuka

Jangan menganggap hal-hal ini sudah diputuskan:
- SQLCipher atau alternatif enkripsi SQLite.
- Framework dan hosting backend.
- Mekanisme autentikasi pusat dan pengelolaan token.
- Parameter KDF backup dan pengujian performanya.
- Detail kontrak API dan kebijakan konflik sinkronisasi.
- Kebijakan retensi dan pemulihan data.
- Platform desktop masa depan (web atau Windows).

Keputusan terbuka harus diselesaikan saat diperlukan oleh milestone terkait, bukan menjadi alasan menunda fondasi MVP yang tidak bergantung padanya.


## R-FIN-07 — keputusan konseptual final (10 Desember 2026)
Kas kecil menggunakan akun PETTY_CASH; top-up melalui transfer internal; pengeluaran melalui expenses/expense_payment_allocations; cash count disimpan pada D23 cash_counts sebagai snapshot dan selisih yang disetujui owner memakai account_adjustments. Kontribusi modal, return modal, prive, pinjaman pemilik, dan pembayaran kembali memakai D22 owner_funding_transactions serta FK sumber ketujuh financial_transactions. Klasifikasi ekuitas/kewajiban dipisahkan dari pendapatan/biaya. Status spesifikasi selesai; DDL, constraints, atomicity/idempotency, reversal, dan pengujian teknis tetap terbuka.
