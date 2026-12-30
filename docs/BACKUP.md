# Yedekleme ve geri yükleme

Bu belge, uygulamanın kategorileri ve ayarlarıyla birlikte geri yüklenebilen yedek dosyasını anlatır. Görselleri kullanıcının kendi bulut hesabına düz dosya olarak koymak ayrı bir özelliktir: [CLOUD.md](CLOUD.md).

## Biçim

- Yedek; `images/`, `texts/`, varsa `vault/` ve en sonda `manifest.json` içeren bir ZIP'tir. Uygulama sürüm 4 yazar; 2, 3 ve 4'ü okur. Daha yeni bir sürüm reddedilir.
- Parolalı yedek (`.svbackup`): `SCRNVLT1` imzası, PBKDF2 tekrar sayısı ve tuzu, parolayla mühürlenmiş dosya anahtarı ve ardından 64 KB'lık AES-256-GCM bloklarına bölünmüş ZIP. Blok sırası ve son blok doğrulanır; eksik veya yer değiştirmiş parça kabul edilmez.
- Anahtar: PBKDF2-HMAC-SHA512, 210.000 tekrar.
- Sürüm 4'ün eklediği `extras`: elle düzeltilen belgeler, görsel analiz sonuçları, akıllı albümler, kullanıcının kurduğu veya ayırdığı ilişkiler, ürünler ve fiyatlar, geziler, hatırlatıcılar, geri çevrilen öneriler, etiketler. Otomatik belge bilgisi yazıdan yeniden okunduğu için yedekte yoktur.

## Özel kasa

- Yalnız parolalı yedeğe eklenir. Kasanın PIN'i veya parolası doğrulanır; yanlış denemeler kasadaki gibi sayılır.
- Kayıtlar kasanın kendi anahtarıyla şifreli kalır. Anahtar, cihaz donanımına bağlı katman çıkarılmış, ama kullanıcının PIN'i veya parolasıyla mühürlü olarak yazılır.
- Cihazda kasa yoksa yedekteki kasa aynı PIN ile açılır. Farklı bir kasa varsa iki PIN de sorulur ve kayıtlar bu cihazın kasasına aktarılır; istenirse kasa olmadan geri yüklenir.

## Bilinen sınırlamalar

- **`manifest.json` en fazla 32 MB olabilir.** Aşılırsa dışa aktarma "desteklenmeyen/çok büyük" hatasıyla biter ve yedek oluşmaz. Daha büyük manifest içe aktarmada da reddedilir.
- Manifest belleğe bütün olarak alınır; sınıra yakın yedeklerde düşük bellekli cihazlarda bellek hatası riski vardır.
- 4 MB üzerindeki OCR metni yedeğe alınmaz; sayısı dışa aktarma sonunda bildirilir.
- Şifreli yedek geri yüklenirken ZIP, uygulamanın kendi önbelleğinde kısa süre şifresiz durur ve iş bitince silinir. Uygulama bu sırada öldürülürse sonraki açılışta silinir. Kasa kayıtları orada da şifrelidir.
- Dışa aktarma uygulama kapatılarak kesilirse seçilen konumda yarım dosya kalabilir; içe aktarma onu reddeder.
