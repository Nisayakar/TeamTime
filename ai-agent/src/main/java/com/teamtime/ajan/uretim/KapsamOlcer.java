package com.teamtime.ajan.uretim;

import com.teamtime.ajan.kapsam.JacocoOkuyucu;
import com.teamtime.ajan.kapsam.JacocoRaporu;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Verilen JaCoCo exec dosyalarinin birlesik raporu. */
@FunctionalInterface
public interface KapsamOlcer {

    JacocoRaporu olc(List<Path> execDosyalari) throws IOException;

    /** JaCoCo komut satiri araciyla; backend'in kendi raporlarinin (target/site) uzerine yazmaz. */
    static KapsamOlcer jacocoCli(Path kok) {
        return execDosyalari -> {
            Path klasor = Files.createDirectories(kok.resolve("ai-agent/target/uretim-kapsam"));
            Path xml = klasor.resolve("jacoco.xml");
            Path log = klasor.resolve("jacoco.log");
            Files.deleteIfExists(xml);
            List<String> komut = new ArrayList<>(List.of(
                    Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                    "-jar", kok.resolve("ai-agent/target/araclar/jacoco-cli.jar").toString(), "report"));
            execDosyalari.forEach(p -> komut.add(p.toString()));
            komut.addAll(List.of("--classfiles", kok.resolve("backend/target/classes").toString(),
                    "--xml", xml.toString()));
            Process p = new ProcessBuilder(komut).redirectErrorStream(true).redirectOutput(log.toFile()).start();
            try {
                if (!p.waitFor(60, TimeUnit.SECONDS) || p.exitValue() != 0) {
                    p.destroyForcibly();
                    throw new IOException("JaCoCo raporu uretilemedi: " + log);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("kesildi");
            }
            return new JacocoOkuyucu().oku(xml);
        };
    }
}
