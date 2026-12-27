# Screenshot Vault

Durum: Faz 1–3C tamamlandı. Faz 4'ün bir bölümü (kategori düzeltmesi, ayarlar, tanıtım) tamamlandı; kalanı aşağıda. Faz 8 (görsel analiz ve akıllı arama) kodlandı, doğruluğu gerçek görsellerle ölçülmedi. Sürüm 0.3.0, henüz yayınlanmadı.

## Mevcut özellikler

- Klasörü albüm olarak seçip tümünü veya seçilenleri içe aktarma (kuyruk, ilerleme, iptal, yeniden deneme; **derlenmedi, test edilmedi**).
- Photo Picker ile çoklu görüntü içe aktarma, galeri (yeni/eski sıralama), detay ekranı.
- Favoriler ve kayıt kaldırma (özgün dosya silinmez).
- Cihazda OCR ve görüntülerin içindeki yazıda arama.
- Cihazda görsel analiz (yemek, kedi, manzara gibi); ayarlardan kapatılabilir. Ekrandaki kategori ve etiket adlarıyla da arama yapılabilir.
- On dört kategori ve alt kategorileri, etiketler, elle kategori değiştirme, kategori ekranları.
- Dört sekme: Ana sayfa (arama, son eklenenler, en dolu kategoriler), Galeri, Ara ve Koleksiyonlar (favoriler, klasörler, kategoriler).
- Ayarlar: tema (sistem/açık/koyu), gizlilik bilgisi, sürüm, tanıtımı yeniden gösterme.
- İlk açılışta kaydırılarak geçilen ve atlanabilen üç sayfalık tanıtım.
- ZIP ile yedekleme ve geri yükleme (aşağıda ayrıntılı).
- İsteğe bağlı uygulama kilidi (biyometri veya cihazın ekran kilidi; varsayılan kapalı). Açıkken ekran görüntüsü ve son uygulamalar önizlemesi engellenir. Bu bir arayüz kilididir, veriyi şifrelemez (**derlenmedi, test edilmedi**).
- Yedi dilde arayüz (EN, TR, ES, PT, DE, FR, ID; sistem dilini izler). ES, PT, DE, FR ve ID çevirileri ana dili konuşan biri tarafından kontrol edilmedi.

## Yedekleme davranışı

- Yedek; görüntüleri, favorileri, elle seçilen kategorileri ve okunan yazıyı içeren şifresiz bir ZIP'tir.
- Önce uygulama önbelleğinde oluşturulup doğrulanır, sonra seçilen dosyaya kopyalanır. Hata olursa yarım dosya silinmeye çalışılır. Kopyalama sırasında uygulama kapanırsa yarım dosya kalabilir; içe aktarma onu reddeder.
- İçe aktarmadan önce tüm ZIP doğrulanır; bozuk yedek hiçbir kaydı değiştirmez.
- Zaten var olan görüntü ikinci kez eklenmez. Favori durumu ve elle seçilmiş kategori korunur; yalnız eksikler (elle kategori, okunan yazı, erişilemeyen dosya) tamamlanır.
- Okunamayan görüntüler yedeğe alınmaz ve sayısı bildirilir.

## Mimari

Tek modül (`app`), Kotlin ve Jetpack Compose, ViewModel + repository, Hilt ile bağımlılık yönetimi.

| Paket | İçerik |
| --- | --- |
| `core/` | veritabanı, gezinme, tema, ayarlar, metin normalleştirme, sınıflandırıcı |
| `data/` | görüntü saklama, içe aktarma, OCR kuyruğu, görsel analiz, kategorileme, repository uygulamaları |
| `domain/` | modeller ve repository arayüzleri |
| `feature/` | home, gallery, detail, search, collections, favorites, category, albums, settings, lock, onboarding |
| `di/` | Hilt modülleri |

Kullanılan başlıca teknolojiler: Room 3 (FTS5), ML Kit metin tanıma ve görsel etiketleme (APK içinde), WorkManager, Coil, Navigation Compose, Material 3.

## Tasarım

- Renk, yazı ve köşe ölçüleri `core/designsystem/Theme.kt` içindedir. Tek vurgu rengi uygulama simgesinin çivit rengidir; geri kalanı nötrdür. `values/themes.xml` ve `values-night/themes.xml` içindeki pencere rengi temanın arka planıyla aynı olmalıdır.
- Ortak parçalar `Components.kt` içindedir (`ScreenHeader`, `SectionTitle`, `Group`, `GroupRow`, `ChoiceChip`, `EmptyState`). Yeni ekranlar bunlardan kurulur; kenar boşluğu `ScreenEdge` değeridir.
- Bir sekmenin içinden açılan ekranlar `TopDestination.children` listesine yazılır; böylece alt çubukta sekme seçili kalır ve sekmeye dokunmak ilk ekrana döner.
- Ayrıntı ekranında yapılabilecek işler (favori, metni kopyala, sil) alt çubuktadır.
- Tanıtım çizimleri tema renkleriyle kodda çizilir (`Pictures.kt`); yere göre küçülür, yatay ekranda gösterilmez.
- Simgeler Google'ın Material Symbols (Rounded) ailesindendir, Apache 2.0 lisanslıdır.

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

