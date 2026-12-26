package com.teamtime.ajan.gereksinim;

import com.teamtime.ajan.kaynak.JavaKaynakCozumleyici;
import com.teamtime.ajan.kaynak.KaynakMetot;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Uygulamada neyin var oldugunu LLM'e anlatan ozet: uc noktalar, servisler, frontend sayfalari, admin kurallari. */
public final class KodEnvanteri {

    private static final String KOK_PAKET = "backend/src/main/java/com/teamtime/";

    private KodEnvanteri() {
    }

    public static String cikar(Path kok) throws IOException {
        JavaKaynakCozumleyici cozumleyici = new JavaKaynakCozumleyici();
        StringBuilder s = new StringBuilder("## Backend uc noktalari\n");
        for (Path p : dosyalar(kok.resolve(KOK_PAKET + "controller"), ".java")) {
            for (KaynakMetot m : cozumleyici.metotlar(p.toString(), oku(p))) {
                m.endpointler().forEach(e -> s.append(e.httpMetodu()).append(' ').append(e.yol()).append(" -> ")
                        .append(m.sinif()).append('#').append(m.ad()).append('\n'));
            }
        }
        s.append("\n## Servis metotlari\n");
        for (Path p : dosyalar(kok.resolve(KOK_PAKET + "service"), ".java")) {
            List<String> adlar = cozumleyici.metotlar(p.toString(), oku(p)).stream()
                    .filter(m -> !m.kurucu() && !m.basitErisimci()).map(KaynakMetot::ad).distinct().toList();
            if (!adlar.isEmpty()) {
                s.append(p.getFileName().toString().replace(".java", "")).append(": ")
                        .append(String.join(", ", adlar)).append('\n');
            }
        }
        s.append("\n## Frontend sayfalari ve yollari\n");
        for (Path p : dosyalar(kok.resolve("frontend/src/pages"), ".tsx")) {
            if (!p.toString().contains(".test.")) {
                s.append(p.getFileName()).append('\n');
            }
        }
        Path app = kok.resolve("frontend/src/App.tsx");
        if (Files.isRegularFile(app)) {
            Matcher m = Pattern.compile("path=\"([^\"]+)\"").matcher(oku(app));
            while (m.find()) {
                s.append("yol: ").append(m.group(1)).append('\n');
            }
        }
        Path admin = kok.resolve(KOK_PAKET + "service/AdminService.java");
        if (Files.isRegularFile(admin)) {
            s.append("\n## AdminService kaynagi (yonetim kurallari)\n").append(oku(admin));
        }
        return s.toString();
    }

    private static String oku(Path p) throws IOException {
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    private static List<Path> dosyalar(Path klasor, String uzanti) throws IOException {
        if (!Files.isDirectory(klasor)) {
            return List.of();
        }
        try (Stream<Path> akis = Files.list(klasor)) {
            return akis.filter(p -> p.toString().endsWith(uzanti)).sorted().toList();
        }
    }
}
