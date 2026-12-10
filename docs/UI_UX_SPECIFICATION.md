# DOC-011 — UI/UX Navigation & Interaction Specification

**Status:** RECOVERED / NAVIGATION BASELINE. Inventaris layar dan wireflow rinci dilanjutkan per milestone.

## Prinsip
Bahasa Indonesia; Material 3; responsif HP/tablet; operasi lokal offline; dashboard data nyata; state jelas; cegah double submit; font scaling dan target sentuh memadai. Identitas brand Zamira Wash berbeda dari identitas usaha. Logo yang disetujui tidak didesain ulang tanpa permintaan.

## Navigasi
Lima menu: Beranda, Pesanan, Pelanggan, Keuangan, Lainnya. HP memakai bottom navigation; tablet navigation rail/panel. Quick Add Order mudah dijangkau. Menu mengikuti permission dan fitur yang benar-benar tersedia.

## Tema
Gunakan palette/komponen repository. Baseline implementasi saat ini tema terang; catatan awal yang menyebut opsi Dark/System perlu dianggap konflik dokumentasi, bukan izin mengubah tema tanpa keputusan.

## Dashboard
Kartu: pesanan baru, diproses, menunggu QC, siap diambil, belum diambil, pembayaran tertunda (jumlah/nominal), penerimaan aktual hari ini. Kartu membuka daftar terfilter. Penerimaan aktual tidak mencampur deposit/credit usage. Empty state menjelaskan langkah awal; tanpa metrik dummy.

## State layar
Loading, content, empty, error/retry, offline/pending sync (bila aktif), permission denied, success, conflict/recovery bila relevan. Jangan mengandalkan warna saja.

## Interaksi form
Validasi inline dan pesan yang dapat ditindaklanjuti. Tombol simpan nonaktif selama proses. Double tap tidak menggandakan data. Konfirmasi untuk cancel/refund/perubahan sulit dibatalkan. Ledger tidak di-undo dengan delete; gunakan reversal. Back navigation memperingatkan jika ada perubahan belum disimpan. Tanggal tampil mengikuti zona waktu usaha; waktu disimpan UTC.

## Alur per milestone
**M0–M1:** fresh install → setup usaha → owner → PIN → dashboard; business tanpa owner aktif masuk recovery; DB error retry; PIN dimask; keyboard/rotasi tidak menutupi aksi.
**M2:** customer list/search/filter/add/edit/detail/history/notes/preferences/follow-up; member number otomatis; duplicate warning tanpa auto-merge; no hard delete transaksi.
**M3:** pilih/tambah customer → item layanan multi-baris → qty/berat/varian/fee/diskon/estimasi → review → save; snapshot dan nomor order; revisi butuh alasan.
**M4:** antrean/status → detail workflow → QC → rework → packing → ready → handover; partial hanya bila diaktifkan.
**M5:** payment method/nominal/verifikasi → histori; receipt digital/WhatsApp manual/PDF/Bluetooth printer; WhatsApp opened bukan sent; template baru tidak mengubah nota lama.
**M6:** backup, restore, reminders, reports/settings.

## Responsif/perangkat
HP: form satu kolom dan aksi mudah dijangkau. Tablet: list-detail/rail jika berguna, bukan UI HP diperbesar. Uji portrait/landscape, keyboard, insets, font scale, system bars, dan printer. Lazy-load foto/thumbnail; jangan memuat semuanya.

## Uji UX wajib
HP/tablet; portrait/landscape; font scale; keyboard form panjang; offline/network lambat; DB error; double tap; back navigation; force close/reopen; permission denied; empty dan dataset besar.


## Inventaris layar dan wireflow

Inventaris layar per ID, cakupan M0–M6/lanjutan, wireflow WF-01–WF-08, state komponen, perilaku HP/tablet, dan kriteria penerimaan UI/UX dirinci pada [Screen Inventory & Wireflow](./SCREEN_INVENTORY_AND_WIREFLOW.md). DOC-011 tetap menjadi prinsip UI/UX ringkas; DOC-012 menjadi acuan inventaris/navigasi layar. Keduanya bukan desain visual hi-fi dan tidak mengesahkan fitur di luar milestone aktif.
