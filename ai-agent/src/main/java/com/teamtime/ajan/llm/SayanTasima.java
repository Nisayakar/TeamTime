package com.teamtime.ajan.llm;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.StringJoiner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * LLM saglayicilarina giden HTTP isteklerini model basina sayar (yeniden denemeler dahil: kota onlarla dolar).
 * Ulasilamayan Ollama'ya yapilan denemeler sayilmaz.
 */
public final class SayanTasima implements HttpTasima {

    private static final Pattern GEMINI_MODELI = Pattern.compile("/models/([^/:]+):generateContent");

    private final HttpTasima asil;
    private final Map<String, Integer> sayac = new LinkedHashMap<>();

    public SayanTasima(HttpTasima asil) {
        this.asil = asil;
    }

    @Override
    public Yanit gonder(HttpRequest istek) throws IOException, InterruptedException {
        String yol = String.valueOf(istek.uri().getPath());
        Matcher gemini = GEMINI_MODELI.matcher(yol);
        if (gemini.find()) {
            sayac.merge(gemini.group(1), 1, Integer::sum);
            return asil.gonder(istek);
        }
        Yanit yanit = asil.gonder(istek);
        if (yol.endsWith("/api/generate")) {
            sayac.merge("ollama", 1, Integer::sum);
        }
        return yanit;
    }

    public String ozet() {
        int toplam = sayac.values().stream().mapToInt(Integer::intValue).sum();
        StringJoiner s = new StringJoiner(", ", " (", ")").setEmptyValue("");
        sayac.forEach((model, n) -> s.add(model + " x" + n));
        return "LLM cagrisi: " + toplam + s;
    }
}
