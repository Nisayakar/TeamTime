package com.teamtime.e2e.destek;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.TestExecutionExceptionHandler;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.WebDriver;

/** Test başarısız olunca (tarayıcı kapanmadan önce) ekran görüntüsünü target/screenshots altına kaydeder. */
public class EkranGoruntusuUzantisi implements TestExecutionExceptionHandler {

    @Override
    public void handleTestExecutionException(ExtensionContext baglam, Throwable hata) throws Throwable {
        Object ornek = baglam.getRequiredTestInstance();
        if (ornek instanceof TemelE2eTesti test && test.surucu instanceof TakesScreenshot ekran) {
            try {
                Path klasor = Path.of("target", "screenshots");
                Files.createDirectories(klasor);
                String ad = baglam.getRequiredTestClass().getSimpleName() + "_" + baglam.getRequiredTestMethod().getName();
                Files.write(klasor.resolve(ad + ".png"), ekran.getScreenshotAs(OutputType.BYTES));
            } catch (IOException | RuntimeException e) {
                hata.addSuppressed(e);
            }
        }
        throw hata;
    }
}
