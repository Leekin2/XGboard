# XGboard 1.5.2

Gboard'un yapay zekâ yazma araçları ve panelleri için küçük bir hata düzeltme sürümü.

## Düzeltmeler
- **Boş kutuda yapay zekâ yazma:** Gboard burada yalnızca "Öneriler yüklenemedi" diyen yeni bir Google ekranı açabiliyordu. XGboard artık bu ekranı kapalı tutuyor. Önce metni yaz, sonra kaleme bas.
- **Yazma araçları simgeleri:** Paneldeki menü, *Düzenle* ve *Yeniden dene* düğmelerinde kalem çıkıyordu. Artık kendi simgeleri kalıyor.
- **Harfsiz paneller:** Araç kutusu ve benzeri paneller artık klavyenin kendi açık veya koyu görünümüne uyuyor; telefon ters moddayken solmamaları gerekiyor.

## Test durumu
- Emülatörde Gboard 18.8.4 ile denendi: klavye, araç kutusu, pano ve emoji denenen açık ve koyu birleşimlerde düzgün görünüyor, çökme yok.
- Telefonda henüz doğrulanmadı: yukarıdaki üç düzeltme. Geri bildirim bekliyoruz.
- Bir sorun görürsen ekran görüntüsü, telefon modeli, Gboard teması, HyperOS ve Gboard sürümüyle birlikte bildir.

---

# XGboard 1.5.1

1.5 üzerine küçük bir güncelleme: uygulamadaki bağış seçenekleri kendi sayfasına taşındı ve ufak bir görüntü hatası düzeltildi. Klavye tarafı 1.5 ile aynı.

## Yenilikler
- **Bağış hesapları:** Ana sayfadaki yeni kart ayrı bir sayfa açar; Buy Me a Coffee, GitHub Sponsors ve USDT orada. Tamamen isteğe bağlı, hiçbir özellik buna bağlı değil. *Güncellemeler ve topluluk* bölümünde artık yalnız Telegram ve GitHub var.

## Düzeltmeler
- **Material görünümü:** Alttaki sekme çubuğunun buzlu camı, liste kaydırılınca arkasındaki yerine başka bir satırı gösteriyordu. Artık gerçekten arkasındakini gösteriyor.

## Test durumu
- HyperOS yüklü bir telefonda Gboard 18.8.4 ile denendi: kart, yeni sayfa ve geri dönüş çalışıyor, klavye 1.5'tekiyle aynı.
- Yalnızca emülatörde denenenler: Material görünümündeki düzeltme, koyu tema, yatay ekran ve diğer diller.
- Tablette henüz denenmedi.
- Bir sorun görürsen ekran görüntüsü, telefon modeli, HyperOS ve Gboard sürümüyle birlikte bildir.

---

# XGboard 1.5

Alt barın yüksekliğini artık sen seçiyorsun, bütün kısayollar HyperOS ayarlarında da çıkıyor ve açık duran klavye artık boşuna çalışmıyor.

## Yenilikler
- **Bar yüksekliği:** İnce alt bar için `30 dp` ile `55 dp` arası bir kaydırıcı geldi (varsayılan `36 dp`); hareket çizgisine yer açabilirsin. *Gelişmiş klavye barı > Bar yüksekliği*.
- **Kısayollar HyperOS ayarlarında:** XGboard'un 13 kısayolu artık HyperOS'un kendi klavye kısayolları sayfasından da seçilebiliyor.

## Düzeltmeler
- **Daha az yük:** Klavye açıkken hiçbir şey olmasa da ekran sürekli yeniden çiziliyordu. Artık durunca duruyor. Pano paneli geç açılan telefonlarda da işe yarayabilir.
- **Açık tema:** Emoji paneli artık gri değil, açık renkli ve okunaklı.
- **Sembol sayfası:** Sayfa değiştirme tuşunda Shift oku yerine artık `=\<` ve `?123` yazıyor.
- **Mikrofon düğmesi:** Şifre ve sayı kutularından sonra dairesi artık parlaklaşmıyor.
- **Kısayol seçme listesi:** Son satır artık diğerlerinden geniş değil.

## Test durumu
- HyperOS yüklü bir telefonda Gboard 18.8.4 ile, dik ve yatay ekranda, açık ve koyu temada denendi. Tablette henüz denenmedi.
- Bir sorun görürsen ekran görüntüsü, telefon modeli, HyperOS ve Gboard sürümüyle birlikte bildir.

---

# XGboard 1.4

