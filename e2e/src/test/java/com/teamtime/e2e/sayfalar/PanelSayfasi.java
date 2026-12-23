package com.teamtime.e2e.sayfalar;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/** Giriş yapmış kullanıcının ana paneli (/dashboard). */
public class PanelSayfasi extends TemelSayfa {

    private static final By KARSILAMA = By.xpath("//main//h1[contains(normalize-space(), 'Hoş geldin')]");
    private static final By CIKIS_DUGMESI = By.xpath("//button[normalize-space()='Çıkış Yap']");

    public PanelSayfasi(WebDriver surucu) {
        super(surucu);
    }

    public PanelSayfasi ac() {
        surucu.get(adres("/dashboard"));
        return this;
    }

    public PanelSayfasi gorunmesiniBekle() {
        yolunBeklenmesi("/dashboard");
        gorunen(KARSILAMA);
        return this;
    }

    public String karsilamaMetni() {
        return gorunen(KARSILAMA).getText().trim();
    }

    /** Gezinme çubuğunda "Yönetim" bağlantısının görünüp görünmediği (yalnızca sistem yöneticisi görür). */
    public boolean yonetimBaglantisiGorunuyorMu() {
        yuklenmeninBitmesiniBekle();
        return gorunuyorMu(By.xpath("//nav//a[contains(normalize-space(), 'Yönetim')]"));
    }

    public GirisSayfasi cikisYap() {
        tikla(CIKIS_DUGMESI);
        yolunBeklenmesi("/login");
        return new GirisSayfasi(surucu).gorunmesiniBekle();
    }
}
