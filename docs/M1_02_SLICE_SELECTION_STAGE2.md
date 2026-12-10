# DOC-020 — Penetapan Slice Implementasi M1-02

**Tanggal:** 10 Desember 2026  
**Status:** TARGET DITETAPKAN — turunan roadmap dan DEC-090, bukan keputusan produk baru.  
**Branch pencatatan:** `docs/m1-02-stage2-selection-stage3-db-audit`

## 1. Tujuan

Mencatat hasil Tahap 2 dari urutan persiapan implementasi: memilih satu slice terbatas untuk diverifikasi sebelum implementasi database dan fitur. Dokumen ini menjadi catatan konteks yang stabil dan tidak menggantikan dokumen kanonis.

## 2. Slice terpilih

**M1-02 — Akun OWNER/EMPLOYEE dan pengelolaan pegawai dasar.**

Alasan:
- DEC-090 telah menyetujui pengelolaan pegawai dasar dan forced PIN change sebagai cakupan M1-02.
- Roadmap M1 menempatkan `users` sebagai tabel utama M1-02.
- Slice ini dapat diverifikasi secara lokal/offline tanpa menunggu backend Domain H.
- Audit harus memisahkan kode yang sudah ada dari kebutuhan yang belum terpenuhi; keberadaan kode tidak dianggap sebagai bukti acceptance.

## 3. Cakupan yang menjadi acuan

| Kebutuhan | Status scope |
|---|---|
| Akun OWNER dan EMPLOYEE | Termasuk |
| Membuat akun EMPLOYEE | Termasuk |
| Mengubah data pegawai yang diizinkan | Termasuk |
| Mengaktifkan/menonaktifkan pegawai | Termasuk |
| Mengatur ulang PIN pegawai | Termasuk |
| Forced PIN change sebelum alur terlindungi | Wajib |
| Akun pegawai opsional saat onboarding | Ya |
| UI login umum | Tidak termasuk M1-02 |
| Permission granular | M1-03 |
| Login/pergantian pengguna, multi-device, autentikasi server | Di luar cakupan M1-02; detail login umum harus ditetapkan pada M1-04 sesuai DEC-090 |

Sumber scope: DEC-090 pada `DECISION_REGISTER.md`, bagian batas M1-02 pada `IMPLEMENTATION_ROADMAP.md`, dan TC-M1-EMP-001 sampai TC-M1-EMP-008 pada `TEST_STRATEGY_ACCEPTANCE_MATRIX.md`.

## 4. Batas keputusan

- Penetapan M1-02 sebagai slice audit aktif bukan persetujuan mengubah DEC-090.
- Tidak menetapkan ulang kebijakan login umum, sesi, perangkat, permission granular, KDF, lockout, pemulihan PIN, atau enkripsi.
- Tidak mengesahkan seluruh Domain A atau semua tabel M1 untuk implementasi.
- Tidak mengizinkan DDL baru, perubahan Entity/DAO, migration, atau source aplikasi sebelum Tahap 3–5 selesai.
- Keputusan OPEN/DEFERRED tetap terbuka.

## 5. Dependensi yang harus diverifikasi pada Tahap 3

Daftar awal, belum merupakan putusan TECH-VERIFIED:
1. `businesses` — root tenant yang menaungi akun.
2. `users` — tabel inti akun, PIN, role, status, dan forced PIN change.
3. `user_sessions` — dipakai implementasi saat ini untuk mengikat mutasi pegawai ke sesi OWNER dan mengakhiri sesi pegawai yang dinonaktifkan.
4. `registered_devices` — parent relasi perangkat pada `user_sessions`.
5. `user_permissions` — dicatat sebagai dependensi desain terpisah untuk M1-03; bukan bagian implementasi granular M1-02.

Audit Tahap 3 harus memeriksa source Room, migration, schema export, repository/use case, UI, dan test yang benar-benar ada di branch `main`.

## 6. Hasil Tahap 2

- Slice aktif dipilih: M1-02.
- Scope dipatok berdasarkan DEC-090 dan Roadmap; tidak ada keputusan produk baru.
- Dependensi awal diserahkan ke DOC-021 untuk audit bukti.
- Tidak ada perubahan kode, DDL, Entity, DAO, migration, atau database.

## 7. Tahapan berikutnya

Tahap 3 mengaudit tabel dan dependensi aktual. Tahap 4 menyelesaikan keputusan/ketidaksesuaian bisnis yang ditemukan. Tahap 5 menyelaraskan dan memverifikasi spesifikasi fisik slice. Tahap 6 implementasi baru boleh dipertimbangkan setelah exit criteria teknis terpenuhi. Tahap 7 menguji build, migration, dan perangkat fisik.

**Status akhir:** Tahap 2 COMPLETE. Ini bukan status kesiapan implementasi M1-02.
