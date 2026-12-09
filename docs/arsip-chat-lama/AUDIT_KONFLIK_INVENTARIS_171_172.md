# Audit Konflik Inventaris 171 vs 172 Tabel

**Status: OPEN — tidak boleh diselesaikan dengan asumsi.**  
**Sumber yang dibandingkan:** `ERD_INDUK_FINAL.md`, `DATA_DICTIONARY_FINAL.md`, `DATABASE_INVENTORY.md`, serta arsip blueprint Domain A/G/H dari transkrip.

## Temuan terverifikasi

1. `ERD_INDUK_FINAL.md` pada bagian 8.1 menyatakan **172 tabel = 140 lokal + 32 server**.
2. Rincian lokal ERD tersebut: A=10, B=15, C=15, D=21, E=25, F=23, G=25, H=6; jumlah aritmetisnya 140.
3. `DATABASE_INVENTORY.md` versi lama menyatakan **171 tabel = 139 lokal + 32 server**, dengan A=7, B=15, C=15, D=21, E=25, F=23, G=25, H=8.
4. Data Dictionary Final mencantumkan `business_settings`, `business_setting_versions`, dan `document_number_sequences` pada kelompok A (A8–A10) sekaligus pada kelompok G (G1–G3). Ketiga nama tabel ini muncul ganda lintas domain dalam dokumen.
5. Blueprint Domain H (tahap 20.11.7.9) menyebut 8 tabel lokal, sedangkan inventaris final ERD bagian 8.1 dan Data Dictionary final menunjukkan 6 tabel lokal H. Ini konflik klasifikasi/daftar yang belum dijelaskan.
6. Penambahan `central_partner_rewards` di server tercatat pada ERD sebagai koreksi katalog hadiah mitra. Hal ini menjelaskan salah satu perubahan hitungan server, tetapi tidak otomatis menyelesaikan konflik lokal.

### Pemeriksaan tambahan Data Dictionary Final\n\nPemeriksaan terprogram terhadap baris definisi ber-ID tabel (A1–H38) menemukan:\n\n- 181 kemunculan ID/nama tabel.\n- 169 nama tabel unik setelah pengulangan identik dihitung satu kali.\n- 12 kemunculan berulang: 8 pengulangan ID/nama di domain yang sama dan 4 nama yang dipakai lintas domain.\n- Empat nama lintas domain: `business_settings`, `business_setting_versions`, `document_number_sequences` (A/G), dan `partner_program_rules` (E/H).\n\nHasil ekstraksi heading ini bukan bukti bahwa jumlah final seharusnya 169. Namun, angka itu belum cocok dengan 172 yang dinyatakan ERD. Artinya, Data Dictionary perlu direkonsiliasi dan tiga nama yang belum terwakili pada hasil unik harus ditelusuri dari daftar kanonis—bukan ditebak atau ditambahkan begitu saja.\n\n## Mengapa belum boleh menetapkan angka baru

Ada setidaknya dua jenis kesalahan yang mungkin terjadi:
- **Duplikasi lintas domain:** tabel pengaturan yang sama dicatat di A dan G.
- **Perubahan klasifikasi/kelengkapan Domain H:** dua tabel lokal ada di blueprint historis tetapi tidak terlihat dalam daftar lokal final yang dikutip.

Menghapus dua tabel atau memindahkan domain tanpa memeriksa keseluruhan daftar dan relasi berisiko merusak ERD serta urutan migrasi. Karena itu angka 172 adalah angka yang dinyatakan oleh bagian final ERD, tetapi belum dapat dianggap sebagai jumlah tabel unik yang tervalidasi.

## Tindakan rekonsiliasi wajib

1. Bentuk satu daftar kanonis seluruh nama tabel dari Bagian 2 dan 3 ERD final.
2. Normalisasi nama tabel, hitung nama unik, dan tandai duplikasi lintas domain.
3. Cocokkan setiap nama dengan kelompok Data Dictionary A–H.
4. Cocokkan ulang daftar Domain H lokal terhadap 8 tabel pada blueprint dan 6 tabel pada ERD/Data Dictionary.
5. Tetapkan satu domain pemilik untuk setiap tabel; jangan menggandakan tabel untuk mengakomodasi pembagian domain.
6. Hitung ulang total lokal/server dan seluruh subtotal setelah rekonsiliasi nama unik.
7. Perbarui ERD, Data Dictionary, inventory, DDL blueprint, dan Decision Register dalam satu perubahan yang saling konsisten.

## Keputusan sementara

- Jangan gunakan `DATABASE_INVENTORY.md` sebagai sumber jumlah final; dokumen itu sendiri sudah ditandai historis.
- Jangan mengubah angka ERD final atau menghapus/memindahkan tabel sebelum daftar kanonis selesai.
- Tidak ada migration yang boleh dibuat dari angka 171/172 ini.
- Status: **OPEN**, prioritas **P1 untuk pembekuan database**, bukan blocker untuk pekerjaan UI/MVP yang tidak bergantung pada tabel-tabel konflik tersebut.
