package com.teamtime.e2e.sayfalar;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/** Kayıt sayfasının e-posta doğrulama adımı. */
public class DogrulamaSayfasi extends TemelSayfa {

    private static final By KOD = By.id("verification-code");
    private static final By DOGRULA_DUGMESI =
            By.xpath("//form//button[@type='submit' and contains(normalize-space(), 'Doğrula')]");
    private static final By BASARI = By.cssSelector("[role='status'].message-success");

    public DogrulamaSayfasi(WebDriver surucu) {
        super(surucu);
    }

    public DogrulamaSayfasi gorunmesiniBekle() {
        gorunen(KOD);
        return this;
    }

    /** Kodu girer, doğrular ve uygulamanın giriş sayfasına yönlendirmesini bekler. */
    public GirisSayfasi kodlaDogrula(String kod) {
        yaz(KOD, kod);
        tikla(DOGRULA_DUGMESI);
        gorunen(BASARI);
        yolunBeklenmesi("/login");
        return new GirisSayfasi(surucu).gorunmesiniBekle();
    }
}
