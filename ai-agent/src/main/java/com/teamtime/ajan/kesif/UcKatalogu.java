package com.teamtime.ajan.kesif;

import com.teamtime.ajan.kaynak.JavaKaynakCozumleyici;
import com.teamtime.ajan.kaynak.UcTanimi;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/** Backend kaynagindan cikarilan uc noktalar, DTO alanlari ve erisim kurallari. */
public record UcKatalogu(List<UcTanimi> uclar, Map<String, Map<String, String>> dtolar, ErisimKurallari erisim) {

    private static final String KOK_PAKET = "backend/src/main/java/com/teamtime/";

    public static UcKatalogu oku(Path kok) throws IOException {
        JavaKaynakCozumleyici cozumleyici = new JavaKaynakCozumleyici();
        List<UcTanimi> uclar = new ArrayList<>();
        for (Path p : javaDosyalari(kok.resolve(KOK_PAKET + "controller"))) {
            uclar.addAll(cozumleyici.uclar(Files.readString(p, StandardCharsets.UTF_8)));
        }
        Map<String, Map<String, String>> dtolar = new TreeMap<>();
        for (Path p : javaDosyalari(kok.resolve(KOK_PAKET + "dto"))) {
            dtolar.put(p.getFileName().toString().replace(".java", ""),
                    cozumleyici.alanlar(Files.readString(p, StandardCharsets.UTF_8)));
        }
        uclar.sort(Comparator.comparing(UcTanimi::yol).thenComparing(UcTanimi::http));
        return new UcKatalogu(uclar, dtolar, new ErisimKurallari(
                Files.readString(kok.resolve(KOK_PAKET + "config/SecurityConfig.java"), StandardCharsets.UTF_8)));
    }

    private static List<Path> javaDosyalari(Path klasor) throws IOException {
        try (Stream<Path> akis = Files.list(klasor)) {
            return akis.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
    }
}
