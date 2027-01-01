package com.teamtime.ajan;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public record AjanAyarlari(Mod mod, String apiAdresi, String mailpitAdresi, List<Path> raporKlasorleri, Path log,
                           Path kok, String karsilastirma, boolean kati, Set<String> kurallar, boolean llmKapali, boolean yalnizUnit,
                           Path onceki, Path cikti, List<String> notlar, Path sinifYolu, boolean ekranaYaz) {

    public enum Mod {
        KAPSAM, GEREKSINIM_URET, KESIF, HATA_ANALIZI, TEST_URET, ONAYLA, PR_HAZIRLA
    }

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
            Diger modlar:
              --gereksinim-uret     PDF'lerden ai-agent/gereksinimler.json'u yeniden uretir (LLM gerekir)
              --kesif               calisan E2E ortamina kesif testleri (E2E_ADMIN_PASSWORD gerekir)
                --api-url <adres>     varsayilan E2E_API_URL ya da http://localhost:3100/api
                --mailpit-url <adres> varsayilan MAILPIT_URL ya da http://localhost:8026
              --hata-analizi        basarisiz testleri ve logu degerlendirir
                --rapor-klasoru <k>   JUnit XML klasoru (tekrarlanabilir; varsayilan backend surefire)
                --log <dosya>         son kismi okunacak log
              --test-uret           LLM ile eksik testleri uretir, yalitilmis konteynerde calistirir (Docker gerekir)
                --sinif-yolu <dosya>  backend test sinif yolu (varsayilan ai-agent/target/uretim-sinif-yolu.txt)
                --ekrana-yaz          uretilen test dosyalarini konsola da yazar
              --onayla              son uretimin aday testlerini tek tek gosterip onaylananlari test paketine kopyalar
              --pr-hazirla          butun adaylari kopyalar ve PR aciklamasini yazar (Actions PR isi)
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
        Mod mod = Mod.KAPSAM;
        String apiAdresi = null;
        String mailpitAdresi = null;
        List<Path> raporKlasorleri = new ArrayList<>();
        Path log = null;
        Path sinifYolu = null;
        boolean ekranaYaz = false;
        Iterator<String> i = Arrays.asList(argumanlar).iterator();
        while (i.hasNext()) {
            String a = i.next();
            switch (a) {
                case "--kati" -> kati = true;
                case "--gereksinim-uret" -> mod = Mod.GEREKSINIM_URET;
                case "--kesif" -> mod = Mod.KESIF;
                case "--hata-analizi" -> mod = Mod.HATA_ANALIZI;
                case "--test-uret" -> mod = Mod.TEST_URET;
                case "--onayla" -> mod = Mod.ONAYLA;
                case "--pr-hazirla" -> mod = Mod.PR_HAZIRLA;
                case "--sinif-yolu" -> sinifYolu = Path.of(deger(i, a));
                case "--ekrana-yaz" -> ekranaYaz = true;
                case "--api-url" -> apiAdresi = deger(i, a);
                case "--mailpit-url" -> mailpitAdresi = deger(i, a);
                case "--rapor-klasoru" -> raporKlasorleri.add(Path.of(deger(i, a)));
                case "--log" -> log = Path.of(deger(i, a));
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
        if (raporKlasorleri.isEmpty()) {
            raporKlasorleri.add(kok.resolve("backend/target/surefire-reports"));
        }
        if (sinifYolu == null) {
            sinifYolu = kok.resolve("ai-agent/target/uretim-sinif-yolu.txt");
        }
        return new AjanAyarlari(mod, apiAdresi, mailpitAdresi, raporKlasorleri, log, kok, karsilastirma, kati, kurallar, llmKapali, yalnizUnit, onceki, cikti, notlar, sinifYolu, ekranaYaz);
    }

    private static String deger(Iterator<String> i, String secenek) {
        if (!i.hasNext()) {
            throw new IllegalArgumentException(secenek + " bir deger ister.");
        }
        return i.next();
    }
}
