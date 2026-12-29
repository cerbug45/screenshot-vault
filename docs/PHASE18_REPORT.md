# Screenshot Vault – Faz 18 raporu (29 Aralık 2026)

Dal: `faz-18`. Kod, bağımsız bir incelemenin bulgularına göre değiştirildi: OCR, güvenlik, kullanıcı deneyimi ve gelir akışı ayrı ayrı okundu, bulgular önem sırasına kondu. Aşağıda bulgular, yapılanlar ve ölçülemeyenler var.

## 1. Metin okuma

**Bulgu.** Beş alfabe modelinin her biri her görselin tamamını kendi başına arar. Varsayılan ayar beşini de çalıştırıyordu; süre modeller arasında paylaşılmıyor, toplanıyordu.

**Yapılan**

- Alfabeler artık otomatik: Latin, cihazın dilleri ve daha önce görsellerde rastlananlar okunur. Öteki modeller yalnız görselde okunmamış yazı kalmış görünüyorsa denenir (`ScriptPlan`).
- Bir model tanımadığı harfler için hiçbir şey bildirmez; Latin modeli Çince bir satırı sessizce atlar. Bu yüzden okunmamış satırlar görselin kendisinde aranır (`UnreadText`). Bu arama birkaç milisaniyedir.
- Denemeler üst üste boşa çıkarsa (örneğin hiçbir modelin okumadığı Kiril yazıda) seyrekleşir; denenmeyen görseller not edilir.
- Yeni bir alfabeye rastlanınca not edilen görseller yeniden okunur.
- Uzun ekran görüntülerinin tek renk parçaları modele hiç verilmez.
- Okuyucular en çok ikidir: biri okurken öteki sıradaki görseli açar. Fazlası yalnız beklerdi.
- Ayarlar → Analiz → Gelişmiş: "Tüm metinleri yeniden oku".

Görsel başına süre, CI'daki Android 16 emülatöründe (2 çekirdek), 1080×2340 yazılı ekran görüntüsü:

| | Süre |
| --- | --- |
| Önce: beş alfabe | 18,2 sn |
| Sonra: otomatik | 3,0 sn |
| Tek renk görsel | 5 ms (önce yaklaşık 7 sn) |

Emülatör telefondan çok yavaştır; oran anlamlıdır, saniyeler değil.

## 2. Kategoriler

- Sınıflandırıcı yeniden yazıldı: yedi dilde sözcükler, yazının biçimi (sohbet saatleri, fiyat satırları, uçuş kodu, skor, reçete ölçüsü, kod…), dosya adındaki uygulama adı ve kullanıcının kendi düzenlemelerinden öğrenme.
- Durum çubuğundaki saat, uçuş saati veya tarih sanılmaz. Otel veya uçuş hakkındaki bir yazı bilet sayılmaz.
- Adı bilgi vermeyen görseller ekran oranından ekran görüntüsü olarak tanınır.
- Görsel tanımaya kutlama, ünlü yer, spor, müzik ve tahta eklendi; iki zayıf işaret birbirini destekleyebilir.
- Düzeltilen hata: kategorileme kuyruğu, eklenen her görselde baştan başlayabiliyordu.

- Uygulama ekranları yapısından tanınır (`ScreenSigns`): ayar listeleri, kalkış tabloları, haritadaki sokak ve yer adları, koşu kayıtları, ilaç hatırlatıcıları, gelir ve gider, sosyal akışlar, sohbet ve video listeleri, müzik, dosyalar, komut satırı. Takvim günleri bilerek kategorisiz kalır.

### Gerçek görsellerle ölçüm

Metinler Tesseract ile okundu (ML Kit bilgisayarda çalışmaz), görsel tanıma katılmadı. Görseller depoya konmadı.

**626 gerçek fiş taraması** (herkese açık SROIE veri seti):

| | Bulunan | Yanlış |
| --- | --- | --- |
| Faz 18 öncesi | %81,3 | 5 |
| Şimdi | %95,4 | 1 |

Bulunamayanların çoğunda okuma, fişin yazısını tanınmaz hâle getirmiş.

**Gerçek uygulama ekranları.** Açık kaynaklı uygulamaların kendi yayımladığı ekran görüntüleri; her set başka uygulamalardan. Etiketler, sınıflandırıcı çalıştırılmadan önce görsele bakılarak verildi; birden çok kategori uygunsa hepsi kabul edildi. "Bulunan", mutlaka bir kategorisi olması gereken görseller içindir.

