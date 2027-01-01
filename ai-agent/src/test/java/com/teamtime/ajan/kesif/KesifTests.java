package com.teamtime.ajan.kesif;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.ajan.Gizlilik;
import com.teamtime.ajan.llm.HttpTasima;
import com.teamtime.ajan.llm.LlmSaglayici;
import com.teamtime.ajan.llm.LlmZinciri;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpRequest;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;

import static org.junit.jupiter.api.Assertions.*;

class KesifTests {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void asilUygulamaVeDisAdreslerReddedilir() {
        for (String adres : List.of("http://localhost:3000/api", "http://localhost:8085/api",
                "http://127.0.0.1:8085/api", "http://localhost:8025", "http://localhost/api",
                "http://backend:8085/api", "https://localhost:3100/api", "http://teamtime.example.com/api",
                "http://e2e-x.example.com/api", "http://localhost:3100@example.com/api", "http://192.168.1.5:3100")) {
            assertThrows(IllegalArgumentException.class, () -> HedefGuvenligi.dogrula(adres), adres);
        }
        for (String adres : List.of("http://localhost:3100/api", "http://127.0.0.1:8026",
                "http://e2e-frontend/api", "http://e2e-mailpit:8025")) {
            assertDoesNotThrow(() -> HedefGuvenligi.dogrula(adres), adres);
        }
    }

    @Test
    void asilUygulamaAdresiyleHicIstekAtilmaz(@TempDir Path kok) {
        List<HttpRequest> istekler = new ArrayList<>();
        KesifCalistirici calistirici = new KesifCalistirici(new KesifCalistirici.Hedef(
                "http://localhost:8085/api", "http://localhost:8026", "a@ornek.test", "sifre"),
                i -> {
                    istekler.add(i);
                    return new HttpTasima.Yanit(200, "{}");
                }, new Gizlilik(List.of()), new LlmZinciri(List.of()));

        assertThrows(IllegalArgumentException.class, () -> calistirici.calistir(kok));
        assertTrue(istekler.isEmpty());
    }

    @Test
    void erisimKurallariIlkEslesmeyeGoreOkunur() {
        ErisimKurallari k = new ErisimKurallari("""
                .requestMatchers(HttpMethod.OPTIONS, "/api/**").permitAll()
                .requestMatchers("/api/login", "/api/auth/register/**").permitAll()
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                .requestMatchers("/api/**").authenticated()
                """);
        assertEquals(ErisimKurallari.Erisim.HERKES, k.erisim("/api/auth/register/verify"));
        assertEquals(ErisimKurallari.Erisim.ADMIN, k.erisim("/api/admin/users/{userId}/block"));
        assertEquals(ErisimKurallari.Erisim.GIRIS, k.erisim("/api/projects/{id}"));
    }

    @Test
    void sahteApideYerlestirilenHatalarBulunurVeRaporGizliDegerIcermez(@TempDir Path kok) throws IOException {
        kaynakYaz(kok);
        SahteApi api = new SahteApi();
        KesifSonucu sonuc = new KesifCalistirici(new KesifCalistirici.Hedef("http://localhost:3100/api",
                "http://localhost:8026", "admin@ornek.test", "AdminSifresi!1"), api,
                new Gizlilik(List.of("AdminSifresi!1")), new LlmZinciri(List.of(senaryoLlm())),
                Duration.ofSeconds(1)).calistir(kok);

        assertEquals(List.of("GET /api/projects/{id}"), ucAdlari(sonuc, 1), "tokensiz 200 donen uc");
        assertEquals(List.of(), ucAdlari(sonuc, 2));
        assertEquals(List.of("POST /api/things"), ucAdlari(sonuc, 3), "bozuk girdide 500");
        assertTrue(ucAdlari(sonuc, 4).contains("GET /api/projects/{id}"), "B, A'nin projesini okuyor");
        assertEquals(List.of("POST /api/auth/password/request-code"), ucAdlari(sonuc, 5));
        assertEquals(List.of(), ucAdlari(sonuc, 7), "sahte API'de sure farki yok");
        assertEquals(1, sonuc.sureler().size(), "yalnizca katalogdaki uc olculur");
        assertFalse(sonuc.ihlaller().isEmpty());
        assertEquals(1, sonuc.senaryolar().size(), "admin parolasini degistiren senaryo calistirilmaz");
        assertFalse(sonuc.senaryolar().get(0).uyumlu());
        String metin = JSON.writeValueAsString(sonuc);
        assertFalse(metin.contains("AdminSifresi!1"));
        assertFalse(metin.contains("gizli-jeton"));
        assertFalse(api.hedefDisiIstek, "yalnizca E2E adreslerine istek atilmali");
    }

