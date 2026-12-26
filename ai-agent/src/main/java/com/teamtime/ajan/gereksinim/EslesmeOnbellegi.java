package com.teamtime.ajan.gereksinim;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

/**
 * LLM gereksinim-test eslestirmesinin commitlenebilir onbellegi. Gereksinimler ve test listesi degismedikce
 * LLM yeniden cagrilmaz.
 */
public final class EslesmeOnbellegi {

    public static final String YOL = "ai-agent/gereksinim-eslesmeleri.json";

    public record Kayit(String ozet, String model, Map<String, List<String>> eslesmeler) {
    }

    private final Path dosya;
    private final ObjectMapper json = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    public EslesmeOnbellegi(Path dosya) {
        this.dosya = dosya;
    }

    /** Siradan bagimsiz: dosya gezme sirasi Windows ve Linux'ta farklidir. */
    static String ozet(List<Gereksinim> gereksinimler, List<TestListesi.Test> testler) {
        StringBuilder s = new StringBuilder();
        gereksinimler.stream().map(g -> g.id() + '\t' + g.modul() + '\t' + g.aciklama()).sorted()
                .forEach(x -> s.append(x).append('\n'));
        s.append('\f');
        testler.stream().map(t -> t.ad() + '\t' + t.aciklama()).sorted().forEach(x -> s.append(x).append('\n'));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(s.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Dosya yoksa, okunamiyorsa ya da girdiler degismisse bos. */
    Optional<Kayit> oku(String ozet) {
        if (!Files.isRegularFile(dosya)) {
            return Optional.empty();
        }
        try {
            Kayit k = json.readValue(dosya.toFile(), Kayit.class);
            return ozet.equals(k.ozet()) && k.eslesmeler() != null ? Optional.of(k) : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    void yaz(String ozet, String model, Map<String, List<String>> eslesmeler) throws IOException {
        Map<String, List<String>> sirali = new TreeMap<>(eslesmeler);
        Files.writeString(dosya, json.writeValueAsString(new Kayit(ozet, model, new LinkedHashMap<>(sirali))) + "\n",
                StandardCharsets.UTF_8);
    }
}
