package com.teamtime.ajan.rapor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.teamtime.ajan.karar.Kural;
import com.teamtime.ajan.llm.Yorum;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public final class RaporYazici {

    private static final List<String> RISK_SIRASI = List.of("yuksek", "orta", "dusuk", "belirsiz");

    public void yaz(Path klasor, RaporVerisi veri) throws IOException {
        Files.createDirectories(klasor);
        List<Bolum> bolumler = bolumler(veri);
        Files.writeString(klasor.resolve("rapor.md"), markdown(bolumler));
        Files.writeString(klasor.resolve("rapor.html"), html(bolumler));
        new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT)
                .writeValue(klasor.resolve("ozet.json").toFile(), veri);
    }

    List<Bolum> bolumler(RaporVerisi v) {
        List<Bolum> b = new ArrayList<>();
        b.add(Bolum.yazi("TeamTime test acigi raporu",
                "Olusturma: " + v.olusturma() + "\nKarsilastirma noktasi: " + v.karsilastirma()
                        + "\nLLM: " + (v.llm().kullanilan().isEmpty() ? "kullanilmadi"
                        : String.join(", ", v.llm().kullanilan()))));
        if (!v.uyarilar().isEmpty()) {
            b.add(tablo("Uyarilar", "", List.of("Uyari"), v.uyarilar().stream().map(List::of).toList()));
        }
        b.add(tablo("Kapi kurallari", "", List.of("Kural", "Aciklama", "Sonuc", "Ihlal"),
                v.kurallar().stream().map(k -> List.of(k.kod(), k.aciklama(), k.sonuc().name(),
                        k.sonuc() == Kural.Sonuc.KALDI ? String.valueOf(k.ihlaller().size()) : "-")).toList()));
        b.add(tablo("Genel kapsam (%)", "", List.of("Olcum", "Komut", "Dal", "Satir", "Metot"),
                v.yuzdeler().entrySet().stream().map(e -> List.of(e.getKey(), yuzde(e.getValue().get("komut")),
                        yuzde(e.getValue().get("dal")), yuzde(e.getValue().get("satir")),
                        yuzde(e.getValue().get("metot")))).toList()));
        b.add(tablo("Bu commit'te eklenen test edilmemis kod", "Karsilastirma noktasina gore yeni ya da degismis.",
                List.of("Metot", "Yer", "Tur", "Aciklama"),
                v.degisenTestEdilmemis().stream().map(d -> List.of(d.id(), d.yer(), d.tur(), d.aciklama())).toList()));
        b.add(tablo("Silinen ya da devre disi birakilan testler", "", List.of("Test", "Durum"),
                v.testDegisiklikleri().stream().map(d -> List.of(d.test(), d.tur())).toList()));
        b.add(tablo("Gerekcesi kabul edilen test silmeleri",
                "ai-agent/kabul-edilen-test-silmeleri.txt ile bilincli kabul edildi; K4'e girmez.",
                List.of("Test", "Durum", "Gerekce"),
                v.kabulEdilenSilmeler().stream().map(k -> List.of(k.test(), k.tur(), k.gerekce())).toList()));
        b.add(tablo("Onceki kosuya gore kapsami dusenler", "", List.of("Dusus"),
                v.gerileyenler() == null ? List.of() : v.gerileyenler().stream().map(List::of).toList()));
        b.add(metotTablosu("Hic kapsanmayan onemli metotlar", v.hicKapsanmayan()));
        b.add(metotTablosu("Unit testi olmayan service/security metotlari", v.unitTestiOlmayan()));
        b.add(metotTablosu("Kismen kapsanan onemli metotlar", v.kismen()));
        long testsiz = v.endpointler().stream().filter(u -> u.durum().startsWith("hic")
                || u.durum().equals("raporda yok")).count();
        b.add(tablo("Endpoint'ler", v.endpointler().size() + " endpoint, hic kapsanmayan: " + testsiz,
                List.of("HTTP", "Yol", "Metot", "Kapsam", "Unit"),
                v.endpointler().stream().map(u -> List.of(u.http(), u.yol(), u.metot(), u.durum(), u.unitDurumu()))
                        .toList()));
        b.add(tablo("Frontend", v.frontend().aciklama(), List.of("Dosya", "Satir %", "Kapsanmayan fonksiyonlar"),
                v.frontend().dosyalar().stream().map(d -> List.of(d.yol(), yuzde(d.satirYuzdesi()),
                        d.fonksiyonlar().isEmpty() ? "-" : String.join(", ", d.fonksiyonlar()))).toList()));
        List<List<String>> yorumlar = v.llm().yorumlar().values().stream()
                .sorted(Comparator.comparingInt((Yorum y) -> RISK_SIRASI.indexOf(y.risk())))
                .map(y -> List.of(y.id(), y.risk(), y.gerekce(), String.join("\n", y.senaryolar().stream()
                        .map(s -> "[" + s.tur() + "] " + s.aciklama()).toList())))
                .toList();
        StringBuilder not = new StringBuilder("Yorumlar oneridir; tespit LLM'e bagli degildir.");
        v.llm().notlar().forEach(n -> not.append('\n').append(n));
        if (v.llm().gonderilmeyen() > 0) {
            not.append('\n').append(v.llm().gonderilmeyen()).append(" metot kota siniri nedeniyle gonderilmedi.");
        }
        b.add(tablo("LLM risk ve test senaryosu onerileri", not.toString(),
                List.of("Metot", "Risk", "Gerekce", "Senaryolar"), yorumlar));
        b.addAll(EkBolumler.gereksinim(v.gereksinim()));
        b.addAll(EkBolumler.kesif(v.kesif()));
        List<List<String>> ihlaller = new ArrayList<>();
        v.kurallar().forEach(k -> k.ihlaller().forEach(i -> ihlaller.add(List.of(k.kod(), i))));
        b.add(tablo("Kural ihlalleri (ayrinti)", "", List.of("Kural", "Ihlal"), ihlaller));
        return b;
    }

    private static Bolum metotTablosu(String baslik, List<RaporVerisi.Satir> satirlar) {
        return tablo(baslik, "Toplam: " + satirlar.size(), List.of("Metot", "Yer", "Kapsam", "Unit", "Komut %"),
                satirlar.stream().map(s -> List.of(s.id(), s.yer(), s.durum(), s.unitDurumu(),
                        yuzde(s.komutYuzdesi()))).toList());
    }

    private static Bolum tablo(String baslik, String metin, List<String> sutunlar, List<List<String>> satirlar) {
        return new Bolum(baslik, metin, sutunlar, satirlar);
    }

    private static String yuzde(Double d) {
        return d == null ? "-" : String.format(Locale.ROOT, "%.1f", d);
    }

    String markdown(List<Bolum> bolumler) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < bolumler.size(); i++) {
            Bolum b = bolumler.get(i);
            s.append(i == 0 ? "# " : "## ").append(b.baslik()).append("\n\n");
            if (!b.metin().isEmpty()) {
                s.append(mdKacis(b.metin()).replace("\n", "  \n")).append("\n\n");
            }
            if (b.sutunlar().isEmpty()) {
                continue;
            }
            if (b.satirlar().isEmpty()) {
                s.append("_Kayit yok._\n\n");
                continue;
            }
            s.append("| ").append(String.join(" | ", b.sutunlar())).append(" |\n");
            s.append("|").append("---|".repeat(b.sutunlar().size())).append('\n');
            for (List<String> satir : b.satirlar()) {
                s.append("| ").append(String.join(" | ", satir.stream()
                        .map(h -> mdKacis(h).replace("|", "\\|").replace("\n", "<br>")).toList())).append(" |\n");
            }
            s.append('\n');
        }
        return s.toString();
    }

    private static String mdKacis(String s) {
        return s.replace("<", "&lt;").replace(">", "&gt;");
    }

    String html(List<Bolum> bolumler) {
        StringBuilder s = new StringBuilder("""
                <!DOCTYPE html>
                <html lang="tr"><head><meta charset="utf-8"><title>TeamTime test acigi raporu</title>
                <style>
                body{font:14px/1.45 system-ui,sans-serif;max-width:1200px;margin:24px auto;padding:0 16px;color:#1c1c1c}
                h1{font-size:22px}h2{font-size:17px;margin-top:28px;border-bottom:1px solid #ddd;padding-bottom:4px}
                table{border-collapse:collapse;width:100%}th,td{border:1px solid #ddd;padding:5px 8px;text-align:left;
                vertical-align:top;white-space:pre-line;overflow-wrap:anywhere}th{background:#f4f4f4}
                .KALDI,.yuksek{background:#fde8e8}.GECTI{background:#e8f6e8}.orta{background:#fff5df}
                </style></head><body>
                """);
        for (int i = 0; i < bolumler.size(); i++) {
            Bolum b = bolumler.get(i);
            String etiket = i == 0 ? "h1" : "h2";
            s.append('<').append(etiket).append('>').append(htmlKacis(b.baslik())).append("</").append(etiket).append(">\n");
            if (!b.metin().isEmpty()) {
                s.append("<p>").append(htmlKacis(b.metin()).replace("\n", "<br>")).append("</p>\n");
            }
            if (b.sutunlar().isEmpty()) {
                continue;
            }
            if (b.satirlar().isEmpty()) {
                s.append("<p><em>Kayit yok.</em></p>\n");
                continue;
            }
            s.append("<table border=\"1\" cellpadding=\"4\"><tr>");
            b.sutunlar().forEach(k -> s.append("<th>").append(htmlKacis(k)).append("</th>"));
            s.append("</tr>\n");
            for (List<String> satir : b.satirlar()) {
                s.append("<tr>");
                for (String h : satir) {
                    String sinif = Set.of("KALDI", "GECTI", "yuksek", "orta").contains(h) ? " class=\"" + h + "\"" : "";
                    s.append("<td").append(sinif).append('>').append(htmlKacis(h)).append("</td>");
                }
                s.append("</tr>\n");
            }
            s.append("</table>\n");
        }
        return s.append("</body></html>\n").toString();
    }

    private static String htmlKacis(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
