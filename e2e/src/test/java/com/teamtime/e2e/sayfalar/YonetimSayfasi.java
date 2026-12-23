package com.teamtime.e2e.sayfalar;

import java.nio.file.Files;
import java.nio.file.Path;

import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

/** Yönetim sayfası (/admin): istatistikler, kullanıcılar ve takımlar. Yalnızca sistem yöneticisi girebilir. */
public class YonetimSayfasi extends TemelSayfa {

    private static final By BASLIK = By.xpath("//main//h1[normalize-space()='Yönetim']");
    private static final By ARAMA = By.cssSelector("input[type='search'][aria-label='Kullanıcı ara']");

    public YonetimSayfasi(WebDriver surucu) {
        super(surucu);
    }

    public YonetimSayfasi ac() {
        surucu.get(adres("/admin"));
        return gorunmesiniBekle();
    }

    public YonetimSayfasi gorunmesiniBekle() {
        yolunBeklenmesi("/admin");
        gorunen(BASLIK);
        return this;
    }

    /** Menüdeki "Yönetim" bağlantısıyla sayfaya geçer. */
    public static YonetimSayfasi menudenAc(WebDriver surucu) {
        YonetimSayfasi sayfa = new YonetimSayfasi(surucu);
        sayfa.tikla(By.xpath("//nav//a[contains(normalize-space(), 'Yönetim')]"));
        return sayfa.gorunmesiniBekle();
    }

    // ---- istatistikler ----

    private static By istatistikDegeri(String etiket) {
        return By.xpath("//div[contains(@class,'admin-stat-card')][.//span[contains(@class,'main-lbl') and normalize-space()="
                + alintila(etiket) + "]]//span[contains(@class,'main-val')]");
    }

    /** Kartın değeri sayı olarak yüklenene kadar bekler ve sayıyı döndürür. */
    public long istatistik(String etiket) {
        return Long.parseLong(bekle.until(d -> {
            var elemanlar = d.findElements(istatistikDegeri(etiket));
            if (elemanlar.isEmpty()) {
                return null;
            }
            String metin = elemanlar.get(0).getText().trim();
            return metin.matches("\\d+") ? metin : null;
        }));
    }

    // ---- kullanıcılar ----

    public YonetimSayfasi kullaniciAra(String metin) {
        yaz(ARAMA, metin);
        return this;
    }

    private static By satir(String kullaniciAdi) {
        return By.xpath("//tr[@data-testid='admin-user-row-" + kullaniciAdi + "']");
    }

    public void kullaniciSatiriniBekle(String kullaniciAdi) {
        gorunen(satir(kullaniciAdi));
    }

    /**
     * Listede en az bir kullanıcı satırı görünene kadar bekler. Arama "e2e" gibi geniş olduğunda liste sayfalıdır
     * (10'luk sayfa) ve belirli bir kullanıcı ilk sayfada olmayabilir; bu yüzden belirli satır beklenmez.
     */
    public void herhangiBirKullaniciSatiriniBekle() {
        gorunen(By.xpath("//tr[starts-with(@data-testid,'admin-user-row-')]"));
    }

    public boolean kullaniciSatiriVarMi(String kullaniciAdi) {
        return !surucu.findElements(satir(kullaniciAdi)).isEmpty();
    }

    /** Arama sonucunda yalnızca verilen kullanıcının satırı kalana kadar bekler (eski sonuçlar temizlenir). */
    public void tekSonucunuBekle(String kullaniciAdi) {
        bekle.until(d -> d.findElements(By.xpath("//tr[starts-with(@data-testid,'admin-user-row-')]")).size() == 1
                && !d.findElements(satir(kullaniciAdi)).isEmpty());
    }

    public String rolRozeti(String kullaniciAdi) {
        return satirHucresi(kullaniciAdi, 4);
    }

    public String durumRozeti(String kullaniciAdi) {
        return satirHucresi(kullaniciAdi, 5);
    }

    public String eposta(String kullaniciAdi) {
        return satirHucresi(kullaniciAdi, 3);
    }

    private String satirHucresi(String kullaniciAdi, int sira) {
        return gorunen(By.xpath("//tr[@data-testid='admin-user-row-" + kullaniciAdi + "']/td[" + sira + "]")).getText().trim();
    }

    private By satirDugmesi(String kullaniciAdi, String yazi) {
        return By.xpath("//tr[@data-testid='admin-user-row-" + kullaniciAdi + "']//button[normalize-space()='" + yazi + "']");
    }

    public boolean dugmeVarMi(String kullaniciAdi, String yazi) {
        return gorunuyorMu(satirDugmesi(kullaniciAdi, yazi));
    }

    public boolean dugmePasifMi(String kullaniciAdi, String yazi) {
        return !gorunen(satirDugmesi(kullaniciAdi, yazi)).isEnabled();
    }