Gemini ile daha iyi çeviri, yazını tek dokunuşla düzelten ✦ düğmesi, sesle yazma için yeni düğmeler ve bütün araç çubuğu düğmelerinde cam. Yeni ayarların hepsi kapalı gelir; istediğini kendin açarsın.

## Yenilikler
- **Daha iyi çeviri:** Gboard'un çeviri kutusunda artık Google Çeviri yerine Gemini çevirebilir. Önce Google'ın hızlı çevirisi görünür, hemen ardından Gemini'ninki gelir; Gemini yanıt vermezse Google'ın çevirisi kalır. *Yazma ve çeviri > Daha iyi çeviri*.
- **Hızlı işlemler düğmesi (✦):** Araç çubuğuna gelir; yazdığını tek dokunuşla düzeltir, kısaltır, resmî ya da samimi yapar veya çevirir. Sonucu *Geri al* ile eski haline döndürebilirsin. *Yazma ve çeviri > Hızlı işlemler düğmesi (✦)*.
- **Sesle yazma düğmeleri:** *Doğal sesli dikte (Rambler)* açıkken ses çubuğunu küçültebilir, iptal edebilir veya dikteye ara verip sonra devam edebilirsin. *Sesle yazma > Küçültme ve iptal düğmeleri* ve *Duraklatma düğmesi*.
- **Katlanabilir telefonlar:** Telefon ters tutulunca kamera deliğinin alt barın üstünde bıraktığı boş şerit kaldırılabilir. *Diğer Gboard ayarları > Alt kamera deliği boşluğunu kaldır*.
- **Pinyin ile Çince yazanlar:** Kelimenin ortasında rakama, `?123` veya küre tuşuna basınca yazılan harfler kalabilir (örn. x256). *Diğer Gboard ayarları* altında iki ayrı ayar.
- **Güncellemeler ve topluluk:** Ana sayfanın en altında Telegram grubu, GitHub sayfası ve tamamen isteğe bağlı bir kahve seçeneği var.

## Düzeltmeler
- **Her düğmede cam:** Başka Gboard eklentilerinin araç çubuğuna, panellere ve ses çubuğuna koyduğu düğmeler artık kendiliğinden aynı cam daireyi alır. Küçültülmüş ses çubuğu da şeffaf cam.
- **Boşluk ve Enter tuşu:** `?123` veya panodan harflere dönünce bu tuşlar artık biraz genişlemiyor.
- **Yüzen klavye:** Sürüklerken cam artık parmağın gerisinde kalmıyor.

## Gemini anahtarı hakkında
- *Daha iyi çeviri* ve ✦, kendi ücretsiz Gemini anahtarınla çalışır; Google hesabı yeter, kart gerekmez. XGboard'daki *Ücretsiz anahtar al* düğmesi doğru sayfayı açar.
- Çevirdiğin veya değiştirdiğin metin Google'ın Gemini servisine gönderilir. Ücretsiz planda Google bu metni ürünlerini geliştirmek için kullanabilir ve çalışanları okuyabilir; gizli veya kişisel şeyleri bununla gönderme.
- Ücretsiz planın günlük bir sınırı var. Sınır dolunca çeviri kutusu Google Çeviri ile devam eder.
- Google, Gemini'yi her ülkede sunmuyor ve kendi kullanım şartları geçerli. *Başka servis kullan* ile OpenAI biçimini destekleyen başka bir servisin adresini girebilirsin.

## Test durumu
- HyperOS yüklü bir telefonda Gboard 18.8.4 ile ve Android 17 emülatöründe denendi.
- Yalnızca emülatörde denenenler: başka eklentilerin düğmelerindeki cam, Arapça araç çubuğu ve katlanabilir telefon ayarı.
- Tablette henüz denenmedi.
- Bir sorun görürsen ekran görüntüsü, telefon modeli, HyperOS ve Gboard sürümüyle birlikte bildir.

---

# XGboard 1.3.1

1.3 üzerine küçük bir güncelleme: katlanabilir telefonlar için isteğe bağlı bir ayar eklendi. Gerisi 1.3 ile aynı.

## Yenilikler
- **Katlanabilir bölünmüş klavye:** Bazı geniş veya uzun katlanabilir telefonlarda Gboard, iç ekranda bölünmüş klavyeyi açmıyordu. Yeni ayar bunu açar, dış ekranda klavye normal kalır. Kapalı gelir: *Diğer Gboard ayarları > Katlanabilir bölünmüş klavye*.

