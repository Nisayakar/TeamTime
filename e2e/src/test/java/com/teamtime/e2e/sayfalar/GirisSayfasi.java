package com.teamtime.e2e.sayfalar;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

public class GirisSayfasi extends TemelSayfa {

    private static final By EPOSTA = By.cssSelector("form input[type='email']");
    private static final By SIFRE = By.cssSelector("form input[type='password']");
    private static final By GIRIS_DUGMESI = By.xpath("//form//button[@type='submit' and normalize-space()='Giriş Yap']");
    private static final By HATA = By.cssSelector("form [role='alert']");
    private static final By BASLIK = By.id("login-title");

    public GirisSayfasi(WebDriver surucu) {
        super(surucu);
    }

    public GirisSayfasi ac() {
        surucu.get(adres("/login"));
        return gorunmesiniBekle();
    }

    public GirisSayfasi gorunmesiniBekle() {
        gorunen(BASLIK);
        return this;
    }

    public GirisSayfasi bilgileriGir(String eposta, String sifre) {
        yaz(EPOSTA, eposta);
        yaz(SIFRE, sifre);
        return this;
    }

    public void girisYap() {
        tikla(GIRIS_DUGMESI);
    }

    public PanelSayfasi girisYapVePaneleGec(String eposta, String sifre) {
        bilgileriGir(eposta, sifre);
        girisYap();
        return new PanelSayfasi(surucu).gorunmesiniBekle();
    }

    public String hataMesaji() {
        return gorunen(HATA).getText().trim();
    }
}
