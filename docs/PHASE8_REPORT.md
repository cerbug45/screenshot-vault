# Screenshot Vault – Faz 8C–8G durum raporu (27 Aralık 2026)

## A. Faz durumu
- **8C:** Kod tamam (ML Kit 17.0.9, VisualAnalyzer, VisualMapper). Doğruluk gerçek görsellerle ölçülmedi.
- **8D:** Kod tamam (AnalysisFusion).
- **8E:** Kod tamam (SmartSearch, etiketler, ayar anahtarı, ilerleme).
- **8F:** Kısmen. Tek tek işleme, 10'luk partiler, ısı ve pil kontrolü var; bellek ve süre ölçümü, gerçek veriyle eşik ayarı yok.
- **8G:** Kod tamam (WorkManager kuyruğu, 3 deneme sınırı). Süreç ölümü, erişim kaybı ve ara verme için testler H bölümündeki düzeltmelerle eklendi.

## B. Kod değişiklikleri
- Yeni bağımlılık: `com.google.mlkit:image-labeling:17.0.9`
- Room 5 → 6: görsel analiz tablosu eklendi.
- Başlıca yeni dosyalar: `MlKitVisualAnalyzer`, `VisualAnalyzer`, `VisualProcessor`, `VisualScheduler`, `VisualMapper`, `AnalysisFusion`, `SmartSearch`, `VisualEntities`, `VisualSection`.

## C. Testler
- GitHub Actions run 54 (8E commit'i): başarılı. İş akışı debug/release derleme, lint, birim testleri, INTERNET izni kontrolü ve API 26/29/30/36 cihaz testlerini içeriyor.
- Cihaz testleri uçak modunda çalışacak şekilde yazılmış.
- Test sayıları ve loglar okunamadı.
- Büyük arşiv: yalnızca küçük partilerle ilerleme testi var; bellek testi yok.

## D. Hatalar
Önceki oturumda bulunan hatalar bu incelemede bilinmiyor. VisualSchedulerTest eklendi.

8C–8G kodunun incelemesinde 19 sorun bulundu ve düzeltildi; liste H bölümünde.

## E. Performans
Model boyutu, APK etkisi, inference süresi, bellek: **ölçüm okunamadı / yapılmadı**. APK boyutları CI'daki "APK report" adımının logunda olmalı.

## F. GitHub
- Branch: `faz-8`; commit'ler uzakta mevcut.
- 8C: `6b48aec`, `5dbcdfa` (ayrıca `cedf620`)
- 8D/8F/8G: `ee702f9` (tek commit'te birleşik)
- 8E: `da33cc1`
- CI: https://github.com/cerbug45/screenshot-vault/actions?query=branch%3Afaz-8

## G. Kalan işler
1. Gerçek görsellerle doğruluk testi ve eşik ayarı.
2. Büyük arşivde bellek, süre, pil ve ısı ölçümü (gerçek cihaz).
3. APK boyut etkisinin CI logundan not edilmesi.
4. TinyCLIP / EfficientNet-Lite0 kararının, doğruluk sonucuna göre verilmesi.

## H. İnceleme sonrası düzeltmeler

**8C**
- Photo Picker'dan sayısal adla gelen ekran görüntüsü artık modelin "Screenshot" etiketinden tanınıyor (en az 0,80). Daha düşük bir ihtimalde de görüntü, ekranında görünen şeye göre kategorilenmiyor. `VisualMapper.VERSION` 2 oldu: bütün görüntülere bir kez daha bakılır.
- Başarısız analizin nedeni günlüğe yazılıyor (`VaultVisual`). CI, küçültülmüş release APK'da görsel analizi de bekliyor.

**8D**
- Yazı analizi, görüntüden anlaşılan ekran görüntüsü biçimini artık geri almıyor.
- "Ekran Resmi", "Ekran Alıntısı", "Captura de tela", "Captura de ecrã", "Tangkapan layar" ve "Cuplikan layar" adları tanınıyor.
- `6.json` eklendi; CI, depodaki şema derleyicinin çıktısından farklıysa duruyor.

**8E**
- "doğu" köpek, "çatı" kedi sayılmıyor; "resmi belge" aramasında "resmi" atılmıyor.
- Kullanıcının etiketi çekimli aramada da bulunuyor. Kullanıcının başka kategoriye taşıdığı görüntü sona iniyor. "Fotoğraf" istenince ekran görüntüleri sonda.
- Kategori, alt kategori ve etiketler yedi dilde ekrandaki adlarıyla aranabiliyor.
- Yazıda çoğul ve yumuşamış biçimler de aranıyor ("faturalar" → "fatura", "kitap" → "kitabı").
- Aynı adlı elle ve otomatik etiket bir kez görünüyor.

**8F**
- Görsel iş yalnız OCR kuyruğu boşalınca planlanıyor. Boş işler birikmiyor ve iki model kümesi bellekte birlikte kalmıyor.
- OCR da cihazın ısısına bakıyor. Isı yüzünden duran partinin kalanı yeniden planlanıyor.
- Açık arama, analiz sürerken en çok yarım saniyede bir yenileniyor ve sıralama ana iş parçacığında yapılmıyor.

**8G**
- O an açılamayan görüntü deneme hakkını kaybetmiyor (`DEFERRED`).
- Uygulamayı çökerten görüntü üç denemeden sonra "başarısız" sayılıyor. Ayarlara "Yeniden dene" düğmesi eklendi.
- Yedek geri yüklenince görsel analiz kendiliğinden başlıyor.

**Doğrulama:** Bu düzeltmeler Android SDK'sı olmayan bir ortamda hazırlandı. 125 birim testinin tamamı ve yalnız veritabanı kullanan 41 cihaz testi, Android sınıflarının yerine taklitler konarak masaüstünde geçti. Android derlemesi, lint, küçültülmüş release APK ve emülatör testleri o ortamda çalıştırılamadı; sonuçları için bu commit'lerin CI çalışmasına bakılmalı.