    @Test
    void girisGovdesindeTokenDonerseHassasAlanIhlaliOlur(@TempDir Path kok) throws IOException {
        kaynakYaz(kok);
        SahteApi api = new SahteApi();
        api.govdedeToken = true;
        KesifSonucu sonuc = new KesifCalistirici(new KesifCalistirici.Hedef("http://localhost:3100/api",
                "http://localhost:8026", "admin@ornek.test", "AdminSifresi!1"), api,
                new Gizlilik(List.of("AdminSifresi!1")), new LlmZinciri(List.of()), Duration.ofSeconds(1))
                .calistir(kok);

        assertEquals(List.of("POST /api/login"), ucAdlari(sonuc, 6));
    }

    @Test
    void kayitliHesaptaYavasYanitZamanlamaIhlaliOlur(@TempDir Path kok) throws IOException {
        kaynakYaz(kok);
        SahteApi api = new SahteApi();
        api.kayitliGecikmesiMs = 30;
        KesifSonucu sonuc = new KesifCalistirici(new KesifCalistirici.Hedef("http://localhost:3100/api",
                "http://localhost:8026", "admin@ornek.test", "AdminSifresi!1"), api,
                new Gizlilik(List.of("AdminSifresi!1")), new LlmZinciri(List.of()), Duration.ofSeconds(1))
                .calistir(kok);

        assertEquals(List.of("POST /api/auth/password/request-code"), ucAdlari(sonuc, 7));
        KesifSonucu.Sure sure = sonuc.sureler().get(0);
        assertEquals(Kontroller.ORNEK, sure.ornek());
        assertTrue(sure.kayitliMs() - sure.kayitsizMs() > sure.esikMs(), sure.toString());
        assertTrue(sonuc.ihlaller().stream().anyMatch(i -> i.startsWith("kontrol 7")), "K6'ya girer");
    }

    @Test
    void medyanVeEsik() {
        assertEquals(3, Kontroller.medyan(List.of(9.0, 1.0, 3.0)));
        assertEquals(2.5, Kontroller.medyan(List.of(4.0, 1.0, 2.0, 3.0)));
        assertEquals(5, Kontroller.esik(8, 30), "hizli uclarda mutlak alt sinir");
        assertEquals(8, Kontroller.esik(80, 95), 0.001, "yavas uclarda hizli medyanin %10'u");
    }

    private static List<String> ucAdlari(KesifSonucu s, int no) {
        return s.kontroller().get(no - 1).kalan().stream().map(KesifSonucu.Bulgu::uc).distinct().toList();
    }

    private static LlmSaglayici senaryoLlm() {
        return new LlmSaglayici() {
            public String ad() {
                return "sahte";
            }

            public String sor(String istem) {
                return """
                        {"senaryolar":[
                        {"metot":"GET","yol":"/api/projects/{projeA}","kimlik":"A","beklenen":"404","gerekce":"x"},
                        {"metot":"PUT","yol":"/api/profile/password","kimlik":"admin","govde":{},"beklenen":"4xx"},
                        {"metot":"GET","yol":"/api/bilinmeyen","kimlik":"A","beklenen":"200"}]}""";
            }
        };
    }

    private static void kaynakYaz(Path kok) throws IOException {
        Path paket = kok.resolve("backend/src/main/java/com/teamtime");
        Files.createDirectories(paket.resolve("controller"));
        Files.createDirectories(paket.resolve("dto"));
        Files.createDirectories(paket.resolve("config"));
        Files.writeString(paket.resolve("config/SecurityConfig.java"), """
                .requestMatchers("/api/auth/**").permitAll()
                .requestMatchers("/api/**").authenticated()
                """);
        Files.writeString(paket.resolve("dto/ThingRequest.java"), "class ThingRequest { private String name; }");
        Files.writeString(paket.resolve("dto/CodeRequest.java"), "class CodeRequest { private String email; }");
        Files.writeString(paket.resolve("controller/SampleController.java"), """
                @RequestMapping("/api")
                class SampleController {
                    @GetMapping("/projects/{id}") Object get(@PathVariable Long id) { return null; }
                    @PostMapping("/projects") Object add(@RequestBody ThingRequest r) { return null; }
                    @PostMapping("/things") Object thing(@RequestBody ThingRequest r) { return null; }
                    @PostMapping("/auth/password/request-code") Object code(@RequestBody CodeRequest r) { return null; }
                }
                """);
    }

