# Screenshot Vault

Durum: Faz 1–3C tamamlandı. Faz 4'ün bir bölümü (kategori düzeltmesi, ayarlar, tanıtım) tamamlandı; kalanı aşağıda. Faz 8 (görsel analiz ve akıllı arama) ve Faz 9 (belge okuma, kasa, harcama, seyahat, hatırlatıcı, şifreli yedek, performans) kodlandı; doğruluk, süre ve pil gerçek cihazda ölçülmedi ([docs/PHASE9_REPORT.md](docs/PHASE9_REPORT.md)). Faz 18: hızlı metin okuma, yedi dilde kategorileme, güvenlik, sade arayüz, Premium özellikleri ve reklam kuralları ([docs/PHASE18_REPORT.md](docs/PHASE18_REPORT.md)). Sürüm 0.3.0, henüz yayınlanmadı.

## Mevcut özellikler

- Klasörü albüm olarak seçip tümünü veya seçilenleri içe aktarma (kuyruk, ilerleme, iptal, yeniden deneme; **derlenmedi, test edilmedi**).
- Photo Picker ile çoklu görüntü içe aktarma, galeri (yeni/eski sıralama), detay ekranı.
- Favoriler ve kayıt kaldırma (özgün dosya silinmez).
- Cihazda OCR ve görüntülerin içindeki yazıda arama.
- Cihazda görsel analiz (yemek, kedi, manzara gibi); ayarlardan kapatılabilir. Ekrandaki kategori ve etiket adlarıyla da arama yapılabilir.
- On dört kategori ve alt kategorileri, etiketler, elle kategori değiştirme, kategori ekranları.
- Dört sekme: Ana sayfa (arama, son eklenenler, bugün gerekenler, en dolu kategoriler), Depolama, Araçlar ve Kasa; ortadaki + düğmesi fotoğraf veya klasör ekler.
- Ayarlar kısa bir listedir; uygulama kilidi, analiz, yedekleme, gizlilik ve Premium kendi ekranlarında açılır. Az kullanılan analiz seçenekleri "Gelişmiş" altındadır.
- Gönderme: WhatsApp gibi en son kullanılan mesajlaşma uygulaması tek dokunuşta, diğerleri yanında. Konum bilgisi silinmiş kopya; Premium ile hassas bilgileri karartan güvenli paylaşım ve PDF.
- Premium: harcamalar, ürünler, geziler, istatistikler, harcama raporu (PDF veya CSV), güvenli paylaşım, PDF, klasörlerden otomatik ekleme ve reklamsız kullanım. Kilitli bir özellik, reklam videosu izlenerek 24 saat açılabilir.
- İlk açılışta kaydırılarak geçilen ve atlanabilen dört sayfalık tanıtım.
- Belgelerin okunması (fiş, fatura, bilet, garanti…): işyeri, tarih, tutar, vergi, numara. Hepsi elle düzeltilebilir; düzeltilen değere analiz dokunmaz.
- Doğal dille arama ("geçen ay market fişi"), yazım hatası düzeltme, filtreler, sesli arama (cihazın kendi ses tanıma uygulamasıyla) ve kaynak gösteren arşiv asistanı.
- Etiket yönetimi, toplu seçim, akıllı albümler, ilişkili görseller.
- Kendi bulut hesabına yedekleme (Google Drive, OneDrive, Dropbox, WebDAV): tek görsel, seçim, kategori, etiket veya hepsi; klasör adı kullanıcının. Kurulum ve sınırlar: [docs/CLOUD.md](docs/CLOUD.md).
- Depolama: gerçekten açılacak alan, hızlı temizlik, kopyalar, benzerler, günü geçen biletler, bulutta yedeği olanlar, kategoriye göre boyut ve kaydırarak ayıklama. Görsel yalnız uygulamadan veya telefondan da silinebilir; hiçbir şey onaysız silinmez.
- Kategoride seçerek veya topluca silme ve yedekleme.
- Hassas bilgi tespiti ve PIN, parola veya biyometriyle açılan şifreli özel kasa.
- Harcamalar, ürün ve garanti takibi, elle fiyat geçmişi, geziler, hatırlatıcılar ve takvime ekleme.
- İstatistikler: analiz durumu, aylara ve yıllara göre görseller, kategori ve etiket dağılımı, depolama, harcama ve gezi özeti.
- İsteğe bağlı parola ile şifreli yedekleme ve geri yükleme (aşağıda ayrıntılı).
- İsteğe bağlı uygulama kilidi (biyometri veya cihazın ekran kilidi; varsayılan kapalı). Açıkken ekran görüntüsü ve son uygulamalar önizlemesi engellenir. Bu bir arayüz kilididir, veriyi şifrelemez (**derlenmedi, test edilmedi**).
- Yedi dilde arayüz (EN, TR, ES, PT, DE, FR, ID; sistem dilini izler). ES, PT, DE, FR ve ID çevirileri ana dili konuşan biri tarafından kontrol edilmedi.

