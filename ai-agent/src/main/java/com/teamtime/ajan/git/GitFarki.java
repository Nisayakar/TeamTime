package com.teamtime.ajan.git;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Karsilastirma noktasi ile CALISMA DIZINI arasindaki fark (commit edilmemis ve izlenmeyen dosyalar dahil). */
public final class GitFarki {

    private static final Pattern PARCA = Pattern.compile("^@@ -\\d+(?:,\\d+)? \\+(\\d+)(?:,(\\d+))? @@.*");

    private final Path kok;

    public GitFarki(Path kok) {
        this.kok = kok;
    }

    public boolean gecerli(String referans) {
        return !referans.startsWith("-") && calistir("rev-parse", "--verify", "--quiet", referans + "^{commit}").isPresent();
    }

    /** dosya (depo kokune gore) -> yeni haldeki degisen satir numaralari */
    public Map<String, Set<Integer>> degisenSatirlar(String referans, String... yollar) {
        List<String> komut = new ArrayList<>(List.of("diff", "--unified=0", "--no-color", "--no-ext-diff",
                "--src-prefix=a/", "--dst-prefix=b/", referans, "--"));
        komut.addAll(List.of(yollar));
        Map<String, Set<Integer>> sonuc = new LinkedHashMap<>(
                farkiAyristir(calistir(komut.toArray(String[]::new)).orElse("")));
        List<String> izlenmeyen = new ArrayList<>(List.of("ls-files", "--others", "--exclude-standard", "--"));
        izlenmeyen.addAll(List.of(yollar));
        calistir(izlenmeyen.toArray(String[]::new)).orElse("").lines().filter(s -> !s.isBlank()).forEach(dosya -> {
            try {
                int adet = Files.readString(kok.resolve(dosya), StandardCharsets.ISO_8859_1).split("\n", -1).length;
                Set<Integer> tumu = new TreeSet<>();
                for (int i = 1; i <= adet; i++) {
                    tumu.add(i);
                }
                sonuc.put(dosya, tumu);
            } catch (IOException e) {
                throw new IllegalStateException("Okunamadi: " + dosya, e);
            }
        });
        return sonuc;
    }

    public static Map<String, Set<Integer>> farkiAyristir(String fark) {
        Map<String, Set<Integer>> sonuc = new LinkedHashMap<>();
        Set<Integer> satirlar = null;
        for (String s : fark.split("\r?\n")) {
            if (s.startsWith("+++ ")) {
                // Silinen dosya: /dev/null
                satirlar = s.startsWith("+++ b/")
                        ? sonuc.computeIfAbsent(s.substring(6).replaceAll("\t$", ""), k -> new TreeSet<>()) : null;
                continue;
            }
            Matcher m = PARCA.matcher(s);
            if (satirlar != null && m.matches()) {
                int bas = Integer.parseInt(m.group(1));
                int adet = m.group(2) == null ? 1 : Integer.parseInt(m.group(2));
                if (adet == 0) {
                    // Yalnizca silme: silinen yerin iki yanindaki satirlar degismis sayilir
                    satirlar.add(Math.max(bas, 1));
                    satirlar.add(bas + 1);
                }
                for (int i = 0; i < adet; i++) {
                    satirlar.add(bas + i);
                }
            }
        }
        return sonuc;
    }

    /** Dosyanin referanstaki hali; o surumde yoksa bos. */
    public Optional<String> icerik(String referans, String dosya) {
        return calistir("show", referans + ":" + dosya);
    }

    public List<String> dosyalar(String referans, String yol) {
        return calistir("ls-tree", "-r", "--name-only", referans, "--", yol).orElse("")
                .lines().filter(s -> !s.isBlank()).toList();
    }

    private Optional<String> calistir(String... argumanlar) {
        List<String> komut = new ArrayList<>(List.of("git", "-c", "core.quotepath=false"));
        komut.addAll(List.of(argumanlar));
        try {
            Process surec = new ProcessBuilder(komut).directory(kok.toFile())
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            byte[] cikti = surec.getInputStream().readAllBytes();
            return surec.waitFor() == 0 ? Optional.of(new String(cikti, StandardCharsets.UTF_8)) : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }
}
