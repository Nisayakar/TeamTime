package com.teamtime.e2e.sayfalar;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/** Takım detay sayfası (/teams/:id): üyeler, roller ve davetler. */
public class TakimDetaySayfasi extends TemelSayfa {

    private static final By BASLIK = By.cssSelector("main h1");
    private static final By KULLANICI_ARA = By.cssSelector("input[aria-label='Kullanıcı Ara']");
    private static final By DAVET_GONDER = By.xpath("//form//button[@type='submit' and normalize-space()='Davet Gönder']");
    private static final By TAKIMI_SIL = By.xpath("//button[normalize-space()='Takımı Sil']");

    public TakimDetaySayfasi(WebDriver surucu) {
        super(surucu);
    }

    public TakimDetaySayfasi ac(long takimId) {
        surucu.get(adres("/teams/" + takimId));
        return this;
    }

    public TakimDetaySayfasi gorunmesiniBekle() {
        gorunen(By.xpath("//h2[normalize-space()='Takım Üyeleri']"));
        return this;
    }

    public String takimAdi() {
        return gorunen(BASLIK).getText().trim();
    }

    /** "Rolünüz: Üye" gibi rozet; rol yüklenene kadar bekler. */
    public String rolum() {
        String metin = gorunen(By.xpath("//span[starts-with(normalize-space(), 'Rolünüz:')]")).getText().trim();
        return metin.substring("Rolünüz:".length()).trim();
    }

    public boolean davetFormuGorunuyorMu() {
        return gorunuyorMu(KULLANICI_ARA);
    }

    public boolean takimiSilDugmesiGorunuyorMu() {
        return gorunuyorMu(TAKIMI_SIL);
    }

    public TakimDetaySayfasi davetEt(String kullaniciAdi) {
        yaz(KULLANICI_ARA, kullaniciAdi);
        tikla(By.xpath("//div[contains(@class,'autocomplete-list')]//button[contains(normalize-space(), '@" + kullaniciAdi + "')]"));
        tikla(DAVET_GONDER);
        return this;
    }

    public boolean bekleyenDavetVarMi(String adSoyad) {
        return !surucu.findElements(By.xpath("//div[contains(@class,'invitation-item-row')]//h3[normalize-space()="
                + alintila(adSoyad) + "]")).isEmpty();
    }

    public void bekleyenDavetBekle(String adSoyad) {
        gorunen(By.xpath("//div[contains(@class,'invitation-item-row')]//h3[normalize-space()=" + alintila(adSoyad) + "]"));
    }

    private static String satir(String kullaniciAdi) {
        return "//div[contains(@class,'member-list-item')][.//p[normalize-space()='@" + kullaniciAdi + "']]";
    }

    public boolean uyeGorunuyorMu(String kullaniciAdi) {
        return !surucu.findElements(By.xpath(satir(kullaniciAdi))).isEmpty();
    }

    public void uyeGorunmesiniBekle(String kullaniciAdi) {
        gorunen(By.xpath(satir(kullaniciAdi)));
    }

    public void uyeninAyrilmasiniBekle(String kullaniciAdi) {
        bekle.until(d -> d.findElements(By.xpath(satir(kullaniciAdi))).isEmpty());
    }

    /** Üye satırındaki rol rozeti: "Sahip", "Yönetici" veya "Üye". */
    public String uyeRolu(String kullaniciAdi) {
        return gorunen(By.xpath(satir(kullaniciAdi) + "//span[contains(@class,'badge')]")).getText().trim();
    }

    public void uyeRoluBekle(String kullaniciAdi, String rol) {
        bekle.until(d -> {
            var rozetler = d.findElements(By.xpath(satir(kullaniciAdi) + "//span[contains(@class,'badge')]"));
            return !rozetler.isEmpty() && rol.equals(rozetler.get(0).getText().trim());
        });
    }

    public boolean uyeDugmesiVarMi(String kullaniciAdi, String dugme) {
        return gorunuyorMu(By.xpath(satir(kullaniciAdi) + "//button[normalize-space()='" + dugme + "']"));
    }

    /** Başlıktaki "Takımdan Ayrıl" düğmesi; onay penceresini açar. */
    public TakimDetaySayfasi takimdanAyrilaBas() {
        tikla(By.cssSelector("button.team-leave-button"));
        return this;
    }

    /** Açık onay penceresinin açıklaması. */
    public String onayMesaji() {
        return gorunen(By.xpath("//div[@role='dialog']//div[contains(@class,'confirm-modal-copy')]/p")).getText().trim();
    }

    public void ayrilmayiOnayla() {
        onayPenceresiniOnayla();
    }

    /** Onay penceresindeki hata satırı (işlem reddedilince görünür). */
    public String onayHatasi() {
        return gorunen(By.xpath("//div[@role='dialog']//div[@role='alert']")).getText().trim();
    }

    public void onayPenceresiniKapat() {
        tikla(By.xpath("//div[@role='dialog']//div[contains(@class,'confirm-modal-actions')]/button[1]"));
        bekle.until(d -> d.findElements(By.xpath("//div[@role='dialog']")).isEmpty());
    }

    public TakimDetaySayfasi uyeyiCikar(String kullaniciAdi) {
        tikla(By.xpath(satir(kullaniciAdi) + "//button[normalize-space()='Çıkar']"));
        onayPenceresiniOnayla();
        return this;
    }

    public TakimDetaySayfasi yoneticiYap(String kullaniciAdi) {
        tikla(By.xpath(satir(kullaniciAdi) + "//button[normalize-space()='Yönetici Yap']"));
        onayPenceresiniOnayla();
        return this;
    }

    public TakimDetaySayfasi uyeyeDusur(String kullaniciAdi) {
        tikla(By.xpath(satir(kullaniciAdi) + "//button[normalize-space()='Üyeye Düşür']"));
        onayPenceresiniOnayla();
        return this;
    }
}
