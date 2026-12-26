package com.teamtime.ajan.llm;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.*;

/** Model ciktisina guvenmez: kod citi, on/son metin, yarim kalan JSON ve eksik alanlar tolere edilir. */
public final class LlmYanitAyristirici {

    private final ObjectMapper json = new ObjectMapper();

    public List<Yorum> ayristir(String metin) {
        if (metin == null) {
            return List.of();
        }
        Map<String, Yorum> sonuc = new LinkedHashMap<>();
        // Once butun olarak, olmazsa tek tek tamamlanmis nesneler kurtarilir
        int bas = metin.indexOf('{');
        int son = metin.lastIndexOf('}');
        JsonNode kok = bas >= 0 && son > bas ? oku(metin.substring(bas, son + 1)) : null;
        if (kok != null && kok.path("metotlar").isArray()) {
            kok.path("metotlar").forEach(n -> ekle(n, sonuc));
        } else {
            nesneler(metin).forEach(n -> ekle(n, sonuc));
        }
        return new ArrayList<>(sonuc.values());
    }

    private JsonNode oku(String s) {
        try {
            return json.readTree(s);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private List<JsonNode> nesneler(String metin) {
        List<JsonNode> sonuc = new ArrayList<>();
        Deque<Integer> acik = new ArrayDeque<>();
        boolean dizgede = false;
        for (int i = 0; i < metin.length(); i++) {
            char c = metin.charAt(i);
            if (dizgede) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    dizgede = false;
                }
            } else if (c == '"') {
                dizgede = !acik.isEmpty();
            } else if (c == '{') {
                acik.push(i);
            } else if (c == '}' && !acik.isEmpty()) {
                JsonNode n = oku(metin.substring(acik.pop(), i + 1));
                if (n != null && n.has("id")) {
                    sonuc.add(n);
                }
            }
        }
        return sonuc;
    }

    private void ekle(JsonNode n, Map<String, Yorum> sonuc) {
        String id = n.path("id").asText("").trim();
        if (id.isEmpty()) {
            return;
        }
        String risk = Ascii.cevir(n.path("risk").asText("")).toLowerCase(Locale.ROOT).trim();
        if (!Set.of("yuksek", "orta", "dusuk").contains(risk)) {
            risk = "belirsiz";
        }
        List<Yorum.Senaryo> senaryolar = new ArrayList<>();
        for (JsonNode s : n.path("senaryolar")) {
            String aciklama = Ascii.cevir(s.isTextual() ? s.asText() : s.path("aciklama").asText("")).trim();
            if (!aciklama.isEmpty()) {
                String tur = Ascii.cevir(s.path("tur").asText("belirtilmedi")).toLowerCase(Locale.ROOT).trim();
                senaryolar.add(new Yorum.Senaryo(tur, aciklama));
            }
        }
        sonuc.put(id, new Yorum(id, risk, Ascii.cevir(n.path("gerekce").asText("")).trim(), senaryolar));
    }
}
