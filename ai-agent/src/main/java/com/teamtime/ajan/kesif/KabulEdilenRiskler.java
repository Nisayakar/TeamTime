package com.teamtime.ajan.kesif;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * ai-agent/kabul-edilen-riskler.txt: bilincli kabul edilen kesif bulgulari (K6 disi, raporda gorunur).
 * Kontrol 6 satiri yalnizca "baska kullanicinin e-postasi" uyarisini kabul eder; hassas alan (parola, hash,
 * token) ihlali istisnaya alinamaz.
 */
final class KabulEdilenRiskler {

    static final String YOL = "ai-agent/kabul-edilen-riskler.txt";

    private record Satir(String uc, int kontrol, String gerekce) {
    }

    private static final int UYARI_KONTROLU = 6;

    /** @param kullanilmayan hicbir bulguyla eslesmeyen satirlar */
    record Ayrim(List<KesifSonucu.Kontrol> kontroller, List<KesifSonucu.Bulgu> uyarilar,
                 List<KesifSonucu.KabulEdilen> kabulEdilen, List<String> kullanilmayan) {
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
            if (p.length != 3 || !p[1].strip().matches("[1-6]") || p[0].isBlank() || p[2].isBlank()) {
                throw new IOException(YOL + " bozuk satir (beklenen: uc nokta | 1-6 | gerekce): " + satir);
            }
            s.add(new Satir(p[0].strip(), Integer.parseInt(p[1].strip()), p[2].strip()));
        }
        return new KabulEdilenRiskler(s);
    }

    Ayrim ayir(List<KesifSonucu.Kontrol> kontroller, List<KesifSonucu.Bulgu> uyarilar) {
        List<KesifSonucu.KabulEdilen> kabul = new ArrayList<>();
        Set<Satir> kullanilan = new HashSet<>();
        List<KesifSonucu.Kontrol> kalanKontroller = kontroller.stream()
                .map(k -> new KesifSonucu.Kontrol(k.no(), k.ad(), k.gecen(), k.no() == UYARI_KONTROLU
                        ? k.kalan() : suz(k.no(), k.kalan(), kabul, kullanilan)))
                .toList();
        List<KesifSonucu.Bulgu> kalanUyarilar = suz(UYARI_KONTROLU, uyarilar, kabul, kullanilan);
        return new Ayrim(kalanKontroller, kalanUyarilar, kabul,
                satirlar.stream().filter(s -> !kullanilan.contains(s))
                        .map(s -> s.uc() + " | " + s.kontrol()).toList());
    }

    /** Istisnayla eslesen bulgulari "kabul"e tasir, digerlerini dondurur. */
    private List<KesifSonucu.Bulgu> suz(int kontrol, List<KesifSonucu.Bulgu> bulgular,
                                        List<KesifSonucu.KabulEdilen> kabul, Set<Satir> kullanilan) {
        List<KesifSonucu.Bulgu> kalan = new ArrayList<>();
        for (KesifSonucu.Bulgu b : bulgular) {
            Satir eslesen = satirlar.stream()
                    .filter(s -> s.kontrol() == kontrol && s.uc().equals(b.uc())).findFirst().orElse(null);
            if (eslesen == null) {
                kalan.add(b);
            } else {
                kullanilan.add(eslesen);
                kabul.add(new KesifSonucu.KabulEdilen(kontrol, b.uc(), eslesen.gerekce(), b.gercek()));
            }
        }
        return kalan;
    }
}
