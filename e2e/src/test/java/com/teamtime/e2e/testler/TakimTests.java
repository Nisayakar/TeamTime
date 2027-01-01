package com.teamtime.e2e.testler;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;

import com.teamtime.e2e.destek.Benzersiz;
import com.teamtime.e2e.destek.HazirKullanici;
import com.teamtime.e2e.destek.TemelE2eTesti;
import com.teamtime.e2e.sayfalar.TakimDavetleriSayfasi;
import com.teamtime.e2e.sayfalar.TakimDetaySayfasi;
import com.teamtime.e2e.sayfalar.TakimlarSayfasi;

/** Takım modülü: oluşturma, düzenleme, davet, rol değiştirme, üye çıkarma ve rol bazlı yetkiler. */
class TakimTests extends TemelE2eTesti {

    @Test
    @DisplayName("Kullanıcı takım oluşturur ve takım listede sahip rozetiyle görünür")
    void kullaniciTakimOlusturur() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        String takimAdi = Benzersiz.ad("E2E Takim");
        oturumAc(sahip);
        TakimlarSayfasi takimlar = new TakimlarSayfasi(surucu).ac();

        // Çalıştır
        takimlar.takimOlustur(takimAdi, "Takim aciklamasi");
        String bildirim = takimlar.bildirimBekle("Takım başarıyla oluşturuldu.");
        takimlar.ac().takimGorunmesiniBekle(takimAdi);

