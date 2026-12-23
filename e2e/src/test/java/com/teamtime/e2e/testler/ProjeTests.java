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
import com.teamtime.e2e.sayfalar.ProjeDetaySayfasi;
import com.teamtime.e2e.sayfalar.ProjeDuzenleSayfasi;
import com.teamtime.e2e.sayfalar.ProjeOlusturSayfasi;
import com.teamtime.e2e.sayfalar.ProjelerSayfasi;

/** Proje modülü: oluşturma, düzenleme, tarih doğrulaması, silme, listeleme ve rol bazlı yetkiler. */
class ProjeTests extends TemelE2eTesti {

    @Test
    @DisplayName("Kullanıcı kişisel proje oluşturur ve proje listesinde görünür")
    void kullaniciKisiselProjeOlusturur() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        String projeAdi = Benzersiz.ad("E2E Kisisel Proje");
        oturumAc(sahip);
        ProjeOlusturSayfasi olustur = new ProjeOlusturSayfasi(surucu).ac();

        // Çalıştır
        olustur.bilgileriGir(projeAdi, "Kisisel proje aciklamasi")
                .tarihleriGir("2030-01-01", "2030-12-31")
                .olustur();
        String bildirim = olustur.bildirimBekle("Proje başarıyla oluşturuldu");
        ProjelerSayfasi projeler = new ProjelerSayfasi(surucu).ac();
        projeler.projeGorunmesiniBekle(projeAdi);

