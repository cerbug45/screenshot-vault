# Kişisel buluta yedekleme

Kullanıcı görsellerini **kendi** hesabına yükler: Google Drive, OneDrive, Dropbox veya WebDAV (Nextcloud, ownCloud, Yandex Disk, pCloud, Koofr, evdeki NAS…). Aradaki tek taraf sağlayıcının kendisidir; uygulamanın sunucusu yoktur, geliştirici hiçbir şey görmez.

## Ne yapar

- Tek görsel, seçilen görseller, bir kategori, bir etiket (albüm), favoriler veya hepsi yedeklenir. Klasörün adını kullanıcı yazar; boş bırakırsa kategorinin adı kullanılır.
- Dosyalar bulutta uygulamanın kendi klasörüne gider: Drive ve WebDAV'da `Screenshot Vault/<klasör>`, OneDrive ve Dropbox'ta sağlayıcının uygulamaya ayırdığı klasörün içi.
- Aynı dosya iki kez gönderilmez. Drive ve Dropbox'ta içerik özeti (MD5, `content_hash`), OneDrive ve WebDAV'da ad ve boyut karşılaştırılır. Aynı adlı farklı dosyalar numara alır; bulutta hiçbir dosyanın üzerine yazılmaz ve hiçbir dosya silinmez.
- Bir görsel ancak sağlayıcı aldığını doğruladıktan sonra "yedeklendi" sayılır. Depolama ekranındaki "Bulutunuza yedeklenenler" önerisi buna dayanır.
- Yükleme WorkManager ile arka planda sürer: üç dosya aynı anda, isteğe göre yalnız Wi-Fi'da veya şarjda, isteğe göre küçültülmüş (JPEG) kopyayla. Bağlantı kesilirse kaldığı yerden devam eder.
- Hesap başına "yenileri kendiliğinden yedekle" seçeneği altı saatte bir yeni görselleri kuyruğa alır.

Kod: `data/cloud/` (istemciler, kuyruk, giriş), `feature/cloud/` (ekranlar), `core/database/CloudEntities.kt` (`cloud_copy`, `cloud_task`).

## Güvenlik

- İzinler olabilecek en dar olanlardır: Drive `drive.file` (yalnız uygulamanın koyduğu dosyalar), OneDrive `Files.ReadWrite.AppFolder`, Dropbox "App folder".
- Dropbox ve OneDrive girişi tarayıcıda, sağlayıcının kendi sayfasında yapılır (OAuth, PKCE ve `state` ile). Uygulama parolayı görmez. Drive izni Google Play hizmetleriyle istenir.
- Erişim anahtarları ve WebDAV parolası Android Keystore anahtarıyla (AES-256-GCM) şifrelenir, yedeğe girmez ve cihazdan yalnız sağlayıcının kendisine gider.
- WebDAV yalnız `https://` adresiyle çalışır.

## Kurulum (geliştirici, bir kez)

WebDAV hiçbir kayıt istemez. Diğerleri için uygulamanın sağlayıcıya tanıtılması gerekir. Aşağıdaki kimlikler gizli değildir ama depoya yazılmaz. Kimliği girilmemiş bir sağlayıcı seçilirse uygulama, o bulutun telefondaki uygulamasına gönderir.

### Google Drive

1. [Google Cloud Console](https://console.cloud.google.com/)'da Firebase projesini seçin ve **Google Drive API**'yi etkinleştirin.
2. **Google Auth Platform → Data access** altında `.../auth/drive.file` kapsamını ekleyin. Google bu kapsamı "non-sensitive" sayar; geniş Drive izinlerinin istediği ayrıntılı güvenlik incelemesi gerekmez.
3. **Clients** altında türü **Android** olan bir istemci oluşturun: paket adı `com.baris.screenshotvault`, SHA-1 olarak APK'yı imzalayan anahtarınki. Farklı anahtarla imzalanan her sürüm (deneme APK'sı, Play Console'daki uygulama imzalama anahtarı) için ayrı bir istemci gerekir:

       keytool -printcert -jarfile <uygulama.apk>

4. **Audience** altında uygulamayı "In production" durumuna alın. "Testing" durumunda yalnız eklediğiniz test kullanıcıları giriş yapabilir.

Derlemeye bir şey yazmak gerekmez: Google uygulamayı paket adı ve imzasından tanır.

### Dropbox

1. [App Console](https://www.dropbox.com/developers/apps) → **Create app** → *Scoped access* → **App folder**.
2. **Permissions**: `account_info.read`, `files.metadata.read`, `files.content.read`, `files.content.write`; ardından *Submit*.
3. **Settings → Redirect URIs**: `com.baris.screenshotvault://cloud`; "Allow public clients (Implicit Grant & PKCE)" açık olmalı.
4. **App key** değerini `dropboxAppKey` olarak yazın. App secret kullanılmaz.
5. Yeni uygulama önce yalnız sizin hesabınızla çalışır; **Enable additional users** ile 500 kullanıcıya kadar açılır. 50 kullanıcıya ulaşınca iki hafta içinde *production* onayı istenir (ücretsiz).

### OneDrive

1. [Microsoft Entra](https://entra.microsoft.com/) → **App registrations → New registration**, hesap türü **Personal Microsoft accounts only**.
2. **Authentication → Add a platform → Mobile and desktop applications**, özel yönlendirme adresi: `com.baris.screenshotvault://cloud`. "Allow public client flows" açık olmalı.
3. **API permissions → Microsoft Graph → Delegated**: `User.Read`, `Files.ReadWrite.AppFolder`, `offline_access`.
4. **Application (client) ID** değerini `oneDriveClientId` olarak yazın.

### Derleme

`~/.gradle/gradle.properties` içine veya derleme ortamına (`ORG_GRADLE_PROJECT_dropboxAppKey` gibi):

    dropboxAppKey=...
    oneDriveClientId=...

### Play Console

"Veri güvenliği" formunda fotoğrafların kullanıcının isteğiyle kendi bulut hesabına aktarıldığı belirtilmelidir. Aktarım geliştiriciye yapılmaz, aktarım sırasında şifrelidir ve isteğe bağlıdır.

## Sınanan ve sınanmayan

- Dört istemcinin istekleri ve yanıtları okuması, sağlayıcıların belgelerindeki örneklere göre yazılmış sahte bir sunucuya karşı sınanır (`CloudClientsTest`). Kuyruk, çift yükleme, kesinti, süresi dolan giriş ve dolu hesap `CloudUploaderTest` ile; veritabanı ve şifreli saklama cihaz testlerinde (`CloudDatabaseTest`) sınanır.
- **Gerçek bir Drive, OneDrive, Dropbox veya WebDAV hesabıyla henüz denenmedi.** Yukarıdaki kayıtlar yapıldıktan sonra gerçek cihazda denenmelidir.
