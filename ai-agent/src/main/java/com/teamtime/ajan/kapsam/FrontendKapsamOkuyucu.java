package com.teamtime.ajan.kapsam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** vitest coverage ciktisini okur: once coverage-final.json, yoksa lcov.info. */
public final class FrontendKapsamOkuyucu {

    public Optional<FrontendKapsami> oku(Path coverageKlasoru) throws IOException {
        Path json = coverageKlasoru.resolve("coverage-final.json");
        if (Files.isRegularFile(json)) {
            return Optional.of(jsonOku(Files.readString(json, StandardCharsets.UTF_8)));
        }
        Path lcov = coverageKlasoru.resolve("lcov.info");
        if (Files.isRegularFile(lcov)) {
            return Optional.of(lcovOku(Files.readAllLines(lcov, StandardCharsets.UTF_8)));
        }
        return Optional.empty();
    }

    FrontendKapsami jsonOku(String icerik) throws IOException {
        List<FrontendKapsami.Dosya> dosyalar = new ArrayList<>();
        for (var giris : new ObjectMapper().readTree(icerik).properties()) {
            JsonNode veri = giris.getValue();
            Map<Integer, Boolean> satirlar = new TreeMap<>();
            for (var s : veri.path("statementMap").properties()) {
                int satir = s.getValue().path("start").path("line").asInt();
                satirlar.merge(satir, veri.path("s").path(s.getKey()).asInt() > 0, Boolean::logicalOr);
            }
            List<FrontendKapsami.Fonksiyon> eksik = new ArrayList<>();
            int kapsanan = 0;
            int toplam = 0;
            for (var f : veri.path("fnMap").properties()) {
                toplam++;
                if (veri.path("f").path(f.getKey()).asInt() > 0) {
                    kapsanan++;
                } else {
                    JsonNode konum = f.getValue().path("loc");
                    eksik.add(new FrontendKapsami.Fonksiyon(f.getValue().path("name").asText(),
                            konum.path("start").path("line").asInt(), konum.path("end").path("line").asInt()));
                }
            }
            dosyalar.add(dosya(giris.getKey(), satirlar, new Sayac(toplam - kapsanan, kapsanan), eksik));
        }
        return sirala(dosyalar);
    }

    FrontendKapsami lcovOku(List<String> icerik) {
        List<FrontendKapsami.Dosya> dosyalar = new ArrayList<>();
        String yol = null;
        Map<Integer, Boolean> satirlar = new TreeMap<>();
        Map<String, Integer> fonksiyonSatiri = new LinkedHashMap<>();
        Set<String> calisan = new HashSet<>();
        for (String s : icerik) {
            if (s.startsWith("SF:")) {
                yol = s.substring(3);
                satirlar = new TreeMap<>();
                fonksiyonSatiri = new LinkedHashMap<>();
                calisan = new HashSet<>();
            } else if (s.startsWith("FN:")) {
                String[] p = s.substring(3).split(",", 2);
                fonksiyonSatiri.put(p[1], Integer.parseInt(p[0]));
            } else if (s.startsWith("FNDA:")) {
                String[] p = s.substring(5).split(",", 2);
                if (Long.parseLong(p[0]) > 0) {
                    calisan.add(p[1]);
                }
            } else if (s.startsWith("DA:")) {
                String[] p = s.substring(3).split(",");
                satirlar.put(Integer.parseInt(p[0]), Long.parseLong(p[1]) > 0);
            } else if (s.equals("end_of_record") && yol != null) {
                List<FrontendKapsami.Fonksiyon> eksik = new ArrayList<>();
                for (var f : fonksiyonSatiri.entrySet()) {
                    if (!calisan.contains(f.getKey())) {
                        eksik.add(new FrontendKapsami.Fonksiyon(f.getKey(), f.getValue(), f.getValue()));
                    }
                }
                dosyalar.add(dosya(yol, satirlar,
                        new Sayac(eksik.size(), fonksiyonSatiri.size() - eksik.size()), eksik));
                yol = null;
            }
        }
        return sirala(dosyalar);
    }

    private static FrontendKapsami.Dosya dosya(String yol, Map<Integer, Boolean> satirlar, Sayac fonksiyon,
                                               List<FrontendKapsami.Fonksiyon> eksik) {
        String duz = yol.replace('\\', '/');
        int i = duz.lastIndexOf("/frontend/");
        duz = i >= 0 ? duz.substring(i + 1) : "frontend/" + duz;
        List<Integer> calismayan = satirlar.entrySet().stream().filter(e -> !e.getValue()).map(Map.Entry::getKey).toList();
        return new FrontendKapsami.Dosya(duz, new Sayac(calismayan.size(), satirlar.size() - calismayan.size()),
                fonksiyon, eksik, calismayan);
    }

    private static FrontendKapsami sirala(List<FrontendKapsami.Dosya> dosyalar) {
        dosyalar.sort(Comparator.comparing(FrontendKapsami.Dosya::yol));
        return new FrontendKapsami(dosyalar);
    }
}
