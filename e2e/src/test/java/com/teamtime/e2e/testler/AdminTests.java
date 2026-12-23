package com.teamtime.e2e.testler;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.teamtime.e2e.config.E2eAyarlari;
import com.teamtime.e2e.destek.HazirKullanici;
import com.teamtime.e2e.destek.TemelE2eTesti;
import com.teamtime.e2e.sayfalar.GirisSayfasi;
import com.teamtime.e2e.sayfalar.PanelSayfasi;
import com.teamtime.e2e.sayfalar.YonetimSayfasi;

/**
 * Yönetim modülü: e2e ortamındaki ilk yönetici (ADMIN_* değişkenleriyle oluşur) arayüzden giriş yapar.
 * Yönetici şifresi E2E_ADMIN_PASSWORD ortam değişkeniyle gelir; hiçbir yere yazılmaz.
 */
class AdminTests extends TemelE2eTesti {

    private static final String BLOKE_MESAJI = "Hesabınız engellenmiştir";

    private HazirKullanici yonetici() {
        return api.yoneticiGirisiYap();
    }

    private YonetimSayfasi yoneticiOlarakYonetimSayfasinaGit() {
        oturumAc(yonetici());
        return YonetimSayfasi.menudenAc(surucu);
    }

    @Test
    @DisplayName("Yönetici yönetim sayfasında istatistikleri görür")
    void yoneticiYonetimSayfasindaIstatistikleriGorur() {
        // Hazırla
        HazirKullanici uye = hesapHazirlayici.hazirKullaniciOlustur();
        api.takimOlustur(uye, "Yonetim Takim " + System.nanoTime(), "Istatistik icin");

        // Çalıştır
        YonetimSayfasi yonetim = yoneticiOlarakYonetimSayfasinaGit();

        // Kontrol et
        assertAll(
                () -> assertEquals("/admin", yonetim.yol()),
                () -> assertTrue(yonetim.istatistik("Kullanıcı") >= 2, "En az yönetici ve hazırlanan kullanıcı sayılmalı"),
                () -> assertTrue(yonetim.istatistik("Takım") >= 1, "Hazırlanan takım sayılmalı"),
                () -> assertTrue(yonetim.istatistik("Engelli Kullanıcı") >= 0),
                () -> assertTrue(yonetim.istatistik("Proje") >= 0),
                () -> assertTrue(yonetim.istatistik("Görev") >= 0));
    }

    @Test
    @DisplayName("Yönetici kullanıcıyı arayıp bulur")
    void yoneticiKullaniciyiArayipBulur() {
        // Hazırla
        HazirKullanici aranan = hesapHazirlayici.hazirKullaniciOlustur();
        YonetimSayfasi yonetim = yoneticiOlarakYonetimSayfasinaGit();

        // Çalıştır
        yonetim.kullaniciAra(aranan.kullaniciAdi());
        yonetim.tekSonucunuBekle(aranan.kullaniciAdi());

        // Kontrol et
        assertAll(
                () -> assertEquals(aranan.eposta(), yonetim.eposta(aranan.kullaniciAdi())),
                () -> assertEquals("Kullanıcı", yonetim.rolRozeti(aranan.kullaniciAdi())),
                () -> assertEquals("Aktif", yonetim.durumRozeti(aranan.kullaniciAdi())));
    }

    @Test
    @DisplayName("Yönetici kullanıcıyı engeller ve engellenen kullanıcı giriş yapınca engel mesajını görür")
    void yoneticiKullaniciyiEngellerVeKullaniciGiristeEngelMesajiniGorur() {
        // Hazırla
        HazirKullanici hedef = hesapHazirlayici.hazirKullaniciOlustur();
        YonetimSayfasi yonetim = yoneticiOlarakYonetimSayfasinaGit();
        yonetim.kullaniciAra(hedef.kullaniciAdi());
        yonetim.tekSonucunuBekle(hedef.kullaniciAdi());

        // Çalıştır
        yonetim.engelle(hedef.kullaniciAdi());
        yonetim.durumRozetiniBekle(hedef.kullaniciAdi(), "Engelli");
        String bildirim = yonetim.bildirimBekle("engellendi");
        GirisSayfasi giris = girisSayfasiniTemizAc();
        giris.bilgileriGir(hedef.eposta(), hedef.sifre()).girisYap();
        String hata = giris.hataMesaji();

        // Kontrol et
        assertAll(
                () -> assertTrue(bildirim.contains("engellendi"), "Sonuç bildirimi görünmeli: " + bildirim),
                () -> assertTrue(hata.contains(BLOKE_MESAJI), "Engel mesajı görünmeli: " + hata),
                () -> assertEquals("/login", giris.yol()),
                () -> assertFalse(giris.oturumAnahtariVarMi(), "Engelli kullanıcıya oturum açılmamalı"));
    }

