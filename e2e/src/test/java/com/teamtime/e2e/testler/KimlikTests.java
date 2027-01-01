package com.teamtime.e2e.testler;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.Cookie;
import org.openqa.selenium.JavascriptExecutor;

import com.teamtime.e2e.config.E2eAyarlari;

import com.teamtime.e2e.destek.TemelE2eTesti;
import com.teamtime.e2e.destek.TestKullanicisi;
import com.teamtime.e2e.sayfalar.DogrulamaSayfasi;
import com.teamtime.e2e.sayfalar.GirisSayfasi;
import com.teamtime.e2e.sayfalar.KayitSayfasi;
import com.teamtime.e2e.sayfalar.PanelSayfasi;

/** Kimlik modülü: kayıt, doğrulama, giriş, korumalı sayfalar ve çıkış. */
class KimlikTests extends TemelE2eTesti {

    @Test
    @DisplayName("Yeni kullanıcı kayıt olur, e-postadaki kodla doğrular ve panele ulaşır")
    void yeniKullaniciKayitOlurDogrularVePaneleUlasir() {
        // Hazırla
        TestKullanicisi kullanici = TestKullanicisi.yeni();
        KayitSayfasi kayit = new KayitSayfasi(surucu).ac();

        // Çalıştır
        DogrulamaSayfasi dogrulama = kayit.kodIste(kullanici);
        String kod = mailpit.dogrulamaKoduBekle(kullanici.eposta(), Duration.ofSeconds(20));
        GirisSayfasi giris = dogrulama.kodlaDogrula(kod);
        // Uygulama doğrulamadan sonra giriş sayfasına yönlendirir; panele girişle geçilir
        PanelSayfasi panel = giris.girisYapVePaneleGec(kullanici.eposta(), kullanici.sifre());

        // Kontrol et
        assertAll(
                () -> assertEquals("/dashboard", panel.yol()),
                () -> assertTrue(panel.karsilamaMetni().contains(kullanici.ad()),
                        "Karşılama metni kullanıcının adını içermeli: " + panel.karsilamaMetni()),
                () -> assertTrue(panel.oturumAcikMi(), "Oturum açılmalı"));
    }

    @Test
    @DisplayName("Kayıtlı kullanıcı giriş yapar ve panele ulaşır")
    void kayitliKullaniciGirisYaparVePaneleUlasir() {
        // Hazırla
        TestKullanicisi kullanici = hesapHazirlayici.kayitliKullaniciOlustur();
        GirisSayfasi giris = new GirisSayfasi(surucu).ac();

        // Çalıştır
        PanelSayfasi panel = giris.girisYapVePaneleGec(kullanici.eposta(), kullanici.sifre());

        // Kontrol et
        assertAll(
                () -> assertEquals("/dashboard", panel.yol()),
                () -> assertTrue(panel.karsilamaMetni().contains(kullanici.ad()),
                        "Karşılama metni kullanıcının adını içermeli: " + panel.karsilamaMetni()),
                () -> assertTrue(panel.oturumAcikMi(), "Oturum açılmalı"));
    }

