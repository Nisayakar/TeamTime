package com.teamtime.e2e.sayfalar;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

import com.teamtime.e2e.destek.TestKullanicisi;

public class KayitSayfasi extends TemelSayfa {

    private static final By AD = By.id("register-name");
    private static final By SOYAD = By.id("register-surname");
    private static final By KULLANICI_ADI = By.id("register-username");
    private static final By EPOSTA = By.id("register-email");
    private static final By SIFRE = By.id("register-password");
    private static final By SIFRE_TEKRAR = By.id("register-confirm-password");
    private static final By KAYIT_DUGMESI = By.xpath("//form//button[@type='submit' and normalize-space()='Kayıt Ol']");

    public KayitSayfasi(WebDriver surucu) {
        super(surucu);
    }

    public KayitSayfasi ac() {
        surucu.get(adres("/register"));
        gorunen(AD);
        return this;
    }

    /** Formu doldurup kod ister; doğrulama adımının açılmasını bekler. */
    public DogrulamaSayfasi kodIste(TestKullanicisi kullanici) {
        yaz(AD, kullanici.ad());
        yaz(SOYAD, kullanici.soyad());
        yaz(KULLANICI_ADI, kullanici.kullaniciAdi());
        yaz(EPOSTA, kullanici.eposta());
        yaz(SIFRE, kullanici.sifre());
        yaz(SIFRE_TEKRAR, kullanici.sifre());
        tikla(KAYIT_DUGMESI);
        return new DogrulamaSayfasi(surucu).gorunmesiniBekle();
    }
}
