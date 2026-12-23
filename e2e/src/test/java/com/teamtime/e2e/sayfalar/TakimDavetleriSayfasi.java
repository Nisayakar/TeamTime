package com.teamtime.e2e.sayfalar;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/** Kullanıcıya gelen takım davetleri (/teams/invitations). */
public class TakimDavetleriSayfasi extends TemelSayfa {

    public TakimDavetleriSayfasi(WebDriver surucu) {
        super(surucu);
    }

    public TakimDavetleriSayfasi ac() {
        surucu.get(adres("/teams/invitations"));
        gorunen(By.xpath("//h1[normalize-space()='Takım Davetleri']"));
        return this;
    }

    private static String davet(String takimAdi) {
        return "//h3[normalize-space()=" + alintila(takimAdi) + "]/ancestor::div[.//button[normalize-space()='Kabul Et']][1]";
    }

    public boolean davetVarMi(String takimAdi) {
        return !surucu.findElements(By.xpath("//h3[normalize-space()=" + alintila(takimAdi) + "]")).isEmpty();
    }

    public void davetBekle(String takimAdi) {
        gorunen(By.xpath("//h3[normalize-space()=" + alintila(takimAdi) + "]"));
    }

    /** Daveti kabul eder; uygulama Takımlarım sayfasına yönlendirir. */
    public TakimlarSayfasi kabulEt(String takimAdi) {
        tikla(By.xpath(davet(takimAdi) + "//button[normalize-space()='Kabul Et']"));
        yolunBeklenmesi("/teams");
        return new TakimlarSayfasi(surucu);
    }
}
