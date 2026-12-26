# Faz 4.0 – Gerçek cihaz testi (Faz 3C, release APK)

APK: GitHub → Actions → "Android build" → ilgili çalışma → Artifacts → `release-test-apk`.
Bu APK geçici bir test anahtarıyla imzalıdır. Önce eski sürümü kaldırın (uygulamadaki kayıtlar silinir,
özgün görseller silinmez).

## Cihaz

| Alan | Değer |
| --- | --- |
| Marka / model | |
| Android sürümü | |
| Test tarihi | |
| CI çalışma numarası ve commit | |

## Testler (Sonuç: Geçti / Kaldı)

| No | Adım | Beklenen | Sonuç | Not |
| --- | --- | --- | --- | --- |
| 1 | Kurulum ve açılış | Çökme yok | | |
| 2 | Uçak modunu açın, sonraki adımları böyle yapın | Hepsi çevrimdışı çalışır | | |
| 3 | En az 10 görsel içe aktarın | Hepsi galeride | | |
| 4 | Aynı görselleri yeniden seçin | Yinelenen eklenmez | | |
| 5 | Okumanın bitmesini bekleyin, süreyi yazın | Hepsi okunur | | |
| 6 | Görseldeki bir kelimeyi arayın (Türkçe karakterli de) | Doğru görsel çıkar | | |
| 7 | Fiş, bilet, tarif görsellerinin kategorisine bakın | Makul kategori veya "Diğer" | | |
| 8 | Bir kategoriyi elle değiştirin, uygulamayı kapatıp açın | Seçim korunur | | |
| 9 | "Otomatik yeniden hesapla" düğmesine basın | Otomatik kategoriye döner | | |
| 10 | Favori ekleyin, telefonu yeniden başlatın | Favori ve görseller duruyor | | |
| 11 | Bir görseli uygulamadan kaldırın | Özgün dosya telefonda duruyor | | |
| 12 | Metinsiz bir fotoğraf ve çok uzun bir ekran görüntüsü ekleyin | Çökme yok | | |
| 13 | Koyu ve açık temada gezinin | Yazılar okunur | | |

Bilinen hata (4.1'de düzeltilecek): "example", "cookie", "tarife" gibi kelimeler yanlış kategoriye yol açabilir.
