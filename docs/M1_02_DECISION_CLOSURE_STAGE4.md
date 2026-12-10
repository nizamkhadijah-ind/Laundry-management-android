# DOC-022 — Penyelesaian Temuan dan Keputusan M1-02 (Tahap 4)

**Tanggal:** 10 Desember 2026  
**Status Tahap 4:** COMPLETE — keputusan scope dan urutan dependency disetujui pengguna.  
**Dasar audit:** DOC-020 (Tahap 2), DOC-021 (Tahap 3), DEC-090.  
**Batas:** dokumentasi/keputusan saja; tidak mengubah source aplikasi, Entity, DAO, DDL, migration, schema Room, atau workflow CI.

## 1. Putusan ringkas

Pengguna menyetujui seluruh rekomendasi penyelesaian temuan M1-02. Keputusan dicatat sebagai DEC-091 pada Decision Register. M1-02 sekarang memiliki keputusan bisnis untuk edit pegawai, reset PIN OWNER, fondasi sesi/perangkat, audit event akun, dan kebutuhan constraint database.

**Tahap 4 COMPLETE tidak berarti M1-02 siap diimplementasikan.** Detail fisik, kompatibilitas Room/SQLite, schema export v5, migration, dan bukti runtime harus diselesaikan pada Tahap 5.

## 2. Keputusan yang disetujui

### 2.1 Edit data pegawai — M1A-01

OWNER dapat mengubah hanya:
- `display_name`
- `phone` (nullable sesuai kontrak data)

Tidak boleh diubah melalui fitur edit pegawai:
- `id`, `business_id`, `role`, `pin_hash`, `pin_salt`, `status`, `created_at`, `last_login_at`, `must_change_pin`.

Validasi otorisasi harus dilakukan di use case/repository, bukan hanya menyembunyikan kontrol UI. Operasi wajib dibatasi pada tenant/business yang sama. Tidak ada perubahan data jika validasi gagal.

### 2.2 Reset PIN oleh OWNER — M1A-01

OWNER dapat memulai reset PIN untuk pegawai aktif dalam business yang sama. Ketentuan:
1. Aplikasi menghasilkan PIN sementara acak menggunakan sumber random kriptografis yang tersedia di Android.
2. Hanya hash dan salt yang disimpan; PIN plaintext tidak boleh masuk database, log, analytics, crash report, atau audit event.
3. `must_change_pin` disetel menjadi true/1. Pegawai wajib mengganti PIN sebelum mengakses alur terlindungi.
4. PIN sementara ditampilkan kepada OWNER satu kali setelah operasi berhasil; UI harus menghapus reveal state ketika ditutup, berpindah layar, atau sesi berakhir. Penyerahan PIN kepada pegawai dilakukan OWNER di luar aplikasi; tidak ada pengiriman otomatis yang diasumsikan.
5. Reset PIN dan perubahan status/session yang terkait harus atomik. Kegagalan tidak boleh menghasilkan PIN setengah diperbarui atau menghilangkan akses tanpa hasil yang jelas.
6. Sesi aktif pegawai yang di-reset harus dicabut agar PIN lama tidak dapat terus dipakai melalui sesi yang masih hidup. Pencabutan dan update hash/flag dilakukan dalam satu transaksi lokal.

Parameter KDF, panjang/karakter PIN, rate limit/lockout, dan aturan recovery tetap mengikuti keputusan keamanan yang masih OPEN; Tahap 4 tidak menetapkan angka baru.

### 2.3 Sesi/perangkat sebagai dependency minimal — M1A-02

- `user_sessions` dan `registered_devices` diakui sebagai fondasi dependency runtime yang diperlukan M1-02 untuk memvalidasi tindakan OWNER dan mencabut sesi pegawai.
- Roadmap harus menyatakan fondasi tabel/kontrak minimum ini sebagai prerequisite teknis M1-02, walaupun pengembangan UI login umum tetap berada di M1-04.
- M1-02 **tidak** mencakup pembangunan UI login umum, pemilih akun, session lock UX, manajemen multi-perangkat, autentikasi server, atau sinkronisasi.
- Tahap 5 harus memverifikasi bahwa kontrak minimum yang dipakai M1-02 tidak memaksa scope UI M1-04 masuk lebih awal.

### 2.4 Audit event akun minimum — M1A-05

Operasi berikut wajib menghasilkan catatan audit persisten:
- pembuatan akun pegawai;
- perubahan nama tampilan/nomor telepon;
- penonaktifan akun pegawai;
- reset PIN oleh OWNER.

Karena kebutuhan ini diperlukan sejak M1-02, `audit_logs` menjadi dependency minimum M1-02, bukan menunggu keseluruhan milestone M1-05. Ini **bukan** pemindahan seluruh sistem audit M1-05 ke M1-02.

