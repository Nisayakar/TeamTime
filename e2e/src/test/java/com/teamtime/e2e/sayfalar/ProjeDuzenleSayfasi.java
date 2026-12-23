package com.teamtime.e2e.sayfalar;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/** Proje düzenleme formu (/edit-project/:id). */
public class ProjeDuzenleSayfasi extends TemelSayfa {

    private static final By AD = By.id("projectName");
    private static final By ACIKLAMA = By.id("description");
    private static final By GUNCELLE = By.xpath("//button[@type='submit' and contains(normalize-space(), 'Güncelle')]");

    public ProjeDuzenleSayfasi(WebDriver surucu) {
        super(surucu);
    }

    public ProjeDuzenleSayfasi ac(long projeId) {
        surucu.get(adres("/edit-project/" + projeId));
        return this;
    }

    public ProjeDuzenleSayfasi gorunmesiniBekle() {
        gorunen(AD);
        return this;
    }

    public ProjeDuzenleSayfasi bilgileriGir(String ad, String aciklama) {
        yaz(AD, ad);
        yaz(ACIKLAMA, aciklama);
        return this;
    }

    public ProjelerSayfasi guncelle() {
        tikla(GUNCELLE);
        yolunBeklenmesi("/projects");
        return new ProjelerSayfasi(surucu);
    }
}
