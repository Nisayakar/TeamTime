package com.teamtime.ajan.llm;

import java.util.List;

public record Yorum(String id, String risk, String gerekce, List<Senaryo> senaryolar) {

    public record Senaryo(String tur, String aciklama) {
    }
}
