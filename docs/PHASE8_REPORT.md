# Screenshot Vault – Faz 8C–8G durum raporu (27 Aralık 2026)

## A. Faz durumu
- **8C:** Kod tamam (ML Kit 17.0.9, VisualAnalyzer, VisualMapper). Doğruluk gerçek görsellerle ölçülmedi.
- **8D:** Kod tamam (AnalysisFusion).
- **8E:** Kod tamam (SmartSearch, etiketler, ayar anahtarı, ilerleme).
- **8F:** Kısmen. Tek tek işleme, 10'luk partiler, ısı ve pil kontrolü var; bellek ve süre ölçümü, gerçek veriyle eşik ayarı yok.
- **8G:** Kod tamam (WorkManager kuyruğu, 3 deneme sınırı). WorkManager/yeniden başlatma düzeyinde görsel analize özel test görülmedi.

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

Düzeltilen hata: parti sırasında aşırı ısınma olursa VisualWorker başarılı dönüyor ve kalan görseller yeniden planlanmıyordu; artık `Result.retry()` dönüyor. Bu yol için otomatik test yok.

Not: `schedule()` APPEND_OR_REPLACE kullanıyor; sık çağrılırsa kuyrukta fazladan, çoğu boş dönen işler birikebilir.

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
3. Görsel analiz için süreç ölümü/yeniden başlatma testi (iptal testi eklendi).
4. APK boyut etkisinin CI logundan not edilmesi.
5. TinyCLIP / EfficientNet-Lite0 kararının, doğruluk sonucuna göre verilmesi.
