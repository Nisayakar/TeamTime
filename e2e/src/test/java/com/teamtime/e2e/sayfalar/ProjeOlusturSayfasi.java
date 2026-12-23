package com.teamtime.e2e.sayfalar;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/** Proje oluşturma formu (/create-project). */
public class ProjeOlusturSayfasi extends TemelSayfa {

    private static final By AD = By.id("projectName");
    private static final By ACIKLAMA = By.id("projectDesc");
    private static final By BASLANGIC = By.xpath("//label[normalize-space()='Başlangıç Tarihi']/following-sibling::input[1]");
    private static final By BITIS = By.xpath("//label[normalize-space()='Bitiş Tarihi']/following-sibling::input[1]");
    private static final By OLUSTUR = By.xpath("//button[@type='submit' and normalize-space()='Proje Oluştur']");

    public ProjeOlusturSayfasi(WebDriver surucu) {
        super(surucu);
    }

    public ProjeOlusturSayfasi ac() {
        surucu.get(adres("/create-project"));
        gorunen(AD);
        return this;
    }

    public ProjeOlusturSayfasi bilgileriGir(String ad, String aciklama) {
        yaz(AD, ad);
        yaz(ACIKLAMA, aciklama);
        return this;
    }

    public ProjeOlusturSayfasi tarihleriGir(String baslangic, String bitis) {
        tarihGir(BASLANGIC, baslangic);
        tarihGir(BITIS, bitis);
        return this;
    }

    public ProjeOlusturSayfasi takimProjesiSec() {
        tikla(By.xpath("//span[normalize-space()='Takım Projesi']"));
        return this;
    }

    public ProjeOlusturSayfasi takimSec(String takimAdi) {
        secimYap(By.id("teamSelect"), takimAdi);
        return this;
    }

    /** Takım projesi türünde seçilebilir takım listesinin boş olduğunu belirten metin görünüyor mu. */
    public boolean seciliTakimYokMesajiGorunuyorMu() {
        return gorunuyorMu(By.xpath("//*[contains(normalize-space(), 'Takım projesi oluşturabileceğiniz bir takım bulunmuyor')]"));
    }

    public void seciliTakimYokMesajiniBekle() {
        gorunen(By.xpath("//*[contains(normalize-space(), 'Takım projesi oluşturabileceğiniz bir takım bulunmuyor')]"));
    }

    public ProjeOlusturSayfasi olustur() {
        tikla(OLUSTUR);
        return this;
    }
}
