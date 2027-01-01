package com.teamtime.ajan.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class GeminiSaglayici implements LlmSaglayici {

    /** ai.google.dev fiyat sayfasi ve ListModels ile 2026-12-26'da dogrulandi: kararli, ucretsiz katmanda. */
    public static final String VARSAYILAN_MODEL = "gemini-3.8-flash";

    /** Varsayilan model yogunsa (503) denenir; GEMINI_MODEL verilmisse kullanilmaz. Ayni tarihte dogrulandi. */
    public static final String YEDEK_MODEL = "gemini-3.6-flash";

    /** Ikisi de basarisizsa denenir (kotasi daha genis). ai.google.dev fiyat sayfasinda ucretsiz katmanda ve
     * ListModels'ta mevcut: 2026-12-26. */
    public static final String HAFIF_MODEL = "gemini-3.5-flash-lite";

    private final String anahtar;
    private final String model;
    private final HttpTasima tasima;
    private final Consumer<Duration> bekle;
    private final Supplier<Duration> zamanAsimi;
    private final ObjectMapper json = new ObjectMapper();

    public GeminiSaglayici(String anahtar, String model, HttpTasima tasima, Consumer<Duration> bekle) {
        this(anahtar, model, tasima, bekle, Duration.ofSeconds(60));
    }

    public GeminiSaglayici(String anahtar, String model, HttpTasima tasima, Consumer<Duration> bekle,
                           Duration zamanAsimi) {
        this(anahtar, model, tasima, bekle, () -> zamanAsimi);
    }

    /** @param zamanAsimi her istekten once sorulur; sifir ise istek atilmaz (sure butcesi doldu) */
    public GeminiSaglayici(String anahtar, String model, HttpTasima tasima, Consumer<Duration> bekle,
                           Supplier<Duration> zamanAsimi) {
        this.zamanAsimi = zamanAsimi;
        this.anahtar = anahtar.trim();
        this.model = model;
        this.tasima = tasima;
        this.bekle = bekle;
    }

    @Override
    public String ad() {
        return "Gemini (" + model + ")";
    }

    @Override
    public String sor(String istem) throws LlmHatasi {
        return sor(null, istem);
    }

    @Override
    public String sor(String sistem, String istem) throws LlmHatasi {
        if (!model.matches("[A-Za-z0-9._-]+")) {
            throw new LlmHatasi("gecersiz model adi");
        }
        Duration sure = zamanAsimi.get();
        if (sure.isZero() || sure.isNegative()) {
            throw new LlmHatasi("sure siniri: istek atilmadi");
        }
        try {
            Map<String, Object> uretim = new HashMap<>(Map.of("responseMimeType", "application/json",
                    "temperature", 0.2));
            if (model.startsWith("gemini-3")) {
                // Kisa yorum isi: uzun "dusunme" zaman asimina yol aciyor
                uretim.put("thinkingConfig", Map.of("thinkingLevel", "low"));
            }
            Map<String, Object> istekGovdesi = new HashMap<>(Map.of(
                    "contents", List.of(Map.of("parts", List.of(Map.of("text", istem)))),
                    "generationConfig", uretim));
            if (sistem != null) {
                istekGovdesi.put("systemInstruction", Map.of("parts", List.of(Map.of("text", sistem))));
            }
            String govde = json.writeValueAsString(istekGovdesi);
            HttpRequest istek;
            try {
                // Anahtar URL'ye konmaz; yalnizca baslikta gider
                istek = HttpRequest.newBuilder(URI.create(
                                "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent"))
                        .timeout(sure)
                        .header("Content-Type", "application/json")
                        .header("x-goog-api-key", anahtar)
                        .POST(HttpRequest.BodyPublishers.ofString(govde))
                        .build();
            } catch (IllegalArgumentException e) {
                // JDK'nin mesaji baslik degerini icerebilir; aktarilmaz
                throw new LlmHatasi("GEMINI_API_KEY gecersiz karakter iceriyor");
            }
            JsonNode kok = json.readTree(TekrarliIstek.gonder(tasima, istek, bekle).govde());
            StringBuilder metin = new StringBuilder();
            kok.path("candidates").path(0).path("content").path("parts")
                    .forEach(p -> metin.append(p.path("text").asText("")));
            if (metin.isEmpty()) {
                throw new LlmHatasi("bos yanit");
            }
            return metin.toString();
        } catch (IOException e) {
            throw new LlmHatasi("yanit okunamadi");
        }
    }
}
