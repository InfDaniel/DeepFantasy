<p align="center"><img src="../docs/assets/icon.png" width="80" alt="DeepFantasy" /></p>
<h1 align="center">DeepFantasy</h1>
<p align="center"><strong>Bir dünya kur. İçinde bir karakter ol. Sonra ne olacağını keşfet.</strong></p>

<p align="center"><a href="../README.md">English</a> · <a href="README.zh-CN.md">简体中文</a> · <a href="README.zh-TW.md">繁體中文</a> · <a href="README.ja-JP.md">日本語</a> · <a href="README.ko-KR.md">한국어</a> · <a href="README.es-ES.md">Español</a> · <a href="README.tr-TR.md">Türkçe</a> · <a href="README.ru-RU.md">Русский</a> · <a href="README.fr-FR.md">Français</a> · <a href="README.de-DE.md">Deutsch</a></p>

<p align="center"><strong>0.0.1 · Windows x64 · Android 12+ · 10 languages</strong></p>

<p align="center"><strong><a href="../dist/DeepFantasy-0.0.1.msi?raw=true">Windows için indir (MSI)</a> · <a href="../dist/DeepFantasy-0.0.1-debug.apk?raw=true">Android test sürümü (APK)</a></strong> · <a href="../dist/SHA256SUMS.txt">SHA-256</a></p>

<p align="center"><a href="../README.md#build-and-verify">Kaynaktan derle</a> · <a href="../docs/KNOWN_ISSUES.md">Bilinen sorunlar</a></p>

<p align="center"><img src="../docs/assets/create.png" alt="DeepFantasy" width="800" /></p>


<p align="center">DeepFantasy, Windows ve Android için yapay zekâ destekli etkileşimli kurgu çalışma alanıdır. Gündelik yaşam, tarihî macera, gelecek veya kendi dünyanı keşfet. Dünya ortaktır; her oyuncu karakterini ayrı oluşturur.</p>

## Özellikler

- Başlangıç ekranında dört kaynak: yapay zekâ, TXT/Markdown içe aktarma, kendi metnin ve kayıtlı dünyalar.
- Gündelik yaşam, tarih, kurallar, grup çıkarları ve somut eylem fırsatları olan dünyalar. Her istekte yeni fikirler seçilir. Son dünyalar ve taslaklarla benzerlik yalnızca cihazda denetlenir.
- Adı, geçmişi, orada bulunma nedeni ve kişilik özellikleri düzenlenebilen karakterler. Kendin yaz veya yapay zekâyla rastgele oluştur.
- Tek oyunculu ya da yerel ağda dört kişiye kadar oyun; özel bakış açıları ve başlamadan karakter onayı.
- Kaydırılabilir geçmiş, odaklı okuma, metin ve satır aralığı ayarları, kitaplık ve yetkili bölümleri dışa aktarma.

## Başlangıç

1. Yukarıdaki bağlantılardan Windows MSI veya Android test APK dosyasını indirin. SHA-256 değerini doğruladıktan sonra kurulum için dosyayı açın.
2. Ayarlar → Model bağlantıları bölümünde sağlayıcı, API türü, URL ve model kimliği seç. Gerekirse anahtarı ekle ve doğrula. Test bir örnek girdi gönderir. JSON çıktısı, çok oyunculu çatışmalarda da araç çağırma gerekir.
3. Yeni hikâye ekranında dili, dünya kaynağını, oyuncu sayısını ve isteğe bağlı tur süresini seç.
4. Arka planı oku, karakterini yaz veya oluştur ve onayla. Aynı yerel ağdaki arkadaşlarını davet et. Masadaki herkes hazır olunca ev sahibi başlatır.
5. Bir eylem yaz veya sahnenin ilerlemesi için duraksa. Daha sonra kitaplıktan devam et.

## Dünyalar, diller ve veriler


Yapay zekâyla oluşturma ve devam için bağlı bir model gerekir. Dağıtım çevrimdışı örnek yanıt üreticisi içermez. İlk açılışta dört adımlı bir rehber gösterilir. İstersen hikâye türü ve havası seç. Oluşturulan başlığı, ortamı ve açılışı düzenleyebilir veya aynı tercihlerle yeniden oluşturabilirsin.


Arka plan 700–1000 kelimeyi, en az 550 kelimeyi hedefler ve ayrı bir açılış içerir. Metin sınırı UTF-8 ile 12 KB'dır. PDF/EPUB henüz desteklenmez. Hedefler oyuncuya aittir. Kalite modele bağlıdır; hata olursa hazır metne geçilmez.


Arayüz ve hikâye dili bağımsızdır: basitleştirilmiş/geleneksel Çince, İngilizce, Japonca, Korece, İspanyolca, Türkçe, Rusça, Fransızca ve Almanca. Dil değişikliği mevcut içeriği yeniden çevirmez.


Kayıtlar yereldir. Bulut modeli gerekli dünya, karakter, eylem ve izinli geçmiş verilerini alır. Konuklar katılmadan kapsamı görür. Kimlik bilgileri Windows'ta DPAPI, Android'de Keystore ile korunur. Varsayılan model değişikliği yeni hikâyeleri etkiler.


## Güncelleme ve derleme


Uygulamayı kapat, veri klasörünü koru ve yeni MSI dosyasını kur. Geçiş dünyaları korur. Eski çevrimdışı örnek hikâyeler okunabilir; model bağlayıp kayıtlı dünyada yeni hikâye başlat. Tekrar sorununu çözmek için kayıtları silme.


JDK 21, MSI için WiX 3, Android için SDK Platform 35 ve Build Tools 35.0.0 gerekir. JAVA_HOME ve ANDROID_HOME ayarla; .tools içindeki hazır araçlar kullanılabilir. İlk bağımlılık çözümlemesi ağ ister. Debug APK test içindir; release APK yayıncı imzası gerektirir. MSI henüz Authenticode imzalı değildir.


## Proje durumu


Geliştirme sürüyor. Ağ keşfi, Android arka plan barındırması, ev sahibi değişimi, sonradan katılma, yapay zekâ oyuncuları ve tam geri yükleme geliştirilmelidir. Uzun çok dilli oyunlar ve farklı cihazlar daha fazla test gerektirir. Katkılar ve dil düzeltmeleri memnuniyetle karşılanır.


```powershell
.\build.ps1
.\build.ps1 -DesktopOnly
.\verify-build.ps1 -LaunchDesktop
```

[README — build & architecture](../README.md#build-and-verify) · [CONTRIBUTING](../CONTRIBUTING.md) · [CHANGELOG](../CHANGELOG.md)

[World prompts](../domain/src/main/kotlin/story/domain/RandomStories.kt) · [Localized prompts](../domain/src/main/resources/prompts) · [Interface catalogs](../domain/src/main/resources/i18n)