## Yedekleme davranışı

- Yedek tek dosyadır: görüntüler, okunan yazı, analiz sonuçları, kategoriler, favoriler, etiketler, elle düzeltilen belgeler, akıllı albümler, ilişkiler, ürünler, geziler ve hatırlatıcılar.
- Parola verilirse dosya yazılırken AES-256-GCM ile şifrelenir. Özel kasa yalnızca şifreli yedeğe ve yalnızca kasanın PIN'i veya parolası girilirse eklenir. Parola hiçbir yerde saklanmaz; unutulursa yedek açılamaz.
- Yedek yeniden okunup doğrulanmadan seçilen dosyaya yazılmaz. İçe aktarmadan önce tüm dosya doğrulanır.
- Geri yükleme tek veritabanı işleminde yapılır: yanlış parola, bozuk dosya veya son anda çıkan bir hata hiçbir kaydı değiştirmez. Yarıda kesilirse sonraki açılışta bildirilir ve yeniden başlatılabilir; hiçbir şey iki kez eklenmez.
- Cihazdaki kayıtlar her zaman önceliklidir; yalnız eksikler tamamlanır.
- Eski yedekler (sürüm 2 ve 3) okunmaya devam eder. Biçim ve sınırlar: [docs/BACKUP.md](docs/BACKUP.md).

## Mimari

Tek modül (`app`), Kotlin ve Jetpack Compose, ViewModel + repository, Hilt ile bağımlılık yönetimi.

| Paket | İçerik |
| --- | --- |
| `core/` | veritabanı, gezinme, tema, ayarlar, metin normalleştirme, sınıflandırıcı, belge kuralları (`insight`), şifreleme (`vault`), görsel karşılaştırma (`vision`) |
| `data/` | görüntü saklama, içe aktarma, OCR kuyruğu, kişisel buluta yedekleme (`cloud`), silme (`removal`), görsel analiz, analiz ayarları ve işçileri (`analysis`), kategorileme, kasa, yedek, hatırlatıcı, repository uygulamaları |
| `domain/` | modeller ve repository arayüzleri |
| `feature/` | her ekran için bir paket: home, gallery, detail, search, assistant, collections, finance, product, trip, reminder, statistics, storage, vault, settings… |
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

- OCR ve arama tamamen cihazda çalışır. ML Kit modelleri APK içindedir; indirme yapılmaz. İnternet yalnız reklam, abonelik ve premium kodu için kullanılır ([PRIVACY.md](PRIVACY.md)).
- Latin, Çince, Japonca, Korece ve Devanagari okunur. **Arapça ve Kiril (Rusça vb.) okunmaz.** Ayrıntı ve APK boyutu: [docs/LANGUAGES.md](docs/LANGUAGES.md).
- İçe aktarılan görüntü `PENDING` olur; tek bir WorkManager zinciri görüntüleri işler (`PROCESSING`, `COMPLETED`, `FAILED`). Çekirdek, boş bellek, ısı ve pil tasarrufu uygunsa birkaç görüntü birlikte işlenir (`DeviceState`). Pil düşükken veya cihaz çok sıcakken bekler.
- Analiz ayarlardan duraklatılabilir. "Arka planda sürdür" açılırsa ilerleme bildirimiyle ön plan hizmeti olarak bitene kadar çalışır; varsayılan kapalıdır.
- Okunacak alfabeler seçilebilir. Varsayılan "Otomatik"tir: Latin, cihazın dillerinin alfabeleri ve görsellerde rastlananlar okunur, öteki modeller yalnız sonuç şüpheliyse denenir (`ScriptPlan`). Her alfabe ayrı bir modeldir ve süreyi yaklaşık bir kat uzatır.
- Faz 3A'da eklenen görüntüler yeniden eklenmeden kuyruğa girer.
- Arama SQLite FTS5 kullanır. Özgün metin değiştirilmez; indekse normalleştirilmiş bir kopya yazılır (Türkçe I/İ/ı/i aynı sayılır, Çince ve Japonca karakter karakter aranır).

## Kategoriler

