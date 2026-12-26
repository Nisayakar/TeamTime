package com.teamtime.ajan.llm;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.function.Consumer;

/**
 * Gecici hatalarda (5xx, ag hatasi) artan beklemeyle yeniden dener. 429 (kota) yeniden denenmez: her deneme
 * kotadan duser, sonraki modele gecmek daha hizlidir.
 */
final class TekrarliIstek {

    static final int DENEME = 3;

    private TekrarliIstek() {
    }

    static HttpTasima.Yanit gonder(HttpTasima tasima, HttpRequest istek, Consumer<Duration> bekle)
            throws LlmSaglayici.LlmHatasi {
        String sonHata = "";
        for (int deneme = 1; deneme <= DENEME; deneme++) {
            try {
                HttpTasima.Yanit yanit = tasima.gonder(istek);
                if (yanit.durum() == 200) {
                    return yanit;
                }
                sonHata = "HTTP " + yanit.durum();
                if (yanit.durum() < 500) {
                    break;
                }
            } catch (HttpTimeoutException e) {
                // Zaman asimi pahalidir: yeniden denenmez, sonraki saglayiciya gecilir
                sonHata = "zaman asimi";
                break;
            } catch (IOException e) {
                sonHata = e.getClass().getSimpleName();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new LlmSaglayici.LlmHatasi("kesildi");
            }
            if (deneme < DENEME) {
                bekle.accept(Duration.ofSeconds(5L * deneme * deneme));
            }
        }
        throw new LlmSaglayici.LlmHatasi(sonHata);
    }

    static void uyu(Duration sure) {
        try {
            Thread.sleep(sure);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