Batas keamanan:
- Catat actor, business/tenant, target user, jenis aksi, waktu, hasil, dan metadata minimum yang aman sesuai kontrak fisik Tahap 5.
- Jangan menyimpan PIN sementara, PIN lama/baru, hash/salt, token, atau data rahasia lain pada audit log.
- Catatan audit harus ditulis atomik dengan mutasi akun yang diaudit. Jika audit record gagal disimpan, mutasi akun ikut rollback.
- Skema final, indeks, retensi, dan format metadata ditetapkan/TECH-VERIFY pada Tahap 5 dengan tetap merujuk Security/Privacy/Backup.

### 2.5 Constraint database — M1A-04

Database wajib menolak nilai tidak sah untuk:
- `users.role`: hanya nilai role yang disahkan, saat ini OWNER dan EMPLOYEE;
- `users.status`: hanya ACTIVE dan INACTIVE;
- `users.must_change_pin`: hanya representasi boolean 0/1.

Validasi aplikasi tetap diperlukan, tetapi tidak menggantikan enforcement database. Strategi implementasi (Room @Entity/index/check, migration table rebuild, trigger, atau mekanisme kompatibel lain) **belum dipilih** dan wajib melalui TECH-VERIFY Tahap 5. Jangan menulis migration sebelum hasil inspeksi schema aktual, kompatibilitas Room, dan migration test tersedia.

### 2.6 Schema export Room v5 — M1A-03

- Temuan DOC-021 tetap dicatat: snapshot `5.json` tidak terlihat pada tree branch `main` yang diaudit.
- Catatan CI historis yang menyatakan schema export v5 berhasil tidak sama dengan keberadaan snapshot v5 di repository.
- Tahap 5 wajib memeriksa artifact CI yang tepat atau menjalankan ulang export schema dari source yang sesuai, membandingkan hasilnya, lalu memutuskan apakah `5.json` harus ditambahkan ke repository.
- Jangan mengarang snapshot atau menyalin schema dari versi lain. Tidak ada perubahan versi Room/migration yang diotorisasi hanya untuk menutup temuan dokumentasi ini.

## 3. Matriks penutupan temuan

| Temuan | Keputusan Tahap 4 | Status setelah Tahap 4 |
|---|---|---|
| M1A-01 Edit dan reset PIN | Field edit dibatasi; reset PIN sementara acak + forced change + cabut sesi aktif | DECIDED; kontrak teknis Tahap 5 |
| M1A-02 Session/device | Dependency minimum masuk prasyarat M1-02; UI login umum tetap M1-04 | DECIDED; verifikasi dependency Tahap 5 |
| M1A-03 Schema v5 | Rekonsiliasi artifact/export dengan snapshot Git | OPEN — pekerjaan verifikasi Tahap 5 |
| M1A-04 CHECK constraint | Role/status/boolean wajib dibatasi di DB; metode teknis belum dipilih | DECIDED requirement; TECH-VERIFY OPEN |
| M1A-05 Audit log | Empat event akun wajib dicatat atomik; dependency audit_logs minimum masuk M1-02 | DECIDED; spesifikasi fisik Tahap 5 |

## 4. Perubahan dokumen yang wajib diselaraskan

- Decision Register: DEC-091.
- Implementation Roadmap: dependency minimum sesi/perangkat dan audit_logs pada M1-02, tanpa memindahkan UI login umum/M1-05 keseluruhan.
- Test Strategy: acceptance edit, reset PIN, session revocation, audit atomicity, dan negative DB constraint.
- Security/Privacy/Backup: larangan secret pada log dan akses PIN sementara.
- Physical Specification/Data Dictionary/ERD: detail audit_logs, constraint, indeks, relasi, dan migration hanya setelah TECH-VERIFY.
- Consistency Gate: keputusan bisnis tertutup, tetapi bukti fisik/runtime masih PARTIAL/OPEN.

## 5. Kriteria masuk Tahap 5

Tahap 5 harus menghasilkan:
1. Crosswalk final kolom/PK/FK/composite FK/UNIQUE/CHECK/index/delete action untuk tabel `businesses`, `users`, `user_sessions`, `registered_devices`, dan `audit_logs` yang benar-benar dipakai.
2. Kontrak transaksi atomik create/edit/deactivate/reset PIN + audit event.
3. Kontrak pencabutan sesi pegawai saat deactivate dan reset PIN.
4. Strategi CHECK yang kompatibel dengan Room/SQLite serta negative tests.
5. Rekonsiliasi schema export v5 dengan artifact CI dan tree repository.
6. Migration/schema tests dan expected-result matrix; belum boleh mengklaim PASS sebelum bukti dijalankan.

## 6. Putusan

**Tahap 4 COMPLETE.** Semua temuan bisnis/urutan dependency yang berada dalam kewenangan keputusan pengguna telah ditutup dengan DEC-091. M1-02 readiness tetap **NOT PASS / BLOCKED** sampai Tahap 5 menyelesaikan spesifikasi fisik dan TECH-VERIFY.

Tidak ada izin implementasi baru, global DDL/schema freeze, atau perubahan source aplikasi yang diberikan oleh dokumen ini.