| Set | Faz 18 öncesi | Ekran işaretlerinden önce | İlk kez görüldüğünde | Şimdi |
| --- | --- | --- | --- | --- |
| A, 191 görsel | %5,8 | %29,5 | geliştirmede kullanıldı | %69,8 |
| B, 149 görsel | %7,8 | %22,1 | %28,6 | %61,0 |
| C, 99 görsel | %17,6 | %36,8 | **%47,1** | %55,9 |

Yeni bir uygulamanın ekranı için dürüst beklenti kalın sayıdır: yaklaşık yarısı. Verilen kararlarda ise hata azdır: üç sette toplam 198 kararın 3'ü yanlış (%98,5 doğru). Kalanlar kategorisiz bırakılır ve "Emin olunmayanlar" ekranında sorulur. Bu setler kişisel bir arşive benzemez; tanıtım yazıları, oynatıcı ve oyun ekranları gibi az metinli görselleri çoktur.

### Uydurma metinlerle ölçüm

Kuralları görmemiş biri tarafından yazılan 220 metinle (175'i kategorili, 45'i kategorisiz kalması gereken):

| | Doğru çıkan (verdiği kategoriler içinde) | Bulunan (olması gerekenler içinde) |
| --- | --- | --- |
| Önce | %82,2 | %21,1 |
| Sonra | %98,7 | %87,4 |
| Sonra, geliştirirken hiç bakılmayan yarı | %97,1 | %75,9 |

Bu metinler gerçek ekranlardan kolaydır; yukarıdaki ölçüm daha anlamlıdır. Hatasız sınıflandırma sözü verilemez: uygulama emin olmadığında kategori vermez ve "Emin olunmayanlar" ekranında sorar. Eşikler `CategoryCorpusTest` ile korunur.

## 3. Güvenlik

- Özel kasa: kolay tahmin edilen PIN ve parolalar seçilemez; açık kasada PIN değiştirme denemeleri de sayılır; üç dakika dokunulmayan kasa kapanır; klavyeden yazılanları öğrenmemesi istenir; kopyalanan değer bir dakika sonra panodan silinir; kasayı silmek cihazın ekran kilidini ister.
- Hassas ekranların üzerine başka uygulama penceresi çizilemez.
- Yedek: dosyadaki imkânsız tarih ve sayılar alınmaz; şifresiz bir dosyadaki kasa bölümü reddedilir.
- Premium süresi sunucuda imzalanır, uygulama imzayı ve hesabı denetler (`Entitlement`). Worker 29 Aralık 2026'da güncellendi; kaynağı bu depoda değildir. Aynı güncellemeyle bulunan bir hata da kapandı: aynı anda birkaç kez gönderilen tek bir kod, süreyi her istek için ayrı ayrı ekleyebiliyordu. Saati geri almak süreyi uzatmaz. Kod yeni telefonda geri getirilebilir. İmza, süreyi elle yazmayı ve sahte sunucuyu engeller; uygulamanın kendisini değiştirip denetimi çıkaran birini cihazda çalışan hiçbir önlem durduramaz.
- Kasaya taşınan görselin sözcükleri arama dizininden ve veritabanı günlüğünden de silinir (`Traces`, cihaz testiyle dosyalarda aranır).
- Başka uygulamadan gelen paylaşımda yalnız o uygulamaların kendi görselleri kabul edilir; uygulamanın kendi dosyalarına yönlendirilemez (`Inbox`).
- Silinen kayıtların veritabanındaki yeri sıfırlanır. Yarım kalan kasa dosyaları açılışta temizlenir.
- Yeni telefona aktarma ve bulut yedeği tamamen kapalıdır; taşıma yolu uygulamanın kendi şifreli yedeğidir.
- Satın alma imzası denetlenebilir (`playLicenseKey`). Oturum açma hatalarının ayrıntısı kullanıcıya gösterilmez.
- Premium kodu hesabından çıkış ve hesabı silme; gizlilik politikası ([PRIVACY.md](../PRIVACY.md)).

## 4. Arayüz

