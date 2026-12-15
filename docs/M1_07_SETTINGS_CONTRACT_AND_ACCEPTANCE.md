# DOC-044 — Kontrak Pengaturan Usaha M1-07 dan Acceptance G1/G2

**Tanggal:** 11 Desember 2026  
**Status:** SPECIFICATION-RESOLVED untuk scope M1-07; TECH-VERIFY dan implementasi OPEN.  
**Milestone:** M1-07 saja. M1-08 adalah milestone terpisah.  
**Tabel:** G1 `business_settings`, G2 `business_setting_versions`.  
**Keputusan:** DEC-125.

## 1. Tujuan dan batas

M1-07 menyediakan penyimpanan pengaturan usaha per key beserta histori nilai yang immutable. M1-07 tidak mengimplementasikan G3 `document_number_sequences`, receipt template G4/G5, atau pengaturan workflow C1/C2.

M1-07 hanya mengaktifkan satu setting operasional yang telah memiliki tujuan jelas. Struktur G1/G2 tetap dapat menampung key lain pada milestone mendatang, tetapi aplikasi wajib menolak key yang belum ada di allowlist aktif. Jangan membangun editor setting generik tanpa kontrak key.

## 2. Setting key yang disetujui

### `business.operating_hours`

| Atribut | Kontrak |
|---|---|
| `setting_key` | `business.operating_hours` |
| `value_type` | JSON |
| Default | `{"schema_version":1,"configured":false,"days":{}}` |
| Penulis | OWNER aktif pada business yang sedang dipilih |
| Pembaca | OWNER; pegawai tidak mendapat akses baca/tulis dari M1-07 kecuali ada kebutuhan UI terotorisasi pada milestone berikutnya |
| Versioned | Ya, setiap perubahan nilai efektif |
| Penggunaan | Informasi jam operasional usaha. Tidak memblokir penerimaan order, tidak mengubah status order, dan tidak memicu reminder otomatis pada M1-07 |
| Ukuran | Maksimum 4 KiB UTF-8 setelah canonical serialization |
| Zona waktu | Mengikuti `businesses.business_timezone` (A1); jangan membuat key timezone duplikat |

Format ketika sudah dikonfigurasi:

```json
{
  "schema_version": 1,
  "configured": true,
  "days": {
    "MONDAY":    {"is_open": true,  "open_time": "08:00", "close_time": "17:00"},
    "TUESDAY":   {"is_open": true,  "open_time": "08:00", "close_time": "17:00"},
    "WEDNESDAY": {"is_open": true,  "open_time": "08:00", "close_time": "17:00"},
    "THURSDAY":  {"is_open": true,  "open_time": "08:00", "close_time": "17:00"},
    "FRIDAY":    {"is_open": true,  "open_time": "08:00", "close_time": "17:00"},
    "SATURDAY":  {"is_open": true,  "open_time": "08:00", "close_time": "15:00"},
    "SUNDAY":    {"is_open": false, "open_time": null,    "close_time": null}
  }
}
```

Aturan validasi:
1. Root harus object dengan tepat `schema_version`, `configured`, dan `days`; versi harus integer 1.
2. Jika `configured=false`, `days` harus object kosong. Ini berarti belum dikonfigurasi, bukan pernyataan bahwa usaha tutup setiap hari.
3. Jika `configured=true`, `days` harus berisi tepat tujuh key: MONDAY sampai SUNDAY.
4. Setiap nilai hari harus memiliki tepat `is_open`, `open_time`, `close_time`.
5. Jika `is_open=true`, kedua waktu wajib format 24 jam `HH:mm` valid dan `open_time < close_time` pada hari yang sama. Jam lintas tengah malam belum didukung M1-07.
6. Jika `is_open=false`, kedua waktu wajib NULL.
7. Tolak key tambahan, hari duplikat, tipe salah, waktu invalid, dan JSON malformed.
8. Simpan JSON canonical: key terurut deterministik, tanpa whitespace tidak perlu, dan angka/boolean/null menggunakan representasi JSON baku.

Tidak ada key lain yang diaktifkan pada M1-07. Secara eksplisit di luar scope: nama/alamat/telepon usaha (A1), timezone (A1), keamanan/sesi (A11/A4), workflow produksi (C1/C2), template/nota (G4/G5), nomor dokumen (G3/M1-08), bahasa aplikasi dan mata uang (baseline aplikasi Indonesia/IDR, bukan setting tenant M1-07).

## 3. Kontrak G1 — nilai aktif

