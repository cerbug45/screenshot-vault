# Screenshot Vault

Durum: Faz 2 (temel). Derleme, lint ve emülatör testleri GitHub Actions'ta çalıştırılır. Faz 3 başlamadı.

Uygulamada şu an olanlar: dört sekme (Ana sayfa, Galeri, Ara, Favoriler), açık/koyu tema, İngilizce ve Türkçe metinler, Room veritabanı şeması ve ana sayfadaki iki sayaç. Görüntü içe aktarma, OCR ve arama henüz yoktur.

## Gereksinimler

| Araç | Sürüm |
| --- | --- |
| JDK | 17 |
| Gradle (wrapper) | 9.6.0 |
| Android Gradle Plugin (yerleşik Kotlin) | 9.4.0 |
| Kotlin / KSP | 2.4.10 / 2.3.10 |
| Hilt | 2.60.1 |
| Room 3 / sqlite-bundled | 3.0.3 / 2.7.1 |
| Compose BOM | 2026.09.00 |
| compileSdk / targetSdk / minSdk | 37 / 36 / 26 |

`compileSdk 37` zorunludur: `androidx.hilt` 1.4.0 ve `navigation-compose` 2.10.2 gibi bağımlılıklar bunu ister (36 ile `checkDebugAarMetadata` başarısız olur). Çalışma zamanı davranışını `targetSdk` belirler. En düşük desteklenen sürüm Android 8.0'dır (API 26).

## Komutlar

    ./gradlew :app:assembleDebug
    ./gradlew :app:assembleRelease             # çıktı imzasızdır
    ./gradlew :app:lintDebug
    ./gradlew :app:connectedDebugAndroidTest   # bağlı cihaz veya emülatör gerekir

Android Studio kullanıyorsanız AGP 9.4'ü destekleyen bir sürüm ve Android SDK 37 gerekir.

## GitHub Actions

`.github/workflows/build.yml` ("Android build") her push ve pull request'te çalışır; elle de başlatılabilir.

1. `build`: debug ve release derlemesi, lint.
2. `device-test`: API 26, 29 ve 36 emülatörlerinde testler. Emülatöre yer açmak için sunucudaki kullanılmayan araçlar silinir.

Elle başlatma: Actions → Android build → Run workflow → dalı seçin. ("Run workflow" düğmesi, iş akışı dosyası varsayılan dalda da varsa görünür.)

Çıktılar (çalışma sayfasının "Artifacts" bölümü): `debug-apk`, `reports-and-schemas`, `test-results-api26/29/36`.

## İmzalama

Depoda anahtar yoktur ve eklenmemelidir. Release APK'yı kurmak için kendi anahtarınızla imzalayın:

    apksigner sign --ks <anahtar.jks> --out app-release.apk app/build/outputs/apk/release/app-release-unsigned.apk

Farklı anahtarla imzalanmış bir sürüm, kurulu olanın üzerine güncellenemez; önce kaldırmak gerekir. Mağaza imzalaması Faz 6'dadır.

## Veritabanı ve migration

- Room 3, sürüm 1. Şema `app/schemas/` altındadır ve depoda tutulur.
- Şema değişince sürümü artırın ve AutoMigration ya da `Migration` (SQLiteConnection API) yazın.
- Yıkıcı migration kullanılmaz.

## Bilinen sınırlar

- Testler emülatördedir; gerçek cihaz ve açık/koyu tema için elle kontrol gerekir.
- Testler debug derlemesine karşı çalışır. Küçültülmüş release APK CI'da otomatik denenmez.
- Android 17 (API 37) üzerinde test yapılmadı.

## Kontrol listesi

- [x] Faz 1: mimari
- [ ] Faz 2: temel (CI yeşil; elle kontrol ve onay bekliyor)
  - [ ] Elle kontrol: açık ve koyu tema, gerçek cihaz
- [ ] Faz 3a: klasör erişimi, Photo Picker, galeri, detay
- [ ] Faz 3b: OCR kuyruğu, FTS5, arama
- [ ] Faz 3c: kategoriler, favoriler
- [ ] Faz 4: tanıtım, ayarlar, 7 dil (şimdi EN ve TR), dışa/içe aktarma, AdMob, UMP
- [ ] Faz 5: test, erişilebilirlik, performans
- [ ] Faz 6: imzalama, gizlilik politikası, mağaza metni, AAB