- **Ana sayfa:** arama kutusu, son görseller, bugün gerekenler, kategoriler. Sayaç kartı ve sürekli duran yedek afişi kalktı; yedek yalnız gerektiğinde hatırlatılır, okuma ilerlemesi yalnız sürerken görünür.
- **Ayarlar:** altı bölümlük uzun sayfa yerine kısa bir liste. Az kullanılanlar "Gelişmiş" altında.
- **Araçlar:** ne işe yaradığını söyleyen bir liste; ücretsiz ve Premium ayrı.
- **Ayrıntı:** paylaşma düğmesi, kaldırılan etiketi geri alma.
- **Paylaş ile ekleme:** başka uygulamadaki "Paylaş" menüsünden görsel eklenir; bulunduğunuz uygulamadan çıkmazsınız.
- Yüklenirken boş görünen yedi ekranda bekleme göstergesi var. Okuma ilerlemesini bildirimde görmek Ana sayfadan tek dokunuşla açılır.
- "Satın alımı geri yükle" artık sonucunu söyler.
- Koyu temada siyah kalan ve okunmayan sayfa ve bölüm başlıkları düzeltildi.
- CI her çalışmada ana ekranların Türkçe fotoğraflarını çeker (`ScreensTest`, çıktı: `test-results-api36/outputs/screens`).
- Kilitli bir araca dokunmak artık kısa bir uyarı değil, Premium'un ne olduğunu ve nasıl alınacağını gösteren ekranı açar.

## 5. Premium

Benzer uygulamalara bakıldı. Fiş uygulamalarında PDF ve CSV raporu, ekran görüntüsü uygulamalarında reklamsız kullanım ücretli sürümlerde öne çıkıyor; otomatik içe aktarma da sık sunuluyor. Bunlara, cihazda çalışmanın gerçekten üstünlük sağladığı bir özellik eklendi: güvenli paylaşım.

| Özellik | Ne yapar |
| --- | --- |
| Güvenli paylaşım | Kart, IBAN, kimlik, telefon, e-posta ve adresi görselde bulur, siyahla kapatır. Yarım kalmış veya bir hanesi yanlış okunmuş numaraları da kapatır. Dokunarak veya sürükleyerek düzeltilir. Dosya yeniden yazılır; kapatılan şey dosyada yoktur. |
| Harcama raporu | Ay veya yıl için fişleriyle birlikte PDF ya da tablo (CSV) |
| PDF yap | Bir veya çok görsel; uzun ekran görüntüleri sayfalara bölünür |
| Otomatik ekleme | Seçilen klasöre gelen yeni görselleri ekler. Fotoğraf izni istemez. |
| Önceden var olanlar | Harcamalar, ürünler, geziler, istatistikler, reklamsız kullanım |

Olduğu gibi paylaşma ücretsizdir ve fotoğrafın konumunu dosyadan siler.

## 6. Reklamlar

Kurallar tek yerdedir (`AdPolicy`) ve sınanır:

- Banner yalnız Ana sayfa, Ara (boşken) ve Araçlar ekranlarının **sonunda** çıkar; içeriği kaydırmaz, düğmelere bitişik değildir.
- İlk 24 saat, 20 görselden azken ve içe aktarma sürerken reklam yoktur.
- Kasa, kilit, ayrıntı, ayarlar ve belge ekranlarında hiç reklam yoktur.
- Ekranlar arasında gezinmek yeni reklam istemez; aynı reklam kalır.
- Tam ekran geçiş reklamı bilerek konmadı: Google da bunları belirgin başlangıcı ve sonu olan uygulamalara önerir.
- Ödüllü video: kilitli bir özelliği 24 saat açar, günde en çok üç kez, yalnız kullanıcı isterse.
- Kendi reklam kimlikleri verilmeyen release derlemesinde reklam görünmez.

## 7. Ölçülemeyenler ve kalanlar

- Gerçek telefonda süre, bellek, pil ve ısı ölçülmedi; süreler GitHub emülatöründendir.
- Kategori doğruluğu kişisel bir arşivle ve ML Kit'in kendi okumasıyla ölçülmedi.
- Satın alma, ödüllü reklam ve onay formu yalnız Play Console ve AdMob hesabı bağlandıktan sonra denenebilir.
- Yeni metinlerin ES, PT, DE, FR ve ID çevirileri ana dili konuşan biri tarafından kontrol edilmedi.
- Güvenli paylaşım, okunamayan (el yazısı, çok küçük) bir numarayı bulamaz; ekranda bu yüzden kontrol istenir.