## Kategoriler

- On dört kategori: Alışveriş, Fişler ve faturalar, Seyahat, Yemek ve tarifler, Sosyal medya, İş ve eğitim, Belgeler, Teknoloji, Finans, Sağlık, İnsanlar ve evcil hayvanlar, Doğa, Eğlence ve hobi, Diğer. Bunların 59 alt kategorisi vardır.
- Okunan yazıdaki Türkçe ve İngilizce anahtar sözcüklerle, cihazda ve her zaman aynı sonucu verecek şekilde puanlanır (`CategoryClassifier`). Güçlü ifade 3, orta 2, zayıf 1 puan; her terim bir kez sayılır. En az 3 puan ve ikinciyle 2 puan fark yoksa görüntü kategorisiz kalır; "Diğer" yalnız elle seçilir.
- Elle seçilen kategori otomatik olarak değiştirilmez; detay ekranından yeniden hesaplatılabilir.
- Kategoriler sabit kimliklerle `category` tablosundadır. Kurallar değişip `CategoryClassifier.VERSION` artırılınca otomatik kategoriler açılışta yeniden hesaplanır.
- Sınırlar: anahtar sözcük eşleştirmesi yanılabilir; yalnız Türkçe ve İngilizce; OCR hataları sonucu etkiler.

## Görsel analiz ve akıllı arama (Faz 8)

- ML Kit image labeling modeli APK içindedir; görüntü cihazdan çıkmaz. Model emin değilse etiket ve kategori verilmez, yazının verdiği kategori normalde önce gelir.
- Bir ekran görüntüsü, ekranında görünen şeye göre kategorilenmez. Ekran görüntüsü olduğu dosya adından, ad bir şey söylemiyorsa modelin kararından anlaşılır.
- Kuyruk `visual_analysis` tablosundadır: yazıların okunması bitince 10'luk partilerle, tek tek işlenir; pil düşükken veya cihaz çok sıcakken bekler (OCR de öyle). Başarısız görüntü en çok üç kez denenir. O an açılamayan görüntü hakkını kaybetmez; uygulama yeniden başlayınca veya ayarlardaki "Yeniden dene" ile tekrar denenir.
- `VisualMapper.VERSION` artırılınca bütün görüntülere bir kez daha bakılır.
- Arama sonuçlarının sırası: kullanıcının etiketi, elle seçilen kategori, analiz sonucu, yazıdaki eşleşme, zayıf işaretler. Kategori, alt kategori ve etiketler, uygulamanın yedi dilinde ekranda yazdığı adla da bulunur. Uygulama Türkçeyken yazıda çoğul ve yumuşamış biçimler de aranır ("faturalar" → "fatura", "kitap" → "kitabı").
- Sınırlar: güven eşikleri gerçek görsellerle ayarlanmadı; bellek, süre ve pil gerçek cihazda ölçülmedi. Ş/s ve ı/i aynı sayıldığı için "kışı" araması "kişi" gibi anlaşılır.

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

1. `build`: debug ve release derlemesi, lint, birim testleri. Depodaki veritabanı şeması derleyicinin çıktısıyla aynı değilse durur.
2. `device-test`: API 26, 29, 30 ve 36 emülatörlerinde testler; API 36'da ayrıca küçültülmüş release APK ile açılış, yazı okuma ve görsel analiz testi. Emülatöre yer açmak için sunucudaki kullanılmayan araçlar silinir.

Elle başlatma: Actions → Android build → Run workflow → dalı seçin. ("Run workflow" düğmesi, iş akışı dosyası varsayılan dalda da varsa görünür.)

Derleme işi APK'da INTERNET izni olmadığını da denetler. `release-test-apk` her çalışmada yeni, geçici bir anahtarla imzalanır; mağazaya yüklenmez.

Çıktılar (çalışma sayfasının "Artifacts" bölümü): `release-test-apk`, `debug-apk`, `reports-and-schemas`, `test-results-api26/29/30/36`.

## İmzalama

Depoda anahtar yoktur ve eklenmemelidir. Release APK'yı kurmak için kendi anahtarınızla imzalayın:

    apksigner sign --ks <anahtar.jks> --out app-release.apk app/build/outputs/apk/release/app-release-unsigned.apk

Farklı anahtarla imzalanmış bir sürüm, kurulu olanın üzerine güncellenemez; önce kaldırmak gerekir. Mağaza imzalaması Faz 6'dadır.

## Veritabanı ve migration