## Test durumu
- Android 17 emülatöründe, katlanabilir ekran boyutlarıyla ve Gboard 17.2.2 ile denendi: iç ekranda klavye bölünüyor, dış ekranda normal kalıyor; ayar kapalıyken bir şey değişmiyor.
- Gerçek bir katlanabilir telefonda henüz denenmedi.
- Ayar açıkken 7-8 inçlik küçük tabletlerde de klavye bölünebilir.

---

# XGboard 1.3

**Kodlar A'dan Z'ye tarandı:** Bu sürüm için modülün bütün kaynak kodu dosya dosya, baştan sona incelendi ve bulunan hatalar düzeltildi.

## Yenilikler
- **Likit cam tuşlar:** Bütün tuşlar, yuvarlak araç çubuğu düğmeleri ve paneller (emoji, GIF, çıkartma, çeviri, kısayol menüsü) artık kenarları hafif ışıltılı, şeffaf cam. Kenar ışıltısı, tuş köşe yarıçapı ve tuş yazı boyutu ayarlanabilir.
- **Yaylı tuş animasyonu ve dokunma parıltısı:** Tuşlar basınca hafifçe sıkışıp geri yaylanır (Hafif / Dengeli / Esnek); parmağın altında ve komşu tuşlarda yumuşak bir ışık belirir.
- **Cam tuş balonları:** Tuş önizlemesi ve uzun basma balonları da şeffaf cam.
- **Enter ve Ara tuşu rengi:** Varsayılan cam, duvar kağıdı rengi veya 7 renkten biri.
- **Boşluk tuşu görünümü:** G logosu, normal Gboard veya ses dalgası.
- **Yeni ince ikonlar:** Araç çubuğu, mikrofon, Shift, Ara ve Enter için; isteğe bağlı renkli Yazma Araçları ikonu.
- **Düzen seçenekleri:** Üst satırdaki küçük sayı ipuçları gizlenebilir, araç çubuğu düğmeleri mikrofonun yanına alınabilir (Arapça gibi sağdan sola dillerde aynalanır).
- **Pano alt barın arkasında:** Pano kayıtları artık şeffaf alt barın arkasından akar; bar ikonları okunaklı kalsın diye arkalarında küçük bir cam daire belirir.
- **Toparlanan ayarlar:** Benzer seçenekler birleştirildi ve alttan açılan bölümlerle dört kartta toplandı; 5 dile çevrildi.
- **Tablet ve katlanabilir cihazlar:** XGboard cihazın neyi desteklediğini algılar, desteklemediğini kapatır ve nedenini yazar.

## Düzeltmeler
- **Klavye altındaki büyük boşluk:** 1.2 ile gelen, boşluk tuşu ile alt bar arasındaki fazla boşluk giderildi.
- **Cam teması anahtarı:** Kapatıp açınca tema hemen geri gelir; açık/koyu değişimi artık klavyenin bir sonraki açılışını beklemez.
- **Yüzen klavye:** Gri çerçeve kalktı; *Aşağı kaydırarak kapat* artık klavyeyi sürüklemeye karışmaz.
- **Alt bar ikonları:** Çizgilerin kesiştiği yerlerdeki koyu noktalar giderildi.
- **Pano sabitleme:** Sabitlemesi kaldırılan kayıt artık yeniden sabitlenmiş görünmez.
- **Kısayol listesi:** Ekrana sığmadığında artık kaydırılabilir.
- **Gizlilik:** *Kopyala*, *Kes* ve *Kopyala / Yapıştır* kısayolları şifre alanlarında ve kilit ekranında çalışmaz; *Kopyala / Yapıştır*, uygulamaların hassas olarak işaretlediği metni saklamaz.

## Test durumu
- HyperOS yüklü bir telefonda Gboard 18.8.4 beta ile ve Android 17 emülatöründe denendi.
- Yalnızca emülatörde denenenler: Arapça araç çubuğu düzeni, Yinele düğmesi, sesle yazma düğmelerinin ortalanması ve panonun kısayol menüsü üzerinde açılması.
- Tablette henüz denenmedi.
- Bir sorun görürseniz ekran görüntüsü, telefon modeli, HyperOS ve Gboard sürümüyle birlikte bildirin.

---

# XGboard 1.1

