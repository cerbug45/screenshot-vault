# Screenshot Vault

Durum: Faz 3B tamamlandı; Faz 3C (kategoriler) onay öncesi.

Uygulamada şu an olanlar: çoklu görüntü içe aktarma, galeri ızgarası (tümü/favoriler, yeni/eski sıralama), detay ekranı, favori ve kaldırma, Favoriler sekmesi, açık/koyu tema, İngilizce ve Türkçe arayüz, ekran görüntülerinin içindeki yazıda arama.

## Görüntü saklama stratejisi

- Görüntüler sistemin Photo Picker'ı ile seçilir (yoksa dosya seçiciye düşülür). Uygulama depolama izni istemez.
- Varsayılan: **kopya alınmaz**. Yalnızca URI saklanır ve kalıcı okuma izni alınır (`storageType = REFERENCE`).
- Sistem kalıcı izin vermezse ya da izin sınırı dolmuşsa (Android 10 ve altı 128, üstü 512) dosya `files/imports/` altına kopyalanır (`COPY`). Sınır aşılırsa sistem en eski izni sessizce sildiği için bu gereklidir.
- Yinelenenler URI veya SHA-256 ile bulunur. Erişimi kaybolmuş bir görüntü yeniden seçilirse kayıt onarılır; favori korunur.
- Kaldırma yalnızca kaydı, izni ve varsa uygulamanın kendi kopyasını siler. Kullanıcının özgün dosyası silinmez.
- Veritabanında bitmap tutulmaz; piksel çözmeden yalnızca boyutlar okunur, Coil ekrandaki boyuta küçültür.

## OCR, arama ve gizlilik

- OCR ve arama tamamen cihazda çalışır. ML Kit modelleri APK içindedir; indirme yapılmaz. Uygulamanın INTERNET izni yoktur.
- Latin, Çince, Japonca, Korece ve Devanagari okunur. **Arapça ve Kiril (Rusça vb.) okunmaz.** Ayrıntı ve APK boyutu: [docs/LANGUAGES.md](docs/LANGUAGES.md).
- İçe aktarılan görüntü `PENDING` olur; tek bir WorkManager zinciri görüntüleri sırayla işler (`PROCESSING`, `COMPLETED`, `FAILED`). Pil düşükken bekler.
- Faz 3A'da eklenen görüntüler yeniden eklenmeden kuyruğa girer.
- Arama SQLite FTS5 kullanır. Özgün metin değiştirilmez; indekse normalleştirilmiş bir kopya yazılır (Türkçe I/İ/ı/i aynı sayılır, Çince ve Japonca karakter karakter aranır).

## Kategoriler (Faz 3C)

- Dokuz kategori: Alışveriş, Fişler ve faturalar, Seyahat, Yemek ve tarifler, Sosyal medya, İş ve eğitim, Belgeler, Teknoloji, Diğer.
- Okunan yazıdaki Türkçe ve İngilizce anahtar sözcüklerle, cihazda ve her zaman aynı sonucu verecek şekilde puanlanır (`CategoryClassifier`). Güçlü ifade 3, orta 2, zayıf 1 puan; her terim bir kez sayılır. En az 3 puan yoksa "Diğer". Eşitlikte kuralların sırası geçerlidir (önce Fişler).
- Yazısı okunmamış görüntüye kategori atanmaz. Elle seçilen kategori otomatik olarak değiştirilmez; detay ekranından yeniden hesaplatılabilir.
- Veritabanı şeması değişmedi (sürüm 3): var olan `category` tablosu sabit kimliklerle doldurulur, `categoryId` ve `categoryIsManual` kullanılır. Eski kayıtlar açılışta kategorilenir.
- Sınırlar: anahtar sözcük eşleştirmesi yanılabilir; yalnız Türkçe ve İngilizce; OCR hataları sonucu etkiler. Kurallar ileride değişirse önceden atanmış kategoriler kendiliğinden yeniden hesaplanmaz.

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
    ./gradlew :app:testDebugUnitTest
    ./gradlew :app:connectedDebugAndroidTest   # bağlı cihaz veya emülatör gerekir

