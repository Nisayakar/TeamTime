package com.teamtime.e2e.sayfalar;

import java.time.Duration;

import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import com.teamtime.e2e.config.E2eAyarlari;

/** Tüm sayfa nesnelerinin ortak yardımcıları. */
public abstract class TemelSayfa {

    protected final WebDriver surucu;
    protected final WebDriverWait bekle;

    protected TemelSayfa(WebDriver surucu) {
        this.surucu = surucu;
        this.bekle = new WebDriverWait(surucu, Duration.ofSeconds(30)); // GitHub sunucuları yerel makineden yavaş
    }

    protected static String adres(String yol) {
        return E2eAyarlari.UYGULAMA_URL + yol;
    }

    protected WebElement gorunen(By konum) {
        return bekle.until(ExpectedConditions.visibilityOfElementLocated(konum));
    }

    protected void yaz(By konum, String metin) {
        WebElement alan = gorunen(konum);
        alan.clear();
        alan.sendKeys(metin);
    }

    protected void tikla(By konum) {
        bekle.until(ExpectedConditions.elementToBeClickable(konum)).click();
    }

    public String yol() {
        return java.net.URI.create(surucu.getCurrentUrl()).getPath();
    }

    public void yolunBeklenmesi(String beklenenYol) {
        bekle.until(d -> beklenenYol.equals(java.net.URI.create(d.getCurrentUrl()).getPath()));
    }

    /**
     * Tarayıcının oturumu açık mı? Token HttpOnly çerezde olduğu için JavaScript'ten okunamaz;
     * cevabı sunucu verir (/api/profile: 200 açık, 401 kapalı).
     */
    public boolean oturumAcikMi() {
        Object durum = ((JavascriptExecutor) surucu).executeAsyncScript(
                "const bitti = arguments[arguments.length - 1];"
                        + "fetch('/api/profile', { credentials: 'include' })"
                        + ".then(r => bitti(r.status)).catch(() => bitti(0));");
        long kod = ((Number) durum).longValue();
        if (kod != 200 && kod != 401) {
            throw new AssertionError("Oturum durumu okunamadı: /api/profile -> " + kod);
        }
        return kod == 200;
    }

    /**
     * Tarayıcıdaki oturumu siler. Oturum çerezi Path=/api olduğu için WebDriver onu yalnızca /api altındaki
     * bir sayfadayken görüp silebilir.
     */
    public static void oturumuTemizle(WebDriver surucu) {
        surucu.get(adres("/api/users/username-availability?username=temizlik"));
        surucu.manage().deleteAllCookies();
        surucu.get(adres("/login"));
        ((JavascriptExecutor) surucu).executeScript("window.localStorage.clear();");
    }

    // ---- ortak yardımcılar ----

    /** Bildirim (toast) veya satır içi geri bildirimde (role=status/alert) metnin görünmesini bekler. */
    public String bildirimBekle(String metin) {
        By konum = By.xpath("//*[(@role='status' or @role='alert') and contains(normalize-space(), "
                + alintila(metin) + ")]");
        return gorunen(konum).getText().trim();
    }

    /** Bildirim verilen süre içinde görünürse true döndürür; görünmezse hata fırlatmaz. */
    public boolean bildirimGorunduMu(String metin, int saniye) {
        try {
            new WebDriverWait(surucu, Duration.ofSeconds(saniye)).until(ExpectedConditions.visibilityOfElementLocated(
                    By.xpath("//*[(@role='status' or @role='alert') and contains(normalize-space(), " + alintila(metin) + ")]")));
            return true;
        } catch (org.openqa.selenium.TimeoutException e) {
            return false;
        }
    }

    protected void metninGorunmesiniBekle(String metin) {
        gorunen(By.xpath("//*[contains(normalize-space(text()), " + alintila(metin) + ")]"));
    }

    protected boolean gorunuyorMu(By konum) {
        return !surucu.findElements(konum).isEmpty() && surucu.findElements(konum).get(0).isDisplayed();
    }

    /** React'in kontrollü tarih alanına değer yazar (yerel ayardan bağımsız, yyyy-MM-dd). */
    protected void tarihGir(By konum, String yyyyAyGun) {
        WebElement alan = gorunen(konum);
        ((JavascriptExecutor) surucu).executeScript(
                "const s = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set;"
                        + "s.call(arguments[0], arguments[1]);"
                        + "arguments[0].dispatchEvent(new Event('input', { bubbles: true }));"
                        + "arguments[0].dispatchEvent(new Event('change', { bubbles: true }));",
                alan, yyyyAyGun);
    }

    protected void secimYap(By konum, String gorunenMetin) {
        new Select(gorunen(konum)).selectByVisibleText(gorunenMetin);
    }

    /**
     * Olumsuz kontroller ("buton görünmüyor") için: sayfa içeriği bir süre değişmeyene kadar bekler,
     * böylece rol/yetki bilgisi geç yüklendiği için butonun henüz çıkmamış olması yanlış geçmeye yol açmaz.
     */
    public void yuklenmeninBitmesiniBekle() {
        String[] onceki = {null};
        long[] degisim = {System.nanoTime()};
        new WebDriverWait(surucu, Duration.ofSeconds(20)).pollingEvery(Duration.ofMillis(250)).until(d -> {
            String simdiki = (String) ((JavascriptExecutor) d).executeScript("return document.body.innerText;");
            if (!simdiki.equals(onceki[0])) {
                onceki[0] = simdiki;
                degisim[0] = System.nanoTime();
                return false;
            }
            return System.nanoTime() - degisim[0] > 1_500_000_000L;
        });
    }

    /** Onay penceresinde (ConfirmModal) ikinci, yani onaylayan düğmeye basar. */
    protected void onayPenceresiniOnayla() {
        tikla(By.xpath("//div[@role='dialog']//div[contains(@class,'confirm-modal-actions')]/button[2]"));
    }

    /** Adres çubuğundan açılan sayfa erişim engeli nedeniyle yönlendirilince, varılan yolu döndürür. */
    public String erisimEngeliYolunuBekle() {
        return bekle.until(d -> {
            String yol = java.net.URI.create(d.getCurrentUrl()).getPath();
            return ("/forbidden".equals(yol) || "/not-found".equals(yol)) ? yol : null;
        });
    }

    protected static String alintila(String metin) {
        if (!metin.contains("'")) {
            return "'" + metin + "'";
        }
        return "concat('" + metin.replace("'", "', \"'\", '") + "')";
    }
}
