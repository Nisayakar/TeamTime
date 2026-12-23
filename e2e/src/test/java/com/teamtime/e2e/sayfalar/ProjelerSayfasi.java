package com.teamtime.e2e.sayfalar;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/** Projelerim sayfası (/projects). */
public class ProjelerSayfasi extends TemelSayfa {

    public ProjelerSayfasi(WebDriver surucu) {
        super(surucu);
    }

    public ProjelerSayfasi ac() {
        surucu.get(adres("/projects"));
        gorunen(By.xpath("//h1[normalize-space()='Projelerim']"));
        return this;
    }

    private static String kart(String projeAdi) {
        return "//article[contains(@class,'project-card')][.//h2[normalize-space()=" + alintila(projeAdi) + "]]";
    }

    public boolean projeGorunuyorMu(String projeAdi) {
        return !surucu.findElements(By.xpath(kart(projeAdi))).isEmpty();
    }

    public void projeGorunmesiniBekle(String projeAdi) {
        gorunen(By.xpath(kart(projeAdi)));
    }

    public void projeninKaybolmasiniBekle(String projeAdi) {
        bekle.until(d -> d.findElements(By.xpath(kart(projeAdi))).isEmpty());
    }

    public boolean duzenleDugmesiVarMi(String projeAdi) {
        return gorunuyorMu(By.xpath(kart(projeAdi) + "//button[@title='Düzenle']"));
    }

    public boolean silDugmesiVarMi(String projeAdi) {
        return gorunuyorMu(By.xpath(kart(projeAdi) + "//button[@title='Sil']"));
    }

    public ProjeDuzenleSayfasi duzenle(String projeAdi) {
        tikla(By.xpath(kart(projeAdi) + "//button[@title='Düzenle']"));
        return new ProjeDuzenleSayfasi(surucu).gorunmesiniBekle();
    }

    public ProjelerSayfasi sil(String projeAdi) {
        tikla(By.xpath(kart(projeAdi) + "//button[@title='Sil']"));
        onayPenceresiniOnayla();
        return this;
    }

    public ProjeDetaySayfasi gorevleriGor(String projeAdi) {
        tikla(By.xpath(kart(projeAdi) + "//button[normalize-space()='Görevleri Gör']"));
        return new ProjeDetaySayfasi(surucu).gorunmesiniBekle();
    }
}