        // Kontrol et
        assertAll(
                () -> assertTrue(bildirim.contains("Proje başarıyla oluşturuldu")),
                () -> assertTrue(projeler.projeGorunuyorMu(projeAdi)));
    }

    @Test
    @DisplayName("Takım sahibi takım projesi oluşturur ve proje listede görünür")
    void takimSahibiTakimProjesiOlusturur() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        String takimAdi = Benzersiz.ad("E2E Proje Takimi");
        String projeAdi = Benzersiz.ad("E2E Takim Projesi");
        api.takimOlustur(sahip, takimAdi, "Proje icin takim");
        oturumAc(sahip);
        ProjeOlusturSayfasi olustur = new ProjeOlusturSayfasi(surucu).ac();

        // Çalıştır
        olustur.bilgileriGir(projeAdi, "Takim projesi aciklamasi")
                .takimProjesiSec()
                .takimSec(takimAdi)
                .tarihleriGir("2030-01-01", "2030-12-31")
                .olustur();
        olustur.bildirimBekle("Proje başarıyla oluşturuldu");
        ProjelerSayfasi projeler = new ProjelerSayfasi(surucu).ac();
        projeler.projeGorunmesiniBekle(projeAdi);
        ProjeDetaySayfasi detay = projeler.gorevleriGor(projeAdi);

        // Kontrol et
        assertAll(
                () -> assertEquals(projeAdi, detay.projeAdi()),
                () -> assertTrue(surucu.findElements(By.xpath("//span[contains(@class,'badge') and normalize-space()="
                        + "'" + takimAdi + "']")).size() > 0, "Proje takım adıyla görünmeli"));
    }

    @Test
    @DisplayName("Proje sahibi projenin adını ve açıklamasını düzenler")
    void projeSahibiProjeyiDuzenler() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        String eskiAd = Benzersiz.ad("E2E Eski Proje");
        String yeniAd = Benzersiz.ad("E2E Yeni Proje");
        api.projeOlustur(sahip, eskiAd, "Eski aciklama", null);
        oturumAc(sahip);
        ProjelerSayfasi projeler = new ProjelerSayfasi(surucu).ac();
        projeler.projeGorunmesiniBekle(eskiAd);

        // Çalıştır
        ProjeDuzenleSayfasi duzenle = projeler.duzenle(eskiAd);
        ProjelerSayfasi guncelProjeler = duzenle.bilgileriGir(yeniAd, "Yeni aciklama").guncelle();
        guncelProjeler.projeGorunmesiniBekle(yeniAd);

        // Kontrol et
        assertAll(
                () -> assertTrue(guncelProjeler.projeGorunuyorMu(yeniAd)),
                () -> assertFalse(guncelProjeler.projeGorunuyorMu(eskiAd), "Eski ad listede kalmamalı"));
    }

    @Test
    @DisplayName("Bitiş tarihi başlangıçtan önceyse hata gösterilir ve proje oluşturulmaz")
    void bitisTarihiBaslangictanOnceyseHataGosterilir() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        String projeAdi = Benzersiz.ad("E2E Hatali Tarihli Proje");
        oturumAc(sahip);
        ProjeOlusturSayfasi olustur = new ProjeOlusturSayfasi(surucu).ac();

        // Çalıştır
        olustur.bilgileriGir(projeAdi, "Tarih hatasi denemesi")
                .tarihleriGir("2030-06-10", "2030-06-01")
                .olustur();
        String hata = olustur.bildirimBekle("Bitiş tarihi başlangıç tarihinden önce olamaz");
        ProjelerSayfasi projeler = new ProjelerSayfasi(surucu).ac();
        projeler.yuklenmeninBitmesiniBekle();

        // Kontrol et
        assertAll(
                () -> assertTrue(hata.contains("Bitiş tarihi başlangıç tarihinden önce olamaz")),
                () -> assertFalse(projeler.projeGorunuyorMu(projeAdi), "Hatalı tarihli proje oluşmamalı"));
    }

    @Test
    @DisplayName("Proje sahibi projeyi siler ve proje listeden kalkar")
    void projeSahibiProjeyiSiler() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        String projeAdi = Benzersiz.ad("E2E Silinecek Proje");
        api.projeOlustur(sahip, projeAdi, "Silme denemesi", null);
        oturumAc(sahip);
        ProjelerSayfasi projeler = new ProjelerSayfasi(surucu).ac();
        projeler.projeGorunmesiniBekle(projeAdi);

        // Çalıştır
        projeler.sil(projeAdi);
        String bildirim = projeler.bildirimBekle("Proje başarıyla silindi");
        projeler.projeninKaybolmasiniBekle(projeAdi);
        projeler.ac();
        projeler.yuklenmeninBitmesiniBekle();

        // Kontrol et
        assertAll(
                () -> assertTrue(bildirim.contains("Proje başarıyla silindi")),
                () -> assertFalse(projeler.projeGorunuyorMu(projeAdi), "Sayfa yenilenince de proje görünmemeli"));
    }

    @Test
    @DisplayName("Üye rolündeki kullanıcı takım projesini görür ama düzenleyemez ve silemez")
    void uyeRolundekiKullaniciTakimProjesiniDuzenleyemez() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici uye = hesapHazirlayici.hazirKullaniciOlustur();
        String projeAdi = Benzersiz.ad("E2E Yetki Projesi");
        long takimId = api.takimOlustur(sahip, Benzersiz.ad("E2E Yetki Takimi"), "Yetki denemesi");
        api.uyeEkle(sahip, takimId, uye, "MEMBER");
        api.projeOlustur(sahip, projeAdi, "Yetki denemesi", takimId);
        oturumAc(uye);

        // Çalıştır
        ProjelerSayfasi projeler = new ProjelerSayfasi(surucu).ac();
        projeler.projeGorunmesiniBekle(projeAdi);
        projeler.yuklenmeninBitmesiniBekle();
        boolean duzenleVar = projeler.duzenleDugmesiVarMi(projeAdi);
        boolean silVar = projeler.silDugmesiVarMi(projeAdi);
        ProjeDetaySayfasi detay = projeler.gorevleriGor(projeAdi);

        // Kontrol et
        assertAll(
                () -> assertFalse(duzenleVar, "Üye takım projesini düzenleyememeli"),
                () -> assertFalse(silVar, "Üye takım projesini silememeli"),
                () -> assertEquals(projeAdi, detay.projeAdi(), "Üye projeyi görüntüleyebilmeli"));
    }

    @Test
    @DisplayName("Yönetici takım projesini düzenleyebilir ama silemez, takım sahibi silebilir")
    void yoneticiProjeyiDuzenleyebilirAmaSilemez() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici yonetici = hesapHazirlayici.hazirKullaniciOlustur();
        String projeAdi = Benzersiz.ad("E2E Yonetici Projesi");
        String yeniAd = Benzersiz.ad("E2E Yonetici Duzenledi");
        long takimId = api.takimOlustur(sahip, Benzersiz.ad("E2E Yonetici Takimi"), "Yonetici denemesi");
        api.uyeEkle(sahip, takimId, yonetici, "ADMIN");
        api.projeOlustur(sahip, projeAdi, "Yonetici denemesi", takimId);

        // Çalıştır
        oturumAc(yonetici);
        ProjelerSayfasi yoneticiListesi = new ProjelerSayfasi(surucu).ac();
        yoneticiListesi.projeGorunmesiniBekle(projeAdi);
        yoneticiListesi.yuklenmeninBitmesiniBekle();
        boolean yoneticiDuzenleyebilir = yoneticiListesi.duzenleDugmesiVarMi(projeAdi);
        boolean yoneticiSilebilir = yoneticiListesi.silDugmesiVarMi(projeAdi);
        ProjelerSayfasi duzenlenmis = yoneticiListesi.duzenle(projeAdi).bilgileriGir(yeniAd, "Yonetici duzenledi").guncelle();
        duzenlenmis.projeGorunmesiniBekle(yeniAd);

        oturumAc(sahip);
        ProjelerSayfasi sahipListesi = new ProjelerSayfasi(surucu).ac();
        sahipListesi.projeGorunmesiniBekle(yeniAd);
        sahipListesi.yuklenmeninBitmesiniBekle();
        boolean sahipSilebilir = sahipListesi.silDugmesiVarMi(yeniAd);
        sahipListesi.sil(yeniAd);
        sahipListesi.projeninKaybolmasiniBekle(yeniAd);

        // Kontrol et
        assertAll(
                () -> assertTrue(yoneticiDuzenleyebilir, "Yönetici takım projesini düzenleyebilmeli"),
                () -> assertFalse(yoneticiSilebilir, "Yönetici takım projesini silememeli"),
                () -> assertTrue(sahipSilebilir, "Takım sahibi takım projesini silebilmeli"),
                () -> assertFalse(sahipListesi.projeGorunuyorMu(yeniAd)));
    }

    @Test
    @DisplayName("Üye rolündeki kullanıcı proje oluştururken takım seçemez")
    void uyeRolundekiKullaniciTakimProjesiOlusturamaz() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici uye = hesapHazirlayici.hazirKullaniciOlustur();
        long takimId = api.takimOlustur(sahip, Benzersiz.ad("E2E Uye Takimi"), "Uye denemesi");
        api.uyeEkle(sahip, takimId, uye, "MEMBER");
        oturumAc(uye);
        ProjeOlusturSayfasi olustur = new ProjeOlusturSayfasi(surucu).ac();

        // Çalıştır
        olustur.takimProjesiSec();
        olustur.seciliTakimYokMesajiniBekle();

        // Kontrol et
        assertAll(
                () -> assertTrue(olustur.seciliTakimYokMesajiGorunuyorMu()),
                () -> assertTrue(surucu.findElements(By.id("teamSelect")).isEmpty(),
                        "Üye için takım seçim listesi görünmemeli"));
    }

    @Test
    @DisplayName("Üyesi olmayan kullanıcı adres çubuğundan proje sayfasına gidince erişemez")
    void uyesiOlmayanKullaniciProjeSayfasinaErisemez() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici yabanci = hesapHazirlayici.hazirKullaniciOlustur();
        String projeAdi = Benzersiz.ad("E2E Gizli Proje");
        long takimId = api.takimOlustur(sahip, Benzersiz.ad("E2E Gizli Takim"), "Baskasinin takimi");
        long projeId = api.projeOlustur(sahip, projeAdi, "Baskasinin projesi", takimId);
        oturumAc(yabanci);

        // Çalıştır
        ProjeDetaySayfasi detay = new ProjeDetaySayfasi(surucu).ac(projeId);
        String detayYolu = detay.erisimEngeliYolunuBekle();
        boolean projeAdiGorunuyor = !surucu.findElements(By.xpath("//*[contains(normalize-space(text()), '" + projeAdi + "')]")).isEmpty();
        ProjeDuzenleSayfasi duzenle = new ProjeDuzenleSayfasi(surucu).ac(projeId);
        String duzenleYolu = duzenle.erisimEngeliYolunuBekle();

        // Kontrol et
        assertAll(
                () -> assertTrue(detayYolu.equals("/forbidden") || detayYolu.equals("/not-found"), "Beklenmeyen yol: " + detayYolu),
                () -> assertFalse(projeAdiGorunuyor, "Proje adı yabancıya gösterilmemeli"),
                () -> assertTrue(duzenleYolu.equals("/forbidden") || duzenleYolu.equals("/not-found"), "Beklenmeyen yol: " + duzenleYolu));
    }
}
