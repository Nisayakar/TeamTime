package com.teamtime.ajan;

import com.teamtime.ajan.gereksinim.*;
import com.teamtime.ajan.hata.HataAnalizi;
import com.teamtime.ajan.karar.KapiKurallari;
import com.teamtime.ajan.karar.Kural;
import com.teamtime.ajan.llm.LlmSaglayici;
import com.teamtime.ajan.llm.LlmZinciri;
import com.teamtime.ajan.rapor.EkBolumler;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class GereksinimVeHataTests {

    private static final Gereksinim GIRIS = new Gereksinim("FG-01", "Kullanici",
            "Kullanici sifre sifirlama kodu isteyebilir", "v1.0 belgesi", "uygulandi", "");
    private static final Gereksinim TAKVIM = new Gereksinim("FG-02", "Takvim",
            "Takvim ekraninda toplanti planlanabilir", "8 sayfalik belge", "kapsam_disi", "");

    private static LlmZinciri yanit(String metin, List<String> istemler) {
        return new LlmZinciri(List.of(new LlmSaglayici() {
            public String ad() {
                return "sahte";
            }

            public String sor(String istem) {
                istemler.add(istem);
                return metin;
            }
        }));
    }

    @Test
    void pdfMetniOkunurVeGereksinimlerNumaralanir(@TempDir Path klasor) throws IOException {
        Path pdf = klasor.resolve("belge.pdf");
        try (PDDocument belge = new PDDocument()) {
            PDPage sayfa = new PDPage();
            belge.addPage(sayfa);
            try (PDPageContentStream s = new PDPageContentStream(belge, sayfa)) {
                s.beginText();
                s.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                s.newLineAtOffset(50, 700);
                s.showText("Kullanici giris yapabilir");
                s.endText();
            }
            belge.save(pdf.toFile());
        }
        List<String> istemler = new ArrayList<>();

        var liste = new GereksinimUretici().uret(Map.of("belge.pdf", GereksinimUretici.pdfMetni(pdf)), "KOD-OZETI",
                yanit("""
                        ```json
                        {"gereksinimler":[{"modul":"Kullanıcı","aciklama":"Giriş yapılır","kaynak":"her ikisi",
                        "durum":"uygulandi","dayanak":"POST /api/login"},
                        {"modul":"Sohbet","aciklama":"Sohbet edilir","durum":"kapsam_disi"}]}
                        ```""", istemler)).orElseThrow();

        assertTrue(istemler.get(0).contains("Kullanici giris yapabilir") && istemler.get(0).contains("KOD-OZETI"));
        assertEquals("FG-01", liste.get(0).id());
        assertEquals("Giris yapilir", liste.get(0).aciklama());
        assertFalse(liste.get(1).uygulandi());

        Path dosya = klasor.resolve("g.json");
        GereksinimDosyasi.yaz(dosya, liste, "sahte");
        assertEquals(liste, GereksinimDosyasi.oku(dosya));
    }

    @Test
    void eslestirmeYalnizcaUygulananlaraBakar() {
        var testler = List.of(new TestListesi.Test("PasswordTests#sifreSifirlamaKoduIstenir", ""));
        var eslestirici = new GereksinimEslestirici();

        var anahtarKelime = eslestirici.eslestir(List.of(GIRIS, TAKVIM), testler, new LlmZinciri(List.of()));
        var llmIle = eslestirici.eslestir(List.of(GIRIS, TAKVIM), testler,
                yanit("{\"eslesmeler\":[{\"id\":\"FG-01\",\"testler\":[99]}]}", new ArrayList<>()));

        assertEquals("anahtar kelime", anahtarKelime.yontem());
        assertEquals(List.of(), anahtarKelime.testsiz());
        assertEquals(List.of(TAKVIM), anahtarKelime.planlanan());
        assertEquals(List.of(GIRIS), llmIle.testsiz(), "olmayan test numarasi sayilmaz");
    }

    @Test
    void k6KesifYoksaUygulanmaz() {
        KapiKurallari kapi = new KapiKurallari();
        assertEquals(Kural.Sonuc.UYGULANAMADI, kapi.kesif(null).sonuc());
        assertEquals(Kural.Sonuc.GECTI, kapi.kesif(List.of()).sonuc());
        assertEquals(1, kapi.cikisKodu(List.of(kapi.kesif(List.of("x"))), true, Set.of()));
    }

    @Test
    void gizliDegerlerMaskelenir() {
        Gizlilik g = new Gizlilik(List.of("cok-gizli-deger"));
        String metin = g.llmIcin("a=cok-gizli-deger password=abc123 {\"token\":\"xyz987\"} "
                + "Authorization: Bearer abcdefgh12345 eyJabcdef.eyJabcdef.imza12 ali@ornek.com");
        for (String gizli : List.of("cok-gizli-deger", "abc123", "xyz987", "abcdefgh12345", "eyJabcdef", "ali@")) {
            assertFalse(metin.contains(gizli), gizli + " -> " + metin);
        }
    }

    @Test
    void basarisizTestLogVeKaynakLlmeMaskeliGider(@TempDir Path kok) throws IOException {
        Path kaynak = kok.resolve("backend/src/test/java/com/teamtime/unit");
        Files.createDirectories(kaynak);
        Files.writeString(kaynak.resolve("ToplamaTests.java"),
                "class ToplamaTests {\n  void toplar() { assertEquals(3, 4); }\n}\n");
        Path raporlar = Files.createDirectories(kok.resolve("raporlar"));
        Files.writeString(raporlar.resolve("TEST-x.xml"), """
                <testsuite><testcase classname="com.teamtime.unit.ToplamaTests" name="toplar">
                <failure message="expected: &lt;3&gt; but was: &lt;4&gt;">at com.teamtime.unit.ToplamaTests.toplar(ToplamaTests.java:2)</failure>
                </testcase><testcase classname="a" name="b"/></testsuite>""");
        Path log = kok.resolve("uygulama.log");
        Files.writeString(log, "INFO basladi\nERROR baglanti password=cokGizli99\n");
        List<String> istemler = new ArrayList<>();
        Gizlilik gizlilik = new Gizlilik(List.of());
        HataAnalizi analiz = new HataAnalizi(kok, gizlilik);

        var sonuc = analiz.calistir(List.of(raporlar), log, yanit("""
                {"analizler":[{"id":"com.teamtime.unit.ToplamaTests#toplar","olasiNeden":"beklenti yanlis",
                "oneri":"3 yerine 4"},{"id":"log","olasiNeden":"veritabani","oneri":""}]}""", istemler));

        assertEquals(2, sonuc.testler().test());
        assertTrue(istemler.get(0).contains("2:   void toplar()"));
        assertFalse(istemler.get(0).contains("cokGizli99"));
        assertEquals("veritabani", sonuc.logDegerlendirmesi());
        Path rapor = kok.resolve("cikti/hata-analizi.md");
        EkBolumler.hataRaporu(rapor, sonuc, gizlilik);
        assertTrue(Files.readString(rapor).contains("beklenti yanlis"));
        assertFalse(Files.readString(rapor).contains("cokGizli99"));

        var llmsiz = analiz.calistir(List.of(raporlar), null, new LlmZinciri(List.of()));
        assertEquals(1, llmsiz.testler().basarisiz().size());
        assertTrue(llmsiz.analizler().isEmpty());


        Path yeni = Files.writeString(raporlar.resolve("TEST-y.xml"), "<testsuite><testcase classname=\"a\" name=\"c\"/></testsuite>");
        Files.setLastModifiedTime(raporlar.resolve("TEST-x.xml"),
                FileTime.from(Files.getLastModifiedTime(yeni).toInstant().minusSeconds(3600)));
        var eski = analiz.calistir(List.of(raporlar), null, new LlmZinciri(List.of()));
        assertTrue(eski.notlar().stream().anyMatch(n -> n.contains("TEST-x.xml eski bir kosudan")));
    }
}
