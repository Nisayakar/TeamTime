package com.teamtime.ajan.gereksinim;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Commitlenen, elle gozden gecirilen gereksinim listesi (ai-agent/gereksinimler.json). */
public final class GereksinimDosyasi {

    public static final String YOL = "ai-agent/gereksinimler.json";

    private GereksinimDosyasi() {
    }

    public static List<Gereksinim> oku(Path dosya) throws IOException {
        JsonNode kok = new ObjectMapper().readTree(Files.readString(dosya, StandardCharsets.UTF_8));
        List<Gereksinim> sonuc = new ArrayList<>();
        for (JsonNode n : kok.path("gereksinimler")) {
            sonuc.add(new Gereksinim(n.path("id").asText(), n.path("modul").asText(), n.path("aciklama").asText(),
                    n.path("kaynak").asText(""), n.path("durum").asText(Gereksinim.UYGULANDI), n.path("dayanak").asText("")));
        }
        return sonuc;
    }

    public static void yaz(Path dosya, List<Gereksinim> gereksinimler, String uretici) throws IOException {
        Map<String, Object> kok = new LinkedHashMap<>();
        kok.put("aciklama", "Vizyon/kapsam belgelerinden LLM ile cikarilip gozden gecirilen fonksiyonel "
                + "gereksinimler. Yeniden uretmek icin: bash ai-agent/run.sh ajan --gereksinim-uret");
        kok.put("uretici", uretici);
        kok.put("gereksinimler", gereksinimler);
        String metin = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT).writeValueAsString(kok);
        Files.writeString(dosya, metin.replace("\r\n", "\n") + "\n", StandardCharsets.UTF_8);
    }
}
