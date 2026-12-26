package com.teamtime.ajan.kesif;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** SecurityConfig kaynagindaki requestMatchers zinciri; ilk eslesen kural gecerlidir. */
public final class ErisimKurallari {

    public enum Erisim {
        HERKES, GIRIS, ADMIN
    }

    private record Kural(Pattern yol, Erisim erisim) {
    }

    private static final Pattern ZINCIR = Pattern.compile(
            "\\.requestMatchers\\(([^)]*)\\)\\s*\\.(permitAll|authenticated|hasRole|hasAuthority)\\(([^)]*)\\)");
    private static final Pattern DIZGE = Pattern.compile("\"([^\"]*)\"");

    private final List<Kural> kurallar = new ArrayList<>();

    public ErisimKurallari(String securityConfig) {
        Matcher m = ZINCIR.matcher(securityConfig);
        while (m.find()) {
            // HttpMethod.OPTIONS gibi metoda ozel kurallar uc noktalarin erisimini belirlemez
            if (m.group(1).contains("HttpMethod.")) {
                continue;
            }
            Erisim erisim = switch (m.group(2)) {
                case "permitAll" -> Erisim.HERKES;
                case "authenticated" -> Erisim.GIRIS;
                default -> Erisim.ADMIN;
            };
            Matcher d = DIZGE.matcher(m.group(1));
            while (d.find()) {
                // Once "/**" ayrilir; kalan parcalardaki "*" tek yol bolumudur
                String regex = Arrays.stream(d.group(1).split("/\\*\\*", -1))
                        .map(parca -> Arrays.stream(parca.split("\\*", -1)).map(Pattern::quote)
                                .collect(Collectors.joining("[^/]*")))
                        .collect(Collectors.joining("(/.*)?"));
                kurallar.add(new Kural(Pattern.compile(regex), erisim));
            }
        }
        if (kurallar.isEmpty()) {
            throw new IllegalStateException("SecurityConfig icinde erisim kurali bulunamadi.");
        }
    }

    public Erisim erisim(String yol) {
        String ornek = yol.replaceAll("\\{[^/}]+}", "1");
        return kurallar.stream().filter(k -> k.yol().matcher(ornek).matches()).map(Kural::erisim)
                .findFirst().orElse(Erisim.GIRIS);
    }
}
