package com.teamtime.e2e.testler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.remote.RemoteWebDriver;
import org.openqa.selenium.support.ui.WebDriverWait;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.e2e.config.E2eAyarlari;
import com.teamtime.e2e.destek.ApiIstemcisi;
import com.teamtime.e2e.destek.Benzersiz;
import com.teamtime.e2e.destek.HazirKullanici;
import com.teamtime.e2e.destek.HesapHazirlayici;
import com.teamtime.e2e.destek.PerformansRaporu;
import com.teamtime.e2e.destek.TemelE2eTesti;

/**
 * Sayfa yükleme süresi (SRS KG-PRF-01): giriş yapmış kullanıcının ana sayfaları ölçülür. Asıl ölçüm
 * "veri göründü" süresidir: gezinmenin başından, sayfanın API'den gelen içeriği ekranda görünene kadar.
 * Zaman tarayıcının içinde performance.now() ile damgalanır; Selenium'un bekleme aralığı ölçüme girmez.
 * Her sayfa önce bir kez ısınma için açılır, sonra PERF_SAYFA_OLCUM (en az 3, varsayılan 5) ölçümün medyanı
 * PERF_SAYFA_ESIGI_MS (varsayılan 3000) ile karşılaştırılır. Navigation Timing ve ilk içerik süreleri
 * yalnızca bilgi olarak raporlanır. Ölçümler e2e/target/performans/ altına yazılır.
 */
class PerformansTests extends TemelE2eTesti {

    private static final double ESIK_MS = ayar("PERF_SAYFA_ESIGI_MS", 3000);
    private static final int OLCUM = Math.max(3, (int) ayar("PERF_SAYFA_OLCUM", 5));

    private static final int GOREV_SAYISI = 5;

    /**
     * Her belgede sayfanın kendi betiklerinden önce çalışır. İçerik koşulu ilk sağlandığında, o karenin
     * zamanını window.__veriGorunduMs değişkenine yazar.
     */
    private static final String GOZLEMCI = """
            (() => {
              const gorunur = e => e.getClientRects().length > 0 && getComputedStyle(e).visibility !== 'hidden';
              const say = secici => [...document.querySelectorAll(secici)].filter(gorunur).length;
              const yukleniyor = () => say('.ui-loading-state') > 0
                  || [...document.querySelectorAll('.app-empty-state')].some(e => e.textContent.includes('yükleniyor'));
              const kosul = () => location.pathname === '%s' && !yukleniyor() && (%s);
              let bitti = false;
              const denetle = () => {
                if (bitti || !kosul()) return;
                bitti = true;
                gozlemci.disconnect();
                // İlk kare çizimden önce, ikincisi çizildikten sonra çalışır: damga içeriğin ekranda olduğu andır
                requestAnimationFrame(() => requestAnimationFrame(() => { window.__veriGorunduMs = performance.now(); }));
              };
              const gozlemci = new MutationObserver(denetle);
              gozlemci.observe(document, {subtree: true, childList: true, characterData: true, attributes: true});
            })();
            """;

    private static HazirKullanici kullanici;
    private static long projeId;

