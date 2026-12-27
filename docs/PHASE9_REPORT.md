# Screenshot Vault – Faz 9 durum raporu (27 Aralık 2026)

Dal: `faz-9`. Her aşama ayrı commit'tir. `main` dalına dokunulmadı.

## 1. Tamamlanan özellikler

| Aşama | İçerik | Commit |
| --- | --- | --- |
| 9.1 | Görsel tanıma: etiketlerin saklanması, özet cümlesi, emin olunmayanlar ekranı | `b3ce014` |
| 9.2 | Belge okuma (fiş, fatura, bilet, garanti…), doğal dille arama, yazım düzeltme, filtreler, sesli arama | `7d6fc1c` |
| 9.3 | Etiket yönetimi, toplu işlem, akıllı albümler, görsel ilişkileri | `ab73e73` |
| 9.4 | Kopya ve benzer görseller, kalite karşılaştırması, depolama önerileri | `022bf41` |
| 9.5 | Arşiv asistanı: yanıtlar yalnız okunan bilgiden, kaynak görsellerle | `d745d2a` |
| 9.6 | Hassas bilgi tespiti ve özel kasa (AES-256-GCM, PBKDF2, Android Keystore, biyometri) | `93b1719` |
| 9.7 | Harcamalar, ürünler, garanti, elle fiyat geçmişi, geziler | `08db8ab` |
| 9.8 | Hatırlatıcılar, tekrar, bildirim, takvime ekleme | `287ac33` |
| 9.9 | Şifreli yedekleme ve geri yükleme (manifest sürüm 4) | `c02dad9` |
| 9.10 | İstatistik paneli, ana sayfa özeti, tanıtım ve erişilebilirlik düzeltmeleri | `fea5b43` |
| 9.11 | Paralel ve ayarlanabilir analiz, duraklatma, arka plan bildirimi | `0e2892a` |

