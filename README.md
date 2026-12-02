# Per Ustası

101 Okey ıstaka fotoğrafından per, çift ve ceza hesabı yapan Android uygulaması.
**Yapay zeka / model dosyası kullanmaz**; taş tespiti klasik görüntü işleme ile yapılır (internet gerekmez).

## Derleme
1. Android Studio (Koala veya üstü) ile `PerUstasi` klasörünü açın, Gradle senkronizasyonunu bekleyin.
2. Telefonu bağlayıp **Run** deyin (minSdk 24, Android 7.0+).
   Komut satırı: `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`

## Kullanım
1. **Gösterge**'yi seçin (masadaki gösterge taşı). Okey = aynı renk, bir sonraki sayı (13 → 1).
2. **Fotoğraf Çek** veya **Galeriden Seç**. Istakayı yatay, yakından ve gölgesiz çekin.
3. Taşlar okunur; turuncu çerçeveli taşlar emin olunmayanlardır. Dokunup düzeltin/silin, `+ Taş ekle` ile ekleyin.
4. Sonuç anında hesaplanır:
   - **PER**: en az cezalı dizilim, perlerin puanı, 101 ile el açma durumu, kalan taşlar ve ceza.
   - **ÇİFT**: çift sayısı, 5 çift ile açma, kalan taşlar, **cezanın ×2** hali.
   - Her ikisi için "bitebilir mi" ve en düşük ceza karşılaştırması.

## Kurallar (Ayarlar'dan değiştirilebilir)
- Per: aynı renkte ardışık ≥3 taş (12-13-1 geçerli, 13-1-2 geçersiz) veya aynı sayıda farklı renkli 3-4 taş.
- Okey (joker) yerine geçtiği taşın puanını taşır; elde kalırsa 101 ceza. Sahte okey, okey değerinde normal taştır.
- Çift: birebir aynı iki taş; joker herhangi bir taşla çift olur. Çifte gidilirse kalan ceza ×2.
- 1 taşı her zaman 1 puandır.

