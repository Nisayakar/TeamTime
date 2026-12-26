package com.teamtime.ajan.kesif;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** ai-agent/kabul-edilen-riskler.txt: bilincli kabul edilen kesif bulgulari (K6 disi, raporda gorunur). */
final class KabulEdilenRiskler {

    static final String YOL = "ai-agent/kabul-edilen-riskler.txt";

    private record Satir(String uc, int kontrol, String gerekce) {
    }

    /** @param kullanilmayan hicbir bulguyla eslesmeyen satirlar */
    record Ayrim(List<KesifSonucu.Kontrol> kontroller, List<KesifSonucu.KabulEdilen> kabulEdilen,
                 List<String> kullanilmayan) {
    }

    private final List<Satir> satirlar;

    private KabulEdilenRiskler(List<Satir> satirlar) {
        this.satirlar = satirlar;
    }

    /** Dosya yoksa bos liste; bozuk satir sessizce atlanmaz. */
    static KabulEdilenRiskler oku(Path kok) throws IOException {
        Path dosya = kok.resolve(YOL);
        List<Satir> s = new ArrayList<>();
        if (!Files.isRegularFile(dosya)) {
            return new KabulEdilenRiskler(s);
        }
        for (String ham : Files.readAllLines(dosya, StandardCharsets.UTF_8)) {
            String satir = ham.strip();
            if (satir.isEmpty() || satir.startsWith("#")) {
                continue;
            }
            String[] p = satir.split("\\|", 3);
            if (p.length != 3 || !p[1].strip().matches("[1-5]") || p[0].isBlank() || p[2].isBlank()) {
                throw new IOException(YOL + " bozuk satir (beklenen: uc nokta | 1-5 | gerekce): " + satir);
            }
            s.add(new Satir(p[0].strip(), Integer.parseInt(p[1].strip()), p[2].strip()));
        }
        return new KabulEdilenRiskler(s);
    }

    Ayrim ayir(List<KesifSonucu.Kontrol> kontroller) {
        List<KesifSonucu.KabulEdilen> kabul = new ArrayList<>();
        Set<Satir> kullanilan = new HashSet<>();
        List<KesifSonucu.Kontrol> kalanKontroller = kontroller.stream().map(k -> {
            List<KesifSonucu.Bulgu> kalan = new ArrayList<>();
            for (KesifSonucu.Bulgu b : k.kalan()) {
                Satir eslesen = satirlar.stream()
                        .filter(s -> s.kontrol() == k.no() && s.uc().equals(b.uc())).findFirst().orElse(null);
                if (eslesen == null) {
                    kalan.add(b);
                } else {
                    kullanilan.add(eslesen);
                    kabul.add(new KesifSonucu.KabulEdilen(k.no(), b.uc(), eslesen.gerekce(), b.gercek()));
                }
            }
            return new KesifSonucu.Kontrol(k.no(), k.ad(), k.gecen(), kalan);
        }).toList();
        return new Ayrim(kalanKontroller, kabul, satirlar.stream().filter(s -> !kullanilan.contains(s))
                .map(s -> s.uc() + " | " + s.kontrol()).toList());
    }
}
