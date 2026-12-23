package com.teamtime.e2e.destek;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.e2e.config.E2eAyarlari;

/**
 * Giriş senaryolarının ön koşulu olan kayıtlı kullanıcıyı arayüzü kullanmadan, API ile oluşturur.
 * Kayıt akışının kendisi arayüz üzerinden KimlikTests'nde sınanır.
 */
public class HesapHazirlayici {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final HttpClient istemci = HttpClient.newHttpClient();
    private final MailpitIstemcisi mailpit = new MailpitIstemcisi();
    private final ApiIstemcisi api = new ApiIstemcisi();

    /** Kayıtlı kullanıcıyı oluşturur ve API'de giriş yaparak kimliğini ve oturum anahtarını alır. */
    public HazirKullanici hazirKullaniciOlustur() {
        return api.girisYap(kayitliKullaniciOlustur());
    }

    public TestKullanicisi kayitliKullaniciOlustur() {
        TestKullanicisi kullanici = TestKullanicisi.yeni();
        gonder("/auth/register/request-code", Map.of(
                "firstName", kullanici.ad(),
                "lastName", kullanici.soyad(),
                "username", kullanici.kullaniciAdi(),
                "email", kullanici.eposta(),
                "password", kullanici.sifre()));
        String kod = mailpit.dogrulamaKoduBekle(kullanici.eposta(), Duration.ofSeconds(20));
        gonder("/auth/register/verify", Map.of("email", kullanici.eposta(), "code", kod));
        return kullanici;
    }

    private void gonder(String yol, Map<String, String> govde) {
        try {
            HttpRequest istek = HttpRequest.newBuilder(URI.create(E2eAyarlari.API_URL + yol))
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(govde)))
                    .build();
            HttpResponse<String> yanit = istemci.send(istek, HttpResponse.BodyHandlers.ofString());
            if (yanit.statusCode() / 100 != 2) {
                throw new AssertionError("Kullanıcı hazırlanamadı: " + yol + " -> " + yanit.statusCode());
            }
        } catch (IOException e) {
            throw new AssertionError("Kullanıcı hazırlanamadı: " + yol + " -> " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }
}