- On dört kategori: Alışveriş, Fişler ve faturalar, Seyahat, Yemek ve tarifler, Sosyal medya, İş ve eğitim, Belgeler, Teknoloji, Finans, Sağlık, İnsanlar ve evcil hayvanlar, Doğa, Eğlence ve hobi, Diğer. Bunların 59 alt kategorisi vardır.
- Okunan yazı, uygulamanın yedi dilinde sözcüklerle (`CategoryRules`) ve yazının biçimiyle (`TextSigns`: sohbet saatleri, fiyat satırları, uçuş kodları, skorlar…) cihazda ve her zaman aynı sonucu verecek şekilde puanlanır (`CategoryClassifier`). Ekran görüntüsünün dosya adındaki uygulama adı da sayılır (`AppHints`). En az iki farklı kanıt ve ikinciye belirgin fark yoksa görüntü kategorisiz kalır; "Diğer" yalnız elle seçilir.
- Aynı başlıklı, aynı siteden veya aynı uygulamadan görseller elle aynı yere konursa sonrakiler de oraya konur (`PersonalRules`). Bir istisna alışkanlığı bitirir.
- Kurallar iki metin kümesiyle ölçülür (`CategoryCorpusTest`). İkincisi, kuralları görmemiş biri tarafından yazılmıştır; sonuç bu kümeden okunmalıdır.
- Elle seçilen kategori otomatik olarak değiştirilmez; detay ekranından yeniden hesaplatılabilir.
- Kategoriler sabit kimliklerle `category` tablosundadır. Kurallar değişip `CategoryClassifier.VERSION` artırılınca otomatik kategoriler açılışta yeniden hesaplanır.
- Sınırlar: kümeler uydurma metinlerdir, gerçek görsellerdeki doğruluk ölçülmedi. OCR hataları sonucu etkiler.

## Görsel analiz ve akıllı arama (Faz 8)

- ML Kit image labeling modeli APK içindedir; görüntü cihazdan çıkmaz. Model emin değilse etiket ve kategori verilmez, yazının verdiği kategori normalde önce gelir.
- Bir ekran görüntüsü, ekranında görünen şeye göre kategorilenmez. Ekran görüntüsü olduğu dosya adından, ad bir şey söylemiyorsa modelin kararından anlaşılır.
- Kuyruk `visual_analysis` tablosundadır: yazıların okunması bitince işlenir; pil düşükken veya cihaz çok sıcakken bekler (OCR de öyle). Başarısız görüntü en çok üç kez denenir. O an açılamayan görüntü hakkını kaybetmez; uygulama yeniden başlayınca veya ayarlardaki "Yeniden dene" ile tekrar denenir.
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

`release-test-apk` her çalışmada yeni, geçici bir anahtarla imzalanır; mağazaya yüklenmez.

Çıktılar (çalışma sayfasının "Artifacts" bölümü): `release-test-apk`, `debug-apk`, `reports-and-schemas`, `test-results-api26/29/30/36`.

## Reklam ve Premium ayarları

Gerçek kimlikler depoda durmaz; `~/.gradle/gradle.properties` içine veya derleme ortamına yazılır:

| Özellik | Ne için | Yoksa |
| --- | --- | --- |
| `admobAppId` | AdMob uygulama kimliği | Google'ın deneme kimliği |
| `admobBannerId`, `admobRewardedId` | reklam birimleri | debug: deneme reklamı; release: reklam yok |
| `playLicenseKey` | satın alma imzasının denetimi | imza denetlenmez |
| `premiumApiUrl` | premium kodu hizmeti | kod girişi kapalı |
| `premiumPublicKey` | sunucunun imzaladığı premium süresinin denetimi | imzasız süre de kabul edilir |
| `dropboxAppKey`, `oneDriveClientId` | kişisel buluta yedekleme ([docs/CLOUD.md](docs/CLOUD.md)) | o sağlayıcı kendi uygulaması üzerinden kullanılır |

Premium kodu hizmeti bir Cloudflare Worker'ıdır; kaynağı bu depoda değildir. Uygulama ondan `POST /redeem`, `GET /premium` ve `DELETE /account` ister. Gizli imza anahtarı yalnız Worker'ın gizli değişkenindedir (`ENTITLEMENT_KEY`); yenilenirse `premiumPublicKey` de değişmelidir.

Reklam kuralları `core/premium/AdPolicy.kt` içindedir ve `PremiumTest` ile sınanır.

## İmzalama

Depoda anahtar yoktur ve eklenmemelidir. Release APK'yı kurmak için kendi anahtarınızla imzalayın:

    apksigner sign --ks <anahtar.jks> --out app-release.apk app/build/outputs/apk/release/app-release-unsigned.apk

Farklı anahtarla imzalanmış bir sürüm, kurulu olanın üzerine güncellenemez; önce kaldırmak gerekir. Mağaza imzalaması Faz 6'dadır.

## Veritabanı ve migration

