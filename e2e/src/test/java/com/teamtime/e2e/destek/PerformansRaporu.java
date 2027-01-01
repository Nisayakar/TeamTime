package com.teamtime.e2e.destek;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Sayfa süresi ölçümlerini target/performans/sayfa-sureleri.{json,csv} dosyalarına yazar. Her sayfadan sonra
 * yeniden yazılır: eşiği aşan ya da yarıda kalan koşuda da o ana kadarki ölçümler kalır.
 */
public final class PerformansRaporu {

    /** Asıl ölçüm veriGorunduMedyanMs (eşik ona uygulanır); yükleme ve ilk içerik ek bilgidir. */
    public record Sayfa(String sayfa, double veriGorunduMedyanMs, double yuklemeMedyanMs,
                        double ilkIcerikMedyanMs, double esikMs, List<Double> veriGorunduMs,
                        List<Double> yuklemeMs, List<Double> ilkIcerikMs) {
    }

    private static final Path KLASOR = Path.of("target", "performans");
    private static final List<Sayfa> SAYFALAR = new ArrayList<>();

    private PerformansRaporu() {
    }

    public static synchronized Sayfa ekle(String ad, List<Double> veri, List<Double> yukleme,
                                          List<Double> ilkIcerik, double esikMs) {
        Sayfa sayfa = new Sayfa(ad, medyan(veri), medyan(yukleme), medyan(ilkIcerik), esikMs,
                yuvarla(veri), yuvarla(yukleme), yuvarla(ilkIcerik));
        SAYFALAR.add(sayfa);
        yaz();
        System.out.printf(Locale.ROOT, "Sayfa süresi %s: veri göründü medyanı %.1f ms (eşik %.0f ms); "
                        + "bilgi: yükleme %.1f ms, ilk içerik %.1f ms%n",
                ad, sayfa.veriGorunduMedyanMs(), esikMs, sayfa.yuklemeMedyanMs(), sayfa.ilkIcerikMedyanMs());
        return sayfa;
    }

    private static void yaz() {
        StringBuilder csv = new StringBuilder(
                "sayfa,olcum,veri_gorundu_medyan_ms,esik_ms,yukleme_medyan_ms,ilk_icerik_medyan_ms\n");
        for (Sayfa s : SAYFALAR) {
            csv.append(String.format(Locale.ROOT, "%s,%d,%.1f,%.0f,%.1f,%.1f%n", s.sayfa(), s.veriGorunduMs().size(),
                    s.veriGorunduMedyanMs(), s.esikMs(), s.yuklemeMedyanMs(), s.ilkIcerikMedyanMs()));
        }
        try {
            Files.createDirectories(KLASOR);
            Files.writeString(KLASOR.resolve("sayfa-sureleri.csv"), csv);
            new ObjectMapper().writerWithDefaultPrettyPrinter()
                    .writeValue(KLASOR.resolve("sayfa-sureleri.json").toFile(), SAYFALAR);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static double medyan(List<Double> degerler) {
        List<Double> s = degerler.stream().sorted().toList();
        int orta = s.size() / 2;
        return yuvarla(s.size() % 2 == 1 ? s.get(orta) : (s.get(orta - 1) + s.get(orta)) / 2);
    }

    private static List<Double> yuvarla(List<Double> degerler) {
        return degerler.stream().map(PerformansRaporu::yuvarla).toList();
    }

    private static double yuvarla(double ms) {
        return Math.round(ms * 10) / 10.0;
    }
}
