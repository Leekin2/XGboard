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
