package com.teamtime.ajan.llm;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Optional;

/** Model ciktisindan verilen dizi alanini tasiyan JSON nesnesini cikarir (kod citi ve on/son metin atlanir). */
public final class JsonYaniti {

    /** Modeller uzun kod dizgelerinde satir sonunu kacissiz yazabiliyor; bu kabul edilir. */
    private static final ObjectMapper JSON = JsonMapper.builder()
            .enable(JsonReadFeature.ALLOW_UNESCAPED_CONTROL_CHARS).build();

    private JsonYaniti() {
    }

    public static Optional<JsonNode> dizi(String metin, String alan) {
        if (metin == null) {
            return Optional.empty();
        }
        int bas = metin.indexOf('{');
        int son = metin.lastIndexOf('}');
        if (bas < 0 || son <= bas) {
            return Optional.empty();
        }
        try {
            JsonNode dizi = JSON.readTree(metin.substring(bas, son + 1)).path(alan);
            return dizi.isArray() && !dizi.isEmpty() ? Optional.of(dizi) : Optional.empty();
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
    }
}