- Satu row per pasangan `(business_id, setting_key)`; unique tenant/key.
- G1 menyimpan nilai efektif terkini dan tipe deklaratif JSON.
- `business_id` wajib; actor update wajib merupakan user OWNER aktif pada tenant yang sama.
- Nilai key harus termasuk allowlist M1-07 dan lolos validator domain sebelum ditulis. Jangan mengandalkan validasi UI saja.
- Default awal di-seed sebagai row G1 pada pembuatan business baru setelah M1-07 tersedia.
- Untuk business lama pada migration 12→13, seed default hanya bila row belum ada. Seed G1 dan G2 version 1 dalam transaksi migration yang sama; jangan membuat histori palsu untuk nilai yang tidak diketahui.
- Credential, PIN, token, secret, dan data autentikasi dilarang disimpan melalui G1.

## 4. Kontrak G2 — histori versi immutable

Kolom fisik: `id`, `business_id`, `setting_key`, `version_number`, `setting_value_snapshot`, `effective_from`, `changed_by_user_id` nullable, `change_reason` nullable, `created_at`.

Constraint:
- UNIQUE `(business_id,id)`.
- UNIQUE `(business_id,setting_key,version_number)`.
- `version_number > 0`; timestamp UTC Unix milliseconds.
- Tenant-aware FK ke business; actor FK composite ke user pada business yang sama.
- G2 tidak wajib FK ke G1 agar histori bertahan bila current setting berubah atau tidak lagi aktif.
- G2 menolak UPDATE dan DELETE melalui database trigger. Tidak ada pengecualian penutupan row lama.

**Penutupan versi lama bersifat logis, bukan UPDATE:** `effective_until` tidak disimpan sebagai kolom fisik. Rentang efektif suatu versi dihitung dari `effective_from` versi berikutnya untuk key dan business yang sama; versi terakhir berlaku sampai waktu sekarang. Dengan demikian semua row G2 benar-benar append-only. Bila snapshot/API memerlukan `effective_until`, hitung dari `LEAD(effective_from)` atau query setara; jangan menulis balik row historis.

## 5. Aturan perubahan dan atomicity

1. Semua operasi menggunakan satu transaksi Room/SQLite.
2. Ambil G1 berdasarkan business + key; pastikan actor OWNER aktif pada business yang sama.
3. Validasi dan canonicalize payload.
4. Bandingkan canonical value dengan nilai G1 sekarang.
5. Jika sama: no-op. Jangan update timestamp, jangan menaikkan version_number, jangan insert G2, dan jangan membuat audit event perubahan setting.
6. Jika berbeda: tentukan `version_number = max + 1`; insert snapshot baru ke G2; update G1 current value/actor/time; insert A6 audit event `BUSINESS_SETTING_CHANGED` pada transaksi yang sama bila A6 tersedia sesuai dependency M1-05. Semua perubahan terlihat bersama setelah commit.
7. Jika salah satu operasi gagal, rollback G1, G2, dan audit event seluruhnya.
8. `effective_from` harus strictly increasing per business/key. Gunakan timestamp transaksi UTC; jika clock mundur atau menghasilkan nilai tidak lebih besar dari versi sebelumnya, operasi gagal dengan error diagnostik dan retry aman setelah clock valid. Jangan membuat urutan histori tidak deterministik.
9. Retry operasi yang sama setelah hasil commit tidak diketahui harus mendeteksi nilai current yang sama dan menjadi no-op; tidak boleh menghasilkan versi ganda.
10. `change_reason` opsional untuk perubahan jam biasa; wajib jika perubahan dilakukan lewat jalur koreksi administratif/diagnostik di masa depan. M1-07 tidak menyediakan bypass koreksi.

## 6. Otorisasi dan isolasi tenant

- Hanya OWNER aktif tenant aktif dapat membuat atau mengubah setting.
- EMPLOYEE ditolak untuk perubahan, termasuk jika UI dipanggil langsung atau request dimanipulasi.
- Tidak ada permission code baru di M1-07; akses tidak diwariskan dari permission operasional umum.
- Query read/write selalu menyertakan business_id.
- Composite FK mencegah actor dari tenant lain.
- Percobaan lintas tenant harus gagal tanpa membocorkan nilai setting tenant lain.
- Tidak ada server sync atau multi-device conflict resolution pada M1-07.

## 7. Migration dan Room versioning

