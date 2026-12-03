# GLASYA BrowSer

Android 4.1 (API 16) ve üzeri için Liquid Glass tasarımlı, gerçek Android tarayıcı — Galaxy S3 (4.1-4.3) dahil.
Kotlin + Android WebView, paket adı `com.glasya.browser`.

## Aşama 1 — olanlar

- Proje mimarisi ve temel Android yapılandırması (minSdk 16, targetSdk 34, compileSdk 34)
- WebView: JavaScript + DOM depolama açık, dosya erişimi kapalı, karışık içerik engelli (API 21+),
  güvenli tarama açık (API 26+), sertifika hatası asla otomatik kabul edilmez
- Ana sayfa: Glasya logosu, büyük arama çubuğu (Google araması), 4 kısayol
  (Google, YouTube, Vikipedi, GitHub)
- Adres çubuğu: URL yazma, alan adı yazınca `https://` ekleme, metin yazınca Google araması,
  adrese dokununca otomatik seçim, HTTPS kilit / HTTP uyarı simgesi, yüklenme göstergesi
- Geri / ileri / yenile / ana sayfa; telefonun geri tuşu önce WebView geçmişinde geri gider
- Koyu / açık / sistem teması (AppCompat DayNight), Liquid Glass cam çubuk ve tuşlar

## Aşama 2 — Liquid Glass + tema (tamamlandı)

- Liquid Glass tasarım sistemi: tek şekil gradient cam çubuk/tuşlar
  (layer-list girintisi yok — klavye projesindeki kesilme hatası tekrarlanmaz)
- Koyu / açık / sistem teması, AppCompat DayNight ile (Material yok)
- Yeni vektör ikonlar: yıldız, menü, durdur, kapat, yer imi
  (hepsi `app:srcCompat` / `app:tint`, API 16 uyumlu)
- Mor "GİZLİ SEKME" rozeti ve gizli sekme cam yüzeyi

## Aşama 3 — Sekmeler, yer imleri, geçmiş, gizli mod (tamamlandı)

- **Çoklu sekme:** her sekmenin kendi WebView'ı canlı tutulur (gizle/göster),
  sekme sayacı rozeti, sekme değiştirici dialogu (başlık + URL, kapatma tuşu,
  normal/gizli liste geçişi), yeni sekme (ana sayfa açar), sekme kapatma,
  tümünü kapatma, mod başına en fazla 8 sekme. Kapatılan WebView düzgün yok edilir.
- **Yer imleri:** SQLite (Room değil — Room minSdk 19 ister). Adres çubuğundaki
  yıldızla ekle/çıkar, liste ekranı, düzenle (ad + URL), sil, dokununca aç,
  ana sayfada ilk 5 yer imi.
- **Geçmiş:** SQLite; normal sekmede sayfa bitince başlık + URL + zaman kaydedilir
  (en fazla 500 kayıt, aynı URL tekrarlanmaz). Arama, tek kayıt silme,
  tümünü temizleme, dokununca yeniden açma, ana sayfada son 5 ziyaret.
- **Gizli mod:** normal sekmelerden ayrı liste, mor rozet + farklı görünüm,
  geçmişe yazmaz, sekmeler yalnızca bellekte tutulur ve uygulama kapanınca
  yok edilir. Not: WebView çerez deposu sistem genelinde paylaşılır; gizli mod
  cihaz veya sunucu kayıtlarını ortadan kaldırdığını iddia etmez.

## Aşama 4 — İndirme yöneticisi, gelişmiş ayarlar (tamamlandı)