## Mimari
- `app/src/main/java/com/perustasi/core` (saf Java, Android'den bağımsız, masaüstünde test edilebilir)
  - `HandSolver` – kesin arama + hafızalı özyineleme ile en iyi per dizilimi, çift hesabı
  - `TileDetector` – taş yüzü (fildişi) maskesi, yüzün içinde kalan kapalı koyu/renkli lekeler = rakamlar, baskın rakam boyutu, gruplama (10-13), eğim düzeltme, sahte grupları eleme, renk (HSV)
  - `DigitTemplates` / `GlyphFeatures` – yazı tipi şablonlarıyla rakam tanıma (delik sayısı + ızgara + en/boy)
- `app/src/main/java/com/perustasi/app` (Kotlin arayüz): `MainActivity`, `TileView`, `TilePicker`, `FlowLayout`
- `test-tools/` – çekirdeği masaüstünde derleyip çözücü ve sentetik fotoğraf testlerini çalıştıran araçlar (`gen_synth.py` sentetik ıstaka fotoğrafı üretir).

## Sınırlar
Tespit klasik yöntemlerle yapıldığı için çok parlak yansıma, ağır gölge, çok eğik açı veya çok süslü yazı tiplerinde
bazı taşlar yanlış okunabilir; bu yüzden her taş dokunarak düzeltilebilir.


## Web sürümü (Android + iOS, tek kod)

`web/` klasörü, aynı hesaplamayı (çözücü + algılama) JavaScript'e taşıyan, **Android ve iOS tarayıcıda çalışan**
PWA'dır. Kurulum gerektirmez; bağımlılık yoktur. Telefonda adresi açıp:

- **iPhone (Safari):** Paylaş > Ana Ekrana Ekle
- **Android (Chrome):** ⋮ > Uygulamayı yükle / Ana ekrana ekle

Kamera, tarayıcının dosya seçicisi üzerinden çalışır (HTTPS gerekmez, ama PWA kurulumu ve çevrimdışı mod için HTTPS gerekir;
GitHub Pages bunu sağlar). Fotoğraf cihazdan çıkmaz, tüm işlem telefonda yapılır.

Yerelde: `cd web && npm test` (çözücü + 4 gerçek fotoğraf), `python3 -m http.server 8080`.
`.github/workflows/web.yml` testleri çalıştırır ve siteyi GitHub Pages'e yayımlar;
`.github/workflows/*.yml` içindeki APK iş akışı yerel Android sürümünü derler.


## APK nasıl alınır (32 bit ve 64 bit, Android 14 uyumlu)

Uygulamada yerel (NDK) kütüphane yoktur; tamamı Kotlin/Java olduğundan aynı APK hem 32 bit (armeabi-v7a)
hem 64 bit (arm64-v8a) cihazlarda çalışır. `targetSdk 34` = Android 14, `minSdk 24` = Android 7.

- Android Studio: projeyi açın, Build > Build APK(s).
- Komut satırı: `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`
- GitHub'a yüklerseniz `.github/workflows/build-apk.yml` APK'yı otomatik derler (Actions > Artifacts).

## Gerçek fotoğraf testi

`test-tools/real/pNN.txt` dosyaları 14 gerçek ıstaka fotoğrafının doğru cevaplarıdır (fotoğraflar
pNN.png olarak aynı klasöre konup `Cmp.java` ile ölçülür). Son ölçüm: 290 taşın %94'ü doğru.

## Çoklu platform (Compose Multiplatform) — `ios-kmp` dalı

Tek Kotlin kod tabanı hem Android APK hem iOS IPA üretir (`composeApp/`):

- `commonMain`: çözücü, algılayıcı (yapay zeka yok), rakam şablonları, Compose arayüzü
- `androidMain` / `iosMain`: fotoğraf çözme, kamera/galeri, bitmap dönüşümü
- `iosApp/`: XcodeGen ile Xcode projesi (`project.yml`), SwiftUI sarmalayıcı

GitHub Actions her push'ta:
- **Build Android APK** → artifact `PerUsta-apk`
- **Build iOS IPA (unsigned)** → artifact `PerUsta-ipa` (imzasız `PerUsta-unsigned.ipa`)

### iPhone'a kurulum (imzasız IPA)
1. Actions → ilgili çalıştırma → `PerUsta-ipa` artifact'ını indirip zip'ten çıkarın.
2. [Sideloadly](https://sideloadly.io) veya AltStore kurun, iPhone'u bilgisayara bağlayın.
3. `PerUsta-unsigned.ipa` dosyasını Sideloadly'e sürükleyin, Apple ID'nizle imzalatıp kurun.
4. Ayarlar → Genel → VPN ve Aygıt Yönetimi'nden geliştiriciye güvenin. (Ücretsiz Apple ID ile 7 günde bir yenileme gerekir.)

## Yeni (ios-kmp): yatık ıstaka, elle kutu, yakınlaştırma, yapay zeka

- **Yatık ıstaka:** algılayıcı önce ±15/30/45° kaba açı araması yapar, sonra ince düzeltir.
- **Yan yatmış taş:** görüntü ±90° döndürülüp aynı rakam boyuyla yeniden taranır; ıstaka satırındaki yatık taşlar eklenir.
- **Elle kutu:** fotoğrafa dokun → tam ekran düzenleyici. "✏️ Kutu çiz" ile taşın üstüne kutu çizilir, taş otomatik okunur;
  emin olunamazsa seçim penceresi açılır. Kutuya dokunarak taş düzeltilir/silinir.
- **Yakınlaştırma:** düzenleyicide iki parmakla yakınlaştır/kaydır; ↺/↻ 15° ve 90° döndürüp yeniden tara.
- **Yapay zeka (isteğe bağlı):** Ayarlar > Taş tanıma: Telefon / Gemini / Claude / ChatGPT. API anahtarı ve model adı
  girilir; fotoğraf seçilen servise gönderilir. Hata olursa telefonda taranır. Anahtarlar cihazda düz metin ayar olarak saklanır.
