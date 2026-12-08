# Decision Changelog — Reconstructed

Status istilah:
- FINAL: disetujui/ditetapkan.
- CONTRACT: kontrak desain teknis, belum implementasi.
- PROPOSAL: usulan belum disetujui.
- OPEN: belum diputuskan.
- CONFLICT: sumber berbeda.

## 20.11.9.14 — Finalisasi Kontrak Database Fisik
Status CONTRACT. Menetapkan standar SQLite/Room lokal, PostgreSQL sebagai rekomendasi server, UUID, integer money/weight, UTC, tenant composite FK, append-only ledger, reversal, idempotensi, snapshot, migration eksplisit, backup/restore, transactional outbox, keamanan, dan performa. Enkripsi Room, KDF, framework backend, klasifikasi H, relasi E, detail reversal masih open.
Sumber: kutipan pengguna dalam percakapan 2026-12-08.

## 20.11.9.26.15 — Rekonsiliasi Final Spesifikasi Fisik A–H dan Daftar Perubahan Skema
Status AUDIT/RECONCILIATION; DDL belum siap. Mencatat 171 tabel (139 lokal +32 server), data authority, konflik X01–X14, SCH-01–SCH-12, DDL gate 0/10, dan blocker fisik. Klasifikasi MVP G/H belum final. Tahap berikutnya yang disebut adalah 20.11.9.26.16.
Sumber: kutipan pengguna dalam percakapan 2026-12-08.

## 20.11.9.26.16 — Penutupan Konflik Settlement dan Finalisasi Struktur Keuangan
Status IN PROGRESS. Tujuan: satu tagihan dapat dibayar campuran tanpa menciptakan penerimaan uang/saldo palsu; menjaga 21 tabel Domain D. Dalam konteks yang tersedia, belum ada keputusan final disetujui mengenai settlement_id atau bentuk tabel alokasi deposit/kredit.
Usulan: alokasi deposit/kredit langsung terhadap order, bukan melalui payments; identity bersama untuk satu tindakan settlement. Tetap PROPOSAL sampai disetujui.

## Keputusan produk yang tercatat sebelum rekonstruksi
Tanggal persis tiap keputusan belum tersedia; jangan mengarang tanggal.
- Nomor member otomatis; QR/digital identity ditunda.
- CRM dasar masuk MVP dan terintegrasi dengan profil pelanggan.
- Detail produk, produksi, keuangan, reminder, loyalty, inventory, licensing, backup ada di PROJECT_MASTER_CONTEXT.md.
- Laundry customer loyalty berbeda dari perfume partner loyalty.
- Authority kredit/poin mitra parfum berada di server; operasi offline menunggu approval pusat bila diperlukan.

## Konflik kronologi
1. Domain G: 23 core/2 later vs 15 core/10 later.
2. CRM: ringkasan Chat 21 menyebut notes/preferences/follow-ups/consents MVP Lanjutan, sedangkan roadmap/repo sekarang menempatkan CRM dasar pada M2.
3. Inventory: ringkasan Chat 19 menyebut kategori/item master/movement/manual usage MVP Inti, sedangkan roadmap M0–M6 belum memiliki milestone inventory. Pemisahan inventory minimum vs purchasing/supplier/assets mungkin, tetapi belum disahkan.
4. Domain E: 25 lokal+2 server tidak secara eksplisit selaras dengan authority server atas partner credit/points.
5. DB-002 PostgreSQL masih rekomendasi.
6. Settlement allocation dan identity grouping belum disetujui.

## Cara memperbarui
Catat label tahap/tanggal sumber, keputusan lama/baru, status, alasan/sumber, dampak domain/tabel/ERD/inventory/DDL/migration, dan persetujuan. Jangan hapus keputusan lama; tandai superseded dan tautkan keputusan pengganti.