- **İndirmeler:** WebView DownloadListener + sistem DownloadManager.
  İndirme listesi (dosya adı, boyut, DownloadManager'dan canlı durum),
  iptal, indirilen dosyayı açma (API 24+ FileProvider, altı Uri.fromFile),
  paylaşma. Depolama izni yalnızca API 23-28'de istenir (API 29+ gerekmez).
  Tehlikeli dosya otomatik çalıştırılmaz, yalnızca indirilir.
- **Ayarlar (SharedPreferences, kalıcı):** koyu/açık/sistem teması,
  varsayılan arama motoru (Google / DuckDuckGo / Bing — adres çubuğu ve
  ana sayfa araması bunu kullanır), yazı boyutu (%50-%200, tüm sekmelere
  uygulanır), masaüstü sitesi isteği (user-agent değişimi + sayfayı yeniler),
  geçmiş / çerez / önbellek / site verisi temizleme, Hakkında (sürüm bilgisi).
- **Ana sayfa yükseltmesi:** kısayollar düzenlenebilir (ekle/düzenle/sil,
  uzun basınca dialog, SQLite'da kalıcı), son ziyaretler ve yer imleri listesi.
- **Adres çubuğu:** URL kopyalama ve paylaşma (menüden, gerçek intent),
  yenile yanında durdurma tuşu (yüklenirken etkin).

## Bilinen sınırlamalar (dürüst notlar)

- **Tema değişince açık sekmeler kapanır:** tema değişimi activity'yi yeniden
  oluşturur ve WebView'lar (eski activity context'ine bağlı oldukları için)
  güvenle taşınamaz; bu yüzden sekmeler sıfırlanır. Yer imleri, geçmiş,
  kısayollar ve indirme kayıtları etkilenmez (SQLite'dalar).
- **Gizli mod çerezleri:** WebView çerez deposu tüm sekmelerce paylaşılır;
  gizli sekme geçmiş/yerel kayıt tutmaz ama çerez izolasyonu tam değildir.
- **Gerçek cihaz testi yapılmadı:** Android 7.1.2 / Galaxy S3 uyumluluğu kod
  düzeyinde korundu (tüm API 16 üstü çağrılar SDK_INT korumalı), ancak
  gerçek S3 cihazında test edilmeden tam uyumluluk iddia edilmez.

## Aşama 5 — henüz yapılmadı

- Hata testleri, eski Android uyumluluk kontrolleri (gerçek cihaz),
  performans optimizasyonu, bellek sızıntısı denetimi.
- Otomatik test / lint çalıştırması (bu makinede Android SDK yok).

## Kurulum — repo oluşturma ve push

1. GitHub'da `ducknet53-stack` hesabında `GlasyaBrowser` adında boş bir repo aç.
2. Bu klasördeki tüm dosyaları `main` dalına push et.
   - `gradle-wrapper.jar` bilerek yok: ikili dosya push'ta reddediliyor; workflow
     `setup-gradle` ile Gradle 8.7 kurduğu için jar gerekmiyor (klavye projesinde de böyle).
3. **Workflow dosyası API ile push edilemez** (GitHub App'in Workflows izni yok, 403 verir —
   klavye projesinde de aynısı oldu). GitHub web arayüzünden repo içinde
   `Add file → Create new file` ile `.github/workflows/android-apk.yml` dosyasını aç
   ve `workflow/android-apk.yml` dosyasının içeriğini yapıştırıp kaydet.
   Klavye projesinde kullanıcı bunu web editörden yapmıştı (commit 4a6e23e).
4. Push sonrası Actions sekmesinde "Glasya BrowSer APK" çalışır; bitince
   **Artifacts** bölümünden `glasya-browser-debug` APK'sını indir.

## Derleme tarifi (klavye projesinden kanıtlanmış)

- JDK 17 (Temurin), Gradle 8.7 (`gradle/actions/setup-gradle@v3`)
- `setup-android` adımı yok: `ubuntu-latest` imajında Android SDK zaten kurulu,
  o adım klavye projesinde Run #1'de hata vermişti.
- AGP 8.5.2, Kotlin 1.9.24, `gradle assembleDebug`.
- Bağımlılıklar: yalnızca `androidx.core:core-ktx:1.3.2` ve
  `androidx.appcompat:appcompat:1.3.1` (API 16 uyumlu son sürümler).
  Room ve Material bilinçli olarak YOKTUR.

## Doğrulama durumu (yerel)

- Tüm Kotlin dosyalarında parantez dengesi ve tüm XML dosyalarının
  well-formed olduğu kontrol edildi.
- Tüm `R.*` referansları (string/drawable/color/dimen/id/layout/menu/xml)
  ve view-binding alanları, tanımlı kaynaklarla çapraz kontrol edildi — eksik yok.
- `android:src` / `android:tint` ve layer-list girintisi yok.
- **Gradle derlemesi bu makinede yapılamadı: Java localhost TCP sandbox
  tarafından engelleniyor (Gradle daemon bağlanamıyor).** Ancak yerel
  kotlinc 1.9.24 + aapt2 (compile/link) doğrulaması temiz geçti; tam
  derleme GitHub Actions'ta doğrulanmalı.
- Cihazda test edilmedi; APK kurulunca test listesi (Aşama 1'dekine ek):
  1. Sekme sayacına dokun → dialog açılır, yeni sekme açılır, kapatılır.
  2. Yıldızla yer imi ekle → menüden Yer imleri → aç/düzenle/sil.
  3. Birkaç site gez → Geçmişte görünür, arama çalışır, temizlenir.
  4. Yeni gizli sekme → mor rozet görünür, gezilen site geçmişe yazılmaz.
  5. Bir dosya bağlantısına dokun → indirme başlar, İndirmeler'de görünür.
  6. Ayarlar → tema değiştir, arama motoru DuckDuckGo yap, yazı boyutunu büyüt,
     masaüstü sitesini aç → hepsi yürürlüğe girer.
  7. Kısayola uzun bas → düzenle/sil; + ile yeni kısayol ekle.

## Aşama 5 — Arayüz yenileme (2026-11-29, yalnızca görsel)

Hiçbir özellik eklenmedi ya da kaldırılmadı; yalnızca tasarım yenilendi.
Kotlin kodu hiç değişmedi — tüm view ID'leri, menü öğeleri ve string
anahtarları aynı kaldı.

- **Ana ekran:** Adres çubuğu kahraman öğe — kilit + adres + yer imi +
  yenile + git, tek cam hap içinde; uzun adresler kısaltmalı (ellipsize).
  Gezinme altta cam çubukta: geri / ileri / ana sayfa / durdur /
  sekme sayısı / menü. Alt çubuk 8dp boşlukla sistem gezinme alanıyla
  çakışmaz. Gizli mod rozeti adres çubuğunun altında, kapalıyken yer
  kaplamaz.
- **Ana sayfa:** Koyu disk üstünde cam küre logo, büyük arama hapı
  (simge + metin), eşit boyutlu kısayol kartları (56dp), sade bölüm
  başlıkları (13sp, soluk). "+ Kısayol ekle" metnindeki "+" kaldırıldı.
- **İkonlar:** Tutarlı çizgi seti — 24dp viewport, 2dp çizgi kalınlığı,
  yuvarlak uçlar, `app:srcCompat` + `app:tint`. Geri/ileri (köşeli),
  yenile, durdur, ana sayfa, menü, arama, kapat, yer imi, sekmeler,
  geçmiş, indirme, paylaşım, ayarlar, artı, ay (gizli), kopyala,
  masaüstü — hepsi çizgi stilinde. Yer imi yıldızı dolu vurgu rengi
  (açıkken), kilit/uyarı kodla renklendirilen beyaz dolgular.
  Emoji, metin karakteri veya Unicode simgesi kullanılmadı.
- **Diğer ekranlar:** Ayarlar cam kartlı bölümlere ayrıldı; sekme
  dialogu kart satırlar + birincil (vurgu) ve gizli (mor) eylem tuşları;
  liste ekranları 22sp başlık + cam arama hapı; düzenleme dialogu
  cam hap alanlar. Açık/koyu tema aynı kalitede (iki renk seti de
  güncellendi); gizli mod mor vurgu, aşırı koyu değil.
- **Teknik:** Yeni bağımlılık yok (yalnızca appcompat 1.3.1 +
  core-ktx 1.3.2). Tek şekil gradient drawable'lar, layer-list
  girintisi yok. Dokunma hedefleri 48dp. `android:progressTint` ve
  `navigationBarColor` yalnızca API 21+ cihazda etkili olur,
  eskilerde yok sayılır.
- **Yerel doğrulama:** Tüm XML well-formed; `R.*` ve binding
  referansları çapraz kontrol edildi (eksik yok); aapt2 compile +
  link temiz (710 KB APK iskeleti, yeni kaynaklar içinde);
  kotlinc 1.9.24 ile 0 hata (yalnızca eski uyarılar). Tam
  `gradle assembleDebug` GitHub Actions'ta doğrulanmalı.

## Aşama 6 — Ana sayfa ve sekme deneyimi (2026-12-03, yalnızca kalite)

Yeni tarayıcı özelliği eklenmedi; mevcut deneyimin görsel kalitesi ve
kullanılabilirliği yükseltildi. Veritabanı şeması değişmedi, mevcut veri
silinmedi/sıfırlanmadı.

- **Kısayollar:** Satırda 4 hücre — 56dp cam simge karesi + altında site
  adı (12sp, tek satır, kısaltmalı). Varsayılan siteler gerçek marka
  logolarıyla: Google (resmî "G"), YouTube, Vikipedi (puzzle küre),
  GitHub (mark, beyaz zeminli) — hepsi 5 yoğunlukta PNG olarak
  paketlendi (`drawable-*/fav_google|fav_youtube|fav_wikipedia|fav_github`).
  Ekleme / düzenleme / silme aynen çalışır; dokununca site açılır,
  uzun basınca düzenleme dialogu açılır.
- **Otomatik favicon:** Kullanıcı kısayolu eklendiğinde (ve ana sayfa
  yenilenirken önbellekte yoksa) favicon arka planda indirilir:
  önce `https://<host>/favicon.ico`, olmazsa Google s2 servisi
  (`.../s2/favicons?domain=<host>&sz=128`, PNG döner). Önbellek
  uygulamanın iç dosyalarında (`filesDir/favicons/favicon_<id>.png`),
  bellekte de tutulur; bulunamazsa veya ağ yoksa şık küre simgesi
  (`ic_globe`) gösterilir. UI iş parçacığı asla ağa dokunmaz.
- **Sekme değiştirici:** Yeni sekme tuşu en üstte belirgin; kartlarda
  sayfa favicon'u (`WebView.getFavicon()`, yoksa küre), başlık, adres
  ve 48dp kapatma tuşu var. Aktif sekme 2dp vurgu çerçevesiyle,
  gizli sekmeler mor cam kart + ay rozetiyle ayrılır. Liste 220dp,
  hafif solma animasyonu (180 ms, `layoutAnimation`), küçük ekranda
  taşmaz. 8 sekme sınırı ve tüm sekme mantığı aynen korundu.
- **Ana sayfa:** Logo tek başına üstte (132dp); "Glasya / BrowSer"
  yazıları ve "Kısayollar" başlığı kaldırıldı — gereksiz metin yok.
  Arama hapı ile kısayollar arası 24dp dengeli boşluk. Son ziyaretler
  ve yer imleri listeleri aynen duruyor.
- **Teknik:** Yeni bağımlılık yok, `FaviconStore.kt` (178 satır) eklendi;
  `MainActivity.kt` içinde kısayol ızgarası ve sekme kartı mantığı
  güncellendi. `BrowserDatabase` hiç değişmedi.
- **Yerel doğrulama:** Tüm XML well-formed; `R.*`, `R.id` ve binding
  referansları çapraz kontrol edildi (eksik yok); aapt2 compile +
  link temiz (1,7 MB APK iskeleti, yeni kaynaklar içinde); kotlinc
  1.9.24 ile 0 hata (yalnızca eski deprecation uyarıları). Tam
  `gradle assembleDebug` GitHub Actions'ta doğrulanmalı. Gerçek
  cihazda görsel test yapılmadı.