    /** Satırdaki işlem düğmesine basar, açılan onay penceresinde onaylar. */
    private void onayliIslem(String kullaniciAdi, String dugme) {
        tikla(satirDugmesi(kullaniciAdi, dugme));
        onayPenceresiniOnayla();
    }

    public void engelle(String kullaniciAdi) {
        onayliIslem(kullaniciAdi, "Engelle");
    }

    public void engeliKaldir(String kullaniciAdi) {
        onayliIslem(kullaniciAdi, "Engeli Kaldır");
    }

    public void yoneticiYap(String kullaniciAdi) {
        onayliIslem(kullaniciAdi, "Yönetici Yap");
    }

    public void yoneticidenAl(String kullaniciAdi) {
        onayliIslem(kullaniciAdi, "Yöneticilikten Al");
    }

    /** Durum rozetinin beklenen metne dönmesini bekler (işlem sonrası liste yenilenir). */
    public void durumRozetiniBekle(String kullaniciAdi, String beklenen) {
        bekle.until(d -> {
            var hucre = d.findElements(By.xpath("//tr[@data-testid='admin-user-row-" + kullaniciAdi + "']/td[5]"));
            return !hucre.isEmpty() && beklenen.equals(hucre.get(0).getText().trim());
        });
    }

    // ---- takımlar ----

    public YonetimSayfasi takimlarSekmesineGec() {
        tikla(By.xpath("//button[@role='tab' and normalize-space()='Takımlar']"));
        gorunen(By.xpath("//table[@aria-label='Takımlar'] | //*[contains(@class,'ui-empty-state')]"));
        return this;
    }

    public YonetimSayfasi kullanicilarSekmesineGec() {
        tikla(By.xpath("//button[@role='tab' and normalize-space()='Kullanıcılar']"));
        gorunen(By.xpath("//table[@aria-label='Kullanıcılar']"));
        return this;
    }

    public boolean takimSatiriVarMi(String takimAdi) {
        return !surucu.findElements(By.xpath("//table[@aria-label='Takımlar']//td[normalize-space()=" + alintila(takimAdi) + "]")).isEmpty();
    }

    /** Sayfalamada "Sonraki" düğmesi etkinse basar ve true döner; son sayfadaysa false. */
    public boolean sonrakiSayfayaGec() {
        By dugme = By.xpath("//nav[contains(@class,'admin-pagination')]//button[normalize-space()='Sonraki']");
        if (surucu.findElements(dugme).isEmpty() || !surucu.findElement(dugme).isEnabled()) {
            return false;
        }
        String once = surucu.findElement(By.xpath("//nav[contains(@class,'admin-pagination')]//span")).getText();
        surucu.findElement(dugme).click();
        bekle.until(d -> !once.equals(d.findElement(By.xpath("//nav[contains(@class,'admin-pagination')]//span")).getText()));
        return true;
    }

    // ---- tema ve ekran görüntüsü ----

    /** Temayı tarayıcı depolamasından ayarlayıp sayfayı yeniler ("light" veya "dark"). */
    public YonetimSayfasi temaSec(String tema) {
        ((JavascriptExecutor) surucu).executeScript("window.localStorage.setItem('theme', arguments[0]);", tema);
        surucu.navigate().refresh();
        return gorunmesiniBekle();
    }

    public String gecerliTema() {
        return (String) ((JavascriptExecutor) surucu).executeScript(
                "return document.documentElement.getAttribute('data-theme');");
    }

    /** Sayfanın görünen halini verilen klasöre dosya adıyla kaydeder; yolu döndürür. */
    public Path ekranGoruntusuKaydet(Path klasor, String dosyaAdi) {
        try {
            Files.createDirectories(klasor);
            // Animasyon ve yükleme geçişlerinin bitmesi için kısa bir bekleme
            yuklenmeninBitmesiniBekle();
            Path hedef = klasor.resolve(dosyaAdi);
            Files.write(hedef, ((TakesScreenshot) surucu).getScreenshotAs(OutputType.BYTES));
            return hedef;
        } catch (java.io.IOException e) {
            throw new AssertionError("Ekran görüntüsü kaydedilemedi: " + dosyaAdi, e);
        }
    }

    /** Sekmeli paneli (kullanıcı/takım tablosu) ekranın üstüne getirir; tablo ekran görüntüsünde tam görünsün diye. */
    public YonetimSayfasi panelinBasinaKaydir() {
        WebElement panel = gorunen(By.cssSelector(".admin-panel"));
        ((JavascriptExecutor) surucu).executeScript(
                "window.scrollTo(0, arguments[0].getBoundingClientRect().top + window.scrollY - 90);", panel);
        return this;
    }
}
