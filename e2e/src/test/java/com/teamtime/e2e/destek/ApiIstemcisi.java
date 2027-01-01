package com.teamtime.e2e.destek;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.e2e.config.E2eAyarlari;

/**
 * Testlerin ön koşullarını (takım, üyelik, proje, görev vb.) arayüzü kullanmadan hazırlar.
 * Test edilen davranışlar arayüzden yapılır; burası yalnızca veri hazırlar.
 */
public class ApiIstemcisi {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final HttpClient istemci = HttpClient.newHttpClient();

    public HazirKullanici girisYap(TestKullanicisi kullanici) {
        HttpResponse<String> yanit = istek("POST", "/login", null,
                Map.of("email", kullanici.eposta(), "password", kullanici.sifre()));
        // Token gövdede değil oturum çerezinde gelir; veri hazırlığı onu Bearer olarak kullanır
        String token = yanit.headers().allValues("Set-Cookie").stream()
                .filter(cerez -> cerez.startsWith("teamtime_token="))
                .map(cerez -> cerez.substring("teamtime_token=".length(), cerez.indexOf(';')))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Giriş yanıtında oturum çerezi yok"));
        return new HazirKullanici(kullanici, json(yanit).path("id").asLong(), token);
    }

    /** Ortamdaki ilk yöneticiyle API'de giriş yapar (şifre ortam değişkeninden gelir). */
    public HazirKullanici yoneticiGirisiYap() {
        return girisYap(new TestKullanicisi(
                "Sistem", "Yöneticisi",
                E2eAyarlari.YONETICI_KULLANICI_ADI,
                E2eAyarlari.YONETICI_EPOSTA,
                E2eAyarlari.yoneticiSifresi()));
    }

    public long takimOlustur(HazirKullanici sahip, String ad, String aciklama) {
        JsonNode yanit = gonder("POST", "/teams", sahip.jeton(),
                Map.of("name", ad, "description", aciklama, "memberIds", java.util.List.of()));
        return yanit.path("id").asLong();
    }

    /**
     * Kullanıcıyı davet + kabul ile takıma katar (ön koşullar için). rol: MEMBER veya ADMIN;
     * ADMIN için takım sahibi kabulden sonra yükseltir.
     */
    public void uyeEkle(HazirKullanici davetEden, long takimId, HazirKullanici uye, String rol) {
        gonder("POST", "/team-invitations/team/" + takimId, davetEden.jeton(), Map.of("invitedUserId", uye.id()));
        long davetId = -1;
        for (JsonNode davet : gonder("GET", "/team-invitations", uye.jeton(), null)) {
            if (davet.path("teamId").asLong() == takimId) {
                davetId = davet.path("invitationId").asLong();
            }
        }
        gonder("POST", "/team-invitations/" + davetId + "/accept", uye.jeton(), null);
        if ("ADMIN".equals(rol)) {
            gonder("PUT", "/teams/" + takimId + "/members/" + uye.id() + "/admin", davetEden.jeton(), null);
        }
    }

    /** Kişisel proje için takimId null verilir. Tarihler yyyy-MM-dd. */
    public long projeOlustur(HazirKullanici sahip, String ad, String aciklama, Long takimId) {
        Map<String, Object> govde = new LinkedHashMap<>();
        govde.put("projectName", ad);
        govde.put("description", aciklama);
        govde.put("teamId", takimId);
        govde.put("startDate", "2030-01-01");
        govde.put("endDate", "2030-12-31");
        gonder("POST", "/projects", sahip.jeton(), govde);
        // Oluşturma yanıtı düz metin olduğu için kimlik listeden okunur
        for (JsonNode proje : gonder("GET", "/projects", sahip.jeton(), null)) {
            if (ad.equals(proje.path("projectName").asText())) {
                return proje.path("id").asLong();
            }
        }
        throw new AssertionError("Hazırlanan proje listede bulunamadı: " + ad);
    }

    public long gorevOlustur(HazirKullanici kullanici, long projeId, String baslik) {
        JsonNode yanit = gonder("POST", "/tasks/" + projeId, kullanici.jeton(),
                Map.of("title", baslik, "description", "Hazirlanan gorev", "status", "BEKLIYOR", "priority", "MEDIUM"));
        return yanit.path("id").asLong();
    }

    public void gorevAta(HazirKullanici yonetici, long gorevId, HazirKullanici atanan) {
        gonder("PUT", "/tasks/" + gorevId + "/assignee", yonetici.jeton(), Map.of("userId", atanan.id()));
    }

    private JsonNode gonder(String yontem, String yol, String jeton, Object govde) {
        return json(istek(yontem, yol, jeton, govde));
    }

    private JsonNode json(HttpResponse<String> yanit) {
        String metin = yanit.body();
        if (metin == null || metin.isBlank() || !(metin.trim().startsWith("{") || metin.trim().startsWith("["))) {
            return JSON.createObjectNode();
        }
        try {
            return JSON.readTree(metin);
        } catch (IOException e) {
            throw new AssertionError("Yanıt okunamadı: " + e.getMessage(), e);
        }
    }

    private HttpResponse<String> istek(String yontem, String yol, String jeton, Object govde) {
        try {
            HttpRequest.Builder istek = HttpRequest.newBuilder(URI.create(E2eAyarlari.API_URL + yol))
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/json");
            if (jeton != null) {
                istek.header("Authorization", "Bearer " + jeton);
            }
            HttpRequest.BodyPublisher icerik = govde == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(govde));
            HttpResponse<String> yanit = istemci.send(istek.method(yontem, icerik).build(),
                    HttpResponse.BodyHandlers.ofString());
            if (yanit.statusCode() / 100 != 2) {
                throw new AssertionError("Veri hazırlanamadı: " + yontem + " " + yol + " -> "
                        + yanit.statusCode() + " " + yanit.body());
            }
            return yanit;
        } catch (IOException e) {
            throw new AssertionError("Veri hazırlanamadı: " + yontem + " " + yol + " -> " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }
}
