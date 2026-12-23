package com.teamtime.e2e.sayfalar;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/** Görevlerim sayfası (/my-tasks): kullanıcıya atanan görevler. */
public class GorevlerimSayfasi extends TemelSayfa {

    public GorevlerimSayfasi(WebDriver surucu) {
        super(surucu);
    }

    public GorevlerimSayfasi ac() {
        surucu.get(adres("/my-tasks"));
        gorunen(By.xpath("//h1[normalize-space()='Görevlerim']"));
        return this;
    }

    private static String kart(String baslik) {
        return "//article[contains(@class,'my-task-card')][.//h3[normalize-space()=" + alintila(baslik) + "]]";
    }

    public boolean gorevGorunuyorMu(String baslik) {
        return !surucu.findElements(By.xpath(kart(baslik))).isEmpty();
    }

    public void gorevGorunmesiniBekle(String baslik) {
        gorunen(By.xpath(kart(baslik)));
    }

    public String projeAdi(String baslik) {
        return gorunen(By.xpath(kart(baslik) + "//p[contains(@class,'my-task-project')]")).getText().trim();
    }

    public boolean atamaYanitiDugmesiVarMi(String baslik, String dugme) {
        return gorunuyorMu(By.xpath(kart(baslik) + "//button[normalize-space()='" + dugme + "']"));
    }

    public GorevlerimSayfasi atamayiKabulEt(String baslik) {
        tikla(By.xpath(kart(baslik) + "//button[normalize-space()='Kabul Et']"));
        return this;
    }

    public void atamaDurumunuBekle(String baslik, String durum) {
        gorunen(By.xpath(kart(baslik) + "//*[contains(@class,'my-task-meta-grid')]//*[normalize-space()='" + durum + "']"));
    }
}
