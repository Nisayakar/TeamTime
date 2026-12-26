package com.teamtime.ajan.gereksinim;

import com.teamtime.ajan.kaynak.JavaKaynakCozumleyici;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Gereksinimlerle eslestirilecek mevcut testler: unit, integration, E2E (Java) ve frontend (vitest). */
public final class TestListesi {

    /** @param ad sinif#metot; @param aciklama @DisplayName ya da vitest adi */
    public record Test(String ad, String aciklama) {
    }

    private static final Pattern JS_TEST = Pattern.compile(
            "(?m)^[ \\t]*(?:it|test)(?:\\.\\w+)*\\(\\s*(['\"`])((?:\\\\.|(?!\\1).)*)\\1");

    private TestListesi() {
    }

    public static List<Test> topla(Path kok) throws IOException {
        JavaKaynakCozumleyici cozumleyici = new JavaKaynakCozumleyici();
        List<Test> sonuc = new ArrayList<>();
        for (String klasor : List.of("backend/src/test/java", "e2e/src/test/java", "frontend/src")) {
            Path yol = kok.resolve(klasor);
            if (!Files.isDirectory(yol)) {
                continue;
            }
            try (Stream<Path> akis = Files.walk(yol)) {
                for (Path p : akis.filter(Files::isRegularFile).sorted().toList()) {
                    String ad = p.getFileName().toString();
                    if (ad.endsWith(".java")) {
                        cozumleyici.testler(Files.readString(p, StandardCharsets.UTF_8))
                                .forEach(t -> sonuc.add(new Test(t.kimlik(), t.gorunenAd())));
                    } else if (ad.matches(".*\\.(test|spec)\\.tsx?")) {
                        Matcher m = JS_TEST.matcher(Files.readString(p, StandardCharsets.UTF_8));
                        while (m.find()) {
                            sonuc.add(new Test(ad, m.group(2)));
                        }
                    }
                }
            }
        }
        return sonuc;
    }
}
