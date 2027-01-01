package com.teamtime.ajan.uretim;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.regex.Pattern;

/**
 * Model ciktisini diske yazan TEK yer (dersteki {@code write_test_file}).
 *
 * <p>Kural: yalnizca uretilen test klasorune (ai-agent/target/uretilen-testler), yalnizca
 * {@code com/teamtime/uretilen/...Tests.java}. Bunun disindaki her yol reddedilir: src/main, mevcut test
 * dosyalari, "../" ile kacis, mutlak yol.</p>
 */
public final class TestDosyasiYazici {

    public static final String KLASOR = "ai-agent/target/uretilen-testler";
    public static final String PAKET = "com.teamtime.uretilen";
    private static final Pattern IZINLI_YOL = Pattern.compile("com/teamtime/uretilen/([A-Z][A-Za-z0-9_]{0,80}Tests)\\.java");
    private static final int EN_FAZLA_KARAKTER = 100_000;

    /** Yol ya da icerik kurala uymuyor; dosya yazilmadi. */
    public static final class Reddedildi extends Exception {
        public Reddedildi(String neden) {
            super(neden);
        }
    }

    private final Path klasor;
    private final Path mevcutTestler;

    public TestDosyasiYazici(Path kok) {
        this.klasor = kok.resolve(KLASOR).toAbsolutePath().normalize();
        this.mevcutTestler = kok.resolve("backend/src/test/java");
    }

    public Path klasor() {
        return klasor;
    }

    /** Onceki kosunun dosyalari kalmasin. Yalnizca ajanin kendi klasorleri silinir. */
    public void temizle() throws IOException {
        UretilenTestCalistirici.sil(klasor.resolveSibling("uretim-adaylari"));
        UretilenTestCalistirici.sil(klasor);
        Files.createDirectories(klasor);
    }

    public Path testDosyasiYaz(String goreliYol, String icerik) throws IOException, Reddedildi {
        var eslesme = IZINLI_YOL.matcher(goreliYol == null ? "" : goreliYol);
        if (!eslesme.matches()) {
            throw new Reddedildi("izin verilmeyen yol: yalnizca com/teamtime/uretilen/*Tests.java yazilabilir");
        }
        Path hedef = klasor.resolve(goreliYol).normalize();
        if (!hedef.startsWith(klasor) || Files.exists(mevcutTestler.resolve(goreliYol))) {
            throw new Reddedildi("izin verilmeyen yol: mevcut test dosyasi ya da klasor disi");
        }
        for (Path p = hedef; p != null && p.startsWith(klasor); p = p.getParent()) {
            if (Files.isSymbolicLink(p)) {
                throw new Reddedildi("izin verilmeyen yol: sembolik bag");
            }
        }
        if (icerik == null || icerik.isBlank() || icerik.length() > EN_FAZLA_KARAKTER) {
            throw new Reddedildi("icerik bos ya da cok buyuk");
        }
        if (!icerik.matches("(?s).*(^|\\n)\\s*package\\s+" + PAKET.replace(".", "\\.") + "\\s*;.*")) {
            throw new Reddedildi("paket " + PAKET + " olmali");
        }
        if (!icerik.matches("(?s).*\\bclass\\s+" + eslesme.group(1) + "\\b.*")) {
            throw new Reddedildi("dosya adiyla ayni sinif yok: " + eslesme.group(1));
        }
        Files.createDirectories(hedef.getParent());
        Files.writeString(hedef, icerik, StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE,
                java.nio.file.StandardOpenOption.TRUNCATE_EXISTING, LinkOption.NOFOLLOW_LINKS);
        return hedef;
    }
}
