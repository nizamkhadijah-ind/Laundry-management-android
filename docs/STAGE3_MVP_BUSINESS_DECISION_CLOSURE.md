# DOC-025 — Penutupan Keputusan Bisnis MVP (Tahap 3)

**Tanggal:** 10 Desember 2026  
**Status:** COMPLETE — keputusan DEC-OPEN-01 dan DEC-OPEN-11 disetujui pengguna dan dicatat sebagai DEC-092/DEC-093.  
**Ruang lingkup:** keputusan produk dan penyelarasan dokumentasi. Bukan bukti implementasi atau acceptance.

## 1. Keputusan yang disahkan

### DEC-092 — Default workflow produksi
- Preset default: **Medium**.
- Urutan awal: Diterima → Penyortiran → Pencucian → Pengeringan → Finishing → QC → Siap diambil → Diserahkan.
- Owner dapat mengaktifkan/menonaktifkan tahap yang disediakan.
- Editor bebas untuk membuat atau menyusun workflow arbitrer tidak termasuk MVP.
- Order yang sudah dibuat mempertahankan snapshot workflow/tahap; perubahan konfigurasi hanya berlaku pada order baru.

### DEC-093 — Default partial handover
- Partial handover **OFF secara default**.
- Owner dapat mengaktifkannya melalui pengaturan usaha.
- Ketika OFF, penyerahan parsial ditolak.
- Ketika ON, penyerahan sebagian harus mencatat item dan kuantitas secara eksplisit.
- Kuantitas kumulatif yang diserahkan tidak boleh melebihi kuantitas order.
- Retry/double tap tidak boleh menggandakan alokasi; status order/penyerahan harus konsisten.
- Perubahan pengaturan tidak mengubah histori order yang sudah ada.

## 2. Dampak terhadap MVP
- Blocker keputusan bisnis M4 yang berasal dari DEC-OPEN-01 dan DEC-OPEN-11 ditutup.
- FIFO/weighted average, konversi unit inventory lanjutan, biaya penyimpanan, paket/ekonomi mitra, backend/API/sync, enkripsi/backup, dan retensi tetap mengikuti status OPEN/DEFERRED masing-masing; tidak dianggap selesai oleh dokumen ini.
- Keputusan yang ditutup tidak otomatis membuat M4 siap atau lulus.

## 3. Acceptance wajib M4
1. Preset Medium terpasang dengan urutan default yang disahkan.
2. Hanya Owner dapat mengubah konfigurasi tahap.
3. Perubahan konfigurasi tidak mengubah snapshot workflow order lama.
4. Partial handover OFF menolak penyerahan parsial.
5. Partial handover ON mengizinkan penyerahan bertahap dengan item/kuantitas eksplisit.
6. Otorisasi Owner, batas kuantitas, transaksi atomik, idempotency/retry, dan kalkulasi status diuji.
7. Uji dilakukan pada test otomatis dan perangkat Android fisik sesuai acceptance M4.

## 4. Batas perubahan
Penyelarasan dilakukan pada Decision Register, Business Rules, Implementation Roadmap, Test Strategy, Risk Register, Consistency Gate Master Matrix, dan Change Log. Tidak ada perubahan kode, DDL, Room Entity/DAO, schema server, migration, atau workflow CI. Tidak ada build/test yang dijalankan.

## 5. Putusan
**Tahap 3 COMPLETE pada level keputusan bisnis dan dokumentasi.** DEC-OPEN-01 dan DEC-OPEN-11 RESOLVED. M4 implementation/acceptance tetap NOT READY sampai bukti teknis dan pengujian tersedia.
