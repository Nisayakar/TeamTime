package com.teamtime.e2e.destek;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.e2e.config.E2eAyarlari;

/** Mailpit API'sinden doğrulama kodunu okur. */
public class MailpitIstemcisi {

    private static final Pattern ALTI_HANELI_KOD = Pattern.compile("(?<!\\d)(\\d{6})(?!\\d)");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final HttpClient istemci = HttpClient.newHttpClient();

    /** Adrese gelen ilk e-postadaki 6 haneli kodu döndürür; gelmezse süre dolunca hata verir. */
    public String dogrulamaKoduBekle(String eposta, Duration sure) {
        long bitis = System.nanoTime() + sure.toNanos();
        String sonHata = "e-posta henüz gelmedi";
        while (System.nanoTime() < bitis) {
            try {
                String kimlik = ilkMesajKimligi(eposta);
                if (kimlik != null) {
                    String metin = JSON.readTree(al("/api/v1/message/" + kimlik)).path("Text").asText();
                    Matcher eslesme = ALTI_HANELI_KOD.matcher(metin);
                    if (eslesme.find()) {
                        return eslesme.group(1);
                    }
                    sonHata = "e-postada 6 haneli kod yok";
                }
            } catch (IOException e) {
                sonHata = e.getMessage();
            }
            bekle();
        }
        throw new AssertionError(eposta + " adresine doğrulama e-postası gelmedi (" + sonHata + ")");
    }

    private String ilkMesajKimligi(String eposta) throws IOException {
        String sorgu = URLEncoder.encode("to:" + eposta, StandardCharsets.UTF_8);
        JsonNode mesajlar = JSON.readTree(al("/api/v1/search?query=" + sorgu)).path("messages");
        return mesajlar.isEmpty() ? null : mesajlar.get(0).path("ID").asText();
    }

    private String al(String yol) throws IOException {
        HttpRequest istek = HttpRequest.newBuilder(URI.create(E2eAyarlari.MAILPIT_URL + yol))
                .timeout(Duration.ofSeconds(5)).GET().build();
        try {
            HttpResponse<String> yanit = istemci.send(istek, HttpResponse.BodyHandlers.ofString());
            if (yanit.statusCode() != 200) {
                throw new IOException("Mailpit " + yol + " -> " + yanit.statusCode());
            }
            return yanit.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }

    private static void bekle() {
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
