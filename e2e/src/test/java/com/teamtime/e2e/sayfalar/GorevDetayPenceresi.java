package com.teamtime.e2e.sayfalar;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/** Görev detay penceresi: yorumlar. */
public class GorevDetayPenceresi extends TemelSayfa {

    private static final By YORUM_ALANI = By.cssSelector("div[role='dialog'] input[placeholder='Bir yorum yazın...']");
    private static final By GONDER = By.xpath("//div[@role='dialog']//button[@type='submit' and normalize-space()='Gönder']");

    public GorevDetayPenceresi(WebDriver surucu) {
        super(surucu);
    }

    public GorevDetayPenceresi gorunmesiniBekle(String baslik) {
        gorunen(By.xpath("//div[@role='dialog']//h2[normalize-space()=" + alintila(baslik) + "]"));
        return this;
    }

    public GorevDetayPenceresi yorumEkle(String metin) {
        yaz(YORUM_ALANI, metin);
        tikla(GONDER);
        return this;
    }

    public boolean yorumGorunuyorMu(String metin) {
        return !surucu.findElements(By.xpath("//div[@role='dialog']//p[normalize-space()=" + alintila(metin) + "]")).isEmpty();
    }

    public void yorumGorunmesiniBekle(String metin) {
        gorunen(By.xpath("//div[@role='dialog']//div[contains(@class,'comment-item')]//p[normalize-space()=" + alintila(metin) + "]"));
    }

    public String yorumYazari(String metin) {
        return gorunen(By.xpath("//div[@role='dialog']//div[contains(@class,'comment-item')][.//p[normalize-space()="
                + alintila(metin) + "]]/div[1]/span[1]")).getText().trim();
    }
}
