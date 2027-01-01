package com.teamtime.ajan.kesif;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.ajan.Gizlilik;
import com.teamtime.ajan.llm.HttpTasima;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.function.BiConsumer;

/** E2E API istemcisi. Her istekten once hedef adres yeniden dogrulanir; yonlendirme izlenmez. */
public final class Istemci {

    static final ObjectMapper JSON = new ObjectMapper();

    /** @param govdeMetni raporda gosterilecek govde ozeti */
    public record Govde(String icerikTipi, byte[] veri, String govdeMetni) {

        static Govde json(Object nesne) {
            try {
                return ham("application/json", JSON.writeValueAsString(nesne));
            } catch (JsonProcessingException e) {
                throw new IllegalStateException(e);
            }
        }

        static Govde ham(String tip, String metin) {
            return new Govde(tip, metin.getBytes(StandardCharsets.UTF_8), metin);
        }

        static Govde dosya(String alan, String dosyaAdi, byte[] icerik) {
            String sinir = "ajan-sinir-7d1f";
            ByteArrayOutputStream cikti = new ByteArrayOutputStream();
            cikti.writeBytes(("--" + sinir + "\r\nContent-Disposition: form-data; name=\"" + alan + "\"; filename=\""
                    + dosyaAdi + "\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            cikti.writeBytes(icerik);
            cikti.writeBytes(("\r\n--" + sinir + "--\r\n").getBytes(StandardCharsets.UTF_8));
            return new Govde("multipart/form-data; boundary=" + sinir, cikti.toByteArray(),
                    "multipart: " + alan + " (" + icerik.length + " bayt)");
        }
    }

    /** @param durum 0: yanit alinamadi */
    public record Yanit(int durum, String govde, List<String> cerezler) {

        Yanit(int durum, String govde) {
            this(durum, govde, List.of());
        }

        /** Set-Cookie ile verilen cerezin degeri; yoksa bos. */
        String cerez(String ad) {
            return cerezler.stream().filter(c -> c.startsWith(ad + "="))
                    .map(c -> c.substring(ad.length() + 1).split(";", 2)[0])
                    .findFirst().orElse("");
        }

        JsonNode json() {
            try {
                return JSON.readTree(govde == null || govde.isBlank() ? "null" : govde);
            } catch (JsonProcessingException e) {
                return JSON.nullNode();
            }
        }

        boolean basarili() {
            return durum / 100 == 2;
        }
    }

    private final URI apiKoku;
    private final HttpTasima tasima;
    private final Gizlilik gizlilik;
    /** Basarili her yanit (kontrol 6 icin): istek aciklamasi ve kimlik etiketi ile. */
    private BiConsumer<String[], Yanit> gozlemci = (i, y) -> { };

    public Istemci(String apiAdresi, HttpTasima tasima, Gizlilik gizlilik) {
        this.apiKoku = HedefGuvenligi.dogrula(apiAdresi.replaceAll("/+$", ""));
        this.tasima = tasima;
        this.gizlilik = gizlilik;
    }

    void gozlemci(BiConsumer<String[], Yanit> gozlemci) {
        this.gozlemci = gozlemci;
    }

    /** @param yol "/api/..." ile baslar; @param kimlik null: token yok */
    Yanit gonder(String http, String yol, Kullanici kimlik, Govde govde) {
        return gonderToken(http, yol, kimlik == null ? null : kimlik.jeton(),
                kimlik == null ? "yok" : kimlik.etiket(), govde);
    }

    /**
     * Yuk olcumu icin tek GET: yalnizca durum kodu (0: yanit alinamadi). Yanit gozlemcisine verilmez;
     * gozlemci es zamanli cagriya uygun degildir ve yuzlerce ayni yaniti taramanin anlami yoktur.
     * Birden fazla is parcacigindan cagrilabilir.
     */
    int durumKodu(String yol, Kullanici kimlik) {
        HttpRequest istek = HttpRequest.newBuilder(uri(yol)).timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + kimlik.jeton()).GET().build();
        try {
            return tasima.gonder(istek).durum();
        } catch (IOException e) {
            return 0;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 0;
        }
    }

    private Yanit gonderToken(String http, String yol, String jeton, String etiket, Govde govde) {
        URI uri = uri(yol);
        HttpRequest.Builder istek = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20));
        if (jeton != null) {
            istek.header("Authorization", "Bearer " + jeton);
        }
        if (govde != null) {
            istek.header("Content-Type", govde.icerikTipi());
        }
        istek.method(http, govde == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofByteArray(govde.veri()));
        try {
            HttpTasima.Yanit y = tasima.gonder(istek.build());
            Yanit yanit = new Yanit(y.durum(), y.govde() == null ? "" : y.govde(), y.cerezler());
            if (yanit.basarili()) {
                gozlemci.accept(new String[] {http, yol, etiket}, yanit);
            }
            return yanit;
        } catch (IOException e) {
            return new Yanit(0, "yanit alinamadi: " + e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Yanit(0, "kesildi");
        }
    }

    private URI uri(String yol) {
        if (!yol.startsWith("/api/") || yol.contains("..") || yol.contains("://") || yol.contains("@")
                || yol.contains("#") || yol.contains(" ")) {
            throw new IllegalArgumentException("Gecersiz istek yolu: " + yol);
        }
        // apiKoku ".../api" ile biter; yollar kaynaktaki gibi "/api/..." verilir
        String kok = apiKoku.toString().replaceAll("/api$", "");
        URI uri = URI.create(kok + yol);
        HedefGuvenligi.dogrula(uri.toString());
        return uri;
    }

    /** Raporda gosterilecek istek metni (token yazilmaz, gizli alanlar maskelenir). */
    String istekMetni(String http, String yol, Kullanici kimlik, Govde govde) {
        String metin = http + " " + yol + " [kimlik: " + (kimlik == null ? "yok" : kimlik.etiket()) + "]";
        if (govde != null) {
            metin += " " + kisalt(gizlilik.maskele(govde.govdeMetni()), 160);
        }
        return metin;
    }

    String yanitMetni(Yanit y) {
        return y.durum() + " " + kisalt(gizlilik.maskele(y.govde()), 220);
    }

    static String kisalt(String s, int sinir) {
        String tek = s.replaceAll("\\s+", " ").trim();
        return tek.length() <= sinir ? tek : tek.substring(0, sinir) + "... (" + tek.length() + " karakter)";
    }
}