Android Studio kullanıyorsanız AGP 9.4'ü destekleyen bir sürüm ve Android SDK 37 gerekir.

## GitHub Actions

`.github/workflows/build.yml` ("Android build") her push ve pull request'te çalışır; elle de başlatılabilir.

1. `build`: debug ve release derlemesi, lint, birim testleri.
2. `device-test`: API 26, 29 ve 36 emülatörlerinde testler; API 36'da ayrıca küçültülmüş release APK açılış testi. Emülatöre yer açmak için sunucudaki kullanılmayan araçlar silinir.

Elle başlatma: Actions → Android build → Run workflow → dalı seçin. ("Run workflow" düğmesi, iş akışı dosyası varsayılan dalda da varsa görünür.)

Çıktılar (çalışma sayfasının "Artifacts" bölümü): `debug-apk`, `reports-and-schemas`, `test-results-api26/29/36`.

## İmzalama

Depoda anahtar yoktur ve eklenmemelidir. Release APK'yı kurmak için kendi anahtarınızla imzalayın:

    apksigner sign --ks <anahtar.jks> --out app-release.apk app/build/outputs/apk/release/app-release-unsigned.apk

Farklı anahtarla imzalanmış bir sürüm, kurulu olanın üzerine güncellenemez; önce kaldırmak gerekir. Mağaza imzalaması Faz 6'dadır.

## Veritabanı ve migration

- Room 3, sürüm 3. Şemalar `app/schemas/` altındadır.
- 1 → 2: `screenshot` tablosuna `storageType TEXT NOT NULL DEFAULT 'REFERENCE'` sütunu ve `dateAdded` indeksi eklenir. Mevcut satırlar korunur.
- 2 → 3: `ocrAttempts INTEGER NOT NULL DEFAULT 0` sütunu ve `screenshot_fts` (FTS5) sanal tablosu eklenir. Mevcut kayıtlar ve favoriler korunur.
- Yıkıcı migration kullanılmaz.

## Bilinen sınırlar

- Photo Picker gerçek dosya adı yerine sayısal bir ad verebilir.
- Android 8.0–8.1 HEIC çözemez; bu dosyalar "dosya bozuk" olarak reddedilir.
- İçe aktarma sırasında sistem uygulamayı kapatırsa kalan görüntüler yeniden seçilmelidir (açılışta uyarı gösterilir).
- Sistem seçicisi otomatik testlerde sürülmez; iptal, çoklu seçim ve yeniden başlatma sonrası erişim gerçek cihazda elle denenir (Faz 3a'da geçti).
- Sıralama içe aktarma tarihine göredir.

## Kontrol listesi

- [x] Faz 1: mimari
- [x] Faz 2: temel (onaylandı; Faz 3a bunun üzerine kuruldu)
  - [ ] Elle kontrol: açık ve koyu tema, gerçek cihaz (kayıtlı sonuç yok)
- [x] Faz 3a: Photo Picker, galeri, detay, favoriler (onaylandı)
  - [x] Gerçek cihaz: çoklu içe aktarma, uygulama ve cihaz yeniden başlatma sonrası kalıcılık, yinelenen engelleme, favoriler, özgün dosyayı silmeden kaldırma, seçiciyi iptal etme
- [x] Faz 3b: OCR kuyruğu, FTS5, arama (tamamlandı)
  - [x] CI: debug ve release derlemesi, lint, birim testleri, API 26/29/36 cihaz testleri (commit `f28895e`)
  - [x] Release APK'da OCR duman testi (yalnız API 36 emülatörü)
  - [x] Gerçek cihaz: çevrimdışı OCR (kullanıcı bildirimi, debug sürümü)
  - [ ] Gerçek cihaz: release sürümü denemesi
  - [x] Onay
- [ ] Faz 3c: kategoriler (CI yeşil, commit `63d3092`; gerçek cihaz denemesi ve onay bekliyor)
- [ ] Faz 4: tanıtım, ayarlar, 7 dil (şimdi EN ve TR), dışa/içe aktarma, AdMob, UMP
- [ ] Faz 5: test, erişilebilirlik, performans
- [ ] Faz 6: imzalama, gizlilik politikası, mağaza metni, AAB
