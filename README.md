# Void Movstar

Aplikasi pengelola module ZIP bertema hitam. Kompatibel Android 6.0 (API 23) sampai Android 16 (API 36).

## Build otomatis di GitHub
1. Upload folder ini ke repo GitHub.
2. Buka tab **Actions**, pilih workflow **Build APK**, lalu tekan **Run workflow** kalau tidak otomatis jalan.
3. Setelah selesai, unduh artifact **VoidMovstar-debug** dan pasang APK-nya.

## Build lokal
Buka folder ini di Android Studio, tunggu Gradle sync, lalu pilih **Build > Build APK(s)**.

## Format module
ZIP harus berisi `module.prop` di root:

```
id=contoh_modul
name=Contoh Modul
version=1.0
versionCode=1
author=Nama Kamu
description=Deskripsi singkat
```

Opsional: `apply.sh` dijalankan saat switch dinyalakan, `revert.sh` saat dimatikan. Keduanya hanya jalan kalau perangkat sudah root.

## Catatan
- Eksekusi skrip saat ini hanya lewat `su` (root). Dukungan Shizuku/ADB belum ada.
- Ekstraksi ZIP memeriksa path agar file tidak keluar dari folder module.
