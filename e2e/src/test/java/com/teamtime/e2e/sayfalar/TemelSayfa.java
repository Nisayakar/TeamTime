package com.teamtime.e2e.sayfalar;

import java.time.Duration;

import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import com.teamtime.e2e.config.E2eAyarlari;

/** Tüm sayfa nesnelerinin ortak yardımcıları. */
public abstract class TemelSayfa {

    protected final WebDriver surucu;
    protected final WebDriverWait bekle;

    protected TemelSayfa(WebDriver surucu) {
        this.surucu = surucu;
        this.bekle = new WebDriverWait(surucu, Duration.ofSeconds(15));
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

    /** Tarayıcıda oturum anahtarı kalıp kalmadığını (uygulamanın oturum bilgisi) döndürür. */
    public boolean oturumAnahtariVarMi() {
        Object sonuc = ((JavascriptExecutor) surucu).executeScript(
                "return Object.keys(window.localStorage).some(k => /token/i.test(k));");
        return Boolean.TRUE.equals(sonuc);
    }
}