Sonraki düzeltme: `dbf94ef` (Android 11'de yedek yazılamıyordu; cihaz testleri buldu).

## 2. Tamamlanmayan veya sınırlı kalanlar

- **5.400 görsel / 20 dakika hedefi doğrulanmadı.** Gerçek cihazda ölçüm yapılmadı.
- **Doğruluk ölçülmedi.** Kurallar ve eşikler örnek metin ve üretilmiş görsellerle sınandı, gerçek bir arşivle değil.
- **Yüz tanıma yok.** Kişiler, görsellerdeki ortak telefon, e-posta ve benzeri iletişim bilgisiyle ilişkilendirilir.
- **Yeni yapay zekâ modeli eklenmedi.** Görsel tanıma, ML Kit'in mevcut etiket modelini kullanır; anlamsal arama bu etiketlerin yedi dildeki karşılıklarıyla yapılır. Serbest metinle görsel eşleştiren (CLIP benzeri) modeller boyut ve lisans nedeniyle eklenmedi.
- **İnternetten fiyat takibi yok.** Uygulamanın internet izni yoktur; fiyatlar elle veya görselden eklenir.
- Büyük bir görselden kesilmiş küçük, serbest konumlu parçalar kopya olarak bulunmaz.
- Özgün dosya yalnızca yazma izni verilmiş klasörlerde silinebilir.
- Hatırlatıcılar kesin alarm izni istemediği için birkaç dakika gecikebilir.

## 3. Değişen önemli dosyalar

- Veritabanı: `core/database/InsightEntities.kt`, `Migration67.kt`, `InsightDao.kt`, `OrganizerDao.kt`, `LifeDao.kt`, `ReminderDao.kt`, `VaultDao.kt`, `BackupDao.kt`; şema `app/schemas/…/7.json`
- Kurallar: `core/insight/` (belge, para, tarih, hassas bilgi, ilişki, gezi, hatırlatıcı), `core/vision/` (görsel izi ve benzerlik)
- Kasa: `core/vault/`, `data/vault/`, `feature/vault/`
- Yedek: `data/backup/`, `feature/settings/BackupSection.kt`
- Analiz: `data/analysis/`, `data/ocr/OcrProcessor.kt`, `MlKitOcrEngine.kt`, `data/vision/VisualProcessor.kt`
- Ekranlar: `feature/assistant`, `finance`, `product`, `trip`, `reminder`, `statistics`, `storage`, `smart`, `tags`, `relation`
- `AndroidManifest.xml`: bildirim, açılışta yeniden kurma ve ön plan hizmeti (`dataSync`) izinleri

## 4. Bağımlılıklar

Yeni bağımlılık veya model eklenmedi. Yeni simgeler Material Symbols (Apache 2.0).

## 5. Testler

CI, commit `dbf94ef`: https://github.com/cerbug45/screenshot-vault/actions/runs/52067671098 – **başarılı**.

- Debug ve release derlemesi, lint, 210 birim testi, veritabanı şeması denetimi, APK'da INTERNET izni olmadığının denetimi
- API 26, 29, 30 ve 36 emülatörlerinde uçak modunda cihaz testleri: veritabanı ve 6 → 7 migration, gerçek OCR, kasa (Android Keystore ile), şifreli yedek ve geri yükleme, arka plan bildirimiyle analiz, duraklatma
- Her emülatörde süreç öldürüldükten sonra kuyruğun sürdüğü denetlendi; API 36'da küçültülmüş release APK denendi

Yerelde ayrıca bütün ekran akışları (Türkçe) ve ekran görüntüleri (açık, koyu, büyük yazı, küçük ekran, yatay) denetlendi.

Yedek testleri: başka cihaza taşıma, ikinci kez geri yükleme, yanlış parola, kesilmiş ve değiştirilmiş dosya, son yazmada hata, farklı kasa, yarıda kesilme, sürüm 2 ve 3 yedekleri.

Gerçek cihazda hiçbir test yapılmadı.

## 6. Bilinen riskler

- Kasa anahtarı cihazın donanım anahtarına bağlıdır. Uygulama kaldırılırsa veya cihaz anahtarı kaybolursa kasa yalnız şifreli yedekten döner.
- PIN veya yedek parolası unutulursa kurtarma yolu yoktur.
- Şifreli yedek geri yüklenirken ZIP kısa süre uygulamanın önbelleğinde şifresiz durur (kasa kayıtları orada da şifrelidir).
- Android 12 ve üstü, uygulama açık değilken arka plan bildirimi başlatılmasına izin vermeyebilir; iş o durumda bildirimsiz ve sistemin verdiği sürelerle sürer.
- Para, tarih ve belge türü kuralları yanılabilir; bütün değerler elle düzeltilebilir.

## 7. Performans ölçümleri

Gerçek telefon ölçümü **yoktur**. Aşağıdakiler yalnız karşılaştırma içindir.

**CI emülatörü (2 çekirdek, yazılımla çalışan grafik), kuyrukta görüntü başına süre**

| Android | Bütün alfabeler | Yalnız Latin |
| --- | --- | --- |
| API 26 | 32,9 sn | 6,4 sn |
| API 29 | 32,9 sn | 5,2 sn |
| API 30 | 27,5 sn | 4,7 sn |
| API 36 | 20,6 sn | 3,2 sn |

- Yalnız Latin seçmek okumayı bu ortamda 5–6,5 kat kısalttı.
- İki görüntüyü birlikte işlemek 2 çekirdekte **kazanç sağlamadı**; çok çekirdekli telefonda etkisi ölçülmedi. Uygulama 2–4 çekirdekte "Dengeli" ayarda zaten tek görüntüyle çalışır.

**Masaüstü (aynı sorgular, gerçek SQLite), 5.400 görüntü**

| İş | Süre |
| --- | --- |
| Galeri listesi | 94 ms |
| Arama | 68–123 ms |
| İstatistik sorguları | 12 ms |
| Bütün metinleri belge olarak okuma (bir kez) | 4,5 sn |
| İlişkileri bulma (bir kez) | 0,4 sn |

- 1.000 görüntülük (304 MB) şifreli yedek: yazma ve doğrulama 11,6 sn, geri yükleme 2,7 sn, bellek kullanımı 15 MB altında.
- Release APK: 98,9 MB (dört işlemci türü birlikte).

## 8. Gerçek cihazda denenmesi gerekenler

1. Kasa: PIN, biyometri, uygulamadan çıkınca kilitlenme, ekran görüntüsü engeli
2. Şifreli yedeği başka bir telefonda geri yükleme
3. Hatırlatıcı bildirimi, cihaz yeniden başladıktan sonra da
4. "Arka planda sürdür" ile uzun analiz, duraklatma düğmesi
5. 5.400 görselle süre, bellek, ısı ve pil
6. Klasöründe yazma izni olan özgün dosyaların silinmesi
