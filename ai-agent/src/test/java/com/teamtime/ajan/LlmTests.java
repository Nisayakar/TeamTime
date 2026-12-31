package com.teamtime.ajan;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.ajan.llm.*;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.Flow;

import static org.junit.jupiter.api.Assertions.*;

class LlmTests {

    private static final String ANAHTAR = "test-anahtari-123";
    private static final String YORUM = "{\"metotlar\":[{\"id\":\"m1\",\"risk\":\"Yüksek\",\"gerekce\":\"Şifre\","
            + "\"senaryolar\":[{\"tur\":\"unit\",\"aciklama\":\"boş girdi\"}]}]}";

    private final List<HttpRequest> istekler = new ArrayList<>();
    private final List<Duration> beklemeler = new ArrayList<>();

    private static String gemini(String metin) {
        return "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":" + dizge(metin) + "}]}}]}";
    }

    private static String ollama(String metin) {
        return "{\"response\":" + dizge(metin) + "}";
    }

    private static String dizge(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }

    /** Gemini ve Ollama icin sirayla verilecek sahte yanitlar; kuyruk bitince baglanti hatasi. */
    private HttpTasima sahte(Deque<HttpTasima.Yanit> geminiYanitlari, Deque<HttpTasima.Yanit> ollamaYanitlari) {
        return istek -> {
            istekler.add(istek);
            boolean g = istek.uri().getHost().endsWith("googleapis.com");
            if (!g && istek.uri().getPath().equals("/api/tags") && !ollamaYanitlari.isEmpty()) {
                return new HttpTasima.Yanit(200, "{}");
            }
            HttpTasima.Yanit y = (g ? geminiYanitlari : ollamaYanitlari).poll();
            if (y == null) {
                throw new IOException("baglanti yok " + ANAHTAR);
            }
            return y;
        };
    }

    private static Deque<HttpTasima.Yanit> kuyruk(HttpTasima.Yanit... y) {
        return new ArrayDeque<>(List.of(y));
    }

    private LlmYorumlayici.Sonuc yorumla(HttpTasima tasima, int adet) {
        var yorumlayici = new LlmYorumlayici(List.of(
                new GeminiSaglayici(ANAHTAR, "gemini-x", tasima, beklemeler::add),
                new OllamaSaglayici("http://localhost:11434", "m", tasima, beklemeler::add)));
        List<LlmYorumlayici.Aday> adaylar = new ArrayList<>();
        for (int i = 1; i <= adet; i++) {
            adaylar.add(new LlmYorumlayici.Aday("m" + i, "hic", "void m() {}"));
        }
        return yorumlayici.yorumla(adaylar);
    }

    @Test
    void geminiCalisincaAnahtarYalnizcaBasliktaGider() {
        var sonuc = yorumla(sahte(kuyruk(new HttpTasima.Yanit(200, gemini(YORUM))), kuyruk()), 1);
        assertEquals(List.of("Gemini (gemini-x)"), sonuc.kullanilan());
        assertEquals("yuksek", sonuc.yorumlar().get("m1").risk());
        assertEquals("Sifre", sonuc.yorumlar().get("m1").gerekce());
        HttpRequest istek = istekler.get(0);
        assertFalse(istek.uri().toString().contains(ANAHTAR));
        assertEquals(ANAHTAR, istek.headers().firstValue("x-goog-api-key").orElseThrow());
    }

    @Test
    void geciciHatadaYenidenDener() {
        var sonuc = yorumla(sahte(kuyruk(new HttpTasima.Yanit(500, ""), new HttpTasima.Yanit(503, ""),
                new HttpTasima.Yanit(200, gemini(YORUM))), kuyruk()), 1);
        assertEquals(1, sonuc.yorumlar().size());
        assertEquals(2, beklemeler.size());
    }

    @Test
    void kotaHatasindaYenidenDenemedenSonrakiSaglayiciyaGecilir() {
        // Gemini kuyrugundaki ikinci yanit kullanilmamali
        var sonuc = yorumla(sahte(kuyruk(new HttpTasima.Yanit(429, ""), new HttpTasima.Yanit(200, gemini(YORUM))),
                kuyruk(new HttpTasima.Yanit(200, ollama(YORUM)))), 1);
        assertEquals(List.of("Ollama (m)"), sonuc.kullanilan());
        assertTrue(sonuc.notlar().get(0).contains("HTTP 429"));
        assertEquals(0, beklemeler.size());
    }

    @Test
    void geminiHataVerirseOllamaya() {
        var sonuc = yorumla(sahte(kuyruk(new HttpTasima.Yanit(403, "{\"error\":\"" + ANAHTAR + "\"}")),
                kuyruk(new HttpTasima.Yanit(200, ollama(YORUM)))), 1);
        assertEquals(List.of("Ollama (m)"), sonuc.kullanilan());
        assertTrue(sonuc.notlar().get(0).contains("HTTP 403"));
        assertFalse(sonuc.notlar().toString().contains(ANAHTAR));
    }

    @Test
    void bozukYanitDaSaglayiciDegistirir() {
        var sonuc = yorumla(sahte(kuyruk(new HttpTasima.Yanit(200, gemini("uzgunum"))),
                kuyruk(new HttpTasima.Yanit(200, ollama(YORUM)))), 1);
        assertEquals(List.of("Ollama (m)"), sonuc.kullanilan());
    }

    @Test
    void ikisiDeYoksaLlmsizDevamEdilir() {
        var sonuc = yorumla(sahte(kuyruk(), kuyruk()), 25);
        assertTrue(sonuc.yorumlar().isEmpty());
        assertTrue(sonuc.notlar().contains("LLM yorumu alinamadi"));
        assertFalse(sonuc.notlar().toString().contains(ANAHTAR), "ag hatasi mesaji aktarilmaz");
    }

    @Test
    void gecersizAnahtarHataMesajindaGorunmez() {
        var s = new GeminiSaglayici("gizli\nanahtar", "gemini-x", sahte(kuyruk(), kuyruk()), beklemeler::add);
        var hata = assertThrows(LlmSaglayici.LlmHatasi.class, () -> s.sor("x"));
        assertFalse(hata.getMessage().contains("gizli"));
    }

    @Test
    void istekSayisiGruplanirVeSinirlanir() {
        var sonuc = yorumla(sahte(kuyruk(new HttpTasima.Yanit(200, gemini(YORUM)),
                new HttpTasima.Yanit(200, gemini(YORUM.replace("m1", "m11"))),
                new HttpTasima.Yanit(200, gemini(YORUM.replace("m1", "m21"))),
                new HttpTasima.Yanit(200, gemini(YORUM.replace("m1", "m31")))), kuyruk()), 55);
        assertEquals(4, istekler.size());
        assertEquals(15, sonuc.gonderilmeyen());
    }

    private static String govde(HttpRequest istek) {
        var alici = HttpResponse.BodySubscribers.ofString(StandardCharsets.UTF_8);
        istek.bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<ByteBuffer>() {
            public void onSubscribe(Flow.Subscription s) {
                alici.onSubscribe(s);
                s.request(Long.MAX_VALUE);
            }

            public void onNext(ByteBuffer b) {
                alici.onNext(List.of(b));
            }

            public void onError(Throwable t) {
                alici.onError(t);
            }

            public void onComplete() {
                alici.onComplete();
            }
        });
        return alici.getBody().toCompletableFuture().join();
    }

    @Test
    void ollamaBaglamPenceresiniGonderir() throws Exception {
        var s = new OllamaSaglayici("http://localhost:11434", "m",
                sahte(kuyruk(), kuyruk(new HttpTasima.Yanit(200, ollama("{}")))), beklemeler::add, 12_000,
                Duration.ofSeconds(7));
        s.sor("sistem", "istem");
        HttpRequest istek = istekler.get(istekler.size() - 1);
        assertEquals("/api/generate", istek.uri().getPath());
        assertEquals(Duration.ofSeconds(7), istek.timeout().orElseThrow());
        var secenekler = new ObjectMapper().readTree(govde(istek)).path("options");
        assertEquals(12_000, secenekler.path("num_ctx").asInt());
        assertEquals(4_096, secenekler.path("num_predict").asInt(), "yanit uzunlugu sinirli");
    }

    @Test
    void pencereyeSigmayanIstemOllamayaGonderilmez() {
        var s = new OllamaSaglayici("http://localhost:11434", "m",
                sahte(kuyruk(), kuyruk(new HttpTasima.Yanit(200, ollama("{}")))), beklemeler::add, 5_000,
                Duration.ofSeconds(7));
        var hata = assertThrows(LlmSaglayici.LlmHatasi.class, () -> s.sor("x".repeat(s.istemSiniri() + 1)));
        assertTrue(hata.getMessage().contains("sigmiyor"), hata.getMessage());
        assertTrue(istekler.stream().noneMatch(i -> i.uri().getPath().equals("/api/generate")));
    }

    @Test
    void ollamaSunucusuYoksaBeklemedenAtlanir() {
        var s = new OllamaSaglayici("http://localhost:11434", "m", sahte(kuyruk(), kuyruk()), beklemeler::add);
        assertThrows(LlmSaglayici.LlmHatasi.class, () -> s.sor("x"));
        assertEquals(1, istekler.size(), "yalnizca yoklama");
        assertEquals("/api/tags", istekler.get(0).uri().getPath());
        assertTrue(istekler.get(0).timeout().orElseThrow().toSeconds() <= 5);
        assertTrue(beklemeler.isEmpty());
    }

    @Test
    void bozukVeYarimJsonKurtarilir() {
        var a = new LlmYanitAyristirici();
        assertEquals(1, a.ayristir("Iste sonuc:\n```json\n" + YORUM + "\n```\nbitti").size());
        var yarim = a.ayristir("{\"metotlar\":[{\"id\":\"a\",\"risk\":\"orta\",\"gerekce\":\"} {\"},{\"id\":\"b\",\"ri");
        assertEquals(List.of("a"), yarim.stream().map(Yorum::id).toList());
        assertTrue(a.ayristir("hic json degil").isEmpty());
        assertTrue(a.ayristir("{{{").isEmpty());
        assertTrue(a.ayristir(null).isEmpty());
        assertEquals("belirsiz", a.ayristir("{\"metotlar\":[{\"id\":\"c\",\"risk\":5}]}").get(0).risk());
    }
}
