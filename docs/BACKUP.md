# Yedekleme ve geri yükleme

## Biçim

- Yedek, `images/`, `texts/` ve `manifest.json` içeren şifresiz bir ZIP dosyasıdır.
- Uygulama sürüm 3 yazar; sürüm 2 ve 3 okur.

## Bilinen sınırlamalar

- **`manifest.json` en fazla 32 MB olabilir.** Aşılırsa dışa aktarma "desteklenmeyen/çok büyük" hatasıyla biter ve yedek oluşmaz. Kontrol, görseller geçici dosyaya yazıldıktan sonra yapılır. Daha büyük manifest içe aktarmada da reddedilir.
- Kaç görselin sığacağı ad uzunluğuna, albüm adresine ve etiket sayısına bağlıdır. Kaba tahmin (ölçülmedi): 40 bin ile 95 bin arası.
- Manifest belleğe bütün olarak alınır; sınıra yakın yedeklerde düşük bellekli cihazlarda bellek hatası riski vardır.
- 4 MB üzerindeki OCR metni yedeğe alınmaz; sayısı dışa aktarma sonunda bildirilir.