| Milestone | Room migration | Isi yang diizinkan |
|---|---|---|
| M1-07 (DEC-127/155) | 12→13 | Hanya G1 + G2, index, trigger, dan seed default `business.operating_hours` |
| M1-08 (DEC-127) | 7→8 | Hanya G3 `document_number_sequences` dan index/constraint-nya; menjadi prerequisite nomor order M3 |
| Milestone G berikutnya | Versi setelah migration yang telah dijadwalkan; ditetapkan saat scope siap | G4/G5 dan tabel G lain sesuai milestone pemiliknya; tidak termasuk M1-07/M1-08 |

Migration 12→13 harus:
- Membuat G1/G2 sesuai Room schema export dan kontrak fisik.
- Seed satu default version 1 per business existing secara idempotent.
- Tidak mengubah A1.business_timezone, A11, C1/C2, atau receipt configuration.
- Memvalidasi tenant FK, uniqueness, trigger append-only, dan Room schema sebelum commit.
- Rollback seluruh migration jika satu business gagal divalidasi/seed.
- Tidak membuat G3 atau tabel G lain.

## 8. Acceptance matrix khusus M1-07

| ID | Skenario | Expected result |
|---|---|---|
| M107-01 | Fresh install dan pembuatan business baru | G1 default dan G2 version 1 tersedia; satu kali; tenant benar |
| M107-02 | Migration business lama 12→13 | Setiap business existing memperoleh default G1/G2 version 1; data A–D tetap |
| M107-03 | OWNER mengubah jam operasional valid | G1 current dan satu G2 versi baru commit bersama |
| M107-04 | Force close sebelum commit selesai | Tidak ada partial write; setelah reopen state lama atau state baru utuh |
| M107-05 | Force close setelah commit namun sebelum UI menerima hasil | Retry membaca current value; tidak membuat versi duplikat |
| M107-06 | Kirim nilai canonical sama | No-op; version_number, G1 updated_at, jumlah G2 dan audit tidak berubah |
| M107-07 | Ubah nilai dua kali | Versi 1 dan 2 tetap utuh; rentang efektif versi 1 ditutup secara derived; versi 2 current |
| M107-08 | UPDATE/DELETE G2 langsung melalui SQL/DAO | Ditolak oleh trigger/database |
| M107-09 | String/NUMBER/BOOLEAN/null/JSON salah untuk key JSON | Ditolak sebelum commit; G1/G2 tidak berubah |
| M107-10 | JSON malformed, schema_version salah, hari kurang/lebih, waktu invalid, open tanpa waktu, closed dengan waktu | Ditolak; tidak ada row baru |
| M107-11 | EMPLOYEE mengubah setting | Ditolak pada repository/use case dan database boundary yang relevan |
| M107-12 | Actor OWNER dari business lain | Ditolak FK/authorization; tidak ada kebocoran data |
| M107-13 | Query business A mencoba membaca/menulis business B | Tidak dapat membaca/mengubah row tenant B |
| M107-14 | G1 update sukses tetapi insert G2 gagal / audit gagal | Seluruh transaksi rollback |
| M107-15 | Dua perubahan bersamaan/double tap | Serialisasi transaksi; nomor versi unik dan berurutan; tidak ada snapshot hilang |
| M107-16 | G1 key tidak dikenal / key masa depan belum diaktifkan | Ditolak; tidak ada generic arbitrary key write |
| M107-17 | `effective_until` histori ditampilkan | Nilai dihitung dari versi berikutnya; row G2 tidak di-update |
| M107-18 | Jam operasional berubah | Tidak mengubah order lama, timezone A1, status order, atau mengirim reminder pada M1-07 |
| M107-19 | Database dibuka ulang/offline | Nilai aktif dan histori tetap dapat dibaca lokal tanpa jaringan |
| M107-20 | Migration gagal di tengah seed beberapa tenant | Rollback migration utuh; tidak ada tenant yang hanya ter-seed sebagian |

## 9. Gerbang M1-07

M1-07 hanya PASS setelah:
- Room schema v13 export terlacak dan cocok dengan Entity.
- Migration 12→13 dan fresh install parity lulus.
- Semua M107-01–M107-20 lulus melalui unit/instrumentation test yang relevan.
- CI sukses pada HEAD final.
- Uji perangkat fisik: Owner ubah jam, Employee ditolak, force-close saat simpan, restart/offline, histori versi dan data tenant terjaga.
- Tidak ada defect P0/P1 terbuka.

Status dokumen ini bukan klaim implementasi atau test telah lulus. M1-07 belum boleh dimulai sebelum M1-05 dan M1-06 dependency yang diwajibkan Roadmap dinyatakan lulus.
