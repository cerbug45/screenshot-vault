# Screenshot Vault

Durum: Faz 2 kodu hazır, **henüz hiç derlenmedi ve test edilmedi**.

## Gereksinimler
| Araç | Sürüm |
| --- | --- |
| JDK | 17 |
| Gradle (wrapper) | 9.6.0 |
| Android Gradle Plugin | 9.4.0 |
| Kotlin / KSP | 2.4.10 / 2.3.10 |
| compileSdk / targetSdk / minSdk | 37 / 36 / 26 |

compileSdk 37 gereklidir: Compose 1.12+ bunu ister. targetSdk davranışı belirler ve 36'dır.

## Android Studio ile
1. AGP 9.4 destekleyen güncel Android Studio kurun; SDK Manager'dan Android SDK 37'yi indirin.
2. Bu klasörü açın, Gradle eşitlemesini bekleyin, `app` yapılandırmasını çalıştırın.

Komut satırı:

    ./gradlew :app:assembleDebug
    ./gradlew :app:connectedDebugAndroidTest   # bağlı cihaz veya emülatör gerekir

## GitHub Actions ile
1. Boş bir depo açın. Bu klasörün **içindekileri** depo köküne gönderin (`.github` dahil).
2. Actions sekmesinde "Android build" çalışır: debug ve release derlemesi, lint, ardından API 29 ve 36 emülatörlerinde testler.
3. APK, çalışmanın `debug-apk` ekindedir. Release çıktısı imzasızdır.

## Veritabanı ve migration
- Room 3, sürüm 1. Şema JSON'u ilk derlemede `app/schemas/` altına yazılır; depoya ekleyin.
- Şema değişince sürümü artırın ve AutoMigration ya da `Migration` (SQLiteConnection API) yazın.
- Yıkıcı migration kullanılmaz.

## Kontrol listesi
- [x] Faz 1: mimari
- [ ] Faz 2: temel (derleme, lint ve iki emülatör testi yeşil olunca tamam)
  - [ ] Elle kontrol: açık ve koyu tema, Android 10+ gerçek cihaz
- [ ] Faz 3a: klasör erişimi, Photo Picker, galeri, detay
- [ ] Faz 3b: OCR kuyruğu, FTS5, arama
- [ ] Faz 3c: kategoriler, favoriler
- [ ] Faz 4: tanıtım, ayarlar, 7 dil (şimdi EN ve TR), dışa/içe aktarma, AdMob, UMP
- [ ] Faz 5: test, erişilebilirlik, performans
- [ ] Faz 6: imzalama, gizlilik politikası, mağaza metni, AAB
