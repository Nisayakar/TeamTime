package com.teamtime.ajan;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Bilerek silinen ya da devre disi birakilan testler: her satir "test kimligi | gerekce".
 * Satir yalnizca bu kosuda gercekten silinen/devre disi kalan bir testle eslesirse gecerlidir.
 */
public final class KabulEdilenSilmeler {

    public static final String YOL = "ai-agent/kabul-edilen-test-silmeleri.txt";

    public record Kabul(String test, String tur, String gerekce) {
    }

    public record Ayrim(List<TestEnvanteri.Degisiklik> gerekcesiz, List<Kabul> kabulEdilen, List<String> uyarilar) {
    }

    private final List<String> satirlar;

    private KabulEdilenSilmeler(List<String> satirlar) {
        this.satirlar = satirlar;
    }

    public static KabulEdilenSilmeler oku(Path kok) throws IOException {
        Path dosya = kok.resolve(YOL);
        if (!Files.isRegularFile(dosya)) {
            return new KabulEdilenSilmeler(List.of());
        }
        return new KabulEdilenSilmeler(Files.readAllLines(dosya, StandardCharsets.UTF_8).stream()
                .map(s -> s.replace("\uFEFF", "").strip())
                .filter(s -> !s.isEmpty() && !s.startsWith("#"))
                .toList());
    }

    public Ayrim ayir(List<TestEnvanteri.Degisiklik> degisiklikler) {
        List<TestEnvanteri.Degisiklik> gerekcesiz = new ArrayList<>();
        List<Kabul> kabul = new ArrayList<>();
        Set<String> kullanilan = new HashSet<>();
        for (TestEnvanteri.Degisiklik d : degisiklikler) {
            String gerekce = null;
            for (String satir : satirlar) {
                String g = gerekce(satir, d.test());
                if (g != null) {
                    gerekce = g;
                    kullanilan.add(satir);
                }
            }
            if (gerekce == null) {
                gerekcesiz.add(d);
            } else {
                kabul.add(new Kabul(d.test(), d.tur(), gerekce));
            }
        }
        List<String> uyarilar = satirlar.stream().filter(s -> !kullanilan.contains(s))
                .map(s -> "Test silme gerekcesi eslesmedi (bu kosuda boyle bir silme yok ya da gerekce bos): " + s)
                .toList();
        return new Ayrim(gerekcesiz, kabul, uyarilar);
    }

    /** Test adi "|" icerebilecegi icin satir bolunmez; kimlikle baslayip baslamadigina bakilir. */
    private static String gerekce(String satir, String test) {
        if (!satir.startsWith(test)) {
            return null;
        }
        String kalan = satir.substring(test.length()).strip();
        if (!kalan.startsWith("|")) {
            return null;
        }
        String gerekce = kalan.substring(1).strip();
        return gerekce.isEmpty() ? null : gerekce;
    }
}
