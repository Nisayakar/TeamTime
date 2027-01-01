package com.teamtime.ajan.kesif;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.teamtime.ajan.llm.HttpTasima;

/** Test hesaplarini ve kaynaklarini yalnizca API ile olusturur; dogrulama kodu E2E Mailpit'inden okunur. */
final class OrtamKurucu {

    static final class KurulumHatasi extends RuntimeException {
        KurulumHatasi(String mesaj) {
            super(mesaj);
        }
    }

    private static final String OTURUM_CEREZI = "teamtime_token";

    static final byte[] PNG = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 0x49, 0x48, 0x44, 0x52};
    private static final Pattern KOD = Pattern.compile("(?<!\\d)(\\d{6})(?!\\d)");

    /** Bir kullanicinin sahip oldugu kaynaklar. */
    record Kaynaklar(Kullanici sahip, long takim, long proje, long takimProjesi, long gorev, long takimGorevi,
                     long yorum, long ek, long davet, long bildirim) {
    }

    private final Istemci api;
    private final URI mailpit;
    private final HttpTasima tasima;
    private final SecureRandom rastgele = new SecureRandom();
    private final Duration postaBekleme;

    OrtamKurucu(Istemci api, String mailpitAdresi, HttpTasima tasima, Duration postaBekleme) {
        this.api = api;
        this.mailpit = HedefGuvenligi.dogrula(mailpitAdresi.replaceAll("/+$", ""));
        this.tasima = tasima;
        this.postaBekleme = postaBekleme;
    }

    String benzersiz() {
        byte[] b = new byte[5];
        rastgele.nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    Kullanici kullanici(String etiket) {
        String ek = benzersiz();
        String eposta = "ajan-" + ek + "@ornek.test";
        String sifre = "Ajan!" + benzersiz();
        String ad = "ajan_" + ek;
        bekle2xx("POST", "/api/auth/register/request-code", null, Istemci.Govde.json(Map.of(
                "firstName", "Ajan", "lastName", etiket, "username", ad, "email", eposta, "password", sifre)));
        bekle2xx("POST", "/api/auth/register/verify", null,
                Istemci.Govde.json(Map.of("email", eposta, "code", dogrulamaKodu(eposta))));
        return giris(etiket, eposta, sifre, ad);
    }

    Kullanici giris(String etiket, String eposta, String sifre, String kullaniciAdi) {
        Istemci.Yanit y = bekle2xx("POST", "/api/login", null,
                Istemci.Govde.json(Map.of("email", eposta, "password", sifre)));
        // Token yalnizca oturum cereziyle gelir; ajan onu Bearer basligiyla kullanir (CSRF'den muaf)
        String jeton = y.cerez(OTURUM_CEREZI);
        if (jeton.isEmpty()) {
            throw new KurulumHatasi("Giris yanitinda oturum cerezi yok (" + etiket + ")");
        }
        return new Kullanici(etiket, y.json().path("id").asLong(), eposta, sifre, kullaniciAdi, jeton);
    }

    /** Takim, kisisel ve takim projesi, gorevler, yorum, ek, davet ve bildirim olusturur. */
    Kaynaklar kaynaklar(Kullanici sahip, Kullanici davetli, Kullanici davetEden) {
        long takim = takim(sahip, "Takim " + benzersiz(), List.of());
        long proje = proje(sahip, null);
        long takimProjesi = proje(sahip, takim);
        long gorev = gorev(sahip, proje);
        long takimGorevi = gorev(sahip, takimProjesi);
        long yorum = bekle2xx("POST", "/api/tasks/" + takimGorevi + "/comments", sahip,
                Istemci.Govde.json(Map.of("content", "Ajan yorumu"))).json().path("id").asLong();
        long ek = bekle2xx("POST", "/api/tasks/" + takimGorevi + "/attachments", sahip,
                Istemci.Govde.dosya("file", "ajan.png", PNG)).json().path("id").asLong();
        bekle2xx("POST", "/api/team-invitations/team/" + takim, sahip,
                Istemci.Govde.json(Map.of("invitedUserId", davetli.id())));
        long davet = bekle2xx("GET", "/api/team-invitations/team/" + takim, sahip, null).json()
                .path(0).path("invitationId").asLong();
        // Sahibin bildirimi olsun diye baska bir kullanici onu takimina davet eder
        long digerTakim = takim(davetEden, "Davet " + benzersiz(), List.of());
        bekle2xx("POST", "/api/team-invitations/team/" + digerTakim, davetEden,
                Istemci.Govde.json(Map.of("invitedUserId", sahip.id())));
        JsonNode bildirimler = bekle2xx("GET", "/api/notifications", sahip, null).json();
        long bildirim = ilkKimlik(bildirimler);
        Kaynaklar k = new Kaynaklar(sahip, takim, proje, takimProjesi, gorev, takimGorevi, yorum, ek, davet, bildirim);
        if (List.of(takim, proje, takimProjesi, gorev, takimGorevi, yorum, ek, davet, bildirim).contains(0L)) {
            throw new KurulumHatasi("Kaynak kimlikleri okunamadi: " + k);
        }
        return k;
    }

    /** Uyelik yalnizca davet ve davetlinin kendi kabuluyle olusur. */
    void takimaKat(Kullanici davetEden, long takim, Kullanici davetli) {
        bekle2xx("POST", "/api/team-invitations/team/" + takim, davetEden,
                Istemci.Govde.json(Map.of("invitedUserId", davetli.id())));
        for (JsonNode davet : bekle2xx("GET", "/api/team-invitations", davetli, null).json()) {
            if (davet.path("teamId").asLong() == takim) {
                bekle2xx("POST", "/api/team-invitations/" + davet.path("invitationId").asLong() + "/accept",
                        davetli, null);
                return;
            }
        }
        throw new KurulumHatasi("Takim daveti davetlinin listesinde yok: " + takim);
    }

    /** Sayfali yanitta ilk dizinin ilk ogesinin kimligi. */
    private static long ilkKimlik(JsonNode n) {
        if (n.isArray()) {
            return n.path(0).path("id").asLong();
        }
        for (JsonNode alan : n) {
            if (alan.isArray()) {
                return alan.path(0).path("id").asLong();
            }
        }
        return 0;
    }

    private long takim(Kullanici sahip, String ad, List<Long> uyeler) {
        return bekle2xx("POST", "/api/teams", sahip, Istemci.Govde.json(
                Map.of("name", ad, "description", "Ajan takimi", "memberIds", uyeler))).json().path("id").asLong();
    }

    private long proje(Kullanici sahip, Long takimId) {
        String ad = "Proje " + benzersiz();
        Map<String, Object> govde = new LinkedHashMap<>();
        govde.put("projectName", ad);
        govde.put("description", "Ajan projesi");
        govde.put("teamId", takimId);
        govde.put("startDate", "2030-01-01");
        govde.put("endDate", "2030-12-31");
        bekle2xx("POST", "/api/projects", sahip, Istemci.Govde.json(govde));
        for (JsonNode p : bekle2xx("GET", "/api/projects", sahip, null).json()) {
            if (ad.equals(p.path("projectName").asText())) {
                return p.path("id").asLong();
            }
        }
        throw new KurulumHatasi("Olusturulan proje listede yok");
    }

    private long gorev(Kullanici sahip, long proje) {
        return bekle2xx("POST", "/api/tasks/" + proje, sahip, Istemci.Govde.json(Map.of(
                "title", "Gorev " + benzersiz(), "description", "Ajan gorevi", "status", "BEKLIYOR",
                "priority", "MEDIUM"))).json().path("id").asLong();
    }

    private Istemci.Yanit bekle2xx(String http, String yol, Kullanici kimlik, Istemci.Govde govde) {
        Istemci.Yanit y = api.gonder(http, yol, kimlik, govde);
        if (!y.basarili()) {
            throw new KurulumHatasi("Hazirlik istegi basarisiz: " + api.istekMetni(http, yol, kimlik, govde)
                    + " -> " + api.yanitMetni(y));
        }
        return y;
    }

    String dogrulamaKodu(String eposta) {
        long bitis = System.nanoTime() + postaBekleme.toNanos();
        while (true) {
            JsonNode mesajlar = mailpitten("/api/v1/search?query="
                    + URLEncoder.encode("to:" + eposta, StandardCharsets.UTF_8)).path("messages");
            if (!mesajlar.isEmpty()) {
                Matcher m = KOD.matcher(mailpitten("/api/v1/message/" + mesajlar.get(0).path("ID").asText())
                        .path("Text").asText());
                if (m.find()) {
                    return m.group(1);
                }
            }
            if (System.nanoTime() > bitis) {
                throw new KurulumHatasi("Dogrulama e-postasi Mailpit'e gelmedi");
            }
            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new KurulumHatasi("kesildi");
            }
        }
    }

    private JsonNode mailpitten(String yol) {
        try {
            HttpTasima.Yanit y = tasima.gonder(HttpRequest.newBuilder(URI.create(mailpit + yol))
                    .timeout(Duration.ofSeconds(5)).GET().build());
            if (y.durum() != 200) {
                throw new KurulumHatasi("Mailpit yaniti: " + y.durum());
            }
            return Istemci.JSON.readTree(y.govde());
        } catch (IOException e) {
            throw new KurulumHatasi("Mailpit'e ulasilamadi: " + mailpit);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new KurulumHatasi("kesildi");
        }
    }
}
