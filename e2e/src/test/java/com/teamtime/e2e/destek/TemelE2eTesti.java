package com.teamtime.e2e.destek;

import java.net.MalformedURLException;
import java.net.URI;
import java.time.Duration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.openqa.selenium.Dimension;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.remote.RemoteWebDriver;

import com.teamtime.e2e.config.E2eAyarlari;

/** Her test kendi tarayıcı oturumunu açar ve kapatır; testler birbirine bağlı değildir. */
@ExtendWith(EkranGoruntusuUzantisi.class)
public abstract class TemelE2eTesti {

    protected WebDriver surucu;
    protected final HesapHazirlayici hesapHazirlayici = new HesapHazirlayici();
    protected final MailpitIstemcisi mailpit = new MailpitIstemcisi();

    @BeforeEach
    void tarayiciyiAc() throws MalformedURLException {
        ChromeOptions secenekler = new ChromeOptions();
        secenekler.addArguments("--no-sandbox", "--disable-dev-shm-usage", "--lang=tr-TR");
        surucu = new RemoteWebDriver(URI.create(E2eAyarlari.SELENIUM_URL).toURL(), secenekler);
        surucu.manage().timeouts().pageLoadTimeout(Duration.ofSeconds(30));
        // Masaüstü yerleşimi (tam gezinme çubuğu) için
        surucu.manage().window().setSize(new Dimension(1920, 1080));
    }

    @AfterEach
    void tarayiciyiKapat() {
        if (surucu != null) {
            surucu.quit();
        }
    }
}