    @Test
    @DisplayName("Engeli kaldırılan kullanıcı tekrar giriş yapabilir")
    void engeliKaldirilanKullaniciTekrarGirisYapabilir() {
        // Hazırla
        HazirKullanici hedef = hesapHazirlayici.hazirKullaniciOlustur();
        YonetimSayfasi yonetim = yoneticiOlarakYonetimSayfasinaGit();
        yonetim.kullaniciAra(hedef.kullaniciAdi());
        yonetim.tekSonucunuBekle(hedef.kullaniciAdi());
        yonetim.engelle(hedef.kullaniciAdi());
        yonetim.durumRozetiniBekle(hedef.kullaniciAdi(), "Engelli");

        // Çalıştır
        yonetim.engeliKaldir(hedef.kullaniciAdi());
        yonetim.durumRozetiniBekle(hedef.kullaniciAdi(), "Aktif");
        PanelSayfasi panel = oturumAc(hedef);

        // Kontrol et
        assertAll(
                () -> assertEquals("/dashboard", panel.yol()),
                () -> assertTrue(panel.oturumAnahtariVarMi(), "Engeli kalkan kullanıcıya oturum açılmalı"));
    }

    @Test
    @DisplayName("Yönetici kullanıcıyı yönetici yapar ve kullanıcı tekrar girince Yönetim bağlantısını görür")
    void yoneticiKullaniciyiYoneticiYaparVeKullaniciTekrarGirinceYonetimBaglantisiniGorur() {
        // Hazırla
        HazirKullanici hedef = hesapHazirlayici.hazirKullaniciOlustur();
        PanelSayfasi oncekiPanel = oturumAc(hedef);
        boolean onceGorunuyor = oncekiPanel.yonetimBaglantisiGorunuyorMu();
        YonetimSayfasi yonetim = yoneticiOlarakYonetimSayfasinaGit();
        yonetim.kullaniciAra(hedef.kullaniciAdi());
        yonetim.tekSonucunuBekle(hedef.kullaniciAdi());

        // Çalıştır
        yonetim.yoneticiYap(hedef.kullaniciAdi());
        yonetim.bildirimBekle("yönetici yapıldı");
        PanelSayfasi panel = oturumAc(hedef);
        boolean sonraGorunuyor = panel.yonetimBaglantisiGorunuyorMu();
        YonetimSayfasi hedefinYonetimi = YonetimSayfasi.menudenAc(surucu);

        // Kontrol et
        assertAll(
                () -> assertFalse(onceGorunuyor, "Yönetici olmadan önce bağlantı görünmemeli"),
                () -> assertTrue(sonraGorunuyor, "Yönetici olduktan sonra bağlantı görünmeli"),
                () -> assertEquals("/admin", hedefinYonetimi.yol()));
    }

    @Test
    @DisplayName("Normal kullanıcı Yönetim bağlantısını görmez ve /admin adresine gidince erişemez")
    void normalKullaniciYonetimBaglantisiniGormezVeAdminAdresineErisemez() {
        // Hazırla
        HazirKullanici kullanici = hesapHazirlayici.hazirKullaniciOlustur();
        PanelSayfasi panel = oturumAc(kullanici);

        // Çalıştır
        boolean baglantiGorunuyor = panel.yonetimBaglantisiGorunuyorMu();
        surucu.get(E2eAyarlari.UYGULAMA_URL + "/admin");
        String yol = panel.erisimEngeliYolunuBekle();

        // Kontrol et
        assertAll(
                () -> assertFalse(baglantiGorunuyor, "Normal kullanıcıya Yönetim bağlantısı gösterilmemeli"),
                () -> assertEquals("/forbidden", yol),
                () -> assertFalse(new YonetimSayfasi(surucu).kullaniciSatiriVarMi(kullanici.kullaniciAdi()),
                        "Yönetim içeriği yüklenmemeli"));
    }

    @Test
    @DisplayName("Yönetici kendi satırında Engelle ve Yöneticilikten Al butonlarını pasif görür")
    void yoneticiKendiSatirindaEngelleButonunuPasifGorur() {
        // Hazırla
        YonetimSayfasi yonetim = yoneticiOlarakYonetimSayfasinaGit();
        String kendisi = E2eAyarlari.YONETICI_KULLANICI_ADI;

        // Çalıştır
        yonetim.kullaniciAra(kendisi);
        yonetim.tekSonucunuBekle(kendisi);

        // Kontrol et
        assertAll(
                () -> assertTrue(yonetim.dugmePasifMi(kendisi, "Engelle"), "Kendini engelleme butonu pasif olmalı"),
                () -> assertTrue(yonetim.dugmePasifMi(kendisi, "Yöneticilikten Al"), "Kendi rolünü kaldırma butonu pasif olmalı"),
                () -> assertEquals("Yönetici", yonetim.rolRozeti(kendisi)));
    }

