package com.teamtime.ajan;

import com.teamtime.ajan.git.GitFarki;
import com.teamtime.ajan.kaynak.JavaKaynakCozumleyici;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Silinen ya da devre disi birakilan testleri kaynaktan bulur. Kapsama bakmaz; bu yuzden baska bir
 * testle de kapsanan bir metodun testi silinse bile yakalanir. Yeniden adlandirma da "silindi" gorunur.
 */
public final class TestEnvanteri {

    public record Degisiklik(String test, String tur) {
    }

    private static final List<String> KLASORLER = List.of("backend/src/test/java", "frontend/src", "e2e/src/test/java");
    private static final Pattern JS_TEST = Pattern.compile(
            "(?m)^[ \\t]*(x?)(?:it|test)((?:\\.\\w+)*)(?:\\([^\\n]*?\\))??\\(\\s*(['\"`])((?:\\\\.|(?!\\3).)*)\\3");

    private final Path kok;
    private final GitFarki git;
    private final JavaKaynakCozumleyici cozumleyici = new JavaKaynakCozumleyici();

    public TestEnvanteri(Path kok, GitFarki git) {
        this.kok = kok;
        this.git = git;
    }

    public List<Degisiklik> degisiklikler(List<String> referanslar) throws IOException {
        Map<String, Boolean> simdi = new HashMap<>();
        for (String klasor : KLASORLER) {
            Path yol = kok.resolve(klasor);
            if (!Files.isDirectory(yol)) {
                continue;
            }
            try (Stream<Path> akis = Files.walk(yol)) {
                for (Path p : akis.filter(Files::isRegularFile).toList()) {
                    String goreli = kok.relativize(p).toString().replace('\\', '/');
                    if (testDosyasi(goreli)) {
                        testler(goreli, Files.readString(p, StandardCharsets.UTF_8), simdi);
                    }
                }
            }
        }
        Map<String, String> sonuc = new TreeMap<>();
        for (String referans : referanslar) {
            Map<String, Boolean> once = new HashMap<>();
            for (String klasor : KLASORLER) {
                for (String dosya : git.dosyalar(referans, klasor)) {
                    if (testDosyasi(dosya)) {
                        git.icerik(referans, dosya).ifPresent(i -> testler(dosya, i, once));
                    }
                }
            }
            once.forEach((test, devreDisi) -> {
                if (!simdi.containsKey(test)) {
                    sonuc.put(test, "silindi");
                } else if (simdi.get(test) && !devreDisi) {
                    sonuc.put(test, "devre disi birakildi");
                }
            });
        }
        return sonuc.entrySet().stream().map(e -> new Degisiklik(e.getKey(), e.getValue())).toList();
    }

    private static boolean testDosyasi(String yol) {
        return yol.startsWith("frontend/") ? yol.matches(".*\\.(test|spec)\\.tsx?") : yol.endsWith(".java");
    }

    /** anahtar: dosya yolu + test adi; deger: devre disi mi */
    void testler(String dosya, String icerik, Map<String, Boolean> hedef) {
        if (dosya.endsWith(".java")) {
            String klasor = dosya.substring(0, dosya.lastIndexOf('/') + 1);
            cozumleyici.testler(icerik).forEach(t -> hedef.put(klasor + t.kimlik(), t.devreDisi()));
            return;
        }
        Matcher m = JS_TEST.matcher(icerik);
        while (m.find()) {
            boolean devreDisi = m.group(1).equals("x") || m.group(2).contains(".skip") || m.group(2).contains(".todo");
            hedef.put(dosya + "#" + m.group(4), devreDisi);
        }
    }
}
