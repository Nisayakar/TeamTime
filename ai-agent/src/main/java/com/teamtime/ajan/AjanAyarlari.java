package com.teamtime.ajan;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public record AjanAyarlari(Path kok, String karsilastirma, boolean kati, Set<String> kurallar, boolean llmKapali, boolean yalnizUnit,
                           Path onceki, Path cikti, List<String> notlar) {

    public static final String KULLANIM = """
            Kullanim: java -jar ai-agent/target/ai-agent.jar [secenekler]
              --karsilastir <ref>   git karsilastirma noktasi (varsayilan HEAD~1)
              --kati                kural ihlalinde cikis kodu 1
              --kurallar K1,K2      --kati modunda sayilacak kurallar (varsayilan: tumu)
              --llm-yok             LLM cagrisi yapma
              --yalniz-unit         integration kosmadi: yalnizca service/security ve unit olcumu degerlendirilir
              --onceki <ozet.json>  onceki kosu (varsayilan: cikti klasorundeki ozet.json)
              --cikti <klasor>      rapor klasoru (varsayilan ai-agent/target/rapor)
              --kok <klasor>        proje koku (varsayilan: otomatik bulunur)
              --not <metin>         rapora uyari ekle
            """;

    public static AjanAyarlari oku(String[] argumanlar) {
        Path kok = null;
        String karsilastirma = "HEAD~1";
        boolean kati = false;
        boolean llmKapali = false;
        boolean yalnizUnit = false;
        Set<String> kurallar = new LinkedHashSet<>();
        Path onceki = null;
        Path cikti = null;
        List<String> notlar = new ArrayList<>();
        Iterator<String> i = Arrays.asList(argumanlar).iterator();
        while (i.hasNext()) {
            String a = i.next();
            switch (a) {
                case "--kati" -> kati = true;
                case "--llm-yok" -> llmKapali = true;
                case "--yalniz-unit" -> yalnizUnit = true;
                case "--karsilastir" -> karsilastirma = deger(i, a);
                case "--kurallar" -> kurallar.addAll(Arrays.asList(deger(i, a).toUpperCase(Locale.ROOT).split(",")));
                case "--onceki" -> onceki = Path.of(deger(i, a));
                case "--cikti" -> cikti = Path.of(deger(i, a));
                case "--kok" -> kok = Path.of(deger(i, a));
                case "--not" -> notlar.add(deger(i, a));
                default -> throw new IllegalArgumentException("Bilinmeyen secenek: " + a);
            }
        }
        if (kok == null) {
            kok = Path.of("").toAbsolutePath();
            while (kok != null && !Files.isDirectory(kok.resolve("backend/src"))) {
                kok = kok.getParent();
            }
            if (kok == null) {
                throw new IllegalArgumentException("Proje koku bulunamadi; --kok verin.");
            }
        }
        kok = kok.toAbsolutePath().normalize();
        if (cikti == null) {
            cikti = kok.resolve("ai-agent/target/rapor");
        }
        if (onceki == null) {
            onceki = cikti.resolve("ozet.json");
        }
        return new AjanAyarlari(kok, karsilastirma, kati, kurallar, llmKapali, yalnizUnit, onceki, cikti, notlar);
    }

    private static String deger(Iterator<String> i, String secenek) {
        if (!i.hasNext()) {
            throw new IllegalArgumentException(secenek + " bir deger ister.");
        }
        return i.next();
    }
}