- Room 3, sürüm 8. Şemalar `app/schemas/` altındadır. `4.json`, `5.json` ve `6.json` derleme yapılmadan üretildi; kimlik özetleri, Room derleyicisinin kullandığı yöntemle yeniden hesaplanıp doğrulandı.
- 1 → 2: `screenshot` tablosuna `storageType TEXT NOT NULL DEFAULT 'REFERENCE'` sütunu ve `dateAdded` indeksi eklenir. Mevcut satırlar korunur.
- 2 → 3: `ocrAttempts INTEGER NOT NULL DEFAULT 0` sütunu ve `screenshot_fts` (FTS5) sanal tablosu eklenir. Mevcut kayıtlar ve favoriler korunur.
- 3 → 4: yalnız `import_batch` ve `import_item` tabloları eklenir. Mevcut tablolar ve FTS5 indeksi değişmez.
- 4 → 5: `screenshot` tablosuna `subcategoryId`, `categoryConfidence`, `classifierVersion` (0) ve `contentFormat` (UNKNOWN) sütunları, ayrıca boş `tag` ve `screenshot_tag` tabloları eklenir. Mevcut değerler değişmez, yeniden sınıflandırma yapılmaz.
- 5 → 6: yalnız boş `visual_analysis` tablosu eklenir. Mevcut tablolar değişmez.
- 6 → 7: boş Faz 9 tabloları (belge, hassas bilgi, görsel izi, akıllı albüm, ilişki, ürün, fiyat, gezi, hatırlatıcı, geri çevrilen öneri, kasa) ve `visual_analysis` tablosuna boş `labels` sütunu eklenir. Mevcut değerler değişmez.
- 7 → 8: boş `cloud_copy` ve `cloud_task` tabloları eklenir. Mevcut değerler değişmez.
- Yıkıcı migration kullanılmaz.

## Bilinen sınırlar

- Photo Picker gerçek dosya adı yerine sayısal bir ad verebilir. Böyle bir ekran görüntüsü ancak görsel analiz açıksa tanınır.
- Android 8.0–8.1 HEIC çözemez; bu dosyalar "dosya bozuk" olarak reddedilir.
- İçe aktarma kuyruğu kalıcıdır. Uygulama, erişim güvenceye alınmadan kapanırsa ilgili dosyaların yeniden seçilmesi gerekebilir.
- İçe aktarma ön plan hizmeti kullanmaz; uygulama arka plandayken sistem geciktirebilir.
- Hatırlatıcılar kesin alarm izni istemez; Android birkaç dakika geciktirebilir.
- Fiyatlar yalnız elle veya görselden eklenir; uygulama fiyatları internetten almaz.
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
  - [x] Gerçek cihaz: release sürümü denemesi
  - [x] Onay
- [x] Faz 3c: kategoriler
- [x] Faz 4
  - [x] 4.0: CI'da test APK'sı ve cihaz testi listesi (`docs/DEVICE_TEST_3C.md`)
  - [x] 4.1: "example", "cookie", "tarife" kaynaklı yanlış kategori
  - [x] 4.2: ayarlar
  - [x] 4.3: tanıtım
  - [x] 7 dil ve dışa/içe aktarma (**derlenmedi, test edilmedi**)
  - [ ] AdMob, UMP
  - [x] 4.1–4.3 için gerçek cihaz denemesi
- [ ] Faz 5: test, erişilebilirlik, performans
- [ ] Faz 6: imzalama, gizlilik politikası, mağaza metni, AAB
- [ ] Faz 8: görsel analiz ve akıllı arama (`docs/PHASE8_REPORT.md`)
  - [x] 8A–8G: kod
  - [ ] Gerçek görsellerle doğruluk ölçümü ve eşik ayarı
  - [ ] Gerçek cihazda bellek, süre, pil ve ısı ölçümü
- [ ] Faz 9: akıllı arşiv (`docs/PHASE9_REPORT.md`)
  - [x] 9.1–9.11: kod
  - [ ] Gerçek cihaz denemesi (kasa, biyometri, hatırlatıcı, arka plan bildirimi, yedek)
  - [ ] Gerçek cihazda 5.400 görselle süre ölçümü

## Bilinen sınırlamalar

- Arapça ve Kiril yazılar okunmaz.
- Yazıdan kategorileme yalnız Türkçe ve İngilizce anahtar sözcüklere dayanır.
- Yedekleme için geçici olarak yedek boyutu kadar boş alan gerekir; iptal düğmesi yoktur.
- Geri yüklenen görüntüler uygulama içine kopyalanır.
- Uygulama kaldırılırsa kayıtlar silinir; önceden yedek dışa aktarılmalıdır.

## Gelecek geliştirmeler (henüz yapılmadı)

- Çok dilli sınıflandırma.
- Faz 3D: ilk Google Play yayınından sonraya ertelendi.
