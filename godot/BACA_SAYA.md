# Map.AR 2.3.0 (proyek Godot lengkap)

Seluruh aplikasi Map.AR dalam satu proyek Godot 4.7: peta, pencarian, rute, navigasi dengan suara, AR, favorit, jurnal, peta luring, dan AR Sandbox. APK dibuat langsung dari proyek ini.

## Yang baru di 2.3.0

- **Penunjuk arah kamera di AR.** Tulisan di bawah petunjuk belok memberi tahu "Arah kamera sudah tepat", "Putar ke kiri 45°", "Putar ke kanan 45°", atau "Berbalik arah". Titik hijau di pita kompas adalah arah yang dituju.
- **Arah AR tidak lagi kosong saat GPS lemah**, termasuk pada perjalanan jauh. Urutannya: arah jalur, arah kembali ke jalur bila Anda di luar jalur, lalu arah garis lurus ke tujuan.
- **Segitiga di titik lokasi pada peta** menunjukkan arah hadap perangkat. Segitiganya memudar bila kompas belum tepat.

Hitungannya ada di `AimGuide.java`, sensornya di `HeadingSensor.java`.

## Cara kerjanya

| Bagian | Dibuat dengan | Letak |
|---|---|---|
| Peta, GPS, rute, jurnal, tampilan, kamera, ARCore | Java | `android-mapar/` |
| Panah, lambang belok, jarak, dan pin 3D di layar AR | Godot | `skrip/lapisan_ar.gd`, `adegan/lapisan_ar.tscn` |
| Iklan untuk seluruh aplikasi | Godot (GDScript) | `iklan/` |

Kode Java dibungkus menjadi plugin Godot di `addons/mapar/`. Pustaka jadinya sudah tersedia, jadi proyek bisa langsung diekspor tanpa membangun Java dulu.

Bila Godot gagal berjalan di suatu HP, layar AR otomatis memakai penggambar 3D lama (Filament).

## Memasang APK yang sudah jadi

`Map.AR-v2.3.0.apk` dikirim terpisah dari ZIP ini. Pasang langsung di atas versi sebelumnya (2.1.1 atau 2.2.0); data yang tersimpan tetap ada. APK itu belum berisi iklan.

## Membuka proyek

1. Ekstrak ZIP ini.
2. Di Godot 4.7.2, pilih **Import**, lalu `project.godot`. Ekspor APK diuji dengan 4.7.2; untuk versi lain, samakan nomor `org.godotengine:godot` di `android-mapar/build.gradle` dan bangun ulang.
3. Tekan **F5** untuk pratinjau AR. Peta, GPS, dan menu hanya ada di APK, karena memakai layanan Android.

Tombol pratinjau: Spasi jalan/berhenti, panah atas jalan cepat, seret tetikus melihat sekitar, M peta, R ulang.

## Membuat APK

Butuh internet pada build pertama, Android SDK (platform 36, build-tools 36.1.0), dan JDK 17.

1. **Editor > Manage Export Templates**: unduh template untuk versi Godot Anda.
2. **Editor > Editor Settings > Export > Android**: isi folder Android SDK dan JDK.
3. **Project > Install Android Build Template**.
4. **Project > Export > Android**: isi keystore Anda di bagian Keystore, lalu **Export Project**.

APK hanya bisa memperbarui Map.AR yang sudah terpasang bila ditandatangani dengan kunci yang sama. Dengan kunci lain, aplikasi lama harus dihapus dulu dan datanya ikut hilang. Kunci tidak disertakan di ZIP ini.

Untuk Play Store, ekspor sebagai AAB dengan kunci rilis Anda sendiri.

### Mengapa APK jauh lebih besar dari proyek

ZIP proyek (sekitar 9 MB) hanya berisi kode, model 3D, dan plugin Map.AR. APK (182 MB) juga membawa mesin Godot serta pustaka peta dan AR supaya bisa berjalan sendiri di HP. Sekitar 146 MB di antaranya adalah mesin Godot, yang disertakan dua kali: untuk HP 64-bit (71 MB) dan HP lama 32-bit (75 MB).