    @Test
    @DisplayName("Giriş sonrası token localStorage'da ve document.cookie'de yoktur, yalnızca HttpOnly çerezdedir")
    void girisSonrasiTokenJavaScripttenOkunamaz() {
        // Hazırla
        TestKullanicisi kullanici = hesapHazirlayici.kayitliKullaniciOlustur();

        // Çalıştır
        PanelSayfasi panel = new GirisSayfasi(surucu).ac()
                .girisYapVePaneleGec(kullanici.eposta(), kullanici.sifre());
        JavascriptExecutor betik = (JavascriptExecutor) surucu;
        boolean oturumAcik = panel.oturumAcikMi();
        String depo = (String) betik.executeScript(
                "return JSON.stringify(window.localStorage) + JSON.stringify(window.sessionStorage);");
        String cerezler = (String) betik.executeScript("return document.cookie;");
        // WebDriver HttpOnly çerezi görür (Path=/api olduğu için /api altındaki bir sayfadayken)
        surucu.get(E2eAyarlari.UYGULAMA_URL + "/api/profile");
        Cookie oturumCerezi = surucu.manage().getCookieNamed("teamtime_token");

        // Kontrol et
        assertNotNull(oturumCerezi, "Oturum çerezi tarayıcıda olmalı");
        String token = oturumCerezi.getValue();
        assertAll(
                () -> assertTrue(oturumAcik, "Çerezle oturum açık olmalı"),
                () -> assertTrue(oturumCerezi.isHttpOnly(), "Çerez HttpOnly olmalı"),
                () -> assertEquals("Strict", oturumCerezi.getSameSite()),
                () -> assertEquals("/api", oturumCerezi.getPath()),
                () -> assertFalse(depo.contains(token), "Token tarayıcı deposunda olmamalı"),
                () -> assertFalse(depo.contains("eyJ"), "Depoda JWT benzeri bir değer olmamalı"),
                () -> assertFalse(cerezler.contains("teamtime_token"), "document.cookie oturum çerezini görmemeli"),
                () -> assertFalse(cerezler.contains(token), "document.cookie token'ı görmemeli"),
                () -> assertTrue(cerezler.contains("XSRF-TOKEN="), "CSRF çerezi okunabilir olmalı"));
    }

    @Test
    @DisplayName("Yanlış şifreyle giriş yapılınca hata mesajı görünür ve panele geçilmez")
    void yanlisSifreyleGirisHataGosterirVePaneleGecilmez() {
        // Hazırla
        TestKullanicisi kullanici = hesapHazirlayici.kayitliKullaniciOlustur();
        GirisSayfasi giris = new GirisSayfasi(surucu).ac();

        // Çalıştır
        giris.bilgileriGir(kullanici.eposta(), kullanici.sifre() + "-yanlis");
        giris.girisYap();
        String hata = giris.hataMesaji();

        // Kontrol et
        assertAll(
                () -> assertFalse(hata.isBlank(), "Hata mesajı görünmeli"),
                () -> assertEquals("/login", giris.yol(), "Kullanıcı giriş sayfasında kalmalı"),
                () -> assertFalse(giris.oturumAcikMi(), "Oturum açılmamalı"));
    }

    @Test
    @DisplayName("Giriş yapmamış kullanıcı korumalı bir sayfaya gidince giriş sayfasına yönlendirilir")
    void girisYapmamisKullaniciKorumaliSayfadaGirisSayfasinaYonlendirilir() {
        // Hazırla
        PanelSayfasi panel = new PanelSayfasi(surucu);

        // Çalıştır
        panel.ac();
        GirisSayfasi giris = new GirisSayfasi(surucu).gorunmesiniBekle();

        // Kontrol et
        assertAll(
                () -> assertEquals("/login", giris.yol()),
                () -> assertFalse(giris.oturumAcikMi()));
    }

    @Test
    @DisplayName("Çıkış yapan kullanıcı tekrar korumalı sayfaya erişemez")
    void cikisYapanKullaniciKorumaliSayfayaErisemez() {
        // Hazırla
        TestKullanicisi kullanici = hesapHazirlayici.kayitliKullaniciOlustur();
        PanelSayfasi panel = new GirisSayfasi(surucu).ac()
                .girisYapVePaneleGec(kullanici.eposta(), kullanici.sifre());

        // Çalıştır
        GirisSayfasi giris = panel.cikisYap();
        panel.ac();
        GirisSayfasi yonlendirilen = new GirisSayfasi(surucu).gorunmesiniBekle();

        // Kontrol et
        assertAll(
                () -> assertEquals("/login", yonlendirilen.yol(), "Panel yerine giriş sayfası açılmalı"),
                () -> assertNotEquals("/dashboard", giris.yol()),
                () -> assertFalse(yonlendirilen.oturumAcikMi(), "Oturum kapanmış olmalı"));
    }
}
