package com.teamtime.ajan.llm;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.Map;
import java.util.function.Consumer;

public final class OllamaSaglayici implements LlmSaglayici {

    public static final String VARSAYILAN_ADRES = "http://localhost:11434";
    public static final String VARSAYILAN_MODEL = "llama3.2";

    private final String adres;
    private final String model;
    private final HttpTasima tasima;
    private final Consumer<Duration> bekle;
    private final ObjectMapper json = new ObjectMapper();

    public OllamaSaglayici(String adres, String model, HttpTasima tasima, Consumer<Duration> bekle) {
        this.adres = adres.replaceAll("/+$", "");
        this.model = model;
        this.tasima = tasima;
        this.bekle = bekle;
    }

    @Override
    public String ad() {
        return "Ollama (" + model + ")";
    }

    @Override
    public String sor(String istem) throws LlmHatasi {
        return sor(null, istem);
    }

    @Override
    public String sor(String sistem, String istem) throws LlmHatasi {
        try {
            HttpRequest istek = HttpRequest.newBuilder(URI.create(adres + "/api/generate"))
                    .timeout(Duration.ofMinutes(5))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of(
                            "model", model, "system", sistem == null ? "" : sistem, "prompt", istem,
                            "stream", false, "format", "json"))))
                    .build();
            // Sunucu yoksa bekleyip durmamak icin once kisa bir yoklama yapilir
            HttpRequest yoklama = HttpRequest.newBuilder(URI.create(adres + "/api/tags"))
                    .timeout(Duration.ofSeconds(5)).GET().build();
            if (tasima.gonder(yoklama).durum() != 200) {
                throw new LlmHatasi("sunucu yanit vermiyor");
            }
            String metin = json.readTree(TekrarliIstek.gonder(tasima, istek, bekle).govde()).path("response").asText("");
            if (metin.isEmpty()) {
                throw new LlmHatasi("bos yanit");
            }
            return metin;
        } catch (IOException | IllegalArgumentException e) {
            throw new LlmHatasi("sunucuya ulasilamadi");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmHatasi("kesildi");
        }
    }
}
