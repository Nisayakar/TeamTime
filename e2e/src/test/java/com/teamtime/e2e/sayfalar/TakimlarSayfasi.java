package com.teamtime.e2e.sayfalar;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/** Takımlarım sayfası (/teams): takım oluşturma, düzenleme ve listeleme. */
public class TakimlarSayfasi extends TemelSayfa {

    private static final By AD = By.xpath("//label[normalize-space()='Takım Adı']/following-sibling::input[1]");
    private static final By ACIKLAMA = By.xpath("//label[normalize-space()='Açıklama']/following-sibling::input[1]");
    private static final By OLUSTUR = By.xpath("//form//button[@type='submit' and normalize-space()='Takımı Oluştur']");
    private static final By BASLIK = By.xpath("//h1[normalize-space()='Takımlarım']");

    public TakimlarSayfasi(WebDriver surucu) {
        super(surucu);
    }

    public TakimlarSayfasi ac() {
        surucu.get(adres("/teams"));
        gorunen(BASLIK);
        return this;
    }

    public TakimlarSayfasi takimOlustur(String ad, String aciklama) {
        yaz(AD, ad);
        yaz(ACIKLAMA, aciklama);
        tikla(OLUSTUR);
        return this;
    }

    private static By kart(String takimAdi) {
        return By.xpath("//article[contains(@class,'team-glass-card')][.//h3[normalize-space()=" + alintila(takimAdi) + "]]");
    }

    public boolean takimGorunuyorMu(String takimAdi) {
        return !surucu.findElements(kart(takimAdi)).isEmpty();
    }

    public void takimGorunmesiniBekle(String takimAdi) {
        gorunen(kart(takimAdi));
    }

    /** Kartın rol rozetini (ör. "Takım Sahibi", "Yönetici", "Üye") döndürür; rol yüklenene kadar bekler. */
    public String rolRozeti(String takimAdi) {
        return gorunen(By.xpath(kartYolu(takimAdi) + "//span[@class='role-badge']")).getText().trim();
    }

    public boolean duzenleDugmesiVarMi(String takimAdi) {
        return gorunuyorMu(By.xpath(kartYolu(takimAdi) + "//button[normalize-space()='Düzenle']"));
    }

    public boolean silDugmesiVarMi(String takimAdi) {
        return gorunuyorMu(By.xpath(kartYolu(takimAdi) + "//button[normalize-space()='Sil']"));
    }

    public TakimlarSayfasi bilgiyiDuzenle(String takimAdi, String yeniAd, String yeniAciklama) {
        tikla(By.xpath(kartYolu(takimAdi) + "//button[normalize-space()='Düzenle']"));
        By adAlani = By.xpath("//article//input[@placeholder='Takım Adı']");
        By aciklamaAlani = By.xpath("//article//input[@placeholder='Açıklama']");
        yaz(adAlani, yeniAd);
        yaz(aciklamaAlani, yeniAciklama);
        tikla(By.xpath("//article//button[normalize-space()='Kaydet']"));
        return this;
    }

    public TakimDetaySayfasi uyeleriGor(String takimAdi) {
        tikla(By.xpath(kartYolu(takimAdi) + "//button[normalize-space()='Üyeleri Gör']"));
        return new TakimDetaySayfasi(surucu).gorunmesiniBekle();
    }

    public String aciklama(String takimAdi) {
        return gorunen(By.xpath(kartYolu(takimAdi) + "//p[contains(@class,'team-card-description')]")).getText().trim();
    }

    private static String kartYolu(String takimAdi) {
        return "//article[contains(@class,'team-glass-card')][.//h3[normalize-space()=" + alintila(takimAdi) + "]]";
    }
}