        // Kontrol et
        assertAll(
                () -> assertTrue(bildirim.contains("Takım başarıyla oluşturuldu.")),
                () -> assertTrue(takimlar.takimGorunuyorMu(takimAdi), "Takım sayfa yenilenince de listede olmalı"),
                () -> assertEquals("Takım Sahibi", takimlar.rolRozeti(takimAdi)),
                () -> assertEquals("Takim aciklamasi", takimlar.aciklama(takimAdi)));
    }

    @Test
    @DisplayName("Takım sahibi takım adını ve açıklamasını düzenler")
    void takimSahibiTakimBilgisiniDuzenler() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        String eskiAd = Benzersiz.ad("E2E Eski Takim");
        String yeniAd = Benzersiz.ad("E2E Yeni Takim");
        api.takimOlustur(sahip, eskiAd, "Eski aciklama");
        oturumAc(sahip);
        TakimlarSayfasi takimlar = new TakimlarSayfasi(surucu).ac();
        takimlar.rolRozeti(eskiAd);

        // Çalıştır
        takimlar.bilgiyiDuzenle(eskiAd, yeniAd, "Yeni aciklama");
        takimlar.bildirimBekle("Takım başarıyla güncellendi.");
        takimlar.ac().takimGorunmesiniBekle(yeniAd);

        // Kontrol et
        assertAll(
                () -> assertTrue(takimlar.takimGorunuyorMu(yeniAd)),
                () -> assertFalse(takimlar.takimGorunuyorMu(eskiAd), "Eski ad listede kalmamalı"),
                () -> assertEquals("Yeni aciklama", takimlar.aciklama(yeniAd)));
    }

    @Test
    @DisplayName("Takım sahibi üye davet eder, davetli daveti kabul edince takım üyesi olur")
    void takimSahibiUyeDavetEderVeDavetKabulEdilir() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici davetli = hesapHazirlayici.hazirKullaniciOlustur();
        String takimAdi = Benzersiz.ad("E2E Davet Takimi");
        long takimId = api.takimOlustur(sahip, takimAdi, "Davet denemesi");
        oturumAc(sahip);
        TakimDetaySayfasi detay = new TakimDetaySayfasi(surucu).ac(takimId).gorunmesiniBekle();

        // Çalıştır
        detay.davetEt(davetli.kullaniciAdi());
        detay.bildirimBekle("Takım daveti gönderildi.");
        detay.bekleyenDavetBekle(davetli.adSoyad());

        oturumAc(davetli);
        TakimDavetleriSayfasi davetler = new TakimDavetleriSayfasi(surucu).ac();
        davetler.davetBekle(takimAdi);
        TakimlarSayfasi davetliTakimlari = davetler.kabulEt(takimAdi);
        davetliTakimlari.takimGorunmesiniBekle(takimAdi);
        String davetlininRolu = davetliTakimlari.rolRozeti(takimAdi);

        oturumAc(sahip);
        TakimDetaySayfasi sahipDetayi = new TakimDetaySayfasi(surucu).ac(takimId).gorunmesiniBekle();
        sahipDetayi.uyeGorunmesiniBekle(davetli.kullaniciAdi());

        // Kontrol et
        assertAll(
                () -> assertEquals("Üye", davetlininRolu),
                () -> assertTrue(sahipDetayi.uyeGorunuyorMu(davetli.kullaniciAdi())),
                () -> assertEquals("Üye", sahipDetayi.uyeRolu(davetli.kullaniciAdi())),
                () -> assertFalse(sahipDetayi.bekleyenDavetVarMi(davetli.adSoyad()),
                        "Kabul edilen davet bekleyenler arasında kalmamalı"));
    }

    @Test
    @DisplayName("Takım sahibi üyeyi yönetici yapar ve tekrar üyeliğe düşürür")
    void takimSahibiUyeninRolunuDegistirir() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici uye = hesapHazirlayici.hazirKullaniciOlustur();
        long takimId = api.takimOlustur(sahip, Benzersiz.ad("E2E Rol Takimi"), "Rol denemesi");
        api.uyeEkle(sahip, takimId, uye, "MEMBER");
        oturumAc(sahip);
        TakimDetaySayfasi detay = new TakimDetaySayfasi(surucu).ac(takimId).gorunmesiniBekle();
        detay.uyeRoluBekle(uye.kullaniciAdi(), "Üye");

        // Çalıştır
        detay.yoneticiYap(uye.kullaniciAdi());
        detay.bildirimBekle("Üye başarıyla yönetici yapıldı.");
        detay.uyeRoluBekle(uye.kullaniciAdi(), "Yönetici");
        String yoneticiyken = detay.uyeRolu(uye.kullaniciAdi());
        detay.uyeyeDusur(uye.kullaniciAdi());
        detay.bildirimBekle("Üye başarıyla üyeliğe düşürüldü.");
        detay.uyeRoluBekle(uye.kullaniciAdi(), "Üye");

        // Kontrol et
        assertAll(
                () -> assertEquals("Yönetici", yoneticiyken),
                () -> assertEquals("Üye", detay.uyeRolu(uye.kullaniciAdi())));
    }

    @Test
    @DisplayName("Takım sahibi üyeyi takımdan çıkarır")
    void takimSahibiUyeyiTakimdanCikarir() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici uye = hesapHazirlayici.hazirKullaniciOlustur();
        long takimId = api.takimOlustur(sahip, Benzersiz.ad("E2E Cikarma Takimi"), "Cikarma denemesi");
        api.uyeEkle(sahip, takimId, uye, "MEMBER");
        oturumAc(sahip);
        TakimDetaySayfasi detay = new TakimDetaySayfasi(surucu).ac(takimId).gorunmesiniBekle();
        detay.uyeGorunmesiniBekle(uye.kullaniciAdi());

        // Çalıştır
        detay.uyeyiCikar(uye.kullaniciAdi());
        detay.bildirimBekle("Üye takımdan çıkarıldı.");
        detay.uyeninAyrilmasiniBekle(uye.kullaniciAdi());

        // Kontrol et
        assertAll(
                () -> assertFalse(detay.uyeGorunuyorMu(uye.kullaniciAdi())),
                () -> assertTrue(detay.uyeGorunuyorMu(sahip.kullaniciAdi()), "Sahip takımda kalmalı"));
    }

    @Test
    @DisplayName("Üye rolündeki kullanıcı takımı yönetemez: davet, çıkarma, düzenleme ve silme görünmez")
    void uyeRolundekiKullaniciTakimiYonetemez() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici uye = hesapHazirlayici.hazirKullaniciOlustur();
        String takimAdi = Benzersiz.ad("E2E Yetki Takimi");
        long takimId = api.takimOlustur(sahip, takimAdi, "Yetki denemesi");
        api.uyeEkle(sahip, takimId, uye, "MEMBER");
        oturumAc(uye);

        // Çalıştır
        TakimlarSayfasi takimlar = new TakimlarSayfasi(surucu).ac();
        String listedekiRozet = takimlar.rolRozeti(takimAdi);
        takimlar.yuklenmeninBitmesiniBekle();
        boolean duzenleVar = takimlar.duzenleDugmesiVarMi(takimAdi);
        boolean silVar = takimlar.silDugmesiVarMi(takimAdi);
        TakimDetaySayfasi detay = takimlar.uyeleriGor(takimAdi);
        String detaydakiRol = detay.rolum();
        detay.uyeGorunmesiniBekle(sahip.kullaniciAdi());
        detay.yuklenmeninBitmesiniBekle();

        // Kontrol et
        assertAll(
                () -> assertEquals("Üye", listedekiRozet),
                () -> assertFalse(duzenleVar, "Üye takımı düzenleyememeli"),
                () -> assertFalse(silVar, "Üye takımı silememeli"),
                () -> assertEquals("Üye", detaydakiRol),
                () -> assertFalse(detay.davetFormuGorunuyorMu(), "Üye davet gönderememeli"),
                () -> assertFalse(detay.takimiSilDugmesiGorunuyorMu(), "Üye takımı silememeli"),
                () -> assertFalse(detay.uyeDugmesiVarMi(sahip.kullaniciAdi(), "Çıkar")),
                () -> assertFalse(detay.uyeDugmesiVarMi(uye.kullaniciAdi(), "Yönetici Yap")));
    }

    @Test
    @DisplayName("Yönetici üyeyi çıkarabilir ama üyeyi yönetici yapamaz ve takımı silemez")
    void yoneticiUyeyiCikarirAmaYetkisiSinirlidir() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici yonetici = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici uye = hesapHazirlayici.hazirKullaniciOlustur();
        long takimId = api.takimOlustur(sahip, Benzersiz.ad("E2E Yonetici Takimi"), "Yonetici denemesi");
        api.uyeEkle(sahip, takimId, yonetici, "ADMIN");
        api.uyeEkle(sahip, takimId, uye, "MEMBER");
        oturumAc(yonetici);
        TakimDetaySayfasi detay = new TakimDetaySayfasi(surucu).ac(takimId).gorunmesiniBekle();
        String rol = detay.rolum();
        detay.uyeGorunmesiniBekle(uye.kullaniciAdi());
        detay.yuklenmeninBitmesiniBekle();

        // Çalıştır
        boolean davetFormu = detay.davetFormuGorunuyorMu();
        boolean yoneticiYapVar = detay.uyeDugmesiVarMi(uye.kullaniciAdi(), "Yönetici Yap");
        boolean takimiSilVar = detay.takimiSilDugmesiGorunuyorMu();
        boolean sahibiCikarVar = detay.uyeDugmesiVarMi(sahip.kullaniciAdi(), "Çıkar");
        detay.uyeyiCikar(uye.kullaniciAdi());
        detay.bildirimBekle("Üye takımdan çıkarıldı.");
        detay.uyeninAyrilmasiniBekle(uye.kullaniciAdi());

        // Kontrol et
        assertAll(
                () -> assertEquals("Yönetici", rol),
                () -> assertTrue(davetFormu, "Yönetici üye davet edebilmeli"),
                () -> assertFalse(yoneticiYapVar, "Yönetici, üyeyi yönetici yapamamalı"),
                () -> assertFalse(takimiSilVar, "Yönetici takımı silememeli"),
                () -> assertFalse(sahibiCikarVar, "Yönetici takım sahibini çıkaramamalı"),
                () -> assertFalse(detay.uyeGorunuyorMu(uye.kullaniciAdi())));
    }

    @Test
    @DisplayName("Üye takım ayrıntısından takımdan ayrılır ve takım listesinde görünmez")
    void uyeTakimdanAyrilir() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici uye = hesapHazirlayici.hazirKullaniciOlustur();
        String takimAdi = Benzersiz.ad("E2E Ayrilma Takimi");
        String kalanTakim = Benzersiz.ad("E2E Kalan Takim");
        long takimId = api.takimOlustur(sahip, takimAdi, "Ayrilma denemesi");
        api.uyeEkle(sahip, takimId, uye, "MEMBER");
        // Listenin yüklendiği, üyenin kalan takımının görünmesinden anlaşılır
        api.takimOlustur(uye, kalanTakim, "Uyenin kendi takimi");
        oturumAc(uye);
        TakimDetaySayfasi detay = new TakimDetaySayfasi(surucu).ac(takimId).gorunmesiniBekle();

        // Çalıştır
        detay.takimdanAyrilaBas().ayrilmayiOnayla();
        detay.bildirimBekle("Takımdan ayrıldınız.");
        detay.yolunBeklenmesi("/teams");
        TakimlarSayfasi takimlar = new TakimlarSayfasi(surucu);
        takimlar.takimGorunmesiniBekle(kalanTakim);
        takimlar.yuklenmeninBitmesiniBekle();

        // Kontrol et
        assertFalse(takimlar.takimGorunuyorMu(takimAdi), "Ayrılınan takım listede kalmamalı");
    }

    @Test
    @DisplayName("Takım sahibi ayrılmak isteyince sahipliği devretmesi gerektiği uyarısını görür ve takımda kalır")
    void takimSahibiSahipligiDevretmedenAyrilamaz() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        String takimAdi = Benzersiz.ad("E2E Sahip Takimi");
        long takimId = api.takimOlustur(sahip, takimAdi, "Sahip ayrilma denemesi");
        oturumAc(sahip);
        TakimDetaySayfasi detay = new TakimDetaySayfasi(surucu).ac(takimId).gorunmesiniBekle();
        assertEquals("Sahip", detay.rolum()); // rol yüklenmeden basılırsa uyarı yerine onay sorusu çıkar

        // Çalıştır
        String uyari = detay.takimdanAyrilaBas().onayMesaji();
        detay.ayrilmayiOnayla(); // uyarıya rağmen onaylansa da sunucu reddeder
        String hata = detay.onayHatasi();
        String yol = detay.yol();
        detay.onayPenceresiniKapat();
        TakimlarSayfasi takimlar = new TakimlarSayfasi(surucu).ac();
        takimlar.takimGorunmesiniBekle(takimAdi);

        // Kontrol et
        assertAll(
                () -> assertTrue(uyari.contains("sahipliğini başka bir üyeye devretmeniz gerekir"), uyari),
                () -> assertTrue(hata.contains("devretmelisiniz"), hata),
                () -> assertEquals("/teams/" + takimId, yol, "Sahip takım sayfasında kalmalı"),
                () -> assertEquals("Takım Sahibi", takimlar.rolRozeti(takimAdi)));
    }

    @Test
    @DisplayName("Üyesi olmayan kullanıcı adres çubuğundan takım sayfasına gidince erişemez")
    void uyesiOlmayanKullaniciTakimSayfasinaErisemez() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici yabanci = hesapHazirlayici.hazirKullaniciOlustur();
        long takimId = api.takimOlustur(sahip, Benzersiz.ad("E2E Gizli Takim"), "Baskasinin takimi");
        oturumAc(yabanci);

        // Çalıştır
        TakimDetaySayfasi detay = new TakimDetaySayfasi(surucu).ac(takimId);
        String yol = detay.erisimEngeliYolunuBekle();

        // Kontrol et
        assertAll(
                () -> assertTrue(yol.equals("/forbidden") || yol.equals("/not-found"), "Beklenmeyen yol: " + yol),
                () -> assertTrue(surucu.findElements(By.xpath("//h2[normalize-space()='Takım Üyeleri']")).isEmpty(),
                        "Takım üyeleri görünmemeli"),
                () -> assertTrue(surucu.findElements(By.xpath("//*[contains(@class,'member-list-item')]")).isEmpty()));
    }
}
