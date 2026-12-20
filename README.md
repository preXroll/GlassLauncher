# Glass Launcher

iOS'tan esinlenen, sade bir Android launcher (Kotlin, harici UI kütüphanesi yok).

## Özellikler

- Sayfalı ana ekran (4 sütun) ve ilk sayfada saat/tarih widget'ı
- Tüm ikonlar aynı yuvarlatılmış kare maskeye oturtulur
- Cam efektli Dock (en fazla 4 uygulama); ilk açılışta telefon, mesaj, tarayıcı ve kamera seçilir
- Uygulama Kitaplığı: son sayfada kategorilere göre gruplar, gruba dokununca klasör paneli
- Arama: ana ekranda aşağı kaydırın veya "Ara" düğmesine dokunun (Türkçe karakter duyarsız)
- Düzenleme modu: boş alana uzun basın, ikonlar titrer; `+` / `−` ile Dock'a ekleyin / çıkarın
- İkona uzun basınca menü: Dock'a ekle/çıkar, uygulama bilgisi, kaldır
- Uygulama açılırken büyüme animasyonu; yükleme/kaldırma anında liste otomatik güncellenir
- Cihazın duvar kağıdını gösterir (Android 12+ üzerinde arama panelinde bulanıklık)

Henüz yok: sürükle-bırak ile sıralama, klasör oluşturma, bildirim rozetleri.

## Derleme

Android Studio (Ladybug veya yenisi) ile klasörü açıp **Run** deyin. Gradle wrapper
dosyaları depoda yok; Android Studio senkronizasyonda kendisi halleder. Komut satırından:

```bash
gradle wrapper --gradle-version 8.9   # bir kez
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Gereksinimler: JDK 17, Android SDK 35, minSdk 26 (Android 8.0).

Uygulamayı kurduktan sonra **Ayarlar → Uygulamalar → Varsayılan uygulamalar → Ana ekran
uygulaması** bölümünden Glass Launcher'ı seçin.

## GitHub'a gönderme

```bash
chmod +x push_to_github.sh
./push_to_github.sh                      # özel repo, adı klasör adı
./push_to_github.sh -n glass-launcher -p # herkese açık repo
```

Betik sırasıyla: git deposunu başlatır, her şeyi commit eder, repoyu GitHub'da oluşturur
(`gh` oturumu veya `GITHUB_TOKEN` varsa) ve `main` dalını gönderir. İkisi de yoksa boş bir
repo URL'si ister. Sonraki çalıştırmalarda yeni değişiklikleri commit edip push eder.

`main` dalına her push'ta `.github/workflows/build.yml` debug APK derler; APK'yı Actions
sekmesindeki çıktılardan indirebilirsiniz.