    @BeforeAll
    static void veriHazirla() {
        ApiIstemcisi api = new ApiIstemcisi();
        kullanici = new HesapHazirlayici().hazirKullaniciOlustur();
        long takimId = api.takimOlustur(kullanici, Benzersiz.ad("E2E Performans Takimi"), "Performans olcumu");
        projeId = api.projeOlustur(kullanici, Benzersiz.ad("E2E Performans Projesi"), "Performans olcumu", takimId);
        // Boş sayfa yanıltıcı derecede hızlı olur: listelerde birkaç kayıt bulunsun
        for (int i = 1; i <= GOREV_SAYISI; i++) {
            api.gorevAta(kullanici, api.gorevOlustur(kullanici, projeId, "Performans gorevi " + i), kullanici);
        }
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Sayfanın verisi eşik süresinde görünür (medyan)")
    @ValueSource(strings = {"/dashboard", "/projects", "/project/{id}", "/teams", "/my-tasks"})
    void sayfaVerisiEsikSuresindeGorunur(String sayfa) throws IOException, InterruptedException {
        String yol = sayfa.replace("{id}", String.valueOf(projeId));
        oturumAc(kullanici);
        gozlemciyiKur(yol, icerikKosulu(sayfa));
        olc(yol); // ısınma: sonuç kullanılmaz

        List<Double> veri = new ArrayList<>();
        List<Double> yukleme = new ArrayList<>();
        List<Double> ilkIcerik = new ArrayList<>();
        for (int i = 0; i < OLCUM; i++) {
            double[] sure = olc(yol);
            veri.add(sure[0]);
            yukleme.add(sure[1]);
            ilkIcerik.add(sure[2]);
        }
        PerformansRaporu.Sayfa sonuc = PerformansRaporu.ekle(sayfa, veri, yukleme, ilkIcerik, ESIK_MS);

        assertTrue(sonuc.veriGorunduMedyanMs() <= ESIK_MS,
                sayfa + " veri göründü medyanı " + sonuc.veriGorunduMedyanMs() + " ms > " + ESIK_MS + " ms");
    }

    /**
     * Sayfanın API'den gelen asıl içeriği ekranda mı (JavaScript ifadesi). Dashboard sayaç kartları veri
     * gelmeden de 0 ile çizildiği için hazırlanan verinin sayıları beklenir.
     */
    private static String icerikKosulu(String sayfa) {
        return switch (sayfa) {
            case "/dashboard" -> """
                    [['Aktif Proje', '1'], ['Toplam Görev', '%d'], ['Takımlar', '1']].every(([ad, deger]) =>
                        [...document.querySelectorAll('.dashboard-v2-status-card')].some(k => gorunur(k)
                            && k.querySelector('.dashboard-v2-status-main-lbl').textContent === ad
                            && k.querySelector('.dashboard-v2-status-main-val').textContent === deger))
                    && say('.dashboard-project-card') > 0""".formatted(GOREV_SAYISI);
            case "/projects" -> "say('.projects-grid .project-card') > 0";
            case "/project/{id}" -> "say('.task-card') >= " + GOREV_SAYISI;
            // Rol rozeti ayrı bir API çağrısıyla gelir; kartın düğmeleri de ona bağlıdır
            case "/teams" -> "say('.team-glass-card') > 0 && say('.team-glass-card .role-badge') === say('.team-glass-card')";
            case "/my-tasks" -> "say('.my-task-card') >= " + GOREV_SAYISI;
            default -> throw new IllegalArgumentException(sayfa);
        };
    }

    /**
     * Gözlemciyi Chrome DevTools komutuyla her yeni belgeye ekler. Selenium'un Augmenter'ı yerine chromedriver'ın
     * HTTP ucu kullanılır: Augmenter, konteynerin dışarıdan erişilemeyen adresine WebSocket açmaya çalışır.
     */
    private void gozlemciyiKur(String yol, String kosul) throws IOException, InterruptedException {
        String govde = new ObjectMapper().writeValueAsString(Map.of(
                "cmd", "Page.addScriptToEvaluateOnNewDocument",
                "params", Map.of("source", GOZLEMCI.formatted(yol, kosul))));
        HttpResponse<String> yanit = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                        URI.create(E2eAyarlari.SELENIUM_URL + "/session/"
                                + ((RemoteWebDriver) surucu).getSessionId() + "/goog/cdp/execute"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(govde))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, yanit.statusCode(), "Gözlemci eklenemedi: " + yanit.body());
    }

    /** Sayfayı baştan yükler; {veri göründü, yükleme (loadEventEnd), ilk içerik (first-contentful-paint)} ms. */
    private double[] olc(String yol) {
        surucu.get(E2eAyarlari.UYGULAMA_URL + yol);
        Object sonuc = new WebDriverWait(surucu, Duration.ofSeconds(30))
                .withMessage(() -> yol + " sayfasının verisi görünmedi")
                .until(d -> ((JavascriptExecutor) d).executeScript("""
                        const g = performance.getEntriesByType('navigation')[0];
                        const p = performance.getEntriesByName('first-contentful-paint')[0];
                        if (!window.__veriGorunduMs || !g || !g.loadEventEnd || !p) return null;
                        return [window.__veriGorunduMs, g.loadEventEnd - g.startTime, p.startTime];
                        """));
        return ((List<?>) sonuc).stream().mapToDouble(s -> ((Number) s).doubleValue()).toArray();
    }

    private static double ayar(String ad, double varsayilan) {
        String deger = System.getenv(ad);
        return deger == null || deger.isBlank() ? varsayilan : Double.parseDouble(deger.trim());
    }
}
