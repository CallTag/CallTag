# CallTag Android

Aplikasi Android untuk identifikasi reputasi nomor penelepon, penyaringan panggilan masuk (`CallScreeningService`), pelaporan nomor spam/penipuan berbasis komunitas, serta direktori nomor darurat dan instansi resmi di Indonesia.

## Teknologi Utama

- **Bahasa & UI:** Kotlin + Jetpack Compose (Material 3)
- **Penyimpanan Lokal (Offline-First):** Room SQLite + Jetpack DataStore
- **Jaringan:** Retrofit + OkHttp (`ApiService`, kontrak OpenAPI `1.3.0`)
- **Sinkronisasi & Autentikasi:** WorkManager + Android Credential Manager (Google Sign-In)

## Menjalankan & Menguji Lokal

1. Pastikan folder `apidocs/` berada sejajar dengan `CallTag/` (untuk `ContractParityTest.kt`).
2. Buka `CallTag/` di Android Studio (Gradle JDK 17, Android SDK 34), atau bangun dari terminal:

```bash
# Jalankan unit test & kompilasi Kotlin
./gradlew compileDebugKotlin testDebugUnitTest

# Bangun APK debug menuju backend lokal (emulator: 10.0.2.2) atau API live
./gradlew assembleDebug -PbaseApiUrl="https://api.calltag.my.id/"
```

Di Windows PowerShell, gunakan `.\gradlew.bat` dan apit properti `-P` dengan tanda kutip (`"-PbaseApiUrl=..."`).