- Room 3, sürüm 6. Şemalar `app/schemas/` altındadır. `4.json`, `5.json` ve `6.json` derleme yapılmadan üretildi; kimlik özetleri, Room derleyicisinin kullandığı yöntemle yeniden hesaplanıp doğrulandı.
- 1 → 2: `screenshot` tablosuna `storageType TEXT NOT NULL DEFAULT 'REFERENCE'` sütunu ve `dateAdded` indeksi eklenir. Mevcut satırlar korunur.
- 2 → 3: `ocrAttempts INTEGER NOT NULL DEFAULT 0` sütunu ve `screenshot_fts` (FTS5) sanal tablosu eklenir. Mevcut kayıtlar ve favoriler korunur.
- 3 → 4: yalnız `import_batch` ve `import_item` tabloları eklenir. Mevcut tablolar ve FTS5 indeksi değişmez.
- 4 → 5: `screenshot` tablosuna `subcategoryId`, `categoryConfidence`, `classifierVersion` (0) ve `contentFormat` (UNKNOWN) sütunları, ayrıca boş `tag` ve `screenshot_tag` tabloları eklenir. Mevcut değerler değişmez, yeniden sınıflandırma yapılmaz.
- 5 → 6: yalnız boş `visual_analysis` tablosu eklenir. Mevcut tablolar değişmez.
- Yıkıcı migration kullanılmaz.

## Bilinen sınırlar

- Photo Picker gerçek dosya adı yerine sayısal bir ad verebilir. Böyle bir ekran görüntüsü ancak görsel analiz açıksa tanınır.
- Android 8.0–8.1 HEIC çözemez; bu dosyalar "dosya bozuk" olarak reddedilir.
- İçe aktarma kuyruğu kalıcıdır. Uygulama, erişim güvenceye alınmadan kapanırsa ilgili dosyaların yeniden seçilmesi gerekebilir.
- Aktarım ön plan hizmeti kullanmaz; uygulama arka plandayken sistem geciktirebilir.
- Sistem seçicisi otomatik testlerde sürülmez; iptal, çoklu seçim ve yeniden başlatma sonrası erişim gerçek cihazda elle denenir (Faz 3a'da geçti).
- Sıralama içe aktarma tarihine göredir.

## Kontrol listesi

- [x] Faz 1: mimari
- [x] Faz 2: temel (onaylandı; Faz 3a bunun üzerine kuruldu)
  - [x] Elle kontrol: açık ve koyu tema, Android 10+ gerçek cihaz (depo sahibinin işareti)
- [x] Faz 3a: Photo Picker, galeri, detay, favoriler (onaylandı)
  - [x] Gerçek cihaz: çoklu içe aktarma, uygulama ve cihaz yeniden başlatma sonrası kalıcılık, yinelenen engelleme, favoriler, özgün dosyayı silmeden kaldırma, seçiciyi iptal etme
- [x] Faz 3b: OCR kuyruğu, FTS5, arama (tamamlandı)
  - [x] CI: debug ve release derlemesi, lint, birim testleri, API 26/29/36 cihaz testleri (commit `f28895e`)
  - [x] Release APK'da OCR duman testi (yalnız API 36 emülatörü)
  - [x] Gerçek cihaz: çevrimdışı OCR (kullanıcı bildirimi, debug sürümü)
  - [ ] Gerçek cihaz: release sürümü denemesi
  - [x] Onay
- [x] Faz 3c: kategoriler
- [ ] Faz 4
  - [x] 4.0: CI'da test APK'sı ve cihaz testi listesi (`docs/DEVICE_TEST_3C.md`)
  - [x] 4.1: "example", "cookie", "tarife" kaynaklı yanlış kategori
  - [x] 4.2: ayarlar
  - [x] 4.3: tanıtım
  - [x] 7 dil ve dışa/içe aktarma (**derlenmedi, test edilmedi**)
  - [ ] AdMob, UMP
  - [ ] 4.1–4.3 için gerçek cihaz denemesi
- [ ] Faz 5: test, erişilebilirlik, performans
- [ ] Faz 6: imzalama, gizlilik politikası, mağaza metni, AAB
- [ ] Faz 8: görsel analiz ve akıllı arama (`docs/PHASE8_REPORT.md`)
  - [x] 8A–8G: kod
  - [ ] Gerçek görsellerle doğruluk ölçümü ve eşik ayarı
  - [ ] Gerçek cihazda bellek, süre, pil ve ısı ölçümü

## Bilinen sınırlamalar

- Arapça ve Kiril yazılar okunmaz.
- Yazıdan kategorileme yalnız Türkçe ve İngilizce anahtar sözcüklere dayanır.
- Yedekleme için geçici olarak yedek boyutu kadar boş alan gerekir; ilerleme yüzdesi ve iptal yoktur.
- Geri yüklenen görüntüler uygulama içine kopyalanır.
- Uygulama kaldırılırsa kayıtlar silinir; önceden yedek dışa aktarılmalıdır. Yedek şifrelenmez.

## Gelecek geliştirmeler (henüz yapılmadı)

- Çok dilli sınıflandırma.
- Faz 3D: ilk Google Play yayınından sonraya ertelendi.