    @Test
    @DisplayName("Yönetim sayfası takımları sahibi, üye ve proje sayısıyla listeler")
    void yonetimSayfasiTakimlariListeler() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        String takimAdi = "Genel Bakis " + System.nanoTime();
        long takimId = api.takimOlustur(sahip, takimAdi, "Yonetim listesi icin");
        api.projeOlustur(sahip, "Takim Projesi " + takimId, "Aciklama", takimId);
        YonetimSayfasi yonetim = yoneticiOlarakYonetimSayfasinaGit();

        // Çalıştır
        yonetim.takimlarSekmesineGec();

        // Kontrol et
        assertTrue(yonetim.takimSatiriVarMi(takimAdi) || sonSayfadaAra(yonetim, takimAdi),
                "Hazırlanan takım yönetim listesinde görünmeli");
    }

    /**
     * Davranış doğrulamaz, yalnızca tasarım ekran görüntüsü alır; bu yüzden pipeline'da (varsayılan mvn test) çalışmaz.
     * Elle: ./run.sh ekran
     */
    @Test
    @Tag("ekran")
    @DisplayName("Yönetim ekranlarının açık ve koyu tema ekran görüntüleri kaydedilir")
    void yonetimEkranlariAcikVeKoyuTemadaEkranGoruntusuAlinir() throws Exception {
        // Hazırla: tablolarda anlamlı veri olsun
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici engelli = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici uye = hesapHazirlayici.hazirKullaniciOlustur();
        long takimId = api.takimOlustur(sahip, "Ekran Takimi " + System.nanoTime(), "Ekran goruntusu icin");
        api.uyeEkle(sahip, takimId, uye, "MEMBER");
        api.projeOlustur(sahip, "Ekran Projesi " + takimId, "Aciklama", takimId);
        Path klasor = Path.of("target", "admin-ekranlari");
        YonetimSayfasi yonetim = yoneticiOlarakYonetimSayfasinaGit();
        yonetim.kullaniciAra(engelli.kullaniciAdi());
        yonetim.tekSonucunuBekle(engelli.kullaniciAdi());
        yonetim.engelle(engelli.kullaniciAdi());
        yonetim.durumRozetiniBekle(engelli.kullaniciAdi(), "Engelli");
        yonetim.kullaniciAra("e2e");
        yonetim.herhangiBirKullaniciSatiriniBekle();

        // Çalıştır
        for (String tema : new String[] {"light", "dark"}) {
            String ad = "light".equals(tema) ? "acik" : "koyu";
            yonetim.temaSec(tema);
            assertEquals(tema, yonetim.gecerliTema());
            yonetim.istatistik("Kullanıcı");
            yonetim.ekranGoruntusuKaydet(klasor, "1-istatistikler-" + ad + ".png");

            yonetim.kullaniciAra("e2e");
            yonetim.herhangiBirKullaniciSatiriniBekle();
            yonetim.panelinBasinaKaydir();
            yonetim.ekranGoruntusuKaydet(klasor, "2-kullanicilar-" + ad + ".png");

            yonetim.takimlarSekmesineGec();
            yonetim.panelinBasinaKaydir();
            yonetim.ekranGoruntusuKaydet(klasor, "3-takimlar-" + ad + ".png");
            yonetim.kullanicilarSekmesineGec();
        }

        // Kontrol et
        try (var dosyalar = Files.list(klasor)) {
            assertEquals(6, dosyalar.filter(d -> d.toString().endsWith(".png")).count(), "6 ekran görüntüsü kaydedilmeli");
        }
    }

    /** Takım listesi sayfalıysa sonraki sayfalarda arar (ortamda çok takım birikmişse). */
    private boolean sonSayfadaAra(YonetimSayfasi yonetim, String takimAdi) {
        for (int deneme = 0; deneme < 50; deneme++) {
            if (yonetim.takimSatiriVarMi(takimAdi)) {
                return true;
            }
            if (!yonetim.sonrakiSayfayaGec()) {
                return false;
            }
        }
        return false;
    }

    private GirisSayfasi girisSayfasiniTemizAc() {
        surucu.get(E2eAyarlari.UYGULAMA_URL + "/login");
        ((org.openqa.selenium.JavascriptExecutor) surucu).executeScript("window.localStorage.clear();");
        return new GirisSayfasi(surucu).ac();
    }
}
