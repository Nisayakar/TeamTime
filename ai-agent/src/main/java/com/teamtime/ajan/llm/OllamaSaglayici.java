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

    /** Test uretimi istemi (daraltilmis) ve yaniti sigar; 6 GB GPU'da modelin bir kismi RAM'e tasar. */
    public static final int VARSAYILAN_PENCERE = 16_384;
    /** ci.sh'nin uretim adimi siniri (420 sn) altinda kalir. */
    public static final Duration VARSAYILAN_SURE = Duration.ofMinutes(5);

    /** Pencerede yanita ayrilan en az simge. */
    private static final int YANIT_PAYI = 4_096;
    /** Kotumser tahmin: qwen2.5-coder'da Java agirlikli istemde yaklasik 4 karakter/simge olculdu. */
    private static final int SIMGE_BASI_KARAKTER = 3;

    private final int pencere;
    private final Duration zamanAsimi;
    private final String adres;
    private final String model;
    private final HttpTasima tasima;
    private final Consumer<Duration> bekle;
    private final ObjectMapper json = new ObjectMapper();

    public OllamaSaglayici(String adres, String model, HttpTasima tasima, Consumer<Duration> bekle) {
        this(adres, model, tasima, bekle, VARSAYILAN_PENCERE, VARSAYILAN_SURE);
    }

    public OllamaSaglayici(String adres, String model, HttpTasima tasima, Consumer<Duration> bekle, int pencere,
                           Duration zamanAsimi) {
        this.pencere = pencere;
        this.zamanAsimi = zamanAsimi;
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
    public int istemSiniri() {
        return Math.max(0, pencere - YANIT_PAYI) * SIMGE_BASI_KARAKTER;
    }

    @Override
    public String sor(String istem) throws LlmHatasi {
        return sor(null, istem);
    }

    @Override
    public String sor(String sistem, String istem) throws LlmHatasi {
        try {
            // Sunucu yoksa bekleyip durmamak icin once kisa bir yoklama yapilir
            HttpRequest yoklama = HttpRequest.newBuilder(URI.create(adres + "/api/tags"))
                    .timeout(Duration.ofSeconds(5)).GET().build();
            if (tasima.gonder(yoklama).durum() != 200) {
                throw new LlmHatasi("sunucu yanit vermiyor");
            }
            // Pencereyi asan istemi Ollama hata vermeden kirpar; hic gonderilmez
            int uzunluk = istem.length() + (sistem == null ? 0 : sistem.length());
            if (uzunluk > istemSiniri()) {
                throw new LlmHatasi("istem baglam penceresine sigmiyor (" + uzunluk + " karakter, sinir "
                        + istemSiniri() + "; OLLAMA_NUM_CTX=" + pencere + ")");
            }
            // num_predict: yanit pencereyi asmasin ve donguye giren model zaman asimina kadar uretmesin
            Map<String, Object> secenekler = Map.of("num_ctx", pencere,
                    "num_predict", Math.min(YANIT_PAYI, pencere - uzunluk / SIMGE_BASI_KARAKTER), "temperature", 0.2);
            HttpRequest istek = HttpRequest.newBuilder(URI.create(adres + "/api/generate"))
                    .timeout(zamanAsimi)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of(
                            "model", model, "system", sistem == null ? "" : sistem, "prompt", istem,
                            "stream", false, "format", "json", "options", secenekler))))
                    .build();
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
