package com.teamtime.ajan;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

/** Rapora yazilan ya da LLM'e giden metinlerden gizli degerleri maskeler. */
public final class Gizlilik {

    private static final Pattern GIZLI_AD = Pattern.compile("(?i).*(password|passwd|secret|token|api_?key|sifre|authtoken).*");
    private static final List<Pattern> KALIPLAR = List.of(
            // JWT ve bilinen anahtar bicimleri
            Pattern.compile("eyJ[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]*"),
            Pattern.compile("AIza[0-9A-Za-z_-]{20,}"),
            Pattern.compile("\\$2[aby]\\$\\d\\d\\$[./A-Za-z0-9]{53}"));
    private static final Pattern BEARER = Pattern.compile("(?i)(bearer\\s+)[A-Za-z0-9._~+/=-]{8,}");
    /** "password": "x", password=x, sifre: x ... */
    private static final Pattern ATAMA = Pattern.compile(
            "(?i)((?:password|passwd|secret|token|api[_-]?key|sifre|authorization|credential|\\bcode|\\bkod)\\w*"
                    + "[\"']?\\s*[:=]\\s*)(\"[^\"\\n]*\"|'[^'\\n]*'|(?!bearer)[^\\s,;&}\\]]+)");
    private static final Pattern EPOSTA = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    private final List<String> degerler;

    public Gizlilik(Collection<String> gizliDegerler) {
        // Uzun olan once: biri digerinin parcasiysa tamami maskelensin
        this.degerler = gizliDegerler.stream().filter(d -> d != null && d.length() >= 6).distinct()
                .sorted(Comparator.comparingInt(String::length).reversed()).toList();
    }

    /** Ortam degiskenleri ile proje .env dosyalarindaki gizli adli degerleri toplar (degerler yazdirilmaz). */
    public static Gizlilik topla(Map<String, String> ortam, Path kok) {
        List<String> degerler = new ArrayList<>();
        ortam.forEach((ad, deger) -> {
            if (GIZLI_AD.matcher(ad).matches()) {
                degerler.add(deger);
            }
        });
        for (String dosya : List.of(".env", "backend/.env", "e2e/.env")) {
            Path yol = kok.resolve(dosya);
            if (!Files.isRegularFile(yol)) {
                continue;
            }
            try {
                for (String satir : Files.readAllLines(yol, StandardCharsets.UTF_8)) {
                    int i = satir.indexOf('=');
                    if (i > 0 && GIZLI_AD.matcher(satir.substring(0, i)).matches()) {
                        degerler.add(satir.substring(i + 1).trim().replaceAll("^[\"']|[\"']$", ""));
                    }
                }
            } catch (IOException e) {
                // Okunamayan dosya: kalip maskeleri yine uygulanir
            }
        }
        return new Gizlilik(degerler);
    }

    public String maskele(String metin) {
        if (metin == null) {
            return "";
        }
        return ATAMA.matcher(degerVeKaliplar(metin)).replaceAll("$1\"***\"");
    }

    /**
     * LLM'e gidecek kaynak kodu: {@link #llmIcin} ile ayni, ancak "ad = deger" maskesi yalnizca tirnakli
     * degerlere uygulanir. Tirnaksiz sag taraf kodda bir ifadedir (kod = uretici.uret()); maskelenirse model
     * kodu yanlis okur.
     */
    public String kaynakIcin(String metin) {
        String s = ATAMA.matcher(degerVeKaliplar(metin)).replaceAll(e -> java.util.regex.Matcher.quoteReplacement(
                e.group(2).startsWith("\"") ? e.group(1) + "\"***\"" : e.group()));
        return EPOSTA.matcher(s).replaceAll("***@***");
    }

    private String degerVeKaliplar(String metin) {
        String s = metin;
        for (String d : degerler) {
            s = s.replace(d, "***");
        }
        for (Pattern p : KALIPLAR) {
            s = p.matcher(s).replaceAll("***");
        }
        return BEARER.matcher(s).replaceAll("$1***");
    }

    /** LLM'e gidecek metin: gizli degerlere ek olarak e-posta adresleri de gizlenir. */
    public String llmIcin(String metin) {
        return EPOSTA.matcher(maskele(metin)).replaceAll("***@***");
    }
}