Cara memperkecil:

- **Hanya untuk perangkat 64-bit** (misalnya Xiaomi Pad 7): matikan `armeabi-v7a` di **Project > Export > Android > Architectures**, lalu ekspor lagi. Ukurannya menjadi sekitar 95 MB (perkiraan).
- **Untuk Play Store:** ekspor sebagai AAB, supaya tiap HP hanya mengunduh bagian yang cocok.

## Memasang iklan

APK yang dikirim belum berisi iklan. Tulis kode iklan di satu file baru, `iklan/penyedia.gd` (`extends Node`). File itu dijalankan otomatis saat aplikasi dibuka; file lain tidak perlu diubah.

| Dari `Iklan` | Kegunaan |
|---|---|
| `berjalan` | `true` selama navigasi |
| `jalan_berubah(berjalan)` | Navigasi dimulai atau berakhir. Sembunyikan banner selama navigasi |
| `sudah_tiba` | Pemakai sampai di tujuan |
| `perjalanan_ditutup` | Ringkasan perjalanan ditutup; saat yang wajar untuk iklan layar penuh |
| `ruang_bawah = 50.0` | Seluruh tampilan naik 50 dp untuk memberi tempat banner |

### Contoh dengan AdMob

1. Pasang plugin **AdMob** dari Poing Studios (rilis 5.1.0), lalu aktifkan di **Project > Project Settings > Plugins**. Biarkan plugin **MapAR** tetap aktif.
2. Salin `iklan/contoh/penyedia_admob.txt` menjadi `iklan/penyedia.gd`. Isinya memakai ID uji Google.
3. Ekspor seperti biasa.
4. Untuk rilis, ganti ID iklan di `penyedia.gd` dan App ID di **Project Settings > Admob > General**.

Jaringan iklan lain bisa dipakai bila ada plugin Android untuk Godot 4. Bila terbit di Play Store, isi bagian Ads dan Data safety, serta siapkan kebijakan privasi.

## Mengubah kode Java

1. Ubah file di `android-mapar/src/main/java/`.
2. Di folder `android-mapar`, jalankan `gradlew.bat salinKeGodot` (Windows) atau `./gradlew salinKeGodot`. Folder SDK dibaca dari `ANDROID_HOME`, atau dari file `local.properties` berisi `sdk.dir=...`.
3. Ekspor lagi dari Godot.

Nomor versi ada di dua tempat dan harus sama: **Project > Export > Android > Version**, serta `kodeVersi` dan `namaVersi` di `android-mapar/build.gradle` (lalu jalankan `salinKeGodot`). Bila model 3D diubah, jangan ganti nama bendanya.

## Uji otomatis

    godot --headless --path . --script res://uji/uji.gd

Pesan galat "GeoJSON tidak sah" di awal memang bagian dari uji. Uji logika Java ada di `android-mapar/checks/`.

## Status pengujian 2.3.0

**Sudah diuji:**

- Uji otomatis proyek ini di Godot 4.7.2 dan 4.8, serta uji logika Java.
- 2.3.0 di emulator Android 9: rute jalan kaki 12 km, penunjuk arah kamera (tepat, kiri, kanan, kembali ke jalur), dan segitiga arah di peta.
- 2.2.0 di emulator yang sama: pembaruan dari 2.1.1, navigasi sampai tiba, pindah ke latar belakang, ganti tema, rotasi, sinyal iklan, dan posisi ruang banner. Bagian ini tidak diubah di 2.3.0.

**Belum diuji:**

- 2.3.0 di HP atau tablet asli.
- GPS selemah ±51 m di layar AR. Emulator hanya memberi ±20 m, jadi kasus ini baru diperiksa lewat uji logika.
- Iklan sungguhan. Plugin AdMob 5.1.0 sudah aktif dan meminta iklan di emulator, tetapi server iklan tidak terjangkau dari tempat pengujian.
- Ekspor APK dengan Godot 4.8.

## Lisensi

Font Quicksand dan Inter: SIL Open Font License (`font/`). Godot Engine: MIT. Data peta: kontributor OpenStreetMap.
