# HyperPulse Island (Android 14 / HyperOS 1 Non-Root)

Aplikasi Dynamic Island standalone (**tanpa UBL dan tanpa Root**) yang dirancang khusus untuk **Xiaomi 12 Lite (`taoyao`)** dan perangkat Android 14 / HyperOS 1 dengan kamera punch-hole di tengah, mengusung tampilan kapsul kaca gelap dan mode **Dual-Pill** terinspirasi dari HyperIsland di HyperOS 3.

---

## Fitur Utama

1. **Kontrol Musik & Media (`MediaSessionManager`)**
   - Mendeteksi Spotify, YouTube Music, Apple Music, Mi Music, dll.
   - Pill ringkas menampilkan sampul album + equalizer waveform animasi dengan aksen warna sampul.
   - Kartu ekspansi dilengkapi tombol Play/Pause, Next, Previous, dan Seekbar interaktif.
2. **Timer & Stopwatch**
   - Mendeteksi timer dari aplikasi Jam (Google Clock / HyperOS Clock) secara real-time.
   - Dilengkapi **Timer Cepat Bawaan** (30 detik – 10 menit) langsung dari dalam aplikasi.
3. **Animasi Pengisian Daya (`BatteryMonitor`)**
   - Memunculkan splash status saat charger dipasang beserta jenis pengisian, estimasi arus (`mA`), suhu baterai, dan persentase.
   - Opsi untuk tetap menampilkan badge `%` baterai selama pengisian daya berlangsung.
4. **Notifikasi Chat, Panggilan & Balas Cepat (`RemoteInput`)**
   - Mendukung pratinjau pesan dari WhatsApp, Telegram, Instagram, Messenger, Discord, LINE, SMS, dll.
   - Mendukung tombol **Balas Cepat** langsung dari kapsul tanpa harus membuka aplikasi chat.
5. **Dual-Pill & Multi-Aktivitas (Ala HyperOS 3)**
   - Saat dua aktivitas berjalan bersamaan (misalnya Musik + Timer), pill utama tetap presisi di kamera punch-hole dan gelembung mini sekunder muncul di sampingnya.
   - Geser kiri/kanan pada pill untuk berpindah antar-aktivitas atau menutup notifikasi sementara; ketuk untuk memperbesar; tahan untuk membuka aplikasi sumber.
6. **Kalibrasi Punch-Hole Xiaomi 12 Lite**
   - Deteksi otomatis koordinat `DisplayCutout` + slider manual X, Y, lebar celah kamera, tinggi pill, radius sudut, dan opasitas.

---

## Cara Build APK

Proyek ini menggunakan **AGP 8.7.2**, **Kotlin 2.0.21**, **Gradle 8.9**, dan menargetkan **Android 14 (`compileSdk = 34`, `targetSdk = 34`, `minSdk = 31`)**.

### Opsi A — Build Otomatis via GitHub Actions (Tanpa Install Android Studio)
1. Upload/push folder proyek ini ke repositori GitHub (publik atau privat).
2. Buka tab **Actions** -> jalankan workflow **Build HyperPulse Island APK** (`.github/workflows/build-apk.yml`).
3. Unduh file `HyperPulse-Island-debug-apk` dari bagian **Artifacts** setelah build selesai.

### Opsi B — Build Lokal via Android Studio
1. Buka folder `d:\dynamic island` di **Android Studio** (Ladybug / versi terbaru).
2. Tunggu Gradle Sync & unduh Android SDK Platform 34 selesai.
3. Pilih **Build > Build Bundle(s) / APK(s) > Build APK(s)** untuk menghasilkan `app/build/outputs/apk/debug/app-debug.apk`.

---

## Panduan Setup di Xiaomi 12 Lite (HyperOS 1 / Android 14 Non-Root)

1. Pasang `app-debug.apk` di HP.
2. **Izinkan Setelan Terbatas (Wajib untuk APK sideload Android 14):**
   - Buka **Setelan > Aplikasi > Kelola aplikasi > HyperPulse Island** (atau tombol *Buka Info Aplikasi* di tab **Setup HyperOS**).
   - Ketuk ikon **titik tiga (`⋮`)** di pojok kanan atas -> pilih **Izinkan setelan terbatas** (*Allow restricted settings*).
3. **Aktifkan Aksesibilitas Overlay:**
   - Buka tab **Setup HyperOS** -> **Aktifkan Overlay** -> nyalakan **HyperPulse Island Overlay**.
4. **Aktifkan Akses Notifikasi:**
   - Buka **Izinkan Notifikasi** -> aktifkan **HyperPulse Island Notifikasi & Media**.
5. **Agar Tidak Dimatikan HyperOS 1 di Latar Belakang:**
   - **Penghemat baterai**: Pilih **Tanpa pembatasan** (*No restrictions*).
   - **Mulai otomatis (Autostart)**: Aktifkan untuk HyperPulse Island.
   - **Perizinan lainnya**: Aktifkan *Tampilkan jendela pop-up saat berjalan di latar belakang* & *Tampilkan di Layar kunci*.
   - Buka layar **Recent Apps**, tekan tahan kartu HyperPulse Island, lalu ketuk ikon **gembok** agar terkunci di memori.

---

## Catatan Arsitektur & Batasan Non-Root

- Karena tanpa UBL & root, aplikasi ini berjalan menggunakan `TYPE_ACCESSIBILITY_OVERLAY` dan `NotificationListenerService` (tidak menyentuh `SystemUI.apk`).
- Saat mengetik **Balas Cepat** di kapsul chat, jendela overlay sementara meminta fokus keyboard (`FLAG_NOT_FOCUSABLE` dilepas sebentar) lalu dikembalikan ke mode sentuh passthrough begitu balasan dikirim atau dibatalkan.
- Sentuhan di sebelah kiri/kanan kapsul (ikon jam/sinyal/baterai bilah status) tetap menembus langsung ke HyperOS 1 karena ukuran jendela overlay disesuaikan ketat dengan kapsul saat dalam mode ringkas.