## Yenilikler
- **Yapay Zekâ Yazma Araçları:** Gözden geçir, yeniden yaz ve ton değiştirme (Türkçe noktalama dahil, tüm dillerde).
- **Gelişmiş ve Doğal Sesle Yazma:** Otomatik noktalama, uzun dikte, cihaz üstü Türkçe sesle yazma, dikte modülünü anında indirme ve birebir yazma seçeneği.
- **Emoji Kitchen & Ek Emoji Özellikleri:** Emoji Kitchen tarama/karıştırma, akıllı emoji önerileri ve hızlı erişim çubuğu.
- **Ek Klavye Özellikleri:** Çeviri karakter sınırını kaldırma, üst çubuk kişiselleştirme, dil sıralama menüsü ve akıllı noktalama boşluğu.
- **Gelişmiş Alt Çubuk Kısayolları:** Yay menü, kalıcı Emoji kısayolu, Gboard dil değiştirme desteği ve harici alt çubuk modülleriyle çakışma koruması.
- **Akıllı Gereksinim Uyarısı:** Yazma Araçları için Gboard Beta veya Android AICore eksikse en üstte tek tıkla indirme kartı; kurulunca kendiliğinden kalkar.

## Düzeltmeler
- **Android 17 / HyperOS 4 çökmesi:** `com.miui.phrase` native çökmesi giderildi, DexKit 2.3.1'e güncellendi.
- **Telegram / WhatsApp / Instagram klavye kayması:** Mesaj yazarken veya gönderirken klavyenin aşağı kayması, alt satırın kesilmesi ve alt çubuk ikonlarının kaybolması giderildi.
- **Mavi alt çubuk hatası:** Yazma Araçları açıkken alt çubuğun maviye dönmesi düzeltildi; cam tema kapalıyken özel temalar korunuyor.
- **Gboard güncelleme uyumluluğu:** Gboard 18.8.4 beta ve sonraki sürümler için tüm kancalar dinamik tarama + tek oturum önbellekleme yapısına geçirildi.
- **Yatay mod, arayüz ve 5 dil:** Telefon yatay mod alt çubuğu, Material görünüm hataları ve 5 dildeki çeviri eksikleri giderildi.

---

# XGboard 1.0

Xiaomi HyperOS'ta Gboard için LSPosed modülü. İlk sürüm.

## Klavye
- Cam klavye: arka plan HyperOS buzlu camı gibi bulanık ve şeffaf; şeffaflık ayarlanabilir.
- Açık ve koyu cam tema: açık modda beyaz, koyu modda siyah cam; klavye sistem temasını takip eder.
- Kare tuşlar: Enter, ?123, Shift ve Sil yuvarlak hap yerine harf tuşlarıyla aynı şekilde.
- "Cam temasını şimdi uygula" düğmesi: cam temayı yeniden kurar ve Gboard'u yeniden başlatır.
- Klavye alt boşluğu: klavyeyi 0–48 dp yukarı alır.
- Tam ekran klavye optimizasyonu: Gboard'u Xiaomi'nin klavye alt barına bağlar (pano, klavye değiştirici).

## Alt bar
- İnce alt bar: Xiaomi'nin alt barı 55 dp'den 36 dp'ye iner, iki düğme de kalır.
- Buzlu cam bar: bar da klavyeyle aynı camı kullanır.
- İmleç çubuğu daha yukarıda, hareket çizgisine değmez.
- Yatayda da gelir (telefon ve tablet).
- Pano açıkken bar panelle aynı renk, çizgi kalmaz.

## Pano
- Kayıt sayısı sınırı yok (Xiaomi 20 kayıt tutar).
- Süre sınırı yok (Xiaomi kayıtları 72 saat sonra siler).
- Pano paneli alt barla aynı renkte.
- Yumuşak cam pano arka planı: bar simgeleri artık çift görünmez, hareket çizgisini gizlemeye gerek yok.
- Kaydı sağa kaydırınca en üste sabitlenir.
- Pano grupları (bağlantılar, metinler, …); değiştirmek için Pano sekmesine çift dokunun.

## Gizli Gboard özellikleri
- Dilbilgisi denetimi, satır içi tamamlama (Smart Compose), tuş şekli seçimi, boşluğa uzun basınca imleç dokunmatik alanı, titreşim gücü ayarı, önerileri kapatma düğmesi, Bluetooth mikrofon seçeneği.
- Klavyeyi aşağı kaydırarak kapatma.
- Shift + Sil ileriye doğru siler.

## Uygulama
- İki görünüm: HyperOS veya Material.
- Beş dil: Türkçe, İngilizce, Rusça, İspanyolca, Çince.
- Yeni simge.