    /** Kurulum akisini yerine getirir; dort hata yerlestirilmistir. */
    private static final class SahteApi implements HttpTasima {
        private final List<String> projeler = new ArrayList<>();
        private final Set<String> kayitli = new HashSet<>();
        private int sayac = 10;
        private long sonDavetTakimi;
        boolean hedefDisiIstek;
        long kayitliGecikmesiMs;
        boolean govdedeToken;

        @Override
        public Yanit gonder(HttpRequest istek) {
            int port = istek.uri().getPort();
            hedefDisiIstek |= !istek.uri().getHost().equals("localhost") || port != 3100 && port != 8026;
            String yol = istek.uri().getPath();
            JsonNode govde = oku(istek);
            String yetki = istek.headers().firstValue("Authorization").orElse(null);
            if (port == 8026) {
                return ok(yol.endsWith("/search") ? "{\"messages\":[{\"ID\":\"1\"}]}" : "{\"Text\":\"kod 123456\"}");
            }
            if (yol.equals("/api/auth/register/verify")) {
                kayitli.add(govde.path("email").asText());
                return ok("{}");
            }
            if (yol.startsWith("/api/auth/register/")) {
                return ok("{}");
            }
            if (yol.equals("/api/auth/password/request-code")) {
                boolean var = kayitli.contains(govde.path("email").asText());
                if (var && kayitliGecikmesiMs > 0) {
                    try {
                        Thread.sleep(kayitliGecikmesiMs);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                return new Yanit(var ? 429 : 200, "{\"message\":\"m\"}");
            }
            if (yol.equals("/api/login")) {
                int id = ++sayac;
                return new Yanit(200, "{\"id\":" + id + (govdedeToken ? ",\"token\":\"govde-jetonu\"" : "") + "}",
                        List.of("teamtime_token=gizli-jeton-" + id + "; Path=/api; HttpOnly; SameSite=Strict"));
            }
            if (yetki == null) {
                return yol.startsWith("/api/projects/") ? ok("{}") : new Yanit(401, "{}");
            }
            if (yol.equals("/api/things") && govde.path("name").isNull() && govde.has("name")) {
                return new Yanit(500, "{\"message\":\"hata\"}");
            }
            if (istek.method().equals("GET")) {
                if (yol.equals("/api/projects")) {
                    StringJoiner s = new StringJoiner(",", "[", "]");
                    for (int i = 0; i < projeler.size(); i++) {
                        s.add("{\"id\":" + (100 + i) + ",\"projectName\":\"" + projeler.get(i) + "\"}");
                    }
                    return ok(s.toString());
                }
                if (yol.startsWith("/api/team-invitations/team/")) {
                    return ok("[{\"invitationId\":5}]");
                }
                if (yol.equals("/api/team-invitations")) {
                    return ok("[{\"invitationId\":5,\"teamId\":" + sonDavetTakimi + "}]");
                }
                if (yol.equals("/api/notifications")) {
                    return ok("{\"notifications\":[{\"id\":7}]}");
                }
                return ok("{\"id\":1}");
            }
            if (yol.startsWith("/api/team-invitations/team/")) {
                sonDavetTakimi = Long.parseLong(yol.substring(yol.lastIndexOf('/') + 1));
            }
            if (yol.equals("/api/projects")) {
                if (govde.path("projectName").asText().startsWith("Sizma")) {
                    return new Yanit(403, "{}");
                }
                projeler.add(govde.path("projectName").asText());
            }
            return ok("{\"id\":" + ++sayac + "}");
        }

        private static Yanit ok(String govde) {
            return new Yanit(200, govde);
        }

        private static JsonNode oku(HttpRequest istek) {
            ByteArrayOutputStream cikti = new ByteArrayOutputStream();
            istek.bodyPublisher().ifPresent(p -> {
                CompletableFuture<Void> bitti = new CompletableFuture<>();
                p.subscribe(new Flow.Subscriber<>() {
                    public void onSubscribe(Flow.Subscription s) {
                        s.request(Long.MAX_VALUE);
                    }

                    public void onNext(ByteBuffer b) {
                        byte[] v = new byte[b.remaining()];
                        b.get(v);
                        cikti.writeBytes(v);
                    }

                    public void onError(Throwable t) {
                        bitti.completeExceptionally(t);
                    }

                    public void onComplete() {
                        bitti.complete(null);
                    }
                });
                bitti.join();
            });
            try {
                return JSON.readTree(cikti.toString(StandardCharsets.UTF_8));
            } catch (IOException e) {
                return JSON.nullNode();
            }
        }
    }
}
